package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.SEA;

/** A few traces of earlier use. These are weathered fittings on rocks,
 * not settlements or additional destinations. All loads go down to rock. */
final class LandfallWorks {
    private final Painter p;
    private final Landfall s;
    private final int a,b,y;
    private LandfallWorks(Painter p,Landfall s){
        this.p=p;this.s=s;
        // Set the salt shed back from the eroded rim. The absolute summit
        // overhangs a notch and would put one post 17 blocks over the tide.
        boolean shelf=s.detail==Landfall.Detail.CRANE;
        a=shelf?-5:s.peakU;b=shelf?2:s.peakV;
        y=SEA+s.height(a,b)+1;
    }
    static void decorate(Painter p,Landfall s){
        var w=new LandfallWorks(p,s);
        if(s.kind==Landfall.Kind.FIR)w.grove();
        switch(s.detail){
            case NONE -> {}
            case CRANE -> w.saltern();
            case SPAR -> w.brokenMast();
            case NET -> w.drying();
            case POSTS -> w.weir();
            case STEPS -> w.cutSteps();
            case CAIRN -> w.boundary();
            case TRIPOD -> w.sheerLegs();
            case TREE -> w.windTree();
            case RUIN -> w.ruin();
            case POLE -> w.perch();
        }
    }
    private int ground(int i,int j){
        int u=a+i,v=b+j,top=s.height(u,v);
        if(top>0)return SEA+top-y+1;
        int bed=Atlas.at(s.worldX(u,v),s.worldZ(u,v)).bed();
        return s.floorAt(u,v,bed)-y+1;
    }
    private void put(int i,int h,int j,Block material){put(i,h,j,material.defaultBlockState());}
    private void put(int i,int h,int j,BlockState material){
        p.set(s.worldX(a+i,b+j),y+h,s.worldZ(a+i,b+j),material);
    }
    private void pillar(int i,int j,int cap,Block material){
        for(int h=ground(i,j);h<=cap;h++)put(i,h,j,material);
    }
    private void beam(int u,int h,int v,int n,boolean along,Block material){
        var axis=(s.dx!=0)==along?Direction.Axis.X:Direction.Axis.Z;
        var state=material.defaultBlockState().setValue(BlockStateProperties.AXIS,axis);
        for(int i=0;i<n;i++)put(u+(along?i:0),h,v+(along?0:i),state);
    }
    private void leaf(int u,int h,int v,Block wood){
        put(u,h,v,wood.defaultBlockState().setValue(BlockStateProperties.PERSISTENT,true));
    }
    private void grove(){
        boolean sparse=abs(s.style)==3;
        for(int[] q:new int[][]{{0,0,9},{-3,-3,6},{4,-1,7},{-5,2,6},{6,3,8},{2,4,5}}){
            int u=q[0],v=q[1],h=ground(u,v);
            if(s.height(a+u,b+v)<2||(sparse&&u<=0))continue;
            int n=q[2]-(sparse?2:0);
            pillar(u,v,h+n-1,SPRUCE_LOG);
            for(int k=2;k<=n+1;k++){
                int r=k>n?0:k>n-3||k%2==1?1:2;
                for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
                    if((i==0&&j==0&&k<n)||abs(i)+abs(j)>r+(k%2==0?1:0))continue;
                    if(ground(u+i,v+j)<h+k)leaf(u+i,h+k,v+j,SPRUCE_LEAVES);
                }
            }
        }
    }
    private void windTree(){
        pillar(0,0,2,ACACIA_LOG);
        beam(0,3,0,3,true,ACACIA_LOG);
        put(2,4,0,ACACIA_LOG);
        beam(-2,2,0,2,true,ACACIA_LOG);
        put(-2,3,0,ACACIA_LOG);
        for(int k:new int[]{-2,2})for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            if(abs(i)+abs(j)>3)continue;
            leaf(k+i,k<0?4:5,j,ACACIA_LEAVES);
            if(abs(i)+abs(j)<2)leaf(k+i,k<0?5:6,j,ACACIA_LEAVES);
        }
    }
    private void saltern(){
        // A roof over the salt bags, with a hoist on the exposed side.
        for(int i=-3;i<=3;i++)for(int j=-2;j<=2;j++){
            pillar(i,j,-1,CUT_SANDSTONE);
            put(i,0,j,OAK_PLANKS);
        }
        for(int u:new int[]{-3,3})for(int v:new int[]{-2,2})pillar(u,v,3,STRIPPED_OAK_LOG);
        for(int j=-3;j<=3;j++){
            int r=6-abs(j)/2;
            for(int i=-4;i<=4;i++)put(i,r,j,(abs(j)&1)==1?RED_SANDSTONE_SLAB:TERRACOTTA);
        }
        for(int j:new int[]{-2,2})beam(-3,4,j,7,true,DARK_OAK_LOG);
        for(int j=-2;j<=2;j++)for(int i:new int[]{-3,3})
            for(int h=4;h<6-abs(j)/2;h++)put(i,h,j,STRIPPED_OAK_LOG);
        for(int i=-2;i<2;i++){put(i,1,1,WHITE_WOOL);put(i,2,1,i==1?OAK_SLAB:WHITE_CARPET);}
        pillar(5,-1,7,STRIPPED_DARK_OAK_LOG);
        beam(4,8,-1,6,true,SPRUCE_LOG);
        put(4,7,-1,POLISHED_ANDESITE);
        for(int h=2;h<=7;h++)put(9,h,-1,CHAIN);
        put(9,1,-1,STRIPPED_OAK_LOG);
    }
    private void brokenMast(){
        pillar(0,0,2,DARK_OAK_LOG);
        // Split, stepped mast. Each knee bears on the previous joint.
        for(int i=1;i<=4;i++){
            beam(-i,2*i,0,2,true,DARK_OAK_LOG);
            put(-i,2*i+1,0,DARK_OAK_LOG);
        }
        beam(-6,6,0,10,true,STRIPPED_SPRUCE_LOG);
        for(int k=1;k<=3;k++)for(int h=4+k/2;h<=5;h++)
            put(k,h,0,k==2?ORANGE_WOOL:LIGHT_GRAY_WOOL);
        put(-4,10,0,DARK_OAK_FENCE);
        for(int i=-6;i<=-5;i++)put(i,5,0,CHAIN);
    }
    private void drying(){
        pillar(-3,0,3,SPRUCE_LOG);pillar(3,0,3,SPRUCE_LOG);
        for(int i=-2;i<=2;i++){
            var axis=s.dx==0?Direction.Axis.Z:Direction.Axis.X;
            put(i,3,0,DryingNet.panel(axis,true));put(i,2,0,DryingNet.panel(axis,false));
        }
        put(-2,ground(-2,-1),-1,COMPOSTER);
    }
    private void weir(){
        // Follow the nearward waterline and drive each pile into shingle.
        for(int i=-13;i<=13;i+=3){
            int u=a+i;
            if(abs(u)>s.a)continue;
            int v=-s.b;
            while(v<s.b&&s.height(u,v)==0)v++;
            if(v==s.b)continue;
            int j=v-b-1;
            int cap=SEA-y+2+floorMod(i,4);
            pillar(i,j,cap,STRIPPED_DARK_OAK_LOG);
            if(i<0)put(i,cap+1,j,SPRUCE_SLAB);
        }
    }
    private void cutSteps(){
        for(int i=0;i<=8;i++){
            int h=-i/2;
            for(int j=-1;j<=1;j++){
                int g=ground(i,j);
                if(g>h)continue;
                pillar(i,j,h-1,RED_SANDSTONE);
                put(i,h,j,i%2==1?CUT_SANDSTONE_SLAB:CUT_SANDSTONE);
            }
        }
        for(int j:new int[]{-2,2})pillar(0,j,j>0?5:2,CHISELED_SANDSTONE);
    }
    private void boundary(){
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            if(abs(i)+abs(j)<2)pillar(i,j,i==0&&j==0?2:0,COBBLESTONE);
        put(0,3,0,STONE_BRICK_WALL);
        put(0,4,0,ANDESITE_SLAB);
    }
    private void sheerLegs(){
        for(int i:new int[]{-2,2})pillar(i,-2,4,STRIPPED_SPRUCE_LOG);
        beam(-2,5,-2,5,true,SPRUCE_LOG);
        pillar(0,1,6,SPRUCE_LOG);
        beam(0,6,-3,4,false,SPRUCE_LOG);
        put(0,5,-3,CHAIN);put(0,4,-3,CHAIN);
    }
    private void ruin(){
        // One broken observatory wall. The missing corner exposes the
        // cut-back vault and a single slit from the water.
        for(int i=-4;i<=4;i++){
            int h=i<=-3?3:i<=1?6:5-i;
            pillar(i,1,h,SANDSTONE);
            if(i==-1){put(i,3,1,AIR);put(i,4,1,AIR);}
            put(i,h+1,1,CUT_SANDSTONE_SLAB);
        }
        for(int v=-3;v<=0;v++){
            pillar(-4,v,6+v,CUT_SANDSTONE);
            if(v>=-1)pillar(4,v,1,SANDSTONE);
        }
        pillar(-4,1,7,CHISELED_SANDSTONE);
        put(-4,8,1,WAXED_CUT_COPPER_SLAB);
    }
    private void perch(){
        pillar(0,0,5,STRIPPED_OAK_LOG);beam(-1,6,0,4,true,STRIPPED_SPRUCE_LOG);
        put(-1,7,0,WHITE_CARPET);put(2,7,0,WHITE_CARPET);
        put(0,7,0,OAK_FENCE);
    }
}
