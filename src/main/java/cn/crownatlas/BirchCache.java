package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A side discovery at the existing lodge. The companion points but never
 * delivers items or unlocks the barrel. Leaving it alone is also valid. */
final class BirchCache {
    private BirchCache(){}
    static final BlockPos CASK=new BlockPos(68,101,-570),END=CASK.south();
    static final BlockPos STUMP=new BlockPos(69,101,-566),TOP=CASK.above();
    static final BlockPos PEN=new BlockPos(76,100,-571),GATE=PEN.north(2);
    static final BlockPos LIGHT=GATE.east(2).above();
    private static final String STAMP="crownatlas:birch_pile",ANIMAL="crownatlas:birch_grazer";

    static boolean chunk(int x,int z){return x==(PEN.getX()>>4)&&z==(PEN.getZ()>>4);}
    static boolean edge(int u,int v){return max(abs(u),abs(v))==2;}
    private static boolean plant(BlockState s){
        return s.isAir()||s.is(FERN)||s.is(GRASS)||s.is(LILY_OF_THE_VALLEY)||s.is(RED_MUSHROOM)||s.is(OXEYE_DAISY);
    }
    static void stock(Painter p){
        int x=CASK.getX(),y=CASK.getY(),z=CASK.getZ();
        if(!plant(p.localState(x,y,z)))return;
        if(!p.localState(x,y,z).isAir())p.set(x,y,z,AIR);
        p.stockBarrel(CASK,Direction.WEST,STAMP,new ItemStack(Items.SHEARS));
    }

    // Open grass already present beside the low eave. Do not flatten the
    // hillside, clear the canopy or put posts across the orange trail.
    static void pen(Painter p){
        if(!chunk(p.x0>>4,p.z0>>4))return;
        int x=PEN.getX(),y=PEN.getY(),z=PEN.getZ();
        for(int i=x-2;i<=x+2;i++)for(int j=z-2;j<=z+2;j++)
            if(!p.localState(i,y-1,j).is(GRASS_BLOCK)||!plant(p.localState(i,y,j))||
                    !p.localState(i,y+1,j).isAir())return;
        for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
            if(!edge(u,v))continue;
            var s=u==0&&v==-2?SPRUCE_FENCE_GATE.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH):
                    SPRUCE_FENCE.defaultBlockState().setValue(NORTH,edge(u,v-1)).setValue(SOUTH,edge(u,v+1))
                            .setValue(EAST,edge(u+1,v)).setValue(WEST,edge(u-1,v));
            p.set(x+u,y,z+v,s);
        }
        p.set(x,y,z,AIR);
        p.set(LIGHT.getX(),LIGHT.getY(),LIGHT.getZ(),LANTERN);
    }
    // Generation only, in the same centre protochunk as all sixteen posts.
    // A dead, lost or already shorn animal is never restored on a load.
    static void seed(WorldGenRegion r){
        var pos=r.getCenter();
        if(!chunk(pos.x,pos.z)||r.getLevel().dimension()!=Level.OVERWORLD||
                !(r.getChunk(pos.x,pos.z,ChunkStatus.FEATURES,false) instanceof ProtoChunk c)||
                c instanceof ImposterProtoChunk||c.getStatus().isOrAfter(ChunkStatus.SPAWN)||c.getBelowZeroRetrogen()!=null||
                !c.getBlockState(GATE).is(SPRUCE_FENCE_GATE)||!c.getBlockState(LIGHT).is(LANTERN)||
                !c.getBlockState(PEN.below()).is(GRASS_BLOCK)||!c.getBlockState(PEN).isAir()||!c.getBlockState(PEN.above()).isAir())return;
        for(var entity:c.getEntities())if(entity.getCompound("ForgeData").contains(ANIMAL))return;
        var sheep=EntityType.SHEEP.create(r.getLevel());
        if(sheep==null)return;
        sheep.moveTo(PEN.getX()+.5,PEN.getY(),PEN.getZ()+.5,180,0);
        sheep.setColor(DyeColor.BROWN);
        sheep.setPersistenceRequired();
        sheep.getPersistentData().putUUID(ANIMAL,sheep.getUUID());
        r.addFreshEntity(sheep);
    }
    static boolean nativeSheep(Sheep s){
        var tag=s.getPersistentData();
        return tag.hasUUID(ANIMAL)&&tag.getUUID(ANIMAL).equals(s.getUUID());
    }

    static BarrelBlockEntity barrel(ServerLevel l){
        var c=l.getChunkSource().getChunkNow(CASK.getX()>>4,CASK.getZ()>>4);
        return c!=null&&c.getBlockState(CASK).is(BARREL)&&
                c.getBlockEntity(CASK,LevelChunk.EntityCreationType.CHECK) instanceof BarrelBlockEntity box&&
                box.getPersistentData().getLong(STAMP)==CASK.asLong()?box:null;
    }
    static boolean untouched(ItemStack s){
        return s.is(Items.SHEARS)&&s.getCount()==1&&!s.isDamaged()&&!s.isEnchanted()&&!s.hasCustomHoverName();
    }
    static boolean stocked(ServerLevel l){
        var box=barrel(l);
        return box!=null&&untouched(box.getItem(0))&&l.getBlockState(END).is(BIRCH_LOG)&&
                l.getBlockState(TOP).is(BIRCH_LOG)&&l.getBlockState(CASK.north()).is(BIRCH_LOG);
    }
    static boolean protects(ServerLevel l,BlockPos at){
        int u=at.getX()-PEN.getX(),v=at.getZ()-PEN.getZ();
        return (CASK.equals(at)||LIGHT.equals(at)||at.getY()==PEN.getY()&&edge(u,v))&&barrel(l)!=null;
    }

    static boolean sees(LivingEntity actor,BlockPos block){
        var from=actor.getEyePosition();
        // Look just inside the visible face. From beside a stack the near
        // log can mask the centre of the neighbouring barrel, not its lid.
        var to=Vec3.atCenterOf(block).lerp(face(block),.90);
        if(from.distanceToSqr(to)>81)return false;
        var hit=actor.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(block);
    }
    static BlockPos clue(Vec3 feet){
        if(feet.y<100||feet.y>103)return null;
        // From the table one sees the top log over the low wall. At the
        // door it is the chopping block, not the barrel behind the corner.
        if(BirchGuide.inside(feet)&&feet.z<=-567)return TOP;
        if(feet.x>=64&&feet.x<68&&feet.z>=-572&&feet.z<=-567)return CASK;
        if(feet.x>=65&&feet.x<73&&feet.z>-567&&feet.z<=-562)return feet.x>=69?STUMP:END;
        return null;
    }
    static BlockPos trace(ServerPlayer p,Wayfarer w){
        var at=clue(p.position());
        if(at==null||!stocked(p.serverLevel())||at.equals(STUMP)&&!p.serverLevel().getBlockState(STUMP).is(BIRCH_LOG)
                ||!sees(p,at)||!sees(w,at))return null;
        return at;
    }
    private static Vec3 face(BlockPos at){
        var p=Vec3.atCenterOf(at);
        if(at.equals(TOP))return p.add(.54,0,0);
        return at.equals(CASK)?p.add(-.54,0,0):p.add(0,0,.54);
    }
    // The existing guide gesture lasts four seconds. Keep the short burst
    // against the visible face only, never a HUD pin or a through-wall glow.
    static void chips(ServerPlayer p,Wayfarer w,BlockPos at,long left){
        if(left%14!=0||!at.equals(clue(p.position()))||!at.equals(trace(p,w)))return;
        var l=p.serverLevel();var v=face(at);
        l.sendParticles(p,new BlockParticleOption(ParticleTypes.BLOCK,l.getBlockState(at)),false,
                v.x,v.y,v.z,8,.06,.11,.07,.035);
    }
}
