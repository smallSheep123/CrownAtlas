package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Signature.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A mountain warden's keep, side signal mast, timber link and open brazier.
 * Its flame is a solid glow behind glass, with no spreading fire or lava. */
final class SignatureBeacon {
    private SignatureBeacon(){}

    private enum Form { QUAY, DUNE, FOREST, SNOW, STONE }
    static void paint(RelicSite s){
        Tradition land=s.tradition();
        Form style=switch(land){
            case RIVER -> Form.QUAY;
            case SAND -> Form.DUNE;
            case MAPLE,FIR,GRAIN -> Form.FOREST;
            case IRON,FROST -> Form.SNOW;
            default -> Form.STONE;
        };
        street(s,6,12,4,true);
        switch(style){
            case QUAY -> riverHouse(s);
            case DUNE -> sandKeep(s);
            case FOREST,SNOW,STONE -> octagon(s,style,land);
        }
        stairs(s);
        switch(style){
            case DUNE -> windTower(s);
            case QUAY -> signalYard(s);
            default -> bridge(s,style,land);
        }
        fire(s);
        if(style!=Form.DUNE){
            int side=style==Form.QUAY?-1:1;
            cordwood(s,side*10,style!=Form.STONE);
            if(style==Form.STONE)cordwood(s,-10,false);
        }
    }

    private static void cordwood(RelicSite s,int x,boolean cover){
        int y=s.ground(x,9);
        s.pad(x,9,3,2,y,COARSE_DIRT);
        for(int i=-3;i<=3;i++){
            int h=abs(i)<2?3:abs(i)==2?2:1;
            s.box(x+i,y+1,8,x+i,y+h,10,s.aligned(SPRUCE_LOG,false));
        }
        if(cover){
            for(int a:SIDES)for(int z:new int[]{8,11}){
                int u=x+3*a;
                s.column(u,z,y+1,y+4,STRIPPED_SPRUCE_LOG);
            }
            for(int z=7;z<=12;z++)
                s.box(x-4,y+5-(z-7)/3,z,x+4,y+5-(z-7)/3,z,DARK_OAK_PLANKS);
            s.box(x-3,y+4,8,x+3,y+4,8,s.aligned(STRIPPED_OAK_LOG,true));
            s.box(x-3,y+4,9,x+3,y+4,9,s.aligned(STRIPPED_OAK_LOG,true));
        }
    }

    // The same door datum, return flight and ladder serve every layout.
    // Upper galleries join the lateral lookout at z=-3 and y=12.
    private static void stairs(RelicSite s){
        for(int side:SIDES)for(int v:new int[]{-8,2}){
            int x=side*5;
            s.column(x,v,1,11,DARK_OAK_LOG);
            s.put(x,1,v,CHISELED_STONE_BRICKS);
            s.put(x,11,v,CHISELED_STONE_BRICKS);
        }
        for(int z:new int[]{-8,2}){
            s.box(-4,11,z,4,11,z,s.aligned(STRIPPED_OAK_LOG,true));
            s.hang(1,10,z);
        }
        // Two return flights on a common landing. The shaft continues by
        // ladder from the open signal floor to the upper watch platform.
        for(int step=0;step<6;step++)for(int n=0;n<=1;n++){
            int z=2-step,x=-4+n;
            s.column(x,z,1,step,SPRUCE_PLANKS);
            s.stair(x,step+1,z,SPRUCE_STAIRS,NORTH);
            x=-2+n;z=-3+step;
            s.column(x,z,6,step+6,SPRUCE_PLANKS);
            s.stair(x,step+7,z,SPRUCE_STAIRS,SOUTH);
            s.cut(x,z,step+8,step+12);
        }
        s.box(-4,6,-5,-1,6,-4,SPRUCE_PLANKS);
        for(int x:new int[]{-4,-1})s.column(x,-5,1,5,DARK_OAK_LOG);
        s.column(0,-9,13,22,STRIPPED_DARK_OAK_LOG);
        s.ladder(0,-8,13,22,SOUTH);
        s.box(3,1,-6,4,1,1,s.aligned(STRIPPED_SPRUCE_LOG,false));
        s.put(4,2,-5,LANTERN);s.put(3,2,0,CRAFTING_TABLE);
        for(int i=-4;i<=4;i++)s.put(i,13,-7,SPRUCE_SLAB);
        s.put(0,13,-7,AIR);
        s.column(3,-7,13,14,BOOKSHELF);s.put(3,15,-7,LANTERN);
    }

    /** A timber-framed hall over a low stone footing. The hoisted load
     * and yardarm stand east of an open covered gallery. */
    private static void riverHouse(RelicSite s){
        for(int x=max(-9,s.x1);x<=min(9,s.x2);x++)for(int z=max(-12,s.z1);z<=min(6,s.z2);z++){
            int a=abs(x),d=abs(z+3);
            if(a<=7&&d<=8){
                s.floor(x,0,z,SPRUCE_PLANKS);
                if((a==7||d==8)&&!(z==5&&a<=3)){
                    int along=a==7?z+11:x+7;
                    boolean post=along%4==0||a==7&&d==8||z==5&&a==4;
                    s.ashlar(x,z,1,3);
                    s.column(x,z,4,11,post?STRIPPED_DARK_OAK_LOG:WHITE_TERRACOTTA);
                    if(!post&&along%4!=3)s.column(x,z,5,7,CYAN_STAINED_GLASS);
                    if(!post)s.put(x,8,z,STRIPPED_OAK_LOG);
                    s.put(x,10,z,STRIPPED_DARK_OAK_LOG);
                }
            }
            s.put(x,12,z,SPRUCE_PLANKS);
            if((d==9||a==9)&&!(x==9&&d<=2))s.rail(x,13,z,DARK_OAK_FENCE,d==9);
            if(a<=7&&d<=7)s.put(x,21,z,DARK_OAK_PLANKS);
            if(a==8&&d%4==0&&!(x==8&&d==0)||d==8&&a%4==0){
                s.column(x,z,13,18,STRIPPED_DARK_OAK_LOG);
                s.put(x,14,z,STRIPPED_OAK_LOG);
            }
        }
        // Braced cross-beams carry the long sides of the walk.
        for(int x:SIDES)for(int z=-11;z<=5;z+=4){
            int u=x*9;
            s.box(7*x,11,z,u,11,z,s.aligned(STRIPPED_OAK_LOG,true));
            s.column(x*8,z,9,10,STRIPPED_SPRUCE_LOG);
        }
        for(int z:new int[]{5,9}){
            for(int i:SIDES){
                int x=i*5;
                if(z==9)s.floor(x,0,z,ANDESITE);
                s.column(x,z,1,9,STRIPPED_DARK_OAK_LOG);
                s.column(x,z,1,2,POLISHED_ANDESITE);
                for(int j=1;j<=3;j++)s.column(x-i*j,z,5+j,6+j,STRIPPED_OAK_LOG);
                s.box(x,9,5,x,9,9,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            }
            s.box(-6,9,z,6,9,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        }
        for(int x=-7;x<=7;x++){
            int h=14-abs(x)*2/3;
            s.box(x,h-1,6,x,h,10,DARK_PRISMARINE);
            s.column(x,9,10,h-2,abs(x)%3==0?STRIPPED_OAK_LOG:SPRUCE_PLANKS);
        }
        for(int i:SIDES){
            s.hang(i*4,8,10);
            s.put(i*4,9,10,s.aligned(STRIPPED_OAK_LOG,false));
            s.column(i*6,6,14,17,CYAN_WOOL);
            s.put(i*6,16,6,WHITE_WOOL);
            s.box(i*6,18,5,i*6,18,6,s.aligned(STRIPPED_OAK_LOG,false));
        }
        // Sloping copper eaves shelter the continuous open upper walk.
        for(int x=-10;x<=10;x++)for(int z=-13;z<=7;z++){
            int r=max(abs(x),abs(z+3));
            if(r<7)continue;
            int y=28-r;
            s.column(x,z,y-1,y,r==10?DARK_PRISMARINE:WAXED_WEATHERED_CUT_COPPER);
        }
    }

    private static void signalYard(RelicSite s){
        for(int x:new int[]{12,16})for(int z:new int[]{-6,0}){
            int y=s.ground(x,z);
            s.column(x,z,y,2,STONE_BRICKS);
            s.column(x,z,3,14,STRIPPED_OAK_LOG);
            s.put(x,15,z,WAXED_CUT_COPPER);
        }
        s.box(8,12,-6,17,12,0,SPRUCE_PLANKS);
        for(int z:new int[]{-6,0}){
            for(int x=9;x<=17;x++)s.rail(x,13,z,DARK_OAK_FENCE,true);
            for(int y:new int[]{5,11})s.box(12,y,z,16,y,z,s.aligned(STRIPPED_OAK_LOG,true));
            for(int i=0;i<=4;i++)s.column(12+i,z,6+i,7+i,STRIPPED_SPRUCE_LOG);
        }
        for(int z=-6;z<=0;z++)s.rail(17,13,z,DARK_OAK_FENCE,false);
        for(int x:new int[]{12,16})s.box(x,11,-6,x,11,0,s.aligned(SPRUCE_LOG,false));
        // Hoisting mast on the outboard side; the central landing stays clear.
        s.column(15,-1,13,25,STRIPPED_DARK_OAK_LOG);
        s.box(15,21,-5,15,21,5,s.aligned(STRIPPED_OAK_LOG,false));
        for(int i=0;i<5;i++)s.column(15,-1+i,16+i,17+i,STRIPPED_OAK_LOG);
        s.column(15,5,12,20,CHAIN);
        s.box(14,9,4,16,11,6,SPRUCE_PLANKS);
        for(int x:new int[]{14,16})s.box(x,11,4,x,11,6,s.aligned(STRIPPED_DARK_OAK_LOG,false));
        s.flag(15,-1,25,5,-1,CYAN_WOOL);
        int y=s.ground(11,8);
        s.pad(11,8,2,2,y,COARSE_DIRT);
        for(int x=10;x<=12;x++)s.box(x,y+1,6,x,y+1,10,s.aligned(STRIPPED_OAK_LOG,false));
        s.box(11,y+2,6,11,y+2,10,s.aligned(STRIPPED_SPRUCE_LOG,false));
        for(int z:new int[]{7,9})s.box(10,y+3,z,12,y+3,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
    }

    /** A tapering sandstone stronghold. The shaded entry steps back from
     * the masonry wind tower, with a striped vault facing the caravan track. */
    private static void sandKeep(RelicSite s){
        for(int x=max(-9,s.x1);x<=min(9,s.x2);x++)for(int z=max(-12,s.z1);z<=min(6,s.z2);z++){
            int a=abs(x),d=abs(z+3),r=max(a,d);
            if(r<=8){
                s.floor(x,0,z,s.roll(x,0,z,5)==0?SANDSTONE:CUT_SANDSTONE);
                if(r==8&&!(z==5&&a<=3)){
                    s.column(x,z,1,11,SANDSTONE);
                    s.put(x,3,z,RED_SANDSTONE);
                    if(a==8&&d==3||d==8&&a==5)s.column(x,z,5,8,ORANGE_STAINED_GLASS);
                    s.put(x,10,z,CHISELED_SANDSTONE);
                }
            }else if(min(a,d)>=6){
                s.floor(x,0,z,CUT_SANDSTONE);
                s.column(x,z,1,7,CUT_SANDSTONE);
                s.put(x,8,z,SMOOTH_SANDSTONE_SLAB);
            }
            s.put(x,12,z,r==9?SMOOTH_SANDSTONE:CUT_SANDSTONE);
            if(r==9&&!(x==-9&&d<=2)){
                if((a+d)%3!=0)s.column(x,z,13,14,SANDSTONE);
                s.put(x,13,z,RED_SANDSTONE);
            }
            if(r==6){
                boolean opening=(z==3||x==-6)&&min(a,d)<=1;
                s.column(x,z,opening?18:13,20,SMOOTH_SANDSTONE);
                if(min(a,d)==3)s.column(x,z,15,17,IRON_BARS);
                s.put(x,19,z,RED_SANDSTONE);
            }
            if(r<=7){
                s.put(x,21,z,CUT_SANDSTONE);
                if(r==7){
                    s.put(x,20,z,CHISELED_SANDSTONE);
                    s.put(x,22,z,(a+d)%3==0?SMOOTH_SANDSTONE_SLAB:SANDSTONE);
                }
            }
        }
        for(int x=-5;x<=5;x++)for(int z=5;z<=8;z++){
            int a=abs(x),lintel=9-a+(8-z)/2;
            boolean strip=(a+z)%2==0;
            if(a>=4){
                s.floor(x,0,z,CUT_SANDSTONE);
                s.column(x,z,1,11,CUT_SANDSTONE);
                s.put(x,3,z,CHISELED_SANDSTONE);
            }
            s.column(x,z,lintel,11,SMOOTH_SANDSTONE);
            s.column(x,z,lintel,lintel+1,strip?RED_SANDSTONE:CHISELED_SANDSTONE);
            s.column(x,z,12,a==5?15:12,WAXED_CUT_COPPER);
            if(z==8&&a==5)s.put(x,16,z,SHROOMLIGHT);
        }
        for(int x:SIDES){
            s.column(4*x,9,6,9,ORANGE_TERRACOTTA);
            s.put(4*x,10,9,CUT_SANDSTONE);
            s.hang(4*x,5,9);
            s.box(4*x,10,8,4*x,10,9,CUT_SANDSTONE);
        }
        // A clay cistern and a striped shade stand beside the portal.
        int y=s.ground(11,9);
        s.pad(11,9,3,2,y,CUT_SANDSTONE);
        for(int i=8;i<=14;i++)for(int z=7;z<=12;z++){
            int h=y+6-(z-7)/3;
            if((i==8||i==14)&&(z==8||z==11))s.column(i,z,y+1,h-1,STRIPPED_ACACIA_LOG);
            s.put(i,h,z,i%3==0?RED_WOOL:ORANGE_WOOL);
            if(z==10)s.put(i,h-1,z,s.aligned(STRIPPED_ACACIA_LOG,true));
            if(z==9)s.put(i,h-1,z,s.aligned(STRIPPED_ACACIA_LOG,true));
        }
        s.box(9,y+1,8,13,y+1,10,TERRACOTTA);
        s.box(10,y+1,9,12,y+1,9,CYAN_STAINED_GLASS);
        s.column(13,8,y+2,y+3,CHISELED_SANDSTONE);
        s.put(12,y+3,8,WAXED_CUT_COPPER_SLAB);
    }

    private static void windTower(RelicSite s){
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
            int x=i-14,z=j-3,r=max(abs(i),abs(j));
            if(r==2){
                s.floor(x,0,z,CUT_SANDSTONE);
                s.column(x,z,1,11,SANDSTONE);
                if(i*j==0)s.column(x,z,5,8,IRON_BARS);
                for(int h:new int[]{3,9,11})s.put(x,h,z,RED_SANDSTONE);
                if(i*j!=0&&abs(i*j)==4)s.column(x,z,13,18,CUT_SANDSTONE);
            }
            s.put(x,12,z,SMOOTH_SANDSTONE);
            if(r==3&&!(i==3&&abs(j)<=2))s.put(x,13,z,SMOOTH_SANDSTONE_SLAB);
            if(i*i+j*j<=11){
                int y=20+(int)sqrt(11-i*i-j*j);
                s.column(x,z,19,y,y==20?CUT_SANDSTONE:WAXED_CUT_COPPER);
            }
        }
        s.column(-14,-3,24,26,WAXED_CUT_COPPER);
        s.put(-14,27,-3,GOLD_BLOCK);
        s.hang(-14,18,-3);
        s.box(-11,12,-6,-8,12,0,SMOOTH_SANDSTONE);
        for(int z:new int[]{-6,0})s.box(-11,13,z,-9,13,z,CUT_SANDSTONE);
    }

    private static void octagon(RelicSite s,Form style,Tradition land){
        boolean timber=style==Form.FOREST,snow=style==Form.SNOW;
        Block trim=snow?POLISHED_DEEPSLATE:POLISHED_ANDESITE;
        Block frame=timber?STRIPPED_DARK_OAK_LOG:CHISELED_STONE_BRICKS;
        Block sash=switch(land){
            case IRON -> GRAY_WOOL;
            case FROST -> BLUE_WOOL;
            case FIR -> GREEN_WOOL;
            case GRAIN -> YELLOW_WOOL;
            case BAY -> CYAN_WOOL;
            default -> RED_WOOL;
        };
        for(int i=-9;i<=9;i++)for(int j=-9;j<=9;j++){
            int z=j-3;
            if(!s.owns(i,z)||!RelicSite.oct(i,j,9))continue;
            int a=abs(i),b=abs(j);
            boolean base=RelicSite.oct(i,j,8),inside=RelicSite.oct(i,j,7);
            boolean high=RelicSite.oct(i,j,6),upper=RelicSite.oct(i,j,5);
            if(base){
                s.floor(i,0,z,inside?s.rock(i,0,z):POLISHED_ANDESITE);
                if(!inside){
                    s.ashlar(i,z,1,timber?3:11);
                    if(timber){
                        s.column(i,z,4,11,(a+b)%3==0?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS);
                        s.put(i,8,z,STRIPPED_DARK_OAK_LOG);
                    }
                    if(snow&&(a+b)%4==0)s.column(i,z,3,11,DEEPSLATE_BRICKS);
                    s.put(i,2,z,trim);
                    if(a==8&&b==2||j==-8&&a==2){
                        s.column(i,z,4,7,LIGHT_GRAY_STAINED_GLASS);
                        s.put(i,3,z,CHISELED_STONE_BRICKS);
                    }
                    if(j==8&&a<=2){
                        s.cut(i,z,1,7-a);
                        s.put(i,8-a,z,frame);
                    }
                }
            }else if((a==9&&b<3||b==9&&a<3)&&!(j>0&&a<3)){
                s.ashlar(i,z,s.ground(i,z),4);
                s.put(i,5,z,STONE_BRICK_SLAB);
            }
            s.put(i,12,z,base?SPRUCE_PLANKS:POLISHED_ANDESITE);
            if(!base){
                if((i+j)%2==0)s.column(i,z,10,11,STRIPPED_OAK_LOG);
                if(!(i==-9&&b<=1))s.put(i,13,z,(i+j)%3==0?STONE_BRICKS:STONE_BRICK_SLAB);
            }
            if(high&&!upper){
                if(timber||snow)s.column(i,z,13,20,(a+b)%3==0?DARK_OAK_LOG:SPRUCE_PLANKS);
                else s.ashlar(i,z,13,20);
                if(j==6&&a<=1||i==-6&&b<=1)s.cut(i,z,13,17);
                if(i==6&&b==2||j==-6&&a==2)s.column(i,z,15,17,ORANGE_STAINED_GLASS);
            }
            if(inside){
                if(!high&&(i+j)%2==0)s.column(i,z,18,20,STRIPPED_DARK_OAK_LOG);
                s.put(i,21,z,high?POLISHED_ANDESITE:DARK_OAK_PLANKS);
                if(!high)s.put(i,22,z,(i+j)%3==0?STRIPPED_OAK_LOG:STONE_BRICK_SLAB);
            }
        }
        if(timber){
            Block roof=land==Tradition.FIR?WAXED_WEATHERED_CUT_COPPER:
                    land==Tradition.GRAIN?OAK_PLANKS:DARK_OAK_PLANKS;
            skirt(s,9,11,12,roof,land==Tradition.MAPLE);
            skirt(s,7,9,21,roof,land==Tradition.MAPLE);
            for(int i:SIDES){
                for(int z:new int[]{6,9}){
                    int x=4*i;
                    s.floor(x,0,z,STONE_BRICKS);
                    s.column(x,z,1,8,STRIPPED_SPRUCE_LOG);
                    s.put(x,1,z,CHISELED_STONE_BRICKS);
                    s.put(x,7,z,sash);
                }
                s.box(4*i,8,5,4*i,8,10,s.aligned(STRIPPED_DARK_OAK_LOG,false));
                s.hang(4*i,7,10);
            }
            s.box(-5,8,9,5,8,9,s.aligned(STRIPPED_OAK_LOG,true));
            for(int x=-6;x<=6;x++){
                int h=11-abs(x)/3;
                s.box(x,h-1,6,x,h,10,roof);
                if(abs(x)>=5&&land==Tradition.MAPLE)s.box(x,h+1,7,x,h+1,10,roof);
            }
        }else if(snow){
            // A deep, narrow storm porch with a steep ridge under the
            // upper doorway. Stacked slabs spare the walkway snow layers.
            for(int z=6;z<=10;z++)for(int x=-4;x<=4;x++){
                int a=abs(x),h=13-a*2;
                if(a==3){
                    s.floor(x,0,z,COBBLED_DEEPSLATE);
                    s.column(x,z,1,7,z==6||z==10?STRIPPED_SPRUCE_LOG:SPRUCE_PLANKS);
                    if(z==8)s.column(x,z,3,5,LIGHT_BLUE_STAINED_GLASS);
                }
                s.column(x,z,h-2,h,DEEPSLATE_TILES);
                s.put(x,h+1,z,land==Tradition.FROST?CALCITE:POLISHED_BLACKSTONE_SLAB);
                if(z==10&&a<=2)s.column(x,z,7,h-3,STRIPPED_DARK_OAK_LOG);
            }
            s.box(-3,6,10,3,6,10,s.aligned(STRIPPED_OAK_LOG,true));
            s.hang(0,5,10);
            for(int i:SIDES){
                int x=i*6;
                s.floor(x,0,4,DEEPSLATE_BRICKS);
                s.column(x,4,1,11,STRIPPED_SPRUCE_LOG);
                s.column(x,4,2,4,DEEPSLATE_BRICKS);
                s.box(x,11,3,x,11,5,s.aligned(STRIPPED_SPRUCE_LOG,false));
                s.hang(x,10,5);
            }
            skirt(s,7,9,21,DEEPSLATE_TILES,false);
        }else for(int x:new int[]{-3,3}){
            s.column(x,6,1,7,STRIPPED_OAK_LOG);
            s.put(x,1,6,CHISELED_STONE_BRICKS);
            s.put(x,8,6,LANTERN);
        }
        for(int x:new int[]{-3,3}){
            s.column(x,4,14,18,sash);
            s.put(x,17,4,WHITE_WOOL);
            s.put(x,19,4,s.aligned(STRIPPED_OAK_LOG,false));
        }
    }

    private static void skirt(RelicSite s,int inner,int outer,int y,Block tile,boolean lifted){
        for(int i=max(-outer,s.x1);i<=min(outer,s.x2);i++)
            for(int j=max(-outer,s.z1+3);j<=min(outer,s.z2+3);j++){
                int r=max(abs(i),abs(j));
                if(r<inner||!RelicSite.oct(i,j,outer))continue;
                int h=y+inner-r;
                if(lifted&&abs(i)+abs(j)>outer+outer/2-2)h++;
                s.column(i,j-3,h-1,h,tile);
            }
    }

    private static void bridge(RelicSite s,Form style,Tradition land){
        // Lower platform and timber covered signal walk projecting out
        // from the stone mass. The mast and its pennant face away from it.
        int x=-14,z=-3,h=s.ground(x,z);
        s.pad(x,z,2,2,h,COARSE_DIRT);
        for(int a:SIDES)for(int b:SIDES){
            s.column(x+2*a,z+2*b,h+1,17,STRIPPED_SPRUCE_LOG);
            s.put(x+2*a,h+1,z+2*b,STONE_BRICKS);
        }
        for(int y:new int[]{5,10,17})for(int i:SIDES){
            s.box(x-2,y,z+2*i,x+2,y,z+2*i,s.aligned(STRIPPED_OAK_LOG,true));
            s.box(x+2*i,y,z-2,x+2*i,y,z+2,s.aligned(STRIPPED_OAK_LOG,false));
        }
        s.box(x-3,12,z-3,-8,12,z+3,SPRUCE_PLANKS);
        for(int v=z-3;v<=z+3;v++)s.rail(x-3,13,v,DARK_OAK_FENCE,false);
        for(int i=x-3;i<=-9;i++)for(int j:SIDES)s.rail(i,13,z+3*j,SPRUCE_FENCE,true);
        if(style==Form.SNOW){
            // The lean-to faces downwind. Its high edge is the continuation
            // of the stone parapet and the exposed edge doubles as a rack.
            for(int i=-3;i<=3;i++){
                int y=19+(i+3)/2;
                s.box(x+i,y-1,z-3,x+i,y-1,z+3,s.aligned(STRIPPED_SPRUCE_LOG,false));
                s.box(x+i,y,z-3,x+i,y,z+3,DEEPSLATE_TILES);
                if(land==Tradition.FROST)s.box(x+i,y+1,z-3,x+i,y+1,z+3,SMOOTH_QUARTZ_SLAB);
                for(int a:SIDES)s.column(x+i,z+2*a,18,y-2,SPRUCE_PLANKS);
            }
            s.column(x+2,z+2,18,23,STRIPPED_OAK_LOG);
            s.flag(x+2,z+2,23,4,-1,land==Tradition.FROST?BLUE_WOOL:GRAY_WOOL);
            s.hang(x,16,z-2);
            return;
        }
        for(int i=-3;i<=3;i++){
            int y=21-abs(i);
            s.box(x+i,y-1,z-3,x+i,y-1,z+3,s.aligned(STRIPPED_SPRUCE_LOG,false));
            if(i==0)s.box(x,y,z-3,x,y,z+3,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.box(x+i,y,z-3,x+i,y,z+3,s.face(DARK_OAK_STAIRS,i<0?EAST:WEST));
        }
        s.box(x,17,z-2,x,17,z+2,s.aligned(STRIPPED_OAK_LOG,false));
        s.hang(x,16,z);
        if(style==Form.FOREST){
            for(int i:SIDES){
                s.box(x-3,17,z+3*i,x+3,17,z+3*i,s.aligned(STRIPPED_OAK_LOG,true));
                s.put(x,18,z+3*i,STRIPPED_SPRUCE_LOG);
                s.hang(x,16,z+3*i);
            }
            Block cloth=land==Tradition.FIR?GREEN_WOOL:land==Tradition.GRAIN?YELLOW_WOOL:RED_WOOL;
            s.flag(x+1,z,21,land==Tradition.FIR?10:5,-1,cloth);
        }else s.flag(x+1,z,21,7,-1,land==Tradition.BAY?CYAN_WOOL:RED_WOOL);
    }

    private static void fire(RelicSite s){
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
            int z=j-3,r=i*i+j*j;
            if(r>18)continue;
            if(r<=10){
                s.column(i,z,22,23,POLISHED_BLACKSTONE);
                s.put(i,24,z,DARK_OAK_LOG);
                s.put(i,25,z,r>6?RED_STAINED_GLASS:SHROOMLIGHT);
                int height=r<=1?31+s.roll(i,1,j,4):r<=4?28+s.roll(i,6,j,4):26+s.roll(i,9,j,3);
                for(int k=26;k<=height;k++){
                    int c=s.roll(i,k,j,8);
                    s.put(i,k,z,k==height?YELLOW_STAINED_GLASS:
                        r<=1||k<=27&&c<=1?OCHRE_FROGLIGHT:c<5?ORANGE_STAINED_GLASS:RED_STAINED_GLASS);
                }
            }else{
                s.put(i,23,z,POLISHED_BLACKSTONE);
                s.put(i,26,z,WAXED_CUT_COPPER);
                if((i+j)%2==0)s.column(i,z,24,25,IRON_BARS);
            }
        }
        for(int side:SIDES){
            s.column(5*side,-3,22,29,STRIPPED_DARK_OAK_LOG);
            s.put(5*side,30,-3,WAXED_CUT_COPPER);
            s.box(3*side,27,-3,5*side,27,-3,s.aligned(STRIPPED_OAK_LOG,true));
            s.column(4*side,-3,24,26,CHAIN);
        }
    }
}
