package cn.crownatlas;

import static cn.crownatlas.Signature.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Greenfield's paired granaries. The large wheel is a hoist crank with a
 * transverse axle and jib; no river, sails or moving machinery are implied. */
final class SignatureGranary {
    private SignatureGranary(){}
    static void paint(RelicSite s){
        street(s,-12,12,3,false);
        store(s,-9,true);
        store(s,9,false);
        s.box(-3,6,-7,3,6,-3,s.aligned(STRIPPED_SPRUCE_LOG,true));
        s.box(-3,11,-7,3,11,-3,s.aligned(STRIPPED_OAK_LOG,true));
        for(int x=-3;x<=3;x++){
            s.rail(x,7,-7,SPRUCE_FENCE,true);
            if(abs(x)>1)s.rail(x,7,-3,SPRUCE_FENCE,true);
            for(int j=-3;j<=3;j++){
                int y=15-abs(j);
                s.put(x,y-1,-5+j,s.aligned(STRIPPED_SPRUCE_LOG,true));
                if(j==0)s.put(x,y,-5,STRIPPED_DARK_OAK_LOG);
                else s.stair(x,y,-5+j,SPRUCE_STAIRS,j<0?SOUTH:NORTH);
            }
        }
        for(int x:new int[]{-3,3})for(int z:new int[]{-7,-3})s.column(x,z,1,11,DARK_OAK_LOG);
        for(int j=0;j<6;j++)for(int x=-1;x<=1;x++){
            int z=2-j;
            s.column(x,z,1,j,SPRUCE_PLANKS);
            s.stair(x,j+1,z,SPRUCE_STAIRS,NORTH);
        }
        for(int x:new int[]{-2,2}){
            for(int j=0;j<6;j++){
                s.column(x,2-j,1,j+1,STRIPPED_SPRUCE_LOG);
                s.rail(x,j+2,2-j,SPRUCE_FENCE,false);
            }
            s.hang(x,10,-5);
        }
        cart(s,-9,-5,true);
        hoist(s);
        flail(s);
    }

    private static void store(RelicSite s,int cx,boolean high){
        if(!s.near(cx,-5,9))return;
        int eave=high?17:14;
        s.pad(cx,-5,5,7,0,COARSE_DIRT);
        for(int i=-5;i<=5;i++)for(int j=-7;j<=7;j++){
            int x=cx+i,z=-5+j;
            if(!s.owns(x,z))continue;
            boolean end=abs(j)==7,edge=abs(i)==5;
            boolean post=(end||j==0)&&(i==0||edge);
            if(post&&!(high&&i==0)){
                s.column(x,z,1,4,SPRUCE_LOG);
                s.put(x,1,z,COBBLESTONE);
                s.put(x,5,z,POLISHED_ANDESITE);
            }
            s.put(x,6,z,end||edge?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS);
            if(j==0||end)s.put(x,5,z,s.aligned(STRIPPED_OAK_LOG,true));
            if(!end&&!edge)continue;
            int top=end?eave+5-abs(i):eave;
            boolean frame=end?(i%3==0||edge):j%3==0;
            s.column(x,z,7,top,frame?DARK_OAK_LOG:high?STRIPPED_OAK_LOG:STRIPPED_BIRCH_LOG);
            for(int h:new int[]{7,12,eave})s.put(x,h,z,s.aligned(STRIPPED_SPRUCE_LOG,end));
            if(end&&abs(i)==4||edge&&!end&&abs(j)==4){
                s.column(x,z,9,11,YELLOW_STAINED_GLASS);
                s.put(x,8,z,OAK_PLANKS);
            }
            if(end&&abs(i)<2)s.column(x,z,eave+1,eave+3,YELLOW_STAINED_GLASS);
            if(edge&&i*cx<0&&abs(j)<=1)s.cut(x,z,7,10);
            if(edge&&i*cx>0&&abs(j)==2)s.column(x,z,8,10,BROWN_STAINED_GLASS);
        }
        for(int dir:SIDES)for(int z:new int[]{-12,-5,2})
            s.stair(cx+6*dir,5,z,STONE_BRICK_STAIRS,dir>0?WEST:EAST);
        for(int i=-6;i<=6;i++){
            int y=eave+7-abs(i),x=cx+i;
            s.box(x,y-1,-13,x,y-1,3,s.aligned(STRIPPED_SPRUCE_LOG,false));
            if(i==0)s.box(x,y,-13,x,y,3,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.box(x,y,-13,x,y,3,s.face(high?DARK_OAK_STAIRS:ACACIA_STAIRS,i<0?EAST:WEST));
        }
        for(int z:new int[]{-10,-5,0}){
            s.box(cx-4,13,z,cx+4,13,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            s.hang(cx,12,z);
        }
        for(int i=-4;i<=4;i++)for(int j=-6;j<=6;j++){
            if(abs(j)<=2||abs(i)<=1)continue;
            int h=7+s.roll(cx+i,3,j,4);
            s.column(cx+i,-5+j,7,h,(i+j)%3==0?YELLOW_WOOL:HAY_BLOCK);
        }
        s.put(cx+1,7,-3,CRAFTING_TABLE);
        s.put(cx+1,8,-3,LANTERN);
        if(high){
            s.flag(cx,-9,eave+8,4,-1,GREEN_WOOL);
        }else{
            // A gilt wheatsheaf on the white gable.
            s.box(cx-3,8,3,cx+3,13,3,GREEN_WOOL);
            s.column(cx,3,8,13,YELLOW_WOOL);
            for(int i:SIDES)for(int j=0;j<3;j++){
                s.put(cx+i,10+j,3,YELLOW_WOOL);
                s.put(cx+2*i,11+j,3,ORANGE_WOOL);
            }
            s.box(cx-1,9,3,cx+1,9,3,WAXED_CUT_COPPER);
        }
    }

    private static void hoist(RelicSite s){
        // The hub projects from the western grain floor. At the rim,
        // alternating dark and light wood separates the treads and spokes.
        s.pad(-9,6,5,2,0,PACKED_MUD);
        s.box(-9,12,1,-9,12,7,s.aligned(STRIPPED_DARK_OAK_LOG,false));
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            int r=i*i+j*j;
            if(r>30)continue;
            if(r>=19)s.put(-9+i,12+j,6,r>=26?DARK_OAK_LOG:OAK_PLANKS);
            else if(i*j==0||abs(abs(i)-abs(j))<=1)s.put(-9+i,12+j,6,STRIPPED_SPRUCE_LOG);
        }
        s.put(-9,12,7,WAXED_CUT_COPPER);
        for(int x:new int[]{-14,-4}){
            s.column(x,5,1,x==-4?22:13,STRIPPED_DARK_OAK_LOG);
            s.put(x,1,5,CHISELED_STONE_BRICKS);
            s.box(x,11,2,x,11,5,s.aligned(STRIPPED_SPRUCE_LOG,false));
        }
        s.box(-14,12,5,-4,12,5,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(-10,20,5,6,20,5,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        s.box(-9,21,5,5,21,5,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(-10,18,5,-9,19,5,POLISHED_ANDESITE);
        for(int n=1;n<=5;n++)s.column(-4+n,5,14+n,15+n,STRIPPED_SPRUCE_LOG);
        s.column(5,5,6,19,CHAIN);
        s.box(4,4,5,6,5,5,HAY_BLOCK);
        s.box(4,4,6,6,4,6,s.aligned(STRIPPED_OAK_LOG,true));
        s.put(-4,23,5,LANTERN);
    }

    private static void flail(RelicSite s){
        // Threshing bench and hay bales beside the cart turn.
        int y=s.ground(11,10);
        s.pad(11,10,4,2,y,COARSE_DIRT);
        for(int i=-4;i<=4;i++){
            int h=abs(i)<=1?3:abs(i)<4?2:1;
            s.column(11+i,9,y+1,y+h,HAY_BLOCK);
            s.put(11+i,y+1,11,s.aligned(STRIPPED_OAK_LOG,true));
        }
        s.put(8,y+2,11,LANTERN);
        s.put(13,y+2,11,CRAFTING_TABLE);
    }
}
