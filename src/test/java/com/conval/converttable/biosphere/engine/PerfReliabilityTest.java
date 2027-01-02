package com.conval.converttable.biosphere.engine;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class PerfReliabilityTest {
  private static long p(int x,int y,int z) { return BlockPos.asLong(x,y,z); }

  @Test
  void repeatedlyDeferredPointCannotProveItselfEarlierAndLeavesNoGhost() throws Exception {
    long root = p(-16, 112, -16);
    Wave wave = new Wave(root);
    for (int i=0;i<280;i++) {
      assertEquals(-1,wave.step(0,q->Wave.Cell.PASS,(q,d)->false));
      assertEquals(1,wave.deferredCount());
      assertEquals(0,wave.head());
      assertEquals(0,wave.contenderBound(root,0,0));
      assertFalse(wave.reached(root));
      if(i%53==0){
        var raw=new ByteArrayOutputStream();wave.write(new DataOutputStream(raw));
        wave=Wave.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
      }
    }
    assertEquals(1,wave.step(0,q->Wave.Cell.PASS,(q,d)->true));
    assertEquals(0,wave.deferredCount());
    assertTrue(wave.reached(root));assertEquals(10,wave.head());
    assertEquals(1,wave.step(10,q->Wave.Cell.PASS,(q,d)->true));
    assertEquals(2,wave.settled);
    for(var blocked:List.of(Wave.Cell.WALL,Wave.Cell.UNKNOWN,Wave.Cell.FOREIGN)){
      var other=new Wave(root);
      assertEquals(-1,other.step(0,q->Wave.Cell.PASS,(q,d)->false));
      assertEquals(1,other.step(0,q->blocked,(q,d)->fail("blocked deferred point committed")));
      assertEquals(0,other.deferredCount());assertFalse(other.reached(root));
      assertEquals(Integer.MAX_VALUE,other.head());
      assertEquals(blocked==Wave.Cell.UNKNOWN?1:0,other.parkedSections());
    }
  }

  @Test
  void heldCostsStayExactlyEquivalentAcrossDenseCubeGrowthReplacementAndShrink() {
    var idx=new HeldDistances();var map=new Long2IntLinkedOpenHashMap();long empty=idx.bytes();
    var rand=new SplittableRandom(29361);
    // Fully dense negative-coordinate cube and neighbours, a sparse second section, then random
    // mutation/replacement. Strict equal-distance queries must remain false.
    for(int x=-20;x<-16;x++)for(int z=-20;z<-16;z++)for(int y=108;y<112;y++){
      long q=p(x,y,z);int d=200+rand.nextInt(50);map.put(q,d);idx.put(q,d);
    }
    for(int i=0;i<3000;i++) {
      long q=p(-22+rand.nextInt(12),106+rand.nextInt(12),-22+rand.nextInt(12));
      if(i%3==0&&!map.isEmpty()){
        long gone=map.keySet().toLongArray()[rand.nextInt(map.size())];int d=map.remove(gone);idx.remove(gone,d);
      }else{int d=100+rand.nextInt(1200);map.put(q,d);idx.put(q,d);}
      long target=i%2==0?q:p(-33+rand.nextInt(35),102+rand.nextInt(25),-34+rand.nextInt(35));
      int min=Integer.MAX_VALUE,exact=Integer.MAX_VALUE;
      for(var e:map.long2IntEntrySet()){
        min=Math.min(min,e.getIntValue());exact=Math.min(exact,e.getIntValue()+Ecosystem.lowerBound(target,e.getLongKey()));
      }
      for(int delta:new int[]{-1,0,1,37})assertEquals(exact<exact+delta,idx.earlier(target,exact+delta,min),"strict oracle i="+i+", delta="+delta);
    }
    for(var e:map.long2IntEntrySet())idx.remove(e.getLongKey(),e.getIntValue());
    assertFalse(idx.earlier(p(-16,112,-16),9999,0));assertEquals(empty,idx.bytes());
  }

  @Test
  void pageCodecMatchesOriginalBytesAtEveryDensityBoundary() throws Exception {
    var random=new SplittableRandom(81218);
    for(int count:new int[]{0,1,3,63,64,127,255,256,257,512,1024,2048,4095,4096}) {
      for(int k=0;k<8;k++) {
        var page=new Wave.Page();int start=random.nextInt(4096),stride=2*random.nextInt(2048)+1;
        for(int i=0;i<count;i++)page.mark((start+stride*i)&4095);
        var raw=new ByteArrayOutputStream();var out=new DataOutputStream(raw);
        if(count==4096)out.writeByte(0);
        else if(count<256){out.writeByte(1);for(int i=0;i<4096;i++)if(page.reached(i))out.writeShort(i);}
        else{out.writeByte(2);for(long word:page.reached)out.writeLong(Long.reverseBytes(word));}
        assertArrayEquals(raw.toByteArray(),page.bits());
        var decoded=new Wave.Page();decoded.decode(page.bits());assertArrayEquals(page.reached,decoded.reached);
      }
    }
  }

  @Test
  void coldPagePayloadExactlyMatchesOriginalLengthBitsAndDistanceOrder() throws Exception {
    var method=Wave.class.getDeclaredMethod("packed",Wave.Page.class);method.setAccessible(true);
    var decode=Wave.class.getDeclaredMethod("unpack",byte[].class);decode.setAccessible(true);
    var random=new SplittableRandom(28331);
    for(int count:new int[]{0,1,17,255,256,511,900,1023,1024,2048,4095,4096}) {
      var page=new Wave.Page();int start=random.nextInt(4096),step=1+2*random.nextInt(2048);
      for(int i=0;i<count;i++) {
        short q=(short)((start+i*step)&4095);page.put(q,random.nextInt(750000));if(i%3!=0)page.mark(q);
      }
      var legacy=new ByteArrayOutputStream();var out=new DataOutputStream(legacy);byte[] bits=page.bits();
      out.writeShort(bits.length);out.write(bits);page.writeDistances(out);
      var packed=(byte[])method.invoke(null,page);assertArrayEquals(legacy.toByteArray(),packed);
      var restored=(Wave.Page)decode.invoke(null,(Object)packed);assertArrayEquals(page.reached,restored.reached);
      for(short q=0;q<4096;q++)assertEquals(page.best(q),restored.best(q));
    }
  }

  @Test
  void broadHeldProofUsesOnlyActualPagesAcrossSignedRegionBoundaries() {
    var idx=new HeldDistances();var map=new Long2IntLinkedOpenHashMap();long empty=idx.bytes();
    for(int cx=-6;cx<=5;cx++)for(int cy=5;cy<=7;cy++)for(int cz=-6;cz<=5;cz++){
      long q=p(cx*16+7,cy*16+9,cz*16+11);int d=400+Math.abs(cx*13)+Math.abs(cz*17)+cy;
      idx.put(q,d);map.put(q,d);
    }
    for(int stage=0;stage<3;stage++) {
      int minimum=Integer.MAX_VALUE;for(var e:map.long2IntEntrySet())minimum=Math.min(minimum,e.getIntValue());
      for(int x:new int[]{-257,-65,-64,-63,-1,0,63,64,65,255})for(int z:new int[]{-219,-64,-1,64,211}) {
        long target=p(x,103,z);int exact=Integer.MAX_VALUE;
        for(var e:map.long2IntEntrySet())exact=Math.min(exact,e.getIntValue()+Ecosystem.lowerBound(target,e.getLongKey()));
        assertFalse(idx.earlier(target,exact,minimum));assertTrue(idx.earlier(target,exact+1,minimum));
      }
      // Remove a whole occupied region twice, forcing its exact lower bound and mask to revoke.
      for(long q:map.keySet().toLongArray())if((BlockPos.getX(q)>>6)==stage-2){int d=map.remove(q);idx.remove(q,d);}
    }
    for(var e:map.long2IntEntrySet())idx.remove(e.getLongKey(),e.getIntValue());
    assertEquals(empty,idx.bytes());assertFalse(idx.earlier(p(-64,103,64),9000,0));
  }

}
