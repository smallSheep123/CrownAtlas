package cn.crownatlas;

import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A two-block drop. Strands use ordinary baked cuboids, with open diamonds
 * between them. Only generated racks and the bell harbour carry these. */
final class DryingNet extends Block {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"crownatlas");
    private static final RegistryObject<Block> NET=BLOCKS.register("drying_net",DryingNet::new);
    private static final VoxelShape X=box(0,0,6,16,16,10),Z=box(6,0,0,10,16,16);

    static void register(IEventBus bus){BLOCKS.register(bus);}
    private DryingNet(){
        super(Properties.copy(Blocks.BROWN_WOOL).noOcclusion().strength(.5f));
        registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_AXIS,Direction.Axis.X).setValue(HALF,Half.TOP));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(HORIZONTAL_AXIS,HALF);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return state.getValue(HORIZONTAL_AXIS)==Direction.Axis.X?X:Z;
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation){
        return rotation==Rotation.CLOCKWISE_90||rotation==Rotation.COUNTERCLOCKWISE_90?
                state.cycle(HORIZONTAL_AXIS):state;
    }
    static BlockState panel(Direction.Axis axis,boolean head){
        return NET.get().defaultBlockState().setValue(HORIZONTAL_AXIS,axis).setValue(HALF,head?Half.TOP:Half.BOTTOM);
    }
}
