package cn.crownatlas;

import java.util.function.IntBinaryOperator;
import static java.lang.Math.*;

/**
 * The entry turns at the lower end of the yard. Rather than running the
 * foundation to the kerb, grade the apron between four surveyed edges.
 * All heights are half blocks relative to the court datum. Work entirely
 * in the frame of the yard, including the four bits of the corner mask.
 */
final class CourtLanding {
    static final int LEFT=-17, RIGHT=14, TOP=10, FOOT=15;
    private static final int WIDTH=RIGHT-LEFT+3;
    private final int[] bed=new int[WIDTH*(FOOT-TOP+3)];
    private static int index(int u,int v){return (v-TOP+1)*WIDTH+u-LEFT+1;}
    CourtLanding(IntBinaryOperator pavedHalf){
        // Only three edges are immovable. The yard at v=9 is already
        // paved at its datum, except at the ends of its retaining wall.
        double[] h=new double[bed.length];
        for(int v=TOP-1;v<=FOOT+1;v++)for(int u=LEFT-1;u<=RIGHT+1;u++){
            int i=index(u,v);
            if(u==LEFT-1||u==RIGHT+1||v==FOOT+1||v==TOP-1&&abs(u)>13){
                h[i]=pavedHalf.applyAsInt(u,v);
            }
        }
        for(int u=LEFT;u<=RIGHT;u++){
            double a=h[index(u,TOP-1)],b=h[index(u,FOOT+1)];
            for(int v=TOP;v<=FOOT;v++)
                h[index(u,v)]=a+(b-a)*(v-TOP+1)/(FOOT-TOP+2.);
        }
        for(int k=0;k<12;k++)for(int v=TOP;v<=FOOT;v++)
            for(int u=LEFT+((v+k)&1);u<=RIGHT;u+=2){
                int i=index(u,v);
                h[i]=.25*(h[i-1]+h[i+1]+h[i-WIDTH]+h[i+WIDTH]);
            }
        for(int i=0;i<h.length;i++)bed[i]=(int)round(h[i]);

        // Project onto the half-block rise limit. A sharp corner where the
        // outside street climbs four metres in three is a retaining wall,
        // never a hidden step across the working area of the ramp.
        for(int v=TOP;v<=FOOT;v++)for(int u=LEFT;u<=RIGHT;u++){
            int x=half(LEFT-1,v),y=half(RIGHT+1,v),z=half(u,FOOT+1);
            int l=u-LEFT+1,r=RIGHT-u+1,d=FOOT+1-v;
            int low=max(x-l,max(y-r,z-d)),high=min(x+l,min(y+r,z+d));
            int i=index(u,v);
            bed[i]=max(low,min(high,bed[i]));
        }
        // Upper envelope on the finite apron, without pulling on the
        // threshold. Two directional scans propagate each local maximum.
        for(int sense : new int[]{1,-1}){
            for(int a=0;a<=FOOT-TOP;a++)for(int b=0;b<=RIGHT-LEFT;b++){
                int i=index(sense>0?LEFT+b:RIGHT-b,sense>0?TOP+a:FOOT-a);
                if(a>0)bed[i]=max(bed[i],bed[i-sense*WIDTH]-1);
                if(b>0)bed[i]=max(bed[i],bed[i-sense]-1);
            }
        }
        // At the outer end of a retaining wall the raised apron and
        // the lower side pavement meet. Keep the return within one
        // half course of the side pavement without moving its pier.
        for(int side=-1;side<=1;side+=2)if(wall(13*side)){
            int i=index(14*side,TOP);
            bed[i]=min(bed[i],bed[i-WIDTH]+1);
        }
    }
    boolean wall(int u){
        if(abs(u)>13)return false;
        int h=half(u,TOP);
        return abs(h)>1||abs(u)==13&&h==-1&&half(u+Integer.signum(u),TOP)<h;
    }
    int half(int u,int v){return bed[index(u,v)];}
    private boolean lower(int i,int a,int b){
        return min(bed[i+a],min(bed[i+b],bed[i+a+b]))<bed[i];
    }
    int mask(int u,int v){
        int i=index(u,v);
        int corners=(lower(i,-1,-WIDTH)?1:0)|(lower(i,1,-WIDTH)?2:0)|
                    (lower(i,1,WIDTH)?4:0)|(lower(i,-1,WIDTH)?8:0);
        if(v==TOP&&abs(u)<=14){
            // Where the yard or side paving is already half a block
            // higher, do not drop the two touching corners again.
            if(bed[i-WIDTH]==bed[i]+1)corners&=12;
            // Keep the outer corner of the last yard tile level with
            // the return. Its inner corner can still slope to the yard.
            if(abs(u)==13&&bed[i]==1&&bed[i+Integer.signum(u)]>1)
                corners&=u<0?14:13;
        }
        return corners;
    }
    // A cut is four base-3 digits in NW, NE, SE, SW order. Each digit
    // lowers that corner by a quarter. Keep heights relative to the yard.
    private static final int[] OFFSET={0,1,WIDTH+1,WIDTH},SIDE={-WIDTH,1,WIDTH,-1},WEIGHT={1,3,9,27};
    private static final int[] PREVIOUS={1,WIDTH,WIDTH-1,WIDTH+1};
    private final int[] course=new int[bed.length],cut=new int[bed.length];
    int course(int x,int z){return course[index(x,z)];}
    int cut(int x,int z){return cut[index(x,z)];}
    private int corner(int i,int k){return 2*bed[i]-cut[i]/WEIGHT[k&3]%3;}
    private static int clamp(int n,int lo,int hi){return max(lo,min(n,hi));}

    CourtLanding(IntBinaryOperator pavedHalf,IntBinaryOperator rim){
        this(pavedHalf);
        int[] lo=new int[bed.length],hi=new int[bed.length],goal=new int[bed.length];
        java.util.Arrays.fill(goal,Integer.MIN_VALUE);
        boolean[] open=new boolean[bed.length];
        for(int z=TOP-1;z<=FOOT+1;z++)for(int x=LEFT-1;x<=RIGHT+1;x++){
            int i=index(x,z);
            if(x<LEFT||x>RIGHT||z<TOP||z>FOOT){
                if(z!=TOP-1||abs(x)>13)cut[i]=rim.applyAsInt(x,z);
                continue;
            }
            course[i]=bed[i];
            if((z==TOP&&wall(x))||(z==14&&(x==-8||x==9))){
                if(mask(x,z)==15)course[i]--;
                continue;
            }
            open[i]=true;
        }
        // Fit the two ends of each exposed edge to the actual paving.
        // Do not move an entrance by more than one half-course.
        for(int z=TOP;z<=FOOT;z++)for(int x=LEFT;x<=RIGHT;x++){
            int i=index(x,z);
            if(!open[i])continue;
            int l=bed[i]-1,h=bed[i]+1,a=100,b=-100;
            for(int k=0;k<4;k++){
                if(!(k==0&&z==TOP||k==1&&x==RIGHT||k==2&&z==FOOT||k==3&&x==LEFT))continue;
                int t=i+SIDE[k],p=corner(t,k+3),q=corner(t,k+2);
                a=min(a,min(p,q));b=max(b,max(p,q));
                int peak=max(max(p,q),max(corner(t,k),corner(t,k+1)));
                l=max(l,floorDiv(peak-1,2));h=min(h,floorDiv(peak+3,2));
                int j=i+OFFSET[k],m=i+OFFSET[(k+1)&3];
                goal[j]=max(goal[j],p);goal[m]=max(goal[m],q);
            }
            lo[i]=max(l,floorDiv(b-1,2));hi[i]=min(h,floorDiv(a+4,2));
            course[i]=clamp(clamp(bed[i],floorDiv(b+1,2),floorDiv(a+2,2)),lo[i],hi[i]);
        }
        // Project from both ends, first including the diagonal neighbour.
        // At a steep return, the last pair of passes protects the walk.
        for(int pass=0;pass<4;pass++)for(int s=1;s>=-1;s-=2)
            for(int j=index(LEFT,TOP);j<=index(RIGHT,FOOT);j++){
                int i=s==1?j:index(LEFT,TOP)+index(RIGHT,FOOT)-j;
                if(!open[i])continue;
                for(int k=0;k<(pass<2?4:2);k++){
                    int n=i-s*PREVIOUS[k];
                    if(!open[n])continue;
                    if((pass&1)==0)course[i]=max(lo[i],min(course[i],course[n]+1));
                    else course[i]=min(hi[i],max(course[i],course[n]-1));
                }
            }
        // A shared vertex takes the lowest of the touching courses.
        // Limit the drop locally only when two opposite corners are
        // further apart than the available half-course on this block.
        for(int z=TOP;z<=FOOT+1;z++)for(int x=LEFT;x<=RIGHT+1;x++){
            int v=index(x,z),low=-100,high=100;
            for(int off:OFFSET)if(open[v-off]){
                int q=2*course[v-off];low=max(low,q-2);high=min(high,q);
            }
            int wish=goal[v]==Integer.MIN_VALUE?high:goal[v];
            if(low<=high)wish=clamp(wish,low,high);
            for(int k=0;k<4;k++){
                int i=v-OFFSET[k];
                if(!open[i])continue;
                // At an exceptionally steep return the uphill and
                // downhill halves cannot meet. Match both ends of the
                // same run to form one kerb along it, not a saw tooth.
                int q=2*course[i],next=v-OFFSET[k^3];
                int target=low>high&&goal[v]==Integer.MIN_VALUE&&open[next]?2*course[next]:wish;
                int value=clamp(target,q-2,q);
                if(z==TOP){
                    int edge=corner(i-WIDTH,3-k);
                    value=clamp(clamp(value,edge-2,edge+2),q-2,q);
                }
                cut[i]+=(q-value)*WEIGHT[k];
            }
        }
    }
}
