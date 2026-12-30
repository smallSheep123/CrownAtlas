package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** Adventure captain. The server observer cannot send orders, advance the
 * clock, edit the ledger or change either actor's position or velocity. */
final class AtlasSmokeSeaRescue {
    static volatile AtlasSmokeSeaRescue active;
    static boolean drive(Minecraft mc,Mark mark){
        if(active==null){
            if(!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
            active=new AtlasSmokeSeaRescue(mc,mark.view().name());
        }
        try{
            boolean done=active.tick(mc);
            if(done)active.restore(mc);
            return done;
        }catch(RuntimeException failure){active.restore(mc);throw failure;}
    }
    static void observe(TickEvent.ServerTickEvent event){
        var a=active;
        if(a==null||event.phase!=TickEvent.Phase.END||a.host!=event.getServer()||a.failure!=null)return;
        try{a.read();}catch(RuntimeException failure){a.failure=failure;}
    }
    static int arrive(ServerPlayer p){
        var a=active;
        active=null;
        return a.verify(p);
    }

    private enum Phase {PIER,BOARD,SIGN,LOAD_ONE,SAIL,STERN,PILOT,TAKE,WHEEL,READY,RUN,JUMP,OUT,NEGATIVE,
        SWIM,THROW,HEAVE,REST,RESTART,UNDERWAY}
    private record Snapshot(ShipRecord.Stage stage,int load,VesselCourse course,int stable,int resumed){}
    private final AtlasSmokeHelm ui;
    private final MinecraftServer host;
    private final UUID who;
    private final int body;
    private final float health;
    private final boolean rail;
    private final AtlasSmokeSwimmer fairway;
    private volatile int under;
    private double lipStart,maxLead;
    private Vec3 pocket;
    private volatile UUID hull;
    private volatile Snapshot reading;
    private volatile RuntimeException failure;
    private volatile boolean requested,resuming;

    // Server thread only.
    private Windship original;
    private ShipRecord manifest;
    private long balance,stamp,parkedRevision;
    private VesselCourse parked;
    private int ticks,helm,helmLeft,over,stopped,splash,offer,firstPull,dry,stable,resumed,wet;
    private int grants,streak,longest,bottomAir=Integer.MAX_VALUE,wheel;
    private double maxSide,low=67,crest,climbed,fromY;
    private boolean gate,inside,returning;
    private static boolean overhang(Windship ship,double x,double z,double half){
        var above=new AABB(x-half,66.999,z-half,x+half,68.1,z+half);
        for(var piece:ship.getParts()){
            var box=piece.getBoundingBox();
            if(piece.canBeCollidedWith()&&box.minY==67&&box.maxY<68.1&&above.intersects(box))return true;
        }
        return false;
    }
    // Pick a navigable water coordinate using the actual, stationary part
    // boxes. Only the camera and W steer the swimmer to this point.
    private static Vec3 findLip(Windship ship){
        var f=ship.frame();
        for(double padding=.16;padding>=.04;padding-=.02)for(int row=0;row<=62;row++){
            double v=-6+(row%2==0?1:-1)*(row/2)*.05;
            for(double u=-5.35;u< -4.39;u+=.04){
                double x=f.wx(u,v),z=f.wz(u,v);
                if(!overhang(ship,x,z,.30-padding))continue;
                double h=.30+padding;
                var water=new AABB(x-h,62.5,z-h,x+h,66.8,z+h);
                boolean dry=false;
                for(var part:ship.getParts())if(part.canBeCollidedWith()&&part.getBoundingBox().intersects(water)){
                    dry=true;break;
                }
                if(!dry){
                    log("RAIL_TARGET yaw="+ship.getYRot()+" u="+u+" v="+v+" margin="+padding);
                    return new Vec3(u,0,v);
                }
            }
        }
        throw new IllegalStateException("no physical rail overhang at "+ship.getYRot());
    }
    private void read(){
        var p=host.getPlayerList().getPlayer(who);
        check(p!=null&&p.getId()==body&&p.isAlive()&&p.getHealth()>=health&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.getAbilities().flying&&
                p.serverLevel()==host.overworld(),"captain replaced or hurt");
        var level=p.serverLevel();
        if(hull==null)return;
        if(!(level.getEntity(hull) instanceof Windship ship))throw new IllegalStateException("ship no longer loaded");
        var book=VoyageBook.get(level);
        var v=book.find(hull);
        if(original==null){
            original=ship;manifest=v;balance=book.coins(who);stamp=v.revision;
        }
        check(ship==original&&v==manifest&&book.coins(who)==balance&&book.completed(who)==0&&
                v.wage()==0&&v.delivered==0&&v.course.from()==6&&v.course.to()==7,"ship or account replaced");
        if(SeaBerth.gate(6).equals(p.blockPosition()))gate=true;
        var c=v.course;
        ticks++;
        if(v.onDuty()){
            if(fairway!=null)fairway.sample(p,ship,v);
            check(v.owns(p)&&v.run==1&&book.contract(who)==v&&v.load==1&&v.job==ShipRecord.Job.CAPTAIN&&
                    book.occupied(7)&&!v.protection&&!v.training()&&v.raidState==0,"contract lost or changed");
            if(helm==0&&c.manual()){
                check(c.speed()>=.49&&c.progress()>130&&!c.pilotage()&&v.revision==stamp+4,"not at cruising speed");
                helm=ticks;
            }
            if(helm>0)watch(p,ship,v);
        }else check(helm==0,"voyage unexpectedly closed");
        reading=new Snapshot(v.stage,v.load,c,stable,resumed);
    }
    private void watch(ServerPlayer p,Windship ship,ShipRecord v){
        var c=v.course;
        var f=ship.frame();
        double u=-f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
        boolean on=ship.aboard(p);
        if(helmLeft==0&&!c.manual())helmLeft=ticks;
        if(over==0){
            crest=max(crest,p.getY());
            if(on)return;
            over=ticks;
            log("SEA_OUTSIDE tick="+ticks+" u="+u+" v="+z+" y="+p.getY()+" speed="+c.speed());
        }
        maxSide=max(maxSide,u);
        if(stopped==0&&c.speed()==0&&c.anchor()){
            stopped=ticks;parked=c;parkedRevision=v.revision;wheel=v.atWheel;
            check(!c.manual()&&wheel>0&&parkedRevision==stamp+6,"incorrect relinquish/park "+c);
            log("SEA_PARK tick="+ticks+" along="+c.progress()+" revision="+v.revision+" wheelTicks="+wheel);
        }
        check(stopped!=0||ticks-over<3,"ship sailed away");
        if(p.isInWater()){
            if(splash==0)splash=ticks;
            wet++;low=min(low,p.getY());bottomAir=min(bottomAir,p.getAirSupply());
        }
        if(stopped==0)return;
        if(!resuming)check(c.equals(parked),"ship moved before RESUME "+c);
        check(v.atWheel==wheel,"wheel time earned away from helm");
        if(!requested)check(!v.line.occupied()&&v.revision==parkedRevision,"unrequested rescue");
        boolean eligible=!on&&!v.line.occupied()&&c.speed()==0&&p.isInWater()&&p.getY()>61&&
                f.covers(p.getX(),p.getZ(),2.6);
        streak=eligible?streak+1:0;
        if(eligible){
            if(offer==0)offer=ticks;
            longest=max(longest,streak);
        }
        if(rail&&firstPull==0&&!requested)
            under=eligible&&overhang(ship,p.getX(),p.getZ(),.28)?under+1:0;
        if(v.line.occupied()){
            if(!inside){
                check(requested&&splash>0&&p.isInWater()&&!on&&v.revision==parkedRevision+1,"invalid winch request");
                grants++;firstPull=ticks;fromY=p.getY();
                if(rail){
                    check(under>=4&&overhang(ship,p.getX(),p.getZ(),.29),"hook missed rail lip");
                    lipStart=u;
                }
                log("SEA_PULL tick="+ticks+" u="+u+" v="+z+" y="+fromY+" eligibleTicks="+longest);
            }
            if(rail&&p.getY()<65)maxLead=max(maxLead,u-lipStart);
            climbed=max(climbed,p.getY()-fromY);
            returning|=on&&p.getY()>68.08;
        }
        inside=v.line.occupied();
        if(firstPull==0)return;
        if(!resuming)check(v.revision==parkedRevision+1,"duplicate pull");
        boolean restored=on&&p.onGround()&&abs(p.getY()-67)<.05&&!p.isInWater()&&!inside;
        if(dry==0&&restored)dry=ticks;
        if(dry>0){
            check(restored,"unsupported after rescue");
            stable++;
            if(!c.anchor()){
                check(resuming&&v.revision==parkedRevision+2&&c.sail()==2&&!c.manual(),"unapproved restart");
                resumed++;
            }
        }
    }

    // Client input is the same keyboard, HUD and visible panel as the helm test.
    private Phase phase=Phase.PIER;
    private Vec3 last;
    private int clock,changed,views,launched,wetAt,nearAt,hint,window,waiting;
    private double sideStep,verticalStep;
    private boolean high;
    private AtlasSmokeSeaRescue(Minecraft mc,String name){
        rail=name.equals("rescue_rail");
        fairway=name.equals("rescue_fairway")?new AtlasSmokeSwimmer():null;
        host=mc.getSingleplayerServer();who=mc.player.getUUID();body=mc.player.getId();
        health=mc.player.getHealth();last=mc.player.position();ui=new AtlasSmokeHelm(mc,false,false);
    }
    private void restore(Minecraft mc){
        mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        ui.restore(mc);
    }
    private void next(Phase value){phase=value;changed=clock;log("SEA_STAGE "+phase+" tick="+clock);}
    private boolean photo(Minecraft mc,String name){
        if(!ui.photo(mc,"sea_"+name))return false;
        views++;return true;
    }
    private static void face(Minecraft mc,Windship ship,double x,double z,float pitch){
        var p=mc.player;
        var f=ship.frame();
        double dx=f.wx(x,z)-p.getX(),dz=f.wz(x,z)-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(pitch);
    }
    private boolean tick(Minecraft mc){
        if(failure!=null)throw failure;
        mc.options.hideGui=false;
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        var p=mc.player;
        int age=++clock-changed;
        var delta=p.position().subtract(last);
        sideStep=max(sideStep,delta.horizontalDistance());verticalStep=max(verticalStep,abs(delta.y));
        last=p.position();
        check(age<(phase==Phase.PILOT?(fairway!=null?4400:rail?2250:1650):450)&&p.getId()==body&&p.isAlive()&&p.getHealth()>=health&&
                !p.isPassenger()&&!p.getAbilities().flying&&sideStep<1.55&&verticalStep<1.35&&!mc.isPaused(),
                "sea rescue "+phase+" feet="+last+" age="+age+" server="+reading+" step="+sideStep+"/"+verticalStep);
        Windship ship=null;
        for(var entity:mc.level.entitiesForRendering())if(entity instanceof Windship s&&p.distanceToSqr(s)<32*32){
            check(ship==null,"duplicate ship");ship=s;
        }
        if(ship==null){check(hull==null,"missing client ship");return false;}
        if(hull==null)hull=ship.getUUID();
        check(hull.equals(ship.getUUID()),"different hull");
        var r=reading;
        if(r==null)return false;
        var c=r.course;
        var f=ship.frame();
        double u=-f.u(p.getX(),p.getZ()),z=f.v(p.getX(),p.getZ());
        if(p.isInWater()){
            if(wetAt==0)wetAt=clock;
            if(!requested)mc.options.keyJump.setDown(p.getY()<63.3);
        }
        switch(phase){
            case PIER -> {
                var fence=mc.level.getBlockState(SeaBerth.gate(6));
                if(age>45&&fence.is(Blocks.SPRUCE_FENCE_GATE)&&fence.getValue(BlockStateProperties.OPEN))next(Phase.BOARD);
            }
            case BOARD -> {
                if(ui.walk(mc,ship,-1.4,0)&&p.onGround()&&ship.aboard(p)){
                    ui.board(mc);next(Phase.SIGN);
                }
            }
            case SIGN -> {if(age>10&&ui.clicked(mc,CAPTAIN))next(Phase.LOAD_ONE);}
            case LOAD_ONE -> {
                if(age>10&&r.stage==ShipRecord.Stage.SIGNED&&ui.clicked(mc,LOAD))next(Phase.SAIL);
            }
            case SAIL -> {if(age>10&&r.load==1&&ui.clicked(mc,CAST))next(Phase.STERN);}
            case STERN -> {
                if(age>12&&mc.screen instanceof SailClientPanel&&r.stage==ShipRecord.Stage.SAILING)ui.board(mc);
                if(mc.screen==null&&ui.walk(mc,ship,-1.28,-6.72))next(Phase.PILOT);
            }
            case PILOT -> {
                face(mc,ship,0,-8,12);
                if(c.progress()>=(fairway!=null?AtlasSmokeSwimmer.START-8:rail?577:166)&&c.speed()>=.49&&!c.pilotage()){ui.board(mc);next(Phase.TAKE);}
            }
            case TAKE -> {if(age>10&&ui.clicked(mc,HELM))next(Phase.WHEEL);}
            case WHEEL -> {
                if(age>10&&c.manual()&&photo(mc,"wheel")){ui.board(mc);next(Phase.READY);}
            }
            case READY -> {
                if(age>=6&&mc.screen==null&&c.manual()&&p.onGround())next(Phase.RUN);
            }
            case RUN -> {
                face(mc,ship,-10,z,12);
                mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);
                check(p.onGround()&&u<2.94&&c.manual(),"missed sprint jump "+u+" "+z);
                if(u>=2.13&&p.isSprinting()){
                    log("SEA_JUMP u="+u+" v="+z+" speed="+c.speed()+" yaw="+c.yaw());
                    launched=clock;mc.options.keyJump.setDown(true);next(Phase.JUMP);
                }
            }
            case JUMP -> {
                if(u<5.1){mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);}
                high|=p.getY()>68.08&&!p.onGround();
                if(p.isInWater()){
                    check(high,"did not clear rail");next(Phase.OUT);
                }
            }
            case OUT -> {
                if(fairway!=null){
                    face(mc,ship,-26,-7,-6);
                    if(u<18.6)mc.options.keyUp.setDown(true);
                    else if(fairway.held>=24){
                        check(!SailClient.canRescue()&&c.anchor()&&c.speed()==0,"distant rescue");
                        ui.board(mc);next(Phase.NEGATIVE);
                    }
                    break;
                }
                face(mc,ship,-15,z,-6);
                if(u<7.65)mc.options.keyUp.setDown(true);
                else if(age>7){
                    check(!SailClient.canRescue()&&c.anchor()&&c.speed()==0,"open water offered rescue");
                    ui.board(mc);next(Phase.NEGATIVE);
                }
            }
            case NEGATIVE -> {
                if(fairway!=null)fairway.watch(mc);
                else face(mc,ship,-3,-6,-18);
                check(mc.screen==null&&!SailClient.canRescue()&&u>7.1,"remote board/rescue");
                if(age>=16&&photo(mc,"water"))next(Phase.SWIM);
            }
            case SWIM -> {
                if(rail){
                    if(pocket==null)pocket=findLip(ship);
                    face(mc,ship,pocket.x,pocket.z,-15);
                    if(under==0&&!overhang(ship,p.getX(),p.getZ(),.28)&&
                            (u>5.92||age%4==0))mc.options.keyUp.setDown(true);
                }else{
                    face(mc,ship,-2,-6,-15);
                    if(u>5.48)mc.options.keyUp.setDown(true);
                }
                if(nearAt==0&&p.isInWater()&&p.getY()>61&&f.covers(p.getX(),p.getZ(),2.6))nearAt=clock;
                if(SailClient.canRescue()){
                    if(hint==0)hint=clock;
                    window++;
                    if(window>=26&&u<5.6&&(!rail||under>=7)&&photo(mc,"line"))next(Phase.THROW);
                }else window=0;
            }
            case THROW -> {
                if(rail&&under<4){
                    face(mc,ship,pocket.x,pocket.z,-15);
                    if(age%4==0)mc.options.keyUp.setDown(true);
                    return false;
                }
                if(age>1&&SailClient.canRescue()){
                    check(mc.screen==null,"unexpected menu");
                    mc.options.keyJump.setDown(false);
                    requested=true;waiting=clock;ui.board(mc);next(Phase.HEAVE);
                }
            }
            case HEAVE -> {
                check(mc.screen==null,"rescue opened panel");
                if(r.stable>=5&&p.onGround()&&ship.aboard(p)&&!p.isInWater())next(Phase.REST);
            }
            case REST -> {
                face(mc,ship,0,-8,15);
                if(r.stable>=36&&!SailClient.canRescue()&&photo(mc,"rest")){
                    check(c.anchor()&&c.speed()==0,"captain resumed early");ui.board(mc);next(Phase.RESTART);
                }
            }
            case RESTART -> {
                if(age>12&&mc.screen instanceof SailClientPanel&&photo(mc,"resume")){
                    resuming=true;check(ui.clicked(mc,RESUME),"no resume after rescue");next(Phase.UNDERWAY);
                }
            }
            case UNDERWAY -> {
                if(r.resumed>=58&&c.speed()>.20&&!c.anchor()&&ship.aboard(p)&&p.onGround()){
                    ui.board(mc);check(mc.screen==null,"manifest stayed open");
                    log("SEA_INPUT fall="+(wetAt-launched)+" swim="+(nearAt-wetAt)+" promptDelay="+(hint-nearAt)+
                            " visible="+window+" waitToPress="+(waiting-hint)+" maxHorizontal="+sideStep+" maxY="+verticalStep);
                    return true;
                }
            }
        }
        return false;
    }
    private int verify(ServerPlayer p){
        if(failure!=null)throw failure;
        if(fairway!=null)fairway.verify();
        var v=VoyageBook.get(p.serverLevel()).find(hull);
        check(gate&&v==manifest&&v.owns(p)&&v.course.progress()>parked.progress()+6&&v.load==1&&
                v.revision==parkedRevision+2&&v.wage()==0&&v.onDuty()&&v.atWheel==wheel&&
                helmLeft>=helm&&over>=helmLeft&&splash>over&&stopped-over<=2&&maxSide>7.1&&low<64&&
                offer>0&&longest>=18&&firstPull>offer&&grants==1&&climbed>2.7&&returning&&
                dry>firstPull&&dry-firstPull<=85&&stable>=36&&resumed>=58&&p.getHealth()>=health&&
                views==5&&nearAt>0&&hint>=nearAt&&window>=26,"incomplete rescue");
        if(rail){
            log("RAIL_CLEAR under="+under+" lead="+maxLead+" yaw="+parked.yaw()+" wait="+(firstPull-offer));
            check(under>=4&&maxLead>.04&&maxLead<=1.7,"no physical pull past overhang");
        }
        log("SEA_RETURN pass=true shots="+views+" helmTicks="+wheel+" helmToExit="+(over-helm)+
                " helmReleaseBeforeExit="+(over-helmLeft)+" brakeTicks="+(stopped-over)+" wetTicks="+wet+
                " minY="+low+" minAir="+bottomAir+" maxSide="+maxSide+" eligible="+longest+
                " gripToGround="+(dry-firstPull)+" stableTicks="+stable+" resumed="+resumed+
                " pauseAt="+parked.progress()+" progress="+v.course.progress()+" cargo="+v.load+
                " hp="+p.getHealth()+" balance="+balance+" sameHull=true sameContract=true");
        return views;
    }
}
