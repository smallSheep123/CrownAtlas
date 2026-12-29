package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Soft cut and fill for steep valley crossings outside villages. Four
 * independent, non-overlapping sections per village. Survey each affected
 * strip once, never read a neighbour chunk or pin one in memory. Water,
 * house lots and the centre of a dry junction are fixed. A road or spur
 * across a ravine can keep its deck and let the ground pass beneath it. */
final class VillageBank {
    private static final int FIRST=99, LAST=215, SIDE=52, WIDTH=2*SIDE+1, COUNT=(LAST-FIRST+1)*WIDTH;
    private static final float GRADE=2.7f;
    private static final short[] EMPTY=new short[0];
    private static final AtomicReferenceArray<short[]> surveys=new AtomicReferenceArray<>(Atlas.graph.towns.size()*4);
    private static final Object[] locks=new Object[surveys.length()];
    static { java.util.Arrays.setAll(locks,i->new Object()); }

    private static boolean fixed(Atlas.Cell c){
        return c.water()||!c.span()&&(c.reserved()&&!c.spur()||c.spur()&&c.road());
    }
    static Atlas.Cell adjust(int x,int z,Atlas.Cell c){
        if(fixed(c))return c;
        var towns=Atlas.tile(x,z).towns;
        for(int i=0;i<towns.size();i++){
            Town t=towns.get(i);
            if(t.kind()==4)continue;
            int a=x-t.x(),b=z-t.z(),u=max(abs(a),abs(b));
            if(u<=FIRST||u>=LAST||min(abs(a),abs(b))>=SIDE)continue;
            int d=abs(a)==u?(a>0?Routes.E:W):(b>0?S:N);
            int v=b*DX[d]-a*DZ[d],k=t.id()*4+d;
            var strip=surveys.get(k);
            if(strip==null)synchronized(locks[k]){
                strip=surveys.get(k);
                if(strip==null)surveys.set(k,strip=banks(t,d));
            }
            if(strip==EMPTY)continue;
            float delta=strip[(u-FIRST)*WIDTH+v+SIDE]/64f;
            if(abs(delta)<.01)continue;
            if(c.span()||c.road()||c.spur()){
                if(!c.span()&&delta> -1.25)continue;
                int bed=min(c.y()-1,max(Relief.SEA,c.bed()+round(delta)));
                return new Atlas.Cell(c.y(),bed,c.district(),c.route(),c.dist(),c.along(),c.grade(),c.reserved(),true,c.quay(),c.spur());
            }
            double surface=max(Relief.SEA,c.y()+c.grade()+delta);
            int y=(int)floor(surface);
            return new Atlas.Cell(y,y,Relief.district(x,z,y),c.route(),c.dist(),c.along(),surface-y,false,false,c.quay(),false);
        }
        return c;
    }
    private static short[] banks(Town t,int d){
        float[] h=new float[COUNT],hi=new float[COUNT],lo=new float[COUNT],floor=new float[COUNT],ceil=new float[COUNT];
        boolean[] pinAt=new boolean[COUNT];
        float peak=0;int i=0;
        for(int u=FIRST;u<=LAST;u++)for(int v=-SIDE;v<=SIDE;v++,i++){
            int x=t.x()+u*DX[d]-v*DZ[d],z=t.z()+u*DZ[d]+v*DX[d];
            var c=Atlas.uncut(x,z);
            float y=(float)(c.span()?c.bed():c.y()+c.grade());
            h[i]=hi[i]=y;lo[i]=-y;
            boolean pin=pinAt[i]=fixed(c);
            floor[i]=pin?y:-1000;ceil[i]=pin||c.road()||c.spur()?-y:-1000;
            if(u>FIRST)peak=max(peak,abs(y-h[i-WIDTH]));
            if(v> -SIDE)peak=max(peak,abs(y-h[i-1]));
        }
        if(peak<=GRADE)return EMPTY;
        envelope(hi);envelope(lo);envelope(floor);envelope(ceil);
        // Wet ground and occupied sites stay fixed. If a valley is too
        // narrow for the normal grade, divide the relief between its two
        // shoulders rather than letting the last metre take the whole drop.
        int conflicts=0;
        int[] relax=new int[COUNT];
        for(i=0;i<COUNT;i++){
            if(pinAt[i])hi[i]=h[i];
            else if(floor[i]+ceil[i]<=0)hi[i]=max(floor[i],min(-ceil[i],.5f*(hi[i]-lo[i])));
            else{
                hi[i]=h[i];
                if(i>=WIDTH&&i<COUNT-WIDTH&&i%WIDTH!=0&&i%WIDTH!=WIDTH-1)
                    relax[conflicts++]=i;
            }
        }
        for(int pass=0;pass<120&&conflicts>0;pass++){
            float delta=0;
            for(int step=0;step<conflicts;step++){
                int j=relax[(pass&1)==0?step:conflicts-step-1];
                float a=hi[j-1],b=hi[j+1],c=hi[j-WIDTH],e=hi[j+WIDTH];
                float mid=(max(max(a,b),max(c,e))+min(min(a,b),min(c,e)))*.5f;
                delta=max(delta,abs(mid-hi[j]));
                hi[j]=mid;
            }
            if(delta<.01)break;
        }
        // 1/64 of a block is below the resolution of a collision step.
        short[] cut=null;
        for(i=0;i<COUNT;i++){
            if(pinAt[i])continue;
            float wanted=hi[i];
            int a=i/WIDTH,b=i%WIDTH;
            double weight=Relief.fade(min(a,COUNT/WIDTH-1-a)/15.)*Relief.fade(min(b,WIDTH-1-b)/24.);
            int delta=(int)round((wanted-h[i])*weight*64.);
            if(delta==0)continue;
            if(cut==null)cut=new short[COUNT];
            cut[i]=(short)delta;
        }
        return cut==null?EMPTY:cut;
    }
    // The two sweeps give the Manhattan distance transform of all cut/fill
    // limits. Use a tighter pair of bounds at protected foundations.
    private static void envelope(float[] a){
        for(int dir=1;dir>=-1;dir-=2)for(int i=0;i<COUNT;i++){
            int j=dir==1?i:COUNT-1-i;
            if(i>=WIDTH)a[j]=max(a[j],a[j-dir*WIDTH]-GRADE);
            if(i%WIDTH!=0)a[j]=max(a[j],a[j-dir]-GRADE);
        }
    }
}
