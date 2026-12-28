"""Generation-boundary SQLite checkpoint and hot/cold section reader. No global NBT rewrite."""
from collections import OrderedDict
import json
import os
from pathlib import Path
import sqlite3
import struct
import zlib
from wave import ALL,Engine,World,bit,indices,or_at,xyz

VERSION=1

def encode(mask):
    if mask==ALL: return b'F'
    raw=mask.to_bytes(512,'little')
    options=[b'B'+raw,b'Z'+zlib.compress(raw,1)]
    pop=mask.bit_count()
    if 1+2*pop<min(map(len,options)):
        options.append(b'S'+b''.join(struct.pack('<H',i) for i in indices(mask)))
    return min(options,key=len)

def decode(blob):
    tag,data=blob[:1],blob[1:]
    if tag==b'F' and not data:return ALL
    if tag==b'S':
        if len(data)%2:raise ValueError('odd short array')
        idx=[v[0] for v in struct.iter_unpack('<H',data)]
        if idx!=sorted(set(idx)) or any(i>=4096 for i in idx):raise ValueError('bad sparse indices')
        return sum(1<<i for i in idx)
    if tag==b'Z':data=zlib.decompress(data)
    elif tag!=b'B':raise ValueError('unknown codec')
    if len(data)!=512:raise ValueError('not a section')
    return int.from_bytes(data,'little')

def _db(path):
    db=sqlite3.connect(path)
    db.execute('pragma journal_mode=WAL'); db.execute('pragma synchronous=FULL')
    db.execute('create table if not exists meta(id integer primary key, data text not null)')
    db.execute('create table if not exists masks(r int,c int,x int,y int,z int,k text,p blob not null,crc int not null,primary key(r,c,x,z,y,k)) without rowid')
    db.execute("create index if not exists live_masks on masks(k) where k!='seen'")
    db.execute('create table if not exists voxel(r int,c int,k text,p blob not null,crc int not null,primary key(r,c,k)) without rowid')
    return db

def save(eng,path,*,interrupt=False):
    """One committed snapshot, SQLite rollback on interrupt. Prototype scans hot records when
    saving; the recommended integration needs a dirty page queue for bounded tick-thread cost."""
    meta={'v':VERSION,'kind':eng.kind,'tick':eng.tick,'roots':sorted(eng.roots.items()),
          'lo':eng.world.lo,'hi':eng.world.hi,'off':sorted(eng.world.off),'soft':eng.world.soft,
          'initial':[r.initial for r in eng.rings]}
    db=_db(path)
    try:
        with db:
            db.execute('insert or replace into meta values(1,?)',(json.dumps(meta),))
            db.execute('delete from masks'); db.execute('delete from voxel')
            def rec(i,c,k,masks):
                if not masks:return
                if eng.kind=='voxel' and k!='wall':
                    # Common alternative: sparse, explicit XYZ stream; lossless sorted DEFLATE.
                    cells=b''.join(struct.pack('<iii',*xyz(s,j)) for s,m in sorted(masks.items()) for j in indices(m))
                    p=zlib.compress(cells,1)
                    db.execute('insert into voxel values(?,?,?,?,?)',(i,c,k,p,zlib.crc32(p)))
                else:
                    rows=[]
                    for s,m in masks.items():
                        if not m:continue
                        p=encode(m);rows.append((i,c,*s,k,p,zlib.crc32(p)))
                    db.executemany('insert into masks values(?,?,?,?,?,?,?,?)',rows)
            rec(-1,-1,'wall',eng.world.walls)
            for i,r in enumerate(eng.rings):
                for c in eng.roots:
                    for k in ('seen','front','wait'):
                        rec(i,c,k,r.maskmap(k,c))
                    rec(i,c,'sleep',eng.sleep[i][c])
            if interrupt:raise InterruptedError('artificial power loss before COMMIT')
        db.execute('pragma wal_checkpoint(truncate)')
    finally:db.close()

def checked(p,crc):
    if zlib.crc32(p)!=crc:raise ValueError('checkpoint record CRC mismatch')
    return p

def restore(path):
    db=sqlite3.connect(f'file:{Path(path).absolute()}?mode=ro',uri=True)
    try:
        meta=json.loads(db.execute('select data from meta where id=1').fetchone()[0])
        if meta['v']!=VERSION:raise ValueError('unknown checkpoint version')
        world=World(tuple(meta['lo']),tuple(meta['hi']),off={tuple(p) for p in meta['off']},
                    soft=tuple(tuple(p) for p in meta['soft']) if meta.get('soft') else None)
        e=Engine(meta['kind'],world,{c:tuple(p) for c,p in meta['roots']});e.tick=meta['tick']
        for r,init in zip(e.rings,meta['initial']):r.initial=init
        def assign(i,c,s,k,m):
            if k=='wall':world.walls[s]=m; return
            r=e.rings[i]
            if k=='sleep':e.sleep[i][c][s]=m;return
            if e.kind=='section':
                getattr(r,k)[c][s]=m
                if k=='seen':or_at(r.occupied,s,m)
            else:
                for j in indices(m):
                    p=xyz(s,j)
                    if k=='seen':r.owner[p]=c
                    else:getattr(r,k)[c].add(p)
        for i,c,x,y,z,k,p,crc in db.execute('select * from masks'):
            assign(i,c,(x,y,z),k,decode(checked(p,crc)))
        from wave import sect
        for i,c,k,p,crc in db.execute('select * from voxel'):
            m={}
            for pos in struct.iter_unpack('<iii',zlib.decompress(checked(p,crc))):
                or_at(m,sect(pos),bit(pos))
            for s,b in m.items():assign(i,c,s,k,b)
        return e
    finally:db.close()

class ColdIndex:
    """Only indexed terminal-page lookups. The cold store is not a full working world restore."""
    def __init__(self,path,capacity=32):
        if capacity<1:raise ValueError('positive capacity')
        self.db=sqlite3.connect(f'file:{Path(path).absolute()}?mode=ro',uri=True)
        self.cache=OrderedDict();self.cap=capacity
        meta=json.loads(self.db.execute('select data from meta where id=1').fetchone()[0])
        if meta['kind']!='section' or meta['v']!=VERSION:raise ValueError('wrong page format')
    def peek(self,r,c,s):
        key=(r,c,*s)
        if key in self.cache:
            m=self.cache.pop(key)
        else:
            row=self.db.execute("select p,crc from masks where r=? and c=? and x=? and y=? and z=? and k='seen'",key).fetchone()
            m=decode(checked(*row)) if row else 0
        self.cache[key]=m
        if len(self.cache)>self.cap:self.cache.popitem(last=False)
        return m
    def close(self):self.db.close()
