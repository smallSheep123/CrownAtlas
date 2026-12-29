package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A few outdoor sounds tied to visible, loaded blocks. No world RNG,
 * per-frame work, sound loops, persistent emitters or server messages. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class TrailSounds {
    private static final Random random=new Random();
    private static WeakReference<ClientLevel> last=new WeakReference<>(null);
    private static int delay,waterCount,eaveCount,leafCount;
    private TrailSounds(){}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if(level==null||mc.player==null||mc.isPaused()||mc.screen!=null||
                mc.getCameraEntity()!=mc.player||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation()))return;
        if(last.get()!=level){
            last=new WeakReference<>(level);
            delay=12;
            waterCount=eaveCount=leafCount=0;
        }
        if(--delay>0)return;
        delay=10;
        var eye=mc.player.getEyePosition();
        if(!outside(level,eye))return;
        // One emitter per pass. Rotate the first heading so a stationary
        // listener does not always hear the same side of a street.
        int start=random.nextInt(8);
        for(int i=0;i<4;i++){
            Cue cue=scan(level,eye,(start+2*i)&7);
            if(cue==null)continue;
            delay=play(level,cue);
            return;
        }
    }

    private static LevelChunk loaded(ClientLevel level,int x,int z){
        return level.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);
    }
    private static boolean loaded(ClientLevel level,BlockPos p){
        return loaded(level,p.getX(),p.getZ())!=null;
    }
    private static int top(ClientLevel level,int x,int z){
        // Read the heightmap supplied by the packet, never a placeholder chunk.
        var chunk=loaded(level,x,z);
        return chunk==null?Integer.MAX_VALUE:chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z);
    }
    private static boolean open(ClientLevel level,BlockPos p){
        int roof=top(level,p.getX(),p.getZ());
        if(roof<p.getY())return true;
        if(roof==Integer.MAX_VALUE||roof-p.getY()>15)return false;
        // A canopy counts as outdoors, but a roof beneath the leaves does not.
        var test=p.mutable();
        for(int y=p.getY();y<=roof;y++){
            var state=level.getBlockState(test.setY(y));
            if(!state.isAir()&&!state.is(BlockTags.LEAVES))return false;
        }
        return true;
    }
    private static boolean outside(ClientLevel level,Vec3 eye){
        var p=BlockPos.containing(eye);
        if(!HighlandSky.KEY.equals(level.dimensionType().effectsLocation())||level.isOutsideBuildHeight(p)||
                !loaded(level,p)||!level.getFluidState(p).isEmpty())return false;
        if(open(level,p))return true;
        // Standing in an open shelter is fine. Find an unobstructed side
        // at eye height, even under the six-block half-span of a long roof.
        for(var side:Direction.Plane.HORIZONTAL){
            var edge=p.mutable();
            for(int i=0;i<6;i++){
                edge.move(side);
                if(!loaded(level,edge)||!level.getBlockState(edge).isAir())break;
                if(open(level,edge))return true;
            }
        }
        return false;
    }
    private static boolean visible(ClientLevel level,Vec3 eye,Vec3 source){
        return BlockGetter.traverseBlocks(eye,source,level,
                (world,p)->loaded(world,p)&&world.getBlockState(p).isAir()?null:Boolean.FALSE,
                world->Boolean.TRUE);
    }
    private enum Kind { WATER, EAVES, LEAVES }
    private record Cue(Kind kind,Vec3 source,BlockState foliage,double particleY){}
    private static Cue water(ClientLevel level,Vec3 eye,BlockPos at,int dx,int dz){
        // The deck can be a broad bridge five blocks above the surface.
        // Check near the walker's feet first, not just the tops of piles.
        int y=at.getY(),deck=(int)Math.floor(eye.y)-2;
        if(deck<y||deck>y+5)return null;
        var lip=at.offset(-dx,deck-y,-dz);
        if(!loaded(level,lip))return null;
        var wood=level.getBlockState(lip);
        if(!wood.is(BlockTags.PLANKS)&&!wood.is(BlockTags.LOGS)&&!wood.is(BlockTags.WOODEN_SLABS))return null;
        var point=new Vec3(at.getX()+.5,y+1.05,at.getZ()+.5);
        // Let sound carry over the pier lip, but keep droplets on the water.
        if(visible(level,eye,point))return new Cue(Kind.WATER,point,null,point.y);
        var rim=new Vec3(point.x,deck+1.05,point.z);
        return visible(level,eye,rim)?new Cue(Kind.WATER,rim,null,point.y):null;
    }
    private static Cue eave(ClientLevel level,Vec3 eye,BlockPos at,BlockState state){
        Direction up=state.getValue(HorizontalDirectionalBlock.FACING);
        if(!(state.getBlock() instanceof RoofTile)){
            // Inverted timber gutters only count when backed by a rising
            // roof course. Ignore ordinary stairs, brackets and benches.
            if(state.getValue(BlockStateProperties.HALF)!=Half.TOP)return null;
            var next=at.relative(up).above();
            if(!loaded(level,next))return null;
            var backing=level.getBlockState(next);
            if(!backing.is(BlockTags.STAIRS)&&!(backing.getBlock() instanceof RoofTile))return null;
        }
        var edge=at.relative(up.getOpposite());
        if(top(level,edge.getX(),edge.getZ())>at.getY()-3||!level.isRainingAt(edge))return null;
        int beam=level.getBlockState(at.below()).is(BlockTags.LOGS)?1:0;
        var drip=new Vec3(at.getX()+.5-.65*up.getStepX(),at.getY()-.12-beam,at.getZ()+.5-.65*up.getStepZ());
        return visible(level,eye,drip)?new Cue(Kind.EAVES,drip,null,drip.y):null;
    }
    private static final int[] DX={1,1,0,-1,-1,-1,0,1},DZ={0,1,1,1,0,-1,-1,-1};

    private static Cue scan(ClientLevel level,Vec3 eye,int heading){
        var p=BlockPos.containing(eye);
        int dx=DX[heading],dz=DZ[heading],reach=(heading&1)==0?8:6;
        for(int r=1;r<=reach;r++){
            int x=p.getX()+dx*r,z=p.getZ()+dz*r,y=top(level,x,z);
            if(y==Integer.MAX_VALUE)break;
            if(y<p.getY()-7||y>p.getY()+15)continue;
            var at=new BlockPos(x,y,z);
            var state=level.getBlockState(at);
            if(state.is(Blocks.WATER)&&state.getFluidState().isSource()){
                var wave=water(level,eye,at,dx,dz);
                if(wave!=null)return wave;
            }else if(y>p.getY()&&level.isRaining()&&(state.getBlock() instanceof RoofTile||state.is(Blocks.DARK_OAK_STAIRS))){
                var drip=eave(level,eye,at,state);
                if(drip!=null)return drip;
            }else if(state.is(BlockTags.LEAVES)&&y>p.getY()){
                // Find the visible underside, not the top of the canopy.
                var test=at.mutable();
                for(int h=p.getY()+1;h<=y;h++){
                    var leaf=level.getBlockState(test.setY(h));
                    if(leaf.isAir())continue;
                    if(leaf.is(BlockTags.LEAVES)&&h>=p.getY()+2){
                        var fall=new Vec3(x+.5,h-.16,z+.5);
                        if(visible(level,eye,fall))return new Cue(Kind.LEAVES,fall,leaf,fall.y);
                    }
                    break;
                }
            }
        }
        return null;
    }

    private static int play(ClientLevel level,Cue cue){
        var a=cue.source;
        float pitch=.89f+random.nextFloat()*.21f;
        switch(cue.kind){
            case WATER -> {
                level.playLocalSound(a.x,a.y,a.z,SoundEvents.WATER_AMBIENT,SoundSource.AMBIENT,.26f,pitch,false);
                level.addParticle(ParticleTypes.SPLASH,a.x,cue.particleY,a.z,0,.04,0);
                waterCount++;
                return 85+random.nextInt(65);
            }
            case EAVES -> {
                level.playLocalSound(a.x,a.y,a.z,SoundEvents.POINTED_DRIPSTONE_DRIP_WATER,SoundSource.WEATHER,.31f,pitch,false);
                level.addParticle(ParticleTypes.FALLING_WATER,a.x,a.y,a.z,0,0,0);
                eaveCount++;
                return 51+random.nextInt(67);
            }
            default -> {
                // The fall variant uses leaf rustles without a footstep subtitle.
                level.playLocalSound(a.x,a.y,a.z,SoundEvents.AZALEA_LEAVES_FALL,SoundSource.AMBIENT,.24f,pitch,false);
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK,cue.foliage),
                        a.x,a.y,a.z,random.nextDouble()*.08-.04,-.035,0);
                leafCount++;
                return 115+random.nextInt(110);
            }
        }
    }

    /** QA only. Pass the eye, not the feet. No emissions or RNG changes. */
    public static String sample(ClientLevel level,Vec3 eye){
        boolean outdoor=outside(level,eye),water=false,eaves=false,leaves=false;
        if(outdoor)for(int h=0;h<8;h++){
            var cue=scan(level,eye,h);
            if(cue==null)continue;
            switch(cue.kind){
                case WATER -> water=true;
                case EAVES -> eaves=true;
                case LEAVES -> leaves=true;
            }
        }
        return "outdoor="+outdoor+" water="+water+" eaves="+eaves+" leaves="+leaves;
    }
    public static String stats(){
        return "water="+waterCount+" eaves="+eaveCount+" leaves="+leafCount;
    }
}
