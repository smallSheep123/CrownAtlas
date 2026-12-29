package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The buildings share timber joints, plinths and tools, but preserve the
 * silhouettes of a hall, a roadside gallery, a low lie-by, tents and a mill. */
final class RelicTimber {
    private RelicTimber(){}
    private static final int[] SIDES={-1,1};

    static void manor(RelicSite s){
        int x=-4,z=-5;
        s.path(x,3,18,0,2);
        hall(s,x,z,7,7,false);
        // A covered stair landing and two long house colours at the eaves.
        for(int side:SIDES){
            int i=x+side*3;
            s.floor(i,0,4,STONE_BRICKS);
            s.column(i,4,1,4,STRIPPED_DARK_OAK_LOG);
            s.put(i,1,4,CHISELED_STONE_BRICKS);
            s.column(x+side*5,3,5,8,s.variant%2==0?GREEN_WOOL:BLUE_WOOL);
            s.put(x+side*5,6,3,YELLOW_WOOL);
            s.put(x+side*5,9,3,s.aligned(STRIPPED_OAK_LOG,true));
            s.hang(i,4,5);
        }
        for(int v=3;v<=5;v++){
            s.box(x-3,5,v,x+3,5,v,s.aligned(STRIPPED_OAK_LOG,true));
            for(int u=-3;u<=3;u++){
                int h=8-abs(u);
                if(h>5)s.column(x+u,v,6,h,SPRUCE_PLANKS);
                if(u==0)s.put(x,h+1,v,s.aligned(STRIPPED_DARK_OAK_LOG,false));
                else s.stair(x+u,h+1,v,DEEPSLATE_TILE_STAIRS,u<0?EAST:WEST);
            }
        }
        s.put(x,7,5,CHISELED_STONE_BRICKS);
        s.flag(x,-6,18,5,-1,s.variant%2==0?GREEN_WOOL:BLUE_WOOL);
        shed(s,10,-6,4,5,true);
        orchard(s,9,6);
        for(int u=-15;u<=15;u++){
            fence(s,u,-15,true);
            if(abs(u-x)>3)fence(s,u,14,true);
        }
        for(int side:SIDES){
            for(int j=-14;j<14;j++)fence(s,side*15,j,false);
            int i=x+3*side,y=s.ground(i,14);
            s.column(i,14,y,6,STRIPPED_DARK_OAK_LOG);
            s.put(i,6,14,LANTERN);
        }
        s.box(x-4,5,14,x+4,5,14,s.aligned(STRIPPED_OAK_LOG,true));
        for(int u=-4;u<=4;u++)if(abs(u)!=3)s.put(x+u,6,14,DARK_OAK_SLAB);
        s.put(x,5,14,CHISELED_STONE_BRICKS);
    }
    private static void fence(RelicSite s,int x,int z,boolean row){
        if(!s.owns(x,z))return;
        int h=s.ground(x,z);
        s.put(x,h,z,MOSSY_COBBLESTONE);
        if((row?x:z)%5==0)s.put(x,h+1,z,STRIPPED_OAK_LOG);
        else s.rail(x,h+1,z,SPRUCE_FENCE,row);
    }
    private static void orchard(RelicSite s,int cx,int cz){
        for(int i=-4;i<=4;i++)for(int k=-4;k<=4;k++){
            int x=cx+i,z=cz+k;
            if(!s.owns(x,z))continue;
            int h=s.ground(x,z);
            if(i==0||k==0){s.put(x,h,z,COARSE_DIRT);continue;}
            s.put(x,h,z,(i&1)==0?PODZOL:ROOTED_DIRT);
            if(abs(k)==1&&abs(i)==3)s.put(x,h+1,z,PUMPKIN);
        }
        for(int i:SIDES)for(int j:SIDES){
            int x=cx+2*i,z=cz+3*j,y=s.ground(x,z),r=3+s.roll(x,5,z,2);
            var leaf=OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT,true);
            for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
                if(abs(u)+abs(v)>3)continue;
                s.put(x+u,y+r,z+v,leaf);
                if(abs(u)+abs(v)<=2)s.put(x+u,y+r+1,z+v,leaf);
                if(abs(u)+abs(v)<=1)s.put(x+u,y+r+2,z+v,leaf);
            }
            s.column(x,z,y,y+r,OAK_LOG);
            s.put(x+i,y+r-1,z,s.aligned(OAK_LOG,true));
        }
    }

    static void inn(RelicSite s){
        s.path(0,4,18,0,2);
        s.pad(0,5,8,1,0,SPRUCE_PLANKS);
        hall(s,0,-4,8,7,true);
        // Long first-floor gallery, over the wayfarers' benches.
        for(int u=-8;u<=8;u++){
            boolean post=u%4==0&&u!=0;
            if(post){
                s.column(u,6,1,5,STRIPPED_DARK_OAK_LOG);
                s.put(u,1,6,STONE_BRICKS);
                s.put(u,6,6,STRIPPED_OAK_LOG);
                s.put(u,7,6,LANTERN);
            }else if(abs(u)>1)s.rail(u,6,6,SPRUCE_FENCE,true);
            else s.rail(u,6,6,DARK_OAK_FENCE,true);
            s.box(u,5,4,u,5,6,SPRUCE_PLANKS);
            s.put(u,5,7,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            s.stair(u,4,7,SPRUCE_STAIRS,NORTH);
            if(abs(u)>1&&!post)s.stair(u,1,4,SPRUCE_STAIRS,NORTH);
        }
        for(int side:SIDES){
            s.column(4*side,3,6,8,AIR);
            s.column(4*side,3,9,10,STRIPPED_OAK_LOG);
            s.hang(4*side,4,5);
        }
        // A double-sided brass ring hanging from a projecting tavern bracket.
        int y=s.ground(6,10);
        s.column(6,10,y,7,STRIPPED_DARK_OAK_LOG);
        s.box(2,7,10,7,7,10,s.aligned(STRIPPED_SPRUCE_LOG,true));
        for(int i:new int[]{3,5})s.put(i,6,10,CHAIN);
        for(int i=3;i<=5;i++)for(int j=3;j<=5;j++){
            int d=abs(i-4)+abs(j-4);
            s.put(i,j,10,d==0?OCHRE_FROGLIGHT:d==1?YELLOW_WOOL:RED_WOOL);
        }
        s.hang(2,6,10);
        shed(s,-13,-4,3,5,false);
        shed(s,13,-3,3,5,true);
        well(s,-8,10);
        for(int i=0;i<2;i++){
            int z=8+i*4,yard=s.ground(12,z);
            s.pad(12,z,3,1,yard,COARSE_DIRT);
            table(s,12,yard,z,2);
        }
    }

    private static void table(RelicSite s,int x,int y,int z,int radius){
        for(int i=-radius;i<=radius;i++){
            if(abs(i)==radius)s.put(x+i,y+1,z,DARK_OAK_PLANKS);
            else s.put(x+i,y+1,z,SPRUCE_SLAB);
            s.stair(x+i,y+1,z-1,OAK_STAIRS,NORTH);
            s.stair(x+i,y+1,z+1,OAK_STAIRS,SOUTH);
        }
        s.put(x-radius,y+2,z,LANTERN);
    }
    private static void bedroll(RelicSite s,int x,int y,int z,Block cloth){
        s.put(x,y+1,z-1,WHITE_WOOL);
        s.put(x,y+1,z,cloth);
        s.put(x,y+1,z+1,cloth);
        s.put(x,y+1,z+2,SPRUCE_SLAB);
    }
    /** Deep timber hall with a straight stair, an open upper landing and a
     * hearth chimney that actually breaches the roof. The inn opens onto a
     * gallery. The manor has a ridge dormer and a glazed high hall. */
    private static void hall(RelicSite s,int cx,int cz,int r,int depth,boolean inn){
        s.pad(cx,cz,r,depth,0,SPRUCE_PLANKS);
        s.box(cx-r+1,5,cz-depth+1,cx+r-1,5,cz+depth-1,SPRUCE_PLANKS);
        Block plaster=inn?WHITE_TERRACOTTA:CALCITE;
        for(int i=-r;i<=r;i++)for(int j=-depth;j<=depth;j++){
            int x=cx+i,z=cz+j;
            if(!s.owns(x,z))continue;
            boolean end=abs(j)==depth,side=abs(i)==r;
            if(!end&&!side)continue;
            boolean frame=end&&side||(end?i:j)%4==0||end&&abs(i)==2;
            int top=end?9+r-abs(i):9;
            s.column(x,z,1,top,plaster);
            if(frame)s.column(x,z,1,top,STRIPPED_DARK_OAK_LOG);
            s.put(x,1,z,s.rock(x,0,z));
            for(int row:new int[]{5,9})s.put(x,row,z,s.aligned(STRIPPED_SPRUCE_LOG,end));
            if(!frame&&(end?abs(i)%4==1:abs(j)%4==2)){
                s.column(x,z,2,3,inn?YELLOW_STAINED_GLASS:LIGHT_GRAY_STAINED_GLASS);
                s.column(x,z,6,8,inn?ORANGE_STAINED_GLASS:LIGHT_BLUE_STAINED_GLASS);
            }
            if(end&&abs(i)==1)s.column(x,z,11,13,YELLOW_STAINED_GLASS);
            if(end&&abs(i)==0)s.column(x,z,10,top,STRIPPED_DARK_OAK_LOG);
            if(j==depth&&abs(i)<=1)s.cut(x,z,1,3);
        }
        gable(s,cx,cz,r+1,depth+1,10,inn?BRICK_STAIRS:DEEPSLATE_TILE_STAIRS);
        for(int j:new int[]{-depth+1,0,depth-1}){
            s.box(cx-r+1,4,cz+j,cx+r-1,4,cz+j,s.aligned(STRIPPED_OAK_LOG,true));
            s.box(cx-r+1,9,cz+j,cx+r-1,9,cz+j,s.aligned(STRIPPED_OAK_LOG,true));
            s.hang(cx,3,cz+j);s.hang(cx,8,cz+j);
        }
        // A five-rise stair occupies an actual opening in the upper floor.
        for(int i=0;i<5;i++)for(int w=0;w<2;w++){
            int x=cx-r+2+w,z=cz+2-i;
            s.column(x,z,1,i,SPRUCE_PLANKS);
            s.stair(x,i+1,z,SPRUCE_STAIRS,NORTH);
            s.cut(x,z,i+2,i+5);
        }
        for(int j=-2;j<=2;j++)s.rail(cx-r+4,6,cz+j,SPRUCE_FENCE,false);
        for(int sign:SIDES)for(int i:new int[]{-3,4}){
            // Keep the north end of the hall open for the stair landing.
            if(sign<0&&i<0)continue;
            bedroll(s,cx+(r-2)*sign,5,cz+i,sign==1?RED_WOOL:BLUE_WOOL);
            s.put(cx+(r-1)*sign,6,cz+i,BOOKSHELF);
            s.put(cx+(r-1)*sign,7,cz+i,LANTERN);
        }
        s.box(cx-2,1,cz-depth+1,cx+2,3,cz-depth+1,BOOKSHELF);
        for(int i:new int[]{-2,2}){
            s.column(cx+i,cz-depth+2,1,3,STRIPPED_DARK_OAK_LOG);
            s.put(cx+i,3,cz-depth+1,CHISELED_STONE_BRICKS);
        }
        if(inn){
            table(s,cx+3,0,cz+3,1);
            s.box(cx-1,1,cz-3,cx+3,1,cz-3,DARK_OAK_PLANKS);
            s.put(cx-1,2,cz-3,LANTERN);
            s.put(cx+3,2,cz-3,CRAFTING_TABLE);
        }else{
            for(int j=-3;j<=3;j++){
                s.put(cx,1,cz+j,j%3==0?DARK_OAK_PLANKS:SPRUCE_SLAB);
                for(int sign:SIDES)s.stair(cx+sign,1,cz+j,SPRUCE_STAIRS,sign>0?EAST:WEST);
            }
            s.put(cx,2,cz-3,LANTERN);
        }
        int x=cx+r-2,z=cz+1;
        s.box(x,1,z-1,x+1,4,z+1,STONE_BRICKS);
        s.put(x,2,z,OCHRE_FROGLIGHT);
        s.put(x-1,1,z,STONE_BRICK_SLAB);
        s.column(x+1,z,4,14,BRICKS);
        s.put(x+1,15,z,STONE_BRICK_SLAB);
    }

    private static void gable(RelicSite s,int x,int z,int r,int depth,int y,Block roof){
        for(int u=-r;u<=r;u++){
            int h=y+r-abs(u),a=x+u;
            if(a<s.x1||a>s.x2)continue;
            s.box(a,h-1,z-depth,a,h-1,z+depth,s.aligned(STRIPPED_SPRUCE_LOG,false));
            if(u==0)s.box(a,h,z-depth,a,h,z+depth,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            else s.box(a,h,z-depth,a,h,z+depth,s.face(roof,u<0?EAST:WEST));
        }
    }

    private static void shed(RelicSite s,int x,int z,int r,int depth,boolean stable){
        int h=s.ground(x,z);
        s.pad(x,z,r,depth,h,stable?PACKED_MUD:SPRUCE_PLANKS);
        for(int sign:SIDES){
            for(int k:new int[]{-depth,0,depth}){
                s.column(x+sign*r,z+k,h+1,h+4,STRIPPED_DARK_OAK_LOG);
                s.put(x+sign*r,h+1,z+k,COBBLESTONE);
                s.box(x-r,h+4,z+k,x+r,h+4,z+k,s.aligned(STRIPPED_OAK_LOG,true));
            }
            for(int j=-depth+1;j<depth;j++)if(j!=0){
                if(stable)s.rail(x+sign*r,h+1,z+j,OAK_FENCE,false);
                else s.column(x+sign*r,z+j,h+1,h+2,SPRUCE_PLANKS);
            }
        }
        s.box(x-r+1,h+1,z-depth,x+r-1,h+3,z-depth,SPRUCE_PLANKS);
        gable(s,x,z,r+1,depth+1,h+5,SPRUCE_STAIRS);
        for(int i=-r+1;i<r;i++)for(int j=-depth+1;j<0;j++){
            int top=1+s.roll(i,6,j,3);
            s.column(x+i,z+j,h+1,h+top,stable?HAY_BLOCK:STRIPPED_OAK_LOG);
        }
        s.hang(x,h+3,z+depth);
    }
    private static void well(RelicSite s,int x,int z){
        int h=s.ground(x,z);
        s.pad(x,z,2,2,h,COBBLESTONE);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)s.put(x+i,h+1,z+j,STONE_BRICK_SLAB);
        for(int i:SIDES)s.column(x+2*i,z,h+1,h+4,STRIPPED_OAK_LOG);
        s.put(x,h+1,z,LIGHT_BLUE_STAINED_GLASS);
        s.box(x-2,h+4,z,x+2,h+4,z,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        s.column(x,z,h+2,h+3,CHAIN);
        gable(s,x,z,2,1,h+5,DARK_OAK_STAIRS);
    }

    static void hunter(RelicSite s){
        int cx=-2,cz=-1;
        s.pad(cx,cz,5,6,0,SPRUCE_PLANKS);
        s.pad(cx,7,5,1,0,SPRUCE_PLANKS);
        s.path(cx,9,18,0,1);
        // Snow-shedding A-frame. The ridge projects over the porch.
        for(int i=-5;i<=5;i++)for(int sign:SIDES){
            int h=9-abs(i);
            int x=cx+i,z=cz+6*sign;
            s.column(x,z,1,h,abs(i)==2||abs(i)==5?SPRUCE_LOG:STRIPPED_SPRUCE_LOG);
            s.put(x,1,z,s.rock(x,1,z));
            if(abs(i)==3)s.column(x,z,2,3,YELLOW_STAINED_GLASS);
            if(i==0)s.column(x,z,6,8,GLASS);
            if(abs(i)<=1&&sign==1)s.cut(x,z,1,3);
        }
        for(int side:SIDES){
            int x=cx+side*5;
            s.box(x,1,cz-5,x,3,cz+5,s.aligned(SPRUCE_LOG,false));
            for(int j:new int[]{-3,3})s.put(x,2,cz+j,YELLOW_STAINED_GLASS);
            s.column(cx+side*4,8,1,5,STRIPPED_SPRUCE_LOG);
            s.box(cx+side*4,5,5,cx+side*4,5,8,s.aligned(STRIPPED_OAK_LOG,false));
            s.hang(cx+side*4,4,7);
        }
        gable(s,cx,cz,6,9,4,DEEPSLATE_TILE_STAIRS);
        s.box(cx-4,4,cz,cx+4,4,cz,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        s.column(cx-4,cz,1,9,BRICKS);
        s.put(cx-4,10,cz,STONE_BRICK_SLAB);
        s.put(cx-3,1,cz,OCHRE_FROGLIGHT);
        s.hang(cx,3,cz);
        bedroll(s,cx+3,0,cz-3,GRAY_WOOL);
        table(s,cx+1,0,cz+2,1);
        s.put(cx-2,1,cz-5,CRAFTING_TABLE);
        s.put(cx-2,2,cz-5,LANTERN);
        s.box(cx-1,1,cz-5,cx+3,2,cz-5,BOOKSHELF);
        shed(s,10,-6,3,4,false);
        // A raised hunting blind with a covered ladder and slatted sights.
        int x=10,z=7,h=s.ground(x,z);
        s.pad(x,z,2,2,h,COARSE_DIRT);
        for(int a:SIDES)for(int b:SIDES){
            int u=x+2*a,v=z+2*b;
            s.column(u,v,h+1,h+9,SPRUCE_LOG);
        }
        s.box(x-2,h+6,z-2,x+2,h+6,z+2,SPRUCE_PLANKS);
        for(int k=-1;k<=1;k++)for(int i:SIDES){
            s.rail(x+2*i,h+7,z+k,SPRUCE_FENCE,false);
            s.rail(x+k,h+7,z+2*i,SPRUCE_FENCE,true);
            s.box(x-2,h+9,z+2*i,x+2,h+9,z+2*i,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        }
        s.column(x,z-2,h+1,h+7,STRIPPED_OAK_LOG);
        s.ladder(x,z-1,h+1,h+7,SOUTH);
        gable(s,x,z,3,3,h+10,SPRUCE_STAIRS);
        s.hang(x+1,h+8,z+2);
        // Hide rack, locally level even when the bank below it slopes away.
        int f=s.ground(-12,7);
        for(int i:new int[]{-14,-10})s.column(i,7,s.ground(i,7),f+4,STRIPPED_OAK_LOG);
        s.box(-14,f+4,7,-10,f+4,7,s.aligned(STRIPPED_OAK_LOG,true));
        s.box(-13,f+3,7,-11,f+3,7,BROWN_WOOL);
        s.put(-12,f+2,7,BROWN_WOOL);
    }

    static void coalers(RelicSite s){
        s.pad(0,2,3,4,0,COARSE_DIRT);
        s.path(0,7,18,0,1);
        tent(s,-8,3,RED_WOOL);
        tent(s,8,-1,BLUE_WOOL);
        int k=s.ground(-1,-8);
        for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++){
            int u=x-1,v=z-8;
            if(!s.owns(u,v))continue;
            int r=x*x+z*z;
            if(r>35)continue;
            s.floor(u,k,v,COARSE_DIRT);
            int top=r<6?4:r<15?3:r<24?2:1;
            s.column(u,v,k+1,k+top,r<15?COAL_BLOCK:PODZOL);
            if(r>24&&s.roll(x,1,z,3)==0)s.put(u,k+1,v,SPRUCE_LOG);
        }
        s.column(-1,-8,k+4,k+6,POLISHED_BLACKSTONE);
        s.put(-1,k+7,-8,BLACKSTONE_SLAB);
        s.put(-1,k+1,-3,SHROOMLIGHT);
        s.put(-1,k+2,-3,MUD_BRICK_SLAB);
        for(int side:SIDES){
            s.put(side,1,2,ANDESITE_SLAB);
            s.put(0,1,2+side,COBBLESTONE_SLAB);
            s.column(2*side,2,1,4,STRIPPED_SPRUCE_LOG);
            s.put(2*side,1,2,COBBLESTONE);
        }
        s.box(-2,4,2,2,4,2,s.aligned(STRIPPED_DARK_OAK_LOG,true));
        s.put(0,3,2,CHAIN);
        s.hang(0,2,2);
        s.put(0,1,2,SHROOMLIGHT);
        s.box(-2,1,-1,2,1,-1,s.aligned(SPRUCE_LOG,true));
        for(int sign:SIDES){
            int x=sign*11,z=sign<0?-10:10,y=s.ground(x,z);
            s.pad(x,z,3,2,y,COARSE_DIRT);
            for(int i=-3;i<=3;i++){
                int h=abs(i)<=1?3:abs(i)==2?2:1;
                s.box(x+i,y+1,z-1,x+i,y+h,z+1,s.aligned(SPRUCE_LOG,false));
            }
        }
    }
    private static void tent(RelicSite s,int x,int z,Block band){
        int y=s.ground(x,z);
        s.pad(x,z,4,4,y,PACKED_MUD);
        s.path(x,z+5,z+9,y,1);
        for(int j=-4;j<=4;j++)for(int i=-4;i<=4;i++){
            int h=5-abs(i),a=x+i,b=z+j;
            if(!s.owns(a,b))continue;
            Block cloth=(abs(j)==3||i==0)?band:WHITE_WOOL;
            s.put(a,y+h,b,cloth);
            if(i!=0)s.put(a,y+h-1,b,cloth);
            if(j==-4||j==4&&abs(i)>=2)s.column(a,b,y+1,y+h,cloth);
        }
        s.box(x,y+4,z-4,x,y+4,z+4,s.aligned(STRIPPED_SPRUCE_LOG,false));
        for(int i:SIDES)s.column(x+2*i,z+5,s.ground(x+2*i,z+5),y+5,STRIPPED_OAK_LOG);
        s.box(x-2,y+5,z+5,x+2,y+5,z+5,s.aligned(STRIPPED_OAK_LOG,true));
        s.hang(x+1,y+4,z+5);
        bedroll(s,x-2,y,z,GRAY_WOOL);
        s.put(x+2,y+1,z,CRAFTING_TABLE);
        s.put(x+1,y+1,z-2,BROWN_WOOL);
    }

    static void mill(RelicSite s){
        int x=-3,z=-4;
        s.path(x,2,18,0,2);
        for(int u=-6;u<=6;u++)for(int v=-6;v<=6;v++){
            int a=x+u,b=z+v;
            if(!s.owns(a,b)||!RelicSite.oct(u,v,6))continue;
            boolean outer=RelicSite.oct(u,v,5);
            boolean inner=RelicSite.oct(u,v,4);
            if(outer)s.floor(a,0,b,SPRUCE_PLANKS);
            if(outer&&!inner){
                s.ashlar(a,b,1,6);
                if(v==5&&abs(u)<=1)s.cut(a,b,1,4-abs(u));
            }
            if(inner&&!RelicSite.oct(u,v,3)){
                s.column(a,b,7,16,(u*v)%3==0?STRIPPED_DARK_OAK_LOG:WHITE_TERRACOTTA);
                if(u==0||v==0)s.column(a,b,8,10,YELLOW_STAINED_GLASS);
                if(v<0&&abs(u)==2)s.cut(a,b,12,14);
            }
            if(inner)s.put(a,6,b,SPRUCE_PLANKS);
            s.put(a,11,b,SPRUCE_PLANKS);
            if(!outer)s.put(a,12,b,(u+v)%4==0?STRIPPED_DARK_OAK_LOG:SPRUCE_FENCE);
            if(!outer&&abs(u*v)%3==0)s.put(a,10,b,STRIPPED_SPRUCE_LOG);
        }
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            int r=max(abs(i),abs(j));
            if(!RelicSite.oct(i,j,5))continue;
            int h=22-r;
            s.put(x+i,h-1,z+j,SPRUCE_PLANKS);
            s.put(x+i,h,z+j,r==0?WAXED_COPPER_BLOCK:DEEPSLATE_TILES);
        }
        s.column(x,z-4,1,12,STRIPPED_OAK_LOG);
        s.ladder(x,z-3,1,12,SOUTH);
        int hub=17;
        s.column(x,z,1,hub,DARK_OAK_LOG);
        s.box(x,hub,z,x,hub,z+8,s.aligned(STRIPPED_OAK_LOG,false));
        s.flag(x,z,23,4,1,s.variant%2==0?YELLOW_WOOL:GREEN_WOOL);
        // All four sails are physical solids. Their outer edges never cross
        // the threshold. Short battens keep each stepped diagonal attached.
        for(int blade=0;blade<4;blade++)for(int i=1;i<=11;i++){
            int dx=blade==0||blade==3?1:-1,dy=blade<2?1:-1;
            int a=x+dx*i,h=hub+dy*i,v=z+8;
            s.put(a,h,v,STRIPPED_DARK_OAK_LOG);
            s.put(a-dx,h,v,s.aligned(STRIPPED_SPRUCE_LOG,true));
            if(i<4)continue;
            for(int k=1;k<=3;k++){
                int u=a-dy*k,b=h+dx*k;
                s.put(u,b,v,k==3||i==10?LIGHT_GRAY_WOOL:WHITE_WOOL);
                s.put(u,b-dx,v,k==3?SPRUCE_PLANKS:WHITE_WOOL);
            }
        }
        s.put(x,hub,z+9,WAXED_CUT_COPPER);
        s.put(x+2,1,z,CRAFTING_TABLE);s.put(x+2,2,z,LANTERN);
        s.box(x-3,1,z-1,x-2,2,z+1,HAY_BLOCK);
        for(int i:SIDES)s.box(x+2*i,7,z-2,x+2*i,7,z,BOOKSHELF);
        s.put(x+2,8,z-2,LANTERN);
        shed(s,10,-6,4,4,true);
        well(s,9,8);
    }
}
