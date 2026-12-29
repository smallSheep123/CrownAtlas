package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * The work yard occupies only part of its reservation. Carry the grade
 * of the adjacent lane through the four remaining files. The outer two
 * are a walk, the inner two have occasional loading bays. The six-file
 * entrance and the steps of the raised court stay entirely with Civic.
 */
final class CourtEdge {
    private CourtEdge(){}
    // A rear loading lane and a front entrance serve different traffic.
    // Keep the measured stair bearings, including across chunk borders.
    static Block entry(Tradition style,int kind,int x,int z,int wear){
        boolean track=(z==11||z==13)&&x<=1;
        boolean sill=z==10||z==14;
        int diamond=abs(x)+abs(z-12);
        return switch(style){
            case GRAIN->kind==1&&track?MUD_BRICKS:sill?STONE_BRICKS:wear<3?COBBLESTONE:PACKED_MUD;
            case FIR->diamond==3||x%7==0?POLISHED_ANDESITE:sill||abs(x)<=1?POLISHED_DIORITE:STONE_BRICKS;
            case RIVER->x%5==0||sill?DARK_OAK_PLANKS:kind==1&&track?OAK_PLANKS:SPRUCE_PLANKS;
            case FROST->sill?COBBLED_DEEPSLATE:kind==1&&x%6!=0?SPRUCE_PLANKS:wear<=3?TUFF:ANDESITE;
            case IRON->kind==3&&track?POLISHED_ANDESITE:sill?DEEPSLATE_BRICKS:
                wear<=3?COBBLED_DEEPSLATE:ANDESITE;
            case MAPLE->sill?POLISHED_GRANITE:floorMod(x+z,6)==0?DARK_OAK_PLANKS:
                kind==1||wear<4?PACKED_MUD:MUD_BRICKS;
            case RED->sill||kind==2&&diamond==2?BRICKS:wear<4?ANDESITE:STONE_BRICKS;
            case BAY->x%8==0||kind==2&&diamond==3?POLISHED_DIORITE:sill?CUT_SANDSTONE:SMOOTH_SANDSTONE;
            case SAND->diamond==2||kind==2&&floorMod(x+abs(z-12),8)==4?RED_SANDSTONE:
                wear<3?SANDSTONE:SMOOTH_SANDSTONE;
        };
    }
    private enum Use { REST, HITCH, GARDEN, TIMBER, BALES, FODDER, LANDING, SMELT, TROUGH, DRY }
    static boolean inside(int x,int z){
        if(max(abs(x),abs(z))>17)return false;
        if(z>=16)return true;
        if(z>=10)return x>CourtLanding.RIGHT;
        return abs(x)>13||z< -13;
    }
    private static Use work(Tradition style,int id,int kind,int slot){
        if(kind==1)return switch(slot){
            case 0->Use.HITCH;
            case 1->style==Tradition.SAND||style==Tradition.RIVER?Use.TROUGH:Use.FODDER;
            default->style==Tradition.FROST||style==Tradition.IRON?Use.TIMBER:Use.REST;
        };
        if(kind==3)return switch(slot){
            case 0->switch(id){
                case 77,130,104->Use.SMELT;
                case 107,40->Use.TIMBER;
                case 129,53,139->Use.GARDEN;
                default->Use.TROUGH;
            };
            case 1->switch(style){
                case SAND->Use.DRY;
                case IRON,RED,FROST->Use.SMELT;
                case BAY,RIVER->Use.LANDING;
                default->Use.TIMBER;
            };
            default->Use.REST;
        };
        if(slot==0)return switch(id){
            case 107,135,153->Use.BALES;
            case 115->Use.FODDER;
            case 53,139->Use.GARDEN;
            case 19,40,142->Use.LANDING;
            default->Use.REST;
        };
        if(slot==1)return switch(style){
            case RED,MAPLE->Use.BALES;
            case GRAIN->Use.FODDER;
            case FROST->Use.TIMBER;
            case SAND->Use.DRY;
            case RIVER,BAY,IRON->Use.LANDING;
            case FIR->Use.GARDEN;
        };
        return switch(style){
            case GRAIN,MAPLE,FIR->Use.GARDEN;
            case RIVER,SAND,BAY->Use.TROUGH;
            default->Use.LANDING;
        };
    }
    private static Block paving(Tradition style,int kind,int along,int file,int roll){
        // Cart wheels mark the long axis, the joins of a wharf run across it.
        if(kind==1&&style!=Tradition.RIVER&&file==16&&roll<9)return PACKED_MUD;
        if(kind==3&&style!=Tradition.SAND&&roll==0)return COBBLED_DEEPSLATE;
        return switch(style){
            case RED->file==15&&roll!=0?BRICKS:roll<4?ANDESITE:STONE_BRICKS;
            case FIR->floorMod(along,7)==0?POLISHED_DIORITE:roll<3?ANDESITE:STONE_BRICKS;
            case MAPLE->floorMod(along+file,9)==0?POLISHED_GRANITE:roll<3?PACKED_MUD:MUD_BRICKS;
            case GRAIN->file==14?MUD_BRICKS:roll<2?COBBLESTONE:PACKED_MUD;
            case FROST->file==16?SPRUCE_PLANKS:roll<5?COBBLED_DEEPSLATE:ANDESITE;
            case RIVER->floorMod(along,6)==0?DARK_OAK_PLANKS:roll==0?OAK_PLANKS:SPRUCE_PLANKS;
            case IRON->file==15?POLISHED_ANDESITE:roll<7?COBBLED_DEEPSLATE:DEEPSLATE_BRICKS;
            case BAY->floorMod(along,8)==0?POLISHED_DIORITE:file==14?CUT_SANDSTONE:SMOOTH_SANDSTONE;
            case SAND->floorMod(along+file,11)==0?RED_SANDSTONE:roll<3?SANDSTONE:SMOOTH_SANDSTONE;
        };
    }
    static void paint(Painter p,Routes.Town town,CityStreets.Court court,RelicSite s){
        var streets=CityPlan.of(town).streets;
        int a=Routes.DX[court.turn()],b=Routes.DZ[court.turn()];
        int cx=town.x()+court.x(),cz=town.z()+court.z(),kind=court.kind();
        var style=streets.city.style;
        int order=s.roll(kind,5,7,3);
        for(int u=max(-17,s.x1);u<=min(17,s.x2);u++)for(int v=max(-17,s.z1);v<=min(17,s.z2);v++){
            if(!inside(u,v))continue;
            int x=cx+a*u-b*v,z=cz+b*u+a*v;
            var c=p.cell(x,z);
            if(c.road()||c.span()||c.water()||c.quay()||c.spur()||streets.street(x-town.x(),z-town.z())!=0)continue;
            int y=c.y();
            if(!p.localState(x,y+1,z).isAir()||!p.localState(x,y+2,z).isAir())continue;
            if(p.localState(x,y,z).getBlock()!=Surface.skin(c,x,z))continue;
            int file=max(abs(u),abs(v));
            int side=abs(v)>abs(u)?(v<0?0:3):(u<0?2:1);
            int along=side==0||side==3?u:v;
            int roll=s.roll(u,kind,v,13);
            Block face=paving(style,kind,along,file,roll);
            // Group in short, offset bays with clear corners. One edge
            // always faces the ramp and has no furniture.
            int center=s.roll(side,kind,2,2)==0?-7:3;
            center+=s.roll(side,kind,3,4)-1;
            int d=along-center,reach=2+s.roll(kind,side,9,3);
            if(side==3||file>15||abs(d)>reach||along>8||along< -12||v>=10){
                SlopingStreet.lay(p,x,z,c,face,StreetPaving.half(face));
                continue;
            }
            Use use=work(style,town.id(),kind,(side+order)%3);
            if(file==15&&(use!=Use.TIMBER&&use!=Use.LANDING&&use!=Use.FODDER||abs(d)>=reach-1)){
                SlopingStreet.lay(p,x,z,c,face,StreetPaving.half(face));
                continue;
            }
            if(!p.localState(x,y+3,z).isAir())continue;
            p.set(x,y,z,face);
            furnish(s,u,s.ground(u,v),v,side,d,reach,file,use,roll,style);
        }
    }
    private static void furnish(RelicSite s,int x,int y,int z,int side,int d,int reach,int file,Use use,int roll,Tradition style){
        Block base=switch(style){
            case SAND,BAY->CUT_SANDSTONE;
            case RED->BRICKS;
            case MAPLE->MUD_BRICKS;
            case RIVER,GRAIN->SPRUCE_PLANKS;
            case IRON,FROST->DEEPSLATE_BRICKS;
            case FIR->POLISHED_DIORITE;
        };
        boolean end=abs(d)==reach,across=side==0;
        Direction back=side==0?Direction.SOUTH:side==1?Direction.WEST:Direction.EAST;
        switch(use){
            case REST->{
                if(end){s.put(x,y+1,z,base);s.put(x,y+2,z,d<0?LANTERN:POTTED_FERN);}
                else s.stair(x,y+1,z,style==Tradition.FIR?BIRCH_STAIRS:SPRUCE_STAIRS,back);
            }
            case HITCH->{
                s.put(x,y+1,z,end?base:SPRUCE_SLAB);
                if(end)s.put(x,y+2,z,SPRUCE_FENCE);
            }
            case GARDEN->{
                s.put(x,y+1,z,end?base:ROOTED_DIRT);
                if(!end)s.put(x,y+2,z,roll<3?AZALEA:roll<6?FLOWERING_AZALEA:FERN);
            }
            case TIMBER->{
                s.put(x,y+1,z,end?base:style==Tradition.MAPLE?STRIPPED_MANGROVE_WOOD:SPRUCE_WOOD);
                if(file==14&&!end&&d<reach-1)s.put(x,y+2,z,s.aligned(SPRUCE_LOG,across));
            }
            case FODDER->{
                s.put(x,y+1,z,end?SPRUCE_SLAB:HAY_BLOCK);
                if(file==14&&abs(d)<=1)s.put(x,y+2,z,s.aligned(HAY_BLOCK,across));
            }
            case LANDING->{
                s.put(x,y+1,z,end?STRIPPED_OAK_LOG:file==14||roll<6?BARREL:OAK_SLAB);
                if(file==14&&roll<4&&!end)s.put(x,y+2,z,BARREL);
            }
            case BALES->{
                s.put(x,y+1,z,end?base:SPRUCE_PLANKS);
                if(!end)s.put(x,y+2,z,d<0?Civic.colour(style):d==0?WHITE_WOOL:BROWN_WOOL);
            }
            case SMELT->{
                s.put(x,y+1,z,end?base:roll<=3?RAW_IRON_BLOCK:COAL_BLOCK);
                if(!end&&roll>8)s.put(x,y+2,z,RAW_COPPER_BLOCK);
            }
            case TROUGH->s.put(x,y+1,z,end?base:d==0?CAULDRON:WATER_CAULDRON);
            case DRY->{
                s.put(x,y+1,z,end?CUT_RED_SANDSTONE:SMOOTH_SANDSTONE);
                if(!end&&d%2==0)s.put(x,y+2,z,roll<5?POTTED_CACTUS:POTTED_DEAD_BUSH);
            }
        }
    }
}
