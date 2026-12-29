package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.HouseFrame.*;

/** One plot at a time. The only horizontal plane shared by two
 * buildings is the street between their gates. */
final class HouseHall {
    final HouseFrame f;
    final int a,b,eave,porch,hip;
    final Use use,programme;
    final HouseRoofline streetHouse;
    final boolean upper,ridgeV,publicDoor,third,low;
    static final int[] BOTH={-1,1};

    HouseHall(HouseFrame f,Use use,int halfWidth,int halfDepth,int floors,boolean ridgeV){
        this.f=f;programme=use;
        if(use==Use.ACADEMY||use==Use.ARMOURY)use=Use.HALL;
        this.use=use;a=halfWidth;b=halfDepth;upper=floors>1;third=floors>2;
        eave=5*floors;
        this.ridgeV=switch(f.tradition){
            case RED,FIR -> use==Use.HALL||use==Use.LODGE||ridgeV||f.dice(3,9,3)>0;
            case FROST,GRAIN -> b>a||a==b&&ridgeV;
            case BAY,MAPLE -> b>=a;
            default -> ridgeV;
        };
        low=switch(f.tradition){
            case BAY,SAND -> true;
            case RIVER -> !upper||use==Use.STORE;
            case IRON -> use==Use.FORGE||use==Use.STABLE;
            default -> false;
        };
        hip=Math.min(run()+1,switch(f.tradition){
            case RED,FROST,FIR -> 0;
            case RIVER -> low?span()+2:3;
            case MAPLE,BAY -> span()+2;
            case GRAIN -> 2+f.dice(4,7,3);
            case IRON -> ridgeV?0:4;
            case SAND -> 0;
        });
        porch=f.ward!=null?2:switch(use){
            case FORGE->4;
            case LODGE,STORE,HALL,BELL,FISH->3;
            default->2;
        };
        publicDoor=switch(use){case HOME,WEAVE,MILL->false;default->true;};
        streetHouse=f.ward!=null&&switch(use){
            case HALL,BELL,MILL,LODGE->false;
            default->true;
        }?new HouseRoofline(this):null;
    }
    void build(int length){
        foundation(length);
        if(use==Use.MILL){
            HouseTower.mill(this);HouseSign.paint(this,programme);return;
        }
        body(0);
        if(upper)body(5);
        if(third)body(10);
        if(streetHouse!=null)streetHouse.cover();
        else if(f.tradition==Tradition.SAND)HouseDetails.terrace(this);
        else {
            gable();
            roof();
            if(!low&&hip<5&&use!=Use.BELL&&use!=Use.BARN&&a>=6&&(upper||f.dice(5,31,2)==0)
                    &&(f.tradition==Tradition.IRON||f.tradition==Tradition.RED||
                       f.tradition==Tradition.GRAIN||f.tradition==Tradition.RIVER))dormer();
        }
        porch();
        if(streetHouse!=null)HouseResidence.front(streetHouse);
        else HouseDetails.frontage(this);
        if(upper)stairs(0);
        if(third)stairs(5);
        if(programme==Use.ACADEMY||programme==Use.ARMOURY)HouseGuild.furnish(this,programme==Use.ACADEMY);
        else {
            HouseRooms.furnish(this);
            if(use==Use.BELL)HouseTower.belfry(this);
            if(third)HouseTower.garret(this);
        }
        HouseSign.paint(this,programme);
    }
    private void foundation(int length){
        for(int u=-a-1;u<=a+1;u++)for(int v=-b-1;v<=b+1;v++){
            if(!f.local(u,v))continue;
            boolean outside=Math.abs(u)>a||Math.abs(v)>b;
            boolean wall=Math.abs(u)==a||Math.abs(v)==b;
            int land=f.grade(u,v);
            if(outside){
                if(v==b+1)continue;
                if(land>=1){
                    // Clear the narrow drip course on the uphill side.
                    int y=Math.min(1,land);
                    f.terrace(u,v,y,land,f.rubble(u,y,v));
                }
                continue;
            }
            if(land>=0)f.fill(u,1,v,u,land+1,v,AIR);
            if(land<0){
                if(wall)for(int y=land;y<0;y++)f.put(u,y,v,f.rubble(u,y,v));
                else f.fill(u,land,v,u,-1,v,STONE);
            }
            f.put(u,0,v,wall?f.rubble(u,0,v):use==Use.FORGE?POLISHED_ANDESITE:
                    use==Use.BARN||use==Use.STABLE?PACKED_MUD:use==Use.BELL?STONE_BRICKS:f.wood);
        }
        int wide=use==Use.FORGE?6:Math.min(a,publicDoor?4:3);
        // Every city drive is public paving from b+3 onwards. In particular,
        // do not lay a second ramp across a side street or another entrance.
        if(f.ward!=null)length=porch;
        for(int d=1;d<=length;d++){
            int width=d<=porch?wide:d==length?2:1;
            int here=rise(d),previous=rise(d-1),next=d<length?rise(d+1):here;
            for(int u=-width;u<=width;u++){
                int v=b+d;
                if(!f.local(u,v))continue;
                int ground=f.grade(u,v);
                Block top=d<=porch?d==1?STONE_BRICKS:f.rubble(u,0,v):
                        f.dice(u,v,9)<2?COBBLESTONE:PACKED_MUD;
                f.terrace(u,v,here,ground,top);
                if(f.ward!=null&&d==porch&&Math.abs(u)<=1)streetStep(f,u,v);
                else if(Math.abs(u)<=1&&(previous>here||next>here)){
                    f.put(u,here+1,v,stair(COBBLESTONE_STAIRS,f.face(next>here?1:-1),false));
                }
            }
        }
    }
    /** Read each of the three approach columns separately. On the low side
     * of a hill the new quarter-course can be 0.75 below the sill. Set the
     * outer tread half a block down and keep the inner landing level. */
    static void streetStep(HouseFrame f,int u,int v){
        int slope=f.grade(u,v+1);
        if(slope>0)f.put(u,1,v,COBBLESTONE_SLAB);
        else if(slope<0)f.put(u,0,v,COBBLESTONE_SLAB);
    }
    private int rise(int d){
        if(d<=porch)return 0;
        int limit=d-porch;
        return Math.max(-limit,Math.min(limit,f.grade(0,b+d)));
    }
    private void body(int h){
        Block fill=h==0&&(f.city||use==Use.FORGE||use==Use.BELL)?switch(f.tradition){
            case RIVER,FROST -> COBBLESTONE;
            case FIR,BAY -> CALCITE;
            case SAND -> CUT_SANDSTONE;
            case IRON -> DEEPSLATE_BRICKS;
            case RED -> BRICKS;
            default -> STONE_BRICKS;
        }:f.infill;
        if(f.ward==CityPlan.Ward.LOW&&use==Use.HOME)fill=f.infill;
        for(int sign:BOTH){
            int v=sign*b,u=sign*a;
            f.fill(-a,h+1,v,a,h+4,v,fill);
            f.fill(u,h+1,-b,u,h+4,b,fill);
            if(h==0)for(int k=-a;k<=a;k++)f.put(k,1,v,f.rubble(k,1,v));
            if(h==0)for(int k=-b;k<=b;k++)f.put(u,1,k,f.rubble(u,1,k));
            f.upright(u,b,h+1,h+5);
            f.upright(u,-b,h+1,h+5);
            // Exposed ends of the floor beams overhang the stone plinth.
            f.railU(-a-1,h+5,v,a+1);
            f.railV(u,h+5,-b-1,b+1);
            for(int k:new int[]{-b+1,0,b-1}){
                f.put(u+sign,h+5,k,f.across);
                f.put(u+sign,h+4,k,stair(f.stairs,f.edge(-sign),true));
            }
            f.upright(u,0,h+1,h+4);
            for(int side:BOTH){
                int centre=side*(a+2)/2;
                int paneWidth=switch(f.tradition){
                    case FIR,FROST,IRON,SAND -> 1;
                    case BAY,RIVER,MAPLE -> 2;
                    default -> a>=7?2:1;
                };
                f.upright(2*side,v,h+1,h+4);
                if(a>=7)f.upright(side*(a-1),v,h+1,h+4);
                for(int j=0;j<paneWidth;j++){
                    int x=centre+j*side;
                    f.fill(x,h+2,v,x,h+HouseDetails.windowTop(f),v,f.pane);
                    f.put(x,h+1,v+sign,top(f.slab));
                }
                if(f.tradition==Tradition.FIR||f.tradition==Tradition.IRON||f.tradition==Tradition.SAND){
                    f.put(centre,h+4,v+sign,stair(f.tradition==Tradition.IRON?DEEPSLATE_BRICK_STAIRS:f.roof,f.face(-sign),false));
                }else if(sign<0||h>0||Math.abs(centre)>3){
                    f.fill(centre-side,h+2,v+sign,centre-side,h+3,v+sign,flap(HouseDetails.shutter(f),f.face(sign)));
                }
                int slot=side*(b+1)/2;
                boolean dark=h==0&&(use==Use.BARN||use==Use.STABLE);
                f.fill(u,h+2,slot,u,h+HouseDetails.windowTop(f),slot,dark?f.sideGrate:f.sidePane);
                if(b>=7&&f.tradition!=Tradition.FIR&&f.tradition!=Tradition.SAND){
                    f.fill(u,h+2,slot-side,u,h+HouseDetails.windowTop(f),slot-side,dark?f.sideGrate:f.sidePane);
                    f.upright(u,side*2,h+1,h+4);
                }
                f.put(u+sign,h+1,slot,top(f.slab));
                if(!dark&&h==0&&f.dice(u,slot,5)<3){
                    f.put(u+sign,2,slot,f.dice(slot,u,2)==0?POTTED_RED_TULIP:POTTED_FERN);
                }
                if(!dark)f.fill(u+sign,h+2,slot+side,u+sign,h+3,slot+side,
                        flap(HouseDetails.shutter(f),f.edge(sign)));
            }
            if(sign<0){
                f.upright(0,v,h+1,h+4);
                if(h>0)for(int q:BOTH)f.put(q,h+3,v,f.pane);
            }
        }
        // Use full metre floors, including the edge beam. The roof sits on
        // these ties instead of a hollow, one-block facade.
        f.fill(-a+1,h+5,-b+1,a-1,h+5,b-1,f.wood);
        for(int j=-b+3;j<b;j+=4)f.railU(-a+1,h+5,j,a-1);
        if(h==10){
            f.fill(-1,h+2,b,1,h+3,b,f.pane);
            f.railU(-2,h+1,b+1,2);
            for(int sign:BOTH){
                f.put(sign*2,h,b+1,stair(f.stairs,f.face(-1),true));
                f.upright(sign*2,b+1,h+2,h+4);
            }
            f.railU(-2,h+4,b+1,2);
            return;
        }
        int width=publicDoor&&h==0?1:0;
        f.fill(-width,h+1,b,width,h+2,b,AIR);
        f.railU(-2,h+3,b,2);
        for(int i:BOTH)f.upright(i*(width+1),b,h+1,h+3);
        if(width==0)f.door(0,h+1,b,f.front,true);
        else if(use==Use.BARN||use==Use.STABLE||use==Use.STORE){
            f.fill(-1,h+3,b,1,h+3,b,AIR);
            for(int i:BOTH)f.fill(i*2,h+1,b+1,i*2,h+3,b+1,flap(DARK_OAK_TRAPDOOR,f.front));
        }else{
            // Paired open side leaves leave a full metre even when shut.
            f.door(-1,h+1,b,f.front,false);f.door(1,h+1,b,f.front,true);
        }
        if(h==0&&use!=Use.BARN&&use!=Use.STABLE)f.put(0,h+4,b,f.pane);
    }
    private void stairs(int h){
        // The second flight sits over the stairwell. No fill under its
        // treads, leaving a full four metres of air over the lower run.
        for(int i=0;i<5;i++){
            int at=2-i;
            if(h==0&&i>0)f.fill(a-2,1,at,a-1,i,at,f.wood);
            f.fill(a-2,h+i+1,at,a-1,h+i+1,at,stair(f.stairs,f.face(-1),false));
            if(i>0&&i<4)f.fill(a-2,h+5,at,a-1,h+5,at,AIR);
        }
        f.fill(a-3,h+6,-2,a-3,h+6,2,rail(SPRUCE_FENCE,f.front));
        f.put(a-2,h+6,2,rail(SPRUCE_FENCE,f.side));
        f.put(a-1,h+6,2,rail(SPRUCE_FENCE,f.side));
        for(int i:BOTH)f.put(a-3,h+6,i*2,f.post);
        f.put(a-3,h+7,2,LANTERN);
    }
    private void porch(){
        int w=use==Use.FORGE?5:use==Use.STABLE||use==Use.BARN?4:3;
        int end=b+porch;
        for(int sign:BOTH){
            int u=w*sign;
            f.put(u,1,end,STONE_BRICKS);f.upright(u,end,2,4);
            f.railV(u,4,b+1,end);
            f.put(u-sign,3,end,stair(f.stairs,f.edge(sign),true));
            if(upper){
                f.upright(u,b+1,4,6);
                f.fill(u,6,b+1,u,6,end,rail(SPRUCE_FENCE,f.front));
                f.put(u,6,end,branchPost(-sign));
            }
        }
        f.railU(-w,4,end,w);
        if(upper){
            f.fill(-w,5,b+1,w,5,end,f.wood);
            f.fill(-w+1,6,end,w-1,6,end,rail(SPRUCE_FENCE,f.side));
            for(int i:BOTH){
                f.put(i*w,6,end,branchPost(-i));
                f.put(i*w,7,end,LANTERN);
            }
        }else{
            f.fill(-w,4,b+1,w,4,end,top(f.slab));
            f.railU(-w,4,end,w);
        }
        f.light(-w+1,3,end);
        if(use==Use.HOME||use==Use.WEAVE){
            f.put(2,1,b+1,stair(OAK_STAIRS,f.face(-1),false));
            f.put(-2,1,b+1,SPRUCE_PLANKS);f.put(-2,2,b+1,f.coast?POTTED_CORNFLOWER:POTTED_FERN);
        }else if(use==Use.FISH||use==Use.STORE||use==Use.BAKE){
            f.fill(2,1,b+1,2,1,end,STRIPPED_OAK_LOG);
            f.put(2,2,b+1,use==Use.BAKE?CAKE:use==Use.FISH?POTTED_BROWN_MUSHROOM:FLOWER_POT);
        }
    }
    private BlockState branchPost(int u){
        return f.branch(SPRUCE_FENCE,u,-1);
    }
    private int span(){return ridgeV?a:b;}
    private int run(){return ridgeV?b:a;}
    int roofY(int u,int v){
        if(streetHouse!=null)return streetHouse.height(u,v);
        if(f.tradition==Tradition.SAND)return eave+1;
        int dr=span()+2-Math.max(Math.abs(ridgeV?u:v),hip-run()-2+Math.abs(ridgeV?v:u));
        return eave+pitch(dr);
    }
    private int pitch(int run){
        return switch(f.tradition){
            case FIR -> run+Math.max(0,run-3);
            case FROST -> run+run/3;
            case MAPLE -> run<=3?(run+1)/2:run-1;
            case GRAIN -> run-Math.max(0,run-span()+1)/2;
            default -> low?(run+1)/2:run;
        };
    }
    private void beam(int cross,int y,int along,int end,BlockState block){
        if(ridgeV)f.fill(cross,y,along,cross,y,end,block);
        else f.fill(along,y,cross,end,y,cross,block);
    }
    private void gable(){
        int s=span(),t=run();
        for(int z:BOTH){
            int station=t*z;
            for(int x=-s;x<=s;x++){
                int stop=(ridgeV?roofY(x,station):roofY(station,x))-1;
                for(int y=eave+1;y<=stop;y++){
                    boolean timber=x==0||y==stop||y==eave+3||
                            Math.abs(x)==y-eave&&y<eave+4;
                    BlockState brush=timber?f.post:f.light.defaultBlockState();
                    if(Math.abs(x)==1&&(y==eave+1||y==eave+2))
                        brush=ridgeV?f.pane:f.sidePane;
                    beam(x,y,station,station,brush);
                }
            }
            if(f.tradition==Tradition.RED){
                // Two courses per step, projecting through the rake tiles.
                for(int i=-s-1;i<=s+1;i++){
                    int y=eave+s+3-(Math.abs(i)/2)*2;
                    int base=eave+s+2-Math.abs(i);
                    beam(i,base,station+z,station+z,f.trim.defaultBlockState());
                    for(int j=base+1;j<=y;j++)beam(i,j,station+z,station+z,f.light.defaultBlockState());
                    beam(i,y+1,station+z,station+z,BRICK_SLAB.defaultBlockState());
                }
            }
            if(hip>s-2||low)continue;
            beam(0,eave+2,station+z,station+z,ridgeV?f.along:f.across);
            if(s>5)beam(0,eave+1,station+z,station+z,LANTERN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING,true));
        }
    }
    private void roof(){
        int s=span()+2,t=run()+2;
        boolean thatch=f.tradition==Tradition.GRAIN;
        BlockState rafter=ridgeV?f.along:f.across;
        for(int i=-s;i<=s;i++){
            int y=ridgeV?roofY(i,0):roofY(0,i);
            Direction up=ridgeV?f.edge(-i):f.face(-i);
            int setback=Math.max(0,hip-Math.abs(i)),e=t-Math.max(1,setback);
            int depthIn=s-Math.abs(i);
            int pitchHere=depthIn==0?1:pitch(depthIn)-pitch(depthIn-1);
            var form=pitchHere==2?RoofTile.Profile.TIP:pitchHere==0?RoofTile.Profile.HIGH:
                    pitch(depthIn+1)==pitch(depthIn)?RoofTile.Profile.LOW:RoofTile.Profile.PITCH;
            BlockState tile=RoofTile.lay(f.roof,up,form);
            if(Math.abs(i)<s&&pitch(s-Math.abs(i))-pitch(s-Math.abs(i)-1)>1)
                beam(i,y-2,-e,e,f.shingle.defaultBlockState());
            beam(i,y-1,-e,e,(Math.abs(i)==s?rafter:f.shingle.defaultBlockState()));
            if(i!=0&&pitchHere==2)beam(i,y-1,-e,e,RoofTile.lay(f.roof,up,RoofTile.Profile.TOE));
            beam(i,y,-e,e,i==0?rafter:tile);
            if(i==0)beam(i,y+1,-e,e,f.cap.defaultBlockState());
            for(int d:BOTH){
                if(setback>0){
                    Direction slope=ridgeV?f.face(-d):f.edge(-d);
                    for(int depth=0;depth<setback;depth++){
                        int side=d*(t-depth);
                        int rise=s-hip+depth,h=eave+pitch(rise);
                        BlockState top=low?((rise&1)==0?f.shingle:f.cap).defaultBlockState():RoofTile.pitch(f.roof,slope);
                        beam(i,h-1,side,side,depth==0?f.trim.defaultBlockState():f.shingle.defaultBlockState());
                        beam(i,h,side,side,top);
                    }
                    continue;
                }
                int g=d*t;
                beam(i,y-1,g,g,stair(DARK_OAK_STAIRS,up,true));
                Block verge=switch(f.tradition){
                    case FIR -> WAXED_WEATHERED_CUT_COPPER_STAIRS;
                    case RED -> BRICK_STAIRS;
                    case IRON -> POLISHED_BLACKSTONE_BRICK_STAIRS;
                    default -> thatch?SPRUCE_STAIRS:DARK_OAK_STAIRS;
                };
                beam(i,y,g,g,i==0?rafter:low?tile:stair(verge,up,false));
                if(i==0){
                    beam(i,y+1,g,g,f.post);
                    beam(i,y+2,g,g,f.cap.defaultBlockState());
                    if(f.tradition==Tradition.FIR){
                        beam(0,y+2,g,g,WAXED_CUT_COPPER.defaultBlockState());
                        beam(0,y+3,g,g,LIGHTNING_ROD.defaultBlockState());
                    }
                    if(f.tradition==Tradition.FROST)for(int sign:BOTH){
                        beam(sign,y+2,g,g,f.post);
                        beam(sign,y+3,g,g,stair(f.stairs,ridgeV?f.edge(sign):f.face(sign),false));
                        beam(2*sign,y+3,g,g,f.post);
                        beam(2*sign,y+4,g,g,BONE_BLOCK.defaultBlockState());
                    }
                }
            }
        }
    }
    private void dormer(){
        // One small transverse gable, framed back into solid shingles.
        int sign=ridgeV?-1:1;
        int along=(use==Use.LODGE||use==Use.HALL)?-2:1;
        int u=sign*span(),y=eave+2;
        Direction outward=ridgeV?f.edge(sign):f.face(sign);
        for(int i=-2;i<=2;i++){
            int v=along+i,peak=y+4-Math.abs(i);
            Direction up=ridgeV?f.face(-i):f.edge(-i);
            if(Math.abs(i)<=1){
                for(int h=y-1;h<peak;h++){
                    var block=i==0&&(h==y||h==y+1)?(ridgeV?f.sidePane:f.pane):
                            h==peak-1?f.light.defaultBlockState():f.post;
                    beam(u,h,v,v,block);
                }
            }
            for(int d=-3;d<=1;d++){
                int at=u+d*sign;
                beam(at,peak-1,v,v,f.trim.defaultBlockState());
                beam(at,peak,v,v,i==0?f.shingle.defaultBlockState():RoofTile.pitch(f.roof,up));
            }
        }
        beam(u+sign,y-1,along,along,stair(f.stairs,outward.getOpposite(),true));
    }
}
