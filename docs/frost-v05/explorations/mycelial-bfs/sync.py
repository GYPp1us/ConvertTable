"""Coalesce *announcements*, never delay the server's block-resolution biome mutation.
The adapter owns markUnsaved + ChunkMap.resendBiomesForChunks; no invented block-delta packet."""
from collections import OrderedDict
from dataclasses import dataclass

@dataclass
class Dirty:
    first:int
    revision:int
    payload_estimate:int

class Outbox:
    def __init__(self,wait=4,bytes_per_tick=131072,max_chunks=16):
        if min(wait,bytes_per_tick,max_chunks)<1:raise ValueError('positive scheduling bounds')
        self.wait,self.bytes,self.count=wait,bytes_per_tick,max_chunks;self.items=OrderedDict()
    def note(self,chunk,tick,rev,estimate):
        if estimate<=0:raise ValueError('nonpositive size')
        old=self.items.get(chunk)
        if old and rev<=old.revision:return
        self.items[chunk]=Dirty(old.first if old else tick,rev,estimate)
    def take(self,now,tracked,loaded):
        # tracking count is measured at send time. A newly watched vanilla chunk receives
        # its latest palette via its ordinary initial chunk stream. Estimate fan-out too.
        out=[];charged=0
        for chunk,item in list(self.items.items()):
            if not loaded(chunk) or not tracked(chunk):
                del self.items[chunk];continue
            if now-item.first<self.wait:continue
            charge=item.payload_estimate*tracked(chunk)
            if out and (len(out)>=self.count or charged+charge>self.bytes):break
            out.append((chunk,item.revision));charged+=charge
        return out,charged # a single oversized column is counted, not silently dropped
    def ack(self,batch):
        for k,rev in batch:
            row=self.items.get(k)
            if row and row.revision==rev:del self.items[k]
            elif row:
                # This exact revision was delivered; a newer one is still dirty. Yield queue
                # position to older columns so one constantly edited column cannot monopolise it.
                self.items.move_to_end(k)
