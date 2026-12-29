package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** In the city's rotated frame positive U is right and positive V leads
 * inland. Heights refer to the top course of the arrival terrace. */
class HighSeats {
    static final int[] SIGNS={-1,1};
    final Painter p;
    final int x,y,z,left,right,front,back;
    final Block wall,beam,stone,bright,cloth,metal,glass,planks,stairs;
    final boolean iron,frost;

    static void paint(Painter p,CityPlan city,int x,int y,int z){
        if(!p.intersects(x-52,z-126,x+52,z-57))return;
        switch(city.style){
            case RED -> new HighSeatsRed(p,x,y,z).build();
            case FROST -> new HighSeatsFrost(p,x,y,z).build();
            case IRON -> new HighSeatsIron(p,x,y,z).build();
            default -> {}
        }
    }

    HighSeats(Painter p,int x,int y,int z,Tradition style){
        this.p=p;this.x=x;this.y=y;this.z=z;
        left=p.x0-x;right=left+15;back=z-p.z0;front=back-15;
        iron=style==Tradition.IRON;frost=style==Tradition.FROST;
        wall=iron?DEEPSLATE_BRICKS:frost?STRIPPED_SPRUCE_WOOD:CALCITE;
        beam=iron?POLISHED_BLACKSTONE_BRICKS:frost?SPRUCE_LOG:STRIPPED_DARK_OAK_LOG;
        stone=iron?POLISHED_DEEPSLATE:frost?COBBLED_DEEPSLATE:STONE_BRICKS;
        bright=iron?POLISHED_ANDESITE:frost?STRIPPED_BIRCH_WOOD:SMOOTH_SANDSTONE;
        cloth=iron?PURPLE_WOOL:frost?BLUE_WOOL:RED_WOOL;
        metal=iron?WAXED_CUT_COPPER:frost?BONE_BLOCK:GOLD_BLOCK;
        glass=iron?ORANGE_STAINED_GLASS:frost?CYAN_STAINED_GLASS:YELLOW_STAINED_GLASS;
        planks=iron?DARK_OAK_PLANKS:frost?SPRUCE_PLANKS:OAK_PLANKS;
        stairs=iron?DEEPSLATE_BRICK_STAIRS:frost?SPRUCE_STAIRS:STONE_BRICK_STAIRS;
    }
    boolean hit(int a,int b,int c,int d){return left<=c&&right>=a&&front<=d&&back>=b;}
    boolean local(int u,int v){return u>=left&&u<=right&&v>=front&&v<=back;}
    void set(int u,int v,int h,Block b){if(local(u,v))p.set(x+u,y+h,z-v,b);}
    void set(int u,int v,int h,BlockState b){if(local(u,v))p.set(x+u,y+h,z-v,b);}
    void post(int u,int v,int lo,int hi,Block b){
        if(hi>=lo&&local(u,v))p.box(x+u,y+lo,z-v,x+u,y+hi,z-v,b);
    }
    void box(int u,int v,int lo,int a,int b,int hi,Block q){
        int x1=max(min(u,a),left),x2=min(max(u,a),right),v1=max(min(v,b),front),v2=min(max(v,b),back);
        if(x2>=x1&&v2>=v1&&hi>=lo)p.box(x+x1,y+lo,z-v2,x+x2,y+hi,z-v1,q);
    }
    void floor(int u,int v,int a,int b,int h,Block q){box(u,v,h,a,b,h,q);}
    void step(int u,int v,int h,Block b,Direction toward){
        if(local(u,v))set(u,v,h,b.defaultBlockState().setValue(HORIZONTAL_FACING,toward));
    }
    void climb(int u,int v,int h,int du,int dv,int rise,int width){
        Direction dir=du==1?Direction.EAST:du==-1?Direction.WEST:dv>0?Direction.NORTH:Direction.SOUTH;
        for(int i=0;i<rise;i++)for(int j=-width;j<=width;j++){
            int a=u+du*i+dv*j,b=v+dv*i-du*j;
            post(a,b,h+1,h+i,stone);
            step(a,b,h+i+1,stairs,dir);
        }
    }
    void hang(int u,int v,int bottom,int support){
        if(!local(u,v))return;
        post(u,v,bottom+1,support-1,CHAIN);
        set(u,v,bottom,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
    void crown(int u,int v,int h,int slope){
        post(u,v,h,h+6,beam);
        set(u,v,h+7,metal);
        for(int k=1;k<=5;k++){
            int top=h+6-(k>2?1:0);
            post(u+k*slope,v,top-3,top,k==2?bright:cloth);
        }
    }
    void table(int u,int v,int len,int level,boolean books){
        floor(u,v,u+len-1,v+1,level+1,planks);
        for(int i=0;i<len;i++){
            if((i&1)==0)step(u+i,v-1,level+1,DARK_OAK_STAIRS,Direction.SOUTH);
            if(i%4==1)set(u+i,v,level+2,LANTERN);
            if(i%4==2)set(u+i,v+1,level+2,books?LECTERN:CAKE);
            if(i%4==3)set(u+i,v,level+2,FLOWER_POT);
        }
    }
    void bed(int u,int v,int h){
        BlockState bed=(frost?BLUE_BED:iron?PURPLE_BED:RED_BED).defaultBlockState()
            .setValue(HORIZONTAL_FACING,Direction.NORTH);
        set(u,v,h,bed.setValue(BED_PART,BedPart.FOOT));
        set(u,v+1,h,bed.setValue(BED_PART,BedPart.HEAD));
    }

    /** A raised bench with a swept back and a coloured runner. */
    void seat(int u,int v,int h,int rise){
        climb(u,v-rise-4,h,0,1,rise,6);
        int base=h+rise;
        box(u-6,v-4,h+1,u+6,v+2,base,stone);
        floor(u-6,v-4,u+6,v+2,base,bright);
        floor(u-2,v-4,u+2,v+1,base,cloth);
        floor(u-1,v,u+1,v+1,base+1,beam);
        box(u-1,v+1,base+2,u+1,v+1,base+6,beam);
        post(u,v+1,base+2,base+5,cloth);
        set(u,v+1,base+6,metal);
        for(int s:SIGNS){
            post(u+s,v,base+2,base+2,metal);
            post(u+s,v+1,base+7,base+7,metal);
            post(u+5*s,v-3,base+1,base+3,stone);
            set(u+5*s,v-3,base+4,LANTERN);
            post(u+4*s,v+1,base+1,base+9,beam);
            post(u+4*s,v+1,base+6,base+7,metal);
        }
        floor(u-4,v-1,u+4,v+2,base+9,beam);
        floor(u-4,v-1,u+4,v-1,base+10,metal);
    }
}
