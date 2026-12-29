package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Working stops use local timber, cloth and tiles. A traveller coming from
 * the road always finds the same open three-block approach through the lot. */
final class Wayside {
    private final RelicSite s;
    private final Block cloth,beam,tile,roof;
    private static final int[] SIDES={-1,1};
    private Wayside(RelicSite s){
        this.s=s;
        var land=s.tradition();
        cloth=switch(land){
            case RED->RED_WOOL;
            case RIVER->CYAN_WOOL;
            case FIR->GREEN_WOOL;
            case IRON->PURPLE_WOOL;
            case FROST->LIGHT_BLUE_WOOL;
            case BAY->BLUE_WOOL;
            case SAND->ORANGE_WOOL;
            case MAPLE->BROWN_WOOL;
            case GRAIN->YELLOW_WOOL;
        };
        beam=switch(land){
            case RIVER,IRON,GRAIN->DARK_OAK_LOG;
            case MAPLE->MANGROVE_LOG;
            case BAY,SAND->STRIPPED_JUNGLE_LOG;
            default->SPRUCE_LOG;
        };
        roof=switch(land){
            case RED,BAY->BRICK_STAIRS;
            case FIR->WAXED_OXIDIZED_CUT_COPPER_STAIRS;
            case IRON->DEEPSLATE_TILE_STAIRS;
            case SAND->SMOOTH_SANDSTONE_STAIRS;
            case FROST,MAPLE->DARK_OAK_STAIRS;
            case GRAIN->BAMBOO_MOSAIC_STAIRS;
            default->SPRUCE_STAIRS;
        };
        tile=land==Tradition.SAND?CUT_SANDSTONE:land==Tradition.BAY?CALCITE:
                land==Tradition.IRON?DEEPSLATE_BRICKS:STONE_BRICKS;
    }
    static void paint(RelicSite s,WaysidePlan.Kind kind){
        var stop=new Wayside(s);
        switch(kind){
            case CAMP->stop.camp();
            case RUINS->stop.ruins();
            case TOLL->stop.toll();
            default->throw new IllegalArgumentException(kind.name());
        }
    }
    private void court(int radius){
        for(int x=max(s.x1,-radius);x<=min(s.x2,radius);x++)
            for(int z=max(s.z1,-radius);z<=min(s.z2,radius);z++){
                if(abs(x)+abs(z)>radius*2-6)continue;
                s.floor(x,0,z,s.earth(x,z));
            }
        s.path(0,radius,19,0,2);
    }
    private void camp(){
        court(11);
        int sign=s.roll(0,1,12,2)==0?1:-1;
        for(int i:SIDES)tent(i*9,i==sign?-6:4,i==sign?cloth:LIGHT_GRAY_WOOL);
        wagon(sign*8,5);
        s.pad(0,-6,3,3,0,COARSE_DIRT);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(x*x+z*z<6){
            s.put(x,0,z,ANDESITE);
            if(x*x+z*z==4)s.put(x,1,z,COBBLESTONE_SLAB);
        }
        s.put(0,1,0,CAMPFIRE);
        for(int i:SIDES){
            s.box(i*3,1,-1,i*3,1,2,s.aligned(beam,false));
            s.column(i*5,-10,1,5,beam);
        }
        s.box(-5,5,-10,5,5,-10,s.aligned(beam,true));
        for(int i=-4;i<=4;i+=2)s.hang(i,4,-10);
        s.box(-3,1,-8,3,1,-8,SPRUCE_PLANKS);
        s.put(-2,2,-8,FLOWER_POT);s.put(2,2,-8,CAKE);
        s.put(3,1,-9,CRAFTING_TABLE);s.put(-3,1,-9,SMOKER);
        s.put(-4,1,3,BARREL);s.put(-4,1,4,BARREL);s.put(-4,2,4,LANTERN);
        s.flag(-sign*5,10,1,7,sign,cloth);
    }
    private void tent(int x,int z,Block fabric){
        s.pad(x,z,4,5,0,SPRUCE_PLANKS);
        for(int u=-4;u<=4;u++){
            int y=6-abs(u);
            for(int v=-5;v<=5;v++){
                Block band=abs(v)==4||u==0?WHITE_WOOL:fabric;
                if(abs(u)==4||v==-5||v==5&&abs(u)>1)s.column(x+u,z+v,1,y,band);
                else s.column(x+u,z+v,y-1,y,band);
            }
        }
        s.box(x,6,z-5,x,6,z+6,s.aligned(beam,false));
        s.column(x,z-5,1,6,beam);s.hang(x,5,z+6);
        for(int i:SIDES){
            s.box(x+2*i,1,z-2,x+2*i,1,z,fabric);
            s.put(x+2*i,1,z-3,WHITE_WOOL);
        }
        s.put(x-2,1,z+3,BARREL);s.put(x-2,2,z+3,LANTERN);
    }
    private void wagon(int x,int z){
        s.pad(x,z,3,4,0,COARSE_DIRT);
        for(int i:SIDES){
            for(int v:SIDES)s.put(x+i*2,1,z+v*2,s.aligned(DARK_OAK_LOG,true));
            s.box(x+i,1,z-3,x+i,1,z+4,s.aligned(beam,false));
            s.box(x+i*2,3,z-3,x+i*2,3,z+3,SPRUCE_PLANKS);
            for(int v:SIDES)s.column(x+i*2,z+v*3,4,5,beam);
        }
        s.box(x-2,2,z-3,x+2,2,z+3,OAK_PLANKS);
        for(int i=-2;i<=2;i++){
            int y=abs(i)<2?6:5;
            s.box(x+i,y,z-3,x+i,y,z+3,i==0?cloth:WHITE_WOOL);
            if(y==5)s.box(x+i,6,z-3,x+i,6,z+3,WHITE_WOOL);
        }
        s.box(x-1,3,z-3,x,4,z-1,HAY_BLOCK);s.put(x+1,3,z,BARREL);
    }

    private void ruins(){
        court(14);
        int high=s.roll(9,8,12,2)==0?1:-1;
        // A broken cloister with a single surviving blind west window.
        s.pad(0,-1,10,11,0,tile);
        for(int i=-9;i<=9;i++)for(int v=-11;v<=9;v++)if(s.owns(i,v)){
            int r=s.roll(i,9,v,19);
            s.put(i,0,v,abs(i)==3||v==-7?CHISELED_STONE_BRICKS:
                r<3?MOSS_BLOCK:r<6?GRAVEL:s.rock(i,0,v));
            if(abs(i)>4&&r==0)s.put(i,1,v,MOSSY_COBBLESTONE_SLAB);
        }
        for(int sign:SIDES){
            int x=sign*7;
            for(int bay=0;bay<4;bay++){
                int z=bay*6-10;
                int h=sign==high||bay<2?10:2+s.roll(x,1,z,5);
                for(int u=x-1;u<=x+1;u++)s.ashlar(u,z,1,h);
                s.box(x-1,h,z-1,x+1,h,z+1,tile);
                if(h==10)s.ashlar(x,z,h+1,h+1+s.roll(x,8,z,4));
                if(bay==3)continue;
                for(int v=1;v<6;v++){
                    int d=min(v,6-v);
                    if(sign!=high&&bay>0&&v>1)continue;
                    int rise=(h==10?6:h-2)+d;
                    s.ashlar(x,z+v,rise,h);
                    s.put(x,rise,z+v,CHISELED_STONE_BRICKS);
                    if(h==10&&sign==high&&d>1)s.put(x,11,z+v,MOSSY_STONE_BRICKS);
                }
            }
            for(int z=-11;z<=9;z++)s.ashlar(sign*11,z,1,s.roll(sign,6,z,4));
            for(int x2=0;x2<=10;x2++){
                int h=x2<=2?1:5+s.roll(x2,1,sign,5);
                s.ashlar(sign*x2,-11,1,h);
            }
        }
        for(int i=-4;i<=4;i++){
            int arch=14-abs(i),height=17-s.roll(i,1,2,3);
            s.ashlar(i,-11,abs(i)>=3?1:arch,height);
            s.ashlar(i,-12,abs(i)>=3?1:arch,height);
            s.put(i,arch,-10,CHISELED_STONE_BRICKS);
            if(abs(i)<3){
                s.ashlar(i,-11,1,4);
                if(i%2==0)s.column(i,-11,5,arch-1,IRON_BARS);
            }
        }
        s.box(-2,1,-9,2,1,-8,CRACKED_STONE_BRICKS);
        s.put(0,2,-9,CHISELED_STONE_BRICKS);s.put(0,3,-9,SOUL_LANTERN);
        for(int v=-6;v<=0;v++)s.put(-high*5,1,v,s.rock(-high*5,1,v));
    }

    private void toll(){
        court(13);
        int sign=s.roll(4,3,2,2)==0?-1:1;
        int x=sign*9;
        s.pad(x,0,5,7,0,tile);
        for(int i=-4;i<=4;i++){
            int y=12-abs(i);
            for(int v=-6;v<=6;v++){
                if(abs(v)==6||abs(i)==4){
                    boolean post=abs(i)==4||i==0||v==0;
                    s.column(x+i,v,1,3,tile);
                    s.column(x+i,v,4,y-1,post?beam:WHITE_TERRACOTTA);
                    if(abs(v)==6&&abs(i)==2||abs(i)==4&&abs(v)==3)
                        s.column(x+i,v,2,3,GLASS);
                }
            }
            s.box(x+i,y-1,-7,x+i,y-1,7,s.aligned(beam,false));
            s.box(x+i,y,-7,x+i,y,7,s.face(roof,i<0?EAST:WEST));
            if(i==0)s.box(x,y,-7,x,y,7,s.aligned(beam,false));
        }
        s.box(x-3,5,-5,x+3,5,5,SPRUCE_PLANKS);
        s.box(x-1,1,6,x+1,3,6,AIR);
        s.box(x-4*sign,1,-1,x-4*sign,3,1,AIR);
        s.box(x-1,1,-3,x+2,1,-3,DARK_OAK_PLANKS);
        s.put(x,2,-3,LANTERN);s.put(x-1,2,-3,FLOWER_POT);
        s.put(x+3,1,-4,BARREL);s.put(x-3,1,-4,CARTOGRAPHY_TABLE);
        s.put(x,4,1,CHAIN);s.hang(x,3,1);
        // The loft above the counter is reached against the inner wall.
        s.ladder(x-3,-2,1,5,EAST);
        s.box(x-1,6,-5,x+2,6,-5,BOOKSHELF);
        s.put(x,7,-5,LANTERN);s.put(x+2,6,4,BARREL);
        s.put(x+1,6,4,CRAFTING_TABLE);
        for(int side:SIDES){
            s.box(side*3,1,4,side*4,2,5,tile);
            s.column(side*3,4,3,8,beam);
            s.put(side*3,9,4,LANTERN);
            s.column(side*3,5,3,7,beam);
        }
        s.box(-3,7,4,3,7,5,s.aligned(beam,true));
        s.box(-2,8,4,2,8,5,cloth);
        for(int d:SIDES)s.hang(2*d,6,5);
        s.put(0,7,5,GOLD_BLOCK);
        s.put(-3,1,8,BARREL);s.put(-3,2,8,LANTERN);
        wagon(-sign*9,3);
        s.flag(-sign*11,-6,1,10,sign,cloth);
        s.box(-sign*6,1,-8,-sign*9,1,-8,HAY_BLOCK);
        s.box(-sign*7,2,-8,-sign*8,2,-8,HAY_BLOCK);
    }
}
