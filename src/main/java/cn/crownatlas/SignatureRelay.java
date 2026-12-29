package cn.crownatlas;

import static cn.crownatlas.Signature.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A postal yard whose gate and bell are on one axis. The two wings
 * offer shelter to mounts and travellers. Their braces continue into the
 * elevated gallery that carries the signal bell above the central passage. */
final class SignatureRelay {
    private SignatureRelay(){}
    static void paint(RelicSite s){
        street(s,-14,12,5,false);
        for(int sign:SIDES)wing(s,10*sign);
        gate(s);
        spire(s);
        cart(s,-2,-9,false);
        // The sprint lane comes out under the gallery and into the open yard.
        for(int x:new int[]{-5,5}){
            s.put(x,1,-11,STRIPPED_DARK_OAK_LOG);
            s.put(x,2,-11,LANTERN);
            for(int j=-10;j<=-7;j++)s.rail(x,1,j,SPRUCE_FENCE,false);
        }
    }

    private static void wing(RelicSite s,int cx){
        int side=cx<0?-1:1;
        if(!s.near(cx,-3,12))return;
        s.pad(cx,-3,4,10,0,PACKED_MUD);
        for(int u=-4;u<=4;u++)for(int v=-10;v<=10;v++){
            int x=cx+u,z=-3+v;
            if(!s.owns(x,z))continue;
            boolean end=abs(v)==10,wall=abs(u)==4;
            s.put(x,7,z,SPRUCE_PLANKS);
            if(!end&&!wall)continue;
            boolean post=end&&(u==0||wall)||wall&&v%5==0;
            if(post||end||u==4*side){
                s.column(x,z,1,6,post?DARK_OAK_LOG:SPRUCE_PLANKS);
                if(!post&&v%3==0)s.column(x,z,3,4,YELLOW_STAINED_GLASS);
                s.put(x,1,z,s.rock(x,1,z));
            }
            if(end&&z>0&&abs(u)<=1)s.cut(x,z,1,4);
            s.put(x,6,z,s.aligned(STRIPPED_SPRUCE_LOG,end));
            s.put(x,7,z,s.aligned(STRIPPED_DARK_OAK_LOG,end));
            int top=end?16-abs(u):12;
            s.column(x,z,8,top,post?DARK_OAK_LOG:STRIPPED_BIRCH_LOG);
            if(abs(u)==2&&end||wall&&abs(v)%5==2)s.column(x,z,9,10,LIGHT_BLUE_STAINED_GLASS);
            if(u==-4*side&&z>=3&&z<=5)s.cut(x,z,8,11);
            if(end&&u==0)s.column(x,z,13,15,YELLOW_STAINED_GLASS);
            s.put(x,12,z,s.aligned(STRIPPED_OAK_LOG,end));
        }
        for(int i=-5;i<=5;i++){
            int y=18-abs(i);
            s.box(cx+i,y-1,-14,cx+i,y-1,8,s.aligned(STRIPPED_SPRUCE_LOG,false));
            if(i==0)s.box(cx+i,y,-14,cx+i,y,8,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.box(cx+i,y,-14,cx+i,y,8,s.face(BRICK_STAIRS,i<0?EAST:WEST));
        }
        for(int z:new int[]{-8,-3,2}){
            s.box(cx-3,6,z,cx+3,6,z,s.aligned(STRIPPED_OAK_LOG,true));
            s.box(cx-3,12,z,cx+3,12,z,s.aligned(STRIPPED_OAK_LOG,true));
            s.hang(cx,11,z);
            if(z<=-3){
                for(int i=-2;i<=3;i++)s.rail(cx+side*i,1,z,OAK_FENCE,true);
                for(int j:new int[]{-1,1})s.put(cx+side*3,1,z+j,HAY_BLOCK);
            }
        }
        for(int z:new int[]{-11,-6,-1,4}){
            int x=cx+side*2;
            s.put(x,8,z-1,WHITE_WOOL);
            s.box(x,8,z,x,8,z+1,side<0?BLUE_WOOL:RED_WOOL);
            s.put(x,8,z+2,SPRUCE_SLAB);
            s.put(x+side,8,z,BOOKSHELF);s.put(x+side,9,z,LANTERN);
        }
        for(int x=cx-3;x<=cx+3;x++)if(abs(x-cx)>1)s.stair(x,1,6,SPRUCE_STAIRS,NORTH);
        s.hang(cx,5,2);
    }

    private static void gate(RelicSite s){
        // The central arch is seven wide at its base and five high at the
        // shoulders. Steps and two ladder wells are in the side abutments.
        for(int i=-5;i<=5;i++)for(int v=0;v<=8;v++){
            int a=abs(i);
            if(a>=4){
                s.ashlar(i,v,1,7);
                if(v>=1&&v<=6)s.cut(i,v,1,5);
                if(v==0&&a==4)s.cut(i,v,1,4);
                if(v==8)s.column(i,v,1,6,POLISHED_ANDESITE);
            }else{
                int h=7-a/2;
                s.ashlar(i,v,h,7);
                if(v==0||v==8)s.put(i,h,v,SMOOTH_SANDSTONE);
            }
            s.put(i,7,v,SPRUCE_PLANKS);
            if(a==5||v==0||v==8){
                boolean posts=a==5&&v%4==0||a%4==0&&(v==0||v==8);
                s.column(i,v,8,15,posts?STRIPPED_DARK_OAK_LOG:WHITE_TERRACOTTA);
                if(a==5&&v>=3&&v<=5)s.cut(i,v,8,11);
                if(a==2&&(v==0||v==8))s.column(i,v,9,13,ORANGE_STAINED_GLASS);
                s.put(i,14,v,s.aligned(STRIPPED_SPRUCE_LOG,v==0||v==8));
            }
            s.put(i,15,v,DARK_OAK_PLANKS);
        }
        for(int i:SIDES){
            int x=4*i;
            s.column(x,7,1,16,DARK_OAK_LOG);
            s.ladder(x,6,1,16,NORTH);
            s.column(x,9,1,5,STRIPPED_SPRUCE_LOG);
            s.put(x,6,9,LANTERN);
            s.box(x-1,14,9,x+1,14,9,s.aligned(STRIPPED_SPRUCE_LOG,true));
            for(int j=-1;j<=1;j++){
                s.column(x+j,9,9+abs(j),13,BLUE_WOOL);
                s.put(x+j,12,9,WHITE_WOOL);
            }
        }
        s.put(0,12,9,WAXED_CUT_COPPER);
        s.column(0,9,10,11,YELLOW_WOOL);
        s.put(0,13,9,CHAIN);
        s.put(0,14,9,STRIPPED_DARK_OAK_LOG);
        s.hang(0,6,4);
    }

    private static void spire(RelicSite s){
        // Slender birch frame with a bronze bell, cross braces, a steep
        // two-slope slate helm and a swallow-tailed gold direction vane.
        for(int x=-4;x<=4;x++)for(int z=0;z<=8;z++){
            int v=z-4;
            if(abs(x)==4||abs(v)==4){
                // Keep both the rung and its backing where the ladder exits.
                if(abs(x)!=4||z<6||z>7)s.put(x,16,z,abs(x)==4&&abs(v)==4?STONE_BRICKS:SPRUCE_SLAB);
                s.put(x,23,z,s.aligned(STRIPPED_DARK_OAK_LOG,abs(v)==4));
                if(abs(x)==4&&abs(v)==4)s.column(x,z,16,26,DARK_OAK_LOG);
            }
        }
        for(int i:SIDES)for(int j:SIDES){
            int x=3*i,z=4+3*j;
            s.column(x,z,16,23,STRIPPED_BIRCH_LOG);
            s.column(x,z,16,17,STRIPPED_DARK_OAK_LOG);
            s.put(x,18,z,CHISELED_STONE_BRICKS);
            s.box(x,22,z,4*i,22,4+4*j,STRIPPED_DARK_OAK_LOG);
            for(int n=0;n<3;n++){
                s.column(x-i*n,z,20+n,21+n,STRIPPED_OAK_LOG);
                s.column(x,z-j*n,20+n,21+n,STRIPPED_OAK_LOG);
            }
        }
        s.box(-4,23,4,4,23,4,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        s.put(0,22,4,CHAIN);s.put(0,21,4,WAXED_COPPER_BLOCK);
        for(int x=-1;x<=1;x++)for(int j=-1;j<=1;j++){
            s.put(x,19,4+j,WAXED_CUT_COPPER);
            if(abs(x)+abs(j)<2)s.put(x,20,4+j,WAXED_EXPOSED_CUT_COPPER);
        }
        s.put(0,18,4,RAW_GOLD_BLOCK);
        for(int x=-6;x<=6;x++)for(int v=-6;v<=6;v++){
            int d=6-max(abs(x),abs(v)),h=25+d+max(0,d-2)*2;
            s.column(x,4+v,h-(d>=3?3:1),h,d==1?WAXED_WEATHERED_CUT_COPPER:DEEPSLATE_TILES);
            if(d<2)s.stair(x,h,4+v,DEEPSLATE_TILE_STAIRS,abs(x)>abs(v)?
                x<0?EAST:WEST:v<0?SOUTH:NORTH);
        }
        s.column(0,4,40,44,IRON_BARS);
        s.put(0,45,4,RAW_GOLD_BLOCK);
        s.box(-4,43,4,3,43,4,WAXED_CUT_COPPER);
        for(int j:new int[]{42,44}){
            s.put(-3,j,4,YELLOW_WOOL);s.put(3,j,4,BLUE_WOOL);s.put(4,j,4,BLUE_WOOL);
        }
    }
}
