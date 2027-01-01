package cn.crownatlas;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.BelfrySeal.Reply;

/** The existing wayside flag, west tower and crypt of RelicStone.abbey.
 * No edits to this site or to loaded player builds. Each test reads only
 * loaded chunks, and a damaged landmark never acts as a stand-in prize. */
final class Belfry {
    private Belfry(){}
    static final BlockPos FLAG=new BlockPos(-298,87,40);
    static final BlockPos RUNG=new BlockPos(-318,84,5);
    static final BlockPos BELL=new BlockPos(-318,102,8),LIP=BELL.below();
    static final BlockPos WEST=new BlockPos(-307,78,-4),EAST=WEST.east(4);
    static final BlockPos WINDOW=new BlockPos(-305,79,-6);
    private static final String TEXT="journey.crownatlas.belfry.";
    private static final class Visit {boolean flag,tower,heard;long tap=-1;}
    private static final Map<ServerPlayer,Visit> visits=new WeakHashMap<>();

    static void register(){
        MinecraftForge.EVENT_BUS.addListener(Belfry::pass);
        MinecraftForge.EVENT_BUS.addListener(Belfry::touch);
    }
    static Component msg(String key){return Component.translatable(TEXT+key);}
    private static boolean atlas(ServerLevel l){
        return l.dimension()==Level.OVERWORLD&&l.getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static boolean is(ServerLevel l,BlockPos at,Block block){
        var c=l.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        return c!=null&&c.getBlockState(at).is(block);
    }
    static boolean tower(ServerLevel l){
        return is(l,BELL,RAW_GOLD_BLOCK)&&is(l,LIP,WAXED_CUT_COPPER_SLAB)&&is(l,BELL.above(),CHAIN)&&
                is(l,RUNG,LADDER)&&is(l,RUNG.above(15),LADDER)&&is(l,RUNG.north(),STONE_BRICKS);
    }
    static boolean crypt(ServerLevel l){
        return is(l,WEST,CHISELED_STONE_BRICKS)&&is(l,EAST,CHISELED_STONE_BRICKS)&&
                is(l,WEST.below(),ANDESITE)&&is(l,EAST.below(),ANDESITE)&&is(l,WINDOW,YELLOW_STAINED_GLASS)&&
                is(l,WINDOW.south().below(2),BOOKSHELF)&&is(l,WINDOW.south().below(),QUARTZ_SLAB);
    }
    static boolean protects(ServerLevel l,BlockPos at){
        if(at.equals(WEST)||at.equals(EAST))return atlas(l)&&crypt(l);
        if(at.getX()!=BELL.getX())return false;
        if(at.getZ()==RUNG.getZ()&&at.getY()>=83&&at.getY()<=100)return atlas(l)&&is(l,at,LADDER)&&tower(l);
        return at.getZ()==BELL.getZ()&&at.getY()>=101&&at.getY()<=103&&atlas(l)&&tower(l);
    }
    static boolean chamber(Vec3 v){
        return v.x>=-308&&v.x<-301&&v.z>=-5&&v.z<2&&v.y>=77&&v.y<79;
    }
    static boolean deck(Vec3 v){
        return v.x>=-321&&v.x<-314&&v.z>=5&&v.z<12&&v.y>=100&&v.y<101;
    }
    static boolean visible(LivingEntity p,BlockPos at){
        var eye=p.getEyePosition();
        var target=Vec3.atCenterOf(at);
        if(at.equals(LIP))target=target.add(0,-.25,0);
        if(!ChartSight.loaded((x,z)->p.level().getChunkSource().hasChunk(x,z),eye.x,eye.z,target.x,target.z))
            return false;
        // The centre of a ladder's block is empty. A ray ending
        // there stops short of the rungs on the north wall.
        if(at.equals(RUNG)){
            var shape=p.level().getBlockState(at).getShape(p.level(),at);
            if(shape.isEmpty())return false;
            target=shape.bounds().move(at).getCenter();
        }
        var ray=p.level().clip(new ClipContext(eye,target,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return ray.getType()==HitResult.Type.BLOCK&&at.equals(ray.getBlockPos());
    }
    private static boolean together(ServerPlayer p,BlockPos stone){
        var l=p.serverLevel();
        if(!(l.getEntity(Wayfarer.stableId(l,Companion.ID)) instanceof Wayfarer w)||!chamber(w.position())||
                !w.onGround()||w.busy()||p.distanceToSqr(w)>25||!p.hasLineOfSight(w)||!visible(w,stone))return false;
        var party=Companion.get(l);
        return party.present(w)&&p.getUUID().equals(party.pact().owner())&&!party.onWatch(p.getUUID());
    }
    private static boolean walker(ServerPlayer p){
        var mode=p.gameMode.getGameModeForPlayer();
        return (mode==GameType.SURVIVAL||mode==GameType.ADVENTURE)&&p.isAlive()&&!p.isPassenger()&&
                !p.isSleeping()&&!p.isRemoved()&&!p.hasDisconnected()&&p.onGround()&&!p.getAbilities().flying;
    }
    private static void pass(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||l.getGameTime()%10!=0||!atlas(l))return;
        boolean sounded=false;
        for(var p:l.players()){
            if(p.getX()<-324||p.getX()>-286||p.getZ()<-6||p.getZ()>52||!walker(p))continue;
            var v=visits.computeIfAbsent(p,k->new Visit());
            if(!v.flag&&FLAG.closerToCenterThan(p.position(),13)&&is(l,FLAG,CYAN_WOOL)&&
                    is(l,FLAG.north(),STRIPPED_SPRUCE_LOG)&&visible(p,FLAG)){
                v.flag=true;p.sendSystemMessage(msg("turn"));
            }
            if(!v.tower&&RUNG.closerToCenterThan(p.position(),10)&&tower(l)&&visible(p,RUNG)){
                v.tower=true;p.sendSystemMessage(msg("tower"));
            }
            if(l.getGameTime()%40!=0||!chamber(p.position())||!crypt(l))continue;
            int side=BelfrySeal.get(l).echo();
            if(side==0)continue;
            var stone=side<0?WEST:EAST;
            if(!visible(p,stone))continue;
            if(!sounded){
                // A physical cue at the loose headstone, not a map marker.
                sounded=true;
                l.playSound(null,stone,SoundEvents.STONE_HIT,SoundSource.BLOCKS,.75f,.54f);
            }
            l.sendParticles(p,new BlockParticleOption(ParticleTypes.BLOCK,CALCITE.defaultBlockState()),false,
                    stone.getX()+.5,stone.getY()+1.03,stone.getZ()+.64,13,.20,.05,.19,.065);
            if(!v.heard&&together(p,stone)){
                v.heard=true;p.sendSystemMessage(msg(side<0?"left":"right"));
            }
        }
    }
    private static void touch(PlayerInteractEvent.RightClickBlock event){
        var at=event.getPos();
        boolean toll=at.equals(BELL)||at.equals(LIP);
        if(!toll&&!at.equals(WEST)&&!at.equals(EAST))return;
        if(!(event.getEntity() instanceof ServerPlayer p)||event.getHand()!=InteractionHand.MAIN_HAND||
                !p.getMainHandItem().isEmpty()||!walker(p)||p.containerMenu!=p.inventoryMenu)return;
        var l=p.serverLevel();
        if(l!=event.getLevel()||!atlas(l)||!l.isPositionEntityTicking(at)||!at.closerToCenterThan(p.getEyePosition(),4.5)||
                !(toll?deck(p.position())&&tower(l):chamber(p.position())&&crypt(l))||!visible(p,at))return;
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        var visit=visits.computeIfAbsent(p,k->new Visit());long now=l.getGameTime(),last=visit.tap;visit.tap=now;
        if(last>=0&&now>=last&&now-last<6)return;
        var seal=BelfrySeal.get(l);
        var answer=toll?seal.ring(l.getSeed()):seal.press(at.equals(WEST)?-1:1,p.getUUID(),p.getPersistentData(),()->give(p));
        if(toll&&answer!=Reply.LOCKED)l.playSound(null,BELL,SoundEvents.BELL_BLOCK,SoundSource.BLOCKS,1.1f,.76f);
        if(answer==Reply.DULL)l.playSound(null,at,SoundEvents.STONE_HIT,SoundSource.BLOCKS,.65f,1.5f);
        if(answer==Reply.OPEN){
            p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
            l.playSound(null,at,SoundEvents.STONE_BREAK,SoundSource.BLOCKS,.75f,.7f);
        }
        p.sendSystemMessage(answer==Reply.LOCKED?Component.translatable("journey.crownatlas.abbey.locked"):
                msg(answer.name().toLowerCase(Locale.ROOT)));
    }
    private static boolean give(ServerPlayer p){
        var bag=p.getInventory();
        int slot=bag.getFreeSlot();
        if(slot<0)return false;
        var axe=new ItemStack(Items.IRON_AXE);
        axe.setHoverName(msg("axe"));
        axe.enchant(Enchantments.UNBREAKING,1);
        axe.getOrCreateTag().putBoolean(BelfrySeal.STAMP,true);
        bag.setItem(slot,axe);
        return true;
    }
}
