package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The ring fort north-east of White Sail. Its south arch, armoury and
 * broken west tower are untouched. The stair ends at the old approach
 * and the new watch is entered through the existing east breach. */
final class IsleWatch {
    private IsleWatch(){}
    static final int PIER_X=2674,LIP_Z=-125,LOOK_X=2675,LOOK_Y=119,LOOK_Z=-172;
    private static final int TOWER_Z=LOOK_Z-4;
    private static final int[] SIDES={-1,1};

    // Exclude three whole birches on the sightline from the harbour.
    // Filtering the anchors keeps their crowns consistent across chunks.
    static boolean leaveOpen(int x,int z){
        return x==2666&&z==-144||x==2667&&z==-147||x==2670&&z==-149;
    }
    static void paint(Painter p){
        if(p.intersects(2654,-139,2676,LIP_Z))climb(p);
        if(p.intersects(LOOK_X-7,TOWER_Z-7,LOOK_X+7,TOWER_Z+7))
            watch(new RelicSite(p,LOOK_X,TOWER_Z,0,539));
    }
    private static BlockState across(Block b,Direction d){
        return b.defaultBlockState().setValue(BlockStateProperties.AXIS,d.getAxis());
    }
    private static BlockState rising(Block b,Direction d){
        return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,d);
    }
    private static void pile(Painter p,int x,int y,int z){
        if(p.intersects(x,z,x,z))p.box(x,p.cell(x,z).bed(),z,x,y,z,SPRUCE_LOG);
    }
    private static void landing(Painter p){
        for(int z=LIP_Z;z>=-129;z--){
            p.box(2672,63,z,2676,63,z,across(STRIPPED_DARK_OAK_LOG,EAST));
            p.box(2672,64,z,2676,64,z,z==LIP_Z?DARK_OAK_SLAB:SPRUCE_SLAB);
            p.box(2672,65,z,2676,67,z,AIR);
        }
        for(int x:new int[]{2672,2676}){
            pile(p,x,65,LIP_Z);
            pile(p,x,65,-129);
            p.box(x,64,-128,x,64,-126,across(STRIPPED_SPRUCE_LOG,NORTH));
        }
        p.box(2676,65,LIP_Z,2676,67,LIP_Z,STRIPPED_SPRUCE_LOG);
        p.set(2676,68,LIP_Z,DARK_OAK_FENCE);
        p.set(2676,69,LIP_Z,WAXED_CUT_COPPER);
        p.set(2676,70,LIP_Z,LANTERN);
    }

    // The lower timber flight spans the shore on short piles. Only cut the
    // two walking files where they turn into the upper stone steps.
    private static void tread(Painter p,int x,int y,int z,BlockState top){
        if(!p.intersects(x,z,x,z))return;
        int ground=p.cell(x,z).bed();
        if(ground<y-1&&y-ground<=3)p.box(x,ground,z,x,y-2,z,MOSSY_COBBLESTONE);
        p.set(x,y-1,z,across(STRIPPED_SPRUCE_LOG,NORTH));
        p.set(x,y,z,top);
        p.box(x,y+1,z,x,max(y+3,ground+2),z,AIR);
    }
    private static void turn(Painter p,int left,int right,int y,int north,int south,Block b){
        for(int x=left;x<=right;x++)for(int z=north;z<=south;z++)tread(p,x,y,z,b.defaultBlockState());
    }
    private static void handrail(Painter p,int x,int y,int z,boolean along,boolean lamp){
        if(!p.intersects(x,z,x,z))return;
        int ground=p.cell(x,z).bed();
        if(ground<=y&&((x+z)%3==0||lamp))pile(p,x,y,z);
        else p.set(x,y,z,across(STRIPPED_DARK_OAK_LOG,along?EAST:NORTH));
        if(lamp){
            p.box(x,y+1,z,x,y+2,z,STRIPPED_DARK_OAK_LOG);
            p.set(x,y+3,z,LANTERN);
        }else{
            p.set(x,y+1,z,SPRUCE_FENCE.defaultBlockState()
                    .setValue(BlockStateProperties.WEST,along).setValue(BlockStateProperties.EAST,along)
                    .setValue(BlockStateProperties.NORTH,!along).setValue(BlockStateProperties.SOUTH,!along));
        }
    }
    private static void climb(Painter p){
        landing(p);
        turn(p,2673,2675,64,-130,-130,SPRUCE_PLANKS);
        for(int x=2673;x<=2675;x++)tread(p,x,65,-131,rising(SPRUCE_STAIRS,NORTH));
        turn(p,2673,2675,65,-133,-132,SPRUCE_PLANKS);
        for(int z=-130;z>=-133;z--)handrail(p,2676,z==-130?64:65,z,false,false);
        for(int x=2672;x>=2665;x--){
            int y=66+2672-x;
            for(int z=-133;z<=-132;z++)tread(p,x,y,z,rising(SPRUCE_STAIRS,WEST));
            handrail(p,x,y,-131,true,x==2672);
            if((x&3)==1)pile(p,x,y-1,-132);
        }
        turn(p,2663,2664,73,-133,-132,SPRUCE_PLANKS);
        for(int x=2663;x<=2664;x++){
            handrail(p,x,73,-131,true,x==2663);
            tread(p,x,74,-134,rising(STONE_BRICK_STAIRS,NORTH));
        }
        pile(p,2663,72,-133);
        for(int z=-132;z>=-133;z--)handrail(p,2662,73,z,false,false);
        turn(p,2663,2664,74,-136,-135,POLISHED_ANDESITE);
        for(int x=2662;x>=2657;x--){
            int y=75+2662-x;
            for(int z=-136;z<=-135;z++)
                tread(p,x,y,z,rising((x+z)%3==0?MOSSY_STONE_BRICK_STAIRS:STONE_BRICK_STAIRS,WEST));
            handrail(p,x,y,-134,true,false);
        }
        turn(p,2655,2656,80,-136,-135,ANDESITE);
        for(int x=2655;x<=2656;x++){
            handrail(p,x,80,-134,true,x==2655);
            for(int z=-137;z>=-139;z--)tread(p,x,81-137-z,z,rising(ANDESITE_STAIRS,NORTH));
        }
        for(int z=-135;z>=-138;z--)handrail(p,2654,max(80,81-137-z),z,false,false);
    }

    // Successive timber floors are visible through the missing stonework.
    // Keep a continuous ladder on the intact north pier and a clear aisle
    // from the west doorway to the ladder and from there to the sight.
    private static void watch(RelicSite s){
        for(int u=-5;u<=5;u++)for(int v=-5;v<=5;v++){
            if(!s.owns(u,v)||!RelicSite.oct(u,v,5))continue;
            boolean inside=RelicSite.oct(u,v,4);
            s.floor(u,0,v,inside?SPRUCE_PLANKS:POLISHED_ANDESITE);
            s.cut(u,v,1,31);
            if(inside){
                for(int y=6;y<=24;y+=6)s.put(u,y,v,SPRUCE_PLANKS);
                continue;
            }
            int edge=24-s.roll(u,1,v,4);
            if(u>=1&&v>=1)edge=8+abs(u-v)*2+s.roll(u,2,v,4);
            if(v==5&&u<=0)edge=14-u+s.roll(u,4,v,4);
            s.ashlar(u,v,1,edge);
            for(int y=6;y<=edge;y+=6)s.put(u,y,v,POLISHED_ANDESITE);
            if(abs(v)==5&&abs(u)==2||abs(u)==5&&v==0){
                for(int y=2;y+2<edge;y+=6){
                    s.put(u,y-1,v,CHISELED_STONE_BRICKS);
                    s.cut(u,v,y,y+1);
                }
            }
            if(u==-5&&abs(v)<=1){
                s.cut(u,v,1,4-abs(v));
                s.put(u,5-abs(v),v,CHISELED_STONE_BRICKS);
            }
            s.put(u,edge+1,v,STONE_BRICK_SLAB);
        }
        for(int sign:SIDES){
            for(int j:SIDES){
                int x=sign*4,z=j*3;
                s.column(x,z,1,35,STRIPPED_DARK_OAK_LOG);
                s.column(z,x,1,29,STRIPPED_SPRUCE_LOG);
                int h=sign>0&&j>0?6:10;
                s.floor(6*sign,0,2*j,STONE_BRICKS);
                s.ashlar(6*sign,2*j,1,h);
                s.stair(6*sign,h+1,2*j,STONE_BRICK_STAIRS,sign>0?WEST:EAST);
            }
            s.put(-7,1,sign*2,CHISELED_STONE_BRICKS);
            s.put(-7,2,sign*2,LANTERN);
            for(int y=18;y<=30;y+=6){
                s.box(-4,y,sign*4,4,y,sign*4,s.aligned(STRIPPED_DARK_OAK_LOG,true));
                s.box(sign*4,y,-3,sign*4,y,3,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            }
            for(int y=6;y<=24;y+=6){
                s.box(-3,y,sign*2,3,y,sign*2,s.aligned(STRIPPED_SPRUCE_LOG,true));
                s.hang(2*sign,y-1,sign*2);
            }
            for(int x=-3;x<=3;x+=3){
                s.box(x,29,0,x,29,6*sign,s.aligned(DARK_OAK_LOG,false));
                s.box(0,29,x,6*sign,29,x,s.aligned(DARK_OAK_LOG,true));
            }
        }
        gallery(s);
        s.column(0,-5,1,31,STONE_BRICKS);
        s.ladder(0,-4,1,31,SOUTH);
    }
    private static void gallery(RelicSite s){
        for(int u=-6;u<=6;u++)for(int v=-6;v<=6;v++){
            if(!s.owns(u,v)||!RelicSite.oct(u,v,6))continue;
            boolean rim=!RelicSite.oct(u,v,5);
            s.put(u,30,v,rim?DARK_OAK_PLANKS:SPRUCE_PLANKS);
            if(!rim)continue;
            if(abs(u)==6||abs(v)==6)s.rail(u,31,v,SPRUCE_FENCE,abs(v)==6);
            else s.put(u,31,v,STRIPPED_DARK_OAK_LOG);
        }
        for(int side:SIDES){
            s.box(-4,35,3*side,4,35,3*side,s.aligned(STRIPPED_DARK_OAK_LOG,true));
            s.box(4*side,35,-4,4*side,35,4,s.aligned(STRIPPED_DARK_OAK_LOG,false));
            s.hang(4*side,34,0);
            s.box(-2,31,4*side,-2,32,4*side,STRIPPED_OAK_LOG);
        }
        // The south-east eaves have fallen away, exposing two long rafters.
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
            int ring=max(abs(x),abs(z));
            if(x>1&&z>1&&x+z>6&&x!=4&&z!=3)continue;
            int y=41-ring;
            s.put(x,y-1,z,s.aligned(SPRUCE_LOG,abs(z)>=abs(x)));
            if(ring==0)s.put(x,y,z,WAXED_CUT_COPPER);
            else s.stair(x,y,z,ring==5?DARK_OAK_STAIRS:ring==3?
                            WAXED_WEATHERED_CUT_COPPER_STAIRS:DEEPSLATE_TILE_STAIRS,
                    abs(x)>abs(z)?(x<0?EAST:WEST):(z<0?SOUTH:NORTH));
        }
        s.flag(0,0,42,6,-1,RED_WOOL);
        s.put(0,29,4,STRIPPED_DARK_OAK_LOG);
        s.put(0,30,4,CHISELED_STONE_BRICKS);
        s.put(0,31,4,WAXED_CUT_COPPER);
    }
}
