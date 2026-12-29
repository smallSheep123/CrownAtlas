package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;
import static java.lang.Math.*;

/** Single paving pass for both the relief roads and the smaller city paths.
 * Distances across the street are measured from its actual centreline.
 * Slab depth comes from the unsnapped surface, including back alleys. */
final class StreetPaving {
    private StreetPaving(){}
    static void paint(Painter p,SettlementPlan plan){
        var grid=plan.streets;
        var city=grid.city;
        var f=plan.forum;
        int tx=plan.t.x(),tz=plan.t.z();
        var style=city.style;
        Block trim=trim(style);
        for(int z=p.z0;z<p.z0+16;z++)for(int x=p.x0;x<p.x0+16;x++){
            int u=x-tx,v=z-tz,lane=grid.street(u,v);
            if(lane==0||city.reserved(u,v)||lane!=3&&city.wall(u,v)>-14)continue;
            var ground=p.cell(x,z);
            if(ground.water()||ground.span()||ground.quay())continue;
            int tile=f.tile(u,v);
            if(tile==CityForum.ISLAND)continue;
            int h=SettlementPlan.mix(plan.seed,x,z)%41;
            Block b;
            if(tile==CityForum.PLAZA){
                int a=abs(u-f.x),k=abs(v-f.z);
                boolean inlay=switch(style){
                    case RIVER,BAY -> a*a+k*k>=34&&a*a+k*k<48;
                    case FIR -> a+k==7||a==0||k==0;
                    case SAND -> a+k==6||a+k==9||max(a,k)==6;
                    case MAPLE -> a+k==7||max(a,k)==4;
                    case RED -> max(a,k)==4||a==k;
                    case FROST -> a==1||k==1;
                    case GRAIN -> a==3||k==3;
                    case IRON -> max(a,k)==6||a==k;
                };
                b=inlay?trim:main(style,1,1,h,false);
            }else if(lane==3){
                int d=abs(u)>abs(v)?(u>0?E:W):(v>0?S:N);
                int at=u*DX[d]+v*DZ[d];
                int cross=v*DX[d]-u*DZ[d]-grid.offset(d,at);
                b=main(style,at,cross,h,tile==CityForum.WAY);
            }else{
                boolean rim=grid.street(u-1,v)==0||grid.street(u+1,v)==0||
                        grid.street(u,v-1)==0||grid.street(u,v+1)==0;
                boolean high=ground.y()>plan.t.y()+2;
                b=alley(city.district(u,v),style,rim,high,lane==2||tile==CityForum.WAY,h,u,v);
            }
            SlopingStreet.lay(p,x,z,ground,b,half(b));
        }
    }
    static Block trim(Tradition style){
        return switch(style){
            case IRON,FROST->POLISHED_ANDESITE;
            case RED->POLISHED_ANDESITE;
            case MAPLE->POLISHED_GRANITE;
            case BAY,FIR->POLISHED_DIORITE;
            case RIVER->DARK_OAK_PLANKS;
            case GRAIN->STONE_BRICKS;
            case SAND->RED_SANDSTONE;
        };
    }
    // Windlass crossbeams, grain-cart ruts, brick chevrons and drain edges.
    private static Block main(Tradition s,int at,int cross,int h,boolean way){
        int a=abs(cross);
        return switch(s){
            case RED -> a==5&&at%15<6||a==3&&at%7<2?BRICKS:
                (at+a)%14==0&&a<3?POLISHED_ANDESITE:h<4?ANDESITE:STONE_BRICKS;
            case RIVER -> a==5||at%7==0?DARK_OAK_PLANKS:a==3?OAK_PLANKS:SPRUCE_PLANKS;
            case FIR -> a==4||a==0||at%18==0?POLISHED_DIORITE:a==5?ANDESITE:STONE_BRICKS;
            case IRON -> a==3||a==5?POLISHED_ANDESITE:a==4||h==0?COBBLED_DEEPSLATE:DEEPSLATE_BRICKS;
            case FROST -> a==5?SPRUCE_PLANKS:a==2||h<5?COBBLED_DEEPSLATE:ANDESITE;
            case BAY -> a==4||floorMod(at+cross,12)==0?POLISHED_DIORITE:
                a==5||a==2?CUT_SANDSTONE:way?SMOOTH_SANDSTONE:SANDSTONE;
            case SAND -> a==4||a<3&&(at+a)%11==0?RED_SANDSTONE:a==5?CUT_SANDSTONE:SMOOTH_SANDSTONE;
            case MAPLE -> a==5||a<4&&(at+a)%9==0?POLISHED_GRANITE:
                at%9==0||a==3?POLISHED_ANDESITE:MUD_BRICKS;
            case GRAIN -> a>=4?STONE_BRICKS:a==2||h<5?MUD_BRICKS:PACKED_MUD;
        };
    }
    private static Block alley(CityPlan.Ward ward,Tradition style,boolean rim,
                               boolean high,boolean way,int h,int x,int z){
        if(rim)return trim(style);
        if(ward==CityPlan.Ward.LOW&&!way&&h<16)
            return style==Tradition.RIVER||style==Tradition.BAY?SPRUCE_PLANKS:
                style==Tradition.FROST||style==Tradition.IRON?COBBLED_DEEPSLATE:PACKED_MUD;
        if(ward==CityPlan.Ward.MANORS&&high&&(floorMod(x+z,8)==0||floorMod(x-z,8)==0))return trim(style);
        return switch(style){
            case RED -> way?STONE_BRICKS:h<10?ANDESITE:COBBLESTONE;
            case FROST -> high||h<7?COBBLED_DEEPSLATE:ANDESITE;
            case IRON -> way||high?DEEPSLATE_BRICKS:COBBLED_DEEPSLATE;
            case MAPLE -> way?MUD_BRICKS:h<4?POLISHED_GRANITE:PACKED_MUD;
            case FIR -> high||way?STONE_BRICKS:ANDESITE;
            case RIVER -> high?STONE_BRICKS:SPRUCE_PLANKS;
            case BAY -> way?SMOOTH_SANDSTONE:h<6?SANDSTONE:CUT_SANDSTONE;
            case SAND -> high||way?SMOOTH_SANDSTONE:SANDSTONE;
            case GRAIN -> high?STONE_BRICKS:way||h<6?MUD_BRICKS:PACKED_MUD;
        };
    }
    static Block half(Block b){
        if(b==BRICKS)return BRICK_SLAB;
        if(b==CUT_SANDSTONE)return CUT_SANDSTONE_SLAB;
        if(b==SMOOTH_SANDSTONE)return SMOOTH_SANDSTONE_SLAB;
        if(b==SANDSTONE)return SANDSTONE_SLAB;
        if(b==RED_SANDSTONE)return RED_SANDSTONE_SLAB;
        if(b==SPRUCE_PLANKS)return SPRUCE_SLAB;
        if(b==DARK_OAK_PLANKS)return DARK_OAK_SLAB;
        if(b==OAK_PLANKS)return OAK_SLAB;
        if(b==PACKED_MUD||b==MUD_BRICKS)return MUD_BRICK_SLAB;
        if(b==STONE_BRICKS)return STONE_BRICK_SLAB;
        if(b==COBBLESTONE)return COBBLESTONE_SLAB;
        if(b==DEEPSLATE_BRICKS)return DEEPSLATE_BRICK_SLAB;
        if(b==COBBLED_DEEPSLATE)return COBBLED_DEEPSLATE_SLAB;
        if(b==POLISHED_DIORITE)return POLISHED_DIORITE_SLAB;
        if(b==POLISHED_GRANITE)return POLISHED_GRANITE_SLAB;
        if(b==POLISHED_ANDESITE)return POLISHED_ANDESITE_SLAB;
        return ANDESITE_SLAB;
    }
}
