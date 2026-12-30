package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LandLedger.Action.*;
import static cn.crownatlas.LandLedger.Stop.*;

/** Long survival run. Reuse the complete riding test, including its disk
 * round trip, then trade until the actual purse covers the Birch Post deed.
 * All changes are through ordinary controls. The server side only observes. */
final class AtlasSmokeEstate implements AtlasSmokeRegional {
    private static final int PRICE=36;
    private static final List<String> EXTRA=List.of("regional_estate_double","regional_estate_ready",
            "regional_estate_smith","regional_estate_confirm","regional_estate_deed");
    private static final List<Routes.Point> NORTH_ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .dropWhile(p->p.z()>-120).takeWhile(p->p.z()>-750).toList();
    private static final double[][] SHOP={{-87.5,-752.5},{-87.5,-784.5},{-108.5,-784.5},{-108.5,-783.5}};
    private enum Step { FIRST,HANDOVER,DESK,PAGE,MOUNT,CROSS,FORK,TRAIL,STOP,DOWN,
        VERGE,WALK,DOOR,SMITH,ASK,CHAT,OFFER,CONFIRM,DEED,DONE }
    private record Account(long revision,long cash,int feed,int iron,long deliveries,long supply){
        Account after(LandLedger.Action action,LandLedger.View v){
            return switch(action){
                case ACCEPT->new Account(revision+1,cash,1,iron,deliveries,supply);
                case DELIVER->new Account(revision+1,cash+v.wage(),0,iron,deliveries+1,supply);
                case BUY_IRON->new Account(revision+1,cash-v.buy(),feed,iron+1,deliveries,supply);
                case SELL_IRON->new Account(revision+1,cash+v.sell(),feed,iron-1,deliveries,supply+1);
                default->throw new IllegalStateException("unplanned order");
            };
        }
    }
    private final UUID owner,smith;
    private final AtlasSmokeSaddle first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private final EscortTrail.Path trail=EscortTrail.route(true);
    private volatile Step step=Step.FIRST;
    private volatile Account current,expected;
    private volatile boolean bought,parked;
    private UUID horse;
    private int actor,legs;
    private Vec3 last;
    private boolean passed,mounted,onFoot;
    private double ridden,walked,leg;
    private long completed,previous;
    private int age,wait,index,reopened;
    private boolean west,doubled;
    private double along;

    AtlasSmokeEstate(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();smith=Wayfarer.stableId(p.serverLevel(),HouseholdPlan.SMITH);
        first=new AtlasSmokeSaddle(p,save,scratch,seed,new AtlasSmokeLandTrade(true));
        check(VoyageBook.get(p.serverLevel()).coins(owner)==6,"unexpected starting balance");
        log("ESTATE_START silver=6 fixture=false");
    }
    @Override public List<String> frames(){
        var all=new ArrayList<>(first.frames());all.addAll(EXTRA);return List.copyOf(all);
    }
    private void receipt(Account a){
        check(a.deliveries==completed+1&&a.feed==0&&a.iron==0,"bad settlement "+a);
        completed=a.deliveries;
        log("ESTATE_TRIP round="+completed+" silver="+a.cash+" delivered="+a.deliveries+
                " supplied="+a.supply+" revision="+a.revision);
    }
    private Account read(ServerPlayer p,VoyageBook b,LandLedger.Stop stop){
        long time=p.serverLevel().getDayTime();
        var v=b.land.preview(owner,horse,stop,time,b.market().pack(horse).size(),b.grainPrice(time));
        check(v.portSlots()==0&&b.land.count(horse)==v.feed()+v.iron(),"unaccounted goods");
        return new Account(v.revision(),b.coins(owner),v.feed(),v.iron(),b.land.delivered(),b.land.supplied());
    }
    private void journey(ServerPlayer p,Account a,Horse h,LandLedger.Stop stop){
        var at=h.position();
        double stride=at.subtract(last).horizontalDistance();
        check(stride<1.4&&h.isAlive()&&h.isSaddled()&&owner.equals(h.getOwnerUUID())&&
                h.getId()==actor&&!RoadWatch.exposed(at.x,at.z),"lost carrier "+at);
        last=at;
        if(p.isPassenger()){
            check(p.getVehicle()==h&&h.getControllingPassenger()==p&&(a.feed==1||a.iron==2),
                    "wrong rider or load "+a);
            if(!mounted){mounted=true;parked=false;passed=false;leg=0;}
            passed|=at.x>92&&at.x<102&&at.z< -15.5;
            ridden+=stride;leg+=stride;
        }else if(mounted){
            check(passed&&leg>238&&stop==(a.feed>0?BRIDGE:NORTH),"wrong dismount at "+at+" leg="+leg);
            legs++;mounted=false;parked=true;
            log("ESTATE_STOP stop="+stop+" metres="+leg+" revision="+a.revision+" horse="+horse);
        }
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.FIRST){first.sample(p);return;}
        var level=p.serverLevel();var b=VoyageBook.get(level);
        if(phase==Step.HANDOVER&&current==null){
            first.verify(p);
            horse=b.mounts.owned(owner);
            var h=(Horse)level.getEntity(horse);
            check(h!=null&&LandTradeWire.station(p.position(),h.position())==NORTH,"missing station horse");
            actor=h.getId();last=h.position();
            var a=read(p,b,NORTH);
            receipt(a);current=a;return;
        }
        check(!b.locked()&&owner.equals(p.getUUID())&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.getInventory().isEmpty()&&horse.equals(b.mounts.owned(owner))&&
                b.escorts.live(owner).delivered==1&&!b.escorts.active(owner)&&b.contract(owner)==null,"unexpected estate rider");
        if(phase.ordinal()<Step.VERGE.ordinal()){
            var h=(Horse)level.getEntity(horse);
            check(h!=null,"despawn during freight");
            var stop=LandTradeWire.station(p.position(),h.position());
            var a=read(p,b,stop);
            if(!a.equals(current)){
                check(a.equals(expected)&&!p.isPassenger()&&stop!=ROAD&&h.distanceToSqr(p)<25,
                        "unquoted transaction "+a+" wanted "+expected);
                if(stop==NORTH&&a.feed==0&&a.iron==0)receipt(a);
                current=a;
            }
            journey(p,a,h,stop);return;
        }
        if(!onFoot){last=p.position();onFoot=true;}
        double stride=p.position().subtract(last).horizontalDistance();
        check(!p.isPassenger()&&stride<1.3,"skipped road "+last+" -> "+p.position());
        last=p.position();walked+=stride;
        boolean owns=owner.equals(b.works.owner());
        check(b.coins(owner)==current.cash-(owns?PRICE:0)&&b.ironSupply()==current.supply&&b.land.count(horse)==0,
                "money changed on road");
        if(owns&&!bought){
            long now=level.getDayTime();
            var v=b.works.view(owner,now,b.ironSupply(),b.grainPrice(now));
            check((phase==Step.DEED||phase==Step.CONFIRM)&&v.revision()==1&&v.mode()==BirchWorks.Mode.TOOLS&&
                    v.supplied()==current.supply&&v.stock()==2&&v.till()==0&&v.made()==0&&walked>700&&
                    level.getEntity(smith) instanceof Wayfarer w&&p.hasLineOfSight(w)&&p.distanceToSqr(w)<25,
                    "deed or opening iron changed "+v);
            bought=true;
        }
    }

    private void move(Step to){age=wait=index=0;step=to;}
    private boolean alongside(Minecraft mc){
        if(!(mc.level.getEntity(actor) instanceof Horse h)||!horse.equals(h.getUUID()))return false;
        if(mc.player.distanceToSqr(h)<=8.4)return true;
        walk.go(mc,h.getX(),h.getZ(),2.4);return false;
    }
    private void desk(Minecraft mc){
        if(mc.screen==null){
            if(!alongside(mc))return;
            mc.options.keyShift.setDown(true);
            if(age%18==8&&mc.player.isShiftKeyDown())first.talk(mc,actor);
        }else if(mc.screen instanceof SaddleFreightClient ui&&!ui.waiting()&&++wait>=5){
            var mark=ui.snapshot();
            check(mark.horse().equals(horse)&&mark.actor()==actor&&mark.feed()==current.feed&&mark.iron()==current.iron,
                    "wrong pannier manifest");
            first.press(ui,ui.roadButton());move(Step.PAGE);
        }
    }
    private void order(LandTradeClient ui,LandLedger.Action choice){
        previous=ui.token();expected=current.after(choice,ui.snapshot());
        log("ESTATE_ORDER act="+choice+" revision="+current.revision+" silver="+current.cash+" expected="+expected.cash);
        first.press(ui,ui.action(choice));wait=age=0;
    }
    private void page(Minecraft mc,BiPredicate<Minecraft,String> shot){
        // A nudge after dismount can invalidate a quote. Reinspect once
        // through the normal panniers, never resend a stale button packet.
        if(mc.screen==null&&age>45){
            check(reopened++==0,"repeatedly lost station quote "+current);
            log("ESTATE_REOPEN account="+current+" requested="+expected);
            expected=null;move(Step.DESK);return;
        }
        if(!(mc.screen instanceof LandTradeClient ui)||ui.waiting()||ui.token()==previous||
                expected!=null&&!expected.equals(current)||++wait<6)return;
        var v=ui.snapshot();var a=current;
        check(v.revision()==a.revision&&horse.equals(v.horse())&&owner.equals(v.owner())&&v.stop()!=ROAD&&
                ui.cash()==a.cash&&v.feed()==a.feed&&v.iron()==a.iron&&v.portSlots()==0,"stale land receipt");
        if(v.stop()==NORTH){
            if(a.iron>0){order(ui,SELL_IRON);return;}
            if(a.feed==0){
                if(a.cash>=PRICE&&a.deliveries>=3){
                    if(shot.test(mc,EXTRA.get(1))){
                        log("ESTATE_READY silver="+a.cash+" cost=36 supplied="+a.supply+" rounds="+a.deliveries);
                        ui.onClose();move(Step.VERGE);
                    }
                    return;
                }
                order(ui,ACCEPT);return;
            }
            west=false;
        }else{
            if(a.feed>0){order(ui,DELIVER);return;}
            if(a.iron<2){order(ui,BUY_IRON);return;}
            if(!doubled){if(!shot.test(mc,EXTRA.get(0)))return;doubled=true;}
            west=true;
        }
        ui.onClose();move(Step.MOUNT);
    }
    private boolean foot(Minecraft mc,double x,double z,boolean run){
        boolean there=walk.go(mc,x,z,run?.52:.32);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.horizontalCollision&&mc.player.onGround());
        }
        return there&&mc.player.onGround();
    }
    private Wayfarer smith(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&smith.equals(w.getUUID()))return w;
        return null;
    }
    private void shop(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!(mc.screen instanceof BirchWorksClient ui)||ui.waiting()||age<9)return;
        var v=ui.snapshot();
        if(step==Step.DEED){
            if(!bought)return;
            check(ui.token()!=previous&&owner.equals(v.owner())&&v.revision()==1&&v.stock()==2&&
                    v.supplied()==current.supply&&ui.cash()==current.cash-PRICE,"wrong visible deed");
            if(shot.test(mc,EXTRA.get(4))){ui.onClose();move(Step.DONE);}
            return;
        }
        check(v.owner()==null&&v.price()==PRICE&&ui.cash()==current.cash,"unaffordable or already owned");
        if(step==Step.OFFER){
            check(!ui.confirming(),"skipped offer");
            previous=ui.token();first.press(ui,ui.action(BirchWorks.Act.BUY));move(Step.CONFIRM);
        }else{
            check(ui.confirming()&&previous==ui.token(),"missing confirmation");
            if(shot.test(mc,EXTRA.get(3))){first.press(ui,ui.action(BirchWorks.Act.BUY));move(Step.DEED);}
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.FIRST){
            if(first.drive(mc,shot))move(Step.HANDOVER);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        check(++age<(step==Step.WALK?6200:1200),"estate timeout "+step+" at "+p.position()+" screen="+mc.screen);
        if(age%400==0)log("ESTATE_WAIT step="+step+" at="+p.position()+" account="+current+" screen="+mc.screen);
        switch(step){
            case HANDOVER->{if(current!=null)move(Step.DESK);}
            case DESK->desk(mc);
            case PAGE->page(mc,shot);
            case MOUNT->{
                if(!p.isPassenger()){if(alongside(mc)&&age%18==1)first.talk(mc,actor);break;}
                check(p.getVehicle() instanceof Horse h&&horse.equals(h.getUUID()),"wrong carrier");
                along=west?trail.length():trail.fork()-1;
                move(west?Step.TRAIL:Step.CROSS);
            }
            case CROSS->{if(walk.go(mc,.5,.5,.62))move(Step.FORK);}
            case FORK->{
                if(west){if(walk.go(mc,.5,-115.5,.62))move(Step.STOP);}
                else if(walk.go(mc,72.5,.5,.62))move(Step.TRAIL);
            }
            case TRAIL->{
                if(west?p.getX()<=72.5:p.getX()>=129){move(west?Step.CROSS:Step.STOP);break;}
                along=trail.project(p.getX(),p.getZ(),along);
                var next=trail.at(along+(west?-2.45:2.45));
                walk.go(mc,next.x(),next.z(),.38);
            }
            case STOP->{if(age>22)move(Step.DOWN);}
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&parked&&age>=14){reopened=0;move(Step.DESK);}
            }
            case VERGE->{if(foot(mc,.5,-124.5,false))move(Step.WALK);}
            case WALK->{
                var node=NORTH_ROAD.get(index);
                if(foot(mc,node.x()+.5,node.z()+.5,node.z()>-480)&&++index==NORTH_ROAD.size())move(Step.DOOR);
            }
            case DOOR->{
                var node=SHOP[index];
                if(foot(mc,node[0],node[1],false)&&++index==SHOP.length)move(Step.SMITH);
            }
            case SMITH,ASK->{
                var w=smith(mc);
                if(w==null||!p.hasLineOfSight(w))break;
                if(step==Step.SMITH){
                    if(walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())&&shot.test(mc,EXTRA.get(2)))move(Step.ASK);
                }else if(p.distanceToSqr(w)<8.3&&p.onGround()&&first.talk(mc,w.getId()))move(Step.CHAT);
            }
            case CHAT->{
                if(age>8&&mc.screen instanceof TravellerClient.Conversation ui&&smith(mc)!=null&&ui.talkingTo(smith(mc))){
                    first.press(ui,ui.worksButton());move(Step.OFFER);
                }
            }
            case OFFER,CONFIRM,DEED->shop(mc,shot);
            case DONE->{return mc.screen==null&&age>8;}
            default->throw new IllegalStateException("unexpected estate phase");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        check(step==Step.DONE&&bought&&doubled&&owner.equals(b.works.owner())&&b.coins(owner)==current.cash-PRICE&&
                completed>=3&&completed==current.deliveries&&legs==2*(completed-1)&&
                b.ironSupply()==1+2*(completed-1)&&b.land.delivered()==completed&&b.land.count(horse)==0&&
                horse.equals(b.mounts.owned(owner))&&p.getInventory().isEmpty()&&p.onGround(),"incomplete estate run");
        log("REGIONAL_ESTATE_OK fixture=false cost=36 paid=true before="+current.cash+" silver="+b.coins(owner)+
                " delivered="+completed+" supplied="+b.ironSupply()+" same=true rejoin=true"+
                " additionalRidden="+ridden+" walked="+walked+" horse="+horse);
    }
}
