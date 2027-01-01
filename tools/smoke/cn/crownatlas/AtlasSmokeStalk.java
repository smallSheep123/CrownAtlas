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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandStalk.*;
import static java.lang.Math.*;

/** Continues the unmodified three rack clicks. No spawned sheep, forced
 * drops, animal control, arrows issued, accuracy change, clock or warps. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeStalk implements AtlasSmokeRegional {
    static final String PREFIX="regional_abbey_stalk_";
    private static final String[] NAMES={"window","wind","ridge","inspect","bow","sign","flock","rush","trail","quiet","draw","wool","spared"};
    @Override public List<String> frames(){return java.util.Arrays.stream(NAMES).map(s->PREFIX+s).toList();}
    record Handoff(UUID owner,UUID hunted,UUID spared,int shots,int arrows,int meat){}
    private volatile Handoff handoff;
    Handoff handoff(){return handoff;}
    private enum Step { MOVE,SIGN,SEEK,RUN,SPOOR,SNEAK,DRAW,WAIT,LOOT,TAKE,SAVE,AGAIN }
    private volatile Step step=Step.MOVE;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeFreeMarchSave reload;
    private int age,shot=5;
    private boolean writing;
    private Sheep first,second,chosen,safe;
    private volatile int firstID=-1,secondID=-1,chosenID=-1,safeID=-1;
    private volatile Vec3 print,fall;
    private volatile boolean fled,sneaked,collected;
    private int shots,charged,launched;
    private static volatile WeakReference<AtlasSmokeStalk> active=new WeakReference<>(null);
    private record Missile(UUID id,long tick,Step phase,double speed,boolean crit){}
    private Missile missile;
    private record Sprint(Vec3 at,Vec3 threat,long start){
        boolean clear(Sheep sheep){
            var pos=sheep.position();
            return pos.subtract(at).horizontalDistance()>=2&&pos.distanceTo(threat)>at.distanceTo(threat)+1;
        }
    }
    private Sprint a,b;
    private volatile boolean following,backUp;
    private Vec3 runup;
    private Vec3 feet;
    private double walked;
    AtlasSmokeStalk(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        active=new WeakReference<>(this);
    }
    // At hunting distances the arrow can already have struck the sheep by
    // the next server sample. Record the launch itself, not a later scan.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(EntityJoinLevelEvent e){
        var test=active.get();
        if(test==null||e.loadedFromDisk()||!(e.getEntity() instanceof Arrow arrow)||
                !(arrow.getOwner() instanceof ServerPlayer shooter)||!test.owner.equals(shooter.getUUID())||
                e.getLevel()!=shooter.serverLevel())return;
        test.launched++;
        test.missile=new Missile(arrow.getUUID(),shooter.serverLevel().getGameTime(),test.step,
                arrow.getDeltaMovement().length(),arrow.isCritArrow());
        log("STALK_RELEASE n="+test.launched+" id="+arrow.getUUID()+" charged="+test.charged+" step="+test.step+
                " speed="+test.missile.speed+" critical="+test.missile.crit);
    }
    private static List<Sheep> animals(ServerPlayer p){
        return p.serverLevel().getEntitiesOfClass(Sheep.class,new AABB(ORIGIN).inflate(48),
                s->nativeSheep(s)&&s.isAlive());
    }
    private static boolean original(Sheep s){
        return nativeSheep(s)&&s.getColor()==DyeColor.BROWN&&!s.isBaby()&&!s.isSheared()&&
                s.isPersistenceRequired()&&!s.isInvulnerable()&&!s.isNoAi()&&s.getHealth()==s.getMaxHealth();
    }
    private void find(ServerPlayer p){
        if(first!=null||p.tickCount%6!=0||!p.serverLevel().isPositionEntityTicking(ORIGIN))return;
        var herd=animals(p);
        if(herd.size()!=2)return;
        first=herd.get(0);second=herd.get(1);
        check(original(first)&&original(second)&&!first.getUUID().equals(second.getUUID())&&
                p.distanceToSqr(first)>27*27&&p.distanceToSqr(second)>27*27,"herd not present before approach");
        firstID=first.getId();secondID=second.getId();
        log("STALK_FLOCK first="+first.getUUID()+" second="+second.getUUID()+" a="+first.position()+
                " b="+second.position()+" near="+min(first.distanceTo(p),second.distanceTo(p)));
    }
    private static boolean bow(ItemStack bow,int used){
        return bow.is(Items.BOW)&&bow.getCount()==1&&bow.hasCustomHoverName()&&
                bow.getHoverName().getContents() instanceof TranslatableContents name&&
                name.getKey().equals("journey.crownatlas.abbey.bow")&&bow.getMaxDamage()-bow.getDamageValue()==64-used;
    }
    private static Sprint observe(ServerPlayer p,Sheep s,Sprint run){
        long t=p.serverLevel().getGameTime();
        if(!alert(s))return null;
        if(run!=null)return t-run.start<=70?run:null;
        return p.isSprinting()&&s.distanceToSqr(p)>9*9&&original(s)?new Sprint(s.position(),p.position(),t):null;
    }
    private void chase(ServerPlayer p){
        if(first==null||second==null)return;
        if(chosen==null){
            if(step!=Step.RUN||backUp)return;
            a=observe(p,first,a);b=observe(p,second,b);
            boolean one=a!=null&&a.clear(first),two=b!=null&&b.clear(second);
            if(!one&&!two){
                if(following&&a==null&&b==null)backUp=true;
                following=a!=null||b!=null;
                return;
            }
            var burst=one?a:b;
            chosen=one?first:second;safe=one?second:first;print=burst.at;chosenID=chosen.getId();
            log("STALK_ALERT sprint=true animal="+chosen.getUUID()+" at="+print+" distance="+burst.at.distanceTo(burst.threat));
            log("STALK_RUN alive="+chosen.isAlive()+" end="+chosen.position()+" ticks="+(p.serverLevel().getGameTime()-burst.start)+
                    " gained="+(chosen.position().distanceTo(burst.threat)-burst.at.distanceTo(burst.threat)));
            fled=true;
        }
        if(!sneaked&&step==Step.SNEAK&&fled&&p.isShiftKeyDown()&&chosen.distanceToSqr(p)<9.5*9.5&&
                chosen.distanceToSqr(p)>2.5*2.5&&p.hasLineOfSight(chosen)&&!alert(chosen)&&original(chosen)){
            log("STALK_QUIET crouch=true seen=true distance="+chosen.distanceTo(p)+" feet="+p.position());
            sneaked=true;
        }
        check(safe.isAlive()&&original(safe),"other sheep harmed");
        if(fall==null&&chosen.isDeadOrDying()){
            var src=chosen.getLastDamageSource();
            check(sneaked&&shots>0&&src!=null&&src.getEntity()==p&&src.getDirectEntity() instanceof Arrow arrow&&
                    arrow.getOwner()==p&&missile!=null&&arrow.getUUID().equals(missile.id),"not our hunting arrow");
            fall=chosen.position();
            log("STALK_KILL arrow=true shots="+shots+" animal="+chosen.getUUID()+" at="+fall);
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var bag=p.getInventory();var b=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&
                !p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.isPassenger()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&SandFront.get(l).allegiance(owner)==0&&
                BowLesson.progress(p.getPersistentData(),owner)==0,"unexpected help, lesson or pledge");
        if(feet!=null){
            double advance=p.position().subtract(feet).horizontalDistance();
            check(advance<1.65&&abs(feet.y-p.getY())<1.65,"unexpected jump "+feet+" to "+p.position());
            walked+=advance;
        }
        feet=p.position();
        if(step==Step.AGAIN)return;
        var bow=bag.getItem(0);
        if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))charged++;
        if(!bow(bow,shots)){
            check(sneaked&&charged>=18&&step==Step.WAIT&&bow(bow,shots+1)&&launched==shots+1&&
                    missile!=null&&missile.phase==Step.WAIT&&missile.crit&&missile.speed>2.5&&
                    l.getGameTime()>=missile.tick&&l.getGameTime()-missile.tick<=2,
                    "unobserved bow use "+shots+" charged="+charged+" step="+step+" launch="+missile+
                    " wear="+bow.getDamageValue()+" at="+l.getGameTime());
            shots++;charged=0;
        }
        check(bag.countItem(Items.ARROW)>=12-shots&&bag.countItem(Items.ARROW)<=12&&bag.countItem(Items.BOW)==1,
                "unexpected equipment count");
        find(p);chase(p);
        int wool=bag.countItem(Items.BROWN_WOOL),meat=bag.countItem(Items.MUTTON);
        check(wool<=1&&meat<=2&&(fall!=null||wool==0&&meat==0),"duplicate or premature carcass");
        if(!collected&&wool==1&&meat>0){
            check(feet.distanceToSqr(fall)<7*7,"loot received away from the kill");
            log("STALK_LOOT wool=1 meat="+meat+" silver=6 feet="+feet);
            collected=true;
        }
    }
    CompoundTag inventory(ServerPlayer p,boolean back){
        var l=p.serverLevel();var row=AbbeyClaim.get(l);
        var bag=p.getInventory();var herd=animals(p);
        UUID hunted=back?handoff.hunted():chosen.getUUID(),spared=back?handoff.spared():safe.getUUID();
        check(collected&&herd.size()==1&&original(herd.get(0))&&herd.get(0).getUUID().equals(spared)&&
                !hunted.equals(spared)&&l.getEntity(hunted)==null&&
                bag.countItem(Items.BROWN_WOOL)==1&&bow(bag.getItem(0),shots)&&bag.countItem(Items.BOW)==1&&
                bag.countItem(Items.MUTTON)>=1&&bag.countItem(Items.MUTTON)<=2&&bag.countItem(Items.ARROW)>=12-shots&&
                bag.countItem(Items.ARROW)<12&&VoyageBook.get(l).coins(owner)==6&&owner.equals(row.owner())&&
                BowLesson.progress(p.getPersistentData(),owner)==0,"lost survivor, receipt or loot");
        var record=new Handoff(owner,hunted,spared,shots,bag.countItem(Items.ARROW),bag.countItem(Items.MUTTON));
        if(!back){
            handoff=record;
            active.clear();
            first=second=chosen=safe=null; // no old server level retained through the animals
        }
        else{
            check(record.equals(handoff),"hunt changed on login");
            safeID=herd.get(0).getId();
        }
        return row.save(new CompoundTag());
    }
    void disk(CompoundTag player,CompoundTag row){
        int arrows=0,meat=0,wool=0,bows=0;
        for(var tag:player.getList("Inventory",Tag.TAG_COMPOUND)){
            var item=ItemStack.of((CompoundTag)tag);
            if(item.is(Items.ARROW))arrows+=item.getCount();
            else if(item.is(Items.MUTTON))meat+=item.getCount();
            else if(item.is(Items.BROWN_WOOL))wool+=item.getCount();
            else if(bow(item,shots))bows++;
            else throw new IllegalStateException("foreign item "+item);
        }
        check(arrows==handoff.arrows()&&meat==handoff.meat()&&wool==1&&bows==1&&
                owner.equals(AbbeyClaim.read(row).owner())&&BowLesson.progress(player.getCompound("ForgeData"),owner)==0,
                "stalking inventory mismatch");
        log("STALK_DISK world="+scratch+" owner="+owner+" wool=1 meat="+meat+" arrows="+arrows);
    }
    @Override public void verify(ServerPlayer p){
        check(fled&&sneaked&&collected&&reload.done()&&shot==NAMES.length&&walked>35&&p.onGround(),"unfinished hunt");
        inventory(p,true);
        log("REGIONAL_STALK_OK hunted="+handoff.hunted()+" spared="+handoff.spared()+" shots="+shots+
                " arrows="+handoff.arrows()+" wool=1 meat="+handoff.meat()+" silver=6 reload=true practice=0 neutral=true fixture=false walked="+walked);
    }

    private void next(Step s){step=s;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,PREFIX+NAMES[shot]);
        if(!writing)shot++;
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z,double radius){
        boolean stop=walk.go(mc,x,z,radius);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&(mc.player.horizontalCollision||
                mc.player.isShiftKeyDown()&&age%22==0&&mc.player.getDeltaMovement().horizontalDistance()<.004))
            mc.options.keyJump.setDown(true);
        return stop&&mc.player.onGround();
    }
    private Sheep target(Minecraft mc){
        var l=mc.level;var p=mc.player;
        if(chosenID>=0)return l.getEntity(chosenID) instanceof Sheep s?s:null;
        if(!(l.getEntity(firstID) instanceof Sheep a)||!(l.getEntity(secondID) instanceof Sheep b))return null;
        return p.distanceToSqr(a)<p.distanceToSqr(b)?a:b;
    }
    private boolean aim(Minecraft mc,Sheep s,boolean fire){
        double d=s.distanceTo(mc.player),t=d/3;
        return walk.face(mc,s.getX()+(fire?t*(s.getX()-s.xo):0),
                s.getY()+.70+(fire?.1+.025*t*(t-1):0),s.getZ()+(fire?t*(s.getZ()-s.zo):0));
    }
    private boolean fresh(Minecraft mc){
        try{
            var type=net.minecraft.client.gui.Gui.class;
            var msg=type.getDeclaredField("overlayMessageString");var time=type.getDeclaredField("overlayMessageTime");
            return msg.trySetAccessible()&&time.trySetAccessible()&&time.getInt(mc.gui)>0&&
                    msg.get(mc.gui) instanceof net.minecraft.network.chat.Component c&&
                    c.getContents() instanceof TranslatableContents t&&t.getKey().equals("journey.crownatlas.stalk.fresh");
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("stalk overlay",ex);}
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.AGAIN);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        mc.options.keySprint.setDown(false);
        walk.stop(mc);
        var target=target(mc);
        if(++age%120==0)log("STALK_WAIT step="+step+" feet="+p.position()+" target="+
                (target==null?"missing":target.position()+" hp="+target.getHealth())+" print="+print+" shot="+shot+" tick="+age);
        check(age<820,"stuck in "+step+" at "+p.position());
        switch(step){
            case MOVE->{if(go(mc,11584.5,8305.5,.27))next(Step.SIGN);}
            case SIGN->{
                boolean face=walk.face(mc,SIGN.getX()+.5,SIGN.getY()+.5,SIGN.getZ()+.5);
                if(photo(mc,write,face&&age>16&&target!=null&&
                        mc.level.getBlockState(SIGN).is(net.minecraft.world.level.block.Blocks.SPRUCE_WALL_SIGN)))next(Step.SEEK);
            }
            case SEEK->{
                if(target==null)break;
                double d=p.distanceTo(target);
                if(!writing&&(d>25||!p.hasLineOfSight(target))){
                    check(d>14,"blind rush in the hollow");
                    go(mc,target.getX(),target.getZ(),13);break;
                }
                if(photo(mc,write,aim(mc,target,false)&&p.onGround())){
                    runup=p.position();next(Step.RUN);
                }
            }
            case RUN->{
                if(target==null)break;
                if(backUp){
                    if(go(mc,runup.x,runup.z,.6))backUp=false;
                    break;
                }
                if(!fled&&!following){
                    if(p.distanceTo(target)<11){backUp=true;break;}
                    mc.options.keySprint.setDown(true);
                    go(mc,target.getX(),target.getZ(),5);break;
                }
                if(photo(mc,write,aim(mc,target,false)&&fled))next(Step.SPOOR);
            }
            case SPOOR->{
                if(!writing&&!go(mc,print.x,print.z,2.35))break;
                mc.options.keyShift.setDown(true);
                boolean facing=walk.face(mc,print.x,print.y+.03,print.z);
                if(photo(mc,write,facing&&p.isShiftKeyDown()&&fresh(mc))){
                    log("STALK_TRACK fresh=true feet="+p.position());
                    next(Step.SNEAK);
                }
            }
            case SNEAK->{
                if(target==null)break;
                mc.options.keyShift.setDown(true);
                if(p.getInventory().selected!=0){
                    if(age%8==1)KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                    break;
                }
                if(!writing&&(p.distanceTo(target)>8||!p.hasLineOfSight(target))){
                    go(mc,target.getX(),target.getZ(),3.5);break;
                }
                boolean ready=aim(mc,target,false)&&p.isShiftKeyDown()&&sneaked&&p.onGround();
                if(shot==9?photo(mc,write,ready):ready)next(Step.DRAW);
            }
            case DRAW->{
                mc.options.keyShift.setDown(true);
                if(target==null)break;
                boolean face=aim(mc,target,true);
                if((!face||!p.onGround())&&!p.isUsingItem())break;
                mc.options.keyUse.setDown(true);
                if(!p.isUsingItem()||p.getTicksUsingItem()<23||!face||!p.hasLineOfSight(target))break;
                if(!writing&&p.getTicksUsingItem()<60&&target.position().distanceToSqr(target.xo,target.yo,target.zo)>.006)break;
                if(shot==10&&!photo(mc,write,true))break;
                next(Step.WAIT);mc.options.keyUse.setDown(false);
            }
            case WAIT->{
                mc.options.keyShift.setDown(true);mc.options.keyUse.setDown(false);
                if(target!=null)aim(mc,target,false);
                if(fall!=null&&age>27)next(Step.LOOT);
                else if(age>57){check(shots<8,"hunt unresolved");next(Step.SNEAK);}
            }
            case LOOT->{
                if(collected){next(Step.TAKE);break;}
                var drops=mc.level.getEntitiesOfClass(ItemEntity.class,new AABB(BlockPos.containing(fall)).inflate(6),
                        e->e.getItem().is(Items.BROWN_WOOL)||e.getItem().is(Items.MUTTON));
                var point=drops.isEmpty()?fall:drops.get(0).position();
                go(mc,point.x,point.z,.42);
            }
            case TAKE->{
                if(age<10||!p.onGround())break;
                if(mc.screen==null){KeyMapping.click(mc.options.keyInventory.getKey());break;}
                if(!photo(mc,write,mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen&&
                        p.getInventory().countItem(Items.BROWN_WOOL)==1&&p.getInventory().countItem(Items.MUTTON)>0))break;
                mc.screen.onClose();
                reload=AtlasSmokeFreeMarchSave.hunting(mc,save,scratch,seed,this);next(Step.SAVE);
            }
            case AGAIN->{
                if(!(mc.level.getEntity(safeID) instanceof Sheep survivor))break;
                if(!writing&&p.distanceTo(survivor)>17){go(mc,survivor.getX(),survivor.getZ(),16);break;}
                mc.options.keyShift.setDown(true);
                if(!writing&&!p.hasLineOfSight(survivor)){go(mc,survivor.getX(),survivor.getZ(),4);break;}
                if(photo(mc,write,aim(mc,survivor,false)&&p.onGround()&&age>18)){
                    mc.options.keyShift.setDown(false);return true;
                }
            }
        }
        return false;
    }
}
