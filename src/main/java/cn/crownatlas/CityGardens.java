package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static cn.crownatlas.CityPlanting.Kind.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.WEST;

/** Unbuilt pockets follow the original surface column by column. */
final class CityGardens {
    static void paint(Painter p,Routes.Town t){
        if(t.kind()!=4)return;
        var plan=CityPlanting.of(t);
        StreetMargins.paint(p,t,plan);
        StreetInfill.paint(p,t,plan.style);
        for(var bed:plan.at(p.x0,p.z0)){
            var kind=bed.kind();
            int x=bed.x(),z=bed.z(),key=bed.key();
            if(kind==NOOK){
                var ward=CityPlan.of(t).district(x-t.x(),z-t.z());
                StreetNook.paint(new RelicSite(p,x,z,bed.turn(),key),plan.style,ward);
                continue;
            }
            if(kind==CISTERN){
                CanalCourt.paint(new RelicSite(p,x,z,bed.turn(),key),max(bed.rx(),bed.rz()));
                continue;
            }
            if(kind==TRADE){
                var city=CityPlan.of(t);
                TradeGarden.paint(new RelicSite(p,x,z,bed.turn(),key),plan.style,
                    city.district(x-t.x(),z-t.z()),p.ground(x,z)-t.y());
                continue;
            }
            if(kind==TREE){tree(p,plan.style,x,z,key,false);continue;}
            if(kind==ORCHARD)for(int sx=-1;sx<=1;sx+=2)for(int sz=-1;sz<=1;sz+=2)
                tree(p,plan.style,x+sx*5,z+sz*4,key+sx+sz,true);
            if(kind==BENCH)tree(p,plan.style,x,z+2,key,false);
            Block paving=switch(plan.style){
                case BAY,SAND->SMOOTH_SANDSTONE;
                case FROST,IRON->POLISHED_ANDESITE;
                case RIVER,MAPLE->SPRUCE_PLANKS;
                case RED->BRICKS;
                case FIR->POLISHED_DIORITE;
                case GRAIN->PACKED_MUD;
            };
            Block flower=switch(plan.style){
                case RED,MAPLE -> POPPY;
                case RIVER,BAY -> CORNFLOWER;
                case FROST,FIR -> LILY_OF_THE_VALLEY;
                case IRON -> ALLIUM;
                case GRAIN,SAND -> DANDELION;
            };
            for(int i=max(p.x0,x-bed.rx());i<=min(p.x0+15,x+bed.rx());i++)
                for(int j=max(p.z0,z-bed.rz());j<=min(p.z0+15,z+bed.rz());j++){
                    if(!clear(p,i,j))continue;
                    int a=abs(i-x),b=abs(j-z),y=p.ground(i,j),k=SettlementPlan.mix(key,i,j);
                    if(kind==FLOWERS){
                        if(a*a+b*b<5&&k%3!=0)blossom(p,i,j,y,k%4==0?OXEYE_DAISY:flower);
                    }else if(kind==BEDS){
                        if(a==0||a==7||b==0||b==5)p.set(i,y,j,COARSE_DIRT);
                        else {
                            Block crop=switch((key/4+(j<z?1:0)+(i<x?1:0))%3){
                                case 0 -> CARROTS; case 1 -> POTATOES; default -> WHEAT;
                            };
                            p.set(i,y,j,FARMLAND.defaultBlockState().setValue(MOISTURE,7));
                            p.set(i,y+1,j,crop.defaultBlockState().setValue(AGE_7,6+k%2));
                        }
                    }else if(kind==BENCH){
                        if(a*a+b*b<=26)p.set(i,y,j,k%6==0?ANDESITE:paving);
                        if(a==3&&j>=z-2&&j<=z+1)
                            p.set(i,y+1,j,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,i<x?WEST:EAST));
                        if(a==4&&j==z+2){
                            p.box(i,y+1,j,i,y+3,j,DARK_OAK_FENCE);p.set(i,y+4,j,LANTERN);
                        }
                    }else if(kind==TERRACE){
                        if(a<=1||b<=1||a==8||b==6)p.set(i,y,j,paving);
                        else if(a<=7&&b<=5){
                            if((a==2||a==7)&&(b==2||b==5)){
                                p.set(i,y+1,j,paving);p.set(i,y+2,j,a==2&&b==2?LANTERN:CHISELED_STONE_BRICKS);
                            }else if(a==2||a==7||b==2||b==5){
                                p.set(i,y+1,j,AZALEA_LEAVES.defaultBlockState().setValue(PERSISTENT,true));
                            }else blossom(p,i,j,y,k%3==0?WHITE_TULIP:flower);
                        }
                    }else if(kind==ORCHARD&&(a==0||b==0))p.set(i,y,j,COARSE_DIRT);
                }
        }
    }
    private static boolean clear(Painter p,int x,int z){
        var c=p.cell(x,z);
        return !(c.water()||c.span()||c.road()||c.step());
    }
    private static void blossom(Painter p,int i,int j,int y,Block flower){
        p.set(i,y,j,GRASS_BLOCK);p.set(i,y+1,j,flower);
    }
    private static void tree(Painter p,Tradition style,int x,int z,int key,boolean fruit){
        if(!p.intersects(x-3,z-3,x+3,z+3)||!clear(p,x,z))return;
        boolean fir=!fruit&&(style==Tradition.FROST||style==Tradition.FIR||style==Tradition.IRON);
        boolean narrow=!fruit&&(style==Tradition.SAND||style==Tradition.BAY);
        Block foliage=fruit?FLOWERING_AZALEA_LEAVES:fir?SPRUCE_LEAVES:narrow?DARK_OAK_LEAVES:switch(style){
            case MAPLE -> CHERRY_LEAVES;
            case RIVER -> MANGROVE_LEAVES;
            case GRAIN -> BIRCH_LEAVES;
            default -> OAK_LEAVES;
        };
        var state=foliage.defaultBlockState().setValue(PERSISTENT,true);
        int ground=p.ground(x,z),height=(fruit?7:fir?12:narrow?11:8)+floorMod(key,4);
        int bottom=fruit?3:4;
        p.box(x,ground+1,z,x,ground+height-1,z,fir?SPRUCE_LOG:narrow?DARK_OAK_LOG:OAK_LOG);
        for(int y=bottom;y<=height;y++){
            int r=y==height?0:fir?min(3,1+(height-y)/4):narrow?height-y<3?1:2:y>=height-1||y==bottom?2:3;
            for(int u=max(-r,p.x0-x);u<=min(r,p.x0+15-x);u++)
                for(int v=max(-r,p.z0-z);v<=min(r,p.z0+15-z);v++){
                    if((u==0&&v==0&&y<height)||u*u+v*v>r*r+1||!clear(p,x+u,z+v))continue;
                    p.set(x+u,ground+y,z+v,state);
                }
        }
    }
}
