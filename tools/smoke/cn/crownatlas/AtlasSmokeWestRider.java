package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Isolated fixture: a recorded purchase and two existing hires. The rider
 * still has to use K on foot, assemble, remount and ride the whole pass.
 * Compare the same westbound gates before departure and during the meeting. */
final class AtlasSmokeWestRider implements AtlasSmokeRegional {
    private static final String KEY="regional_west_rider_";
    private static final List<String> FRAMES=List.of(KEY+"mount",KEY+"party",KEY+"empty",
            KEY+"approach",KEY+"cross",KEY+"together");
    private enum Step { MOUNT,NORTH,WEST,PARK,DOWN,BACK,PARTY,RETURN,REMOUNT,LINE,BASE,
        GATHER,TURN,RESET,WAIT,PASS,FINISH,DONE }
    private static final double EAST=11474.5,WEST=11446.5,START=11478.5,END=11445.5;
    private static final int HIRES=2,N=WestCampaign.COUNT;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(134,123);
    private final ServerLevel level;
    private final UUID owner;
    private final Horse horse;
    private final RoadFighter[] guards=new RoadFighter[HIRES],men=new RoadFighter[N];
    private final UUID[] hires=new UUID[HIRES];
    private final Vec3[] previous=new Vec3[N];
    private final Run base=new Run(),pass=new Run();
    private Vec3 feet;
    private UUID batch;
    private long tick=-1;
    private int scans,steady;
    private final Contacts roadContacts=new Contacts();
    private final AtlasSmokeWestYield verge;
    private boolean north,station;
    private volatile long now,age=-1;
    private volatile boolean following,mounted,ready,controlDone,finished;
    private volatile int gathered;
    private volatile Step step=Step.MOUNT;
    private int frame,t,view;
    private boolean writing,ordered;
    private CameraType camera;
    private volatile boolean forward;

    AtlasSmokeWestRider(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeWestRider(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeWestYield verge){
        this.verge=verge;
        level=p.serverLevel();owner=p.getUUID();feet=p.position();
        var server=level.getServer();
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        var b=VoyageBook.get(level);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                level==server.overworld()&&level.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&level.getGameTime()<400&&level.getGameTime()==level.getDayTime()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&!p.isPassenger()&&
                !b.locked()&&b.mounts.owned(owner)==null&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                b.contract(owner)==null&&WestCampaign.get(level).started()<0,"not a fresh Sandford rider fixture");
        // Match the sold SaddleYard horse. No special rider exemption, empty
        // lane, forced mount, no-AI flag, reset position or speed override.
        var pad=StreetLifeGround.laden(level,11721.5,71,8122);
        check(pad!=null,"no ground for starter horse");
        horse=new Horse(EntityType.HORSE,level);
        horse.setVariant(Variant.CHESTNUT);
        horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(24);
        horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.225);
        horse.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(.58);
        horse.setHealth(24);
        horse.moveTo(pad.x,pad.y,pad.z,180,0);
        horse.setOwnerUUID(owner);horse.setTamed(true);horse.equipSaddle(null);
        horse.setPersistenceRequired();
        horse.getPersistentData().putUUID("crownatlas:saddleOwner",owner);
        check(level.noCollision(horse,horse.getBoundingBox())&&horse.isSaddled(),"occupied mount pitch");
        int allowance=SaddleBook.PRICE+HIRES*EscortLedger.HIRE;
        b.credit(owner,allowance);
        check(b.mounts.buy(b,owner,horse.getUUID(),b.coins(owner))&&level.addFreshEntity(horse)&&
                SaddleYard.owned(owner,horse),"unregistered horse");
        for(int i=0;i<HIRES;i++){
            check(b.escorts.act(b,owner,EscortLedger.Place.FARM,EscortLedger.Act.HIRE,i,b.escorts.view(owner).revision,
                    b.coins(owner),level.getDayTime(),0,false)==EscortLedger.Answer.OK,"failed to register hire "+i);
            hires[i]=RoadFighter.id(level,new FreeMarchRoster.Hire(owner,i,b.escorts.live(owner).issue[i]).walkId(),i);
        }
        check(b.coins(owner)==6&&!b.march.free.travelling(owner),"fixture leaked money or orders");
        log("RIDER_FIXTURE world="+scratch+" owner="+owner+" horse="+horse.getUUID()+" before=6 allowance="+allowance+
                " mount="+SaddleBook.PRICE+" hires="+HIRES+" silver=6 clock=natural");
    }

    @Override public List<String> frames(){return verge==null?FRAMES:AtlasSmokeWestYield.FRAMES;}
    private static String fmt(double v){return String.format(Locale.ROOT,"%.4f",v);}
    private double roadZ(double x){return road.at(134,11601.5-x).z();}
    private static boolean wheat(int i){return i%6<3;}

    private void party(ServerPlayer p,VoyageBook b){
        var c=b.escorts.live(owner);
        var f=b.march.free;
        check(b.coins(owner)==6&&!b.locked()&&b.contract(owner)==null&&c!=null&&!c.active()&&c.count()==HIRES&&
                !f.fighting(p)&&!f.separated(p),"company separated, wounded or in combat at "+p.position());
        boolean called=f.travelling(owner);
        check(!following||called,"lost K order");
        for(int i=0;i<HIRES;i++){
            var e=level.getEntity(hires[i]);
            if(guards[i]==null&&e==null)continue;
            check(called&&e instanceof RoadFighter,"missing guard "+i);
            var g=(RoadFighter)e;
            check((guards[i]==null||guards[i]==g)&&g.isAlive()&&g.freelance()&&!g.raider()&&g.slot()==i&&
                    g.getHealth()==20&&c.hp[i]==20&&owner.equals(g.owner()),"changed hire "+i);
            guards[i]=g;
        }
        following=called;gathered=f.gathered(p);
        if(gathered==HIRES)check(f.present()==HIRES&&guards[0]!=null&&guards[1]!=null,"false muster");
    }

    /** The raw overlap counters are ticks with at least one intersection,
     * not the number of pairs. The two hires also have individual totals.
     * Stalls count consecutive ticks making <.02 m westward progress while
     * W is down. A stall/overlap statistic is evidence, not a zero assertion. */
    private final class Contacts {
        int ticks,rider,mount,detail,first,second;
        void sample(ServerPlayer p){
            boolean rt=false,ht=false,a=false,b=false;
            for(var f:men)if(f!=null){
                var box=f.getBoundingBox();
                rt|=box.intersects(p.getBoundingBox());
                ht|=box.intersects(horse.getBoundingBox());
                a|=box.intersects(guards[0].getBoundingBox());
                b|=box.intersects(guards[1].getBoundingBox());
            }
            ticks++;
            if(rt)rider++;if(ht)mount++;
            if(a||b)detail++;if(a)first++;if(b)second++;
        }
        String fields(){
            return " rider="+rider+" horse="+mount+" detail="+detail+" g0="+first+" g1="+second;
        }
    }
    private final class Run {
        long entered=-1,exited=-1;
        int samples,keys,stall,longest;
        final Contacts contact=new Contacts();
        int headOn,overtaken,opposed,twoSides;
        double firstX,lastX,drift,lag;
        boolean done(){return exited>=0;}
        double speed(){return (firstX-lastX)/(exited-entered);}
        void sample(ServerPlayer p,int count){
            double x=horse.getX();
            if(done()||entered<0&&x>EAST)return;
            boolean active=this==pass;
            check(mounted&&guards[0]!=null&&guards[1]!=null&&
                    (active?count==N&&age>=500&&age<940:count==0&&batch==null&&tick<WestCampaign.FIRST),
                    "invalid "+step+" entry at "+tick+" live="+count);
            if(entered<0){
                check(x>EAST-1,"skipped start gate");
                entered=tick;firstX=x;lastX=x;
                log("RIDER_ENTER leg="+(active?"pass":"base")+" tick="+tick+" x="+fmt(x)+" file="+count);
            }
            if(forward){
                keys++;
                stall=tick>entered&&lastX-x<.02?stall+1:0;
                longest=max(longest,stall);
            }else stall=0;
            samples++;
            drift=max(drift,abs(horse.getZ()-roadZ(x)));
            if(verge!=null&&x<=11473&&x>=11447)verge.riding(active,roadZ(x)-horse.getZ());
            for(var g:guards)lag=max(lag,horse.distanceTo(g));
            contact.sample(p);
            boolean north=false,south=false;
            if(active)for(int i=0;i<N;i++){
                var f=men[i];
                if(abs(f.getX()-x)<3&&abs(f.getZ()-horse.getZ())<3){
                    if(wheat(i))north=true;else south=true;
                    var prev=previous[i];
                    if(prev!=null&&lastX>prev.x&&x<=f.getX()&&lastX>x&&tick>entered){
                        if(wheat(i)&&f.getX()>prev.x+.01)headOn|=1<<i;
                        if(!wheat(i)&&f.getX()<prev.x-.01)overtaken|=1<<i;
                    }
                }
            }
            if(north)opposed++;if(north&&south)twoSides++;
            lastX=x;
            if(x>WEST)return;
            exited=tick;
            log("RIDER_RUN leg="+(active?"pass":"base")+" end="+exited+" x="+fmt(x)+" samples="+samples+
                    " w="+keys+" speed="+fmt(speed())+" stall="+longest+" drift="+fmt(drift)+" lag="+fmt(lag)+
                    contact.fields()+
                    " headOn="+Integer.bitCount(headOn)+" overtaken="+Integer.bitCount(overtaken)+
                    " opposed="+opposed+" both="+twoSides);
            check(x>WEST-1&&samples==exited-entered+1&&keys*10>=9*samples&&drift<.85&&lag<32&&
                    (!active||Integer.bitCount(headOn)>=4&&Integer.bitCount(overtaken)>=1&&twoSides>=5),
                    "not an active centreline passage");
            if(!active)controlDone=true;
        }
    }

    private int formation(ServerPlayer p,WestCampaign c){
        if(tick<WestCampaign.FIRST){
            check(c.started()<0&&c.batch()==null,"premature march");
            return 0;
        }
        check(c.started()==WestCampaign.FIRST&&c.phase()==WestCampaign.Phase.MARCH&&c.plan()==WestRoute.Plan.PASS&&
                c.fight()==null&&c.batch()!=null&&(batch==null||batch.equals(c.batch()))&&!c.met(owner),
                "not the first peaceful pass");
        batch=c.batch();age=tick-c.started();
        int count=0;
        for(int i=0;i<N;i++){
            var f=c.scene.fighter(i);
            if(f==null){
                if(men[i]!=null){
                    check(pass.done()&&p.distanceToSqr(previous[i])>79*79,"vanished soldier "+i);
                    men[i]=null;
                }
                continue;
            }
            if(men[i]==null){
                var group=SandFront.group(batch,i);
                check(previous[i]==null&&group.equals(f.run())&&f.getUUID().equals(RoadFighter.id(level,group,i%6)),
                        "duplicate or wrong soldier "+i);
                men[i]=f;
            }
            check(men[i]==f&&f.isAlive()&&level.getEntity(f.getUUID())==f&&f.sandIndex()==i&&f.slot()==i%6&&
                    f.gateSide()==(wheat(i)?3:4)&&owner.equals(f.owner())&&f.getHealth()==20&&!f.visibleEnemy()&&
                    !f.gateHostile(p)&&!f.gateHostile(horse)&&!f.swinging&&f.arrowsSpent()==0,"hostile or replaced "+i);
            if(previous[i]!=null)check(f.position().subtract(previous[i]).horizontalDistance()<.75,"column jumped "+i);
            count++;
        }
        if(count==N&&age%10==0){
            var all=level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(WestColumn.LEAVE),
                    f->f.isAlive()&&(f.freelance()||f.gateSide()==3||f.gateSide()==4));
            var ids=new HashSet<UUID>();
            for(var f:all)check(ids.add(f.getUUID())&&(f.freelance()?f==guards[0]||f==guards[1]:c.scene.belongs(f)),
                    "extra road body "+f.getId());
            check(ids.size()==N+HIRES,"wrong roster "+ids.size());
            scans++;
        }
        return count;
    }

    @Override public void sample(ServerPlayer p){
        long clock=level.getGameTime();
        var move=p.position().subtract(feet);
        // Vanilla mounting snaps the rider to the adjacent saddle on the
        // next tick. Bound that one transition by the actual interaction.
        boolean boarding=!mounted&&p.getVehicle()==horse&&(step==Step.MOUNT||step==Step.REMOUNT);
        boolean leaving=mounted&&!p.isPassenger()&&step==Step.DOWN;
        check(p.serverLevel()==level&&owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==20&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().invulnerable&&!p.getAbilities().mayfly&&
                p.getInventory().isEmpty()&&!p.isInWall()&&!p.isInWaterOrBubble()&&level.getDayTime()==clock&&
                (tick<0||clock==tick+1)&&move.horizontalDistance()<(boarding?3.4:leaving?2.4:1.4),
                "rider, feet or time changed "+clock+" "+feet+" -> "+p.position());
        tick=clock;feet=p.position();
        var b=VoyageBook.get(level);
        check(level.getEntity(horse.getUUID())==horse&&SaddleYard.owned(owner,horse)&&horse.isSaddled()&&
                horse.isAlive()&&horse.getHealth()==24&&!horse.isInvulnerable()&&(!p.isPassenger()||p.getVehicle()==horse),
                "wrong or injured mount");
        mounted=p.getVehicle()==horse;
        if(mounted&&p.distanceToSqr(11721.5,p.getY(),7996.5)<4)north=true;
        if(north&&mounted&&p.distanceToSqr(11601.5,p.getY(),7996.5)<4)station=true;
        party(p,b);
        int count=formation(p,WestCampaign.get(level));
        if(count>0&&!finished&&guards[1]!=null)roadContacts.sample(p);
        if(count>0&&!finished&&verge!=null)verge.sample(horse,men);
        if(step==Step.BASE)base.sample(p,count);
        if(step==Step.PASS)pass.sample(p,count);
        if(batch!=null)for(int i=0;i<N;i++)if(men[i]!=null)previous[i]=men[i].position();
        // Both launches and both finishes require real guards, not just two
        // slots in the ledger. Include time to catch up after the last gate.
        if(mounted&&gathered==HIRES&&move.horizontalDistance()<.02)steady++;else steady=0;
        ready=steady>=10;
        if(pass.done()&&!finished&&ready&&step==Step.FINISH&&(verge==null||verge.reformed())){
            check(scans>=3&&station&&tick-pass.exited<260,"incomplete mounted formation");
            check(level.getEntitiesOfClass(Horse.class,p.getBoundingBox().inflate(48),h->owner.equals(h.getOwnerUUID())).size()==1,
                    "duplicate mount");
            log("RIDER_CONTACT ticks="+roadContacts.ticks+roadContacts.fields());
            if(verge!=null){
                verge.verify();
                check(roadContacts.rider==0&&roadContacts.mount==0&&roadContacts.detail==0,"overlapping party");
            }
            log("RIDER_GATHER batch="+batch+" after="+(tick-pass.exited)+" guards="+gathered+
                    " scans="+scans+" horse="+horse.getUUID()+" hp=24 rider=20 guardsHP=40");
            finished=true;
        }
        now=tick;
    }

    private void next(Step target){step=target;t=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,int number,boolean trigger){
        if(frame>number)return true;
        if(frame!=number||!writing&&!trigger)return false;
        writing=!capture.test(mc,frames().get(number));
        if(!writing)frame++;
        return !writing;
    }
    private boolean lookAtHorse(Minecraft mc){
        var h=mc.level.getEntity(horse.getId());
        return h instanceof Horse&&h.getUUID().equals(horse.getUUID())&&walk.face(mc,h.getX(),h.getY()+1.17,h.getZ())&&
                mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==h;
    }
    private boolean mount(Minecraft mc){
        if(mc.player.getVehicle() instanceof Horse&&mounted)return true;
        if(!mc.player.isPassenger()&&lookAtHorse(mc)&&t%10==0)
            mc.gameMode.interact(mc.player,mc.level.getEntity(horse.getId()),InteractionHand.MAIN_HAND);
        return false;
    }
    private double aimZ(double x){
        return roadZ(x)-(verge==null||step==Step.WEST?0:AtlasSmokeWestYield.OFFSET);
    }
    private void ride(Minecraft mc,int sign){
        double x=mc.player.getX()+sign*7;
        walk.go(mc,x,aimZ(x),.1);
        forward=mc.options.keyUp.isDown();
    }
    private void summon(Minecraft mc){
        if(mc.screen==null&&!ordered&&t%16==1)KeyMapping.click(EscortClient.PARTY.getKey());
        if(mc.screen instanceof EscortClient.Panel ui){
            check(ui.offer.team().count()==HIRES&&ui.offer.cash()==6,"wrong K roster");
            if(!ordered){
                check(!ui.offer.following(),"unrequested bodyguards");
                ordered=true;
                AtlasSmokeHunt.press(ui,ui.button(EscortLedger.Act.FOLLOW,0));
            }else if(ui.offer.following()&&following)ui.onClose();
        }
        if(ordered&&following&&mc.screen==null)next(Step.RETURN);
    }

    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        if(step!=Step.PASS&&step!=Step.BASE)forward=false;
        mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        check((mc.screen==null||step==Step.PARTY)&&RoadPulse.meter()<0,"unexpected menu or combat "+step);
        if(++t%240==0)log("RIDER_WAIT step="+step+" tick="+now+" feet="+p.position()+" gathered="+gathered);
        check(t<1900&&age<1190,"stalled at "+step+" tick="+now+" mount="+mounted+" gathered="+gathered+
                " x="+p.getX()+" z="+p.getZ()+" stall="+pass.longest+" roadTouches="+roadContacts.fields());
        switch(step){
            case MOUNT->{
                view=mc.options.renderDistance().get();
                check(view>=8,"use at least eight view chunks");
                if(photo(mc,capture,0,lookAtHorse(mc))&&mount(mc))next(Step.NORTH);
            }
            case NORTH->{
                if(p.getZ()<=7997.1)next(Step.WEST);
                else walk.go(mc,11721.5,7989,.1);
            }
            case WEST->{
                if(p.getX()<=11489)next(Step.PARK);
                else if(p.getX()>11525)walk.go(mc,11518,7996.5,.1);
                else ride(mc,-1);
            }
            case PARK->{if(t>=15)next(Step.DOWN);}
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(!mounted&&p.onGround())next(Step.BACK);
            }
            // Walk back east first, so both hires have a dry trail behind
            // the player as they walk west again toward the parked horse.
            case BACK->{if(walk.go(mc,11504.5,roadZ(11504.5),.29))next(Step.PARTY);}
            case PARTY->summon(mc);
            case RETURN->{
                var h=mc.level.getEntity(horse.getId());
                check(h instanceof Horse,"lost parked horse");
                if(walk.go(mc,h.getX()+2.55,h.getZ(),.29)&&gathered==HIRES)next(Step.REMOUNT);
            }
            case REMOUNT->{
                if(frame==1){
                    if(t==1){camera=mc.options.getCameraType();mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);}
                    if(photo(mc,capture,1,t>=12&&gathered==HIRES))mc.options.setCameraType(camera);
                }else if(mount(mc)){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    next(Step.LINE);
                }
            }
            case LINE,RESET->{
                if(p.getX()>START+.55)ride(mc,-1);
                else if(t>10&&ready&&walk.face(mc,11466,p.getEyeY()-.8,aimZ(11466)))
                    next(step==Step.LINE?Step.BASE:Step.WAIT);
            }
            case BASE,PASS->{
                boolean live=step==Step.PASS;
                if(p.getX()>END)ride(mc,-1);
                if(live&&verge!=null&&frame==4)photo(mc,capture,4,p.getX()<=11473.5);
                if(photo(mc,capture,live?(verge==null?4:5):2,p.getX()<=11462.5)&&p.getX()<=END)
                    next(live?Step.FINISH:Step.GATHER);
            }
            case GATHER->{if(t>=15&&ready&&controlDone)next(Step.TURN);}
            case TURN->{
                if(p.getX()<11487.5)ride(mc,1);
                else if(t>20&&ready)next(Step.RESET);
            }
            case WAIT->{
                if(photo(mc,capture,3,age>=580)&&age>=695-base.samples/2&&ready)next(Step.PASS);
            }
            case FINISH->{
                boolean look=verge==null||finished&&walk.face(mc,p.getX()+26,p.getEyeY()-5.5,roadZ(p.getX()+26));
                if(photo(mc,capture,verge==null?5:6,finished&&t>=12&&look)){
                    mc.options.setCameraType(camera);next(Step.DONE);
                }
            }
            case DONE->{return t>=4;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&base.done()&&pass.done()&&finished&&gathered==HIRES&&mounted&&
                frame==frames().size()&&ordered&&p.getVehicle()==horse&&pass.entered>WestCampaign.FIRST&&
                base.exited<WestCampaign.FIRST&&pass.speed()>0&&base.speed()>0,"incomplete mounted comparison");
        log((verge==null?"REGIONAL_WEST_RIDER_OK":"REGIONAL_WEST_YIELD_OK")+" batch="+batch+" view="+view+" base="+fmt(base.speed())+" pass="+fmt(pass.speed())+
                " ratio="+fmt(pass.speed()/base.speed())+" stable=24 guards=2 silver=6 neutral=true natural=true");
    }
}
