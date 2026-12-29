package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/**
 * The two flank streets and the rear lane keep the grade of the neighbourhood.
 * The working floor inside the yard is level. Fit its edge to the street with
 * a bevel, a step or a parapet. A few loading stairs also cut through the
 * retaining wall. They end before the two outer, continuous walking files.
 */
final class CourtBoundary {
    private CourtBoundary(){}

    // Surveyed openings in the existing courts. The sign of side is the local
    // U direction; rise is measured in half courses looking out of the yard.
    record Flight(int city,int kind,int side,int centre,int rise) {
        String key(){return city+"_"+kind+(side<0?"_l":"_r");}
    }
    static final java.util.List<Flight> FLIGHTS=java.util.List.of(
        new Flight(53,3,1,-2,-4),
        new Flight(76,3,-1,0,-4),
        new Flight(86,2,1,8,-6),
        new Flight(104,3,1,-12,-6),
        new Flight(115,3,1,-1,-4),
        new Flight(129,1,1,0,6),
        new Flight(129,1,-1,0,-5),
        new Flight(139,3,-1,-3,4),
        new Flight(144,1,1,-2,-5),
        new Flight(144,1,-1,-7,6),
        new Flight(144,3,-1,6,6)
    );
    private record Masonry(Block body,Block pier,Block coping,Block step){}
    private static Masonry local(Tradition style){
        return switch(style){
            case RED -> new Masonry(STONE_BRICKS,BRICKS,POLISHED_ANDESITE,STONE_BRICK_STAIRS);
            case FIR -> new Masonry(STONE_BRICKS,POLISHED_DIORITE,POLISHED_DIORITE,POLISHED_DIORITE_STAIRS);
            case RIVER -> new Masonry(STONE_BRICKS,STRIPPED_DARK_OAK_LOG,SPRUCE_PLANKS,SPRUCE_STAIRS);
            case BAY -> new Masonry(CUT_SANDSTONE,POLISHED_DIORITE,SMOOTH_SANDSTONE,SMOOTH_SANDSTONE_STAIRS);
            case GRAIN -> new Masonry(STONE_BRICKS,STRIPPED_SPRUCE_LOG,MUD_BRICKS,MUD_BRICK_STAIRS);
            case IRON -> new Masonry(DEEPSLATE_BRICKS,POLISHED_ANDESITE,DEEPSLATE_BRICKS,DEEPSLATE_BRICK_STAIRS);
            case FROST -> new Masonry(COBBLED_DEEPSLATE,STRIPPED_SPRUCE_LOG,SPRUCE_PLANKS,SPRUCE_STAIRS);
            case MAPLE -> new Masonry(MUD_BRICKS,STRIPPED_MANGROVE_LOG,POLISHED_GRANITE,MUD_BRICK_STAIRS);
            case SAND -> new Masonry(CUT_SANDSTONE,CUT_RED_SANDSTONE,SMOOTH_SANDSTONE,SMOOTH_SANDSTONE_STAIRS);
        };
    }
    static void build(RelicSite s,int kind){
        if(s.z1>9||s.z2< -14||s.x2< -15||s.x1>15)return;
        boolean bellCorner=s.variant==104&&kind==3;
        Masonry m=local(s.tradition());
        for(int side=-1;side<=1;side++){
            Flight flight=null;
            if(side!=0)for(Flight a:FLIGHTS){
                if(a.city==s.variant&&a.kind==kind&&a.side==side){flight=a;break;}
            }
            if(flight!=null)stair(s,m,flight);
            // The corners belong to the flank, including the landing of
            // the bell foundry. The rear edge stops short at either end.
            for(int t=side==0?-12:-13;t<=(side==0?12:9);t++){
                // Keep the rear file of the corner landing level with the
                // deck. Its guard returns one block further out, below.
                if(side==0&&bellCorner&&t>=11)continue;
                int x=side==0?t:side*13,z=side==0?-13:t;
                if(!s.owns(x,z))continue;
                int distance=flight==null?100:abs(t-flight.centre);
                if(distance<=1)continue;
                int dx=side,dz=side==0?-1:0;
                int base=s.workingLevel.applyAsInt(z);
                int h=s.pavedHalf(x+dx,z+dz)-2*base;
                if(side!=0&&t==-13){
                    int rear=s.pavedHalf(x,z-1)-2*base;
                    if(abs(rear)>abs(h))h=rear;
                }
                if(h==0)continue;
                // Probe only this chunk. Preserve every workshop fitting,
                // post, lintel and roof. Exposed substructure is safe to
                // dress even below a column.
                Block old=s.local(x,base,z).getBlock();
                if(!pavement(old))continue;
                boolean pier=distance==2||t==-13||t==9||
                    floorMod(t+s.variant+kind,5+(s.variant&1))==0;
                if(h< -2){
                    int low=floorDiv(h,2);
                    for(int y=low;y<0;y++)s.put(x,base+y,z,pier?m.pier:m.body);
                }
                int top=base+max(0,(h+1)/2);
                boolean clear=true;
                for(int y=base+1;y<=max(base+3,top+2);y++)if(!s.local(x,y,z).isAir()){clear=false;break;}
                if(!clear)continue;
                if(abs(h)<=2){
                    // Leave the two files meeting the graded front apron
                    // at their original hand-off height.
                    if(side!=0&&(t==9||t==-13))continue;
                    int outside=side==0?3:side==1?6:9;
                    Direction out=side==0?Direction.NORTH:side>0?Direction.EAST:Direction.WEST;
                    if(abs(h)==1)
                        s.put(x,base+(h>0?1:0),z,SlopingStreet.ramp(m.coping,max(0,h),h<0?outside:15-outside,s.turn()));
                    else s.stair(x,base+(h>0?1:0),z,m.step,h>0?out:out.getOpposite());
                    continue;
                }
                // Always an unbroken foundation. The backing course and
                // cap are deliberately distinct from the ground cover.
                s.column(x,z,base,top,pier?m.pier:m.body);
                s.put(x,top+1,z,pier?m.coping:StreetPaving.half(m.coping));
                if(distance==2&&s.local(x,top+3,z).isAir())s.put(x,top+2,z,LANTERN);
            }
        }
    }
    private static boolean pavement(Block a){
        return a==CUT_SANDSTONE||a==STONE_BRICKS||a==POLISHED_DIORITE||a==DEEPSLATE_BRICKS||
            a==MUD_BRICKS||a==COBBLESTONE||a==BRICKS||a==PACKED_MUD||a==ANDESITE||a==COARSE_DIRT||a==TUFF;
    }
    private static void stair(RelicSite s,Masonry m,Flight f){
        Direction uphill=f.side*f.rise>0?Direction.EAST:Direction.WEST;
        // The bell foundry's flight is also the corner of the square.
        // Return its cheek along the open end so the top tread does not
        // expose a sheer drop to the rear service lane.
        if(f.city==104&&f.kind==3){
            for(int i=-2;i<2;i++){
                int u=f.side*(13+i),y=-max(0,i);
                if(!s.owns(u,-14))continue;
                s.column(u,-14,s.ground(u,-14),y,i==0?m.pier:m.body);
                s.put(u,1+y,-14,i==0?m.coping:StreetPaving.half(m.coping));
            }
        }
        for(int z=f.centre-1;z<=f.centre+1;z++)for(int i=0;i<3;i++){
            int x=f.side*(13+i);
            if(!s.owns(x,z))continue;
            // Dig out the high lane before laying an enclosed stair, and
            // support the projecting end when the lane is downhill.
            int y=f.rise>0?min(i+1,(f.rise+1)/2):max(-i,f.rise/2);
            int left=abs(f.rise)-i*2;
            s.floor(x,y,z,m.body);
            if(left>=2)s.stair(x,y,z,m.step,uphill);
            else if(left==1){
                // A half landing is a continuous return, not a full drop
                // after the low half of the previous stair.
                int mask=f.side==1?6:9;
                int half=f.rise>0?f.rise:2*y;
                s.put(x,y,z,SlopingStreet.ramp(m.coping,half,f.rise>0?15-mask:mask,s.turn()));
            }else s.put(x,y,z,m.coping);
        }
    }
}
