package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A right-angle local frame. V points out through the front door, U along
 * the street. All dimensions in the plans are real, integral world metres. */
final class HouseFrame {
    final Painter p;
    final int cx,cz,floor,seed,kind,fx,fz;
    final Direction front,side;
    final boolean mountain,coast,city;
    final Tradition tradition;
    final CityPlan.Ward ward;
    final Block beams,wood,trim,infill,light,shingle,cap,roof,stairs,slab,leaves;
    final BlockState post,across,along;
    final BlockState pane,sidePane,grate,sideGrate;

    HouseFrame(Painter p,int x,int z,Direction face,int y,int kind,int seed){
        this(p,x,z,face,y,kind,seed,null);
    }
    HouseFrame(Painter p,int x,int z,Direction face,int y,int kind,int seed,CityPlan.Ward ward){
        this.ward=ward;
        this.p=p;cx=x;cz=z;floor=y;front=face;side=face.getCounterClockWise();
        fx=front.getStepX();fz=front.getStepZ();this.seed=seed;this.kind=kind;
        mountain=kind==2;coast=kind==3;city=kind==1||kind==4;
        tradition=Tradition.at(x,z);
        HousePalette palette=HousePalette.of(tradition);
        beams=palette.log;
        post=beams.defaultBlockState();
        across=axis(beams,side);along=axis(beams,front);
        wood=palette.planks;trim=palette.trim;stairs=palette.stairs;slab=palette.slab;
        int render=dice(3,7,8);
        infill=ward==CityPlan.Ward.LOW?(render<5?PACKED_MUD:palette.planks):
                ward==CityPlan.Ward.MANORS?palette.wall:render<3?palette.alternate:palette.wall;
        light=palette.wall;
        var tiles=palette.cover(dice(19,2,4));
        if(ward==CityPlan.Ward.LOW)tiles=switch(tradition){
            case SAND->HousePalette.Cover.SAND;
            case RIVER,BAY->render<6?HousePalette.Cover.SPRUCE:HousePalette.Cover.CLAY;
            case FROST,FIR,IRON->render<4?HousePalette.Cover.SLATE:HousePalette.Cover.DARK;
            case GRAIN,MAPLE->render<4?HousePalette.Cover.STRAW:HousePalette.Cover.SPRUCE;
            default->render<5?HousePalette.Cover.SPRUCE:HousePalette.Cover.DARK;
        };
        roof=tiles.stairs();shingle=tiles.full();cap=tiles.slab();
        leaves=mountain?SPRUCE_LEAVES:coast?OAK_LEAVES:render<3?BIRCH_LEAVES:OAK_LEAVES;
        pane=rail(palette.glass,side);sidePane=rail(palette.glass,front);
        grate=rail(IRON_BARS,side);sideGrate=rail(IRON_BARS,front);
    }
    static int mod(int n,int by){return Math.floorMod(n,by);}
    static int mix(int seed,int x,int z){
        return SettlementPlan.mix(seed,x,z);
    }
    int dice(int u,int v,int by){return mix(seed,u,v)%by;}
    int x(int u,int v){return cx+fz*u+fx*v;}
    int z(int u,int v){return cz-fx*u+fz*v;}
    int ground(int u,int v){return p.ground(x(u,v),z(u,v));}
    int grade(int u,int v){return ground(u,v)-floor;}
    boolean hit(int x1,int z1,int x2,int z2){
        int ax=x(x1,z1),az=z(x1,z1),bx=x(x2,z2),bz=z(x2,z2);
        return p.intersects(Math.min(ax,bx),Math.min(az,bz),Math.max(ax,bx),Math.max(az,bz));
    }
    boolean local(int u,int v){
        int x=x(u,v)-p.x0,z=z(u,v)-p.z0;
        return (x|z)>=0&&x<16&&z<16;
    }
    Direction face(int sign){return sign<0?front.getOpposite():front;}
    Direction edge(int sign){return sign<0?side.getOpposite():side;}
    void put(int u,int y,int v,Block b){p.set(x(u,v),floor+y,z(u,v),b);}
    void put(int u,int y,int v,BlockState b){p.set(x(u,v),floor+y,z(u,v),b);}
    void fill(int a,int y,int b,int c,int h,int d,Block block){
        p.box(x(a,b),floor+y,z(a,b),x(c,d),floor+h,z(c,d),block);
    }
    void fill(int a,int y,int b,int c,int h,int d,BlockState block){
        p.box(x(a,b),floor+y,z(a,b),x(c,d),floor+h,z(c,d),block);
    }
    void upright(int u,int v,int low,int high){
        if(low<=high)fill(u,low,v,u,high,v,post);
    }
    void railU(int u,int y,int v,int end){fill(u,y,v,end,y,v,across);}
    void railV(int u,int y,int v,int end){fill(u,y,v,u,y,end,along);}
    void light(int u,int y,int v){put(u,y,v,LANTERN.defaultBlockState().setValue(HANGING,true));}
    void candle(int u,int y,int v,int amount){
        put(u,y,v,CANDLE.defaultBlockState().setValue(CANDLES,amount).setValue(LIT,true));
    }
    Block rubble(int u,int y,int v){
        int r=dice(u+y*23,v-y*29,23);
        if(tradition==Tradition.SAND)return r<4?CUT_SANDSTONE:r<6?SMOOTH_SANDSTONE:SANDSTONE;
        if(tradition==Tradition.BAY)return r<4?CALCITE:r<6?DIORITE:POLISHED_DIORITE;
        if(tradition==Tradition.IRON)return r<4?DEEPSLATE_BRICKS:r<8?ANDESITE:COBBLED_DEEPSLATE;
        if(!mountain&&r==0)return MOSSY_COBBLESTONE;
        if(r<3)return ANDESITE;
        if(r<6)return STONE_BRICKS;
        if(r==6)return CRACKED_STONE_BRICKS;
        return COBBLESTONE;
    }
    static BlockState axis(Block b,Direction side){return b.defaultBlockState().setValue(AXIS,side.getAxis());}
    static BlockState stair(Block b,Direction face,boolean upsideDown){
        return b.defaultBlockState().setValue(HORIZONTAL_FACING,face).setValue(HALF,upsideDown?Half.TOP:Half.BOTTOM);
    }
    static BlockState top(Block b){return b.defaultBlockState().setValue(SLAB_TYPE,SlabType.TOP);}
    static BlockState flap(Block b,Direction face){
        return b.defaultBlockState().setValue(HORIZONTAL_FACING,face).setValue(OPEN,true);
    }
    static BlockState link(BlockState state,Direction face){
        return state.setValue(switch(face){
            case NORTH->NORTH;case SOUTH->SOUTH;case WEST->WEST;case EAST->EAST;
            default->throw new IllegalArgumentException("vertical rail");
        },true);
    }
    static BlockState rail(Block b,Direction face){return link(link(b.defaultBlockState(),face),face.getOpposite());}
    BlockState branch(Block b,int u,int v){
        var state=b.defaultBlockState();
        if(u!=0)state=link(state,edge(u));
        if(v!=0)state=link(state,face(v));
        return state;
    }
    /** Grade an apron or path from the actual surface, not a single
     * plateau. Stone stays below the walking face even on downhill edges. */
    void terrace(int u,int v,int target,int original,Block material){
        if(original<target)fill(u,original,v,u,target-1,v,COBBLESTONE);
        else if(original>target)fill(u,target+1,v,u,original+1,v,AIR);
        else put(u,target+1,v,AIR);
        put(u,target,v,material);
    }
    void door(int u,int y,int v,Direction face,boolean left){
        var state=HousePalette.of(tradition).door.defaultBlockState().setValue(HORIZONTAL_FACING,face)
                .setValue(DOOR_HINGE,left?DoorHingeSide.LEFT:DoorHingeSide.RIGHT).setValue(OPEN,true);
        put(u,y,v,state.setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER));
        put(u,y+1,v,state.setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
    }
    void bed(int u,int y,int v,Block color){
        var state=color.defaultBlockState().setValue(HORIZONTAL_FACING,front.getOpposite());
        put(u,y,v,state.setValue(BED_PART,BedPart.HEAD));
        put(u,y,v+1,state.setValue(BED_PART,BedPart.FOOT));
    }
}
