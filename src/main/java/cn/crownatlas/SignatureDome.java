package cn.crownatlas;

import static cn.crownatlas.Signature.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A merchants' navigation hall. The sighting tube passes through the
 * southern shutter in the meridian of the ribbed copper hemisphere. */
final class SignatureDome {
    private SignatureDome(){}
    static void paint(RelicSite s){
        street(s,9,13,4,true);
        drum(s);
        meridian(s);
        optics(s);
        armillary(s,-12,11);
        for(int v:new int[]{-8,-4,0,4}){
            for(int i:SIDES){
                int x=i*14;
                s.floor(x,0,v,POLISHED_ANDESITE);
                s.column(x,v,1,2,CHISELED_STONE_BRICKS);
                s.put(x,3,v,v%8==0?WAXED_EXPOSED_CUT_COPPER:LANTERN);
            }
        }
    }

    private static void drum(RelicSite s){
        for(int i=-12;i<=12;i++)for(int j=-12;j<=12;j++){
            int d=i*i+j*j,z=j-2;
            if(!s.owns(i,z)||d>144)continue;
            boolean wall=d>=81&&d<117;
            boolean cut=j>0&&abs(i)<=2;
            boolean flute=(abs(i)==6||abs(j)==6||i*j==0);
            if(d<117){
                boolean ray=abs(i)==abs(j)||i*j==0;
                s.floor(i,0,z,wall?POLISHED_DIORITE:ray?WAXED_CUT_COPPER:
                    d>43&&d<60?DEEPSLATE_BRICKS:CALCITE);
                if(wall){
                    s.column(i,z,1,9,SMOOTH_SANDSTONE);
                    s.put(i,1,z,POLISHED_ANDESITE);
                    s.put(i,8,z,CHISELED_SANDSTONE);
                    if(cut)s.cut(i,z,1,7-abs(i));
                    else if(flute)s.column(i,z,3,7,LIGHT_BLUE_STAINED_GLASS);
                }
            }
            s.put(i,10,z,d>=94?POLISHED_DIORITE:d>=88?WAXED_CUT_COPPER:SPRUCE_PLANKS);
            if(d>=117){
                s.put(i,9,z,STONE_BRICKS);
                s.put(i,11,z,abs(i*j)%5==0?POLISHED_ANDESITE:STONE_BRICK_SLAB);
            }
        }
        // Four broad quoins turn into the short upper colonnade.
        for(int a:SIDES)for(int b:SIDES){
            for(int k:new int[]{2,6}){
                int i=k*a,j=(k==6?7:9)*b;
                for(int axis=0;axis<=1;axis++){
                    int x=axis==0?i:j,z=(axis==0?j:i)-2;
                    if(x==2&&z>0||x==-2&&z>0)continue;
                    s.column(x,z,1,8,POLISHED_DIORITE);
                    s.put(x,9,z,CHISELED_SANDSTONE);
                    s.column(x,z,11,16,POLISHED_DIORITE);
                    s.put(x,11,z,CHISELED_SANDSTONE);
                    s.put(x,16,z,CHISELED_SANDSTONE);
                }
            }
            int x=5*a,z=5*b-2;
            s.column(x,z,1,9,POLISHED_DIORITE);
            s.put(x,1,z,CHISELED_SANDSTONE);
            s.put(x,9,z,CHISELED_SANDSTONE);
        }
        for(int i:SIDES){
            s.hang(i*4,9,-6);
            s.hang(i*4,9,2);
            s.box(7*i,1,-5,7*i,4,1,BOOKSHELF);
            s.box(5*i,1,-4,5*i,1,0,s.aligned(STRIPPED_OAK_LOG,false));
            s.put(i*5,2,0,LANTERN);
            s.stair(i*4,1,-2,SPRUCE_STAIRS,i<0?EAST:WEST);
            s.column(3*i,9,1,5,POLISHED_DIORITE);
            s.floor(i*3,0,9,POLISHED_ANDESITE);
            s.put(i*3,6,9,LANTERN);
        }
        // The observer climbs through the rear of the balcony, leaving
        // the centreline and the sighting slit unobstructed.
        s.column(0,-11,1,11,STRIPPED_SPRUCE_LOG);
        s.ladder(0,-10,1,11,SOUTH);
        s.box(-1,1,-3,1,1,-1,POLISHED_BLACKSTONE);
        s.put(0,2,-2,SEA_LANTERN);
        s.put(0,3,-2,LIGHT_BLUE_STAINED_GLASS);
        for(int i:SIDES){
            s.put(i,2,-2,WAXED_CUT_COPPER_SLAB);
            s.put(0,2,i-2,WAXED_CUT_COPPER_SLAB);
        }
    }

    private static void meridian(RelicSite s){
        for(int x=-10;x<=10;x++)for(int j=-10;j<=10;j++){
            int q=x*x+j*j,z=j-2;
            if(q>109||!s.owns(x,z))continue;
            int top=17+(int)round(sqrt(max(0,104-q)));
            int lower=17+(int)floor(sqrt(max(0,76-q)));
            if(abs(x)<3&&j>0){
                if(j==10)s.put(x,17,z,WAXED_CUT_COPPER);
                continue;
            }
            boolean seam=x==0||j==0||abs(x)==abs(j)||abs(x)==3&&j>0;
            s.column(x,z,lower,top,seam?WAXED_CUT_COPPER:
                s.roll(x,2,z,7)==0?WAXED_OXIDIZED_CUT_COPPER:WAXED_WEATHERED_CUT_COPPER);
            if(q>=90)s.put(x,17,z,WAXED_EXPOSED_CUT_COPPER);
        }
        s.column(0,-2,28,31,IRON_BARS);
        s.put(0,32,-2,RAW_GOLD_BLOCK);
        s.box(-2,31,-2,2,31,-2,WAXED_CUT_COPPER);
    }

    private static void optics(RelicSite s){
        s.box(-2,11,-4,2,11,0,POLISHED_ANDESITE);
        for(int i:SIDES){
            s.column(i*2,-2,12,16,WAXED_CUT_COPPER);
            s.put(i*2,16,-2,CHISELED_STONE_BRICKS);
        }
        for(int j=-4;j<=16;j++){
            int y=16+floorDiv(3*j,4),z=j-2;
            boolean ring=j==-4||j==1||j==7||j>=15;
            int r=ring?2:1;
            for(int i=-r;i<=r;i++)for(int h=-r;h<=r;h++){
                if(r==2&&abs(i)+abs(h)==4)continue;
                s.put(i,y+h,z,j==16&&abs(i)+abs(h)<=1?LIGHT_BLUE_STAINED_GLASS:
                    ring?WAXED_CUT_COPPER:POLISHED_BLACKSTONE);
            }
        }
        s.put(0,28,13,SEA_LANTERN);
    }

    private static void armillary(RelicSite s,int x,int z){
        if(!s.near(x,z,4))return;
        int y=s.ground(x,z);
        s.pad(x,z,3,3,y,POLISHED_ANDESITE);
        s.box(x-2,y+1,z-2,x+2,y+1,z+2,SMOOTH_SANDSTONE);
        s.box(x-1,y+2,z-1,x+1,y+3,z+1,CHISELED_SANDSTONE);
        s.column(x,z,y+4,y+12,IRON_BARS);
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
            int d=i*i+j*j;
            if(d<11||d>20)continue;
            int h=y+8+floorDiv(j,2);
            s.column(x+i,z+j,h-(j%2==0?1:0),h,WAXED_WEATHERED_CUT_COPPER);
            s.put(x+i,y+8+j,z,WAXED_CUT_COPPER);
        }
        s.put(x,y+8,z,RAW_GOLD_BLOCK);
        s.put(x,y+9,z,OCHRE_FROGLIGHT);
        for(int i:SIDES){
            s.put(x+i,y+8,z,WAXED_CUT_COPPER);
            s.put(x,y+8,z+i,WAXED_CUT_COPPER);
        }
    }
}
