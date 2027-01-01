package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.MarchDelivery.*;
import static cn.crownatlas.MarchDelivery.Kind.CANVAS;
import static cn.crownatlas.SpindleLanding.*;
import static java.lang.Math.*;

/** Two independent endpoint tests. The destination fixture has no voyage,
 * so never count it as evidence for a lake crossing. All interaction with
 * either visible driver and every coach seat uses ordinary client input. */
final class AtlasSmokeCanvas implements AtlasSmokeRegional {
    private enum Step { EAST,LANDED,PIER,SLOPE,ROAD,FIND,DESK,SYNC,PACK,RIDE }
    private static final Ticket ROLL=new Ticket(CANVAS,5);
    private final UUID owner;
    private final boolean drop;
    private final String prefix;
    private final AtlasSmokeEastCoach east;
    private final AtlasSmokeSpindleWalk slope=new AtlasSmokeSpindleWalk(false);
    private final AtlasSmokeMarchRide ride;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Stop stop;
    private volatile Step step;
    private volatile boolean arrived;
    private volatile int pressed,ack;
    private int age;
    private double distance;
    private Vec3 previous;
    private Wayfarer actor;

    AtlasSmokeCanvas(ServerPlayer p,boolean drop){
        owner=p.getUUID();previous=p.position();this.drop=drop;
        var level=p.serverLevel();var b=VoyageBook.get(level);
        check(p.getInventory().isEmpty()&&b.coins(owner)==6&&!b.parcels.carrying(owner)&&
                !b.locked()&&level.getServer().isSameThread(),"not a fresh canvas traveller");
        prefix=drop?"regional_canvas_drop_":"regional_canvas_take_";
        east=drop?null:new AtlasSmokeEastCoach(p);
        ride=drop?new AtlasSmokeMarchRide(107,115,2372,1140,8,4,prefix,"CANVAS_"):null;
        stop=drop?CoachMotion.station(107,115):CoachMotion.station(158,3);
        step=drop?Step.PIER:Step.EAST;
        if(drop){
            check(Boolean.getBoolean("atlas.smoke")&&p.blockPosition().equals(FirstStop.SPINDLE.feet())&&
                    level.getServer().getWorldData().getLevelName().startsWith("AtlasQA-"),"not an isolated destination");
            // No grant. Charge the two ordinary fares and use the real
            // ledger to seed exactly one outstanding 4 kg consignment.
            b.credit(owner,-Waystation.fare(0,3));
            b.credit(owner,-Waystation.fare(3,158));
            long t=level.getDayTime();
            var q=b.parcels.quote(b,owner,CANVAS.stall,true,t);
            check(b.coins(owner)==3&&q!=null&&q.action()==Action.TAKE&&q.ticket().equals(ROLL)&&
                    b.parcels.commit(b,owner,CANVAS.stall,true,t,q),"bad destination fixture");
            var copy=VoyageBook.read(b.save(new CompoundTag()));
            check(!copy.locked()&&copy.coins(owner)==3&&ROLL.equals(copy.parcels.ticket(owner)),"lost fixture");
            FreightWire.sync(p);
            log("CANVAS_FIXTURE destination=107 fares=1,2 silver=3 grams=4000 crossing=false");
        }
    }
    private String eastLabel(String id){return prefix+id.substring("regional_east_".length());}
    @Override public List<String> frames(){
        var out=new ArrayList<String>();
        if(drop){
            for(var n:List.of("quay","deliver","duplicate"))out.add(prefix+n);
            out.addAll(ride.frames());
        }else{
            for(var n:east.frames())out.add(eastLabel(n));
            for(var n:List.of("take","return","again","pack"))out.add(prefix+n);
        }
        return out;
    }
    private boolean held(int n){return drop?n==0:(n&1)==1;}
    private double gap(Vec3 pos){return hypot(pos.x-stop.x(),pos.z-stop.z());}
    @Override public void sample(ServerPlayer p){
        var stage=step;
        var l=p.serverLevel();var b=VoyageBook.get(l);var pos=p.position();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!b.locked()&&p.getInventory().isEmpty()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getGameTime()==l.getDayTime()&&
                b.contract(owner)==null&&!b.charts(owner).any()&&SurveyMap.pin(p)==null,"unexpected canvas help");
        if(stage==Step.EAST){east.sample(p);return;}
        if(stage==Step.LANDED&&!arrived){
            east.verify(p);
            check(gap(pos)<.6&&b.coins(owner)==3&&!b.parcels.carrying(owner),"wrong White Sail arrival");
            previous=pos;arrived=true;
        }
        if(stage==Step.RIDE){
            check(ack==1&&!b.parcels.carrying(owner),"paid cargo reappeared");
            ride.sample(p);return;
        }
        double stride=pos.subtract(previous).horizontalDistance();
        check(!p.isPassenger()&&stride<1.4&&abs(pos.y-previous.y)<1.4,"walk skipped "+previous+" to "+pos);
        distance+=stride;previous=pos;
        if(stage==Step.SLOPE)slope.sample(p);
        if(stage==Step.ROAD&&!arrived&&gap(pos)<.55&&p.onGround()){
            check(distance>330&&distance<360&&abs(pos.y-stop.y())<.51,"missing Spindle approach "+distance);
            log("CANVAS_WALK metres="+distance+" silver=3 grams=4000");arrived=true;
        }
        var t=b.parcels.ticket(owner);
        check((t==null||ROLL.equals(t))&&RoadLoad.parcels(b,owner)==(t==null?0:4000)&&
                SaddleFreight.handSlots(b,owner)==(t==null?2:1),"wrong canvas weight or slots");
        int n=ack;
        if((t!=null)!=held(n)){
            n++;
            check(n==pressed&&arrived&&gap(pos)<4&&n<=(drop?1:3)&&held(n)==(t!=null),"unrequested handover");
            log("CANVAS_CHANGE actor="+(drop?CANVAS.driver:CANVAS.stall)+" n="+n+" grams="+
                    RoadLoad.parcels(b,owner)+" silver="+b.coins(owner));
        }
        check(b.coins(owner)==(drop&&n==1?8:3),"duplicate payment or deposit");
        ack=n;
    }
    private void go(Step next){age=0;step=next;}
    private void desk(Minecraft mc,WaystationClient.Desk ui,BiPredicate<Minecraft,String> photo){
        var o=ui.offer;
        check(actor==ui.actor&&actor.getUUID().equals(o.npc())&&actor.getId()==o.actor()&&
                o.from()==(drop?107:158)&&o.to()==(drop?115:3)&&o.fare()==(drop?4:2)&&
                o.cash()==(drop&&ack==1?8:3)&&ui.ride().active==(o.cash()>=o.fare())&&!o.busy(),"bad canvas desk");
        var button=ui.parcelButton();
        if(drop&&ack==1){
            check(o.parcel()==null&&button==null&&ui.ride().active,"second payment available");
            if(photo.test(mc,prefix+"duplicate")){
                ui.onClose();log("CANVAS_PAID silver=8 repeat=false coach=true");go(Step.RIDE);
            }
            return;
        }
        var expected=drop?Action.DELIVER:ack==1?Action.RETURN:Action.TAKE;
        check(o.parcel()!=null&&o.parcel().ticket().equals(ROLL)&&o.parcel().action()==expected&&
                button!=null&&button.active&&button.visible&&
                ui.getChildAt(button.getX()+button.getWidth()/2,button.getY()+button.getHeight()/2).orElse(null)==button,
                "missing or covered "+expected);
        if(!photo.test(mc,prefix+(drop?"deliver":ack==0?"take":ack==1?"return":"again")))return;
        pressed++;press(ui,button);go(Step.SYNC);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        if(step==Step.EAST){
            if(east.drive(mc,(game,id)->photo.test(game,eastLabel(id))))go(Step.LANDED);
            return false;
        }
        if(step==Step.RIDE)return ride.drive(mc,photo);
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<(step==Step.SLOPE?3200:800),"canvas timeout "+step+" at "+p.position()+" ack="+ack);
        switch(step){
            case LANDED->{if(arrived)go(Step.FIND);}
            case PIER->{
                if(!ROLL.equals(FreightClient.parcel(p))||!walk.go(mc,X+.5,Z+.5,.29)||!p.onGround())break;
                if(walk.face(mc,ROOT+.5,Y+1,Z+.5)&&photo.test(mc,prefix+"quay"))go(Step.SLOPE);
            }
            case SLOPE->{if(slope.drive(mc))go(Step.ROAD);}
            case ROAD->{if(arrived)go(Step.FIND);else walk.go(mc,stop.x(),stop.z(),.25);}
            case FIND->{
                if(age>9&&mc.screen==null){
                    actor=AtlasSmokeMarchRide.approach(mc,walk,drop?CANVAS.driver:CANVAS.stall);
                    if(actor!=null)go(Step.DESK);
                }
            }
            case DESK->{if(age>8&&mc.screen instanceof WaystationClient.Desk ui)desk(mc,ui,photo);}
            case SYNC->{
                if(age<10||mc.screen!=null||ack!=pressed||!java.util.Objects.equals(FreightClient.parcel(p),held(ack)?ROLL:null))break;
                if(!drop&&ack==3){mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);go(Step.PACK);}
                else go(Step.FIND);
            }
            case PACK->{
                if(age>18&&photo.test(mc,prefix+"pack")){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);return true;
                }
            }
            default->throw new IllegalStateException("canvas stage");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        if(drop)ride.verify(p);
        var b=VoyageBook.get(p.serverLevel());
        check(pressed==ack&&ack==(drop?1:3)&&b.coins(owner)==(drop?4:3)&&
                b.parcels.carrying(owner)!=drop&&arrived&&p.onGround(),"incomplete canvas endpoint");
        log("REGIONAL_CANVAS_OK drop="+drop+" fixture="+drop+" silver="+b.coins(owner)+
                " grams="+RoadLoad.parcels(b,owner)+" actions="+ack+" crossing=false");
    }
}
