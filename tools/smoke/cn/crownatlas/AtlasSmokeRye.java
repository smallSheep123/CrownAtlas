package cn.crownatlas;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.nio.file.Path;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** An adventure player at the real spawn uses W, right-click, K and buttons.
 * The test clock advances only after the first paid receipt. No inventory
 * grant, direct trade, attack damage, movement packet or position edits. */
final class AtlasSmokeRye {
    private final String route;
    private final AtlasSmokeCounterGaze gaze;
    private final AtlasSmokeCamp camp;
    private final UUID owner;
    private final boolean safe,flee,loss,alone,slain;
    private final AtlasSmokeRyeBow bow;
    private final AtlasSmokeRyeMail mail;
    private volatile AtlasSmokeMailSave mailSave;
    private AtlasSmokeTrailWalk direct;
    private double returning=Double.NaN;
    private boolean unsigned;
    private ServerPlayer fallen;
    private volatile boolean respawned;
    private boolean deathFrame,pressedRespawn;
    private final AtlasSmokeTrailWalk walking;
    private final Path save;
    private final String scratch;
    private final long seed;
    private volatile AtlasSmokeTrailResume resume;
    private volatile int merchant=-1,keeper=-1;
    private volatile Stage stage=Stage.HOME;
    private volatile double metres;
    private float leastHealth=20;
    private volatile int silver=6,crew,dead,food,morale,arms;
    private volatile boolean advanceDay,changedDay,combat,passed,paid,issued;
    private volatile boolean seenWound;
    private volatile int samples;
    private int step,age,choices;
    private long token;
    private Vec3 last;
    private static final String STEPS="atlas_rye_free_steps";
    private Trace trace;
    private RuntimeException traceFault;
    private int packets,batches;
    private double distance,peak;
    private boolean rejoining,closeFrame;
    private final AtlasSmokeRyeLoot loot;
    private final AtlasSmokeRyeUse use;
    private volatile boolean receiptSeen,receiptChecked;
    private int hits;
    private volatile int actual;
    private UUID order;
    AtlasSmokeRye(ServerPlayer p,String route,Path save,String scratch,long seed){
        this.route=route;this.save=save;this.scratch=scratch;this.seed=seed;
        gaze=route.equals("rye_safe")?new AtlasSmokeCounterGaze():null;
        camp=switch(route){
            case "rye_safe","rye_free","rye_bow","rye_battle","rye_loot","rye_use"->new AtlasSmokeCamp();
            default->null;
        };
        mail=route.equals("rye_mail")?new AtlasSmokeRyeMail(p):null;
        owner=p.getUUID();alone=route.equals("rye_free");safe=alone||mail!=null||route.equals("rye_safe");flee=route.equals("rye_flee");slain=route.equals("rye_slain");
        loss=slain||route.equals("rye_loss"); // both buy feed without hiring anyone
        walking=new AtlasSmokeTrailWalk(safe);
        bow=route.equals("rye_bow")?new AtlasSmokeRyeBow(p):null;
        var b=VoyageBook.get(p.serverLevel());
        check(!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null,"not a fresh grain account");
        if(singleSession())observeMoves(p);
        last=p.position();
        use=route.equals("rye_use")?new AtlasSmokeRyeUse(owner):null;
        loot=use!=null||route.equals("rye_loot")?new AtlasSmokeRyeLoot(p,use!=null):null;
    }
    void fallen(ServerPlayer p,RoadFighter f){
        // Observe the real lethal melee event, even if the march already retired its actors.
        if(!slain||!owner.equals(p.getUUID())||!f.raider()||!owner.equals(f.owner())||
                order==null||!order.equals(f.run())||stage!=Stage.FIGHT||fallen!=null)return;
        // Seal the old body before its last tick. A failed edge stays failed
        // across the death screen and cannot disappear in the new baseline.
        try{measure(p.position(),p.tickCount);}catch(RuntimeException ex){traceFault=ex;}
        fallen=p;
        log("ESCORT_SLAIN run="+order+" owner="+owner+" raider="+f.slot()+" difficulty="+p.serverLevel().getDifficulty());
    }
    // All points are the server's actual feet. A long tick can consume
    // several ordinary moves, but no individual edge may cross either cap.
    static final class Trace {
        Vec3 at;
        double length,peak;
        int moves;
        Trace(Vec3 start){at=start;}
        void record(Vec3 next){
            double leg=next.subtract(at).horizontalDistance();
            check(leg<.72&&abs(next.y-at.y)<1.15,"observer discontinuity "+at+" to "+next);
            if(leg>0||next.y!=at.y)moves++;
            length+=leg;peak=max(peak,leg);at=next;
        }
    }
    private void boundary(ServerPlayer p,boolean after){
        if(trace==null||traceFault!=null||slain&&fallen!=null&&!respawned)return;
        try{
            check(owner.equals(p.getUUID())&&(!respawned||p!=fallen),"stale walking body");
            trace.record(p.position());
            if(after)packets++;
        }catch(RuntimeException failure){traceFault=failure;}
    }
    // The other runs save, unload and resume with a new connection. They
    // keep their existing position and receipt checks at the save boundary.
    private boolean singleSession(){
        return switch(route){
            case "rye_free","rye_slain","rye_safe","rye_loss","rye_battle","rye_bow"->true;
            default->false;
        };
    }
    private void observeMoves(ServerPlayer p){
        var server=p.serverLevel().getServer();
        var handler=p.connection;
        var conn=handler.connection;
        check(Boolean.getBoolean("atlas.smoke")&&conn.isMemoryConnection()&&server.isSameThread()&&
                server.isSingleplayerOwner(p.getGameProfile()),"not a local solo survey");
        trace=new Trace(p.position());
        var pipe=conn.channel().pipeline();
        var where=pipe.context(conn);
        check(where!=null&&pipe.context(STEPS)==null,"unexpected local pipeline");
        // Same FIFO observer as AtlasSmokeDeckStudy. Never read requested
        // coordinates, supply inputs, or modify, replace or delay a packet.
        pipe.addBefore(where.name(),STEPS,new ChannelInboundHandlerAdapter(){
            @Override public void channelRead(ChannelHandlerContext ctx,Object msg)throws Exception{
                if(msg instanceof ServerboundMovePlayerPacket move&&move.hasPosition()){
                    server.execute(()->boundary(handler.player,false));
                    ctx.fireChannelRead(msg);
                    server.execute(()->boundary(handler.player,true));
                }else ctx.fireChannelRead(msg);
            }
        });
    }
    private void measure(Vec3 here,int tick){
        if(traceFault!=null)throw traceFault;
        var segment=trace==null?new Trace(last):trace;
        segment.record(here);
        if(trace!=null){
            double net=here.subtract(last).horizontalDistance();
            if(net>=.72||abs(here.y-last.y)>=1.15){
                check(segment.moves>=2,"missing intermediate server feet");
                batches++;
                log(route.toUpperCase(java.util.Locale.ROOT)+"_BATCH tick="+tick+" moves="+segment.moves+" net="+net+
                        " path="+segment.length+" largest="+segment.peak+" from="+last+" to="+here);
            }
        }
        distance+=segment.length;peak=max(peak,segment.peak);last=here;
        segment.moves=0;segment.length=segment.peak=0;
    }
    void sample(ServerPlayer p){
        if(!p.getUUID().equals(owner)||p.isRemoved())return;
        if(resume!=null&&!resume.done()||mailSave!=null&&!mailSave.done())return;
        var l=p.serverLevel();
        samples++;
        if(traceFault!=null)throw traceFault;
        if(slain&&fallen!=null&&!respawned){
            leastHealth=min(leastHealth,fallen.getHealth());
            if(p==fallen){
                check(p.isDeadOrDying()&&mcGone(l)&&cleared(VoyageBook.get(l),l.getDayTime()),"unfinished defeat");
                return;
            }
            check(p.isAlive()&&p.gameMode.getGameModeForPlayer()==net.minecraft.world.level.GameType.ADVENTURE&&
                    p.serverLevel()==fallen.serverLevel()&&p.getRespawnPosition()==null&&
                    FirstStop.MAIN.feet().equals(p.blockPosition()),"unexpected respawn "+p.position());
            last=p.position(); // only the vanilla respawn is discontinuous, never count it as walking
            check(p.connection.player==p&&fallen.isDeadOrDying(),"not a vanilla replacement body");
            trace=new Trace(last);
            log("ESCORT_RESPAWN run="+order+" owner="+owner+" at="+last);
            respawned=true;
        }
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly,"escort player lost");
        leastHealth=Math.min(leastHealth,p.getHealth());
        var here=p.position();
        measure(here,p.tickCount);
        if(gaze!=null)gaze.sample(p);
        if(samples%5==0){
            if(l.getEntity(Wayfarer.stableId(l,EscortMarch.FARM)) instanceof Wayfarer a)merchant=a.getId();
            if(l.getEntity(Wayfarer.stableId(l,EscortMarch.INN)) instanceof Wayfarer a)keeper=a.getId();
        }
        var b=VoyageBook.get(l);var c=b.escorts.live(owner);
        if(camp!=null)camp.sample(p,c,route.equals("rye_safe"));
        check(!b.locked(),"grain account locked");
        silver=(int)b.coins(owner);
        if(loot!=null){
            loot.sample(p,c,b);
            if(receiptSeen){
                if(!receiptChecked){
                    paidLoot(p,b,c);
                    if(use!=null)use.begin(p,order);
                    receiptChecked=true;
                }
                if(use!=null)use.sample(p,b,c);
                else loot.saleSample(p,c,b);
            }
        }
        if(bow!=null)bow.sample(p,c,silver);
        if(mail!=null){
            mail.sample(p,c,silver);
            if(!unsigned)unsigned=AtlasSmokeCamp.unsigned(p,c);
        }
        if(c!=null){
            if(c.active()){
                if(order==null)order=c.run;
                check(order.equals(c.run),"replacement contract");
                if(c.stage==Stage.FIGHT)combat=true;
                if(c.stage==Stage.WOODS)passed=true;
                for(int i=0;i<GUARDS;i++)if(c.issue[i]>0&&c.hp[i]<FULL)seenWound=true;
                if(c.stage==Stage.FORK){
                    check(c.ate&&c.count()==(alone||loss||mail!=null?0:flee?1:bow!=null?2:3)&&c.food==(alone||loss?3:0)&&
                            c.morale==(alone||loss||mail!=null?60:flee||bow!=null?35:75),"meal missing or doubled");
                    var m=l.getEntity(RoadMule.id(l,c.run));
                    if(m instanceof RoadMule)actual++;
                }
            }
            if(c.last==Result.DELIVERED&&c.delivered==1)paid=true;
            if(advanceDay&&!changedDay){
                check((loss?c.last==Result.MULE:paid)&&b.escorts.quote(l.getDayTime())==2&&b.escorts.tomorrow(l.getDayTime())==(loss?3:1),"wrong receipt effect");
                l.setDayTime(l.getDayTime()+24000);
                changedDay=true;
                log("ESCORT_DAWN simulated one day only, offer="+b.escorts.quote(l.getDayTime()));
            }
            issued=p.getInventory().contains(new net.minecraft.world.item.ItemStack(Items.IRON_SWORD));
            metres=c.metres;crew=c.count();food=c.food;morale=c.morale;dead=c.dead;arms=c.armoured;
            if(samples%120==0||stage!=c.stage){
                log("ESCORT_STEP "+route+" t="+samples+" step="+step+" stage="+c.stage+
                    " p="+here+" mule="+c.feet[MULE]+" at="+metres+" crew="+c.count()+" hp="+java.util.Arrays.toString(c.hp)+
                    " food="+food+" silver="+silver);
                if(samples%360==0&&c.active())log("ESCORT_FEET "+java.util.Arrays.toString(c.feet));
            }
            stage=c.stage;
        }
    }
    private void next(){step++;age=0;}
    private EscortClient.Panel panel(Minecraft mc){
        return mc.screen instanceof EscortClient.Panel ui?ui:null;
    }
    private boolean press(Minecraft mc,Act act,int i){
        var ui=panel(mc);
        if(ui==null||ui.offer.token()==token)return false;
        var b=ui.button(act,i);
        check(b!=null&&b.visible&&b.active,"missing button "+act+" slot="+i+" view="+ui.offer.place()+" stage="+ui.offer.team().stage);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&y>=0&&b.getX()+b.getWidth()<=ui.width&&b.getY()+b.getHeight()<=ui.height&&
                ui.getChildAt(x,y).orElse(null)==b,"covered order "+act);
        token=ui.offer.token();
        check(ui.mouseClicked(x,y,0),"click ignored "+act);
        ui.mouseReleased(x,y,0);
        choices++;
        log("ESCORT_CLICK act="+act+" i="+i+" at="+x+","+y+" size="+ui.width+"x"+ui.height);
        return true;
    }
    private boolean face(Minecraft mc,int id){
        if(!(mc.level.getEntity(id) instanceof Wayfarer actor))return false;
        if(!walking.face(mc,actor.getX(),actor.getY()+1.17,actor.getZ())||
                !(mc.hitResult instanceof EntityHitResult target)||target.getEntity()!=actor)return false;
        if(gaze!=null&&!gaze.ready(actor))return false;
        check(mc.gameMode.interact(mc.player,actor,InteractionHand.MAIN_HAND).consumesAction(),"conversation refused");
        return true;
    }
    private void clickK(Minecraft mc){
        if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    private boolean returnByWoods(Minecraft mc){
        var p=mc.player;
        if(p.getX()<77)return walking.go(mc,5.5,.5,.44);
        var path=EscortTrail.route(true);
        returning=path.project(p.getX(),p.getZ(),Double.isNaN(returning)?path.length():returning);
        var next=path.at(returning-2.7);
        walking.go(mc,next.x(),next.z(),.35);
        return false;
    }
    private boolean aligned(Minecraft mc){
        var ui=panel(mc);
        return ui!=null&&ui.offer.token()!=token;
    }
    private void melee(Minecraft mc){
        var p=mc.player;
        LivingEntity nearest=null;
        double best=19*19;
        for(var f:mc.level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(20))){
            if(!f.isAlive())continue;
            if(f.raider()&&p.distanceToSqr(f)<best){best=p.distanceToSqr(f);nearest=f;}
        }
        if(nearest==null)return;
        double x=nearest.getX(),y=nearest.getEyeY()-.34,z=nearest.getZ();
        if(slain||mail!=null){
            if(walking.go(mc,x,z,1.35))walking.face(mc,x,y,z);
            return;
        }
        if(best>2.65*2.65)walking.go(mc,x,z,1.65);
        else if(walking.face(mc,x,y,z)&&mc.hitResult instanceof EntityHitResult h&&
                h.getEntity()==nearest&&p.getAttackStrengthScale(.5f)>.95f){
            mc.gameMode.attack(p,nearest);p.swing(InteractionHand.MAIN_HAND);hits++;
        }
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mailSave!=null&&!mailSave.done()){
            if(mailSave.rejoin(mc)){
                order=null;actual=0;token=0;merchant=-1;
                direct=new AtlasSmokeTrailWalk(false);
                next();
            }
            return false;
        }
        if(resume!=null&&!resume.done()){
            if(!resume.drive(mc))return false;
            check(mc.player!=null&&owner.equals(mc.player.getUUID()),"player lost on rejoin");
            if(loot!=null){loot.rejoined(mc);age=0;return false;}
            next();return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walking.stop(mc);
        check(++age<(step==9||step==41?2600:step==14?2800:step==36?1600:480),
                "rye timeout step="+step+" pos="+p.position()+" s="+stage+" m="+metres+" menu="+mc.screen+" aim="+mc.hitResult);
        switch(step){
            case 0->{if(age>18&&merchant>=0&&photo.test(mc,"rye_entry"))next();}
            case 1->{if(walking.go(mc,2.34,47.35,.35))next();}
            case 2->{if(face(mc,merchant))next();}
            case 3->{
                if(bow!=null){if(bow.shop(mc,photo))next();break;}
                if(!aligned(mc))return false;
                var o=panel(mc).offer;
                check(o.place()==Place.FARM&&o.cost()==2&&o.cash()==6,"wrong farm");
                if(mail!=null){
                    if(photo.test(mc,"rye_hired")){step=8;age=0;}
                    break;
                }
                if(loss||press(mc,alone?Act.WEAPON:Act.HIRE,0))next();
            }
            case 4->{if(alone||flee||loss||press(mc,Act.HIRE,bow!=null?0:1))next();}
            case 5->{if(alone||flee||loss||press(mc,Act.HIRE,bow!=null?1:2))next();}
            case 6->{if(bow!=null||press(mc,flee?Act.KIT:Act.FOOD,0))next();}
            case 7->{
                if(!aligned(mc)||age<8||silver!=(alone||bow!=null?0:loss?4:1))return false;
                if(alone)check(issued&&panel(mc).offer.cash()==0,"did not spend last coin");
                check(crew==(alone||loss?0:flee?1:bow!=null?2:3)&&food==(flee||bow!=null?0:3)&&arms==(flee?1:0),"recruits missing");
                if(photo.test(mc,"rye_hired"))next();
            }
            case 8->{if(press(mc,Act.START,0))next();}
            case 9->{
                if(stage==Stage.HOME&&age>35)throw new IllegalStateException("refused or abandoned");
                walking.follow(mc,metres,5.65,.48);
                if(stage==Stage.FORK&&actual>=18){walking.stop(mc);next();}
            }
            case 10->{
                if(flee){resume=new AtlasSmokeTrailResume(mc,save,scratch,seed);return false;}
                if(camp!=null&&!camp.observe(mc,walking,photo))return false;
                next();
            }
            case 11->{
                clickK(mc);
                if(panel(mc)!=null&&panel(mc).offer.team().stage==Stage.FORK&&age>8){
                    check(panel(mc).offer.camp()==3,"wrong fork warning");
                    if(photo.test(mc,"rye_fork"))next();
                }
            }
            case 12->{if(press(mc,safe?Act.WOODS:Act.DIRECT,0))next();}
            case 13->{
                // Pass the mule on the south shoulder and get between it and the ambush.
                if(bow!=null)bow.approach(mc,walking,combat);
                else if(slain)walking.go(mc,p.getX()<83?84:90.5,p.getX()<83?2.25:.5,.45);
                else walking.follow(mc,metres,loss?10.5:safe?5.5:3.7,.68);
                if(safe&&metres>=EscortTrail.route(true).fork()+20||!safe&&combat){
                    if(!safe&&age<8)return false;
                    if(photo.test(mc,"rye_action"))next();
                }
            }
            case 14->{
                if(loot!=null&&stage==Stage.CLEAR&&!loot.finished()){
                    if(!camp.afterFight(mc,walking,photo))return false;
                    loot.drive(mc,walking,photo,(m,a)->press(m,a,0));
                    if(loot.saving())resume=new AtlasSmokeTrailResume(mc,save,scratch,seed,loot);
                    break;
                }
                if(slain){
                    if(mc.screen instanceof DeathScreen screen){
                        if(!deathFrame)deathFrame=photo.test(mc,"rye_death");
                        if(!deathFrame||pressedRespawn)return false;
                        for(var child:screen.children())if(child instanceof Button b&&b.active&&b.visible&&
                                b.getMessage().equals(Component.translatable("deathScreen.respawn"))){
                            pressedRespawn=true;b.onPress();break;
                        }
                    }else if(respawned){
                        if(!p.isAlive()||!p.onGround())return false;
                        clickK(mc);
                        if(aligned(mc)){step=25;age=0;}
                    }else if(stage==Stage.FIGHT)melee(mc);
                    else check(stage!=Stage.HOME,"cargo lost instead of the player");
                    break;
                }
                if(loss){
                    walking.stop(mc);
                    if(stage==Stage.HOME){
                        check(!paid&&silver==4&&combat,"wrong loss");
                        clickK(mc);
                        if(aligned(mc)){step=25;age=0;}
                    }else if(age<65)walking.face(mc,88,85.5,.5);
                    else if(stage==Stage.CLEAR)throw new IllegalStateException("road cleared without cargo loss");
                    else if(age>74&&!closeFrame&&photo.test(mc,"rye_lossfight"))closeFrame=true;
                    break;
                }
                if(bow!=null&&stage!=Stage.FIGHT)bow.finishDraw(mc,photo);
                check(stage!=Stage.HOME,"convoy lost before receipt");
                if(flee){
                    if(age>12){clickK(mc);if(press(mc,Act.ABORT,0)){token=0;next();}}
                }else if(stage==Stage.ARRIVED)next();
                else if(stage==Stage.FIGHT){
                    rejoining=true;
                    if(bow!=null){
                        if(!bow.shoot(mc,walking,photo))melee(mc);
                    }else if(!closeFrame&&age>=58){
                        if(photo.test(mc,"rye_clash"))closeFrame=true;
                    }else melee(mc);
                }else if(rejoining){
                    if(camp!=null&&!camp.afterFight(mc,walking,photo))return false;
                    // Return from a pursuit to the physical column before
                    // resuming W at the rear. The march waits beyond 14 m.
                    var at=EscortTrail.route(false).at(metres-4.8,1.45);
                    if(walking.go(mc,at.x(),at.z(),1.25))rejoining=false;
                }else walking.follow(mc,metres,5.3,.6);
            }
            case 15->{
                if(flee){if(press(mc,Act.ABORT,0))next();}
                else if(walking.go(mc,132.7,-.25,.46))next();
            }
            case 16->{
                if(flee){
                    if(stage==Stage.HOME){clickK(mc);if(aligned(mc))next();}
                }else if(face(mc,keeper))next();
            }
            case 17->{
                if(flee){
                    check(panel(mc).offer.team().last==Result.FLED&&silver==1,"retreat not settled");
                    if(photo.test(mc,"rye_result")){mc.screen.onClose();step=24;age=0;}
                }else if(press(mc,Act.GIVE,0))next();
            }
            case 18->{
                if(!paid||!aligned(mc)||age<8)return false;
                var v=panel(mc).offer;
                check(v.tomorrow()==1&&v.cost()==2&&v.cash()==(mail!=null?12:alone?6:safe?7:bow!=null?9:10),"wrong earnings");
                if(photo.test(mc,"rye_result")){
                    if(mail!=null){
                        check(passed&&!combat&&silver==12&&crew==0&&choices==3,"not a solo forest receipt");
                        mail.begin(order);step=33;age=0;
                    }else if(bow!=null){mc.screen.onClose();step=24;age=0;}
                    else next();
                }
            }
            case 19->{
                if(loot!=null){
                    if(age==1){mc.screen.onClose();break;}
                    clickK(mc);
                    if(aligned(mc)&&age>18&&loot.receipt(mc,photo)){
                        mc.screen.onClose();step=47;age=0;receiptSeen=true;
                    }
                    break;
                }
                int first=-1;
                for(int i=0;i<3;i++)if(panel(mc).offer.team().hp[i]>0){first=i;break;}
                if(first<0||press(mc,Act.KIT,first))next();
            }
            case 20->{
                if(!aligned(mc)||age<8)return false;
                if(crew>0)check(arms!=0&&silver==(safe?3:6),"armour receipt");
                if(!safe&&silver>=4&&press(mc,Act.WEAPON,0))next();
                else if(safe)next();
            }
            case 21->{
                if(!aligned(mc)||!safe&&!issued)return false;
                mc.screen.onClose();
                advanceDay=true;next();
            }
            case 22->{if(changedDay&&age>10&&face(mc,keeper))next();}
            case 23->{
                if(!aligned(mc)||age<9)return false;
                var q=panel(mc).offer;
                check(q.cost()==1&&q.tomorrow()==2&&q.team().delivered==1&&
                        panel(mc).button(Act.GIVE,0)==null,"old receipt or missing price");
                if(photo.test(mc,"rye_morning")){mc.screen.onClose();next();}
            }
            case 24->{
                if(mc.screen!=null||age<=9)return false;
                if(camp!=null)check(RoadCampVisual.burning()==safe,"wrong fire after mission");
                return true;
            }
            case 25->{
                var q=panel(mc).offer;
                check(q.team().last==(slain?Result.SLAIN:Result.MULE)&&q.team().failed==1&&q.tomorrow()==3&&q.cash()==4,"loss forecast");
                if(slain)check(q.place()==Place.FIELD&&!q.team().active()&&q.team().count()==0&&
                        q.team().delivered==0&&panel(mc).button(Act.GIVE,0)==null,"stale party");
                if(age>9&&photo.test(mc,"rye_result")){
                    mc.screen.onClose();
                    if(slain){step=24;age=0;}else{advanceDay=true;next();}
                }
            }
            case 26->{if(walking.go(mc,5.5,.5,.44))next();}
            case 27->{if(walking.go(mc,1,4.8,.45))next();}
            case 28->{if(walking.go(mc,2.34,46.9,.28))next();}
            case 29->{if(face(mc,merchant))next();}
            case 30->{
                if(!aligned(mc)||age<10)return false;
                var q=panel(mc).offer;
                check(changedDay&&q.team().dead==dead&&q.cost()==3&&q.cash()==4,"next day no scarcity");
                if(photo.test(mc,"rye_home"))next();
            }
            case 31->{if(press(mc,Act.HIRE,0))next();}
            case 32->{
                if(!aligned(mc)||age<9)return false;
                var q=panel(mc).offer;
                check(q.cash()==3&&q.team().dead==0&&q.team().count()==1&&q.team().armoured==0,"returned hire failed");
                if(photo.test(mc,"rye_rehire")){mc.screen.onClose();step=24;age=0;}
            }
            // Iron run. No dawn jump. Return by the woodland trail on foot and
            // take a second contract, deliberately retreating after a live hit.
            case 33->{if(mail.shop(mc,photo))next();}
            case 34->{if(mail.inventory(mc,photo,"rye_mail_worn"))mailSave=new AtlasSmokeMailSave(mc,save,scratch,seed);}
            case 35->{if(mail.inventory(mc,photo,"rye_mail_back"))next();}
            case 36->{if(returnByWoods(mc))next();}
            case 37->{if(walking.go(mc,1,4.8,.45))next();}
            case 38->{if(walking.go(mc,2.34,46.9,.28))next();}
            case 39->{if(face(mc,merchant))next();}
            case 40->{
                if(!aligned(mc)||age<8)return false;
                var v=panel(mc).offer;
                check(v.place()==Place.FARM&&v.cash()==3&&v.team().delivered==1&&v.team().count()==0,"missing return receipt");
                if(press(mc,Act.START,0))next();
            }
            case 41->{
                check(stage!=Stage.HOME||age<35,"second departure refused");
                direct.follow(mc,metres,5.65,.48);
                if(stage==Stage.FORK&&actual>=18){direct.stop(mc);next();}
            }
            case 42->{
                clickK(mc);
                if(panel(mc)!=null&&panel(mc).offer.team().stage==Stage.FORK&&age>8&&press(mc,Act.DIRECT,0))next();
            }
            case 43->{
                check(stage!=Stage.HOME,"second convoy lost before contact");
                if(mail.hit()){
                    if(photo.test(mc,"rye_mail_hit"))next();
                }else if(stage==Stage.FIGHT)melee(mc);
                else walking.go(mc,p.getX()<83?84:90.5,p.getX()<83?2.25:.5,.45);
            }
            case 44->{
                clickK(mc);
                if(press(mc,Act.ABORT,0)){token=0;next();}
            }
            case 45->{if(press(mc,Act.ABORT,0))next();}
            case 46->{
                if(stage!=Stage.HOME)return false;
                clickK(mc);
                if(aligned(mc)&&age>8){
                    check(panel(mc).offer.team().last==Result.FLED&&panel(mc).offer.cash()==3,"wrong retreat receipt");
                    mc.screen.onClose();step=24;age=0;
                }
            }
            case 47->{if(receiptChecked&&age>5&&face(mc,keeper))next();}
            case 48->{
                if(!aligned(mc)||age<7)break;
                var ui=panel(mc);
                check(ui.offer.place()==Place.SHELTER&&ui.offer.cash()==10&&ui.offer.resale()==(use==null?1:2),
                        "wrong equipment counter");
                AtlasSmokeRyeLoot.select(ui,"open");next();
            }
            case 49->{
                if(age<=6)break;
                if(use==null){
                    if(loot.offer(mc,photo)&&press(mc,Act.SELL_SPOIL,0))next();
                }else if(photo.test(mc,"rye_use_bundle")&&press(mc,Act.ARROWS,0))next();
            }
            case 50->{
                if(!aligned(mc)||age<7)break;
                if(use==null){
                    if(loot.repeat(mc,photo))next();
                    break;
                }
                if(!use.bought||p.getInventory().countItem(Items.ARROW)!=12)break;
                var ui=panel(mc);
                check(ui.offer.place()==Place.SHELTER&&ui.offer.cash()==9&&ui.offer.salvage()==0,"bad arrow receipt");
                ui.onClose();next();
            }
            case 51->{
                if(use!=null){
                    if(use.fire(mc,walking,photo)){step=24;age=0;}
                }else if(age>10&&face(mc,keeper))next();
            }
            case 52->{
                if(!aligned(mc)||age<7)break;
                loot.confirm(panel(mc));
                panel(mc).onClose();step=24;age=0;
            }
        }
        return false;
    }
    private boolean cleared(VoyageBook book,long time){
        var c=book.escorts.live(owner);
        if(c==null||c.last!=Result.SLAIN||c.failed!=1||c.delivered!=0||c.active()||c.run!=null||
                c.dead!=0||c.armoured!=0||c.food!=3||book.coins(owner)!=4||book.escorts.tomorrow(time)!=3)return false;
        for(int i=0;i<=MULE;i++)if(c.hp[i]!=0||c.feet[i]!=null||i<GUARDS&&(c.issue[i]!=0||c.trips[i]!=0))return false;
        return true;
    }
    private void paidLoot(ServerPlayer p,VoyageBook b,Company c){
        check(resume!=null&&resume.done()&&combat&&!passed&&paid&&!changedDay&&
                c.last==Result.DELIVERED&&c.delivered==1&&c.failed==0&&!c.spoils&&crew+dead==3&&
                choices==10&&silver==10&&b.coins(owner)==10&&p.serverLevel().getDifficulty()==Difficulty.NORMAL,
                "bad salvage delivery");
        loot.verify(p,order);
    }
    void verify(ServerPlayer p){
        if(gaze!=null)gaze.verify();
        if(camp!=null)camp.verify(p,safe,order,route.equals("rye_safe"));
        if(flee)AtlasSmokeCamp.survivors(p,order);
        if(singleSession()){
            measure(p.position(),p.tickCount);
            check(trace!=null&&packets>0,"missing movement observer");
            p.connection.connection.channel().pipeline().remove(STEPS);
            trace=null;
            log(route.toUpperCase(java.util.Locale.ROOT)+"_TRACE positionPackets="+packets+" batches="+batches+" peak="+peak);
        }
        var l=p.serverLevel();var b=VoyageBook.get(l);var c=b.escorts.live(owner);
        check(p.isAlive()&&mcGone(l)&&order!=null&&actual>=18&&stage==Stage.HOME&&
                !c.active()&&c.run==null&&choices>=(slain?3:loss?4:5)&&distance>(flee||slain?119:180),"incomplete trip");
        if(loot!=null){
            int cash=use==null?11:9;
            check(receiptChecked&&choices==11&&silver==cash&&b.coins(owner)==cash,"wrong sale count or balance");
            if(use!=null)use.verify(p,b,c,loot);
            else loot.verifySale(p,c,b);
        }else if(slain)check(fallen!=null&&p!=fallen&&respawned&&pressedRespawn&&deathFrame&&l.getDifficulty()==Difficulty.NORMAL&&
                combat&&hits==0&&!issued&&!paid&&silver==4&&choices==3&&cleared(b,l.getDayTime()),"bad slain outcome");
        else if(mail!=null){
            check(mailSave!=null&&mailSave.done()&&unsigned&&combat&&passed&&paid&&!changedDay&&c.last==Result.FLED&&
                    c.delivered==1&&c.failed==1&&choices==7&&silver==3&&crew==0&&dead==0&&
                    !issued&&hits==0&&distance>470&&b.coins(owner)==3,"wrong iron result");
            mail.verify(p,order);
        }else if(bow!=null){
            check(combat&&!passed&&paid&&!changedDay&&c.last==Result.DELIVERED&&c.delivered==1&&c.failed==0&&
                    choices==5&&silver==9&&b.coins(owner)==9&&crew+dead==2&&l.getDifficulty()==Difficulty.NORMAL,"bad bow delivery");
            bow.verify(p,order);
        }else check(loss?c.last==Result.MULE&&c.failed==1&&changedDay&&silver==3&&c.delivered==0&&
                b.escorts.quote(l.getDayTime())==3:flee?resume!=null&&resume.done()&&combat&&c.last==Result.FLED&&c.failed==1&&silver==1:
                safe==passed&&safe!=combat&&changedDay&&c.delivered==1&&c.last==Result.DELIVERED&&
                (!alone||crew==0&&silver==6&&issued)&&(crew==0||arms>0)&&b.escorts.quote(l.getDayTime())==1&&b.coins(owner)==silver,"bad ending");
        var read=VoyageBook.read(b.save(new net.minecraft.nbt.CompoundTag()));
        check(!read.locked()&&read.coins(owner)==silver&&read.escorts.live(owner).dead==c.dead,"unreadable result");
        if(slain)check(cleared(read,l.getDayTime()),"unreadable defeat");
        log("ESCORT_HEALTH difficulty="+l.getDifficulty()+" least="+leastHealth+" end="+p.getHealth());
        log("ESCORT_RESULT route="+route+" metres="+distance+" peak="+peak+" signed="+order+" silver="+silver+
                " survivors="+crew+" dead="+dead+" injured="+seenWound+" hits="+hits+" kit="+arms+" sword="+issued+
                " combat="+combat+" nextDay="+changedDay+" rejoin="+(resume!=null||mailSave!=null)+" inputs="+choices);
    }
    private boolean mcGone(net.minecraft.server.level.ServerLevel l){
        return AtlasSmokeCamp.released(l,owner,order);
    }
}
