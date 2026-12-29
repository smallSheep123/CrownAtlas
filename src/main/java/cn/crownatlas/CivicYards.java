package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Long, open-front ranges at the foot of the wall. The service courts
 * face the innermost street instead of pointing into the rampart. */
final class CivicYards {
    private CivicYards(){}
    static void smithy(RelicSite s){
        if(CivicCraft.paint(s))return;
        if(s.tradition()!=Tradition.IRON){
            GuildForge.paint(new PublicCourt(s,false));
            return;
        }
        pavement(s,-13,-13,13,9,0,false);
        // Stone-backed forges have a common timber roof. Chimneys extend
        // through it at two different heights, away from the crane's load.
        for(int x=-12;x<=12;x++){
            stone(s,x,-12,1,7);
            if(x%6==0){
                s.column(x,-3,1,7,STRIPPED_DARK_OAK_LOG);
                s.put(x,1,-3,CHISELED_STONE_BRICKS);
                s.box(x,7,-12,x,7,-3,s.aligned(STRIPPED_SPRUCE_LOG,false));
            }else if(x%3==0)s.hang(x,6,-3);
        }
        s.box(-12,7,-3,12,7,-3,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int x:new int[]{-12,12}){
            for(int z=-11;z<=-4;z++){
                int top=12-abs(z+8);
                s.column(x,z,1,top,z%3==0?STRIPPED_DARK_OAK_LOG:BRICKS);
                if(z%3!=0)s.column(x,z,3,5,ORANGE_STAINED_GLASS);
            }
        }
        rangeRoof(s,-8,6,8,BRICK_STAIRS);
        var rank=CityPlan.rank(s.variant);
        hearth(s,-7,-10,19+3*rank.ordinal());
        hearth(s,6,-10,17);
        if(rank==CityPlan.Rank.CAPITAL){
            // Public inspection of cast blades under the governor's colours.
            for(int x:new int[]{5,9}){
                s.column(x,7,1,7,STRIPPED_DARK_OAK_LOG);
                s.put(x,8,7,LANTERN);
            }
            s.box(5,7,7,9,7,7,s.aligned(STRIPPED_OAK_LOG,true));
            for(int i=6;i<=8;i++){
                s.put(i,6,7,CHAIN);
                s.column(i,7,2,5,IRON_BARS);
            }
        }
        for(int cx:new int[]{-7,6}){
            s.put(cx,1,-5,SMITHING_TABLE);
            s.put(cx,2,-5,s.face(ANVIL,EAST));
            s.put(cx+2,1,-5,CRAFTING_TABLE);
            s.put(cx+2,2,-5,LANTERN);
        }
        // Vertical blades on the back rack, low enough to see from the court.
        for(int x=-2;x<=2;x++){
            s.put(x,1,-11,s.aligned(OAK_LOG,true));
            s.column(x,-11,2,4,IRON_BARS);
            s.put(x,5,-11,s.aligned(STRIPPED_SPRUCE_LOG,true));
        }
        // The public route passes between the practice targets.
        target(s,-5,0);target(s,5,0);
        if(CityPlan.rank(s.variant)!=CityPlan.Rank.KEEP)target(s,10,1);
        crane(s);
        for(int j=0;j<3;j++){
            int z=4+j;
            s.box(10,1,z,13,1,z,s.aligned(DARK_OAK_LOG,true));
            if(j!=0)s.box(10,2,z,13,2,z,s.aligned(SPRUCE_LOG,true));
        }
    }

    private static void rangeRoof(RelicSite s,int centre,int r,int h,Block tile){
        Tradition style=s.tradition();
        tile=switch(style){
            case RED -> BRICK_STAIRS;
            case MAPLE -> DARK_OAK_STAIRS;
            case FIR -> WAXED_WEATHERED_CUT_COPPER_STAIRS;
            case RIVER -> WAXED_OXIDIZED_CUT_COPPER_STAIRS;
            case SAND -> SMOOTH_SANDSTONE_STAIRS;
            case BAY -> RED_SANDSTONE_STAIRS;
            case IRON -> POLISHED_BLACKSTONE_BRICK_STAIRS;
            case FROST -> DEEPSLATE_TILE_STAIRS;
            case GRAIN -> tile;
        };
        for(int i=-r;i<=r;i++){
            int z=centre+i,y=h+r-abs(i);
            s.box(-13,y-1,z,13,y-1,z,s.aligned(STRIPPED_SPRUCE_LOG,true));
            if(i==0)s.box(-13,y,z,13,y,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            else s.box(-13,y,z,13,y,z,s.face(tile,i<0?SOUTH:NORTH));
        }
        int peak=h+r;
        switch(style){
            case FIR,IRON,GRAIN -> {
                // Ventilated hayloft, copper fleche or high soot vents.
                int gap=style==Tradition.FIR?10:style==Tradition.IRON?5:8;
                Block b=style==Tradition.IRON?POLISHED_BLACKSTONE_BRICKS:
                    style==Tradition.FIR?WAXED_WEATHERED_CUT_COPPER:STRIPPED_OAK_WOOD;
                for(int x=-gap;x<=gap;x+=gap){
                    int top=peak+(style==Tradition.FIR&&x==0?7:style==Tradition.GRAIN?2:4);
                    for(int k:SIDES)s.column(x+k,centre,peak+1,top,b);
                    s.box(x-1,top,centre-1,x+1,top,centre+1,b);
                    s.put(x,top+1,centre,b);
                    if(style==Tradition.FIR)s.put(x,top+2,centre,LANTERN);
                }
            }
            case SAND,BAY -> {
                // A second shade over the open work bays.
                for(int x=-12;x<=12;x++){
                    int top=h+1-(3-abs(floorMod(x,6)-3))/2;
                    Block cloth=(x&1)==0?colour(style):WHITE_WOOL;
                    s.box(x,top,-3,x,top,-2,cloth);
                    s.put(x,top-1,-2,cloth);
                    if(x%6==0)s.put(x,top+1,-2,style==Tradition.BAY?SEA_LANTERN:CHISELED_SANDSTONE);
                }
            }
            case RED -> {
                for(int x=-12;x<=12;x+=3){
                    s.put(x,peak+1,centre,BRICKS);s.put(x,peak+2,centre,BRICK_SLAB);
                }
                for(int side:SIDES)colours(s,side*9,-2,h-3,h);
            }
            case FROST,MAPLE,RIVER -> {
                for(int side:SIDES){
                    s.column(side*13,centre,peak+1,peak+2,STRIPPED_DARK_OAK_LOG);
                    s.column(side*14,centre,peak+2,peak+3,STRIPPED_DARK_OAK_LOG);
                    s.put(side*14,peak+4,centre,style==Tradition.FROST?BONE_BLOCK:LANTERN);
                    if(style==Tradition.MAPLE)for(int j=-1;j<=1;j+=2)
                        for(int k=1;k<=4;k++)
                            s.put(side*(10+k),h+(k-1)/2,centre+j*r,MANGROVE_PLANKS);
                }
            }
        }
    }

    private static void hearth(RelicSite s,int x,int z,int h){
        s.box(x-2,1,z-1,x+2,5,z+1,BRICKS);
        s.box(x-1,2,z+1,x+1,3,z+1,AIR);
        for(int i=-1;i<=1;i++){
            s.put(x+i,1,z+1,POLISHED_BLACKSTONE);
            s.put(x+i,2,z,SHROOMLIGHT);
            s.put(x+i,3,z,ORANGE_STAINED_GLASS);
            s.put(x+i,4,z+1,CHISELED_STONE_BRICKS);
        }
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            boolean flue=i==0&&j==0;
            s.column(x+i,z+j,6,h,flue?POLISHED_BLACKSTONE:BRICKS);
            if(!flue)for(int y:new int[]{6,13,h-2,h})s.put(x+i,y,z+j,POLISHED_BLACKSTONE);
            if(!flue&&i*j!=0)s.put(x+i,h+1,z+j,BLACKSTONE_SLAB);
        }
    }

    private static void target(RelicSite s,int x,int z){
        for(int sign:SIDES){
            s.column(x+sign,z,1,4,STRIPPED_OAK_LOG);
            s.put(x+sign,1,z-1,HAY_BLOCK);
        }
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int d=abs(i)+abs(j);
            if(d>3)continue;
            s.put(x+i,4+j,z,d==0?RED_WOOL:d==1?WHITE_WOOL:d==2?RED_WOOL:HAY_BLOCK);
        }
    }

    private static void crane(RelicSite s){
        int x=-10,z=5;
        s.box(x-1,1,z-1,x+1,2,z+1,STONE_BRICKS);
        s.column(x,z,3,17,STRIPPED_DARK_OAK_LOG);
        s.box(-14,13,z,-3,13,z,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(-13,14,z,-4,14,z,s.aligned(STRIPPED_SPRUCE_LOG,true));
        for(int i=1;i<=4;i++)s.column(x+i,z,8+i,9+i,STRIPPED_DARK_OAK_LOG);
        for(int j:SIDES){
            s.box(-14,11,z+j,-13,13,z+j,ANDESITE);
            s.put(-13,13,z+j,s.aligned(OAK_LOG,false));
            s.column(x,z+j,4,7,STRIPPED_SPRUCE_LOG);
        }
        s.column(-4,z,3,12,CHAIN);
        s.box(-5,2,z,-3,2,z,s.aligned(STRIPPED_OAK_LOG,true));
        s.put(-4,1,z,IRON_BLOCK);
        s.put(x,18,z,LANTERN);
    }

    static void stables(RelicSite s){
        if(CivicHorses.paint(s))return;
        if(s.tradition()!=Tradition.RED){
            RemountYard.paint(new PublicCourt(s,true));
            return;
        }
        pavement(s,-13,-13,13,9,0,true);
        // Four open loose boxes. Keep a three-block clear neck in every
        // stall and a full track in front so the whole row can be ridden.
        for(int x=-12;x<=12;x++){
            s.column(x,-12,1,8,SPRUCE_PLANKS);
            if(x%6==0){
                for(int z=-12;z<=-5;z++){
                    s.column(x,z,1,2,STRIPPED_DARK_OAK_LOG);
                    if(z==-5||z==-12)s.column(x,z,3,8,DARK_OAK_LOG);
                    else s.rail(x,3,z,SPRUCE_FENCE,false);
                    s.put(x,5,z,s.aligned(STRIPPED_OAK_LOG,false));
                }
            }else if(x%3==0){
                s.column(x,-12,3,4,LIGHT_BLUE_STAINED_GLASS);
                s.stair(x-1,1,-11,SPRUCE_STAIRS,NORTH);
                s.put(x,1,-11,LIGHT_BLUE_STAINED_GLASS);
                s.stair(x+1,1,-11,SPRUCE_STAIRS,NORTH);
                s.put(x-2,1,-10,HAY_BLOCK);
                s.put(x+2,1,-10,HAY_BLOCK);
                s.put(x,8,-6,s.aligned(STRIPPED_SPRUCE_LOG,false));
                s.hang(x,7,-6);
            }
        }
        s.box(-12,6,-12,12,6,-5,SPRUCE_PLANKS);
        s.box(-12,5,-5,12,5,-5,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(-12,8,-5,12,8,-5,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int side:SIDES){
            for(int z=-11;z<-5;z++){
                s.column(side*12,z,7,13-abs(z+8),STRIPPED_OAK_LOG);
                if(z==-8)s.column(side*12,z,9,11,YELLOW_STAINED_GLASS);
            }
            for(int i=3;i<=10;i++)for(int z=-11;z<=-9;z++){
                int h=7+s.roll(side*i,1,z,3);
                s.column(i*side,z,7,h,HAY_BLOCK);
            }
            for(int i=1;i<=11;i++)if(i%6!=0)s.rail(side*i,7,-5,SPRUCE_FENCE,true);
        }
        rangeRoof(s,-8,6,9,SPRUCE_STAIRS);
        s.ladder(0,-11,1,7,SOUTH);
        // Hoist over the hayloft entrance and a suspended sheaf.
        s.box(-2,9,-9,-2,9,-3,s.aligned(STRIPPED_OAK_LOG,false));
        s.column(-2,-3,7,8,CHAIN);s.put(-2,6,-3,HAY_BLOCK);
        stands(s);
        track(s);
    }

    private static void stands(RelicSite s){
        for(int i=0;i<5;i++){
            int x=-9-i;
            for(int z=0;z<=7;z++){
                s.column(x,z,1,i,SPRUCE_PLANKS);
                s.stair(x,i+1,z,SPRUCE_STAIRS,WEST);
            }
        }
        // Textile shade above the viewing steps, open on the track side.
        for(int z:new int[]{-1,8})for(int x:new int[]{-13,-9}){
            s.column(x,z,1,8,STRIPPED_DARK_OAK_LOG);
            s.box(-13,8,z,-9,8,z,s.aligned(STRIPPED_OAK_LOG,true));
        }
        Tradition style=s.tradition();
        for(int z=-1;z<=8;z++){
            Block b=(z&1)==0?WHITE_WOOL:colour(style);
            for(int x=-14;x<=-8;x++){
                int rise=switch(style){
                    case SAND,BAY -> abs(2*z-7)/4;
                    case IRON,FROST -> 3-abs(x+11);
                    case MAPLE,RIVER -> abs(x+11)/2;
                    default -> 0;
                };
                Block cover=switch(style){
                    case IRON -> DEEPSLATE_TILES;
                    case FROST -> SPRUCE_PLANKS;
                    default -> b;
                };
                s.column(x,z,9,9+rise,cover);
            }
            s.put(-8,8,z,b);
        }
        for(int z:new int[]{-1,8})s.hang(-10,7,z);
    }

    private static void track(RelicSite s){
        // Two low training rails with a bypass on both sides. A pair of
        // house colours frame the unblocked five-block parade entrance.
        for(int u=-6;u<=13;u++){
            if(u< -1||u>4)s.rail(u,1,8,OAK_FENCE,true);
            if(u%5==0&&(u< -1||u>4))s.put(u,1,8,STRIPPED_OAK_LOG);
        }
        for(int z=0;z<=8;z++)for(int x:new int[]{-6,13}){
            s.rail(x,1,z,OAK_FENCE,false);
            if(z%4==0)s.put(x,1,z,STRIPPED_OAK_LOG);
        }
        for(int x:new int[]{-4,7}){
            for(int i=-2;i<=2;i++){
                int z=4+i;
                if(abs(i)==2){
                    s.column(x,z,1,2,STRIPPED_DARK_OAK_LOG);
                    s.put(x,3,z,x<0?WHITE_WOOL:colour(s));
                }else s.put(x,1,z,i==0?colour(s):WHITE_WOOL);
            }
        }
        for(int x:new int[]{-2,5}){
            s.column(x,8,1,8,STRIPPED_DARK_OAK_LOG);
            s.put(x,1,8,CHISELED_STONE_BRICKS);
            s.put(x,9,8,LANTERN);
        }
        s.box(-3,7,8,6,7,8,s.aligned(STRIPPED_SPRUCE_LOG,true));
        for(int i=-3;i<=6;i++)if(i!=-2&&i!=5)s.put(i,8,8,SPRUCE_SLAB);
        for(int x:new int[]{-2,5})colours(s,x,9,4,7);
    }
}
