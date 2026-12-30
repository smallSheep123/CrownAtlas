package cn.crownatlas;

import java.nio.file.Path;
import java.util.UUID;
import net.minecraftforge.event.entity.player.PlayerEvent;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Native Salt Cliff passenger. Only normal W, B and visible buttons.
 * The server observer never moves an actor or changes a clock or ledger. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBerth {
    private static volatile AtlasSmokeBerth active;
    private static final SeaEncounterRoute.Site FIRST=SeaEncounterRoute.sites(6,7).get(0);
    private static final SailOrder[] ORDERS={PASSAGE,CAST,REST_EVENT,REST_PORT,SETTLE,PASSAGE,CAST,REST_PORT};
    private volatile MinecraftServer host;
    private final AtlasSmokeBerthSave reload;
    private boolean reloaded;
    private final UUID owner;
    private volatile UUID hull;
    private volatile RuntimeException failure;
    private volatile int phase,clicked;
    private volatile boolean deck,inBunk,marked,clear;
    private volatile double along;
    private int entity=-1,landTicks,clockChecks;
    private boolean crossed;
    private long origin=-1,offset,arrival,initialDay;
    private Vec3 last;
    private int step,age,ticks,opened,lastB=-50,photos,stable;
    private int deckStand;
    private long reportedRevision=-1;
    private CompletableFuture<Boolean> writing;
    private String label;

    static boolean matches(AtlasSmokeViews.View v){return v.name().equals("berth_salt")||v.name().equals("berth_risk")||v.name().equals("berth_rejoin");}
    private AtlasSmokeBerth(Minecraft mc,boolean risk,AtlasSmokeBerthSave reload){
        this.reload=reload;
        this.risk=risk;
        host=mc.getSingleplayerServer();owner=mc.player.getUUID();
        check(host!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null&&!mc.options.hideGui&&
                mc.player.blockPosition().equals(SeaBerth.start())&&abs(mc.player.getYRot()+90)<.5,"not a native passenger");
    }
    static boolean drive(Minecraft mc,AtlasSmokeViews.View view,Path save,String scratch,long seed){
        if(active!=null&&active.failure!=null)throw active.failure;
        // The title screen and early join ticks have no local player.
        if(active!=null&&active.reload!=null&&active.step==7&&!active.reloaded){
            active.reloaded=active.reload.resume(mc);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(active==null)active=new AtlasSmokeBerth(mc,view.name().equals("berth_risk"),
                view.name().equals("berth_rejoin")?new AtlasSmokeBerthSave(mc,save,scratch,seed):null);
        return active.client(mc);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent e){
        var a=active;
        if(a==null||a.reload==null||!a.reload.offline()||!(e.getEntity() instanceof ServerPlayer p))return;
        try{
            check(a.host!=p.serverLevel().getServer(),"host not restarted");
            a.reload.login(p);
            a.last=p.position();
            a.along=VoyageBook.get(p.serverLevel()).contract(a.owner).course.progress();
            a.entity=-1; // Network IDs are assigned afresh. The UUID must not change.
            a.deck=a.inBunk=false;
            a.host=p.serverLevel().getServer();
        }catch(RuntimeException bad){a.failure=bad;}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(TickEvent.ServerTickEvent e){
        var a=active;
        if(a==null||e.phase!=TickEvent.Phase.END||a.host!=e.getServer()||a.failure!=null)return;
        if(a.reload!=null&&a.reload.offline())return;
        try{a.sample();}catch(RuntimeException bad){a.failure=bad;}
    }
    private static boolean bunk(double u,double v){
        return u>=-3.2&&u<=-2&&v>=-7.7&&v<=-5.6;
    }
    private void sample(){
        var p=host.getPlayerList().getPlayer(owner);
        var l=host.overworld();
        check(p!=null&&p.serverLevel()==l&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&
                !p.getAbilities().flying&&p.getY()>=65.94,"lost passenger");
        var book=VoyageBook.get(l);
        long cash=book.coins(owner),now=l.getGameTime();
        boolean jump=book.elapsed!=offset;
        check(!book.locked()&&book.elapsed>=offset,"ledger changed");
        if(last!=null&&!jump)check(last.distanceTo(p.position())<1.85,"unexpected displacement "+last+" -> "+p.position());
        last=p.position();
        if(hull==null)return;
        var v=book.find(hull);
        if(reload!=null&&reload.pending(p,book,v))return;
        check(v!=null&&l.getEntity(hull) instanceof Windship,"hull lost");
        var ship=(Windship)l.getEntity(hull);
        if(entity<0)entity=ship.getId();
        check(entity==ship.getId(),"hull replaced");
        var f=ship.frame();
        double u=f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
        deck=ship.aboard(p)&&abs(p.getY()-67)<.02;
        inBunk=deck&&bunk(u,z);
        if(v.revision!=reportedRevision){
            reportedRevision=v.revision;
            log("BERTH_REVISION n="+v.revision+" inBunk="+inBunk+" u="+u+" v="+z+" pilot="+v.course.progress()+
                    " role="+v.job+" options="+book.rest.choices(p,ship,v,book)+" day="+l.getDayTime());
        }
        if(v.free()){
            check(!jump&&book.contract(owner)==null,"invalid release");
            if(phase==0){
                check(cash==6&&offset==0&&v.port()==6&&book.completed(owner)==0,"not a fresh manifest");
                return;
            }
            check(phase>=4&&(clicked==5||risk&&clicked==6)&&cash==3&&v.port()==7&&book.completed(owner)==1,"duplicate charge or incomplete crossing");
            var gate=SeaBerth.gate(7);
            if(p.getBlockX()==gate.getX()&&p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG)){
                AtlasSmokeArrival.gates(l,7,true);crossed=true;
            }
            phase=5;
            return;
        }
        if(risk&&v.run==2){returning(p,v,book,jump,now);return;}
        check(v.owns(p)&&v.run==1&&v.job==ShipRecord.Job.PASSAGE&&v.load==0&&v.wage()==0&&
                v.raidState==0&&!v.protection&&v.course.from()==6&&v.course.to()==7&&book.contract(owner)==v&&
                cash==3&&book.completed(owner)==0&&deck,"wrong ticket or deck "+p.position()+" u="+u+" v="+z);
        if(v.stage==ShipRecord.Stage.SIGNED){
            check(phase<=1&&clicked>=1&&v.sailingTicks==0&&book.elapsed==0,"wrong booking");
            phase=1;
            return;
        }
        if(origin<0){
            check(phase==1&&v.onDuty()&&clicked>=2&&v.course.progress()<1&&inBunk,"bad departure");
            origin=now-v.sailingTicks;
            initialDay=l.getDayTime()-now;
            phase=2;
        }
        if(reload!=null&&phase<=3)reload.watch(p,ship,v,book);
        var c=v.course;
        check(c.progress()>=along&&!c.manual()&&(jump||c.progress()-along<=.501),"unaccounted sailing "+c);
        along=c.progress();
        if(jump){
            check((phase==2||phase==3)&&clicked==phase+1&&inBunk,"unrequested rest "+phase+" "+u+","+z);
            long authentic=now-origin-(reload==null?0:reload.pause());
            check(abs(v.sailingTicks-(authentic+book.elapsed))<=2,"double counted crossing: voyage="+
                    v.sailingTicks+" real="+authentic+" elapsed="+book.elapsed);
            check(abs(l.getDayTime()-now-initialDay-book.elapsed)<=2,"calendar not in step");
            if(phase==2){
                double ahead=FIRST.along()-along;
                check(v.onDuty()&&ahead>74.5&&ahead<=75&&FIRST.equals(MooringPass.at(c))&&
                        MooringPass.arrival(FIRST,c),"missed first encounter "+c);
            }else{
                check(marked&&v.stage==ShipRecord.Stage.ARRIVAL&&v.port()==7&&c.arrived()&&
                        round(along)==15148&&v.sailingTicks>=31887,"missed berth ticks="+v.sailingTicks+" marked="+marked+" "+c);
                arrival=v.sailingTicks;
            }
            log("BERTH_WAKE stop="+(phase==2?"SIGHT":"PORT")+" along="+along+" added="+(book.elapsed-offset)+
                    " real="+authentic+" elapsed="+book.elapsed+" voyage="+v.sailingTicks+" u="+u+" v="+z+" cash="+cash);
            offset=book.elapsed;clockChecks++;phase++;
        }
        if(phase==3){
            if(v.mooring.sight()!=null&&FIRST.equals(MooringPass.at(c)))marked=true;
            clear=along>FIRST.along()+82&&!v.mooring.visible();
        }
        if(phase==4){
            check(v.stage==ShipRecord.Stage.ARRIVAL&&v.sailingTicks==arrival&&c.arrived(),"stale arrival");
            AtlasSmokeArrival.gates(l,7,true);landTicks++;
        }
    }

    // Optional second ticket. No synthetic history, raid or cached vessel.
    private static final int STATION=OffingCourse.station(7,6);
    private final boolean risk;
    private long backOrigin=-1,backOffset;
    private int moving,hook;
    private volatile int attacker=-1;
    private volatile boolean refused,climbed;
    private UUID rival;

    private void returning(ServerPlayer p,ShipRecord v,VoyageBook b,boolean jump,long now){
        var c=v.course;
        check(phase>=5&&v.run==2&&v.owns(p)&&b.contract(owner)==v&&v.job==ShipRecord.Job.PASSAGE&&
                c.from()==7&&c.to()==6&&!c.manual()&&!v.protection&&v.load==0&&deck&&
                b.coins(owner)==0&&b.completed(owner)==1,"incorrect return ticket");
        if(v.stage==ShipRecord.Stage.SIGNED){
            check(!jump&&phase<=6&&clicked>=6&&v.sailingTicks==0&&crossed&&landTicks>=20&&
                    arrival>=31887&&clockChecks==2,"skipped first landing");
            phase=6;
            return;
        }
        check(v.onDuty(),"skipped return raid");
        if(backOrigin<0){
            check(phase==6&&clicked==7&&inBunk&&c.progress()<1,"missed second departure");
            backOrigin=now-v.sailingTicks;
            backOffset=offset;
            phase=7;
            along=0;
        }
        if(jump){
            double lead=STATION-c.progress();
            check(phase==7&&clicked==8&&inBunk&&v.raidState==0&&lead>119.5&&lead<=120&&
                    abs(v.sailingTicks-(now-backOrigin+b.elapsed-backOffset))<=2&&
                    abs(p.serverLevel().getDayTime()-now-initialDay-b.elapsed)<=2,"incorrect danger stop "+c);
            log("BERTH_WAKE stop=DANGER along="+c.progress()+" left="+lead+" real="+(now-backOrigin)+
                    " elapsed="+b.elapsed+" voyage="+v.sailingTicks+" cash=0");
            offset=b.elapsed;clockChecks++;
            phase=8;
        }else{
            double delta=c.progress()-along;
            check(delta>=0&&delta<=.501,"second jump over danger "+along+"->"+c.progress());
            if(phase==8&&delta>0){check(abs(delta-.5)<.0001,"unexpected pilot speed");moving++;}
        }
        along=c.progress();
        if(along<STATION){
            check(v.raidState==0&&!v.raid.underway(),"premature cutter");
            return;
        }
        var chase=v.raid;
        check(v.raidState==1&&chase.underway()&&chase.raider()!=null,"missed natural raid "+along);
        if(phase==8){
            check(refused&&moving==240&&along<STATION+.5&&chase.course().elapsed()==0,"no reactivity "+moving);
            rival=chase.boat().getUUID();attacker=chase.raider().getId();
            log("BERTH_DANGER station="+STATION+" along="+along+" normalTicks="+moving+" cutter="+rival);
            phase=9;
        }
        check(rival.equals(chase.boat().getUUID())&&attacker==chase.raider().getId(),"pursuer replaced");
        if(chase.cuttable())hook++;
        if(chase.boarding()&&chase.raider().onWindship()){
            check(hook==OffingCourse.CUT&&chase.duelling(p,v),"incomplete boarder");
            climbed=true;
        }
    }

    private boolean refused(Minecraft mc){
        check(phase==8,"lost warning window");
        if(mc.screen==null){
            opened=0;
            if(ticks-lastB>=15){lastB=ticks;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel,"missing danger panel");
        if(++opened<8)return false;
        var s=AtlasSmokeHooks.received();
        check(s!=null&&s.ship().equals(hull)&&s.owner()&&s.from()==7&&s.to()==6&&s.balance()==0&&
                s.stage()==ShipRecord.Stage.SAILING&&SailClient.current(s)&&!s.has(WAKE)&&
                !s.has(REST_PORT)&&!s.has(REST_EVENT),"still offering rest at danger");
        for(var child:mc.screen.children())if(child instanceof AbstractWidget w&&w.visible&&w.active)
            for(var action:new SailOrder[]{REST_PORT,REST_EVENT})
                check(!w.getMessage().getString().equals(SailText.action(action).getString()),"clickable rest at danger");
        if(!photo(mc,"warning"))return false;
        check(!SailClient.choose(s,REST_PORT)&&!SailClient.choose(s,REST_EVENT),"managed to sleep through raid");
        log("BERTH_REFUSED along="+along+" revision="+s.revision()+" aboard=true");
        mc.screen.onClose();
        refused=true;
        return true;
    }

    private int confirmRaid(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        var v=b.contract(owner);
        check(step==22&&phase==9&&clicked==8&&photos==15&&marked&&crossed&&clockChecks==3&&
                b.elapsed==offset&&b.completed(owner)==1&&b.coins(owner)==0&&v!=null&&v.id.equals(hull)&&
                v.run==2&&v.raidState==1&&v.raid.duelling(p,v)&&climbed&&refused&&moving>=220&&hook==60,
                "incomplete return assault");
        log("BERTH_RISK_OK tickets=2 completed=1 balance=0 refused=true lead="+moving+" hook="+hook+
                " attacker="+attacker+" photos="+photos);
        return photos;
    }

    private void next(){step++;age=stable=opened=0;}
    private boolean photo(Minecraft mc,String id){
        if(writing==null){
            label=id;writing=AtlasSmokePackTurn.capture(mc,(risk?"berth_risk_":reload!=null?"berth_rejoin_":"berth_salt_")+id);
        }
        check(id.equals(label),"changed shot");
        if(!writing.isDone())return false;
        check(writing.join(),"missing frame "+id);
        writing=null;photos++;log("BERTH_SHOT "+id);return true;
    }
    private boolean order(Minecraft mc,SailOrder op){
        if(mc.screen==null){
            opened=0;
            if(ticks-lastB>=15){lastB=ticks;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel,"unexpected UI "+mc.screen);
        if(++opened<7)return false;
        var state=AtlasSmokeHooks.received();
        if(state==null||!state.ship().equals(hull)||!state.has(op))return false;
        boolean retry=reload!=null&&op==REST_EVENT&&clicked==3&&reload.retrying();
        check((retry||ORDERS[clicked]==op)&&state.balance()==(clicked==0?6:clicked<=5?3:0)&&
                (op==PASSAGE||state.owner()&&state.job()==ShipRecord.Job.PASSAGE)&&!state.has(WAKE),"wrong panel "+op);
        var label=(op==SETTLE?SailText.get("finish"):SailText.action(op)).getString();
        var ui=mc.screen;
        for(var child:ui.children())if(child instanceof AbstractWidget b&&b.active&&b.visible&&
                b.getMessage().getString().equals(label)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(x>0&&x<ui.width&&y>0&&y<ui.height&&ui.getChildAt(x,y).orElse(null)==b,"covered button "+op);
            if(!photo(mc,(retry?"retry_":clicked>=5?"home_":"")+op.name().toLowerCase(java.util.Locale.ROOT)))return false;
            if(retry)reload.retried();else clicked++;
            check(ui.mouseClicked(x,y,0),"missed "+op);ui.mouseReleased(x,y,0);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("BERTH_CLICK "+op+" balance="+state.balance()+" revision="+state.revision());
            return true;
        }
        throw new IllegalStateException("missing visible button "+op);
    }
    private static void look(Minecraft mc,double x,double z,float pitch){
        var p=mc.player;
        float yaw=(float)toDegrees(atan2(p.getX()-x,z-p.getZ()));
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(pitch);
    }
    private boolean walk(Minecraft mc,ShipFrame f,double u,double v){
        var p=mc.player;
        check(mc.screen==null,"menu blocks deck walk");
        if(hypot(f.u(p.getX(),p.getZ())-u,f.v(p.getX(),p.getZ())-v)>.34){
            look(mc,f.wx(u,v),f.wz(u,v),17);mc.options.keyUp.setDown(true);stable=0;return false;
        }
        return ++stable>=9&&p.onGround();
    }

    private boolean client(Minecraft mc){
        var p=mc.player;
        check(mc.getSingleplayerServer()==host&&owner.equals(p.getUUID())&&p.isAlive()&&!mc.isPaused()&&
                ++ticks<6100&&++age<1800,"berth timeout step="+step+" phase="+phase+" along="+along+" feet="+p.position());
        mc.options.keyUp.setDown(false);
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&(hull==null||hull.equals(w.getUUID()))){
            check(ship==null,"multiple berths");ship=w;
        }
        if(ship==null)return false;
        if(hull==null)hull=ship.getUUID();
        var f=ship.frame();
        boolean standing=deck&&ship.aboard(p)&&p.onGround()&&abs(p.getY()-67)<.02;
        switch(step){
            case 0->{
                var gate=mc.level.getBlockState(SeaBerth.gate(6));
                if(age<40||!gate.is(Blocks.SPRUCE_FENCE_GATE)||!gate.getValue(BlockStateProperties.OPEN))break;
                if(f.u(p.getX(),p.getZ())< -1.8)mc.options.keyUp.setDown(true);
                else if(standing&&++stable>8)next();
            }
            case 1->{if(standing&&order(mc,PASSAGE))next();}
            case 2->{
                if(phase!=1||!walk(mc,f,-1.75,-3.6))break;
                look(mc,f.wx(-2.7,-6.65),f.wz(-2.7,-6.65),22);
                if(stable>16&&photo(mc,"bunk"))next();
            }
            case 3->{if(walk(mc,f,-2.7,-6.65)&&inBunk)next();}
            case 4->{if(standing&&inBunk&&order(mc,CAST))next();}
            case 5->{if(phase==2&&standing&&inBunk&&along>=26&&order(mc,REST_EVENT))next();}
            case 6->{
                if(reload!=null&&reload.retrying()){
                    if(reload.ready(mc,this::photo))order(mc,REST_EVENT);
                    break;
                }
                if(phase!=3||!standing)break;
                look(mc,FIRST.x(),FIRST.z(),8);
                if(!marked||along<FIRST.along()-38)break;
                boolean actual=false;
                for(var e:mc.level.entitiesForRendering())if(e instanceof MooringTarget t&&t.source()==ship&&
                        hypot(t.getX()-FIRST.x(),t.getZ()-FIRST.z())<1)actual=true;
                if((actual||writing!=null)&&++stable>5&&photo(mc,"sight"))next();
            }
            case 7->{
                if(reload!=null&&(!standing||!reload.proof(mc,this::photo)))break;
                if(!clear||!standing)break;
                // On a moving deck client feet can trail the server's by a
                // step after waking. Walk back to the middle of the blanket.
                if(mc.screen==null){
                    if(!inBunk||hypot(f.u(p.getX(),p.getZ())+2.70,f.v(p.getX(),p.getZ())+6.65)>.4){
                        deckStand=0;walk(mc,f,-2.70,-6.65);
                        break;
                    }
                    if(++deckStand<15)break;
                }
                if(inBunk&&order(mc,REST_PORT))next();
            }
            case 8->{
                if(age==10||age==40||age==90){
                    var s=AtlasSmokeHooks.received();
                    log("BERTH_WAIT age="+age+" last="+SailClient.notice()+" options="+(s==null?"none":s.options())+
                            " rev="+(s==null?-1:s.revision())+" phase="+phase);
                    check(age<90||phase==4||s!=null&&s.has(WAKE),"port rest rejected");
                }
                if(phase!=4||!standing||!inBunk||!ship.mooring())break;
                var gate=SeaBerth.gate(7);
                look(mc,gate.getX()+.5,gate.getZ()+.5,5);
                if(++stable>24){
                    int crew=0;
                    for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&w.onWindship()&&
                            w.identity().startsWith("deck/"+hull+"/")&&w.distanceToSqr(ship)<15*15)crew++;
                    if(crew<4){check(age<360,"lost deck crew on arrival "+crew);break;}
                    check(crew==4,"duplicate deck crew "+crew);
                    if(photo(mc,"arrival")){
                        log("BERTH_VISIBLE crew="+crew+" deck="+standing+" v="+f.v(p.getX(),p.getZ()));
                        next();
                    }
                }
            }
            case 9->{if(standing&&order(mc,SETTLE))next();}
            case 10->{if(phase==5&&walk(mc,f,-1.7,.65))next();}
            case 11->{
                var gate=SeaBerth.gate(7);
                double x=gate.getX()+8.5;
                if(p.getX()<x){
                    look(mc,min(x,p.getX()+2),gate.getZ()+1.15,9);
                    mc.options.keyUp.setDown(true);
                }else next();
            }
            case 12->{
                look(mc,ship.getX(),ship.getZ(),-7);
                if(age>32&&p.onGround()&&!ship.aboard(p)&&photo(mc,"ashore")){
                    if(!risk)return true;
                    next();
                }
            }
            case 13->{if(walk(mc,f,1.7,.65)&&standing)next();}
            case 14->{if(standing&&order(mc,PASSAGE))next();}
            case 15->{if(phase==6&&walk(mc,f,-1.75,.65))next();}
            case 16->{if(walk(mc,f,-2.7,-6.65)&&inBunk)next();}
            case 17->{if(standing&&inBunk&&order(mc,CAST))next();}
            case 18->{if(phase==7&&standing&&inBunk&&along>=26&&order(mc,REST_PORT))next();}
            case 19->{if(phase==8&&standing&&inBunk&&refused(mc))next();}
            case 20->{
                var boat=ship.rival();
                if(boat==null)break;
                look(mc,boat.getX(),boat.getZ(),7);
                if(boat.distanceToSqr(p)<35*35&&++stable>5&&photo(mc,"chase"))next();
            }
            case 21->{
                if(mc.level.getEntity(attacker) instanceof Wayfarer w){
                    look(mc,w.getX(),w.getZ(),6);
                    if(climbed&&w.onWindship()&&++stable>=5)next();
                }
            }
            case 22->{
                if(mc.level.getEntity(attacker) instanceof Wayfarer w&&w.onWindship()){
                    look(mc,w.getX(),w.getZ(),6);
                    if(age>=4)return photo(mc,"boarding");
                }
            }
        }
        if(ticks%150==0)log("BERTH_STEP tick="+ticks+" step="+step+" phase="+phase+" menu="+mc.screen+
                " along="+along+" deck="+deck+" local="+f.u(p.getX(),p.getZ())+","+f.v(p.getX(),p.getZ())+
                " mark="+marked+" clear="+clear+" serverBunk="+inBunk+" grounded="+standing+
                " boardTick="+lastB+" feet="+p.position());
        return false;
    }

    static int arrive(ServerPlayer p){
        var a=active;active=null;
        if(a.failure!=null)throw a.failure;
        if(a.risk)return a.confirmRaid(p);
        if(a.reload!=null)a.reload.verify();
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        check(a.step==12&&a.phase==5&&a.clicked==5&&a.photos==(a.reload==null?9:12)&&a.marked&&a.crossed&&a.clockChecks==2&&
                a.landTicks>=20&&a.offset==b.elapsed&&b.coins(a.owner)==3&&b.completed(a.owner)==1&&
                b.contract(a.owner)==null&&b.find(a.hull).free()&&p.onGround()&&abs(p.getY()-66)<.05&&
                p.getX()>SeaBerth.gate(7).getX()+7,"partial berth crossing");
        var saved=VoyageBook.read(b.save(new net.minecraft.nbt.CompoundTag()));
        check(!saved.locked()&&saved.elapsed==a.offset&&saved.coins(a.owner)==3&&saved.completed(a.owner)==1&&
                saved.contract(a.owner)==null,"ticket or time lost on read");
        log("BERTH_OK sight="+FIRST.index()+" voyage="+a.arrival+" elapsed="+a.offset+
                " shots="+a.photos+" completed=1 fare=3 balance=3 ashore="+p.position());
        return a.photos;
    }
}
