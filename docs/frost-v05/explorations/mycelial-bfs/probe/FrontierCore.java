package frostprobe;

import java.math.BigInteger;
import java.util.Arrays;

/** Two finite 64^3 control implementations. Same sealed six faces / one hole; no block writes. */
final class FrontierCore {
    static final int SIZE=64,V=SIZE*SIZE*SIZE;
    static final int[] STEP={1,64,4096}, LOCAL={1,16,256}, SECT={1,4,16};
    static final BigInteger Z=BigInteger.ZERO,ONE=BigInteger.ONE,ALL=ONE.shiftLeft(4096).subtract(ONE);
    static final BigInteger[] LO=new BigInteger[3], HI=new BigInteger[3];
    static {
        for(int d=0;d<3;d++) {
            BigInteger m=Z;for(int i=0;i<4096;i++) if((i/LOCAL[d])%16==0)m=m.setBit(i);
            LO[d]=m;HI[d]=m.shiftLeft(15*LOCAL[d]);
        }
    }
    static int sec(int x,int y,int z){return (x>>4)+4*(z>>4)+16*(y>>4);}
    static int ix(int x,int y,int z){return (x&15)+16*(z&15)+256*(y&15);}
    static boolean wall(int x,int y,int z) {
        if(x==0||x==63||y==0||y==63||z==0||z==63)return true;
        if(x<12||x>51||y<12||y>51||z<12||z>51)return false;
        return (x==12||x==51||y==12||y==51||z==12||z==51) && !(x==51&&y==32&&z==32);
    }
    interface Wave {void next(); int count(); boolean at(int x,int y,int z);}
    static final class Dense implements Wave {
        final boolean[] visited=new boolean[V];
        // A fair allocation: the FIFO expands to the active shell, not the entire domain.
        int[] f={32+64*32+4096*32},n=new int[64];int length=1,claimed=1;
        final boolean[] blocked;
        Dense(boolean[] b){blocked=b;visited[f[0]]=true;}
        public void next(){
            int size=0;
            for(int j=0;j<length;j++){
                int p=f[j];
                for(int step:STEP)for(int sign=-1;sign<=1;sign+=2){
                    int v=p+step*sign;
                    if(!blocked[v]&&!visited[v]){
                        if(size==n.length)n=Arrays.copyOf(n,Math.max(64,n.length*2));
                        n[size++]=v;visited[v]=true;
                    }
                }
            }
            int[] tmp=f;f=n;n=tmp; length=size;claimed+=size;
        }
        public int count(){return claimed;}
        public boolean at(int x,int y,int z){return visited[x+64*z+4096*y];}
    }
    static final class TiledQueue implements Wave {
        // Small fixture uses a direct section directory; allocate its voxel pages on first claim.
        final long[][] seen=new long[64][];
        final boolean[] blocked;
        int[] front={32+64*32+4096*32},spare=new int[64];int size=1,claimed=1;
        TiledQueue(boolean[] blocked){this.blocked=blocked;mark(front[0]);}
        boolean mark(int p) {
            int x=p&63,z=(p>>6)&63,y=p>>12, s=sec(x,y,z),i=ix(x,y,z);
            var a=seen[s];if(a==null)seen[s]=a=new long[64];
            long b=1L<<(i&63);int j=i>>6;
            if((a[j]&b)!=0)return false;
            a[j]|=b;return true;
        }
        public void next() {
            int n=0;
            for(int k=0;k<size;k++)for(int step:STEP)for(int sign=-1;sign<=1;sign+=2) {
                int p=front[k]+sign*step;
                if(!blocked[p] && mark(p)) {
                    if(n==spare.length)spare=Arrays.copyOf(spare,Math.max(64,spare.length*2));
                    spare[n++]=p;
                }
            }
            int[] swap=front;front=spare;spare=swap;size=n;claimed+=n;
        }
        public int count(){return claimed;}
        public boolean at(int x,int y,int z){
            var a=seen[sec(x,y,z)];int i=ix(x,y,z);return a!=null && (a[i>>6]&(1L<<(i&63)))!=0;
        }
    }
    static BigInteger[] blank(){var v=new BigInteger[64];Arrays.fill(v,Z);return v;}
    static final class Sections implements Wave {
        BigInteger[] frontier=blank(),seen=blank();final BigInteger[] blocked;int claimed=1;
        Sections(BigInteger[] b){blocked=b;int s=sec(32,32,32);seen[s]=frontier[s]=ONE.shiftLeft(ix(32,32,32));}
        static void add(BigInteger[] a,int s,BigInteger v){
            if(v.signum()!=0)a[s]=a[s].or(v);
        }
        public void next(){
            var fresh=blank();
            for(int s=0;s<64;s++){
                BigInteger m=frontier[s];if(m.signum()==0)continue;
                for(int a=0;a<3;a++){
                    int k=LOCAL[a],stride=SECT[a],off=(s/stride)%4;
                    add(fresh,s,m.andNot(HI[a]).shiftLeft(k));
                    add(fresh,s,m.andNot(LO[a]).shiftRight(k));
                    if(off>0)add(fresh,s-stride,m.and(LO[a]).shiftLeft(15*k));
                    if(off<3)add(fresh,s+stride,m.and(HI[a]).shiftRight(15*k));
                }
            }
            for(int s=0;s<64;s++){
                if(fresh[s].signum()==0)continue;
                fresh[s]=fresh[s].andNot(blocked[s]).andNot(seen[s]);seen[s]=seen[s].or(fresh[s]);
                claimed+=fresh[s].bitCount();
            }frontier=fresh;
        }
        public int count(){return claimed;}
        public boolean at(int x,int y,int z){return seen[sec(x,y,z)].testBit(ix(x,y,z));}
    }
    final boolean[] blocked=new boolean[V];
    final BigInteger[] blockSections=blank();
    final Wave[][] waves=new Wave[3][3];
    FrontierCore(){
        for(int y=0;y<64;y++)for(int z=0;z<64;z++)for(int x=0;x<64;x++)if(wall(x,y,z)){
            blocked[x+64*z+4096*y]=true;
            int s=sec(x,y,z); blockSections[s]=blockSections[s].setBit(ix(x,y,z));
        }
        for(int r=0;r<3;r++){waves[0][r]=new Dense(blocked);waves[1][r]=new Sections(blockSections);waves[2][r]=new TiledQueue(blocked);}
    }
    int tick(int strategy,int logical){
        int growth=0; int[] start={0,10,20},rate={2,2,5};
        for(int i=0;i<3;i++){
            if(logical>start[i] && (logical-start[i])%rate[i]==0){
                var v=waves[strategy][i];int before=v.count();v.next();growth+=v.count()-before;
            }
        }return growth;
    }
    void verify(){
        for(int i=0;i<3;i++){
            if(waves[0][i].count()!=waves[1][i].count() || waves[0][i].count()!=waves[2][i].count())throw new IllegalStateException("size");
            if(!waves[1][i].at(52,32,32) || waves[1][i].at(51,32,33))throw new IllegalStateException("single hole/closed neighbor");
            for(int y=0;y<64;y++)for(int z=0;z<64;z++)for(int x=0;x<64;x++)
                if(waves[0][i].at(x,y,z)!=waves[1][i].at(x,y,z)||waves[0][i].at(x,y,z)!=waves[2][i].at(x,y,z))throw new IllegalStateException("mask mismatch");
        }
    }
}
