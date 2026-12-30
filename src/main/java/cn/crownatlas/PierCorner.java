package cn.crownatlas;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** A few short, reversible paths on the flat part of a pier. The path
 * ends on the next surveyed leg, never beyond the next stop. */
final class PierCorner {
    private PierCorner(){}
    private static final int[] DX={1,1,0,-1,-1,-1,0,1},DZ={0,1,1,1,0,-1,-1,-1};
    enum Result { NORMAL, ACTIVE, THROUGH }
    interface Free { boolean clear(Vec3 start,Vec3 end); }

    // Continuous box sweep. A few point samples can step past the corner
    // of a crate or a missing plank, especially on diagonal approaches.
    static boolean touches(Vec3 a,Vec3 b,double x,double z,double radius){
        if(x<min(a.x,b.x)-radius||x>max(a.x,b.x)+radius||
                z<min(a.z,b.z)-radius||z>max(a.z,b.z)+radius)return false;
        double dx=b.x-a.x,dz=b.z-a.z;
        return abs((x-a.x)*dz-(z-a.z)*dx)<=radius*(abs(dx)+abs(dz));
    }
    interface Floor { boolean flat(int x,int z); }
    static boolean supported(Vec3 a,Vec3 b,Floor floor){
        // Check the entire width, not just the highest corner underfoot.
        for(int x=(int)Math.floor(min(a.x,b.x)-.36);x<=Math.floor(max(a.x,b.x)+.36);x++)
            for(int z=(int)Math.floor(min(a.z,b.z)-.36);z<=Math.floor(max(a.z,b.z)+.36);z++)
                if(touches(a,b,x+.5,z+.5,.86)&&!floor.flat(x,z))return false;
        return true;
    }

    static Vec3[] route(Vec3 from,Vec3 turn,Vec3 next,Free free){
        if(abs(from.y-turn.y)>.01||turn.y!=next.y)return null;
        Vec3 d=next.subtract(turn);
        double span=d.horizontalDistance();
        if(span<.99)return null;
        Vec3 out=d.scale(1/span);
        Vec3 land=turn.add(out.scale(min(2.6,span)));
        if(!free.clear(land,land))return null;
        if(free.clear(from,land))return new Vec3[]{land};
        // Straight approach past a bystander. Keep both the front and
        // rear approaches open if one flank is a mooring post.
        for(int side=1;side>=-1;side-=2){
            var edge=turn.add(-out.z*1.65*side,0,out.x*1.65*side);
            if(free.clear(from,edge)&&free.clear(edge,land))return new Vec3[]{edge,land};
        }
        // The second salt lamp is a single plank from the fork, between
        // two stacks of timber. Try the eight neighbouring plank centres
        // in both directions. Never cross the occupied middle, never go
        // beyond the ring to search another berth.
        Vec3[] ring=new Vec3[8];
        boolean[] start=new boolean[8],end=new boolean[8],link=new boolean[8];
        for(int i=0;i<8;i++){
            ring[i]=turn.add(DX[i],0,DZ[i]);
            start[i]=free.clear(from,ring[i]);end[i]=free.clear(ring[i],land);
        }
        for(int i=0;i<8;i++)link[i]=free.clear(ring[i],ring[(i+1)&7]);
        double best=Double.POSITIVE_INFINITY;
        int first=0,dir=0,count=0;
        for(int i=0;i<8;i++)if(start[i])for(int step=-1;step<=1;step+=2){
            double cost=from.distanceTo(ring[i]);
            for(int n=0;n<8;n++,cost+=1){
                int j=(i+step*n)&7;
                if(end[j]&&cost+ring[j].distanceTo(land)<best){
                    best=cost+ring[j].distanceTo(land);first=i;dir=step;count=n+1;
                }
                if(!link[step>0?j:(j+7)&7])break;
            }
        }
        if(count>0){
            Vec3[] path=new Vec3[count+1];
            for(int i=0;i<count;i++)path[i]=ring[(first+dir*i)&7];
            path[count]=land;
            return path;
        }
        return null;
    }
}
