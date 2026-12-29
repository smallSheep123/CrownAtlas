package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Harbour frame. +v is out to sea, the shore road ends at v=135 and the
 * stone quay stands two metres above a wooden pier's water ladder. Absolute
 * Y is shared across neighbours, independent of the elevation of the town.
 */
final class Port {
    static final int QUAY=66, PIER=65;
    static final int[] BOTH={-1,1};
    private static final Direction[] SEAWARD={Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST};
    private static final Block[] LIVERY={RED_WOOL,BLUE_WOOL,GREEN_WOOL,CYAN_WOOL,RED_WOOL,BLUE_WOOL};
    final Painter p;
    final HarbourPlan plan;
    final int x1,x2,z1,z2,variant,style;
    final Direction out,in,left,right;
    final Block dye,trim;
    private final int cx,cz;

    static void paint(Painter p,int cx,int cz,int dir,int variant){
        var port=new Port(p,cx,cz,dir,variant);
        if(port.x1>port.x2||port.z1>port.z2)return;
        port.build();
    }
    private Port(Painter p,int cx,int cz,int dir,int variant){
        this.p=p;this.cx=cx;this.cz=cz;this.variant=variant;
        plan=HarbourPlan.ALL[variant];
        style=floorMod(variant,3);
        dye=LIVERY[floorMod(variant,LIVERY.length)];
        trim=style==2?WHITE_WOOL:YELLOW_WOOL;
        out=SEAWARD[dir&3];in=out.getOpposite();
        right=(variant&1)==0?out.getCounterClockWise():out.getClockWise();
        left=right.getOpposite();
        int u=first(p.x0-cx,p.z0-cz,right),v=first(p.x0-cx,p.z0-cz,out);
        x1=max(-76,u);x2=min(76,u+15);z1=max(98,v);z2=min(247,v+15);
    }
    private static int first(int x,int z,Direction d){
        return x*d.getStepX()+z*d.getStepZ()+(d.getStepX()+d.getStepZ()<0?-15:0);
    }
    private void build(){
        approach();
        quay();
        if(!plan.hasSalt())waterfront(-31,116,SettlementPlan.Use.STORE,variant>=4?3:2);
        if(variant!=0&&variant!=8)waterfront(31,120,variant>=4?SettlementPlan.Use.LODGE:SettlementPlan.Use.FISH,variant>=4?2:1);
        if(variant>=4&&!plan.warehouse())waterfront(57,113,SettlementPlan.Use.WEAVE,1);
        if(near(-48,199,29,49))PortLight.mole(this,-1);
        if(near(48,199,29,49))PortLight.mole(this,1);
        if(near(0,181,40,38))PortQuay.piers(this);
        if(near(0,140,58,11))PortQuay.market(this);
        if(near(-40,192,11,27))PortShip.merchant(this);
        if(near(39,184,11,23))PortShip.cutter(this);
        HarbourWorks.build(this);
        WaterStairs.landing(this);
        DockNotices.paint(this);
        PortVerge.dress(this);
        SeaBerth.paint(this);
    }
    private void waterfront(int u,int v,SettlementPlan.Use use,int floors){
        if(!near(u,119,11,16))return;
        int x=x(u,v),z=z(u,v),seed=HouseFrame.mix(variant,x,z);
        var f=new HouseFrame(p,x,z,out,ground(u,v+8),3,seed);
        new HouseHall(f,use,7,7,floors,(seed&1)==0).build(134-v-7);
    }
    private int x(int u,int v){return cx+right.getStepX()*u+out.getStepX()*v;}
    private int z(int u,int v){return cz+right.getStepZ()*u+out.getStepZ()*v;}
    int ground(int u,int v){return p.ground(x(u,v),z(u,v));}
    boolean owns(int u,int v){return u>=x1&&u<=x2&&v>=z1&&v<=z2;}
    boolean near(int u,int v,int w,int d){
        return x1<=u+w&&x2>=u-w&&z1<=v+d&&z2>=v-d;
    }
    int roll(int u,int h,int v,int m){
        int n=u*17849+h*19597+v*6719+variant*4711;
        n=(n^(n>>>14))*0x45d9f3b;
        return ((n^(n>>>16))&0x7fff_ffff)%m;
    }
    void set(int u,int y,int v,Block s){if(owns(u,v))p.set(x(u,v),y,z(u,v),s);}
    void set(int u,int y,int v,BlockState s){if(owns(u,v))p.set(x(u,v),y,z(u,v),s);}
    void box(int u,int y,int v,int i,int h,int k,Block s){box(u,y,v,i,h,k,s.defaultBlockState());}
    void box(int u,int y,int v,int i,int h,int k,BlockState s){
        if(y>h)return;
        int a=max(x1,min(u,i)),b=min(x2,max(u,i)),d=max(z1,min(v,k)),e=min(z2,max(v,k));
        if(a<=b&&d<=e)p.box(x(a,d),y,z(a,d),x(b,e),h,z(b,e),s);
    }
    void post(int u,int v,int low,int high,Block b){
        if(low<=high&&owns(u,v))p.box(x(u,v),low,z(u,v),x(u,v),high,z(u,v),b);
    }
    BlockState axis(Block b,boolean across){
        var state=b.defaultBlockState();
        return state.hasProperty(BlockStateProperties.AXIS)?
                state.setValue(BlockStateProperties.AXIS,across?right.getAxis():out.getAxis()):state;
    }
    void beam(int u,int y,int v,int end,Block wood){box(u,y,v,end,y,v,axis(wood,true));}
    void girder(int u,int y,int v,int end,Block wood){box(u,y,v,u,y,end,axis(wood,false));}
    void stair(int u,int y,int v,Block b,Direction high){
        if(owns(u,v))set(u,y,v,b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,high));
    }
    void bracket(int u,int y,int v,Block b,Direction d){
        if(owns(u,v))set(u,y,v,b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,d)
                .setValue(BlockStateProperties.HALF,Half.TOP));
    }
    void rail(int u,int y,int v,Block b,boolean across){
        if(!owns(u,v))return;
        boolean ew=(across?right:out).getStepX()!=0;
        set(u,y,v,b.defaultBlockState().setValue(BlockStateProperties.WEST,ew).setValue(BlockStateProperties.EAST,ew)
                .setValue(BlockStateProperties.NORTH,!ew).setValue(BlockStateProperties.SOUTH,!ew));
    }
    void ladder(int u,int v,int low,int high,Direction front){
        if(owns(u,v))box(u,low,v,u,high,v,LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,front));
    }
    void lamp(int u,int y,int v){
        if(owns(u,v))set(u,y,v,LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
    }
    Block stone(int u,int h,int v){
        int k=roll(u,h,v,40);
        if(h<=63)return k<9?MOSSY_COBBLESTONE:k<17?MOSSY_STONE_BRICKS:COBBLESTONE;
        return k<4?ANDESITE:k<7?CRACKED_STONE_BRICKS:k==7?TUFF:STONE_BRICKS;
    }
    void pierStone(int u,int v,int h){
        int g=ground(u,v);
        post(u,v,g+1,h-4,COBBLESTONE);
        for(int y=max(g,h-3);y<h;y++)set(u,y,v,stone(u,y,v));
        set(u,h,v,stone(u,h,v));
    }
    void flag(int u,int v,int from,int top,int side,Block colour){
        post(u,v,from,top,STRIPPED_DARK_OAK_LOG);
        set(u,top+1,v,WAXED_CUT_COPPER_SLAB);
        for(int i=1;i<=5;i++){
            int h=top-(i>=3?1:0);
            set(u+side*i,h,v,i==2?trim:colour);
            if(i<5)set(u+side*i,h-1,v,i==2?trim:colour);
            if(i<3)set(u+side*i,h-2,v,colour);
        }
    }
    static boolean oct(int x,int z,int r){
        return max(abs(x),abs(z))<=r&&abs(x)+abs(z)<=r+r/2;
    }
    private int approachY(int start,int v){
        return start+floorDiv((QUAY-start)*(v-98)+18,37);
    }
    private void approach(){
        if(!near(0,116,6,19))return;
        int start=ground(0,98);
        for(int v=z1;v<=min(z2,134);v++){
            int h=approachY(start,v);
            for(int u=max(-4,x1);u<=min(4,x2);u++){
                int a=abs(u),g=ground(u,v),k=roll(u,h,v,21);
                post(u,v,h+1,g+2,AIR);
                post(u,v,g,h-1,COBBLESTONE);
                set(u,h,v,a==4?stone(u,h,v):a==2?PACKED_MUD:k<7?ANDESITE:k<9?TUFF:GRAVEL);
                if(approachY(start,v+1)>h)stair(u,h+1,v,STONE_BRICK_STAIRS,out);
                else if(v>98&&approachY(start,v-1)>h)stair(u,h+1,v,STONE_BRICK_STAIRS,in);
            }
        }
        for(int i:BOTH)for(int v:new int[]{105,125}){
            int u=6*i;
            if(!owns(u,v))continue;
            int y=ground(u,v);
            post(u,v,y,y+1,STONE_BRICKS);
            post(u,v,y+2,y+4,STRIPPED_SPRUCE_LOG);
            set(u,y+5,v,LANTERN);
        }
    }
    private void quay(){
        for(int v=max(135,z1);v<=min(151,z2);v++)for(int u=max(-65,x1);u<=min(65,x2);u++){
            int a=abs(u);
            if(v<=137&&a>=60&&a>v-75)continue;
            if(v>149&&a<5)continue; // a full-width flight down to the pier
            int g=ground(u,v);
            post(u,v,QUAY+1,g+2,AIR);
            if(v>=149)pierStone(u,v,QUAY);
            else post(u,v,g,QUAY-1,COBBLESTONE);
            int k=roll(u,QUAY,v,35);
            set(u,QUAY,v,v==151||a==65?POLISHED_ANDESITE:v==150?STONE_BRICKS:
                    (v==144||v==139||a%15==0)?ANDESITE:k<5?TUFF:k<10?COBBLESTONE:STONE_BRICKS);
            if(v==151&&a>7&&a<=55&&a%8==5){
                set(u,QUAY+1,v,STRIPPED_DARK_OAK_LOG);
                set(u,QUAY+2,v,SPRUCE_SLAB);
                if(a%16==5)set(u,QUAY+2,v,LANTERN);
            }
        }
    }
}
