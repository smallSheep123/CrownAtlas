package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;

/** Loose, low vegetation in unused pockets, punctuated by dry stone
 * repairs where a lane exposes the side of the bank. There is deliberately
 * no continuous contour wall. Never add a solid block to a travel column. */
final class StreetMargins {
    private StreetMargins(){}
    static void paint(Painter p,Town town,CityPlanting plan){
        CityPlan city=CityPlan.of(town);
        var roads=city.streets;
        int u0=p.x0-town.x(),v0=p.z0-town.z(),r=roads.r,n=roads.n;
        for(int v=max(-r,v0);v<=min(r,v0+15);v++){
            int first=(v+r)*n+r;
            int end=first+min(r,u0+15);
            for(int i=plan.margins.nextSetBit(first+max(-r,u0));i>=0&&i<=end;
                    i=plan.margins.nextSetBit(i+1)){
                int u=i-first,x=u+town.x(),z=v+town.z();
                var cell=p.cell(x,z);
                if(cell.water()||cell.road()||cell.step()||cell.span()||cell.quay())continue;
                int y=cell.y();
                int roll=SettlementPlan.mix(town.id()*31,x,z);
                // Shift the patch edges slightly so they don't reveal the
                // sampling lattice. The distribution is stable across chunks.
                int patch=SettlementPlan.mix(town.id()*17,floorDiv(x+roll%3,5),floorDiv(z+roll/5%3,4));
                int nearest=0,lane=0;
                for(int d=1;d<=3;d++){
                    lane=max(max(roads.street(u-d,v),roads.street(u+d,v)),
                            max(roads.street(u,v-d),roads.street(u,v+d)));
                    if(lane>0){nearest=d;break;}
                }
                if(nearest==1){
                    boolean bank=false;
                    for(int d=0;d<4&&!bank;d++){
                        if(roads.street(u+DX[d],v+DZ[d])==0)continue;
                        var c=p.cell(x+DX[d],z+DZ[d]);
                        bank=c.y()<y;
                    }
                    if(bank||lane==3||patch%3!=0){
                        Block face=border(plan.style,roll);
                        p.set(x,y,z,face);
                        if(bank)p.set(x,y-1,z,face);
                        // A short repair ends in a worn stone, without
                        // extending the road's walking slab into a doorway.
                        continue;
                    }
                }
                boolean roadside=nearest!=0;
                boolean hard=patch%9<2&&roadside;
                if(hard){
                    p.set(x,y,z,roll%7==0?border(plan.style,roll):COARSE_DIRT);
                    continue;
                }
                int cover=patch%11;
                if(cover>=8)continue;
                boolean alpine=plan.style==Tradition.FIR||plan.style==Tradition.IRON||plan.style==Tradition.FROST;
                boolean dry=plan.style==Tradition.SAND;
                var existing=Surface.skin(cell,x,z);
                if(existing==SNOW_BLOCK&&cover>=3)continue;
                if(dry&&cover>=2){
                    p.set(x,y,z,roll%4==0?COARSE_DIRT:SANDSTONE);
                    if(roll%7==0){p.set(x,y,z,COARSE_DIRT);p.set(x,y+1,z,DEAD_BUSH);}
                    continue;
                }
                if(cover<=1&&nearest!=1&&roll%5!=0){
                    p.set(x,y,z,ROOTED_DIRT);
                    Block shrub=alpine?SPRUCE_LEAVES:switch(plan.style){
                        case MAPLE->CHERRY_LEAVES;
                        case RIVER->MANGROVE_LEAVES;
                        case GRAIN->OAK_LEAVES;
                        default->roll%3==0?FLOWERING_AZALEA_LEAVES:AZALEA_LEAVES;
                    };
                    p.set(x,y+1,z,shrub.defaultBlockState().setValue(PERSISTENT,true));
                }else if(cover<=3||roll%4==0){
                    p.set(x,y,z,GRASS_BLOCK);
                    p.set(x,y+1,z,cover==3||roll%7==0?flower(plan.style,roll):alpine?FERN:GRASS);
                }else if(roll%5==0){
                    p.set(x,y,z,cover<5?COARSE_DIRT:MOSS_BLOCK);
                }
            }
        }
    }
    private static Block border(Tradition style,int roll){
        if(roll%8==0)return style==Tradition.SAND?SANDSTONE:COBBLESTONE;
        return switch(style){
            case IRON->roll%3==0?POLISHED_ANDESITE:COBBLED_DEEPSLATE;
            case RIVER->roll%3==0?STRIPPED_SPRUCE_WOOD:MOSSY_STONE_BRICKS;
            case FIR->roll%4==0?MOSSY_COBBLESTONE:ANDESITE;
            case RED->roll%3==0?POLISHED_GRANITE:roll%3==1?STONE_BRICKS:BRICKS;
            case FROST->roll%4==0?POLISHED_DEEPSLATE:ANDESITE;
            case GRAIN->roll%3==0?PACKED_MUD:COBBLESTONE;
            case MAPLE->roll%3==0?MUD_BRICKS:MOSSY_COBBLESTONE;
            case BAY->roll%3==0?CUT_SANDSTONE:POLISHED_DIORITE;
            case SAND->roll%3==0?RED_SANDSTONE:CUT_SANDSTONE;
        };
    }
    private static Block flower(Tradition style,int k){
        if(k%3==0)return OXEYE_DAISY;
        return switch(style){
            case FIR,FROST->LILY_OF_THE_VALLEY;
            case RED->POPPY;
            case IRON->ALLIUM;
            case BAY,RIVER->CORNFLOWER;
            case MAPLE->PINK_TULIP;
            case GRAIN,SAND->DANDELION;
        };
    }
}
