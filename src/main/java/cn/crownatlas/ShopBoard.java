package cn.crownatlas;

import cn.crownatlas.SettlementPlan.Use;
import net.minecraft.core.*;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;
import java.util.Locale;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;

/** Two-sided carved trade signs on the outer tie of an occupied shop.
 * A street reader can see the same symbol from either direction. */
final class ShopBoard extends Block {
    private enum Craft implements StringRepresentable {
        LODGE,BAKE,FORGE,WEAVE,BARN,STABLE,HALL,BELL,STORE,FISH,ACADEMY,ARMOURY;
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
    }
    private static final EnumProperty<Craft> TYPE=EnumProperty.create("trade",Craft.class);
    private static final DeferredRegister<Block> SIGNS=DeferredRegister.create(ForgeRegistries.BLOCKS,"crownatlas");
    private static final RegistryObject<Block> BOARD=SIGNS.register("shop_board",ShopBoard::new);
    private static final VoxelShape ALONG_X=box(0,0,6,16,15,10),ALONG_Z=box(6,0,0,10,15,16);
    static void register(IEventBus bus){SIGNS.register(bus);}
    private ShopBoard(){
        super(Properties.copy(DARK_OAK_PLANKS).noOcclusion().strength(1.5f));
        registerDefaultState(stateDefinition.any().setValue(TYPE,Craft.LODGE).setValue(HORIZONTAL_AXIS,Direction.Axis.Z));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(TYPE,HORIZONTAL_AXIS);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return state.getValue(HORIZONTAL_AXIS)==Direction.Axis.Z?ALONG_X:ALONG_Z;
    }
    @Override public BlockState rotate(BlockState state,Rotation r){
        return r==Rotation.CLOCKWISE_90||r==Rotation.COUNTERCLOCKWISE_90?state.cycle(HORIZONTAL_AXIS):state;
    }
    static boolean identifies(BlockState state,Use use){
        return state.is(BOARD.get())&&state.getValue(TYPE).name().equals(use.name());
    }
    static void hang(HouseFrame f,Use use,int u,int v){
        // High ties carry the hooks. These boards never occupy any of
        // the three central approach files, even on steep crossfalls.
        if(Math.abs(u)<2||!f.local(u,v)||use==Use.HOME||use==Use.MILL)return;
        f.put(u,3,v,BOARD.get().defaultBlockState().setValue(TYPE,Craft.valueOf(use.name()))
                .setValue(HORIZONTAL_AXIS,f.side.getAxis()));
    }
    static void stall(HouseRow r,int span,int v){
        var f=r.f;
        var trade=r.plot.use();
        f.fill(-span,1,v,-2,1,v,f.wood);
        var stock=switch(trade){
            case BAKE -> switch(r.variant){
                case 1,4->HAY_BLOCK;
                case 2->PUMPKIN;
                default->CAKE;
            };
            case WEAVE -> switch(r.variant){
                case 0->WHITE_WOOL;
                case 3->LIGHT_GRAY_WOOL;
                default->Civic.colour(f.tradition);
            };
            default->switch(f.tradition){
                case RED->r.variant%2==0?BRICKS:PUMPKIN;
                case RIVER->r.variant<3?DRIED_KELP_BLOCK:MELON;
                case FIR->r.variant%2==0?SPRUCE_WOOD:POTTED_SPRUCE_SAPLING;
                case IRON->r.variant<3?RAW_IRON_BLOCK:POLISHED_BLACKSTONE;
                case FROST->r.variant<3?WHITE_WOOL:STRIPPED_SPRUCE_LOG;
                case BAY->r.variant<3?DRIED_KELP_BLOCK:LIGHT_BLUE_WOOL;
                case SAND->r.variant<3?MELON:TERRACOTTA;
                case MAPLE->r.variant<3?RED_WOOL:POTTED_BAMBOO;
                case GRAIN->r.variant<3?HAY_BLOCK:PUMPKIN;
            };
        };
        f.put(-2,2,v,stock);
        if(span>3){
            if(trade==Use.WEAVE){
                f.put(-3,2,v,r.variant%2==0?BROWN_WOOL:WHITE_WOOL);
                f.put(-3,3,v,r.variant%2==0?RED_CARPET:YELLOW_CARPET);
            }else if(trade==Use.BAKE){
                if(stock==HAY_BLOCK)f.put(-3,2,v,CAKE);
                else if(r.variant%2==0)f.candle(-3,2,v,2);
            }else if(r.variant==1||r.variant==5)f.put(-3,2,v,HouseRooms.barrel(f));
        }
        f.put(-span,2,v,HouseRooms.barrel(f));
    }
}
