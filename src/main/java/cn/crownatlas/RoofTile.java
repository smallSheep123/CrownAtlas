package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;
import java.util.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Real slope blocks, one per occupied column and course. Mesh and collision
 * follow the same profile. No block entity, neighbourhood scan or renderer. */
final class RoofTile extends HorizontalDirectionalBlock {
    enum Profile implements StringRepresentable {
        PITCH, LOW, HIGH, TOE, TIP;
        @Override public String getSerializedName(){return name().toLowerCase(Locale.ROOT);}
        double height(double t){
            return switch(this){
                case PITCH -> t;
                case LOW -> t*.5;
                case HIGH -> .5+t*.5;
                case TOE -> Math.min(1,t*2);
                case TIP -> Math.max(0,t*2-1);
            };
        }
    }
    private static final EnumProperty<Profile> PROFILE=EnumProperty.create("profile",Profile.class);
    private static final Map<Block,RegistryObject<Block>> ROOFS=new IdentityHashMap<>();
    private static final VoxelShape[][] SHAPES=new VoxelShape[5][4];
    private RoofTile(Block source){
        super(Properties.copy(source).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(PROFILE,Profile.PITCH));
    }
    static void register(IEventBus bus){
        var blocks=DeferredRegister.create(ForgeRegistries.BLOCKS,"crownatlas");
        add(blocks,"brick",BRICK_STAIRS);
        add(blocks,"sienna",SMOOTH_RED_SANDSTONE_STAIRS);
        add(blocks,"spruce",SPRUCE_STAIRS);
        add(blocks,"oak",DARK_OAK_STAIRS);
        add(blocks,"black",POLISHED_BLACKSTONE_BRICK_STAIRS);
        add(blocks,"slate",DEEPSLATE_TILE_STAIRS);
        add(blocks,"verdigris",WAXED_OXIDIZED_CUT_COPPER_STAIRS);
        add(blocks,"copper",WAXED_WEATHERED_CUT_COPPER_STAIRS);
        add(blocks,"sand",SMOOTH_SANDSTONE_STAIRS);
        add(blocks,"straw",BAMBOO_MOSAIC_STAIRS);
        blocks.register(bus);
    }
    private static void add(DeferredRegister<Block> reg,String name,Block block){
        ROOFS.put(block,reg.register("roof_"+name,()->new RoofTile(block)));
    }
    static BlockState lay(Block material,Direction up,Profile profile){
        var id=ROOFS.get(material);
        if(id==null)return HouseFrame.stair(material,up,false);
        return id.get().defaultBlockState().setValue(FACING,up).setValue(PROFILE,profile);
    }
    static BlockState pitch(Block material,Direction up){return lay(material,up,Profile.PITCH);}
    static {
        for(Profile form:Profile.values())for(Direction dir:Direction.Plane.HORIZONTAL){
            var shape=Shapes.empty();
            for(int i=0;i<8;i++){
                double h=form.height((i+1)/8.)*16;
                if(h<=0)continue;
                double a=i*2,b=a+2;
                VoxelShape slice=switch(dir){
                    case NORTH -> box(0,0,16-b,16,h,16-a);
                    case SOUTH -> box(0,0,a,16,h,b);
                    case EAST -> box(a,0,0,b,h,16);
                    case WEST -> box(16-b,0,0,16-a,h,16);
                    default -> throw new AssertionError();
                };
                shape=Shapes.or(shape,slice);
            }
            SHAPES[form.ordinal()][dir.get2DDataValue()]=shape.optimize();
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(FACING,PROFILE);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return SHAPES[state.getValue(PROFILE).ordinal()][state.getValue(FACING).get2DDataValue()];
    }
    @Override public float getShadeBrightness(BlockState state,BlockGetter level,BlockPos pos){return 1f;}
}
