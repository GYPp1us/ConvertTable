package com.conval.converttable.biosphere.engine;

import it.unimi.dsi.fastutil.longs.*;
import java.util.NoSuchElementException;

/** Already-committed ownership outlives severed frontier generations. Exactly 512 bytes per touched section. */
final class ClaimSet extends AbstractLongSet {
    private final Long2ObjectOpenHashMap<long[]> pages=new Long2ObjectOpenHashMap<>();private int size;
    @Override public boolean add(long p){var words=pages.computeIfAbsent(Wave.section(p),n->new long[64]);int i=Wave.local(p);long bit=1L<<(i&63);if((words[i>>>6]&bit)!=0)return false;words[i>>>6]|=bit;size++;return true;}
    @Override public boolean contains(long p){var words=pages.get(Wave.section(p));int i=Wave.local(p);return words!=null&&(words[i>>>6]&(1L<<(i&63)))!=0;}
    long bytes(){return pages.size()*560L;} @Override public int size(){return size;}@Override public void clear(){pages.clear();size=0;}
    @Override public LongIterator iterator(){var it=pages.long2ObjectEntrySet().iterator();return new LongIterator(){long sec,bits;long[] words;int word=64;public boolean hasNext(){while(bits==0){if(word>=64){if(!it.hasNext())return false;var e=it.next();sec=e.getLongKey();words=e.getValue();word=0;}bits=words[word++];}return true;}public long nextLong(){if(!hasNext())throw new NoSuchElementException();int i=Long.numberOfTrailingZeros(bits);bits&=bits-1;return Wave.position(sec,(word-1)*64+i);}};}
}
