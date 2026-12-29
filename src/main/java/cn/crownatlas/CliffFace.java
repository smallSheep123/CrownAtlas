package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;
import java.util.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * A continuous, steep cut in dry, exposed rock. Both sides of a chunk
 * boundary use the same four surveyed elevations at a corner. The two
 * triangles of the resulting surface are clipped against horizontal unit
 * cells. No face extends outside its owning block. Each slice is a real
 * block with an immutable collision shape, including the pointed ends.
 * See tools/atelier/CliffMeshes.cjs for the matching static meshes.
 */
final class CliffFace extends Block {
    static final int LIMIT=5, COUNT=660, GRID=8;
    static final IntegerProperty FACET=IntegerProperty.create("facet",0,COUNT-1);
    private static final int[] START=new int[1296];
    private static final VoxelShape[] SHAPES=new VoxelShape[COUNT];
    private static final Map<Block,RegistryObject<Block>> ROCKS=new IdentityHashMap<>();

    private CliffFace(Block rock){
        super(Properties.copy(rock).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACET,0));
    }
    static void register(IEventBus bus){
        var blocks=DeferredRegister.create(ForgeRegistries.BLOCKS,"crownatlas");
        for(Block b:new Block[]{STONE,ANDESITE,TUFF,COBBLED_DEEPSLATE,RED_SANDSTONE,
                ORANGE_TERRACOTTA,TERRACOTTA,CALCITE}){
            String name=Objects.requireNonNull(ForgeRegistries.BLOCKS.getKey(b)).getPath();
            ROCKS.put(b,blocks.register("cliff_"+name,()->new CliffFace(b)));
        }
        blocks.register(bus);
    }
    private static int key(int a,int b,int c,int d){return ((6*a+b)*6+c)*6+d;}
    static boolean mineral(Block source){return ROCKS.containsKey(source);}

    // Coordinates range from zero to GRID. Keep a one-block tip supported
    // across its diagonal. Deeper faces run along the gentler diagonal.
    static int height(int a,int b,int c,int d,int x,int z){
        int ac=Math.abs(a-c),bd=Math.abs(b-d);
        if((a|b|c|d)==1?ac>bd:ac<bd)
            return x>=z?a*(GRID-x)+b*(x-z)+c*z:a*(GRID-z)+c*x+d*(z-x);
        return x+z<=GRID?a*(GRID-x-z)+b*x+d*z:b*(GRID-z)+c*(x+z-GRID)+d*(GRID-x);
    }
    static {
        Arrays.fill(START,-1);
        int n=0;
        for(int a=0;a<=LIMIT;a++)for(int b=0;b<=LIMIT;b++)
        for(int c=0;c<=LIMIT;c++)for(int d=0;d<=LIMIT;d++){
            int peak=Math.max(Math.max(a,b),Math.max(c,d));
            if(peak==0||Math.min(Math.min(a,b),Math.min(c,d))!=0||Math.abs(a+c-b-d)>1)continue;
            START[key(a,b,c,d)]=n;
            for(int j=0;j<peak;j++){
                VoxelShape result=Shapes.empty();
                // Piecewise linear on both diagonals of the sample grid.
                // A cell's upper envelope occurs at one of its four corners.
                for(int x=0;x<GRID;x++)for(int z=0;z<GRID;z++){
                    int h=Math.max(Math.max(height(a,b,c,d,x,z),height(a,b,c,d,x+1,z)),
                                   Math.max(height(a,b,c,d,x,z+1),height(a,b,c,d,x+1,z+1)))-j*GRID;
                    if(h>0)result=Shapes.joinUnoptimized(result,
                        box(2*x,0,2*z,2*x+2,2*Math.min(GRID,h),2*z+2),BooleanOp.OR);
                }
                SHAPES[n++]=result.optimize();
            }
        }
        if(n!=COUNT)throw new ExceptionInInitializerError("rock slices "+n);
    }
    private static boolean excluded(Atlas.Cell c){
        return c.road()||c.water()||c.span()||c.quay()||c.spur()||c.reserved();
    }
    // Quantise once at a shared corner, always in NW,NE,SE,SW order.
    private static int joint(Atlas.Cell a,Atlas.Cell b,Atlas.Cell c,Atlas.Cell d){
        return (int)Math.floor((a.y()+b.y()+c.y()+d.y()+a.grade()+b.grade()+c.grade()+d.grade())*.25)+1;
    }
    static boolean lay(Painter p,Atlas.Cell here,int x,int z,Block rock){
        if(excluded(here)||here.dist()<7||here.bed()<72||here.bed()>506)return false;
        var source=ROCKS.get(rock);
        if(source==null)return false;
        var nw=p.cell(x-1,z-1);var n=p.cell(x,z-1);var ne=p.cell(x+1,z-1);
        var w=p.cell(x-1,z);                        var e=p.cell(x+1,z);
        var sw=p.cell(x-1,z+1);var s=p.cell(x,z+1);var se=p.cell(x+1,z+1);
        if(excluded(nw)||excluded(n)||excluded(ne)||excluded(w)||excluded(e)||
           excluded(sw)||excluded(s)||excluded(se))return false;
        int a=joint(nw,n,here,w),b=joint(n,ne,e,here),c=joint(here,e,se,s),d=joint(w,here,s,sw);
        int lo=Math.min(Math.min(a,b),Math.min(c,d)),hi=Math.max(Math.max(a,b),Math.max(c,d));
        // Broken ledges, scarps, and sharp changes of material retain a
        // small chipped lip. Preserve tall trees, bridges and buried rooms.
        int y=here.y();
        if(hi<=lo||hi-lo>LIMIT||lo<y-3||lo>y+1||hi<=y||hi>y+4)return false;
        int id=START[key(a-lo,b-lo,c-lo,d-lo)];
        if(id<0)return false;
        for(int j=lo;j<y;j++)if(!ROCKS.containsKey(p.localState(x,j,z).getBlock()))return false;
        for(int j=y+3;j<=hi;j++)if(!p.localState(x,j,z).isAir())return false;
        for(int j=lo;j<hi;j++){
            var layer=j<y?ROCKS.get(p.localState(x,j,z).getBlock()):source;
            p.set(x,j,z,layer.get().defaultBlockState().setValue(FACET,id+j-lo));
        }
        return true;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACET);}
    @Override public VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return SHAPES[s.getValue(FACET)];
    }
    @Override public float getShadeBrightness(BlockState s,BlockGetter level,BlockPos pos){return 1f;}
    @Override public boolean isRandomlyTicking(BlockState state){return false;}
}
