package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;

/** Roadside ruins. The approach is on +Z. Only the walking routes, building
 * floors and the water line have a datum. Broken walls root in local ground. */
final class FallenSites {
    private FallenSites(){}
    static void paint(RelicSite s,int type){
        if(!s.near(0,0,18))return;
        s.path(0,6,14,0,1);
        s.path(0,14,18,s.ground(0,14),1);
        switch(type){
            case 0 -> aqueduct(s);
            case 1 -> abbey(s);
            case 2 -> frontier(s);
            default -> throw new IllegalArgumentException("Unknown fallen site "+type);
        }
    }
    private static void trail(RelicSite s,int x1,int z1,int x2,int z2){
        for(int x=max(s.x1,x1);x<=min(s.x2,x2);x++)
            for(int z=max(s.z1,z1);z<=min(s.z2,z2);z++)
                s.floor(x,0,z,s.roll(x,3,z,7)<2?s.rock(x,0,z):s.earth(x,z));
    }
    private static void scree(RelicSite s,int x,int z,int r){
        for(int i=max(s.x1,x-r);i<=min(s.x2,x+r);i++)
            for(int j=max(s.z1,z-r);j<=min(s.z2,z+r);j++){
                int d=abs(i-x)+abs(j-z);
                if(d>r)continue;
                int g=s.ground(i,j),n=s.roll(i,9,j,10);
                if(d==r&&n<5)continue;
                if(d<r/2||n==3){
                    s.put(i,g,j,MOSS_BLOCK);
                    s.put(i,g+1,j,OAK_LEAVES.defaultBlockState().setValue(PERSISTENT,true));
                }else{
                    s.put(i,g,j,n<4?MOSSY_COBBLESTONE:GRAVEL);
                    if(n>5)s.put(i,g+1,j,n==6?COBBLESTONE:MOSSY_STONE_BRICK_SLAB);
                }
            }
    }
    private static void stump(RelicSite s,int x,int z,int height){
        if(!s.owns(x,z))return;
        int g=s.ground(x,z);
        s.ashlar(x,z,g,g+height);
        int k=s.roll(x,28,z,7);
        if(k==0)s.put(x,g+height+1,z,MOSS_BLOCK);
        else if(k<4)s.put(x,g+height+1,z,k==1?STONE_BRICK_SLAB:MOSSY_COBBLESTONE_SLAB);
    }
    private static Block timber(RelicSite s){
        return switch(s.tradition()){
            case RIVER,FROST,FIR -> STRIPPED_SPRUCE_LOG;
            case SAND,BAY -> STRIPPED_ACACIA_LOG;
            case MAPLE -> STRIPPED_MANGROVE_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
    }

    /** Two superposed arcades at a constant water level. The last bay has
     * lost its masonry, leaving a pair of maintenance boards across the gap. */
    private static void aqueduct(RelicSite s){
        scree(s,-10,-9,3);scree(s,10,1,4);scree(s,6,10,2);scree(s,-6,10,2);
        trail(s,-6,4,1,6);
        trail(s,-1,-8,1,3);
        // Pier axes at -13, -4, 5, 14. The broken western end exposes
        // both the springers and the lining of the dry channel.
        for(int x=max(s.x1,-17);x<=min(s.x2,17);x++){
            int a=abs(floorMod(x+17,9)-4);
            boolean breach=x>=7&&x<=11;
            for(int z=max(s.z1,-7);z<=min(s.z2,-1);z++){
                int d=abs(z+4),g=s.ground(x,z);
                if(d==3){
                    if(a==0||a==1&&x>10)stump(s,x,z,max(2,6-g));
                    continue;
                }
                if(a<=1){
                    s.ashlar(x,z,g,15);
                    s.put(x,5,z,POLISHED_ANDESITE);
                    s.put(x,9,z,CHISELED_STONE_BRICKS);
                    s.put(x,14,z,STONE_BRICKS);
                }else{
                    int soffit=a==2?5:a==3?7:8;
                    if(breach||x<=-16){
                        if(a==2)s.ashlar(x,z,5,7+s.roll(x,0,z,3));
                        else if(a==3&&z%2==0)s.ashlar(x,z,7,8);
                        continue;
                    }
                    s.ashlar(x,z,soffit,9);
                    s.put(x,soffit,z,d==2?POLISHED_ANDESITE:s.rock(x,soffit,z));
                    s.ashlar(x,z,soffit==5?12:soffit+6,15);
                }
                s.put(x,16,z,d==2?POLISHED_ANDESITE:BRICKS);
                if(d==2&&!(x>=-5&&x<=-4&&z==-2)){
                    s.put(x,17,z,s.rock(x,17,z));
                    if(s.roll(x,21,z,9)>2)s.put(x,18,z,STONE_BRICK_SLAB);
                }else if(d==1&&x<5&&s.roll(x,27,z,7)==0)s.put(x,16,z,MOSS_BLOCK);
            }
        }
        Block wood=timber(s);
        for(int z=-5;z<=-4;z++){
            s.box(5,15,z,13,15,z,s.aligned(wood,true));
            s.box(6,16,z,12,16,z,SPRUCE_PLANKS);
        }
        // Only the north rail survived. Its ends are tied to the stone lips.
        s.box(6,16,-6,12,16,-6,s.aligned(wood,true));
        for(int x=6;x<=12;x++)s.rail(x,17,-6,SPRUCE_FENCE,true);
        receivingTower(s);
        scaffold(s,wood);
    }

    /** The receiving cistern outlived its roof. Slits in the upper chamber
     * frame the far landscape when entering from the maintenance boards. */
    private static void receivingTower(RelicSite s){
        for(int x=max(s.x1,12);x<=min(s.x2,16);x++)
            for(int z=max(s.z1,-8);z<=min(s.z2,0);z++){
                int a=abs(x-14),b=abs(z+4);
                if(a<2&&b<4)continue;
                if(x==12&&b<3)continue;
                int high=(x==16?24:x==12?19:22)+(z<-4?2:0)+s.roll(x,25,z,3);
                s.ashlar(x,z,s.ground(x,z),high);
                for(int y=4;y<=16;y+=6)s.put(x,y,z,y==10?CHISELED_STONE_BRICKS:POLISHED_ANDESITE);
                if(a==0||b==0){
                    s.column(x,z,6,8,IRON_BARS);
                    s.cut(x,z,18,21);
                    s.put(x,17,z,MOSSY_STONE_BRICKS);
                }
                if(x==16&&b==2)s.cut(x,z,18,20);
                if(s.roll(x,22,z,3)==0)s.put(x,high+1,z,STONE_BRICK_SLAB);
            }
        s.put(15,17,-4,LANTERN);
    }

    /** Two eight-riser flights, joined by a landing on the west. Nobody
     * needs to jump or use a ladder to reach the far inspection platform. */
    private static void scaffold(RelicSite s,Block wood){
        if(!s.near(-10,2,7))return;
        for(int x:new int[]{-15,-11,-7,-4})for(int z:new int[]{1,5}){
            if(!s.owns(x,z))continue;
            int top=z==5?max(1,-x-6):x==-15?8:min(16,22+x);
            if(x==-4&&z==5)continue;
            s.column(x,z,s.ground(x,z),top-1,wood);
        }
        for(int i=0;i<8;i++){
            int west=-6-i,east=-13+i,low=i+1,high=9+i;
            for(int z=4;z<=5;z++){
                if(i<=3)s.floor(west,0,z,s.earth(west,z));
                s.put(west,low-1,z,s.aligned(wood,false));
                s.stair(west,low,z,SPRUCE_STAIRS,WEST);
            }
            for(int z=1;z<=2;z++){
                s.put(east,high-1,z,s.aligned(wood,false));
                s.stair(east,high,z,SPRUCE_STAIRS,EAST);
            }
            s.put(west,low,6,SPRUCE_PLANKS);
            if(i%3!=1)s.rail(west,low+1,6,SPRUCE_FENCE,true);
            s.put(east,high,0,SPRUCE_PLANKS);
            if(i%4!=2)s.rail(east,high+1,0,SPRUCE_FENCE,true);
        }
        s.box(-15,8,1,-14,8,6,SPRUCE_PLANKS);
        s.box(-5,16,-1,-4,16,2,SPRUCE_PLANKS);
        for(int z=1;z<=6;z++)s.rail(-15,9,z,SPRUCE_FENCE,false);
        for(int x:new int[]{-15,-11,-7}){
            if(s.owns(x,6))s.column(x,6,s.ground(x,6),min(8,-x-5),wood);
            if(s.owns(x,0))s.column(x,0,s.ground(x,0),max(8,22+x),wood);
        }
        // Windlass with an empty chain hanging in the broken bay.
        s.column(-4,-1,17,21,wood);
        s.box(-8,21,-1,-3,21,-1,s.aligned(wood,true));
        s.column(-8,-1,10,20,CHAIN);
        s.put(-8,9,-1,IRON_BARS);
        s.put(-4,22,-1,LANTERN);
    }

    /** The nave is roofless. A single surviving west arcade frames the
     * rose, while the lower east arcade shelters steps to a storeroom. */
    private static void abbey(RelicSite s){
        scree(s,6,11,3);scree(s,-11,7,3);scree(s,1,-14,3);
        trail(s,-1,-8,1,5);
        trail(s,-4,-8,4,-6);
        trail(s,2,4,10,6);
        for(int x=-5;x<=5;x++)for(int z=8;z<=9;z++){
            int a=abs(x);
            if(a==2||a==3){
                if(!s.owns(x,z))continue;
                s.ashlar(x,z,s.ground(x,z),x<0?9-a:8-a);
                s.put(x,4,z,POLISHED_ANDESITE);
            }else if(a>=4)stump(s,x,z,x>0?1:4);
            else if(x<0)s.ashlar(x,z,5,6);
        }
        for(int side:new int[]{-1,1})for(int z=-10;z<=8;z++){
            int x=side*5;
            if(!s.owns(x,z))continue;
            int span=floorMod(z+10,6),a=min(span,6-span);
            boolean gap=side==1&&z>=-3&&z<=1;
            int low=a==0?s.ground(x,z):a==1?5:a==2?7:8;
            if(gap){
                if(a==1)s.ashlar(x,z,5,6);
                if(z==-1||z==0)stump(s,x,z,1);
                continue;
            }
            int high=(side<0?12:9)+(a==0?1:0);
            if(side<0&&z>2)high-=2;
            s.ashlar(x,z,low,high);
            if(a==0){
                s.put(x,4,z,CHISELED_STONE_BRICKS);
                s.put(x,7,z,MOSSY_COBBLESTONE);
                s.put(x,high+1,z,STONE_BRICK_SLAB);
            }else{
                s.put(x,low,z,a==3?CHISELED_STONE_BRICKS:MOSSY_STONE_BRICKS);
                if(high>=11&&a==3)s.cut(x,z,10,11);
            }
            if(side<0&&z%4==0)s.put(x,high+1,z,MOSS_BLOCK);
        }
        for(int x=-6;x<=6;x++){
            if(!s.owns(x,-10))continue;
            int a=abs(x);
            int peak=20-a-(x>3?3:0);
            s.ashlar(x,-10,s.ground(x,-10),peak);
            if(a<=1||a==4){
                s.column(x,-10,2,4,GRAY_STAINED_GLASS);
                s.put(x,5,-10,MOSSY_STONE_BRICKS);
            }
            if(a<=4)s.put(x,peak+1,-10,DEEPSLATE_BRICK_SLAB);
            for(int dy=-5;dy<=5;dy++){
                int r=x*x+dy*dy,y=11+dy;
                if(r>28)continue;
                if(r>=18){
                    s.put(x,y,-10,r>24?MOSSY_STONE_BRICKS:CALCITE);
                    s.put(x,y,-9,s.rock(x,y,-9));
                }else if(r==0)s.put(x,y,-10,HONEYCOMB_BLOCK);
                else if(a==abs(dy)||x==0||dy==0)s.put(x,y,-10,POLISHED_ANDESITE);
                else if(x>0&&dy<0&&r>8)s.put(x,y,-10,AIR);
                else s.put(x,y,-10,r<7?YELLOW_STAINED_GLASS:x*dy<0?CYAN_STAINED_GLASS:RED_STAINED_GLASS);
            }
        }
        for(int x:new int[]{-6,6})for(int z=-11;z<=-8;z++){
            if(!s.owns(x,z))continue;
            int h=(x<0?16:11)-abs(z+10)*3;
            s.ashlar(x,z,s.ground(x,z),h);
            s.put(x,h+1,z,POLISHED_ANDESITE_SLAB);
        }
        // Desecrated altar, two remaining pew ends and the south-facing
        // bell opening. Leave a standing space at (0,0,-7).
        s.box(-1,1,-8,1,1,-8,SMOOTH_STONE);
        s.put(-1,2,-8,FLOWER_POT);
        s.put(1,2,-8,LANTERN);
        for(int x:new int[]{-3,3})for(int z:new int[]{-3,0,3}){
            if(s.owns(x,z))s.stair(x,s.ground(x,z)+1,z,SPRUCE_STAIRS,SOUTH);
        }
        belfry(s);
        cellar(s);
    }
    private static void belfry(RelicSite s){
        if(!s.near(-10,-10,5))return;
        for(int x=max(s.x1,-13);x<=min(s.x2,-7);x++)
            for(int z=max(s.z1,-13);z<=min(s.z2,-7);z++){
                int u=abs(x+10),v=abs(z+10),r=max(u,v),a=min(u,v);
                if(r==3){
                    int top=24-(z==-7&&x<=-11?2:0);
                    s.ashlar(x,z,s.ground(x,z),top);
                    if(a<2){
                        s.cut(x,z,17,21-a);
                        if(z==-7)s.cut(x,z,1,5-a);
                        if(a==0)s.cut(x,z,9,12);
                    }
                    s.put(x,15,z,CHISELED_STONE_BRICKS);
                    if(a==3)s.ashlar(x,z,top+1,top+2+s.roll(x,7,z,3));
                }
                s.put(x,14,z,STONE_BRICKS);
                if(r==2&&a==2)s.column(x,z,15,23,STRIPPED_SPRUCE_LOG);
            }
        s.box(-13,22,-10,-7,22,-10,s.aligned(STRIPPED_SPRUCE_LOG,true));
        s.column(-10,-10,19,21,WAXED_WEATHERED_COPPER);
        s.box(-11,18,-11,-9,18,-9,WAXED_WEATHERED_CUT_COPPER);
        s.put(-10,17,-10,IRON_BARS);
    }

    /** The roof of the cellar remains below the paths. Steps turn out of
     * the aisle towards -Z, then pass beneath a low barrel vault. */
    private static void cellar(RelicSite s){
        if(!s.near(9,-5,10))return;
        for(int x=max(s.x1,5);x<=min(s.x2,13);x++)
            for(int z=max(s.z1,-14);z<=min(s.z2,-5);z++){
                int u=abs(x-9);
                s.ashlar(x,z,-9,-8);
                boolean wall=u==4||z==-14||z==-5&&u>=2;
                int ceiling=-2-(u==3?2:u==2?1:0);
                if(wall)s.ashlar(x,z,-7,-2);
                else{
                    s.cut(x,z,-7,ceiling-1);
                    s.ashlar(x,z,ceiling,-2);
                    if(u==3&&z%3==0){
                        s.ashlar(x,z,-7,-5);
                        s.put(x,-5,z,CHISELED_STONE_BRICKS);
                    }
                }
            }
        for(int k=0;k<8;k++){
            // The high (south) half of the first tread meets the apron
            // flush. Its lower half starts the descent towards the vault.
            int z=3-k,y=-k;
            for(int x=7;x<=11;x++){
                if(!s.owns(x,z))continue;
                if(x==7||x==11){
                    s.ashlar(x,z,y-1,max(0,s.ground(x,z)));
                }else{
                    s.ashlar(x,z,y-2,y-1);
                    s.cut(x,z,y+1,max(1,s.ground(x,z)+1));
                    s.stair(x,y,z,MOSSY_STONE_BRICK_STAIRS,SOUTH);
                    if(k>=5)s.ashlar(x,z,y+4,0);
                }
            }
        }
        if(s.owns(7,3))s.put(7,max(0,s.ground(7,3))+1,3,LANTERN);
        if(s.owns(11,3))s.put(11,max(0,s.ground(11,3))+1,3,CHISELED_STONE_BRICKS);
        s.box(6,-7,-12,6,-6,-10,SPRUCE_PLANKS);
        s.box(10,-7,-13,11,-7,-13,BOOKSHELF);
        s.put(7,-7,-11,CAULDRON);
        s.put(9,-4,-11,CHAIN);
        s.put(9,-3,-11,CHAIN);
        s.hang(9,-5,-11);
    }

    /** The yard lies between a broken stone watchtower, the hulk of a
     * timber bunkhouse and an elevated engine looking out over the north. */
    private static void frontier(RelicSite s){
        scree(s,5,-12,3);scree(s,12,8,3);scree(s,1,-8,3);
        for(int x=-15;x<=15;x++){
            int a=abs(x);
            if(a>=3){
                int h=a<=4?7-a/2:a>=10&&x>0?1:2+s.roll(x,0,12,3);
                stump(s,x,12,h);
                if(a==3||a==4)stump(s,x,11,h+1);
            }
            if(x>0&&(x<5||x>9))stump(s,x,-14,x<5?3-x/3:1+(x-10)/2);
        }
        for(int z=-14;z<=11;z++){
            if(z>2||z< -4)stump(s,-15,z,3+s.roll(3,2,z,3));
            if(z<7&&z!=-2&&z!=-3)stump(s,15,z,z<0?5+s.roll(4,1,z,3):3);
        }
        trail(s,-1,-3,1,5);
        trail(s,-8,-3,-2,-1);
        trail(s,-6,4,-2,6);
        trail(s,2,4,10,6);
        Block wood=timber(s);
        watchtower(s,wood);
        engine(s,wood);
        barracks(s,wood);
    }
    private static void watchtower(RelicSite s,Block wood){
        if(!s.near(-7,-9,6))return;
        for(int x=max(s.x1,-13);x<=min(s.x2,-1);x++)
            for(int z=max(s.z1,-15);z<=min(s.z2,-3);z++){
                int u=x+7,v=z+9,a=abs(u),b=abs(v);
                boolean tower=RelicSite.oct(u,v,5),core=RelicSite.oct(u,v,4);
                if(!tower){
                    if(a==6&&b<=1||b==6&&a==2)stump(s,x,z,6-a/3);
                    continue;
                }
                s.floor(x,0,z,s.rock(x,0,z));
                boolean breach=u>=3&&v>=-1;
                if(!core){
                    int fall=breach?5+s.roll(x,0,z,4):17+s.roll(x,1,z,4)+(v<0?2:0);
                    s.ashlar(x,z,1,fall);
                    if(!breach){
                        s.put(x,8,z,CHISELED_STONE_BRICKS);
                        s.put(x,15,z,POLISHED_ANDESITE);
                        if(a==2&&b==5||a==5&&b==0){
                            s.cut(x,z,3,5);s.cut(x,z,11,12);
                        }
                    }
                    if(v==5&&a<=1)s.cut(x,z,1,5-a);
                    if(a==5&&v==1)s.cut(x,z,1,3);
                }else{
                    if(!breach||v<=1)s.put(x,8,z,u%3==0?s.aligned(wood,false):SPRUCE_PLANKS.defaultBlockState());
                    if(!breach&&!(u>0&&v>1))s.put(x,16,z,s.rock(x,16,z));
                }
            }
        s.column(-7,-14,1,18,wood);
        s.ladder(-7,-13,1,17,SOUTH);
        s.column(-9,-11,17,18,CHISELED_STONE_BRICKS);
        s.put(-9,19,-11,LANTERN);
        s.column(-10,-10,1,7,wood);
        s.put(-10,9,-10,LANTERN);
        s.column(-4,-12,17,22,wood);
        s.box(-4,22,-12,0,22,-12,s.aligned(wood,true));
        s.column(0,-12,18,21,CHAIN);
        s.hang(0,17,-12);
    }

    private static void engine(RelicSite s,Block wood){
        if(!s.near(9,-4,8))return;
        for(int x=max(s.x1,4);x<=min(s.x2,14);x++)
            for(int z=max(s.z1,-10);z<=min(s.z2,-1);z++){
                int a=abs(x-9);
                if(a==5&&z>=-2||a>=4&&z==-10)continue;
                boolean leg=(a==4||a==0)&&(z==-9||z==-5||z==-2);
                if(leg)s.column(x,z,s.ground(x,z),4,wood);
                if(a==4)s.put(x,4,z,s.aligned(wood,false));
                else if(z==-9||z==-5||z==-2)s.put(x,4,z,s.aligned(wood,true));
                s.put(x,5,z,SPRUCE_PLANKS);
                if(a==5&&z<=-4&&z%4!=0)s.rail(x,6,z,SPRUCE_FENCE,false);
            }
        for(int i=0;i<5;i++)for(int x=8;x<=10;x++){
            int z=3-i;
            s.floor(x,i,z,s.rock(x,i,z));
            s.stair(x,i+1,z,STONE_BRICK_STAIRS,NORTH);
        }
        // Oak carriage, bronze winch, two backswept limbs and the stone bolt.
        for(int x:new int[]{8,10}){
            s.box(x,6,-8,x,6,-4,s.aligned(wood,false));
            s.column(x,-7,7,8,wood);
            s.put(x,7,-4,WAXED_CUT_COPPER);
        }
        s.box(8,7,-7,10,7,-7,s.aligned(wood,true));
        s.box(9,8,-10,9,8,-4,s.aligned(wood,false));
        s.box(9,9,-10,9,9,-6,s.aligned(STRIPPED_BIRCH_LOG,false));
        s.put(9,9,-11,POLISHED_DEEPSLATE);
        s.put(9,8,-4,WAXED_CUT_COPPER);
        for(int sign:new int[]{-1,1}){
            for(int i=1;i<=4;i++){
                int x=9+sign*i;
                s.put(x,8,-8+(i>2?1:0),s.aligned(wood,true));
                if(i==3)s.put(x,8,-8,WAXED_CUT_COPPER);
                s.put(x,8,-5-(i-1)/2,s.aligned(CHAIN,true));
                if(i==3)s.put(x,8,-5,s.aligned(CHAIN,false));
            }
        }
        s.put(6,6,-3,LANTERN);
    }
    private static void barracks(RelicSite s,Block wood){
        if(!s.near(-10,6,6))return;
        for(int x=max(s.x1,-14);x<=min(s.x2,-6);x++)
            for(int z=max(s.z1,1);z<=min(s.z2,10);z++){
                int a=abs(x+10);
                boolean post=a==4&&(z-1)%3==0;
                boolean entrance=x==-6&&z>=4&&z<=6;
                boolean fallen=z<4&&x>=-11;
                s.floor(x,0,z,z<4?s.earth(x,z):SPRUCE_PLANKS);
                if((a==4||z==1||z==10)&&!entrance){
                    int h=fallen?1:4;
                    s.ashlar(x,z,1,min(h,2));
                    s.column(x,z,3,h,SPRUCE_PLANKS);
                    if(post)s.column(x,z,1,h,wood);
                    else if(a==4&&z%3==2)s.cut(x,z,3,3);
                    if(z==10)s.column(x,z,5,8-a,SPRUCE_PLANKS);
                }
                if(fallen)continue;
                if(a==4)s.put(x,5,z,s.aligned(wood,false));
                if((z==7||z==10)&&a<4)s.put(x,5,z,s.aligned(wood,true));
                int h=9-a;
                if(a==0)s.put(x,h,z,s.aligned(wood,false));
                else s.stair(x,h,z,DARK_OAK_STAIRS,x< -10?EAST:WEST);
                if(a<4)s.put(x,h-1,z,DARK_OAK_PLANKS);
            }
        for(int z:new int[]{4,7}){
            s.box(-13,1,z,-11,1,z,SPRUCE_PLANKS);
            s.put(-13,2,z,GRAY_CARPET);
            s.put(-12,2,z,BROWN_CARPET);
            s.column(-11,z+1,1,3,wood);
            s.box(-13,3,z,-11,3,z,SPRUCE_SLAB);
        }
        s.put(-8,1,9,CRAFTING_TABLE);
        s.put(-8,2,9,LANTERN);
        s.put(-7,1,9,s.face(FURNACE,NORTH));
    }
}
