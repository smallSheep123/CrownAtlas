package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedGateDesk.msg;
import static cn.crownatlas.ReedPatrol.BANDIT;
import static cn.crownatlas.ReedPatrol.RUNNER;
import static cn.crownatlas.ReedPatrol.Rescue;
import static java.lang.Math.*;

/** A short foot patrol from the toll arch to the eastern coach stand.
 * The private guards, companions, gate formation and march all have
 * separate bodies and authorities. A straggler never joins at new feet. */
final class ReedPatrolMarch {
    private final ReedPatrol roster;
    private final ReedScout scout=new ReedScout();
    private final RoadFighter[] units=new RoadFighter[4];
    private final FreeMarchTrail trail=new FreeMarchTrail();
    private final long[] cursors={-1,-1,-1};
    private boolean waiting,contact,behind;
    private int heldTicks;
    private int settled;
    private long nextOrder;
    private ReedScreen.Offer offer;
    private ReedSupply.Offer supply;
    private ReedExit.Offer escape;

    ReedPatrolMarch(ReedPatrol saved){roster=saved;}
    private static class Road {
        static final CoachMotion.Line LINE=CoachMotion.route(3,158);
        static final CoachMotion.Stop EAST=CoachMotion.station(3,158);
        static final CoachMotion.Pose LOOKOUT=LINE==null?null:LINE.at(3,80);
        static final CoachMotion.Pose SHOULDER=LINE==null?null:LINE.at(3,70);
    }
    static boolean arrived(Vec3 at){
        var end=Road.EAST;
        return end!=null&&at!=null&&abs(at.y-end.y())<4&&hypot(at.x-end.x(),at.z-end.z())<17;
    }
    static boolean path(Vec3 p){
        if(!RoadFooting.finite(p)||Road.EAST==null)return false;
        // North from the arch, then west past the switch in the king's road.
        // Leave room to give the sentry a wide berth, but not to enter town.
        if(abs(p.x-1109.5)<=10&&p.z>=34&&p.z<=87)return abs(p.y-ReedGate.center().getY())<11;
        if(p.x<Road.EAST.x()-10||p.x>1120)return false;
        var centre=Road.LINE.at(3,p.x-Road.EAST.x());
        return abs(centre.z()-p.z)<=16&&abs(p.y-Atlas.at((int)floor(centre.x()),(int)floor(centre.z())).y())<10;
    }
    // The king's road here runs almost east-west. The short paved spur
    // to the tax gate runs north-south. Keep both desks and the handover
    // radius clear, even though a marching captain may walk through them.
    static Vec3 across(Vec3 p){
        if(!path(p))return null;
        if(abs(p.x-1109.5)<=2.25&&p.z>=44&&p.z<=69)
            return new Vec3(ReedOrder.GAP,0,0);
        if(p.x<Road.EAST.x()+18||p.x>1112)return null;
        var road=Road.LINE.at(3,p.x-Road.EAST.x());
        return abs(road.z()-p.z)<=2.25?new Vec3(0,0,ReedOrder.GAP):null;
    }
    private static boolean pedestrian(ServerPlayer p){
        return !p.isPassenger()&&!p.isSleeping()&&!p.isFallFlying()&&!p.getAbilities().flying&&
                !p.isInWaterOrBubble()&&!p.isCreative()&&!p.isSpectator();
    }
    private static boolean onFoot(ServerPlayer p){return pedestrian(p)&&path(p.position());}
    private static Vec3 ground(ServerLevel level,Vec3 pos){
        if(!level.isPositionEntityTicking(BlockPos.containing(pos))||!RoadFooting.loaded(level,pos,pos,1)||
                !level.getWorldBorder().isWithinBounds(BlockPos.containing(pos)))return null;
        return StreetLifeGround.footing(level,pos.x,pos.y,pos.z);
    }
    private static RoadFighter recruit(ServerPlayer p,UUID run,int i,boolean bow){
        var l=p.serverLevel();
        var gate=Vec3.atBottomCenterOf(ReedGate.center());
        for(double dz:new double[]{-1,-2,0,1}){
            var at=ground(l,gate.add(i==0?-1:1,0,dz));
            if(at==null)continue;
            var f=bow?RoadFighter.spawnPatrolBow(l,run,p.getUUID(),at,180,RoadFighter.HEALTH,null,0):
                    RoadFighter.spawn(l,run,p.getUUID(),i,false,at,180,RoadFighter.HEALTH);
            if(f!=null)return f;
        }
        return null;
    }
    boolean take(ServerPlayer p,ReedFront front,UUID batch,int banner,boolean bow){
        if(!roster.available(batch)||!onFoot(p)||!p.onGround()||!ReedGate.intact(p.serverLevel())||
                !ReedGate.inside(p.position())||ReedGateDesk.occupied(p,VoyageBook.get(p.serverLevel())))return false;
        UUID who=p.getUUID(),id=ReedPatrol.identity(batch,who,banner);
        var l=p.serverLevel();
        if(!front.mayPatrol(who,batch,banner,RoadFighter.id(l,id,0),RoadFighter.id(l,id,1)))return false;
        // Confirm both physical positions first. No ration or claim is
        // consumed if traffic at the arch prevents either man from forming.
        var a=recruit(p,id,0,false);
        if(a==null)return false;
        var b=recruit(p,id,ReedPatrol.REAR,bow);
        if(b==null||!roster.issue(front,who,banner,batch,a.getUUID(),b.getUUID(),a.position(),b.position(),bow)){
            a.discard();if(b!=null)b.discard();return false;
        }
        bind(a);bind(b);
        trail.mark(p.position());
        p.displayClientMessage(bow?msg("patrol.bow.go",roster.arrows()):msg("patrol.go"),false);
        p.displayClientMessage(msg("patrol.order.hint"),false);
        p.displayClientMessage(msg(bow?"patrol.screen.hint":"patrol.advance.hint"),false);
        if(bow)p.displayClientMessage(msg("patrol.bow.tip"),false);
        return true;
    }
    boolean give(ServerPlayer p,ReedFront f,int side){
        if(!roster.inService(f)||side!=roster.side()||!roster.owner().equals(p.getUUID())||
                !ReedGate.inside(p.position())||!onFoot(p))return false;
        // A lost or blocked survivor can be recalled from the original post.
        // Dead members never count against the physical headcount.
        finish(p,gathered(p));
        return true;
    }
    private void bind(RoadFighter f){
        units[f.slot()]=f;
        f.onReedPatrol(this,roster.side());
        if(f.slot()==RUNNER){
            f.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.PAPER));
            f.setCustomName(msg("patrol.rescue.name"));
            f.setShiftKeyDown(!roster.helping());
            return;
        }
        if(roster.bow(f.slot())){
            f.setCustomName(msg("patrol.bow.name",ReedGateDesk.name(roster.side())));
            return;
        }
        if(!f.raider())f.gear(1);
        f.setCustomName(f.raider()?msg("patrol.raider"):msg("patrol.infantry",ReedGateDesk.name(roster.side())));
    }
    private boolean matching(RoadFighter f){
        return f!=null&&f.slot()>=0&&f.slot()<units.length&&units[f.slot()]==f&&
                f.run().equals(roster.run())&&f.owner().equals(roster.owner())&&roster.active();
    }
    void report(RoadFighter f){
        if(!matching(f))return;
        if(f.slot()==RUNNER){roster.track(f.run(),f.position());return;}
        if(roster.bow(f.slot()))roster.shot(f.run(),f.slot(),f.arrowsSpent());
        float was=roster.hp(f.slot());
        boolean marching=roster.advancing();
        if(!roster.remember(f.run(),f.slot(),f.position(),f.getHealth(),f.effort()))return;
        if(marching&&!roster.advancing()){
            // A downed or critically wounded infantryman ends the sortie.
            // Return to ordinary following, never march an incapacitated pair.
            trail.clear();Arrays.fill(cursors,-1);
            if(f.level() instanceof ServerLevel l&&l.getEntity(f.owner()) instanceof ServerPlayer p)
                p.displayClientMessage(msg("patrol.order.follow"),false);
        }
        if(was<=0||f.getHealth()>0)return;
        if(f.level() instanceof ServerLevel l&&l.getEntity(f.owner()) instanceof ServerPlayer p)
            p.displayClientMessage(f.raider()?msg("patrol.safe"):Waystation.msg("party.casualty",f.getName()),false);
    }
    private void retire(int slot){
        var f=units[slot];
        if(f==null)return;
        report(f);
        escape=null;
        if(slot<2){offer=null;supply=null;}
        units[slot]=null;
        if(!f.isRemoved()&&f.isAlive())f.discard();
    }
    private void release(){
        retire(0);retire(1);retire(RUNNER);retire(BANDIT);
        Arrays.fill(cursors,-1);trail.clear();settled=0;waiting=contact=behind=false;scout.clear();
        offer=null;supply=null;escape=null;heldTicks=0;
    }
    private void finish(ServerPlayer p,boolean returned){
        finish(p,returned,false);
    }
    private void finish(ServerPlayer p,boolean returned,boolean escorted){
        release();
        if(!roster.end(roster.run(),returned,escorted)||p==null||!roster.owner().equals(p.getUUID()))return;
        if(roster.rescue()==Rescue.SAFE||roster.rescue()==Rescue.LOST)
            p.displayClientMessage(msg(roster.rescue()==Rescue.SAFE?"patrol.rescue.safe":"patrol.rescue.lost"),false);
        var v=roster.view(roster.batch(),roster.owner(),roster.side());
        p.displayClientMessage(v.living()==0?msg("patrol.lost"):summary(v),false);
    }
    static net.minecraft.network.chat.Component summary(ReedPatrol.View v){
        var key=switch(v.state()){case OUT->"active";case HOME->"home";default->"ended";};
        return msg("patrol."+key,v.living(),v.wounded(),v.dead());
    }
    private boolean close(ServerPlayer p,int slot,double metres){
        var f=units[slot];
        return matching(f)&&RoadCompany.present(f,roster.owner(),p)&&p.distanceToSqr(f)<=metres*metres&&
                p.serverLevel().isPositionEntityTicking(f.blockPosition());
    }
    private boolean gathered(ServerPlayer p){
        return (roster.hp(0)<=0||close(p,0,12))&&(roster.hp(1)<=0||close(p,1,12));
    }
    private ReedOrder shoulders(ServerPlayer p){
        var at=p.position();
        var offset=across(at);
        if(offset==null||!gathered(p))return null;
        var l=p.serverLevel();
        var a=ground(l,at.subtract(offset));var b=ground(l,at.add(offset));
        if(a==null||b==null||abs(a.y-b.y)>1.01||!path(a)||!path(b)||across(a.lerp(b,.5))==null)return null;
        return clear(l,new ReedOrder(a,b));
    }
    private ReedOrder clear(ServerLevel l,ReedOrder line){
        if(line==null)return null;
        for(var point:new Vec3[]{line.first(),line.second()}){
            var box=RoadCompany.FIGHTER.get().getDimensions().makeBoundingBox(point);
            if(!l.getEntitiesOfClass(LivingEntity.class,box,
                    e->e!=units[0]&&e!=units[1]&&e.isAlive()&&!e.isSpectator()).isEmpty())return null;
        }
        return line;
    }
    private boolean canScreen(ServerPlayer p){
        return !contact&&ReedScreen.available(roster)&&close(p,0,12)&&close(p,ReedPatrol.REAR,12)&&
                units[0].getHealth()>4&&units[1].getHealth()>4&&units[0].getOffhandItem().is(Items.SHIELD)&&
                units[1].getMainHandItem().is(Items.BOW)&&ReedScreen.road(p.position());
    }
    private boolean canAdvance(ServerPlayer p){
        if(contact||!ReedAdvance.ready(roster)||!ReedAdvance.lane(p.position()))return false;
        for(int i=0;i<2;i++)if(!close(p,i,12)||units[i].getHealth()<=4||
                units[i].getX()>1103||across(units[i].position())==null)return false;
        return true;
    }
    private boolean noEnemy(ServerPlayer p,RoadFighter f){
        Vec3 threat=null;
        if(roster.hp(BANDIT)>0){
            var r=units[BANDIT];
            threat=matching(r)?r.position():roster.feet(BANDIT);
            // If the raider has not yet materialised, use the known post;
            // a dormant chunk must not be loaded for this check.
            if(threat==null){
                var at=Road.LOOKOUT;
                if(at==null)return false;
                threat=new Vec3(at.x(),p.getY(),at.z()+.7);
            }
        }
        return ReedSupply.safe(p.position(),f.position(),threat,contact,p.hasLineOfSight(f)&&f.hasLineOfSight(p));
    }
    void resupply(ServerPlayer p,RoadFighter f,RoadArcher bow){
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(!matching(f)||!roster.bow(f.slot())||!roster.owner().equals(p.getUUID())||f.detailSide()!=roster.side()||
                !close(p,f.slot(),3.25)||!RoadCamp.single(l)||l.getEntity(f.getUUID())!=f||
                now<nextOrder)return;
        var pending=supply;
        supply=null;offer=null;escape=null;
        boolean confirm=p.isShiftKeyDown();
        if(confirm&&pending==null)return;
        nextOrder=now+8;
        var held=p.getMainHandItem();
        int slot=p.getInventory().selected;
        if(!ReedSupply.plain(held)){p.displayClientMessage(msg("patrol.bow.plain"),true);return;}
        var front=ReedFront.get(l);
        if(!p.onGround()||!pedestrian(p)||!path(p.position())&&!ReedScout.hillside(p.position())||
                p.hurtTime>0||f.hurtTime>0||p.isUsingItem()||p.containerMenu!=p.inventoryMenu||
                !roster.inService(front)||!front.mayPatrol(p.getUUID(),roster.batch(),roster.side(),
                RoadFighter.id(l,roster.run(),0),f.getUUID())||ReedGateDesk.occupied(p,VoyageBook.get(l))||
                !noEnemy(p,f)||!bow.canReceive(roster)){
            p.displayClientMessage(msg("patrol.bow.unready"),true);return;
        }
        int amount=roster.needs(held.getCount());
        if(amount==0){p.displayClientMessage(msg("patrol.bow.full"),true);return;}
        if(!confirm){
            var visit=new ReedScreen.Offer(f.run(),f.getUUID(),p.position(),now);
            supply=new ReedSupply.Offer(visit,f.getId(),slot,held.getCount(),roster.spent(),roster.supplied(),amount);
            p.displayClientMessage(msg("patrol.bow.give",amount,roster.arrows()),false);
            return;
        }
        if(!pending.matches(roster,f.getUUID(),f.getId(),p.position(),now,slot,held.getCount())||
                !bow.receive(roster,p.getUUID(),amount)){
            p.displayClientMessage(msg("patrol.bow.unready"),true);return;
        }
        held.shrink(amount);
        p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
        p.displayClientMessage(msg("patrol.bow.filled",amount,roster.arrows()),true);
    }
    void direct(ServerPlayer p,RoadFighter f){
        int i=f.slot();
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(i<0||i>1||units[i]!=f||!close(p,i,3.25)||!roster.owner().equals(p.getUUID())||
                f.detailSide()!=roster.side()||!p.getMainHandItem().isEmpty()||!p.onGround()||!pedestrian(p)||
                !path(p.position())&&!ReedScout.hillside(p.position())||
                !p.hasLineOfSight(f)||!RoadCamp.single(l)||l.getEntity(f.getUUID())!=f||
                ReedGateDesk.occupied(p,VoyageBook.get(l))||now<nextOrder)return;
        var front=ReedFront.get(l);
        if(!roster.inService(front)||!front.mayPatrol(p.getUUID(),roster.batch(),roster.side(),
                RoadFighter.id(l,roster.run(),0),RoadFighter.id(l,roster.run(),1)))return;
        nextOrder=now+8;
        boolean hold=p.isShiftKeyDown();
        var pending=offer;
        offer=null;supply=null;escape=null;
        if(!hold&&canAdvance(p)){
            offer=new ReedScreen.Offer(f.run(),f.getUUID(),p.position(),now);
            p.displayClientMessage(msg("patrol.advance.offer"),false);
            return;
        }
        if(!hold&&roster.order()==null&&roster.bow(i)){
            p.displayClientMessage(msg("patrol.bow.left",roster.arrows(),EscortLedger.QUIVER),true);
            if(canScreen(p)){
                offer=new ReedScreen.Offer(f.run(),f.getUUID(),p.position(),now);
                p.displayClientMessage(msg("patrol.screen.offer"),false);
            }
            return;
        }
        if(hold&&roster.advancing())return;
        if(hold==(roster.order()!=null)){
            p.displayClientMessage(msg(!hold?"patrol.order.hint":
                    roster.order().screen()?"patrol.screen.set":"patrol.order.held"),true);
            return;
        }
        boolean advance=hold&&pending!=null&&!roster.bow(ReedPatrol.REAR);
        boolean screen=hold&&pending!=null&&roster.bow(i);
        ReedOrder post=null;
        if(advance){
            if(pending.matches(f.run(),f.getUUID(),p.position(),now)&&canAdvance(p))
                post=clear(l,ReedAdvance.goal(at->ground(l,at)));
        }else if(screen){
            if(pending.matches(f.run(),f.getUUID(),p.position(),now)&&canScreen(p))
                post=clear(l,ReedScreen.line(p.position(),at->ground(l,at)));
        }else if(hold)post=shoulders(p);
        if(hold&&post==null){
            p.displayClientMessage(msg(advance?"patrol.advance.blocked":
                    screen?"patrol.screen.blocked":"patrol.order.blocked"),true);
            return;
        }
        if(advance?!roster.advance(front,f.run(),p.getUUID(),i,post):
                !roster.direct(front,f.run(),p.getUUID(),i,post))return;
        // No follower should retrace the captain's solo baiting loop.
        // A rescued courier, if present, retains its own lead on the way out.
        cursors[0]=cursors[1]=-1;
        if(!hold){trail.clear();trail.mark(p.position());cursors[RUNNER]=-1;}
        waiting=false;settled=heldTicks=0;
        p.displayClientMessage(msg(advance?"patrol.advance.go":
                screen?"patrol.screen.set":hold?"patrol.order.held":"patrol.order.follow"),false);
    }
    private boolean fromWest(ServerPlayer p,RoadFighter f){
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(now<nextOrder||roster.helping())return false;
        var visit=escape;
        escape=null;offer=null;supply=null;nextOrder=now+8;
        if(p.getX()>=f.getX()){
            p.displayClientMessage(msg("patrol.rescue.danger"),true);return false;
        }
        if(!contact&&p.hurtTime==0&&!p.isUsingItem()&&p.containerMenu==p.inventoryMenu&&
                !ReedGateDesk.occupied(p,VoyageBook.get(l))&&close(p,0,12)&&close(p,1,12)&&
                close(p,BANDIT,32)&&units[0].hurtTime==0&&units[1].hurtTime==0&&
                ReedFront.get(l).mayPatrol(p.getUUID(),roster.batch(),roster.side(),
                        units[0].getUUID(),units[1].getUUID())){
            // Refresh the exact positions rather than using a five-tick-old
            // snapshot on the edge of the enemy's ten-metre contact radius.
            report(f);report(units[BANDIT]);report(units[0]);report(units[1]);
            if(ReedExit.covered(roster,p.getUUID(),p.position())){
                if(p.isShiftKeyDown()){
                    if(roster.extract(visit,p.getUUID(),f.getUUID(),f.getId(),p.position(),now))return true;
                    p.displayClientMessage(msg("patrol.exit.ask"),true);
                    return false;
                }
                escape=new ReedExit.Offer(f.run(),f.getUUID(),f.getId(),p.position(),now);
                p.displayClientMessage(msg("patrol.exit.offer"),false);
                return false;
            }
        }
        p.displayClientMessage(msg("patrol.exit.unsafe"),true);
        return false;
    }
    void rescue(ServerPlayer p,RoadFighter f){
        if(f.slot()!=RUNNER||units[RUNNER]!=f||!close(p,RUNNER,3.25)||!p.getMainHandItem().isEmpty()||
                !p.onGround()||!onFoot(p)||!p.hasLineOfSight(f)||!roster.inService(ReedFront.get(p.serverLevel()))||
                !RoadCamp.single(p.serverLevel())||p.serverLevel().getEntity(f.getUUID())!=f)return;
        boolean moving=roster.hp(BANDIT)>0?fromWest(p,f):roster.help(f.run(),p.getUUID(),p.position());
        if(!moving)return;
        // Ignore footsteps from before the courier joined.
        var foot=trail.latest();
        cursors[RUNNER]=foot==null?-1:foot.sequence();
        f.setShiftKeyDown(false);
        p.displayClientMessage(msg(roster.west()?"patrol.exit.moving":"patrol.rescue.follow"),false);
    }
    private void prepare(ServerPlayer p,int i,long now){
        var l=p.serverLevel();
        var f=units[i];
        if(f!=null){
            if(!f.isAlive()||f.isRemoved()||!l.isPositionEntityTicking(f.blockPosition())||p.distanceToSqr(f)>108*108){
                retire(i);
                return;
            }
            if(now%5==0)report(f);
            return;
        }
        boolean runner=i==RUNNER;
        if(now%5!=0||(runner?roster.rescue()==Rescue.ABSENT:roster.hp(i)<=0))return;
        var old=roster.feet(i);
        boolean bandit=i==BANDIT;
        if(old==null){
            var point=runner?Road.SHOULDER:bandit?Road.LOOKOUT:null;
            if(point==null)return;
            double y=Atlas.at((int)floor(point.x()),(int)floor(point.z())).y()+1;
            old=new Vec3(point.x(),y,point.z()+(runner?2.15:.7));
        }
        if(p.distanceToSqr(old)>96*96)return;
        var at=ground(l,old);
        if(at==null||abs(at.y-old.y)>.61)return;
        f=roster.bow(i)?RoadFighter.spawnPatrolBow(l,roster.run(),roster.owner(),at,180,roster.hp(i),
                roster.reserve(i),roster.spent(),roster.supplied()):
                RoadFighter.spawn(l,roster.run(),roster.owner(),i,bandit,at,runner?-125:bandit?-90:180,
                runner?6:roster.hp(i),runner?null:roster.reserve(i));
        if(f==null)return;
        bind(f);
        report(f);
    }
    private static boolean sees(RoadFighter from,LivingEntity target,double radius){
        return target!=null&&target.isAlive()&&from.distanceToSqr(target)<radius*radius&&
                RoadFooting.loaded((ServerLevel)from.level(),from.position(),target.position(),1)&&from.hasLineOfSight(target);
    }
    static FreeMarchTrail.Mark escortStep(FreeMarchTrail trail,int rank,long cursor,Vec3 at){
        var step=trail.lead(rank,cursor,at);
        return step!=null&&step.sequence()>=cursor?step:null;
    }
    // Hold the original shoulders. Only a live attack earns covering fire,
    // and only the rear man with ammunition can answer beyond sword reach.
    static boolean cover(ReedOrder post,Vec3 archer,Vec3 foe,int arrows,boolean contact){
        if(!contact||arrows<=0||post==null||!RoadFooting.finite(archer)||!RoadFooting.finite(foe))return false;
        var anchor=post.post(ReedPatrol.REAR);
        // In staggered order, clear the shield's trail before drawing.
        // A close attacker can still force self-defence via post.covers.
        double stand=post.screen()?1:4;
        return anchor.distanceToSqr(archer)<=stand*stand&&anchor.distanceToSqr(foe)<16*16;
    }
    private void orders(ServerPlayer p,boolean paused){
        var r=units[BANDIT];
        var runner=units[RUNNER];
        if(!paused&&roster.rescue()==Rescue.WAITING&&runner!=null&&r!=null&&p.tickCount%5==0&&
                sees(r,p,30)&&sees(runner,p,40)&&roster.notice(roster.run())){
            if(p.getX()<runner.getX()&&ReedExit.available(roster))scout.signal(p);
            else p.displayClientMessage(msg("patrol.rescue.seen"),false);
        }
        LivingEntity target=null;
        if(r!=null&&r.isAlive()){
            double reach=contact?17:10;
            if(!paused&&sees(r,p,reach))target=p;
            for(int i=0;i<2;i++)if(sees(r,units[i],reach)&&(target==null||r.distanceToSqr(units[i])<r.distanceToSqr(target)))
                target=units[i];
            if(target!=null&&!contact)p.displayClientMessage(msg("patrol.danger"),true);
            contact=target!=null;
            if(contact){supply=null;escape=null;}
            r.order(p,r.position(),target,false);
        }else contact=false;
        int offset=VoyageBook.get(p.serverLevel()).march.free.present();
        var post=roster.order();
        boolean march=roster.advancing();
        boolean halt=march&&(paused||!close(p,0,ReedAdvance.LEASH)||!close(p,1,ReedAdvance.LEASH)||
                roster.hp(BANDIT)>0&&(r==null||!r.isAlive()));
        if(halt&&!contact){
            if(++heldTicks==12)p.displayClientMessage(msg("patrol.advance.wait"),true);
        }else heldTicks=0;
        if(march&&!halt&&!contact&&ReedAdvance.formed(post,units[0].position(),units[1].position())){
            report(units[0]);report(units[1]);
            if(roster.post(roster.run()))p.displayClientMessage(msg("patrol.advance.arrived"),false);
        }
        for(int i=0;i<2;i++){
            var g=units[i];
            if(g==null||!g.isAlive())continue;
            boolean hurt=g.getHealth()<=4;
            if(march){
                // Pause the movement order during contact. Both men can
                // still defend themselves using the ordinary melee rules.
                var point=contact||halt?g.position():ReedAdvance.step(post,i,g.position(),units[1-i].position());
                g.order(p,point,contact&&!hurt&&sees(g,r,16)?r:null,hurt);
                continue;
            }
            if(post!=null){
                boolean intercept=!hurt&&r!=null&&(post.covers(i,g.position(),r.position())||
                        roster.bow(i)&&!g.effort().keepBlade()&&cover(post,g.position(),r.position(),roster.arrows(),contact))&&
                        sees(g,r,16);
                if(intercept&&i==0&&post.screen()&&target==g){
                    // Never wait for an absent bow or leave a companion under attack.
                    var rear=units[ReedPatrol.REAR];
                    if(rear!=null&&rear.isAlive()&&rear.getHealth()>4&&rear.getMainHandItem().is(Items.BOW)&&
                            !rear.effort().keepBlade()&&ReedScreen.brace(post,g.position(),r.position(),
                                    rear.position(),roster.arrows()))intercept=false;
                }
                g.order(p,post.post(i),intercept?r:null,hurt);
                continue;
            }
            boolean fight=contact&&!hurt&&sees(g,r,16);
            int rank=offset+roster.rank(i);
            var mark=paused?null:trail.lead(rank,cursors[i],g.position());
            if(mark!=null)cursors[i]=mark.sequence();
            g.order(p,mark==null?g.position():mark.feet(),fight?r:null,hurt);
        }
        if(roster.helping()){
            boolean lag=!close(p,RUNNER,30);
            if(lag&&!paused&&!behind)p.displayClientMessage(msg("patrol.rescue.wait"),false);
            behind=lag;
            if(runner==null||!runner.isAlive())return;
            int rank=offset+roster.rank(RUNNER);
            var mark=paused||lag?null:escortStep(trail,rank,cursors[RUNNER],runner.position());
            if(mark!=null)cursors[RUNNER]=mark.sequence();
            runner.order(p,mark==null?runner.position():mark.feet(),null,false);
        }
    }
    void tick(ServerLevel l,ReedFront front,ServerPlayer p,long now){
        if(!roster.active())return;
        if(!roster.inService(front)){finish(p,false);return;}
        if(p==null||!roster.owner().equals(p.getUUID())||p.hasDisconnected()||p.level()!=l){
            release();return;
        }
        if(!p.isAlive()){finish(p,false);return;}
        prepare(p,0,now);prepare(p,1,now);prepare(p,BANDIT,now);prepare(p,RUNNER,now);
        if(roster.hp(0)==0&&roster.hp(1)==0){finish(p,false);return;}
        boolean holding=roster.order()!=null;
        boolean lag=!holding&&(roster.hp(0)>0&&!close(p,0,30)||roster.hp(1)>0&&!close(p,1,30));
        var course=ReedScout.course(p.position(),pedestrian(p),holding&&!roster.advancing(),lag,roster.helping());
        scout.advise(p,course,holding,roster);
        boolean pause=course.stopped();
        if(waiting!=pause){
            waiting=pause;
            trail.clear();Arrays.fill(cursors,-1);

        }
        if(!pause&&p.onGround())trail.mark(p.position());
        orders(p,pause);
        var end=Road.EAST;
        if(!holding&&!pause&&!contact&&p.onGround()&&abs(p.getY()-end.y())<2&&
                hypot(p.getX()-end.x(),p.getZ()-end.z())<5&&gathered(p)){
            if(roster.helping()&&(!close(p,RUNNER,16)||!arrived(units[RUNNER].position()))){
                if(++settled==60&&!behind)p.displayClientMessage(msg("patrol.rescue.wait"),false);
                return;
            }
            if(++settled>=12)finish(p,true,roster.helping());
        }else settled=0;
    }
}
