package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static java.lang.Math.*;

/** Streets are cut before the buildings. Every yard is then fitted to its
 * own two-block setback. The three central files always belong to the door. */
final class OuterWard {
    private OuterWard(){}
    static void paint(Painter p,Routes.Town t){
        StreetPaving.paint(p,SettlementPlan.get(t.id()));
    }
    static void front(HouseHall h,SettlementPlan.Plot site,CityPlan city){
        HouseFrame f=h.f;
        int dx=site.x()-city.t.x(),dz=site.z()-city.t.z();
        if(!f.hit(-h.a-2,-h.b-2,h.a+2,h.b+2))return;
        var ward=city.district(dx,dz);
        if(ward==CityPlan.Ward.COURT||h.use==SettlementPlan.Use.MILL)return;
        for(int sign:HouseHall.BOTH){
            if(h.streetHouse!=null&&ward!=CityPlan.Ward.SHOPS){
                HouseDoorstep.paint(h.streetHouse,sign);
                continue;
            }
            switch(ward){
                case MANORS->manor(h,sign);
                case SHOPS->shop(h,sign);
                case LOW->leanTo(h,sign);
                case COMMON->domestic(h,sign);
                default->{}
            }
        }
    }
    private static void ground(HouseFrame f,int u,int v,Block b){
        if(f.local(u,v))f.terrace(u,v,0,f.grade(u,v),b);
    }
    private static Block flower(HouseFrame f,int s){
        return switch(f.dice(s,32,5)){
            case 0->POTTED_BLUE_ORCHID;
            case 1->POTTED_RED_TULIP;
            case 2->POTTED_AZURE_BLUET;
            case 3->POTTED_DANDELION;
            default->POTTED_FERN;
        };
    }
    private static void manor(HouseHall h,int s){
        HouseFrame f=h.f;
        int x=s*(h.a+1),z=h.b+2;
        boolean sand=f.tradition==Tradition.SAND,iron=f.tradition==Tradition.IRON;
        Block column=sand?SMOOTH_SANDSTONE:iron?POLISHED_BLACKSTONE_BRICKS:QUARTZ_PILLAR;
        Block plinth=sand?CHISELED_SANDSTONE:iron?CHISELED_POLISHED_BLACKSTONE:CHISELED_STONE_BRICKS;
        // Carved outer piers and an inset frieze across each window bay.
        for(int i=4;i<=h.a+1;i++){
            int u=i*s;
            ground(f,u,z-1,POLISHED_DIORITE);
            ground(f,u,z,f.rubble(u,0,z));
            f.fill(u,5,z-1,u,5,z,i%3==0?plinth:f.trim);
            if(i>4&&i<h.a){
                f.put(u,1,z-1,f.trim);
                f.put(u,2,z-1,flower(f,u));
                f.put(u,1,z,stoneStep(f,sand));
            }
            if(i==4||i==h.a+1){
                f.put(u,1,z,plinth);f.fill(u,2,z,u,4,z,column);
                f.put(u,5,z,plinth);
                if(h.upper){
                    f.put(u,6,z,f.trim);f.put(u,7,z,LANTERN);
                }
            }
        }
        var hedge=(f.tradition==Tradition.MAPLE?FLOWERING_AZALEA_LEAVES:f.leaves)
                .defaultBlockState().setValue(PERSISTENT,true);
        for(int v=1-h.b;v<=h.b-1;v++){
            int k=x+s,level=f.grade(k,v);
            if(!f.local(k,v))continue;
            f.put(k,level,v,ROOTED_DIRT);
            if(abs(v)==h.b-1||v==0){
                f.fill(k,level+1,v,k,level+2,v,plinth);
                f.put(k,level+3,v,LANTERN);
            }else f.put(k,level+1,v,hedge);
        }
    }
    private static net.minecraft.world.level.block.state.BlockState stoneStep(HouseFrame f,boolean sand){
        return stair(sand?SMOOTH_SANDSTONE_STAIRS:POLISHED_DIORITE_STAIRS,f.face(-1),false);
    }
    private static void shop(HouseHall h,int s){
        HouseFrame f=h.f;
        int z=h.b+2,end=h.a+1;
        Block cloth=Civic.colour(f.tradition);
        Block contrast=f.dice(10,3,3)==0?YELLOW_WOOL:WHITE_WOOL;
        // Stripe width is meaningful at street level. Stop short of the
        // hanging sign and keep all three door lanes clear below the canopy.
        for(int i=3;i<=end;i++){
            int x=i*s;
            if(i>3){
                ground(f,x,z-1,f.wood);
                ground(f,x,z,f.rubble(x,0,z));
                if(i==end)f.upright(x,z,1,4);
                else{
                    f.put(x,1,z,i==4?BARREL:f.wood);
                    Block goods=switch(h.use){
                        case BAKE,LODGE->i==4?CAKE:FLOWER_POT;
                        case FISH->i==4?CYAN_CARPET:LIGHT_BLUE_CARPET;
                        case WEAVE->i==4?cloth:contrast;
                        case FORGE->i==4?COAL_BLOCK:IRON_TRAPDOOR;
                        case STORE,BARN->i==4?HAY_BLOCK:OAK_TRAPDOOR;
                        default->i==4?flower(f,s):MELON;
                    };
                    f.put(x,2,z,goods);
                }
            }
            boolean canvas=switch(f.tradition){
                case SAND,BAY,MAPLE,GRAIN -> true;
                default -> h.use!=SettlementPlan.Use.FORGE&&f.dice(s,23,3)==0;
            };
            Block stripe=(i&1)==0?cloth:contrast;
            f.put(x,5,z-1,canvas?stripe:f.trim);
            if(canvas){
                f.put(x,4,z,stripe);
                if(i!=end&&i>3&&(i&1)==1)f.put(x,3,z,stripe);
            }else f.put(x,4,z,stair(f.roof,f.face(-1),false));
            if(i==end)f.light(x,4,z-1);
        }
    }
    private static void leanTo(HouseHall h,int s){
        HouseFrame f=h.f;
        int x=s*(h.a+1),z=h.b+2;
        // Timber outriggers supporting a patched roof and stacked firewood.
        for(int v=-3;v<=3;v++){
            ground(f,x,v,COARSE_DIRT);ground(f,x+s,v,PACKED_MUD);
            if(abs(v)==3)f.fill(x+s,1,v,x+s,3,v,STRIPPED_SPRUCE_LOG);
            f.put(x,4,v,f.dice(v,s,3)==0?OAK_PLANKS:f.wood);
            f.put(x+s,3,v,f.dice(s,v,4)==0?SPRUCE_PLANKS.defaultBlockState():stair(f.stairs,f.edge(-s),false));
            if(v<1)f.fill(x,1,v,x,1+f.dice(v,3,2),v,f.across);
            if(v==1)f.put(x,1,v,BARREL);
        }
        for(int i=4;i<=h.a;i++){
            int u=i*s;
            ground(f,u,z,COARSE_DIRT);
            ground(f,u,z-1,PACKED_MUD);
            f.put(u,1,z-1,f.dice(4,u,2)==0?STRIPPED_OAK_WOOD:COBBLESTONE);
            f.put(u,3,z-1,f.dice(7,u,2)==0?SPRUCE_SLAB:DARK_OAK_SLAB);
            if(i==4)f.put(u,1,z,s>0?COMPOSTER:BARREL);
            if(i==h.a)f.upright(u,z-1,1,3);
        }
    }
    private static void domestic(HouseHall h,int s){
        HouseFrame f=h.f;
        int z=h.b+1;
        for(int i=4;i<=h.a;i++){
            int u=i*s;
            ground(f,u,z,f.rubble(u,0,z));
            f.put(u,1,z,f.wood);f.put(u,2,z,flower(f,u));
        }
        int k=s*(h.a+2);
        if(s<0){
            // A washing line runs along the side lot, away from the door.
            for(int v=-3;v<=3;v++){
                if(abs(v)==3){
                    ground(f,k,v,COBBLESTONE);
                    f.upright(k,v,1,4);
                }else{
                    f.put(k,4,v,axis(CHAIN,f.front));
                    if((v&1)==0)f.put(k,3,v,v==0?Civic.colour(f.tradition):WHITE_WOOL);
                }
            }
        }else{
            int x=k-s;
            for(int v=-2;v<=2;v++){
                ground(f,x,v,COARSE_DIRT);
                if(v==2)f.put(x,1,v,BARREL);
                else f.put(x,1,v,f.along);
            }
            f.put(x,2,2,LANTERN);
        }
    }
}
