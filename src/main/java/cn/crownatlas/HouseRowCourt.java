package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static java.lang.Math.*;

/** Rear work courts. The level of a covered workbench follows the house.
 * The centre files meet the rear lane, which may be on a different terrace. */
final class HouseRowCourt {
    private HouseRowCourt(){}
    private static int grade(int drop,int run,int depth){
        // Leave the lower landing for the stair, never the upper doorway.
        return floorDiv(drop*depth,run);
    }
    static void paint(HouseRow r){
        var f=r.f;
        int end=-r.b-2,x=r.half-1;
        int run=r.back-end+1;
        int drop=f.grade(0,end-1);
        Block ground=switch(f.tradition){
            case IRON->COBBLED_DEEPSLATE;case RIVER->SPRUCE_PLANKS;
            case FIR,BAY->POLISHED_DIORITE;case RED->BRICKS;case MAPLE->MUD_BRICKS;
            case SAND->SMOOTH_SANDSTONE;default->PACKED_MUD;
        };
        Block boundary=switch(f.tradition){
            case RIVER,MAPLE,FROST,GRAIN->f.wood;
            default->r.base;
        };
        for(int v=r.back-1;v>=end;v--){
            int depth=r.back-v,y=grade(drop,run,depth);
            int next=grade(drop,run,depth+1),prev=grade(drop,run,depth-1);
            for(int u=-x;u<=x;u++){
                if(!f.local(u,v))continue;
                int level=abs(u)<=1?y:0;
                f.terrace(u,v,level,f.grade(u,v),abs(u)<=1?ground:COARSE_DIRT);
                if(abs(u)<=1&&(next>y||prev>y))
                    f.put(u,y+1,v,stair(COBBLESTONE_STAIRS,f.face(next>y?-1:1),false));
                if(v==end&&(!r.wicket||abs(u)>1)){
                    int up=r.poor?1:f.tradition==Tradition.SAND?3:2;
                    f.fill(u,level+1,v,u,max(y,0)+up,v,boundary);
                    f.put(u,max(y,0)+up+1,v,r.roof.slab());
                }
            }
            for(int s:BOTH)if(s<0||r.last){
                int u=r.half*s;
                if(!f.local(u,v))continue;
                int other=s<0?r.left:0;
                int surface=f.grade(u,v);
                int h=max(max(surface,other),0)+(r.poor?1:2);
                f.fill(u,min(min(surface,other),0),v,u,h,v,boundary);
                f.put(u,h+1,v,r.roof.slab());
            }
        }
        if(r.wicket){
            int y=grade(drop,run,run-1);
            for(int s:BOTH)f.fill(s*2,1,end,s*2,max(y,0)+3,end,r.post);
            f.railU(-2,max(y,0)+4,end,2);
            f.light(1,max(y,0)+3,end);
        }
        // Narrow side bays hold a permanent local trade or kitchen garden.
        int side=(r.variant&1)==0?1:-1;
        int mid=(r.back+end)/2;
        for(int z=end+1;z<r.back;z++){
            int u=side*x;
            if(z==mid){
                f.put(-u,1,z,WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));
            }else if(r.poor)f.put(-u,1,z,f.along);
            else{
                f.put(-u,0,z,ROOTED_DIRT);
                f.put(-u,1,z,(f.tradition==Tradition.MAPLE?CHERRY_LEAVES:f.leaves).defaultBlockState().setValue(PERSISTENT,true));
            }
            switch(f.tradition){
                case IRON->{
                    f.put(u,1,z,z==mid?SMITHING_TABLE:COAL_BLOCK);
                    if(z==mid)f.put(u,2,z,IRON_BARS);
                }
                case GRAIN,FROST->{
                    var load=axis(f.tradition==Tradition.GRAIN?HAY_BLOCK:SPRUCE_LOG,f.side);
                    f.fill(u,1,z,u,1+f.dice(u,z,2),z,load);
                    f.put(u-side,1,z,load);
                }
                case RIVER,BAY->{
                    f.put(u,1,z,z==mid?HouseRooms.barrel(f):f.post);
                    if(z!=mid)f.put(u,2,z,z%2==0?CYAN_CARPET:WHITE_CARPET);
                }
                case RED,FIR,MAPLE,SAND->{
                    f.put(u,1,z,z==mid?f.trim:r.base);
                    if(z==mid)f.put(u,2,z,switch(f.tradition){
                        case SAND->POTTED_CACTUS;
                        case MAPLE->POTTED_BAMBOO;
                        case FIR->POTTED_SPRUCE_SAPLING;
                        default->POTTED_RED_TULIP;
                    });
                }
            }
        }
        // A shed with a sloping roof, or sheets hanging across the work bay.
        if(r.variant<3||f.tradition==Tradition.FROST){
            int u=side*x;
            f.fill(u-side,1,end+1,u-side,3,end+1,r.post);
            f.fill(u,4,end+1,u,4,r.back-1,r.roof.full());
            f.fill(u-side,4,end+1,u-side,4,r.back-1,stair(r.roof.stairs(),f.edge(side),false));
        }else if(r.back-end>=5){
            int u=side*(x-1);
            f.upright(u,end+1,1,4);
            f.fill(u,4,end+2,u,4,r.back-1,axis(CHAIN,f.front));
            for(int j=end+2;j<r.back;j+=2)f.put(u,3,j,(j&2)==0?WHITE_WOOL:Civic.colour(f.tradition));
        }
        for(int s:BOTH)if(s<0||r.last){
            int u=r.half*s;
            for(int v=r.b+1;v<=r.b+2;v++)
                if(f.local(u,v))f.terrace(u,v,0,f.grade(u,v),r.base);
            if(!r.poor||r.variant%2==0){
                f.fill(u,1,r.b+1,u,2,r.b+1,r.post);
                f.put(u,3,r.b+1,LANTERN);
            }
        }
    }
}
