package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;

import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.HarbourPlan.*;
import static java.lang.Math.*;

/** Live block audit for harbour_0..8. Each route meets the next on the
 * same measured floor, including its two endpoints. A roof height from
 * the heightmap cannot stand in for the street under a covered gallery. */
final class AtlasSmokeHarbour {
    private final ServerLevel level;
    private final HarbourPlan h;
    private int routes,passed,probes;
    private double worst;
    private static final double R=.299, STEP=.601;
    private static final int SEA=Relief.SEA;

    static void visit(ServerLevel level,String name){
        if(!name.startsWith("harbour_")||name.length()!=9)return;
        int id=name.charAt(8)-'0';
        if(id>=0&&id<ALL.length)new AtlasSmokeHarbour(level,ALL[id]).run();
    }
    private AtlasSmokeHarbour(ServerLevel level,HarbourPlan h){this.level=level;this.h=h;}

    private void run(){
        AtlasSmokeLaunch.verify(level,h);
        AtlasSmokeMole.verify(level,h);
        // The street end varies by town. Trace from the common promenade
        // to that support and require a return to exactly the same stone.
        new Walk("street",0,148).to(0,104).test(67,0);
        new Walk("pier",0,148).to(0,169).test(67,66);
        for(int i=-1;i<=1;i++){
            new Walk("quay"+i,-63,148+i).to(63,148+i).test(67,67);
            new Walk("merchant"+i,0,169).to(-27,169).to(-27,186+i).to(-36,186+i).test(66,67);
            new Walk("cutter"+i,0,169).to(29,169).to(29,179+i).to(37,179+i).test(66,67);
            new Walk("slip"+i,0,169).to(SLIP+i,169).to(SLIP+i,LIP).test(66,SEA+1.5);
        }
        arm(WEST);
        arm(EAST);
        log("HARBOUR_WALK id="+h.id+" pass="+(passed==routes)+" routes="+passed+"/"+routes+
                " probes="+probes+" maxStep="+worst);
        boolean open=water();
        log("HARBOUR id="+h.id+" pass="+(passed==routes&&open)+" routes="+passed+"/"+routes+
                " water="+open);
    }
    private void arm(int side){
        int u=side*63,end=h.end(side);
        // At the Twin Masts the rigging is tied down on the centre file.
        // Walk one file landward past the stay, then return to the plinth.
        int row=h.id==7?end-1:end;
        var w=new Walk(side<0?"west":"east",u,148);
        for(int v=152;v<=row;v++){
            int next=h.stem(side,v);
            if(next!=u){w.to(u,v).to(next,v);u=next;}
        }
        int clearance=side>0?3:switch(h.id){
            case 5 -> 7;                  // immediately outside the tower door
            case 0,4,8 -> 5;              // lantern with a slab skirt
            default -> 3;
        };
        int goal=h.tip(side)+side*clearance;
        w.to(u,row).to(goal,row).to(goal,end).test(67,67);
    }

    private void load(int x,int z){
        if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
    }
    private record At(int u,int v){}
    private final class Walk {
        final String part;
        final ArrayList<At> path=new ArrayList<>();
        Walk(String name,int u,int v){part=name;path.add(new At(u,v));}
        Walk to(int u,int v){
            var a=path.get(path.size()-1);
            if(a.u!=u&&a.v!=v)throw new IllegalArgumentException("diagonal "+part);
            if(a.u!=u||a.v!=v)path.add(new At(u,v));
            return this;
        }
        void test(double start,double expected){
            routes++;
            double finish=trace(1,start);
            double returnFrom=expected==0?finish:expected;
            double back=returnFrom==0?0:trace(-1,returnFrom);
            if(finish!=0&&abs(finish-returnFrom)<.001&&abs(start-back)<.001){passed++;return;}
            log("HARBOUR_GAP id="+h.id+" pass=false part="+part+" start="+path.get(0)+
                    " goal="+path.get(path.size()-1)+" expected="+start+"->"+expected+
                    " actual="+finish+" back="+back);
        }
        private double trace(int dir,double feet){
            int index=dir>0?0:path.size()-1;
            At a=path.get(index);
            int x=h.x(a.u,a.v),z=h.z(a.u,a.v);
            load(x,z);
            double y=support(x+.5,feet,z+.5);
            if(abs(y-feet)>.001)return blocked(dir,x+.5,feet,z+.5,y,"origin");
            for(index+=dir;index>=0&&index<path.size();index+=dir){
                At b=path.get(index);
                int tx=h.x(b.u,b.v),tz=h.z(b.u,b.v),dx=Integer.signum(tx-x),dz=Integer.signum(tz-z);
                while(x!=tx||z!=tz){
                    // Load the leading chunk before the player's toes cross a seam.
                    load(x+dx,z+dz);
                    for(int j=1;j<=8;j++){
                        double px=x+.5+dx*j*.125,pz=z+.5+dz*j*.125;
                        double next=support(px,y,pz);
                        if(next==0||abs(y-next)>STEP)return blocked(dir,px+dx*R,y,pz+dz*R,next,"step");
                        worst=max(worst,abs(y-next));
                        y=next;
                    }
                    x+=dx;z+=dz;
                }
            }
            return y;
        }
        private double blocked(int dir,double x,double y,double z,double next,String why){
            int bx=(int)floor(x),bz=(int)floor(z),by=(int)floor(y);
            log("HARBOUR_BLOCKED id="+h.id+" part="+part+" dir="+dir+" reason="+why+
                    " uv="+h.u(bx,bz)+","+h.v(bx,bz)+" xyz="+x+","+y+","+z+
                    " support="+next+" "+blocks(bx,by,bz));
            return 0;
        }
    }

    // Both directions sample the real stair treads, not an orientation
    // flag. Clear the taller of the previous and next head positions too.
    private double support(double x,double feet,double z){
        probes++;
        var sole=new AABB(x-R,feet-.602,z-R,x+R,feet+.602,z+R);
        double base=0;
        for(var shape:level.getBlockCollisions(null,sole))for(var b:shape.toAabbs())
            if(b.intersects(sole))base=max(base,b.maxY);
        if(abs(base-feet)>STEP)return base;
        var body=new AABB(x-R,base+.001,z-R,x+R,max(feet,base)+1.799,z+R);
        return level.getBlockCollisions(null,body).iterator().hasNext()||level.containsAnyLiquid(body)?0:base;
    }

    private String blocks(int x,int y,int z){
        return "below="+level.getBlockState(new BlockPos(x,y-1,z))+
                " feet="+level.getBlockState(new BlockPos(x,y,z))+
                " head="+level.getBlockState(new BlockPos(x,y+1,z));
    }

    // A waterlogged bollard or submerged step must fail even though the
    // fluid tag says water. Verify the whole advertised channel, not only
    // the centreline. The 5 x 5 pocket at the slip shares its east edge.
    private boolean water(){
        int bad=0,count=0;
        var pos=new BlockPos.MutableBlockPos();
        for(int v=176;v<=247;v++)for(int u=v>LIP&&v<=LIP+5?SLIP-2:-12;u<=20;u++){
            int x=h.x(u,v),z=h.z(u,v);
            load(x,z);
            count++;
            boolean source=true;
            for(int y=SEA-1;y<=SEA;y++){
                var water=level.getFluidState(pos.set(x,y,z));
                source&=water.is(FluidTags.WATER)&&water.isSource();
            }
            var tube=new AABB(x,SEA-1,z,x+1,SEA+3.25,z+1);
            var air=new AABB(x,SEA+1,z,x+1,SEA+3.25,z+1);
            if(source&&!level.getBlockCollisions(null,tube).iterator().hasNext()&&!level.containsAnyLiquid(air))continue;
            if(++bad<=3)log("HARBOUR_BLOCKED id="+h.id+" part=channel uv="+u+","+v+
                    " xyz="+x+","+SEA+","+z+" source="+source+" "+blocks(x,SEA,z));
        }
        // Launch two blocks beyond the lip, swing a loaded boat through
        // a half-turn and leave on the fairway side of the landing.
        double r=EntityType.BOAT.getWidth()/2.+.001;
        int turn=0;
        for(int k=0;k<=32;k++){
            double a=k*PI/32,du=1.5*(1-cos(a)),dv=1.5*sin(a);
            double x=h.x(SLIP,LIP+2)+.5+h.ux*du+h.vx*dv;
            double z=h.z(SLIP,LIP+2)+.5+h.uz*du+h.vz*dv;
            var boat=new AABB(x-r,SEA+.5,z-r,x+r,SEA+3.25,z+r);
            if(level.getBlockCollisions(null,boat).iterator().hasNext()){
                log("HARBOUR_BLOCKED id="+h.id+" part=turn k="+k+" xyz="+x+","+(SEA+1)+","+z);
                break;
            }
            turn++;
        }
        boolean open=bad==0&&turn==33;
        log("HARBOUR_WATER id="+h.id+" pass="+open+" columns="+count+" blocked="+bad+
                " turn="+turn+"/33 launch="+h.x(SLIP,LIP+2)+","+(SEA+1)+","+h.z(SLIP,LIP+2));
        return open;
    }
}
