package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static org.lwjgl.glfw.GLFW.*;

/** Isolated salt route. The one closed-save change takes place before
 * reload. Subsequent commands use normal menus, keyboard and aiming. */
final class AtlasSmokeOffing {
    private final int mark;
    static final int SHOTS=5;
    final SailOrder sign;
    final int cargo;
    private final String name;
    private final int expected;
    private final AtlasSmokeParry duel;
    final AtlasSmokeRaidResume resume;
    private final AtlasSmokeCrate crate;
    private UUID hull;
    private boolean prepared;
    private volatile UUID boat,rider;
    private UUID earlyBoat;
    private volatile int side,age,status,clean;
    private volatile boolean escaped,climbing,landed,served;
    private UUID sentry;
    private int lastSignal,drawn,stoodDown;
    private int raising,raised,lowered,guestSeen,focus;
    private int ticks,seen,hanging,manual,turned,atSpeed;
    private long balance;
    private boolean above,crossed,hadHook;
    private double oldU=100,far,high;
    private int client,photos,stuck,boardAge,lastB=-80,travel,pressTick,releasedAt,aisle;
    private String pending;
    private boolean resumed,helm,steered,keyUp,release,cut,yielded,sawClimb,sawLanding;

    static boolean matches(String test){
        return test.equals("offing_helm")||test.equals("offing_hand")||test.equals("offing_passage")||
                test.equals("offing_parry")||test.equals("offing_defeat")||test.equals("offing_crate")||
                test.equals("offing_resume")||test.equals("offing_cover");
    }
    boolean interrupted(){return resume!=null&&resume.interrupted();}
    boolean retargeted(){return interrupted()&&resume.aiming();}
    boolean leaveNow(){return resume!=null&&photos==4&&pending==null&&resume.leaveNow();}
    int damageBudget(){return duel==null?0:duel.damageBudget();}
    AtlasSmokeOffing(String test){
        name=test;
        mark=OffingCourse.station(6,7,test.equals("coastal_watch"));
        sign=switch(test){
            case "offing_helm" -> CAPTAIN;
            case "coastal_watch" -> WATCH;
            case "offing_hand","offing_crate" -> HAND;
            case "offing_passage","offing_parry","offing_defeat","offing_resume","offing_cover" -> PASSAGE;
            default -> throw new IllegalArgumentException(test);
        };
        cargo=sign==PASSAGE||sign==WATCH?0:1;
        crate=test.equals("offing_crate")?new AtlasSmokeCrate():null;
        resume=test.equals("offing_resume")?new AtlasSmokeRaidResume():null;
        expected=sign==CAPTAIN?2:crewCut()&&crate==null?3:test.equals("offing_parry")||paired()||resume!=null?5:4;
        duel=expected==5||test.equals("offing_defeat")?new AtlasSmokeParry(expected==5,paired()):null;
    }
    private boolean paired(){return name.equals("offing_cover");}
    private boolean crewCut(){return sign==HAND||sign==WATCH;}
    private boolean cover(){return name.equals("offing_passage");}
    private void watchPost(ServerPlayer p,Windship ship,ShipRecord v){
        var level=p.serverLevel();
        int signal=abs(ship.alert());
        if(sentry==null)sentry=Wayfarer.stableId(level,"deck/"+v.id+"/3");
        // The ship publishes the next phase after the crew have moved.
        if(signal==lastSignal&&signal>=RaidRun.CAST&&signal<=RaidRun.LEAVING){
            var w=(Wayfarer)level.getEntity(sentry);
            check(w!=null&&w.isAlive()&&w.onWindship()&&w.role()==Wayfarer.Role.WATCH,"missing sentry");
            check(w.activity()==Wayfarer.Activity.GUARD&&!w.swinging,"watch post abandoned");
            var f=ship.frame();
            double u=f.u(w.getX(),w.getZ()),z=f.v(w.getX(),w.getZ());
            check(hypot(u+1.5*side,z-6.5)<1.05,"wrong rail station "+u+","+z);
            if(signal==RaidRun.LEAVING){
                check(w.getMainHandItem().isEmpty(),"watch still armed");
                stoodDown++;
            }else{
                check(w.getMainHandItem().is(net.minecraft.world.item.Items.WOODEN_SWORD),"watch unarmed");
                drawn++;
            }
        }
        lastSignal=signal;
    }
    void watch(UUID id){
        check(sign==WATCH&&!prepared&&mark==600,"unexpected coastal route");
        prepared=true;hull=id;
    }
    // Only AtlasSmokeRejoin calls this after closing and authenticating the
    // new scratch world, before its atomic NBT write and identity recheck.
    void prepare(CompoundTag ledger,CompoundTag entry,CompoundTag player,UUID owner,long money){
        var v=new ShipRecord(entry);
        check(!prepared&&v.onDuty()&&owner.equals(v.customer)&&v.job.name().equals(sign.name())&&
                v.run==1&&v.raidState==0&&v.course.from()==6&&v.course.to()==7&&v.load==cargo&&
                v.delivered==0&&v.course.progress()>=(crate!=null?4:130)&&v.course.progress()<250&&
                money==(crate!=null?4:sign==PASSAGE?3:6),
                "unexpected outbound contract");
        prepared=true;
        hull=v.id;
        var accounts=ledger.getList("purses",Tag.TAG_COMPOUND);
        check(ledger.contains("purses",Tag.TAG_LIST)&&accounts.size()<=1,"not a fresh ledger");
        CompoundTag row;
        if(accounts.isEmpty()){
            check(money==6,"missing fare account");
            row=new CompoundTag();row.putUUID("player",owner);row.putLong("silver",6);
            accounts.add(row);ledger.put("purses",accounts);
        }else row=accounts.getCompound(0);
        check(row.hasUUID("player")&&owner.equals(row.getUUID("player"))&&row.getLong("silver")==money&&
                row.getLong("passages")==0,"wrong traveller history");
        row.putLong("passages",1L);
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        double x=pos.getDouble(0),z=pos.getDouble(2),u=f.u(x,z),w=f.v(x,z);
        check(f.covers(x,z,0)&&abs(pos.getDouble(1)-67)<.02,"not on original deck");
        int n=0;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<mark-220){
            v.course=v.course.tick();
            check(!v.course.anchor()&&++n<17000,"cannot reach open sea");
            v.sailingTicks++;
        }
        f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        pos.set(0,DoubleTag.valueOf(f.wx(u,w)));pos.set(2,DoubleTag.valueOf(f.wz(u,w)));
        entry.merge(v.write());
        var disk=new ShipRecord(entry);
        check(disk.id.equals(hull)&&disk.run==v.run&&disk.customer.equals(owner)&&disk.job==v.job&&
                disk.load==cargo&&disk.raidState==0&&disk.sailingTicks==v.sailingTicks&&
                disk.course.equals(v.course.halt()),"bad scratch voyage");
        log("OFFING_APPROACH "+name+" prior=1 ticks="+n+" feet="+u+","+w+" along="+v.course.progress());
    }

    // Server observations only. Do not even issue an order here.
    void sample(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,long money){
        var level=p.serverLevel();
        var c=v.course;
        check(hull.equals(ship.getUUID())&&v.id.equals(hull)&&v.onDuty()&&v.owns(p)&&v.job.name().equals(sign.name())&&
                c.from()==6&&c.to()==7&&v.load==(crate!=null&&v.raidState==4?0:cargo)&&v.delivered==0&&v.guard.wage()==0&&
                book.market().pack(p.getUUID()).size()==(crate==null?0:1),"contract, cargo or role changed");
        balance=book.coins(p.getUUID());
        int result=v.raidState;
        check(result>=0&&(result<=1||result==expected)&&balance==money-(result==4&&crate==null?2:0),
                "result="+result+" cash="+balance);
        if(status!=result)log("OFFING_STATE "+name+" state="+result+" t="+ticks+" along="+c.progress()+" cash="+balance);
        status=result;
        if(++ticks>60)check(ship.aboard(p)&&abs(p.getY()-67)<.02,"player not on deck at "+ticks);
        if(c.manual()){manual++;if(c.helm()*side>.20)turned++;}
        if(c.speed()==.5)atSpeed++;
        var o=v.raid.course();var b=v.raid.boat();var actor=v.raid.raider();
        if(resume!=null&&landed){
            if(resume.sample(p,ship,v,book,rider))return;
            if(resume.replacement()!=null)boat=resume.replacement();
        }
        if(o!=null&&b!=null&&!b.isRemoved()){
            if(boat==null){
                check(actor!=null&&actor.isAlive()&&c.speed()==.5&&abs(c.progress()-mark)<2,"bad start");
                if(sign==WATCH)check(o.mark()!=null&&o.mark().contracted()&&o.side==1&&
                        c.progress()>=600&&c.progress()<600.5,"wrong coastal trigger "+c.progress());
                far=hypot(b.getX()-p.getX(),b.getZ()-p.getZ());
                check(far>=60&&ship.frame().v(b.getX(),b.getZ())< -60,"no stern warning "+far);
                rider=actor.getUUID();side=o.side;boat=b.getUUID();
                log("OFFING_SIGHT "+name+" boat="+boat+" actor="+rider+" d="+far+" side="+side);
            }
            check(boat.equals(b.getUUID())&&side==o.side&&clean==0,"replacement boat");
            age=o.elapsed();seen++;escaped|=o.result()==OffingCourse.Result.OUTSAILED;
            if(cover())watchPost(p,ship,v);
            if(o.hanging()){
                check(sign!=CAPTAIN&&ship.hook()!=0&&HookCast.target(ship.hook())==o.zone(),"bad hook");
                if(abs(ship.alert())!=RaidRun.REJOIN)check(ship.ladder()==0&&ship.lineTime()==o.lineTime()&&
                        ship.lineTime()>0&&ship.lineTime()<=20,"wrong line timer");
                hadHook=true;hanging++;
            }
            if(actor!=null&&!actor.isRemoved()){
                check(actor.getUUID().equals(rider),"raider swapped");
                if(result>1){
                    check(abs(ship.alert())==RaidRun.LEAVING&&ship.lineTime()==0&&ship.hook()==0,
                            "late raid alert "+ship.alert());
                    check(actor.activity()!=Wayfarer.Activity.WINDUP&&actor.activity()!=Wayfarer.Activity.OPENING,
                            "withdrawn raider still threatening");
                }
                if(!actor.onWindship())check(actor.getMainHandItem().isEmpty(),"blade on ladder or cutter");
                if(result==1&&actor.onWindship()){
                    var fight=v.raid.fight();
                    check((actor.activity()==Wayfarer.Activity.OPENING)==(fight.opening()>0),"stale counter cue");
                    check((actor.activity()==Wayfarer.Activity.WINDUP)==(fight.windup()>0),"stale blade cue");
                }
                double u=side*ship.frame().u(actor.getX(),actor.getZ()),y=actor.getY();
                if(v.raid.boarding()||climbing){
                    check(sign==PASSAGE&&hadHook,"unexpected boarding");
                    climbing=true;
                    high=max(high,y);
                    if(u>3.8&&u<5.5&&y>67.6)above=true;
                    if(oldU>4.38&&u<=4.38&&y>67.45)crossed=true;
                    if(!landed&&crossed&&u<3.86&&abs(y-67)<.12&&ship.aboard(actor)){
                        landed=true;
                        log("OFFING_LANDED "+name+" age="+age+" u="+u+" top="+high);
                    }
                    if(ticks%5==0)log("OFFING_LADDER t="+ticks+" u="+u+" y="+y+" riding="+actor.isPassenger());
                }
                oldU=u;
            }
            if(ticks%32==0)log("OFFING_TICK "+name+" age="+age+" at="+c.progress()+" helm="+c.helm()+
                    " yaw="+c.yaw()+" gap="+hypot(b.getX()-c.x(),b.getZ()-c.z())+" hook="+ship.hook());
        }else if(boat==null)check(c.progress()<=mark+2,"raid not offered "+v.raidState+" at "+c.progress());
        if(duel!=null&&landed)duel.sample(p,v,actor,rider);
        if(result==expected&&boat!=null&&level.getEntity(boat)==null&&level.getEntity(rider)==null&&
                ship.hook()==0&&EscortCourse.cruising(c)){
            served=true;clean++;
        }
    }
    private void face(Minecraft mc,double x,double y,double z){
        var p=mc.player;
        double dx=x-p.getX(),dz=z-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(p.getEyeY()-y,hypot(dx,dz))));
    }
    private boolean walk(Minecraft mc,ShipFrame f,double u,double v){
        var p=mc.player;
        double x=f.wx(u,v),z=f.wz(u,v);
        if(hypot(x-p.getX(),z-p.getZ())<.30)return false;
        check(++stuck<100,"blocked at "+f.u(p.getX(),p.getZ())+","+f.v(p.getX(),p.getZ()));
        face(mc,x,p.getEyeY()-.14,z);mc.options.keyUp.setDown(true);
        return true;
    }
    private boolean shot(Minecraft mc,String key,BiPredicate<Minecraft,String> photo){
        if(pending==null){pending=key;log("OFFING_VIEW "+name+" "+key+" age="+age+" status="+status);}
        check(key.equals(pending),"shot mismatch");
        if(!photo.test(mc,name+"_"+key))return false;
        photos++;pending=null;return true;
    }
    private boolean click(Minecraft mc,SailOrder order,String capture,BiPredicate<Minecraft,String> photo){
        if(mc.screen==null){
            boardAge=0;
            if(client-lastB>=15){lastB=client;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        var ui=mc.screen;
        check(ui instanceof SailClientPanel&&!mc.isPaused(),"unexpected screen");
        if(++boardAge<4)return false;
        for(var child:ui.children())if(child instanceof AbstractWidget b&&b.active&&b.visible&&
                b.getMessage().getString().equals(SailText.action(order).getString())){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            if(capture!=null&&!shot(mc,capture,photo))return false;
            if(crate!=null&&order==CEDE)crate.offer();
            check(b.isMouseOver(x,y)&&ui.mouseClicked(x,y,0),"button "+order);
            ui.mouseReleased(x,y,0);
            if(crate!=null&&order==CEDE)crate.doubleClick(ui,x,y);
            if(mc.screen==ui)ui.keyPressed(GLFW_KEY_ESCAPE,0,0);
            log("OFFING_CLICK "+name+" "+order+" t="+client+" age="+age);
            return true;
        }
        check(boardAge<65,"missing board button "+order);return false;
    }
    private void arrow(Minecraft mc,boolean press){
        int key=side==1?GLFW_KEY_RIGHT:GLFW_KEY_LEFT;
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),key,glfwGetKeyScancode(key),
                press?GLFW_PRESS:GLFW_RELEASE,0);
        log("OFFING_STEER side="+side+" key="+key+" press="+press+" age="+age);
    }
    boolean client(Minecraft mc,UUID id,boolean running,BiPredicate<Minecraft,String> photo){
        if(interrupted()&&resume.replacement()==null)return false;
        client++;
        Windship ship=null;EscortBoat rival=null;Wayfarer enemy=null,guard=null,hand=null,guest=null;
        for(var e:mc.level.entitiesForRendering()){
            if(e instanceof Windship h&&id.equals(h.getUUID()))ship=h;
            if(e instanceof EscortBoat b){
                check(rival==null,"duplicate pursuer");rival=b;
            }
            if(e instanceof Wayfarer w&&w.getUUID().equals(rider))enemy=w;
            if((cover()||paired())&&e instanceof Wayfarer w&&w.onWindship()){
                if(w.role()==Wayfarer.Role.WATCH)guard=w;
                else if(w.role()==Wayfarer.Role.HAND)hand=w;
                else if(ShipGuest.is(w.identity()))guest=w;
            }
        }
        check(ship!=null&&ship.aboard(mc.player),"no deck");
        if(cover()&&guard!=null&&hand!=null){
            int signal=abs(ship.alert());
            float lift=guard.brace(guard.tickCount+mc.getFrameTime());
            if(signal==RaidRun.CAST||signal==RaidRun.CLIMB){
                if(lift>0&&lift<1)raising++;
                if(lift>.99f&&guard.activity()==Wayfarer.Activity.GUARD&&
                        guard.getMainHandItem().is(net.minecraft.world.item.Items.WOODEN_SWORD)&&
                        hand.brace(hand.tickCount+mc.getFrameTime())>.99f&&hand.activity()==Wayfarer.Activity.SHELTER){
                    raised++;
                    if(guest!=null&&guest.activity()==Wayfarer.Activity.SHELTER&&
                            guest.brace(guest.tickCount+mc.getFrameTime())>.99f)guestSeen++;
                }
            }
            if(signal==RaidRun.LEAVING&&lift==0&&guard.getMainHandItem().isEmpty())lowered++;
        }
        // An entity spawn can reach the render thread before the observer
        // at ServerTick.END. Keep that exact UUID until the server publishes it.
        UUID known=interrupted()?resume.replacement():boat;
        if(earlyBoat!=null){
            check(rival==null||earlyBoat.equals(rival.getUUID()),"pursuer changed before observation");
            if(known==null)return false;
            check(known.equals(earlyBoat),"unrecognised early pursuer");
            earlyBoat=null;
        }
        if(rival!=null){
            if(known==null){earlyBoat=rival.getUUID();log("OFFING_EARLY "+name+" boat="+earlyBoat);return false;}
            check(known.equals(rival.getUUID()),"unknown pursuer");
        }
        var f=ship.frame();
        if(!running&&!interrupted()){
            if(sign==CAPTAIN&&!resumed)resumed=click(mc,RESUME,null,photo);
            return false;
        }
        if(sign==CAPTAIN&&helm&&steered&&escaped&&!keyUp){
            arrow(mc,false);keyUp=true;releasedAt=client;
        }
        // An asynchronous screenshot must never eat the counter window.
        if(pending!=null&&mc.screen==null&&(duel==null||photos!=3)){shot(mc,pending,photo);return false;}
        if(photos<2){
            if(sign==CAPTAIN&&walk(mc,f,-1.55,-6.30))return false;
            if(rival==null)return false;
            if(cover()&&photos==1&&age>=150){
                // Look ahead along the sheltered rail. Keep the ladder and
                // surrender shots at their original event-driven points.
                face(mc,f.wx(-side*2.08,5.5),68.05,f.wz(-side*2.08,5.5));
                check(!climbing,"missed guard before ladder");
                if(raised>=4&&++focus>=3)shot(mc,"guardrail",photo);
                return false;
            }
            if(photos==1&&paired()){
                // Walk up the exposed aisle before crossing ahead of the
                // mast. The lookout and the guest keep their actual posts.
                if(aisle<3){
                    double du=side*(aisle<2?1.64:-1.76);
                    double dv=aisle==0?.88:aisle==1?7.95:8.13;
                    if(!walk(mc,f,du,dv)){
                        log("OFFING_AISLE leg="+aisle+" side="+side+" feet="+mc.player.position());
                        aisle++;stuck=0;
                    }
                    return false;
                }
            }else if(photos==1&&sign!=CAPTAIN&&crate==null&&walk(mc,f,side*(crewCut()?3.05:-2.40),crewCut()?.60:1.30))return false;
            face(mc,rival.getX(),66.5,rival.getZ());
            if(++travel>=5&&photos==0){
                check(age<=55,"late client warning "+age);
                shot(mc,"warning",photo);
            }else if(photos==1&&age>=(sign==CAPTAIN?48:150))shot(mc,"pursuit",photo);
            return false;
        }
        if(sign==CAPTAIN){
            if(!helm){helm=click(mc,HELM,"helm",photo);return false;}
            if(!steered){
                if(age>=80&&SailClientHelm.enabled(AtlasSmokeHooks.received())){
                    check(age<220,"late turn");arrow(mc,true);steered=true;pressTick=client;
                }
                return false;
            }
            if(!release){
                check(client-pressTick<150,"failed to escape");
                if(keyUp&&client>=releasedAt+5)release=click(mc,RELEASE,null,photo);
                return false;
            }
            if(photos==3&&rival!=null){
                face(mc,rival.getX(),66.5,rival.getZ());shot(mc,"astern",photo);return false;
            }
        }else if(crewCut()){
            int image=ship.hook();
            if(crate!=null&&photos>=3){
                if(!yielded){yielded=click(mc,CEDE,"cede",photo);return false;}
                if(!crate.rejected(ship,status))return false;
            }else if(!cut){
                if(image==0){if(rival!=null)face(mc,rival.getX(),66.5,rival.getZ());return false;}
                int zone=HookCast.target(image);
                check(zone==1&&Integer.signum(image)==side,"not the centre hook");
                double u=HookCast.U*side,v=HookCast.v(zone);
                face(mc,f.wx(u,v),67+HookCast.Y,f.wz(u,v));
                if(HookCast.travel(image,0)<1)return false;
                if(photos==2){shot(mc,"hook",photo);return false;}
                if(EscortWork.aim(mc.player,ship,side,zone)){
                    check(mc.screen==null&&MooringClient.CAST.matches(GLFW_KEY_G,0),"binding");
                    AtlasSmokeMap.key(mc,GLFW_KEY_G);cut=true;
                    log("OFFING_G age="+age+" zone="+zone+" pitch="+mc.player.getXRot());
                }
                return false;
            }
            if(crate==null&&photos==3&&image==0&&rival!=null){
                face(mc,rival.getX(),66.5,rival.getZ());shot(mc,"clear",photo);return false;
            }
        }else if(!yielded){
            if(enemy!=null){
                // Saved aim remains untouched through login. A moving ship can
                // advance another half metre before the server closes.
                if(running||interrupted()&&resume.retarget(mc,enemy))face(mc,enemy.getX(),enemy.getY()+1,enemy.getZ());
                double u=side*f.u(enemy.getX(),enemy.getZ());
                if(climbing&&u>3.65&&u<5.65&&enemy.getY()>67.40){
                    sawClimb=true;
                    if(photos==2){shot(mc,"rail",photo);return false;}
                }
                if(sawClimb&&u<3.9&&abs(enemy.getY()-67)<.14)sawLanding=true;
            }else if(rival!=null)face(mc,rival.getX(),66.5,rival.getZ());
            if(duel==null){
                if(landed&&sawLanding&&photos==3)yielded=click(mc,CEDE,"cede",photo);
                return false;
            }
            if(!landed||!sawLanding)return false;
            if(paired()&&enemy!=null&&guard!=null&&duel.frame(guard)){
                face(mc,(enemy.getX()+guard.getX())*.5,68.18,(enemy.getZ()+guard.getZ())*.5);
            }
            String capture=duel.client(mc,enemy);
            if(name.equals("offing_parry")&&photos==3&&pending==null){
                float raised=RaidClient.bareGuard(mc.player,mc.getFrameTime());
                if(raised>.85f){
                    log("OFFING_GUARD_VIEW lift="+raised);
                    capture="guard";
                }else check(capture==null,"no empty-hand guard before counter");
            }
            if(interrupted()&&!resume.client(mc,enemy,photo))return false;
            if(photos==3&&(pending!=null||capture!=null))shot(mc,pending!=null?pending:capture,photo);
            if(!served||pending!=null)return false;
            check(photos==4||photos==SHOTS,"no combat view");
        }
        if(!served||clean<(resume==null?25:100)||rival!=null||enemy!=null)return false;
        if(photos==4){
            face(mc,f.wx(0,24),68,f.wz(0,24));shot(mc,"after",photo);
        }
        return photos==SHOTS;
    }
    void verify(ServerPlayer p,long money){
        check(prepared&&served&&seen>50&&photos==SHOTS&&status==expected&&atSpeed>200&&
                clean>=25&&balance==money-(expected==4&&crate==null?2:0)&&
                p.serverLevel().getEntity(boat)==null&&p.serverLevel().getEntity(rider)==null,"incomplete offing "+name);
        if(sign==CAPTAIN)check(resumed&&helm&&steered&&escaped&&keyUp&&release&&manual>30&&turned>25&&!hadHook,"steering");
        if(crewCut())check((crate!=null?yielded&&!cut&&crate.confirmed():cut)&&hadHook&&hanging>0&&hanging<=60&&!climbing,
                "incomplete crew response");
        if(sign==PASSAGE)check(yielded==(duel==null)&&above&&crossed&&landed&&sawClimb&&sawLanding&&
                hanging==60&&balance==(expected==4?1:3),"boarding");
        if(duel!=null)duel.verify();
        if(cover()){
            log("OFFING_COVER armed="+drawn+" released="+stoodDown+" rise="+raising+
                    " raised="+raised+" lower="+lowered+" guest="+guestSeen);
            check(drawn>=60&&stoodDown>=12&&raising>0&&raised>=20&&lowered>=5,"missing deck response");
        }
        if(resume!=null)resume.verify(clean);
        log("OFFING_OK "+name+" code="+expected+" seen="+seen+" warning="+far+" aboard="+climbing+
                " turn="+turned+" hanging="+hanging+" silver="+money+"->"+balance+" clean="+clean);
    }
}
