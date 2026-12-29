package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Hill monuments, in a common language of deep stone piers, copper
 * flashings, fretted openings and dark timber scaffolds. */
final class RelicStone {
    private RelicStone(){}
    private static final int[] SIDES={-1,1};
    private enum Tower { SIGNAL, BREACH, BELFRY }

    static void watch(RelicSite s){
        // A high beacon, its stove and windbreak on two lower terraces.
        s.path(0,4,18,0,2);
        for(int u=-6;u<=6;u++)for(int v=-6;v<=6;v++)if(RelicSite.oct(u,v,6))
            s.floor(u,0,v-3,s.earth(u,v-3));
        tower(s,0,-3,5,22,Tower.SIGNAL);
        for(int side:SIDES){
            int x=side*7;
            for(int z=3;z<=10;z++){
                if(!s.owns(x,z))continue;
                int y=s.ground(x,z);
                s.ashlar(x,z,y,y+1);
                if(z%4==0)s.put(x,y+2,z,CHISELED_STONE_BRICKS);
                else s.put(x,y+2,z,STONE_BRICK_SLAB);
            }
            for(int i=0;i<4;i++){
                int bx=side*(4+i);
                int y=s.ground(bx,11);
                s.ashlar(bx,11,y,y+(i==0?2:1));
                s.put(bx,y+(i==0?3:2),11,i==0?LANTERN:STONE_SLAB);
            }
        }
        int y=s.ground(-11,0);
        s.pad(-11,0,2,3,y,SPRUCE_PLANKS);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int x=-11+i;
            if(abs(i)==2&&abs(j)==2)s.column(x,j,y+1,y+3,STRIPPED_SPRUCE_LOG);
            s.put(x,y+5-abs(i),j,SPRUCE_PLANKS);
            s.stair(x,y+6-abs(i),j,SPRUCE_STAIRS,i<0?EAST:WEST);
            if(i==0)s.put(x,y+6,j,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            if(abs(j)==2)s.put(x,y+3,j,s.aligned(STRIPPED_OAK_LOG,true));
        }
        s.box(-12,y+1,-2,-10,y+2,-2,s.aligned(SPRUCE_LOG,false));
        s.put(-10,y+1,1,CRAFTING_TABLE);s.hang(-11,y+2,2);
        for(int k=0;k<5;k++){
            int x=10+k,z=-6+k;
            int g=s.ground(x,z);
            s.ashlar(x,z,g,g+1+s.roll(x,2,z,3));
            if((k&1)==0)s.ashlar(x,z+1,g-1,g+1);
        }
    }

    /** The rear ladder runs through the floor at every storey. The top
     * opening always has a solid parapet behind it, even on a ruin. */
    private static void tower(RelicSite s,int cx,int cz,int r,int h,Tower form){
        if(!s.near(cx,cz,r+2))return;
        boolean ruin=form==Tower.BREACH;
        for(int u=-r-1;u<=r+1;u++)for(int v=-r-1;v<=r+1;v++){
            int x=cx+u,z=cz+v;
            if(!s.owns(x,z)||!RelicSite.oct(u,v,r+1))continue;
            boolean core=RelicSite.oct(u,v,r-1),outer=RelicSite.oct(u,v,r);
            if(outer)s.floor(x,0,z,core?SPRUCE_PLANKS:POLISHED_ANDESITE);
            if(core){
                s.cut(x,z,1,h);
                for(int y=5;y<=h-3;y+=5)s.put(x,y,z,SPRUCE_PLANKS);
                if(abs(u)==r-2&&v==0)for(int j=0;j+4<h;j+=5){
                    s.put(x,j+1,z,CHISELED_STONE_BRICKS);
                    s.put(x,j+2,z,LANTERN);
                }
                if(u==r-2&&v==1)s.put(x,1,z,CRAFTING_TABLE);
            }else if(outer){
                boolean entrance=v==r&&abs(u)<=1;
                int lip=ruin?max(6,h-s.roll(x,5,z,5)):h;
                if(ruin&&u>=r-1&&v>=0)lip=4+s.roll(x,8,z,4);
                s.ashlar(x,z,1,lip);
                for(int level=5;level<=lip;level+=5)s.put(x,level,z,level==5?POLISHED_ANDESITE:STONE_BRICKS);
                if((abs(v)==r&&abs(u)==2)||(abs(u)==r&&v==0))for(int j=2;j+1<lip;j+=5){
                    s.column(x,z,j,j+1,ruin?AIR:BLACK_STAINED_GLASS);
                    s.put(x,j-1,z,ANDESITE);
                }
                if(entrance){
                    s.cut(x,z,1,4-abs(u));
                    s.put(x,5-abs(u),z,CHISELED_STONE_BRICKS);
                }
                if(lip<h)s.put(x,lip+1,z,STONE_BRICK_SLAB);
            }else if((abs(u)==r+1&&abs(v)<=2||abs(v)==r+1&&abs(u)<=2)&&(u+v)%2==0){
                if(v==r+1&&abs(u)<=1)continue;
                if(ruin)continue;
                s.column(x,z,h-3,h-1,STRIPPED_DARK_OAK_LOG);
            }
            if(ruin&&!core&&!(v==-r&&abs(u)<=1))continue;
            if(!ruin&&!outer&&max(abs(u),abs(v))>r&&abs(u)+abs(v)>=r+r/2+1)continue;
            s.put(x,h,z,outer?SPRUCE_PLANKS:DARK_OAK_PLANKS);
            if(!outer){
                s.put(x,h+1,z,(u+v)%3==0?STRIPPED_DARK_OAK_LOG:SPRUCE_SLAB);
            }else if(ruin&&v==-r)s.put(x,h+1,z,STONE_BRICKS);
        }
        s.column(cx,cz-r,1,h+1,STONE_BRICKS);
        s.ladder(cx,cz-r+1,1,h+1,SOUTH);
        if(ruin){
            s.flag(cx-2,cz-2,h+1,5,-1,RED_WOOL);
            s.put(cx+2,h+1,cz-2,LANTERN);
            return;
        }
        for(int sign:SIDES){
            s.floor(cx+sign*2,0,cz+r+1,POLISHED_ANDESITE);
            s.column(cx+sign*2,cz+r+1,1,3,STRIPPED_DARK_OAK_LOG);
            s.put(cx+sign*2,4,cz+r+1,LANTERN);
        }
        int cabin=r-2;
        for(int i:SIDES)for(int j:SIDES){
            int u=cx+i*cabin,v=cz+j*cabin;
            s.column(u,v,h+1,h+5,STRIPPED_DARK_OAK_LOG);
            s.put(u,h+1,v,CHISELED_STONE_BRICKS);
        }
        for(int k:SIDES){
            s.box(cx-cabin,h+5,cz+k*cabin,cx+cabin,h+5,cz+k*cabin,s.aligned(STRIPPED_SPRUCE_LOG,true));
            s.box(cx+k*cabin,h+5,cz-cabin,cx+k*cabin,h+5,cz+cabin,s.aligned(STRIPPED_SPRUCE_LOG,false));
        }
        for(int i=-cabin-1;i<=cabin+1;i++)for(int j=-cabin-1;j<=cabin+1;j++){
            int ring=max(abs(i),abs(j)),y=h+6+cabin+1-ring;
            s.put(cx+i,y-1,cz+j,SPRUCE_PLANKS);
            if(ring==0)s.put(cx,y,cz,WAXED_CUT_COPPER);
            else s.stair(cx+i,y,cz+j,ring==cabin+1?DARK_OAK_STAIRS:
                form==Tower.BELFRY?DEEPSLATE_TILE_STAIRS:WAXED_WEATHERED_CUT_COPPER_STAIRS,
                abs(i)>abs(j)?(i<0?EAST:WEST):(j<0?SOUTH:NORTH));
        }
        if(form==Tower.SIGNAL){
            // Light is behind amber panes, not an exposed fire block.
            s.box(cx-1,h+1,cz-1,cx+1,h+1,cz+1,POLISHED_BLACKSTONE);
            for(int u=-1;u<=1;u++)for(int v=-1;v<=1;v++){
                boolean corner=abs(u*v)==1;
                s.column(cx+u,cz+v,h+2,h+3,corner?STRIPPED_OAK_LOG:
                    u==0&&v==0?SHROOMLIGHT:YELLOW_STAINED_GLASS);
            }
            s.box(cx-1,h+4,cz-1,cx+1,h+4,cz+1,WAXED_CUT_COPPER_SLAB);
            s.flag(cx,cz,h+cabin+8,6,1,s.variant%2==0?RED_WOOL:BLUE_WOOL);
        }else{
            s.box(cx-cabin,h+5,cz,cx+cabin,h+5,cz,s.aligned(STRIPPED_OAK_LOG,true));
            s.put(cx,h+4,cz,CHAIN);
            s.put(cx,h+3,cz,RAW_GOLD_BLOCK);
            s.put(cx,h+2,cz,WAXED_CUT_COPPER_SLAB);
            s.column(cx,cz,h+cabin+8,h+cabin+11,IRON_BARS);
            s.put(cx,h+cabin+12,cz,IRON_BLOCK);
        }
    }

    static void ring(RelicSite s){
        // The broken curtain follows the slope. Only the gate, parade strip
        // and the tower's own foundation get a continuous walking surface.
        s.pad(2,3,5,8,0,PACKED_MUD);
        s.path(2,12,18,0,2);
        for(int sign:SIDES)for(int u=-12;u<=12;u++){
            if(sign<0||abs(u-2)>2)wall(s,u,sign==1?11:-12,false,sign==1);
            if(u<11)wall(s,13*sign,u,true,false);
        }
        for(int i:new int[]{-11,11})for(int j:new int[]{-10,9}){
            if(i<0&&j<0)continue;
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
                if(!RelicSite.oct(x,z,3))continue;
                int a=i+x,b=j+z;
                if(!s.owns(a,b))continue;
                int h=s.ground(a,b);
                s.floor(a,h,b,COBBLESTONE);
                if(!RelicSite.oct(x,z,2)){
                    int top=2+abs(x)+s.roll(a,0,b,4);
                    s.ashlar(a,b,h+1,top);
                    s.put(a,top+1,b,MOSSY_STONE_BRICK_SLAB);
                }
            }
        }
        s.path(-9,-3,4,0,1);
        tower(s,-9,-8,4,13,Tower.BREACH);
        for(int sign:SIDES){
            int u=2+sign*3;
            s.box(u-1,-2,9,u+1,8,11,STONE_BRICKS);
            s.column(u,12,0,7,POLISHED_ANDESITE);
            s.put(u,8,12,LANTERN);
            s.put(u,9,11,CHISELED_STONE_BRICKS);
        }
        for(int i=-2;i<=2;i++){
            int h=7-abs(i);
            s.box(2+i,h,10,2+i,8,11,STONE_BRICKS);
            s.put(2+i,h,12,i==0?CHISELED_STONE_BRICKS:ANDESITE);
        }
        for(int i=0;i<3;i++){
            int x=8+s.roll(18,i,4,3),z=-6+4*i;
            int base=s.ground(x,z);
            s.ashlar(x,z,base,base+2+i);
            s.put(x,base+3+i,z,CHISELED_STONE_BRICKS);
            s.put(x-1,s.ground(x-1,z),z,MOSSY_STONE_BRICKS);
        }
        RelicVault.open(s,2,0,-5,RelicVault.Room.ARMOURY);
    }
    private static void wall(RelicSite s,int x,int z,boolean along,boolean front){
        if(!s.owns(x,z))return;
        int v=along?z:x,bottom=s.ground(x,z);
        int crest=7-min(5,abs(v+(s.variant%5)-3)/2)+s.roll(x,13,z,3);
        if(along&&x>0&&v>=-3&&v<=2)crest=bottom;
        if(front&&abs(v-2)<=4)crest=8;
        s.ashlar(x,z,bottom-1,crest);
        if(crest>bottom)s.put(x,crest+1,z,(v&3)==0?STONE_BRICKS:STONE_BRICK_SLAB);
    }

    static void henge(RelicSite s){
        s.path(0,7,18,0,1);
        for(int x=-9;x<=9;x++)for(int z=-13;z<=6;z++){
            if(!s.owns(x,z))continue;
            double r=hypot(x,z+4);
            if(r>9.5)continue;
            int h=abs(x)<=3&&z>0?0:(int)floor(max(0,3.9-r*.45));
            s.floor(x,h,z,h>0?GRASS_BLOCK:s.earth(x,z));
        }
        s.pad(0,4,3,2,0,PACKED_MUD);
        // Long paired stones on the axes and lower, unpaired silhouettes
        // between them. Each lintel rests on both stones at a shared level.
        for(int side:SIDES){
            paired(s,0,12*side,false,side>0?8:10);
            paired(s,12*side,0,true,7);
            for(int flip:SIDES){
                int x=9*side,z=9*flip,h=s.ground(x,z);
                int rise=3+s.roll(x,3,z,5);
                for(int i=-1;i<=1;i++){
                    int u=x+i;
                    s.ashlar(u,z,s.ground(u,z),h+rise-abs(i));
                    s.put(u,h+rise+1-abs(i),z,POLISHED_BASALT);
                }
                s.put(x,h+3,z-flip,CHISELED_DEEPSLATE);
            }
        }
        for(int x=-15;x<=15;x++)for(int z=-15;z<=15;z++)if(s.owns(x,z)){
            int d=x*x+z*z;
            if(d<202||d>231||abs(x)<3&&z>0)continue;
            int y=s.ground(x,z);
            s.put(x,y,z,s.roll(x,4,z,3)==0?TUFF:MOSSY_COBBLESTONE);
        }
        s.put(0,4,-4,CHISELED_DEEPSLATE);
        s.put(0,5,-4,SEA_LANTERN);
        s.put(0,6,-4,DEEPSLATE_BRICK_SLAB);
        RelicVault.open(s,0,0,-5,RelicVault.Room.BARROW);
    }
    private static void paired(RelicSite s,int cx,int cz,boolean across,int rise){
        int top=s.ground(cx,cz)+rise;
        for(int side:SIDES){
            for(int u=3;u<=4;u++)for(int v=-1;v<=0;v++){
                int x=cx+(across?v:u*side),z=cz+(across?u*side:v);
                s.column(x,z,s.ground(x,z)-1,top-1,u==3?DEEPSLATE:TUFF);
                s.put(x,top-2,z,CHISELED_DEEPSLATE);
            }
        }
        for(int i=-5;i<=5;i++)for(int v=-1;v<=0;v++){
            int x=cx+(across?v:i),z=cz+(across?i:v);
            s.put(x,top,z,s.aligned(POLISHED_BASALT,!across));
            if(abs(i)<5)s.put(x,top+1,z,DEEPSLATE_BRICK_SLAB);
        }
    }

    static void conduit(RelicSite s){
        // Three unequal openings. The last has collapsed. Both the stair to
        // the sluice room and the north/south path remain below the arches.
        s.pad(9,8,3,4,0,ANDESITE);
        s.path(9,13,18,0,1);
        s.pad(0,0,2,4,0,PACKED_MUD);
        s.path(0,5,18,0,2);
        for(int axis:new int[]{-16,-5,6,17}){
            for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
                int x=axis+i,z=-2+j;
                if(!s.owns(x,z))continue;
                int y=s.ground(x,z);
                boolean corner=abs(i)==2||abs(j)==2;
                int h=axis==17?6+s.roll(x,8,z,5):corner?4:19;
                s.ashlar(x,z,y-1,h);
                if(axis!=17&&corner){
                    s.put(x,5,z,STONE_BRICK_SLAB);
                    if(i==0)s.ashlar(x,z,6,12);
                    if(i==0)s.put(x,13,z,CHISELED_STONE_BRICKS);
                }
                if(!corner){
                    for(int b:new int[]{4,9,14})if(b<=h)s.put(x,b,z,POLISHED_ANDESITE);
                }
            }
        }
        for(int span=0;span<3;span++)for(int i=0;i<=10;i++){
            int x=-16+11*span+i;
            if(x>10)continue;
            double fromCentre=abs(i-5.5);
            int bottom=16-(int)floor(fromCentre*fromCentre*.19);
            for(int z=-3;z<=-1;z++){
                int top=x>8?19-s.roll(x,18,z,3):19;
                s.ashlar(x,z,bottom,top);
                s.put(x,bottom,z,CHISELED_STONE_BRICKS);
            }
            if(x>8)continue;
            s.box(x,19,-4,x,19,0,POLISHED_ANDESITE);
            s.box(x,20,-3,x,20,-1,WAXED_WEATHERED_CUT_COPPER);
            for(int k:new int[]{-4,0}){
                s.put(x,20,k,STONE_BRICKS);
                s.put(x,21,k,i%3==0?STONE_BRICKS:STONE_BRICK_SLAB);
            }
        }
        // Access to the surviving dry channel is on the western abutment.
        s.path(-16,4,15,0,1);
        s.pad(-16,2,1,1,0,STONE_BRICKS);
        s.column(-16,0,0,21,STRIPPED_DARK_OAK_LOG);
        s.ladder(-16,1,1,22,SOUTH);
        s.put(-16,22,0,STRIPPED_DARK_OAK_LOG);
        s.box(-16,22,-3,-16,22,0,SPRUCE_PLANKS);
        s.rail(-16,23,-3,SPRUCE_FENCE,true);
        s.put(-15,21,-2,LANTERN);
        for(int z:new int[]{-3,-1})s.stair(-15,21,z,STONE_BRICK_STAIRS,WEST);
        for(int j=-3;j<=-1;j++)s.put(8,21,j,STONE_BRICK_SLAB);
        for(int x=11;x<=14;x++){
            int z=2+s.roll(x,6,4,3);
            int y=s.ground(x,z);
            s.ashlar(x,z,y,y+s.roll(x,12,z,3));
        }
        RelicVault.open(s,9,0,1,RelicVault.Room.SLUICE);
    }

    static void abbey(RelicSite s){
        // A broken nave with a light-filled chancel at its north end.
        s.pad(2,-3,6,11,0,POLISHED_ANDESITE);
        s.path(2,9,18,0,2);
        s.path(-11,7,18,0,1);
        tower(s,-11,2,4,17,Tower.BELFRY);
        for(int side:SIDES){
            int x=2+6*side;
            for(int z=-14;z<=8;z++){
                if(!s.owns(x,z)&&!s.owns(x+side,z))continue;
                int h=9;
                if(z>=-4&&z<=5&&side==1)h=1+s.roll(x,1,z,4);
                if(z>=-3&&z<=4&&side==-1)h=5+s.roll(x,1,z,5);
                boolean frame=(z+14)%5==0;
                if(!frame&&(z+14)%5==2&&h==9){
                    s.ashlar(x,z,1,2);
                    s.column(x,z,3,7,side>0?LIGHT_BLUE_STAINED_GLASS:PURPLE_STAINED_GLASS);
                    s.ashlar(x,z,8,9);
                }else s.ashlar(x,z,1,h);
                if(h<9)s.put(x,h+1,z,MOSSY_STONE_BRICK_SLAB);
                if(frame){
                    s.ashlar(x+side,z,s.ground(x+side,z)-1,h-1);
                    s.stair(x+side,h,z,STONE_BRICK_STAIRS,side>0?WEST:EAST);
                }
            }
        }
        for(int i=-6;i<=6;i++){
            int x=2+i,h=15-abs(i);
            s.ashlar(x,-14,1,h);
            int n=abs(i);
            for(int y=5;y<=13;y++){
                int d=i*i+(y-9)*(y-9);
                if(d<=16)s.put(x,y,-14,d>=12||i==0||y==9?WHITE_STAINED_GLASS:
                    (i<0)^(y<9)?RED_STAINED_GLASS:BLUE_STAINED_GLASS);
            }
            int foot=n<=2?7-n:1;
            s.ashlar(x,8,foot,n==6?10:h);
            if(n<=2)s.put(x,foot,8,CHISELED_STONE_BRICKS);
            if(n==4)s.column(x,8,4,7,YELLOW_STAINED_GLASS);
            s.put(x,h+1,8,DEEPSLATE_TILE_SLAB);
        }
        for(int z=-15;z<=-6;z++)for(int x=-5;x<=9;x++){
            int i=x-2,h=16-abs(i);
            if(z>-9&&x>4+s.roll(z,4,0,3))continue;
            s.put(x,h-1,z,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            if(i==0)s.put(x,h,z,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.stair(x,h,z,DEEPSLATE_TILE_STAIRS,i<0?EAST:WEST);
        }
        for(int z:new int[]{-13,-9,-5,1,6}){
            for(int side:SIDES){
                int x=2+side*4,h=z<=-5||z==6?10:3;
                s.column(x,z,1,h,POLISHED_DIORITE);
                s.put(x,1,z,CHISELED_STONE_BRICKS);
                s.put(x,h,z,CHISELED_STONE_BRICKS);
                if(h==10)for(int n=1;n<=4;n++)
                    s.box(x-n*side,h+n-1,z,x-n*side,h+n,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            }
        }
        s.box(0,1,-12,4,1,-11,CALCITE);
        for(int i:new int[]{0,4})s.put(i,2,-12,LANTERN);
        s.column(2,-13,1,5,STRIPPED_DARK_OAK_LOG);
        s.box(1,4,-13,3,4,-13,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        for(int side:SIDES)for(int row=0;row<3;row++)
            s.stair(2+side*3,1,4-row*2,SPRUCE_STAIRS,SOUTH);
        for(int i=0;i<5;i++){
            int x=12+s.roll(i,3,1,2),z=i*4-8;
            int y=s.ground(x,z);
            s.ashlar(x,z,y,y+1);s.put(x,y+2,z,STONE_BRICK_SLAB);
        }
        RelicVault.open(s,2,0,-8,RelicVault.Room.CRYPT);
    }
}
