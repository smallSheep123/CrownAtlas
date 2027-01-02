package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** Short real steps around the witness. No cross-country search and no
 * need to materialize the rear of a column on a different road. */
final class WestColumn implements LineCommand {
    static final int ENTER=66,LEAVE=81,ADD_LIMIT=4,ROAD_BUDGET=32;
    private final WestCampaign c;
    private final RoadFighter[] men=new RoadFighter[COUNT];
    private final long[] next=new long[COUNT];
    private int count,allowance,addedThisTick;
    private long spoken=-1;
    private WestGuide.Offer asked;
    private final WestScout scout=new WestScout();
    private final WestTransfer transfer=new WestTransfer();
    private UUID witness,batch;
    final WestOnsite battle;
    final WestBypass bypass;
    final WestCamp camp;
    final WestFreight freight=new WestFreight();
    WestColumn(WestCampaign campaign){c=campaign;battle=new WestOnsite(c,this);bypass=new WestBypass(c);camp=new WestCamp(c);}
    boolean vacant(){return count==0;}
    boolean available(long signal){
        if(vacant())return true;
        if(!camp.take(men,witness,signal,spoken))return false;
        count=0;clearLine();return true;
    }
    int quiver(int i){return c.fight()==null?0:c.fight().limit(i);}
    boolean attended(UUID id){return batch!=null&&batch.equals(id)&&battle.attending();}
    @Override public boolean inCompany(int i){return i>=0&&i<COUNT;}
    RoadFighter fighter(int i){
        var f=inCompany(i)?men[i]:null;
        return f==null||!f.isAlive()||f.isRemoved()?null:f;
    }
    @Override public boolean marching(){return c.phase()!=Phase.WAR;}
    @Override public boolean hostile(RoadFighter f,Entity other){return battle.hostile(f,other);}
    @Override public void report(RoadFighter f){battle.report(f);}
    private boolean patient(RoadFighter f){return c.guide()!=null&&f==men[WestGuide.TAIL];}
    boolean belongs(RoadFighter f){
        return f!=null&&(patient(f)||inCompany(f.sandIndex())&&f==men[f.sandIndex()])&&witness!=null&&witness.equals(f.owner())&&
                batch!=null&&batch.equals(c.batch());
    }
    @Override public void inspect(ServerPlayer p,RoadFighter f){
        if(!belongs(f)||!RoadCompany.present(f,witness,p)||!p.getMainHandItem().isEmpty()||
                p.distanceToSqr(f)>4.5*4.5||!p.hasLineOfSight(f)||c.phase()==Phase.IDLE)return;
        long now=p.level().getGameTime();
        if(spoken>now)return;
        spoken=now+8;
        int i=f.sandIndex();
        if(c.fight()!=null){
            if(!transfer.inspect(c,p,f,now)&&!scout.ask(p,c,f,now))battle.inspect(p,i,now);
            return;
        }
        if(patient(f)){
            p.sendSystemMessage(msg(c.guide().response(f.position(),now-c.started())));
            return;
        }
        if(captain(i)&&c.meet(p.getUUID())){
            int side=SandFront.side(i);
            if(c.phase()==Phase.REST){replyAtCamp(p,i);return;}
            if(i==0&&c.guide()!=null&&guide(p,f,now))return;
            p.sendSystemMessage(msg(c.plan()==Plan.DETOUR&&side==1?"detour":"officer",
                    SandColors.name(side),COUNT/2,Waystation.town(side==1?134:123)));
            if(c.plan()==Plan.DETOUR&&side==1)p.sendSystemMessage(msg("hub"));
        }else p.sendSystemMessage(msg(c.phase()==Phase.REST?"campLine":"soldier"));
    }
    static void replyAtCamp(ServerPlayer p,int i){
        int side=SandFront.side(i);
        p.sendSystemMessage(captain(i)?msg("camp",SandColors.name(side),Waystation.town(side==1?134:123)):msg("campLine"));
    }
    private boolean guide(ServerPlayer p,RoadFighter officer,long now){
        var g=c.guide();var l=p.serverLevel();
        var prior=asked;asked=null;
        if(!g.helper.equals(p.getUUID())||!g.matches(SandFront.get(l))||!RoadCamp.single(l)||
                l.getEntity(officer.getUUID())!=officer||p.isCreative()||p.isSleeping()||
                p.containerMenu!=p.inventoryMenu)return false;
        if(g.north()||officer.getX()<11425&&p.isShiftKeyDown()&&c.north(prior,p.getUUID(),officer.getId(),now)){
            p.sendSystemMessage(msg("guide.taken",g.number()));return true;
        }
        var bid=g.offer(c,p.getUUID(),officer.getId(),now);
        if(bid==null||officer.getX()>=11425)p.sendSystemMessage(msg("guide.past"));
        else if(p.isShiftKeyDown())p.sendSystemMessage(msg("guide.first"));
        else{
            asked=bid;
            p.sendSystemMessage(msg("guide.offer",g.number(),(bid.through()-now)/20));
        }
        return true;
    }
    static boolean captain(int i){return i==0||i==3;}
    static boolean standard(int i){return i==1||i==5;}
    static int room(int earlier,int local){
        return Math.max(0,Math.min(COUNT-local,ROAD_BUDGET-earlier));
    }
    private void drop(int i){
        var f=men[i];
        if(f!=null){
            battle.report(f);
            f.standDownBow();
            if(!f.isRemoved())f.discard();
            men[i]=null;count--;
        }
        next[i]=0;
    }
    void clear(){
        camp.clearBodies();
        freight.clear();
        bypass.clear();
        clearLine();
    }
    private void clearLine(){
        if(witness==null&&batch==null)return;
        for(int i=0;i<COUNT;i++)drop(i);
        battle.reset();transfer.reset();witness=batch=null;spoken=-1;allowance=0;asked=null;
    }
    private boolean add(ServerLevel l,int i,Vec3 at){
        if(!l.isPositionEntityTicking(BlockPos.containing(at)))return false;
        if(i==WestGuide.TAIL&&c.guide()!=null){
            var g=c.guide();var ford=SandFront.get(l);
            if(!g.helper.equals(witness)||!g.matches(ford))return false;
            var man=RoadFighter.spawnSand(l,g.source,witness,g.patient,at,-90,
                    ford.hp(g.patient),ford.effort(g.patient),g,ford.spent(g.patient));
            if(man==null)return false;
            if(g.patient%6==0)man.gear(1);
            man.setCustomName(msg("guide.name",g.number()));man.setCustomNameVisible(true);
            men[i]=man;count++;addedThisTick++;
            return true;
        }
        int side=SandFront.side(i);
        var w=c.fight();
        var f=RoadFighter.spawnSand(l,batch,witness,i,at,side==1?-90:90,
                w==null?20:w.hp(i),w==null?null:w.effort(i),this,w==null?0:w.spent(i));
        if(f==null)return false;
        if(i%6==0||i%6==3)f.gear(1);
        men[i]=f;
        refreshRole(i,l.getGameTime());
        if(captain(i))f.setCustomNameVisible(true);
        count++;addedThisTick++;
        return true;
    }
    void refreshRole(int i,long now){
        if(!inCompany(i)||men[i]==null)return;
        label(men[i],i,c.fight()==null?standard(i):c.fight().displays(i,now));
    }
    static void label(RoadFighter soldier,int i,boolean flag){
        int side=SandFront.side(i);
        var name=SandColors.name(side);
        soldier.setCustomName(captain(i)?msg("captain",name):flag?msg("banner",name):
                SandFront.bow(i)?SandColors.msg(side==1?"wheatBow":"copperBow"):msg("rearguard",name));
    }
    private boolean restore(ServerLevel l,int i,Vec3 at){
        // Re-enter a real roster close to its last feet. The witness,
        // corpses and other companies may now occupy the saved spot.
        for(int n=0;n<=16;n++){
            int k=(n-1)&7,r=(n+7)/8;
            int x=(k==0||k==4||k==6?-1:k==1||k==5||k==7?1:0)*r;
            int z=(k==2||k==4||k==5?-1:k==3||k==6||k==7?1:0)*r;
            var hint=at.add(x,0,z);
            if(!l.isPositionEntityTicking(BlockPos.containing(hint)))continue;
            var v=StreetLifeGround.footing(l,hint.x,hint.y,hint.z);
            if(v==null)v=StreetLifeGround.footing(l,hint.x,hint.y-1,hint.z);
            if(WestMelee.inside(v)&&add(l,i,v))return true;
        }
        return false;
    }
    private void clash(ServerLevel l,ServerPlayer p,long now){
        var w=c.fight();
        int added=0;
        boolean full=true;
        for(int i=0;i<COUNT;i++){
            var f=men[i];
            if(w.hp(i)<=0){
                // Let vanilla finish its death animation.
                if(f!=null&&(f.isRemoved()||f.isAlive()))drop(i);
                continue;
            }
            if(f!=null&&(!RoadCompany.present(f,witness,p)||l.getEntity(f.getUUID())!=f||
                    !l.isPositionEntityTicking(f.blockPosition()))){
                drop(i);next[i]=now+4;f=null;
            }
            if(f!=null){
                // The first files can be present before all survivors fit.
                // A remote round still owns that interval. Apply its losses
                // before turn() can issue the first live order, even if
                // this is the tick on which the last file arrives.
                if(!battle.attending())f.catchUpWest(this,w.hp(i),w.spent(i));
                continue;
            }
            if(added>=ADD_LIMIT||allowance<=0||next[i]>now){full=false;continue;}
            var at=w.feet(i);
            // A battle resolved entirely out of sight has no saved feet.
            // Once enough time has passed, show the two resting companies.
            if(at==null&&w.withdrawing()!=0&&now-w.ended()>=300)at=WestRally.post(w,i);
            boolean spawned=w.arrived(i)?restore(l,i,at==null?WestMelee.post(i):at):
                    add(l,i,WestRoute.wingAt(i,(int)(now-c.started())));
            if(!spawned){
                next[i]=now+5;full=false;continue;
            }
            allowance--;added++;
        }
        battle.turn(l,p,now,full);
    }
    void update(ServerLevel l,ServerPlayer p,long now){
        addedThisTick=0;
        camp.hold(l,p,now);
        updateLine(l,p,now);
        int restored=camp.restore(l,p,now,addedThisTick);
        addedThisTick+=restored;
        allowance=Math.max(0,allowance-restored);
        if(c.phase()==Phase.MARCH&&c.fight()!=null&&now%WestScout.PERIOD==0)scout.watch(p,c,now);
        // The two armies get first claim on body slots and additions. The
        // north trail runs beyond the field's exit radius on either end.
        bypass.update(l,p,now,addedThisTick);
        freight.update(l,p,c,now);
    }
    private void updateLine(ServerLevel l,ServerPlayer p,long now){
        boolean site=c.fight()!=null&&c.phase()!=Phase.MARCH;
        if(c.fight()!=null)battle.outside(p);
        if(site&&(c.phase()==Phase.IDLE||p.distanceToSqr(WestRoute.CENTER)>(count==0?ENTER*ENTER:LEAVE*LEAVE))){
            clearLine();return;
        }
        if(c.started()<0||now<c.started()||!near(p.getX(),p.getZ())){clearLine();return;}
        if(batch!=null&&(!batch.equals(c.batch())||!witness.equals(p.getUUID())))clearLine();
        boolean march=c.phase()!=Phase.IDLE;
        if(!march&&count==0)return;
        if(batch==null){
            batch=c.batch();witness=p.getUUID();
        }
        // Shared budget includes hired troops, other formations and road
        // guards in the same area. Releasing a far unit never kills it.
        if(march&&now%10==0){
            int nearby=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(LEAVE),
                    RoadFighter::isAlive).size();
            allowance=room(nearby,count);
        }
        if(site){clash(l,p,now);return;}
        var opening=WestYield.meet(c,p);
        int age=(int)Math.min(now-c.started(),WestRoute.duration(c.plan())+(c.guide()==null?0:WestGuide.LAG));
        int added=0;
        for(int i=0;i<COUNT;i++){
            var f=men[i];
            if(f!=null&&(!RoadCompany.present(f,witness,p)||l.getEntity(f.getUUID())!=f||
                    p.distanceToSqr(f)>LEAVE*LEAVE||!l.isPositionEntityTicking(f.blockPosition()))){
                drop(i);next[i]=now+8;continue;
            }
            if(!march){
                if(f!=null){
                    if(p.distanceToSqr(f)>35*35&&!StreetLifeGround.visible(l,f.position()))drop(i);
                    else f.holdSand(WestRoute.facing(i));
                }
                continue;
            }
            var guide=i==WestGuide.TAIL?c.guide():null;
            boolean split=c.fight()!=null&&!c.fight().arrived(i);
            int tick=split?(int)(now-c.started()):age;
            if(f==null){
                if(next[i]>now||added>=ADD_LIMIT||allowance<=0)continue;
                var aim=split?WestRoute.wingAt(i,tick):guide==null?WestRoute.at(i,c.plan(),age):guide.at(age);
                if(p.distanceToSqr(aim)>ENTER*ENTER){
                    next[i]=now+5;continue;
                }
                if(!add(l,i,aim)){next[i]=now+6;continue;}
                f=men[i];allowance--;added++;
            }
            if(c.plan()!=Plan.BATTLE&&age>=WestRoute.roadEnd(c.plan())&&f.position().distanceToSqr(
                    WestRoute.at(i,c.plan(),WestRoute.duration(c.plan())))<.4*.4){
                f.holdSand(WestRoute.facing(i));
            }else if(split)f.order(p,WestRoute.wingGoal(i,tick,f.position()),null,false);
            else if(guide==null){
                var goal=WestRoute.goal(i,c.plan(),age,f.position());
                f.order(p,opening==null?goal:opening.step(l,i,f.position(),goal),null,false);
            }else{
                var prior=fighter(i-1);
                var point=guide.goal(age,f.position(),prior==null?null:prior.position());
                if(point==WestGuide.WAIT)f.holdSand(90);
                else f.order(p,point,null,false);
            }
        }
    }
    static boolean near(double x,double z){
        return x>=11240&&x<=11690&&z>=7900&&z<=8120;
    }
}
