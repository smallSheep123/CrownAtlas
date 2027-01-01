package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Belfry.*;

/** Only native controls. Pick a side by the audible world event, not by
 * inspecting the seed or the lock. First try the crypt before climbing. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBelfry implements AtlasSmokeRegional {
    private static final String TEXT="journey.crownatlas.belfry.";
    private static final List<String> SHOTS=List.of("turn","priory","window","cold","climb","bell",
            "skyline","echo","solid","axe","spent","again","home").stream().map(s->"regional_belfry_"+s).toList();
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.W).line().stream()
            .takeWhile(v->v.x()>-307).toList();
    private enum Step { ROAD, TURN, PATH, SIGHT, NAVE, WINDOW, FIRST, COLD, OUT, WESTWARD, BASE, STAIR,
        CLIMB, LAND, RING, SKY, DESCEND, BACK, EASTWARD, SECOND, LISTEN, SOLID, TAKE, STOW,
        SPENT, SAVE, AGAIN, EQUIP, EXIT, HOME, DONE }
    private static volatile WeakReference<AtlasSmokeBelfry> active=new WeakReference<>(null);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.ROAD;
    private int frame,age,i,up,down;
    private boolean writing;
    private Vec3 feet;
    private double walked;
    private volatile boolean flag,ladder,claimed;
    private volatile String reply;
    private volatile int clicks,rings,pulses,selected;
    private volatile long now,pulse=-1;
    private volatile BlockPos source;
    private long sent=-1;

    AtlasSmokeBelfry(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();feet=p.position();
        var seal=BelfrySeal.get(p.serverLevel());
        check(feet.distanceToSqr(.5,84,64.5)<1&&!SurveyMap.known(p,BELL.getX(),BELL.getZ())&&
                !seal.locked()&&seal.echo()==0&&seal.claimant()==null&&p.getInventory().isEmpty(),
                "expected a clean survival opening");
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return SHOTS;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var a=active.get();
        if(a==null||!(event.getMessage().getContents() instanceof TranslatableContents words)||
                !words.getKey().startsWith(TEXT))return;
        String key=words.getKey().substring(TEXT.length());
        if(key.equals("turn"))a.flag=true;
        else if(key.equals("tower"))a.ladder=true;
        else if(a.sent>=0)a.reply=key;
    }
    @SubscribeEvent public static void sound(PlayLevelSoundEvent.AtPosition e){
        var a=active.get();
        if(a==null||!(e.getLevel() instanceof ServerLevel l)||e.getSound()==null||e.getSource()!=SoundSource.BLOCKS)return;
        var pos=BlockPos.containing(e.getPosition());
        if(e.getSound().value()==SoundEvents.BELL_BLOCK&&pos.equals(BELL)){a.rings++;return;}
        if(e.getSound().value()!=SoundEvents.STONE_HIT||Math.abs(e.getOriginalPitch()-.54f)>.001||
                !pos.equals(WEST)&&!pos.equals(EAST))return;
        if(a.source!=null&&!a.source.equals(pos))throw new AssertionError("hollow moved mid-visit");
        a.source=pos;a.pulses++;a.pulse=l.getGameTime();
    }
    private static void axe(ItemStack item){
        check(item.is(Items.IRON_AXE)&&item.getCount()==1&&!item.isDamaged()&&item.hasTag()&&
                item.getTag().getBoolean(BelfrySeal.STAMP)&&item.getHoverName().getContents() instanceof TranslatableContents t&&
                t.getKey().equals(TEXT+"axe")&&EnchantmentHelper.getItemEnchantmentLevel(Enchantments.UNBREAKING,item)==1,
                "wrong axe or inscription "+item);
    }
    static CompoundTag receipt(ServerPlayer p){
        var l=p.serverLevel();var who=p.getUUID();var seal=BelfrySeal.get(l);
        var ledger=VoyageBook.get(l);
        check(!seal.locked()&&seal.echo()==0&&who.equals(seal.claimant())&&BelfrySeal.marked(p.getPersistentData(),who)&&
                !ledger.locked()&&ledger.coins(who)==6&&p.getInventory().countItem(Items.IRON_AXE)==1,
                "lost handover or altered purse");
        axe(p.getInventory().getItem(0));return seal.save(new CompoundTag());
    }
    static void disk(CompoundTag record,CompoundTag player,UUID who){
        var seal=BelfrySeal.read(record);var bag=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(!seal.locked()&&who.equals(seal.claimant())&&BelfrySeal.marked(player.getCompound("ForgeData"),who)&&
                bag.size()==1&&bag.getCompound(0).getByte("Slot")==0&&player.getInt("SelectedItemSlot")==1,
                "saved axe and niche differ");
        axe(ItemStack.of(bag.getCompound(0)));
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var seal=BelfrySeal.get(l);var here=p.position();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&!p.isInWaterOrBubble()&&
                !p.isInWall()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getHealth()==p.getMaxHealth()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&l.getGameTime()>=now&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&!seal.locked(),"unexpected help or fall "+here);
        now=l.getGameTime();selected=p.getInventory().selected;
        var delta=here.subtract(feet);
        check(delta.horizontalDistance()<2&&Math.abs(delta.y)<1.5,"discontinuous walk "+feet+" to "+here);
        if(here.y>84.25&&here.y<99.7&&here.x<-310){
            check(p.getBlockX()==RUNG.getX()&&p.getBlockZ()==RUNG.getZ()&&p.onClimbable(),"left tower ladder "+here);
            if(delta.y>0)up++;else if(delta.y<0)down++;
        }
        walked+=delta.horizontalDistance();feet=here;
        if(step==Step.COLD){
            check(crypt(l)&&chamber(here)&&seal.echo()==0&&rings==0&&pulses==0,"early answer");
        }
        if(step==Step.RING)check(tower(l)&&deck(here),"bell reached without tower");
        if(p.getInventory().isEmpty()){
            check(!claimed&&seal.claimant()==null&&!BelfrySeal.marked(p.getPersistentData(),owner),"niche spent too early");
            return;
        }
        if(!claimed){
            check(step==Step.TAKE&&clicks==4&&rings==1&&source!=null&&pulses>0&&chamber(here)&&crypt(l)&&
                    source.closerToCenterThan(p.getEyePosition(),4.5)&&visible(p,source),"unearned axe");
            var data=receipt(p);
            check(source.equals(data.getInt("echo")==-1?WEST:EAST),"sound and catch disagree");
            claimed=true;
        }
        check(p.getInventory().countItem(Items.IRON_AXE)==1&&owner.equals(seal.claimant())&&seal.echo()==0,
                "duplicate axe or reopened niche");
    }
    private void next(Step to){age=0;sent=-1;reply=null;step=to;}
    private boolean move(Minecraft mc,double x,double z,boolean run){
        boolean there=walk.go(mc,x,z,run?.48:.28);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return there&&mc.player.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ready){
        if(!ready&&!writing)return false;
        writing=!put.test(mc,SHOTS.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private boolean focus(Minecraft mc,BlockPos at){
        return walk.face(mc,at.getX()+.5,at.getY()+.56,at.getZ()+.5);
    }
    private void press(Minecraft mc,BiPredicate<Minecraft,String> put){
        var p=mc.player;
        var at=switch(step){
            case COLD->WEST;
            case RING->BELL;
            case SOLID->source.equals(WEST)?EAST:WEST;
            default->source;
        };
        boolean aim=focus(mc,at);
        if(sent<0){
            if(age<9||!aim||!p.onGround()||!p.getMainHandItem().isEmpty()||mc.screen!=null||
                    !(mc.hitResult instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||!at.equals(hit.getBlockPos()))return;
            sent=now;clicks++;mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(reply==null||now-sent<9)return;
        String answer=switch(step){
            case COLD->"silent";case RING->"echo";case SOLID->"dull";case TAKE->"open";default->"empty";
        };
        check(answer.equals(reply)&&claimed==(clicks>=4)&&rings==(clicks>1?1:0),"unexpected answer "+reply+" at "+step);
        if(!photo(mc,put,aim))return;
        log("BELFRY_TAP n="+clicks+" key="+reply+" x="+at.getX()+" axes="+(claimed?1:0)+" bell="+rings);
        next(switch(step){
            case COLD->Step.OUT;case RING->Step.SKY;case SOLID->Step.TAKE;
            case TAKE->Step.STOW;case SPENT->Step.SAVE;default->Step.EQUIP;
        });
    }
    private boolean slot(Minecraft mc,int wanted){
        if(wanted==mc.player.getInventory().selected)return selected==wanted;
        if(age%8==1)KeyMapping.click(mc.options.keyHotbarSlots[wanted].getKey());
        return false;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atBelfry(mc,save,scratch,seed);
            if(reload.rejoin(mc))next(Step.AGAIN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        mc.options.keyDown.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%160==0)log("BELFRY_WAIT step="+step+" i="+i+" at="+p.position()+" flags="+flag+"/"+ladder+
                " reply="+reply+" source="+source+" aim="+mc.hitResult);
        check(age<(step==Step.ROAD?2900:520),"stalled "+step+" at "+p.position());
        switch(step){
            case ROAD->{
                var node=ROAD.get(i);
                if(move(mc,node.x()+.5,node.z()+.5,true)&&++i==ROAD.size())next(Step.TURN);
            }
            case TURN->{
                if(photo(mc,put,focus(mc,FLAG)&&flag&&age>12)){
                    log("BELFRY_TURN feet="+p.position());next(Step.PATH);
                }
            }
            case PATH->{if(move(mc,-304.5,21.5,false))next(Step.SIGHT);}
            case SIGHT->{if(photo(mc,put,walk.face(mc,-312.5,94,7.5)&&age>12))next(Step.NAVE);}
            case NAVE->{if(move(mc,-304.5,10.5,false))next(Step.WINDOW);}
            case WINDOW->{if(photo(mc,put,walk.face(mc,-304.5,91,-7.5)&&age>12))next(Step.FIRST);}
            case FIRST->{if(move(mc,-304.5,-1.5,false))next(Step.COLD);}
            case COLD,RING,SOLID,TAKE,SPENT,AGAIN->press(mc,put);
            case OUT->{if(move(mc,-304.5,20.5,false))next(Step.WESTWARD);}
            case WESTWARD->{if(move(mc,-317.5,20.5,false))next(Step.BASE);}
            case BASE->{if(move(mc,-317.5,10.5,false))next(Step.STAIR);}
            case STAIR->{
                if(photo(mc,put,walk.face(mc,-317.5,85.9,5.1)&&ladder&&age>12))next(Step.CLIMB);
            }
            case CLIMB->{
                if(p.getY()>=100.36)next(Step.LAND);
                else walk.go(mc,-317.5,3,.1);
            }
            case LAND->{
                if(p.getZ()<6.48)mc.options.keyDown.setDown(true);
                else if(p.onGround()&&deck(p.position())){
                    log("BELFRY_UP rungs="+up+" feet="+p.position());next(Step.RING);
                }
            }
            case SKY->{if(photo(mc,put,walk.face(mc,-304.5,92,-7.5)&&age>12))next(Step.DESCEND);}
            case DESCEND->{
                if(p.getY()<83.1&&p.onGround()){
                    log("BELFRY_DOWN rungs="+down+" feet="+p.position());next(Step.BACK);
                }
                else if(p.getY()>99.95&&p.getZ()>5.66)walk.go(mc,-317.5,3,.1);
            }
            case BACK->{if(move(mc,-317.5,20.5,false))next(Step.EASTWARD);}
            case EASTWARD->{if(move(mc,-304.5,20.5,false))next(Step.SECOND);}
            case SECOND->{if(move(mc,-304.5,-1.5,false))next(Step.LISTEN);}
            case LISTEN->{
                if(source!=null&&photo(mc,put,focus(mc,source)&&age>12&&now-pulse>=2&&now-pulse<8)){
                    log("BELFRY_ECHO x="+source.getX()+" pulses="+pulses+" feet="+p.position());next(Step.SOLID);
                }
            }
            case STOW->{if(slot(mc,1))next(Step.SPENT);}
            case EQUIP->{if(slot(mc,0))next(Step.EXIT);}
            case EXIT->{if(move(mc,-304.5,20.5,false))next(Step.HOME);}
            case HOME->{if(photo(mc,put,walk.face(mc,-317.5,103,8.5)&&age>12))next(Step.DONE);}
            case DONE->{return true;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        receipt(p);
        check(step==Step.DONE&&claimed&&flag&&ladder&&frame==SHOTS.size()&&walked>440&&walked<610&&
                up>34&&down>45&&clicks==6&&rings==1&&pulses>=1&&reload!=null&&reload.done(),
                "missing bell evidence "+walked+"m climb="+up+"/"+down+" taps="+clicks+" echoes="+pulses);
        axe(p.getMainHandItem());
        log("REGIONAL_BELFRY_OK world="+scratch+" owner="+owner+" side="+source.getX()+" walked="+walked+
                " up="+up+" down="+down+" bell=1 clicks=6 axe=1 unbreaking=1 silver=6 reload=true");
        active.clear();
    }
}
