package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** Walk to the fork as a civilian. Check all three ordinary watches before
 * the field formation enters, then use the uninterrupted live battle clock. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFrontField implements AtlasSmokeRegional {
    private enum Step { WALK,FORK,CHANGE,APPROACH,FORM,WAIT,CLASH,RETIRE,CLEAR,SAVE,RETURN,ARCH,POST,PANEL,DONE }
    private static final int[] WATCH={0,1,3,5};
    private static final int[] FIELD={0,1,3,5,6,7,8,9,10,11,12,13};
    private static volatile AtlasSmokeFrontField active;
    private final AtlasSmokeFront first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID player;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final Vec3 arch=Vec3.atBottomCenterOf(ReedGate.center().north(5));
    private final HashSet<UUID> seen=new HashSet<>();
    private final RoadFighter[] guards=new RoadFighter[14];
    private final Vec3[] entry=new Vec3[14],last=new Vec3[14],exit=new Vec3[14];
    private final float[] health=new float[14],loss=new float[14];
    private final ArrayList<Blow> hits=new ArrayList<>();
    private record Blow(RoadFighter victim,RoadFighter source,float hp,float amount){}
    private volatile Step step=Step.WALK;
    private volatile Phase phase=Phase.PEACE;
    private volatile int wave,formed,leaving,damaged,struck,winner,notice,start,announced,awards;
    private volatile boolean deployed,restored;
    private volatile long elapsed,retired;
    private volatile AtlasSmokeFreeMarchSave reload;
    private ServerLevel level;
    private UUID batch;
    private Vec3 feet;
    private long opening,expected,battle,closed,previous;
    private double metres;
    private int age,blows,posts,visible;
    private boolean writing,shortened;
    private CompoundTag settled;

    AtlasSmokeFrontField(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        player=p.getUUID();level=p.serverLevel();feet=p.position();
        first=new AtlasSmokeFront(p,false);
    }
    @Override public List<String> frames(){
        return List.of("regional_front_flag","regional_field_watch","regional_field_enter",
                "regional_field_ranks","regional_field_clash","regional_field_retire",
                "regional_field_return","regional_field_post");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var test=active;
        if(test==null||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        switch(msg.getKey()){
            case "journey.crownatlas.front.won","journey.crownatlas.front.call.order"->test.awards++;
            case "journey.crownatlas.front.field.notice"->test.notice++;
            case "journey.crownatlas.front.field.start"->test.start++;
            case "journey.crownatlas.front.result"->{
                if(test.wave==4&&msg.getArgs().length==1&&msg.getArgs()[0] instanceof Component who)
                    for(int side=1;side<=2;side++)if(who.getString().equals(ReedGateDesk.name(side).getString()))
                        test.announced=side;
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var t=active;
        if(t==null||t.wave!=4||t.level!=e.getEntity().level()||e.getAmount()<=0||
                !(e.getEntity() instanceof RoadFighter f)||f.gateSide()==0||!f.run().equals(t.batch))return;
        var source=e.getSource().getEntity();
        t.hits.add(new Blow(f,source instanceof RoadFighter a?a:null,f.getHealth(),e.getAmount()));
    }
    private void blows(long now){
        for(var hit:hits){
            var a=hit.source();var b=hit.victim();
            float amount=Math.min(hit.amount(),hit.hp()-b.getHealth());
            if(amount<=0)continue;
            check(a!=null&&a.gateSide()+b.gateSide()==3&&guards[a.slot()]==a&&guards[b.slot()]==b&&
                    a.run().equals(batch)&&b.run().equals(batch),"foreign damage at the field "+hit);
            loss[b.slot()]+=amount;
            if(ReedField.reserve(a.slot()))struck|=a.gateSide();
            if(ReedField.reserve(b.slot()))damaged|=b.gateSide();
            log("FIELD_HIT batch="+batch+" n="+(++blows)+" at="+now+" from="+a.slot()+" to="+b.slot()+
                    " loss="+amount+" hp="+b.getHealth());
        }
        hits.clear();
    }
    private void advance(ServerPlayer p,ReedFront f,long now){
        var server=level.getServer();
        var home=save.getParent().getParent();
        long left=f.remaining(now);
        boolean ordinary=wave<4;
        check(Boolean.getBoolean("atlas.smoke")&&scratch.startsWith("AtlasQA-")&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.resolve("saves").resolve(scratch).equals(save)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                server.isSingleplayerOwner(p.getGameProfile())&&RoadCamp.single(level)&&p.onGround()&&
                Math.abs(p.getX()-1109.5)<1&&Math.abs(p.getZ()-(ordinary?41.5:58.5))<1&&
                f.phase()==Phase.STANDOFF&&batch.equals(f.batch())&&f.nextField()==4-wave&&
                f.field()!=ordinary&&left>100&&left<=ReedFront.MUSTER&&!shortened&&
                (ordinary?step==Step.CHANGE:step==Step.WAIT&&formed==3&&elapsed>=120),
                "not an isolated, waiting civilian at the gate");
        // Each ordinary campaign uses its own observed remaining time. At
        // the fourth posting leave one hundred natural ticks before combat.
        long until=now+left+(ordinary?ReedFront.BATTLE+ReedFront.REST-1:-100);
        if(ordinary)expected=until+1;else shortened=true;
        server.getWorldData().overworldData().setGameTime(until);
        check(level.getGameTime()==until,"field QA clock");
        log("FIELD_CLOCK localQA=true world="+scratch+" wave="+wave+" batch="+batch+" at="+now+
                " skipped="+(until-now)+" until="+until);
    }
    private void open(ReedFront f,long now){
        check(f.phase()==Phase.STANDOFF&&(wave==0||wave<4&&step==Step.CHANGE&&now==expected)&&
                seen.add(f.batch()),"repeated or late posting");
        deployed=false;elapsed=0;batch=f.batch();wave++;
        opening=now+f.remaining(now)-ReedFront.MUSTER;
        check(wave==1||opening==now,"new watch already in progress");
        Arrays.fill(guards,null);
        Arrays.fill(last,null);
        Arrays.fill(health,20);
        phase=Phase.STANDOFF;
    }
    private void lineup(ServerPlayer p,ReedFront f,long now){
        int[] slots=wave==4?FIELD:WATCH;
        int count=slots.length/2;
        check(f.red()==count&&f.bay()==count&&f.hp(2)==0&&f.hp(4)==0&&
                f.nextField()==4-wave&&f.field()==(wave==4),"wrong campaign size "+wave);
        if(!ReedGate.active(level)){
            check(!deployed&&now-opening<ReedFront.MUSTER-100,"failed to muster");
            return;
        }
        int lit=0;
        for(int i:slots){
            var a=(RoadFighter)level.getEntity(RoadFighter.id(level,batch,i));
            check(a!=null&&a.isAlive()&&a.run().equals(batch)&&a.slot()==i&&a.owner().equals(player)&&
                    a.getHealth()==20&&f.hp(i)==20&&a.gateSide()==ReedFront.formationSide(i)&&
                    a.gear()==(ReedField.mail(i)?1:0)&&!a.gateHostile(p),"wrong standing fighter "+i);
            if(!deployed){guards[i]=a;entry[i]=a.position();}
            check(guards[i]==a,"replaced a standing fighter "+i);
            track(a);
            if(p.hasLineOfSight(a))lit|=a.gateSide();
            if(ReedField.reserve(i)&&Math.abs(entry[i].z-arch.z)-Math.abs(a.getZ()-arch.z)>=2&&
                    a.position().subtract(ReedGate.muster(i,f.owner())).horizontalDistance()<1.5)formed|=a.gateSide();
        }
        if(lit==3&&ReedGate.inside(p.position()))visible++;
        if(!deployed||now%10==0)roster(slots.length);
        if(!deployed){
            log("FIELD_OPEN wave="+wave+" batch="+batch+" at="+now+" next="+f.nextField()+
                    " red="+count+" bay="+count+" foot="+slots.length);
            deployed=true;
        }
        elapsed=now-opening;
        if(wave<4&&step==Step.CHANGE&&elapsed>=30)advance(p,f,now);
        if(wave==4&&!shortened&&step==Step.WAIT&&elapsed>=120&&visible>4&&p.onGround()&&f.remaining(now)>110)
            advance(p,f,now);
    }
    private void roster(int expectedSize){
        int rows=0;
        for(var a:level.getEntitiesOfClass(RoadFighter.class,new AABB(arch,arch).inflate(32),
                a->a.isAlive()&&a.gateSide()!=0)){
            check(a.run().equals(batch)&&guards[a.slot()]==a,"ghost or stale watch "+a.getUUID());
            rows++;
        }
        check(rows==expectedSize,"duplicate or missing watch "+rows+"/"+expectedSize);
    }
    private void track(RoadFighter a){
        int i=a.slot();
        if(last[i]!=null)check(a.position().subtract(last[i]).horizontalDistance()<2,"skipped field step "+i);
        last[i]=a.position();
    }
    private void battle(ServerPlayer p,ReedFront f,long now){
        check(wave==4&&deployed&&formed==3&&visible>4&&f.field()&&step!=Step.CHANGE&&
                ReedGate.active(level)==(f.phase()==Phase.WAR),"battle without twelve live participants");
        if(battle==0){
            check(f.phase()==Phase.WAR&&now==opening+ReedFront.MUSTER&&f.red()==6&&f.bay()==6&&
                    ReedGate.inside(p.position()),"premature attack");
            battle=now;
            log("FIELD_START batch="+batch+" at="+now+" formed="+formed+" red=6 bay=6 neutral=true");
        }else check(now==previous+1,"live battle clock jumped "+previous+" -> "+now);
        blows(now);
        for(int i:FIELD){
            var a=guards[i];
            float left=f.hp(i);
            check(left<=health[i]&&Math.abs(20-loss[i]-left)<.01,"missing damage or restored health "+i);
            if(left>0){
                // standDown may retire an already occluded survivor on the
                // very first truce tick. Its recorded life must still match.
                boolean away=f.phase()==Phase.TRUCE&&now%10==0&&a.isRemoved()&&
                        (ReedField.reserve(i)||a.gateSide()!=f.owner())&&!StreetLifeGround.visible(level,a.position());
                check((away||a.isAlive()&&level.getEntity(a.getUUID())==a)&&a.getHealth()==left&&
                        !a.gateHostile(p)&&!a.visibleEnemy(),"stale actor or civilian targeted "+i);
                if(!away)track(a);
            }else check(!a.isAlive(),"resurrected unit "+i);
            health[i]=left;
        }
        if(f.phase()==Phase.WAR){
            if(now%10==0)roster(f.red()+f.bay());
            return;
        }
        check(f.phase()==Phase.TRUCE&&now-battle<=ReedFront.BATTLE&&struck==3&&damaged==3,
                "reserves failed to exchange blows "+struck+"/"+damaged);
        closed=now;winner=f.owner();
        settled=f.save(new CompoundTag());
        var back=ReedFront.read(settled);
        check(!back.locked()&&batch.equals(back.batch())&&back.owner()==winner&&back.phase()==Phase.TRUCE&&
                back.red()==f.red()&&back.bay()==f.bay()&&(winner==1||winner==2),"invalid field result");
        for(int i:FIELD){
            check(back.hp(i)==health[i],"truce saved wrong survivor "+i);
            if(health[i]>0)exit[i]=last[i];
        }
        log("FIELD_END batch="+batch+" ticks="+(now-battle)+" owner="+winner+" red="+f.red()+" bay="+f.bay()+
                " blows="+blows+" struck="+struck+" hurt="+damaged);
    }
    private void retire(ServerPlayer p,ReedFront f,long now){
        check(!ReedGate.active(level)&&f.owner()==winner&&f.phase()==Phase.TRUCE&&f.field()&&
                hits.isEmpty(),"renewed combat in truce");
        for(int i:FIELD){
            check(health[i]==f.hp(i),"injury reset after battle "+i);
            var body=guards[i];
            if(!body.isAlive())continue;
            check(health[i]>0&&!body.gateHostile(p),"living casualty or hostile after truce "+i);
            track(body);
            // The new garrison goes south. The departing force takes the
            // north spur. Check real motion before the witness signs out.
            if(ReedField.reserve(i)&&body.retreating()){
                double away=(body.getZ()-exit[i].z)*(body.gateSide()==winner?1:-1);
                if(away>=1.5)leaving|=body.gateSide();
            }
        }
        retired=now-closed;
    }
    @Override public void sample(ServerPlayer p){
        var current=step;
        if(current==Step.SAVE||reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(current==Step.WALK){first.sample(p);feet=p.position();return;}
        if(reload!=null&&!restored){
            check(reload.done()&&level!=p.serverLevel()&&feet.distanceToSqr(p.position())<.04,"wrong returning witness");
            level=p.serverLevel();
            var f=ReedFront.get(level);
            check(f.save(new CompoundTag()).equals(settled),"field result changed on return");
            roster(0);restored=true;
        }
        var f=ReedFront.get(level);
        var person=f.service(player,1);
        var purse=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(level==p.serverLevel()&&player.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==20&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&p.getInventory().isEmpty()&&stride<1.3&&
                !purse.locked()&&purse.coins(player)==6&&purse.contract(player)==null&&purse.escorts.live(player)==null&&
                purse.mounts.owned(player)==null&&!f.locked()&&f.allegiance(player)==0&&f.sideOf(player)==0&&
                !f.bows()&&f.orderSide()==0&&f.supplied()==0&&person.rank()==ReedService.Rank.CIVILIAN&&
                person.banner()==0&&person.merit()==0&&!person.won()&&!person.pending()&&
                person.muster().stage()==ReedMuster.Stage.NONE&&awards==0,"civilian or purse changed");
        metres+=stride;feet=p.position();
        long now=level.getGameTime();
        if(!f.batch().equals(batch))open(f,now);
        if(f.phase()==Phase.STANDOFF)lineup(p,f,now);
        else if(closed==0)battle(p,f,now);
        else if(!restored)retire(p,f,now);
        else check(f.phase()==Phase.TRUCE&&f.owner()==winner&&!ReedGate.active(level),"second battle after load");
        phase=f.phase();previous=now;
    }
    private void move(Step to){age=0;step=to;}
    private boolean go(Minecraft mc,double z){
        if(walk.go(mc,arch.x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String key,boolean ready){
        boolean aimed=walk.face(mc,arch.x,arch.y+1.3,arch.z);
        if(!writing&&(!ready||!aimed))return false;
        writing=!shot.test(mc,"regional_field_"+key);
        return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.WALK){
            first.drive(mc,shot);
            if(first.handOverFork()){active=this;move(Step.FORK);}
            return false;
        }
        if(step==Step.SAVE){
            if(reload.rejoin(mc))move(Step.RETURN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%400==0)log("FIELD_WAIT step="+step+" wave="+wave+" phase="+phase+" formed="+formed+
                " damage="+damaged+" retreat="+leaving+" feet="+mc.player.position());
        check(age<(step==Step.WAIT?3500:1700),"field timeout "+step+" wave="+wave+" at="+mc.player.position());
        switch(step){
            case FORK->{
                if(go(mc,41.5)&&photo(mc,shot,"watch",deployed&&wave==1&&age>=16))move(Step.CHANGE);
            }
            case CHANGE->{
                if(photo(mc,shot,"enter",wave==4&&deployed&&elapsed>=6))move(Step.APPROACH);
            }
            case APPROACH->{if(go(mc,58.5))move(Step.FORM);}
            case FORM->{
                if(photo(mc,shot,"ranks",formed==3&&age>=28&&notice==1))move(Step.WAIT);
            }
            case WAIT->{
                walk.face(mc,arch.x,arch.y+1.3,arch.z);
                if(phase==Phase.WAR)move(Step.CLASH);
            }
            case CLASH->{
                if(photo(mc,shot,"clash",phase==Phase.WAR&&struck!=0&&damaged!=0&&start==1))move(Step.RETIRE);
            }
            case RETIRE->{
                if(photo(mc,shot,"retire",phase==Phase.TRUCE&&winner!=0&&winner==announced&&retired>=12&&
                        (leaving!=0||retired>=50)))move(Step.CLEAR);
            }
            case CLEAR->{
                walk.face(mc,arch.x,arch.y+1.3,arch.z);
                if(retired>=120&&leaving!=0){
                    log("FIELD_LEAVE wave=4 owner="+winner+" moved="+leaving+" ticks="+retired);
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.FIELD);
                    move(Step.SAVE);
                }
            }
            case RETURN->{
                if(photo(mc,shot,"return",age>22&&restored))move(Step.ARCH);
            }
            case ARCH->{if(go(mc,76.5))move(Step.POST);}
            case POST->{
                var pos=ReedGate.post(winner);
                if(age>5&&mc.screen==null&&walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&
                        mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos)){
                    mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
                    log("FIELD_POST n="+(++posts)+" side="+winner+" at="+pos);
                    move(Step.PANEL);
                }
            }
            case PANEL->{
                if(age<9||!(mc.screen instanceof ReedGateClient ui))break;
                check(ui.truce()&&ui.owner()==winner&&ui.side()==winner&&ui.allegiance()==0&&ui.supplied()==0&&
                        ui.merit()==0&&ui.rank()==ReedService.Rank.CIVILIAN&&!ui.bows()&&ui.orderSide()==0,
                        "wrong owner or rank on the post");
                if(shot.test(mc,"regional_field_post")){ui.onClose();move(Step.DONE);}
            }
            case DONE->{return age>=12&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var f=ReedFront.get(p.serverLevel());
        check(step==Step.DONE&&restored&&reload.done()&&winner==announced&&phase==Phase.TRUCE&&
                wave==4&&seen.size()==4&&notice==1&&start==1&&awards==0&&posts==1&&metres>31&&
                settled.equals(f.save(new CompoundTag()))&&leaving!=0&&struck==3&&damaged==3&&
                p.getHealth()==20&&p.getInventory().isEmpty(),"incomplete civilian visit");
        roster(0);active=null;
        log("REGIONAL_FIELD_OK batch="+batch+" owner="+winner+" red="+f.red()+" bay="+f.bay()+
                " waves=4 ranks=12 joined=false neutral=true merit=0 notice=1 start=1 retreat="+leaving+
                " saved=true silver=6 hp=20 walked="+metres);
    }
}
