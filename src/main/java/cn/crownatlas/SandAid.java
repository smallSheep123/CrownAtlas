package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.SandColors.msg;

/** One battle dressing. Only the completed treatment lives in SandFront.
 * A quote and a crouched attempt belong to this particular live formation. */
final class SandAid {
    static final int PRICE=1,TICKS=16;
    private static final int EXPIRES=160;
    record Quote(UUID batch,UUID helper,int patient,int slot,int wool,long silver){}
    private record Visit(Quote quote,int actor,long at,float health){}
    private Visit asked,working;

    static Quote quote(SandFront front,VoyageBook b,UUID who,int i,int slot,int count,long now){
        if(front.locked()||b.locked()||front.dressing()!=null||!front.signalWindow(now)||front.remaining(now)<=TICKS||
                !Freight.carrier(who)||front.sideOf(who)==0||front.sideOf(who)!=SandFront.side(i)||
                front.alive(1)==0||front.alive(2)==0||front.hp(i)<=0||front.hp(i)>=20||
                slot<0||slot>=9||count<0||count>64||count==0&&b.coins(who)<PRICE)return null;
        return new Quote(front.batch(),who,i,slot,count,b.coins(who));
    }
    /** The live caller supplies the hand and patient again on every tick.
     * A lost or changed hand can never fall back to charging the purse. */
    static boolean finish(SandFront front,VoyageBook b,Quote plan,UUID who,int patient,float hp,
                          int slot,int count,long started,long now){
        if(plan==null||started<front.tick()||now-started!=TICKS||!plan.batch.equals(front.batch())||
                !plan.helper.equals(who)||plan.patient!=patient||plan.slot!=slot||plan.wool!=count||
                b.locked()||b.coins(who)!=plan.silver||count<0||count>64||count==0&&plan.silver<PRICE||
                !front.bandage(plan.batch,who,patient,now,hp,count>0))return false;
        if(count==0)b.credit(who,-PRICE);
        return true;
    }
    private static int count(ServerPlayer p){
        var hand=p.getMainHandItem();
        return hand.isEmpty()?0:SandArms.plain(hand)?hand.getCount():-1;
    }
    private static boolean near(SandFront front,ServerPlayer p,RoadFighter body){
        var l=p.serverLevel();
        return body!=null&&body.isAlive()&&!body.isRemoved()&&body.level()==l&&l.getEntity(body.getUUID())==body&&
                front.scene.active()&&front.scene.fighter(body.sandIndex())==body&&p.getUUID().equals(body.owner())&&
                front.sideOf(p.getUUID())==SandFront.side(body.sandIndex())&&front.hp(body.sandIndex())==body.getHealth()&&
                body.getMaxHealth()>=20&&RoadCamp.single(l)&&l.players().get(0)==p&&l.isPositionEntityTicking(body.blockPosition())&&
                p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.isSleeping()&&!p.getAbilities().flying&&
                p.containerMenu==p.inventoryMenu&&!ReedGateDesk.occupied(p,VoyageBook.get(l))&&
                SandField.inside(p.position())&&SandField.inside(body.position())&&p.distanceToSqr(body)<=3.5*3.5&&
                p.hasLineOfSight(body);
    }
    void clear(){asked=working=null;}
    void stop(ServerPlayer p){
        if(working!=null)p.sendSystemMessage(msg("aid.stop"));
        clear();
    }
    void inspect(SandFront front,ServerPlayer p,RoadFighter body){
        if(working!=null)return;
        var prior=asked;asked=null;
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(!front.signalWindow(now)||!near(front,p,body))return;
        if(front.dressing()!=null){p.sendSystemMessage(msg("aid.spent"));return;}
        if(body.getHealth()>=20)return;
        var book=VoyageBook.get(l);
        int count=count(p);
        var bid=quote(front,book,p.getUUID(),body.sandIndex(),p.getInventory().selected,count,now);
        if(p.isShiftKeyDown()){
            if(prior==null||bid==null||!bid.equals(prior.quote)||prior.actor!=body.getId()||now<prior.at||
                    now-prior.at>EXPIRES||p.hurtTime>0){
                p.sendSystemMessage(msg("aid.stop"));return;
            }
            working=new Visit(bid,body.getId(),now,p.getHealth());
            p.sendSystemMessage(msg("aid.working"));
        }else if(bid!=null){
            asked=new Visit(bid,body.getId(),now,p.getHealth());
            p.sendSystemMessage(count==0?msg("aid.cost",PRICE):msg("aid.wool"));
        }else if(count==0&&book.coins(p.getUUID())<PRICE)p.sendSystemMessage(msg("aid.poor"));
    }
    private static String display(float hp){return String.format(Locale.ROOT,"%.1f",hp);}
    void tick(SandFront front,ServerPlayer p,long now){
        var active=working;
        if(active==null)return;
        var bid=active.quote;
        var body=front.scene.fighter(bid.patient);
        var l=p.serverLevel();var book=VoyageBook.get(l);
        int held=count(p),slot=p.getInventory().selected;
        if(!p.isShiftKeyDown()||p.hurtTime>0||p.getHealth()<active.health||!near(front,p,body)||
                body.getId()!=active.actor||slot!=bid.slot||held!=bid.wool||book.coins(p.getUUID())!=bid.silver||
                !bid.batch.equals(front.batch())||now<active.at){
            stop(p);return;
        }
        if(now-active.at<TICKS)return;
        if(!finish(front,book,bid,p.getUUID(),body.sandIndex(),body.getHealth(),slot,held,active.at,now)){
            stop(p);return;
        }
        clear();
        var result=front.dressing();
        body.setHealth(result.after());
        if(result.wool()){
            p.getMainHandItem().shrink(1);p.getInventory().setChanged();
            p.inventoryMenu.broadcastChanges();
        }else FreightWire.sync(p);
        l.sendParticles(ParticleTypes.HAPPY_VILLAGER,body.getX(),body.getEyeY()+.25,body.getZ(),4,.19,.1,.19,0);
        var done=msg("aid.done",display(result.before()),display(result.after())).copy();
        if(SandFront.side(result.patient())==1)
            done.append(" ").append(WestCampaign.msg("guide.name",WestGuide.number(result.patient())));
        p.sendSystemMessage(done);
    }
}
