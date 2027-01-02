package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BendJourney.*;

/** One iron sword at spawn, otherwise virgin Sandford survival. Strike the
 * same body before the ambush and after actual contact. Wait for a physical
 * counter, run back onto the road, watch the result and check it on disk. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBendAid implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeBendAid> active=new WeakReference<>(null);
    private static final List<String> SHOTS=List.of("road","neutral","clash","sword","counter","out","end","back")
            .stream().map(s->"regional_bend_aid_"+s).toList();
    private enum Step { NORTH,WEST,ROAD,LOOK,SIDE,APPROACH,BEFORE,WAIT,CLASH,STRIKE,ANSWER,LEAVE,
        STAND,END,SAVE,REJOIN,DONE }
    private static final int RAIDER=4;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line route=CoachMotion.route(134,123);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private volatile Step step=Step.NORTH;
    private final UUID[] actors=new UUID[SIZE];
    private final float[] paid=new float[SIZE];
    private int hits,bodyHits,contacts;
    private volatile UUID batch;
    private Vec3 feet;
    private boolean north,station,writing,roster;
    private double metre,walked;
    private int age,taken;
    private volatile long sent;
    private AtlasSmokeFreeMarchSave reload;
    private volatile long tick,opened=-1,joined=-1,returned=-1,out=-1,end=-1;
    private volatile int body=-1,offers,helps,retires,clicks;
    private volatile String fault;
    private volatile boolean equipped,early,again;
    private volatile float hurtHp=20;
    private Result result=Result.RUNNING;
    AtlasSmokeBendAid(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        feet=p.position();owner=p.getUUID();
    }
    @Override public List<String> frames(){return SHOTS;}
    private void prepare(ServerPlayer p,VoyageBook b){
        var l=p.serverLevel();var server=l.getServer();
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();long now=l.getGameTime();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(l)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                l.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.onGround()&&now==l.getDayTime()&&now<400&&
                p.getInventory().isEmpty()&&p.getInventory().selected==0&&p.getHealth()==20&&b.coins(owner)==6,
                "not a new, empty QA world");
        p.getInventory().setItem(0,new ItemStack(Items.IRON_SWORD));
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        log("BEND_AID_KIT world="+scratch+" owner="+owner+" at="+now+" ironSwordQA=1 wear=0 silver=6 hp=20");
        active=new WeakReference<>(this);equipped=true;
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        switch(msg.getKey()){
            case "journey.crownatlas.bend.aid"->a.offers++;
            case "journey.crownatlas.bend.help"->a.helps++;
            case "journey.crownatlas.bend.out"->a.retires++;
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        var r=BendJourney.get(p.serverLevel());int n=++a.clicks;
        if(n>2||!(e.getTarget() instanceof RoadFighter f)||f!=r.scene.body(RAIDER)||!a.batch.equals(f.run())||
                !BendAid.close(p,f)||!BendRoad.field(p.position())||p.isSprinting()||p.isPassenger()||
                !p.getMainHandItem().is(Items.IRON_SWORD)||f.gateHostile(p)||BendAid.state(p,r)!=BendAid.State.OPEN||
                (n==1?r.opened()>=0||a.step!=Step.BEFORE:r.opened()<0||r.ended()>=0||a.step!=Step.STRIKE))
            a.fault="invalid primary click "+n+" at "+p.level().getGameTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var a=active.get();
        if(a==null||e.isCanceled()||e.getAmount()<=0||e.getEntity().level().isClientSide)return;
        var source=e.getSource().getEntity();
        var victim=e.getEntity();
        if(victim instanceof ServerPlayer p&&a.owner.equals(p.getUUID())){
            if(!(source instanceof RoadFighter f)||f.gateSide()!=BendScene.RAID||!f.run().equals(a.batch)||
                    !f.gateHostile(p)||!BendAid.helped(p,BendJourney.get(p.serverLevel()))||
                    e.getSource().getDirectEntity()!=f||f.distanceTo(p)>2.4||!f.hasLineOfSight(p)||a.joined<0||a.out!=-1)
                a.fault="unauthorized injury at "+p.position()+" cause="+e.getSource();
            else{
                a.contacts++;
                log("BEND_AID_COUNTER batch="+a.batch+" at="+p.level().getGameTime()+" i="+f.slot()+
                        " health="+p.getHealth()+" damage="+e.getAmount());
            }
        }
        if(!(victim instanceof RoadFighter f)||!f.run().equals(a.batch))return;
        if(source instanceof ServerPlayer p){
            if(a.clicks!=2||a.hits!=0||!a.owner.equals(p.getUUID())||a.opened<0||f.slot()!=RAIDER||
                    e.getSource().getDirectEntity()!=p||!BendAid.close(p,f))a.fault="damage as a neutral";
            a.hits++;
        }else if(source instanceof RoadFighter u&&u.run().equals(a.batch)&&u.gateSide()!=f.gateSide()&&
                f.gateHostile(u)&&u.gateHostile(f)&&u.hasLineOfSight(f)&&u.distanceTo(f)<2.4)a.bodyHits++;
        else a.fault="wrong source on roster";
        a.paid[f.slot()]+=min(f.getHealth(),e.getAmount());
    }
    private void scene(ServerPlayer p,BendJourney r,long t){
        int count=0;
        for(int i=0;i<SIZE;i++){
            var actor=r.scene.body(i);
            check(abs(r.hp(i)+paid[i]-20)<.015,"casualty without real hit "+i+" at "+t);
            if(actor==null||!actor.isAlive())continue;
            count++;
            if(actors[i]==null)actors[i]=actor.getUUID();
            check(actors[i].equals(actor.getUUID())&&r.hp(i)==actor.getHealth()&&
                    p.serverLevel().getEntity(actors[i])==actor,"replaced body "+i);
            if(i==PACK){
                check(actor instanceof RoadMule m&&m.run().equals(batch)&&m.hasChest()&&!m.isVehicle(),"changed mule");
            }else{
                check(actor instanceof RoadFighter f&&f.run().equals(batch)&&f.slot()==i&&
                        f.gateSide()==BendScene.banner(i)&&(!f.gateHostile(p)||i>PACK&&BendAid.helped(p,r)),
                        "hostile escort "+i);
                if(i==RAIDER)body=actor.getId();
            }
        }
        if(!roster&&count==SIZE){
            roster=true;
            check(north&&station&&walked>705&&t<DEPART,"not the original road");
            log("BEND_AID_LINE batch="+batch+" at="+t+" infantry=4 mule="+actors[PACK]+" walked="+walked);
        }
        if(opened<0&&r.opened()>=0){
            check(early&&r.opened()==t&&r.ended()<0&&p.getHealth()==20&&BendAid.state(p,r)==BendAid.State.OPEN,
                    "not a neutral witness");
            opened=t;
            log("BEND_AID_CONTACT batch="+batch+" at="+t+" earlyRejected=true hp=20");
        }
        var state=BendAid.state(p,r);
        if(joined<0&&state==BendAid.State.IN){
            var fighter=(RoadFighter)r.scene.body(RAIDER);
            var profile=RoadEffort.profile(p.getPersistentData(),owner,false);
            var bar=profile==null?new CompoundTag():profile.getCompound("field");
            check(t>opened&&r.ended()<0&&hits==1&&paid[RAIDER]>0&&fighter.gateHostile(p)&&
                    RoadEngagement.current(p,VoyageBook.get(p.serverLevel()),fighter).site()==RoadEngagement.Site.BEND&&
                    bar.getInt("points")==80&&bar.getLong("seq")==1&&!profile.contains("fight"),"invalid first strike");
            joined=t;
            log("BEND_AID_IN batch="+batch+" at="+t+" i=4 lost="+paid[RAIDER]+" effort=80 seq=1");
        }
        if(returned<0&&contacts>0&&p.getHealth()<20){
            check(joined>0&&t>joined&&state==BendAid.State.IN,"unexpected injury timing");
            hurtHp=p.getHealth();returned=t;
        }
        if(out<0&&state==BendAid.State.OUT){
            check(returned>0&&!BendAid.inside(p.position())&&r.ended()<0&&
                    RoadEngagement.current(p,VoyageBook.get(p.serverLevel()),null)==null,"not a live withdrawal");
            out=t;log("BEND_AID_OUT batch="+batch+" at="+t+" hp="+p.getHealth()+" strikes="+contacts+
                    " mile="+BendRoad.mile(p.position())+" side="+BendRoad.side(p.position()));
        }
        if(end<0&&r.ended()>=0){
            check(out>0&&state==BendAid.State.OUT&&r.opened()==opened&&bodyHits>0,"unverified end");
            result=r.result();end=r.ended();
            log("BEND_AID_END batch="+batch+" at="+end+" result="+result+" blows="+bodyHits);
        }
        if(step==Step.REJOIN&&count==1+r.alive(true)+r.alive(false))again=true;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var r=BendJourney.get(l);
        if(!equipped)prepare(p,b);
        long t=l.getGameTime();var stride=feet.subtract(p.position()).horizontalDistance();
        check(fault==null&&t==l.getDayTime()&&(tick==0||t==tick+1||step==Step.REJOIN&&t>tick&&t-tick<300)&&
                owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null&&
                p.getInventory().countItem(Items.IRON_SWORD)==1&&stride<1.3&&abs(p.getY()-feet.y)<2&&
                !r.locked()&&r.start()==0&&!r.warned()&&t<PERIOD,
                "unnatural trip "+tick+" -> "+t+" "+feet+" -> "+p.position()+" "+fault);
        if(batch==null)batch=r.batch();
        check(batch.equals(r.batch())&&(contacts!=0||p.getHealth()==20),"wrong health or batch");
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)north=true;
        if(north&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        walked+=stride;feet=p.position();
        if(station&&p.getX()<11240)scene(p,r,t);
        if(clicks==1&&opened<0&&r.opened()<0&&t-sent>=8){
            check(hits==0&&BendAid.state(p,r)==BendAid.State.OPEN&&r.hp(RAIDER)==20&&
                    RoadEngagement.current(p,b,null)==null,"neutral strike did damage");
            early=true;
        }
        tick=t;
    }
    CompoundTag snapshot(BendJourney r,CompoundTag root,VoyageBook b,ItemStack item,long time,long sun){
        var profile=RoadEffort.profile(root,owner,false);
        check(!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null&&
                !r.locked()&&time==sun&&time>=end&&time<PERIOD&&batch.equals(r.batch())&&
                !r.warned()&&r.opened()==opened&&r.ended()==end&&r.result()==result&&
                item.is(Items.IRON_SWORD)&&item.getCount()==1&&item.getDamageValue()==1&&
                BendAid.state(root,owner,batch)==BendAid.State.OUT&&profile!=null&&
                RoadEffort.rank(profile)==0&&!profile.contains("fight")&&profile.getCompound("field").getLong("seq")==1,
                "lost casualties, spent choice or gear");
        var ticket=new CompoundTag();
        ticket.putUUID("batch",batch);ticket.putString("result",result.name());
        for(int i=0;i<SIZE;i++){
            check(abs(r.hp(i)+paid[i]-20)<.015,"changed casualty "+i);
            ticket.putFloat("hp"+i,r.hp(i));
        }
        return ticket;
    }
    CompoundTag disk(BendJourney r,CompoundTag player,VoyageBook b,CompoundTag world){
        var list=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(list.size()==1&&player.getFloat("Health")>0,"changed inventory on disk");
        return snapshot(r,player.getCompound("ForgeData"),b,ItemStack.of(list.getCompound(0)),
                world.getLong("Time"),world.getLong("DayTime"));
    }
    private void next(Step s){step=s;age=0;}
    private boolean go(Minecraft mc,double x,double z,double d,boolean sprint){
        boolean done=walk.go(mc,x,z,d);
        var p=mc.player;
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(sprint);
            mc.options.keyJump.setDown(p.onGround()&&p.horizontalCollision);
        }
        return done&&p.onGround();
    }
    private boolean follow(Minecraft mc){
        var p=mc.player;
        double end=route.length()-1819.8;
        var q=route.at(134,metre);
        while(metre<end&&hypot(q.x()-p.getX(),q.z()-p.getZ())<4.7){
            metre=min(end,metre+.5);q=route.at(134,metre);
        }
        return go(mc,q.x(),q.z(),.44,true)&&metre==end;
    }
    private boolean stepTo(Minecraft mc,double mile,double side){
        var v=BendRoad.point(mile,side);
        return go(mc,v.x,v.z,.30,false);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,SHOTS.get(taken));if(!writing)taken++;return !writing;
    }
    private RoadFighter foe(Minecraft mc){
        return mc.level.getEntity(body) instanceof RoadFighter f&&f.isAlive()&&f.getUUID().equals(actors[RAIDER])?f:null;
    }
    private boolean face(Minecraft mc,RoadFighter f){
        return f!=null&&walk.face(mc,f.getX(),f.getEyeY()-.22,f.getZ())&&mc.player.hasLineOfSight(f);
    }
    private boolean look(Minecraft mc){
        var at=BendRoad.point(1812,7);
        return walk.face(mc,at.x,at.y+1.2,at.z);
    }
    private void approach(Minecraft mc,RoadFighter f,double range){
        var p=mc.player;
        if(p.distanceTo(f)>range)go(mc,f.getX(),f.getZ(),range-.4,false);
    }
    private void strike(Minecraft mc,RoadFighter f,boolean early){
        if(f==null||clicks>=(early?1:2)||sent>0&&tick-sent<25)return;
        var p=mc.player;
        boolean aim=face(mc,f);
        approach(mc,f,2.58);
        if(age<4||!aim||!p.onGround()||p.isSprinting()||p.distanceTo(f)>2.8||
                p.getAttackStrengthScale(.5f)<.97||!BendRoad.field(p.position())||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=f)return;
        check(p.getMainHandItem().is(Items.IRON_SWORD)&&!f.visibleEnemy(),"unexpected weapon or enemy");
        sent=tick;
        mc.gameMode.attack(p,f);p.swing(InteractionHand.MAIN_HAND);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc))next(Step.REJOIN);
            return false;
        }
        var p=mc.player;
        if(!equipped||p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);
        if(++age%250==0)log("BEND_AID_WALK step="+step+" at="+tick+" feet="+p.position()+
                " hp="+p.getHealth()+" foe="+body+" clicks="+clicks+" news="+offers+"/"+helps+"/"+retires+" out="+out);
        check(fault==null&&mc.screen==null&&age<2900&&tick<PERIOD-80,
                "stuck "+step+" t="+tick+" feet="+p.position()+" "+fault);
        var f=foe(mc);
        switch(step){
            case NORTH->{
                if(!p.getMainHandItem().is(Items.IRON_SWORD)){
                    if(age%10==1)KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                }else if(go(mc,11721.5,7996.5,.31,true))next(Step.WEST);
            }
            case WEST->{if(go(mc,11601.5,7996.5,.31,true))next(Step.ROAD);}
            case ROAD->{if(follow(mc))next(Step.LOOK);}
            case LOOK->{if(photo(mc,shot,face(mc,f)&&age>6))next(Step.SIDE);}
            case SIDE->{if(stepTo(mc,1819.8,10.1))next(Step.APPROACH);}
            case APPROACH->{if(stepTo(mc,1815.7,10.1))next(Step.BEFORE);}
            case BEFORE->{
                strike(mc,f,true);
                if(photo(mc,shot,early&&RoadPulse.meter()<0&&face(mc,f)))next(Step.WAIT);
            }
            case WAIT->{if(face(mc,f)&&opened>0)next(Step.CLASH);}
            case CLASH->{if(photo(mc,shot,face(mc,f)&&offers==1&&tick-opened>=5))next(Step.STRIKE);}
            case STRIKE->{
                strike(mc,f,false);
                if(photo(mc,shot,joined>0&&helps==1&&RoadPulse.meter()>=0&&face(mc,f)))next(Step.ANSWER);
            }
            case ANSWER->{
                if(f!=null&&returned<0){face(mc,f);approach(mc,f,1.74);}
                if(photo(mc,shot,returned>0&&p.getHealth()<20))next(Step.LEAVE);
            }
            case LEAVE->{if(stepTo(mc,1832,0))next(Step.STAND);}
            case STAND->{if(photo(mc,shot,out>0&&retires==1&&RoadPulse.meter()<0&&look(mc)))next(Step.END);}
            case END->{if(photo(mc,shot,end>0&&look(mc)))next(Step.SAVE);}
            case SAVE->{
                if(age>8&&p.onGround())reload=AtlasSmokeFreeMarchSave.bendAid(mc,save,scratch,seed,this);
            }
            case REJOIN->{if(photo(mc,shot,again&&age>10&&RoadPulse.meter()<0&&look(mc)))next(Step.DONE);}
            case DONE->{return age>6;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var l=p.serverLevel();
        snapshot(BendJourney.get(l),p.getPersistentData(),VoyageBook.get(l),p.getMainHandItem(),l.getGameTime(),l.getDayTime());
        check(step==Step.DONE&&reload.done()&&again&&roster&&early&&taken==SHOTS.size()&&clicks==2&&
                hits==1&&contacts>0&&hurtHp>0&&hurtHp<20&&helps==1&&retires==1&&offers==1&&
                opened<joined&&joined<returned&&returned<out&&out<end&&walked>820&&fault==null,"incomplete assistance "+fault);
        log("REGIONAL_BEND_AID_OK batch="+batch+" result="+result+" liveHits=1 replies="+contacts+
                " wounded="+hurtHp+" detached=true rejoined=true silver=6 wear=1 walked="+walked+" clock=natural");
    }
}
