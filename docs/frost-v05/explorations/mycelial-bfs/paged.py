"""Writable resume: a bounded shared LRU for historical section masks + generation dirty pages.
All live-frontier rows are read; historical interiors are not. Checkpoints are incremental."""
import json
from collections import OrderedDict
from pathlib import Path
import sqlite3
import zlib
from persistence import _db,checked,decode,encode,VERSION
from wave import Engine,World

class PageHost:
    def __init__(self,db,cap):
        if cap<1:raise ValueError('invalid cache cap')
        self.db=db;self.cap=cap;self.cache=OrderedDict();self.dirty={};self.reads=0
    def fetch(self,r,c,s):
        key=(r,c,*s)
        if key in self.dirty:return self.dirty[key]
        if key in self.cache:m=self.cache.pop(key)
        else:
            row=self.db.execute("select p,crc from masks where r=? and c=? and x=? and y=? and z=? and k='seen'",key).fetchone()
            m=decode(checked(*row)) if row else 0;self.reads+=1
        self.cache[key]=m
        if len(self.cache)>self.cap:self.cache.popitem(last=False)
        return m
    def assign(self,r,c,s,m):
        key=(r,c,*s);self.cache.pop(key,None);self.dirty[key]=m

class Seen:
    def __init__(self,host,ring,core):
        self.host,self.r,self.c=host,ring,core
    def get(self,s,default=0):return self.host.fetch(self.r,self.c,s) or default
    def __setitem__(self,s,m):self.host.assign(self.r,self.c,s,m)
    def items(self):
        # Diagnostics/export ONLY. Hot-path lookups never call this.
        keys={t[2:] for t in self.host.dirty if t[:2]==(self.r,self.c)}
        keys.update(self.host.db.execute("select x,y,z from masks where r=? and c=? and k='seen'",(self.r,self.c)))
        return ((s,self.get(s,0)) for s in keys)

class Union:
    def __init__(self,owners):self.owners=owners
    def get(self,s,default=0):
        m=0
        for layer in self.owners.values():m|=layer.get(s)
        return m or default
    def __setitem__(self,s,m):
        # SectionLayer has already written individual owners. No duplicate database bitmap.
        if self.get(s)!=m:raise ValueError('occupancy union diverged')
    def values(self):
        keys={s for layer in self.owners.values() for s,_ in layer.items()}
        return (self.get(s) for s in keys) # diagnostic only

def active(e):
    out={}
    for s,m in e.world.walls.items():
        if m:out[(-1,-1,*s,'wall')]=m
    for i,r in enumerate(e.rings):
        for c in e.roots:
            for k,mm in (('front',r.front[c]),('wait',r.wait[c]),('sleep',e.sleep[i][c])):
                for s,m in mm.items():
                    if m:out[(i,c,*s,k)]=m
    return out

class PagedRun:
    def __init__(self,path,cap=32):
        if not Path(path).is_file():raise ValueError('existing snapshot required')
        self.db=_db(path)
        self.meta=json.loads(self.db.execute('select data from meta where id=1').fetchone()[0])
        m=self.meta
        if m['v']!=VERSION or m['kind']!='section':raise ValueError('unsupported checkpoint')
        w=World(tuple(m['lo']),tuple(m['hi']),off={tuple(p) for p in m['off']},
                soft=tuple(tuple(q) for q in m['soft']) if m.get('soft') else None)
        self.engine=e=Engine('section',w,{c:tuple(p) for c,p in m['roots']})
        e.tick=m['tick'];self.host=PageHost(self.db,cap)
        # Partial index avoids scanning the historical interior at restart (older schema-1 files
        # build it once; the initial save now creates it).
        self.db.execute("create index if not exists live_masks on masks(k) where k!='seen'")
        self.previous={}
        for i,c,x,y,z,k,blob,crc in self.db.execute("select * from masks where k!='seen'"):
            s=(x,y,z);mask=decode(checked(blob,crc));self.previous[(i,c,*s,k)]=mask
            if k=='wall':w.walls[s]=mask
            elif k=='sleep':e.sleep[i][c][s]=mask
            else:getattr(e.rings[i],k)[c][s]=mask
        for i,r in enumerate(e.rings):
            r.initial=m['initial'][i];r.seen={c:Seen(self.host,i,c) for c in e.roots};r.occupied=Union(r.seen)
    def commit(self,*,interrupt=False):
        e=self.engine;m=dict(self.meta,tick=e.tick,initial=[r.initial for r in e.rings],
                soft=e.world.soft,off=sorted(e.world.off))
        now=active(e)
        rows={(*key,'seen'):val for key,val in self.host.dirty.items()}
        rows.update({key:val for key,val in now.items() if self.previous.get(key)!=val})
        with self.db:
            self.db.execute('insert or replace into meta values(1,?)',(json.dumps(m),))
            self.db.executemany('delete from masks where r=? and c=? and x=? and y=? and z=? and k=?',
                                self.previous.keys()-now.keys())
            for key,mask in rows.items():
                p=encode(mask);self.db.execute('insert or replace into masks values(?,?,?,?,?,?,?,?)',(*key,p,zlib.crc32(p)))
            if interrupt:raise InterruptedError('before incremental commit')
        self.meta=m;self.previous=now;self.host.dirty.clear()
        return len(rows)
    def close(self):self.db.close()
