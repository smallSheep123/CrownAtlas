package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A settlement's own landmark lot, aligned with its incoming street.
 * All four plans meet the centre of the south edge in the local frame. */
final class Signature {
    private Signature(){}
    static final int[] SIDES={-1,1};

    static void paint(Painter p,int cx,int cz,int kind,int turn,int variant){
        if(!p.intersects(cx-19,cz-19,cx+19,cz+19))return;
        RelicSite s=new RelicSite(p,cx,cz,turn,variant);
        switch(kind){
            case 0 -> SignatureGranary.paint(s);
            case 1 -> SignatureRelay.paint(s);
            case 2 -> SignatureBeacon.paint(s);
            case 3 -> SignatureDome.paint(s);
        }
    }

    /** Grade just the apron. Spreading a single square foundation over
     * the entire site would erase the sward between separate wings. */
    static void street(RelicSite s,int from,int to,int half,boolean stone){
        for(int x=max(-half,s.x1);x<=min(half,s.x2);x++)for(int z=max(s.z1,from);z<=min(s.z2,to);z++){
            int a=s.roll(x,1,z,17);
            s.floor(x,0,z,abs(x)==half?(stone?POLISHED_ANDESITE:COBBLESTONE):
                stone?(a<3?ANDESITE:a==3?TUFF:STONE_BRICKS):s.earth(x,z));
        }
        s.path(0,to+1,18,0,min(3,half));
        for(int i:SIDES){
            int x=i*5,y=s.ground(x,15);
            s.floor(x,y,15,COBBLESTONE);
            s.lamp(x,15,y,stone?CHISELED_STONE_BRICKS:STRIPPED_OAK_LOG);
        }
    }

    /** A beam across the wagon. Wheels, iron hubs and a projecting drawbar
     * help make the sheltered yards legible even before people are present. */
    static void cart(RelicSite s,int x,int z,boolean grain){
        s.box(x-1,2,z-3,x+1,2,z+2,s.aligned(STRIPPED_OAK_LOG,false));
        for(int v:new int[]{z-2,z+1}){
            s.box(x-2,2,v,x+2,2,v,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            for(int side:SIDES){
                int u=x+side*2;
                s.put(u,1,v,DARK_OAK_LOG);
                s.put(u,3,v,DARK_OAK_SLAB);
                s.stair(u,2,v-1,SPRUCE_STAIRS,SOUTH);
                s.stair(u,2,v+1,SPRUCE_STAIRS,NORTH);
            }
        }
        for(int side:SIDES){
            s.box(x+side,3,z-3,x+side,3,z+2,s.aligned(STRIPPED_SPRUCE_LOG,false));
            s.box(x+side,2,z+3,x+side,2,z+5,s.aligned(STRIPPED_OAK_LOG,false));
        }
        s.box(x-1,3,z-3,x+1,3,z-3,SPRUCE_PLANKS);
        s.box(x,3,z-2,x,3,z+1,grain?HAY_BLOCK:BROWN_WOOL);
        s.put(x,4,z-1,grain?HAY_BLOCK:GRAY_WOOL);
    }
}
