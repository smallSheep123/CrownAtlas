package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Routes.DX;
import static cn.crownatlas.Routes.DZ;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A narrow verge between the five-file avenues and the first facades.
 * Compute positions on the completed street plan once per city. Every
 * piece lies on a single line parallel to its street, including brackets. */
final class StreetFurniture {
    private static final ConcurrentHashMap<Integer,Streetscape> plans=new ConcurrentHashMap<>();
    private record Streetscape(List<Piece> pieces,List<StreetSpan> spans){}
    private enum Use { LAMP, SEAT, GOODS, PLANTER }
    private record Piece(int x,int z,int dx,int dz,int side,int key,Use use){
        int x(int i){return x+dx*i;}
        int z(int i){return z+dz*i;}
        int reach(){return use==Use.PLANTER?0:use==Use.SEAT?2:1;}
    }
    private StreetFurniture(){}
    // Used by the pocket planner before it fills smaller spaces. The same
    // immutable plan is reused when rendering intersecting chunks.
    static void reserve(SettlementPlan plan,boolean[] blocked){
        var fixtures=plans.computeIfAbsent(plan.t.id(),id->place(plan));
        int r=plan.streets.r,x=plan.t.x(),z=plan.t.z();
        for(var m:fixtures.pieces){
            int span=m.reach();
            CityPlanting.reserve(blocked,r,m.x-x,m.z-z,abs(m.dx)*span,abs(m.dz)*span);
        }
        for(var bridge:fixtures.spans){
            boolean east=(bridge.turn()&1)==0;
            CityPlanting.reserve(blocked,r,bridge.x()-x,bridge.z()-z,
                    east?bridge.radius():1,east?1:bridge.radius());
        }
    }
    static void paint(Painter p,SettlementPlan plan){
        if(plan.streets==null||plan.forum==null)return;
        int x=plan.t.x(),z=plan.t.z(),r=plan.streets.r;
        if(!p.intersects(x-r,z-40,x+r,z+40)&&!p.intersects(x-40,z-r,x+40,z+r))return;
        var fixtures=plans.computeIfAbsent(plan.t.id(),id->place(plan));
        for(var span:fixtures.spans)span.paint(p,plan.land);
        for(var m:fixtures.pieces){
            int span=m.reach(),hx=abs(m.dx)*span,hz=abs(m.dz)*span;
            if(!p.intersects(m.x-hx,m.z-hz,m.x+hx,m.z+hz))continue;
            // Resolve every column even when an adjacent worker owns it.
            // This avoids half benches where the cross-slope changes.
            int low=Integer.MAX_VALUE,high=Integer.MIN_VALUE;
            boolean dry=true;
            for(int i=-span;i<=span;i++){
                var c=p.cell(m.x(i),m.z(i));
                if(c.water()||c.road()||c.step()||c.span()||c.quay()){dry=false;break;}
                low=min(low,c.y());high=max(high,c.y());
            }
            if(!dry||high-low>1)continue;
            switch(m.use){
                case LAMP -> lamp(p,m,plan.land);
                case SEAT -> bench(p,m,high,plan.land);
                case GOODS -> goods(p,m,plan.land);
                case PLANTER -> flower(p,m,0,plan.land);
            }
        }
    }

    private static Streetscape place(SettlementPlan plan){
        var c=plan.streets.city;
        List<Piece> pieces=new ArrayList<>();
        List<StreetSpan> spans=new ArrayList<>();
        // Start with the trade gate. Other spans are placed only where
        // both kerbs are unoccupied, never in palace or court grounds.
        int count=c.capital()?3:c.rank==CityPlan.Rank.CITY?2:1;
        for(int j=0;j<4&&spans.size()<count;j++){
            int d=(plan.forum.gate+j)&3;
            var span=StreetSpan.find(plan,d);
            if(span!=null)spans.add(span);
        }
        for(int d=0;d<4;d++)for(int side=-1;side<=1;side+=2){
            int dx=DX[d],dz=DZ[d];
            // Opposite verges stagger their lights and leave sight lines
            // open across the carriageway. Move a few paces past a door.
            for(int slot=0; ;slot++){
                int target=35+slot*15+(side>0?7:0);
                if(target>c.radius[d]-18)break;
                int key=SettlementPlan.mix(plan.seed,side*(d+1),slot);
                boolean light=(slot+(side>0?1:0))%2==0;
                Use purpose=light?Use.LAMP:key%5==0?Use.PLANTER:
                    d==plan.forum.gate||key%3==0?Use.GOODS:Use.SEAT;
                int reach=purpose==Use.SEAT?2:purpose==Use.PLANTER?0:1;
                boolean done=false;
                for(int at=0;at<9&&!done;at++){
                    int offset=at%2==0?at/2:-(at+1)/2;
                    for(int lane=0;lane<3;lane++){
                        int dist=6+(lane+(light?0:1))%3;
                        int shift=plan.streets.offset(d,target+offset)-side*dist;
                        int u=dx*(target+offset)-dz*shift;
                        int v=dz*(target+offset)+dx*shift;
                        boolean free=true;
                        for(var span:spans)if(span.near(plan.t.x()+u,plan.t.z()+v,reach)){
                            free=false;break;
                        }
                        for(int i=-reach;i<=reach;i++)
                            if(!vacant(plan,u+i*dx,v+i*dz)){free=false;break;}
                        if(!free)continue;
                        pieces.add(new Piece(plan.t.x()+u,plan.t.z()+v,dx,dz,side,key,purpose));
                        done=true;break;
                    }
                }
            }
        }
        return new Streetscape(List.copyOf(pieces),List.copyOf(spans));
    }

    static boolean vacant(SettlementPlan p,int x,int z){
        var c=p.streets.city;
        if(max(abs(x),abs(z))<=30||
                c.reserved(x,z)||c.wall(x,z)>=-20||p.streets.street(x,z)!=0||p.forum.tile(x,z)!=0)return false;
        for(var yard:p.streets.courts)if(abs(x-yard.x())<=18&&abs(z-yard.z())<=18)return false;
        for(var lot:p.plots){
            int u=x+p.t.x()-lot.x(),v=z+p.t.z()-lot.z();
            int dx=DX[lot.face()],dz=DZ[lot.face()];
            int across=abs(u*dz-v*dx),along=u*dx+v*dz;
            if(across<=lot.a()+2&&abs(along)<=lot.b()+2)return false;
            if(across<=3&&along>=lot.b()&&along<=lot.b()+lot.approach()+2)return false;
        }
        return true;
    }

    private static Block foot(Tradition style){
        return switch(style){
            case RED -> BRICKS;
            case FIR -> CHISELED_QUARTZ_BLOCK;
            case RIVER -> STRIPPED_DARK_OAK_WOOD;
            case IRON -> POLISHED_BLACKSTONE_BRICKS;
            case FROST -> POLISHED_DEEPSLATE;
            case BAY -> CUT_SANDSTONE;
            case SAND -> CHISELED_SANDSTONE;
            case MAPLE -> MUD_BRICKS;
            case GRAIN -> STRIPPED_OAK_WOOD;
        };
    }
    private static void lamp(Painter p,Piece m,Tradition style){
        int x=m.x,z=m.z,y=p.ground(x,z);
        p.set(x,y+1,z,foot(style));
        if(style==Tradition.FROST||style==Tradition.IRON){
            // A hot core behind cast-iron cheeks, without open fire.
            p.set(x,y+2,z,CHISELED_POLISHED_BLACKSTONE);
            p.set(x,y+3,z,SHROOMLIGHT);
            p.set(x,y+4,z,style==Tradition.IRON?ORANGE_STAINED_GLASS:OCHRE_FROGLIGHT);
            for(int i=-1;i<=1;i+=2){
                int u=m.x(i),v=m.z(i);
                p.set(u,y+2,v,POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(HORIZONTAL_FACING,dir(-m.dx*i,-m.dz*i)).setValue(HALF,net.minecraft.world.level.block.state.properties.Half.TOP));
                p.set(u,y+3,v,IRON_BARS.defaultBlockState().setValue(m.dx!=0?(i*m.dx>0?WEST:EAST):(i*m.dz>0?NORTH:SOUTH),true));
            }
            return;
        }
        Block pole=switch(style){
            case MAPLE -> MANGROVE_FENCE;
            case FIR -> BIRCH_FENCE;
            case SAND -> SANDSTONE_WALL;
            case BAY -> WARPED_FENCE;
            default -> DARK_OAK_FENCE;
        };
        Block beam=switch(style){
            case FIR -> WAXED_OXIDIZED_CUT_COPPER;
            case MAPLE -> MANGROVE_PLANKS;
            case BAY -> WARPED_PLANKS;
            case SAND -> CUT_RED_SANDSTONE;
            case RIVER -> SPRUCE_PLANKS;
            default -> DARK_OAK_PLANKS;
        };
        int high=y+(style==Tradition.FIR?6:5);
        p.box(x,y+2,z,x,high-1,z,pole);
        p.set(x,high,z,beam);
        int i=(m.key&1)==0?-1:1;
        p.set(m.x(i),high,m.z(i),beam);
        p.set(m.x(i),high-1,m.z(i),CHAIN);
        p.set(m.x(i),high-2,m.z(i),(style==Tradition.FIR?SOUL_LANTERN:LANTERN).defaultBlockState().setValue(HANGING,true));
        if(style==Tradition.MAPLE||style==Tradition.RIVER){
            p.set(m.x(-i),high,m.z(-i),beam);
            p.set(m.x(-i),high-1,m.z(-i),LANTERN.defaultBlockState().setValue(HANGING,true));
        }
        p.set(x,high+1,z,style==Tradition.RED?BRICK_SLAB:style==Tradition.GRAIN?OAK_SLAB:POLISHED_ANDESITE_SLAB);
    }
    private static Direction dir(int dx,int dz){
        return dx>0?Direction.EAST:dx<0?Direction.WEST:dz>0?Direction.SOUTH:Direction.NORTH;
    }
    private static void bench(Painter p,Piece m,int y,Tradition style){
        Block stair=switch(style){
            case SAND,BAY -> SMOOTH_SANDSTONE_STAIRS;
            case MAPLE -> MANGROVE_STAIRS;
            case RIVER,FROST -> SPRUCE_STAIRS;
            default -> DARK_OAK_STAIRS;
        };
        var seat=stair.defaultBlockState().setValue(HORIZONTAL_FACING,dir(m.dz*m.side,-m.dx*m.side));
        for(int i=-1;i<=1;i++){
            int x=m.x(i),z=m.z(i);
            if(p.ground(x,z)<y)p.set(x,y,z,foot(style));
            p.set(x,y+1,z,seat);
        }
        flower(p,m,-2,style);flower(p,m,2,style);
    }
    private static void flower(Painter p,Piece m,int i,Tradition style){
        int x=m.x(i),z=m.z(i),y=p.ground(x,z);
        p.set(x,y+1,z,foot(style));
        p.set(x,y+2,z,switch(style){
            case MAPLE,RED -> POTTED_RED_TULIP;
            case IRON,FROST -> POTTED_FERN;
            case BAY,RIVER -> POTTED_BLUE_ORCHID;
            case SAND -> POTTED_CACTUS;
            case FIR -> POTTED_WHITE_TULIP;
            case GRAIN -> POTTED_DANDELION;
        });
    }
    private static void goods(Painter p,Piece m,Tradition style){
        int y=p.ground(m.x,m.z);
        p.set(m.x,y+1,m.z,BARREL.defaultBlockState().setValue(FACING,Direction.UP));
        p.set(m.x,y+2,m.z,m.key%2==0?FLOWER_POT:LANTERN);
        int i=(m.key&1)==0?-1:1;
        int x=m.x(i),z=m.z(i);
        p.set(x,p.ground(x,z)+1,z,switch(style){
            case GRAIN -> HAY_BLOCK;
            case FIR,RED -> WHITE_WOOL;
            case IRON -> COAL_BLOCK;
            case MAPLE,SAND -> MELON;
            case RIVER,BAY -> COMPOSTER;
            case FROST -> SPRUCE_LOG;
        });
    }
}
