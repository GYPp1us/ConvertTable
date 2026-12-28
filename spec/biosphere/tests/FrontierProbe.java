import java.util.*;
/** Standalone algorithm experiment; no Minecraft classes or tick timing. Java 25. */
public final class FrontierProbe {
    record Dir(int offset,int weight,int[] intermediate) {}
    record Node(int p,int cost) {}
    record World(int n,boolean[] open,Dir[] dirs,int center) {}
    static World room(int n,long seed,boolean axial,boolean obstacle) {
        boolean[] cells=new boolean[n*n*n]; var random=new Random(seed);
        for(int z=1;z<n-1;z++) for(int y=1;y<n-1;y++) for(int x=1;x<n-1;x++)
            cells[x+n*(y+n*z)] = !obstacle || random.nextDouble()>.13;
        int c=n/2*(1+n+n*n); cells[c]=true;
        List<Dir> dirs=new ArrayList<>();
        for(int z=-1;z<=1;z++) for(int y=-1;y<=1;y++) for(int x=-1;x<=1;x++) {
            int dims=(x!=0?1:0)+(y!=0?1:0)+(z!=0?1:0);
            if(dims==0 || (axial && dims!=1)) continue;
            int[] step={x,y*n,z*n*n};
            int present=(x!=0?1:0)|(y!=0?2:0)|(z!=0?4:0);
            var subs=new ArrayList<Integer>();
            for(int mask=1;mask<8;mask++)
                if((mask & present)==mask && mask!=present)
                    subs.add(((mask&1)!=0?step[0]:0)+((mask&2)!=0?step[1]:0)+((mask&4)!=0?step[2]:0));
            dirs.add(new Dir(x+y*n+z*n*n, new int[]{0,10,14,17}[dims],
                subs.stream().mapToInt(Integer::intValue).toArray()));
        }
        return new World(n,cells,dirs.toArray(Dir[]::new),c);
    }
    static boolean accessible(World w,int p,Dir dir) {
        if(!w.open[p+dir.offset]) return false;
        for(int offset:dir.intermediate) if(!w.open[p+offset]) return false;
        return true;
    }
    // Separate structure: binary min-heap reference; only the movement predicate is shared.
    static int[] oracle(World w,int cap) {
        var queue=new PriorityQueue<Node>(Comparator.comparingInt(Node::cost));
        int[] dist=new int[w.open.length]; Arrays.fill(dist,Integer.MAX_VALUE);
        queue.add(new Node(w.center,0)); dist[w.center]=0;
        while(!queue.isEmpty()) {
            Node u=queue.poll(); if(u.cost!=dist[u.p]) continue;
            for(Dir d:w.dirs) {
                int cost=u.cost+d.weight, v=u.p+d.offset;
                if(cost<=cap && cost<dist[v] && accessible(w,u.p,d)) {
                    queue.add(new Node(v,cost)); dist[v]=cost;
                }
            }
        }
        return dist;
    }
    static final class Bucket {
        int[] v=new int[16]; int size;
        void offer(int k) {if(size==v.length) v=Arrays.copyOf(v,size*2); v[size++]=k;}
    }
    static int[] dial(World w,int cap,List<Long> microseconds) {
        Bucket[] bins=new Bucket[cap+1]; for(int i=0;i<=cap;i++) bins[i]=new Bucket();
        int[] dist=new int[w.open.length]; Arrays.fill(dist,Integer.MAX_VALUE);
        bins[0].offer(w.center); dist[w.center]=0; int count=0; long start=System.nanoTime();
        for(int cost=0;cost<=cap;cost++) {
            Bucket b=bins[cost];
            for(int i=0;i<b.size;i++) {
                int p=b.v[i];
                if(dist[p]==cost) for(Dir d:w.dirs) {
                    int next=cost+d.weight,v=p+d.offset;
                    if(next<=cap && next<dist[v] && accessible(w,p,d)) {
                        dist[v]=next; bins[next].offer(v);
                    }
                }
                // Strong bound: even a stale pop counts toward the admission budget.
                if(++count==64) {
                    long now=System.nanoTime(); if(microseconds!=null) microseconds.add((now-start)/1000);
                    start=System.nanoTime(); count=0;
                }
            }
        }
        return dist;
    }
    static long quant(List<Long> values,double q) {return values.get((int)Math.ceil(q*values.size())-1);}
    static void require(boolean ok,String label){if(!ok) throw new AssertionError(label);}
    public static void main(String[] args) {
        int compared=0;
        for(int seed:new int[]{309,1503,6639,12347,86001}) {
            World w=room(31,seed,false,true);
            int[] a=dial(w,125,null), b=oracle(w,125);
            require(Arrays.equals(a,b),"holdout shortest path"); compared+=a.length;
        }
        World box=room(17,37,false,false); int n=box.n,c=box.center;
        Arrays.fill(box.open,false); box.open[c]=true;box.open[c+1+n]=true;
        require(dial(box,14,null)[c+1+n]==Integer.MAX_VALUE,"corner only");
        box.open[c+1]=true;require(dial(box,14,null)[c+1+n]==Integer.MAX_VALUE,"one corner face leaves a dogleg of cost 20");
        box.open[c+n]=true;require(dial(box,14,null)[c+1+n]==14,"legitimate diagonal");
        Arrays.fill(box.open,false);
        for(int z=1;z<n-1;z++)for(int y=1;y<n-1;y++)for(int x=1;x<n-1;x++)
            box.open[x+n*(y+n*z)]=x!=n/2+1;
        require(dial(box,100,null)[c+2]==Integer.MAX_VALUE,"solid plane");
        box.open[c+1]=true;require(dial(box,100,null)[c+2]==20,"one face aperture");
        box.open[c+1]=false;require(dial(box,100,null)[c+2]==Integer.MAX_VALUE,"reseal");
        var all=new ArrayList<String>();
        for(boolean axial:new boolean[]{true,false}) {
            List<Long> timings=new ArrayList<>(); long sum=0;
            for(int k=-8;k<16;k++) {
                var w=room(65,7399L+k,axial,true); int[] dd=dial(w,220,k<0?null:timings);
                if(k>=0) for(int d:dd) if(d<=220) sum++;
            }
            timings.sort(null);
            all.add(String.format(Locale.ROOT,"\"%s\":{\"p50_us\":%d,\"p95_us\":%d,\"p99_us\":%d,\"max_us\":%d,\"slices\":%d,\"sum_reached\":%d}",
                axial?"six_face":"guarded_26",quant(timings,.5),quant(timings,.95),quant(timings,.99),quant(timings,1),timings.size(),sum));
        }
        System.out.printf("{\"algorithm\":\"bounded integer distance buckets\",\"slice_pops\":64,\"holdout_distance_checks\":%d,\"barrier_controls\":6,\"radius\":22,\"seeds_measured\":16,\"unit\":\"us per 64 pops including stale pops, JVM synthetic; not server MSPT\",%s}%n",compared,String.join(",",all));
    }
}
