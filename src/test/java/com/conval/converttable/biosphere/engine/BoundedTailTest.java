package com.conval.converttable.biosphere.engine;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class BoundedTailTest {
  private static long p(int x,int y,int z){return BlockPos.asLong(x,y,z);}
  private static byte[] save(Wave w)throws IOException{
    var bytes=new ByteArrayOutputStream();
    w.write(new DataOutputStream(bytes));
    return bytes.toByteArray();
  }

 static Object canonical(byte[] bytes)throws Exception{
  var in=new DataInputStream(new ByteArrayInputStream(bytes));var result=new ArrayList<Object>();
  result.add(in.readInt());result.add(in.readInt());int pages=in.readInt();
  var pageRows=new ArrayList<Object>();
  for(int j=0;j<pages;j++){long sec=in.readLong();int l=in.readUnsignedShort();String bits=HexFormat.of().formatHex(in.readNBytes(l));int n=in.readUnsignedShort();var costs=new TreeMap<Short,Integer>();for(int k=0;k<n;k++)costs.put(in.readShort(),in.readInt());pageRows.add(List.of(sec,bits,costs));}
  result.add(pageRows);result.add(in.readLong());int cold=in.readInt();var refs=new TreeMap<Long,Long>();for(int j=0;j<cold;j++)refs.put(in.readLong(),in.readLong());result.add(refs);
  int token=in.readInt();int queued=token<0?~token:token;var records=new ArrayList<List<Object>>();for(int j=0;j<queued;j++)records.add(List.of(in.readLong(),in.readInt()));result.add(records);
  if(token<0){int holds=in.readInt();var delayed=new ArrayList<List<Object>>();for(int j=0;j<holds;j++)delayed.add(List.of(in.readLong(),in.readInt()));result.add(delayed);result.add(in.readInt());}
  int parked=in.readInt();var park=new TreeMap<Long,TreeSet<Long>>();
  for(int j=0;j<parked;j++){long s=in.readLong();int n=in.readInt();var keys=new TreeSet<Long>();for(int k=0;k<n;k++)keys.add(in.readLong());park.put(s,keys);}result.add(park);
  if(in.available()!=0)throw new AssertionError("trailing persistence data");
  return result;
 }
  @Test
  void aRealNegativeProofPausesAndEventuallyMatchesStrictOracleAcrossSparsePages() {
    var index=new HeldDistances();
    long target=p(-16,94,-17);
    int d=8000, minimum=Integer.MAX_VALUE;
    // Many equally good true candidate shells. Every actual cost + metric is exactly d,
    // so a negative result cannot legally come from an arbitrary scan prefix.
    for(int x=-320;x<=320;x+=16)for(int z=-320;z<=320;z+=16){
      long q=p(x,94,z);
      int cost=d-Ecosystem.lowerBound(q,target);
      assertTrue(cost>0);
      index.put(q,cost);minimum=Math.min(minimum,cost);
    }
    int result=index.earlierBounded(target,d,minimum,()->true);
    assertEquals(HeldDistances.PENDING,result);
    assertTrue(index.lastSliceUnits()>0&&index.lastSliceUnits()<=HeldDistances.SLICE_UNITS);
    assertEquals(HeldDistances.PENDING,index.earlierBounded(target,d,minimum,()->false));
    assertEquals(0,index.lastSliceUnits());
    int slices=1;
    do{
      result=index.earlierBounded(target,d,minimum,()->true);
      assertTrue(index.lastSliceUnits()<=HeldDistances.SLICE_UNITS);
      assertTrue(++slices<1000,"negative proof failed to advance");
    }while(result==HeldDistances.PENDING);
    assertTrue(slices>1);
    assertEquals(HeldDistances.NO,result);

    // Completed exact proof survives an admission pause without redoing its search.
    assertEquals(HeldDistances.NO,index.earlierBounded(target,d,minimum,()->false));
    assertEquals(0,index.lastSliceUnits());
    // Mutate in flight. The nearby distinct threshold is still a true negative.
    assertEquals(HeldDistances.PENDING,index.earlierBounded(target,d-1,minimum,()->true));
    index.put(target,d-2);
    assertEquals(HeldDistances.YES,index.earlierBounded(target,d-1,Math.min(minimum,d-2),()->true));
    index.remove(target,d-2);
    // Removing the cached affirmative witness must revoke it, and the strict equality remains.
    result=HeldDistances.PENDING;slices=0;
    while(result==HeldDistances.PENDING){
      result=index.earlierBounded(target,d,minimum,()->true);
      assertTrue(++slices<1000);
    }
    assertEquals(HeldDistances.NO,result);
  }

  @Test
  void yieldedSelectedOrdinaryOrHeldRecordDoesNotMutateSerializedFrontierOrCommit() throws Exception{
    Wave wave=new Wave(p(-16,94,-17));
    var space=(Wave.Space)(q->Wave.Cell.PASS);
    boolean paused=false;
    for(int i=0;i<2000;i++){
      if(wave.head()==Integer.MAX_VALUE)break;
      int limit=wave.head()+90;
      byte[] before=save(wave);
      int turn=i;int[] commits={0};
      Wave.Visit visit=(q,d)->{commits[0]++;return d==0||Math.floorMod(BlockPos.getX(q)+3*BlockPos.getZ(q)+5*BlockPos.getY(q),7)<3||turn>1500;};
      boolean competing=wave.deferredCount()>0;
      int result=wave.stepBudgeted(limit,space,visit,()->!competing);
      if(result==-3){
        assertArrayEquals(before,save(wave));
        assertEquals(0,commits[0]);
        Wave recovered=Wave.read(new DataInputStream(new ByteArrayInputStream(before)));
        Wave.Visit same=(q,d)->d==0||Math.floorMod(BlockPos.getX(q)+3*BlockPos.getZ(q)+5*BlockPos.getY(q),7)<3||turn>1500;
        assertEquals(recovered.step(limit,space,same),wave.step(limit,space,same));
        // Sparse hash insertion order can change on a genuine old native reload; compare
        // every decoded page distance, reached bit, ordered FIFO and held record, service
        // counter and parked set. The paused wave itself must retain exact pre-yield bytes.
        assertEquals(canonical(save(recovered)),canonical(save(wave)));
        paused=true;break;
      }
    }
    assertTrue(paused,"actual competing-frontier fixture must exercise a pending proof");
  }

  @Test
  void onePopMemoizationOnlyRemovesRepeatedPhysicalReadsAndRetainsEveryRouteByte() throws Exception {
    long start=p(-17,95,-16);
    Wave direct=new Wave(start),cached=new Wave(start);
    final class Grid implements Wave.Space {
      final boolean stable;
      int epoch, reads;
      Grid(boolean stable){this.stable=stable;}
      public boolean stableDuringExpansion(){return stable;}
      public Wave.Cell at(long q){
        reads++;
        int x=BlockPos.getX(q)+17,y=BlockPos.getY(q)-95,z=BlockPos.getZ(q)+16;
        if(Math.abs(x)>11||Math.abs(y)>6||Math.abs(z)>11)return Wave.Cell.WALL;
        if(z>5&&x>=4&&epoch%3!=0)return Wave.Cell.UNKNOWN;
        if(x==-4&&z<0&&y!=2)return Wave.Cell.FOREIGN;
        if(z==-6&&x!=1&&epoch%2==0)return Wave.Cell.WALL;
        return Wave.Cell.PASS;
      }
    }
    var a=new Grid(false);var b=new Grid(true);
    for(int i=0;i<1800;i++){
      if(direct.head()==Integer.MAX_VALUE)break;
      a.epoch=b.epoch=i/64;
      int limit=direct.head()+80;
      final int step=i;
      Wave.Visit visit=(q,d)->d==0||step%13!=0||Math.floorMod(BlockPos.getX(q)+3*BlockPos.getZ(q),5)!=0;
      assertEquals(direct.step(limit,a,visit),cached.step(limit,b,visit));
      if(i%61==0)assertArrayEquals(save(direct),save(cached),"memoization leaked across pops or changed park");
    }
    assertArrayEquals(save(direct),save(cached));
    assertTrue(b.reads<a.reads,"memoization must eliminate actual repeated reads");
  }

  @Test
  void actualUnitCeilingYieldsWithoutDispatchAndResumesAfterRealWorldChanges() throws Exception {
    long origin=p(-34,80,-17);
    Wave wave=new Wave(origin);
    Wave.Space world=q->{
      int x=BlockPos.getX(q)+34,y=BlockPos.getY(q)-80,z=BlockPos.getZ(q)+17;
      if(Math.abs(x)>17||Math.abs(y)>9||Math.abs(z)>17)return Wave.Cell.WALL;
      if(z>8&&x>8)return Wave.Cell.UNKNOWN;
      if(x==5&&z!=4&&Math.abs(y)<7)return Wave.Cell.WALL;
      return Wave.Cell.PASS;
    };
    boolean found=false;
    for(int i=0;i<9000;i++){
      if(wave.head()==Integer.MAX_VALUE)break;
      int limit=wave.head()+90,turn=i, cycle=wave.serviceCycle;
      Wave.Visit visit=(q,d)->d==0||turn>=6500||
          Math.floorMod(BlockPos.getX(q)+3*BlockPos.getZ(q)+5*BlockPos.getY(q),7)<2;
      // Before any possible bounded query, preserve the exact persisted bytes. Typical cheap
      // queries still run normally; the caller's time supplier ALWAYS allows work.
      byte[] before=wave.deferredCount()>10?save(wave):null;
      long target=wave.nextPosition(limit);
      int[] attempted={0};
      int step=wave.stepBudgeted(limit,world,(q,d)->{attempted[0]++;return visit.commit(q,d);},()->true);
      if(step!=-3)continue;
      assertNotNull(before,"real excessively wide proof must have real held work");
      assertEquals(0,attempted[0]);
      assertEquals(cycle,wave.serviceCycle);
      assertEquals(target,wave.nextPosition(limit));
      assertArrayEquals(before,save(wave));
      Wave fresh=Wave.read(new DataInputStream(new ByteArrayInputStream(before)));
      // Fresh physical reality wins over an incomplete proof. No cross-tick PASS memo is allowed.
      Wave.Space changed=q->q==target?Wave.Cell.UNKNOWN:world.at(q);
      assertEquals(fresh.step(limit,changed,(q,d)->fail("became unknown, cannot commit")),
          wave.stepBudgeted(limit,changed,(q,d)->fail("became unknown, cannot commit"),()->true));
      Object actual=canonical(save(wave));
      assertEquals(canonical(save(fresh)),actual);
      var records=(java.util.List<?>)actual;
      var parked=(java.util.Map<?,?>)records.get(records.size()-1);
      assertTrue(parked.get(Wave.section(target)) instanceof java.util.Set<?> actualSources
          && actualSources.contains(target),"exact newly unknown target must be truly parked");
      found=true;
      break;
    }
    assertTrue(found,"actual bounded Wave must yield on a wide held-frontier negative proof");
  }

  @Test
  void stablePreparedOfferPreservesPackedCoordinateEdgesAndSignedSectionTransitions() throws Exception {
    for(long root:new long[]{p(-33554432,-2048,-33554432),p(33554431,2047,33554431),p(-16,95,-17)}){
      Wave a=new Wave(root), b=new Wave(root);
      Wave.Space plain=q->Math.floorMod(BlockPos.getX(q)*3+BlockPos.getY(q)+BlockPos.getZ(q),11)==0&&q!=root?Wave.Cell.UNKNOWN:Wave.Cell.PASS;
      Wave.Space stable=new Wave.Space(){public boolean stableDuringExpansion(){return true;}public Wave.Cell at(long q){return plain.at(q);}};
      for(int k=0;k<160;k++){
        if(a.head()==Integer.MAX_VALUE)break;
        int limit=a.head()+40;
        assertEquals(a.step(limit,plain,(q,d)->true),b.step(limit,stable,(q,d)->true));
      }
      assertArrayEquals(save(a),save(b));
    }
  }
}
