package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Client and server witnesses for a single traveller's morning. Never move
 * the worker, set a schedule, load a remote chunk or grant a free ticket. */
final class AtlasSmokeWorkshops implements AtlasSmokeRegional {
    private static final List<String> PHOTOS=List.of("regional_shops_bake","regional_shops_baker",
            "regional_shops_oven","regional_shops_ticket","regional_shops_ride",
            "regional_shops_forge","regional_shops_smith","regional_shops_anvil");
    private static final double[][] BAKERY={{.5,.5},{18.5,.5},{18.5,-19.5},{16.5,-19.5}};
    private static final double[][] NORTH={{18.5,-19.5},{18.5,.5},{.5,.5},{.5,-119.5}};
    private static final double[][] FORGE={{-87.5,-784.5},{-108.5,-784.5},{-108.5,-783.5}};
    private static final BlockPos BLAZE=new BlockPos(2,Atlas.at(2,-484).y()+2,-484);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Visit bake,forge;
    private final UUID coachman;
    private Vec3 last;
    private CoachEntity car;
    private double walked,driven;
    private volatile boolean arrived,trail;
    private int seated,phase,age,waypoint,leg;

    private static final class Visit {
        final String id,key;
        final UUID person;
        final boolean baker;
        final BlockPos hearth,bench,table;
        final HouseholdPlan plan;
        Vec3 last,hushed;
        double distance,drift;
        int steps;
        volatile int actor=-1,working,stopped;
        volatile boolean resumed;
        boolean answered;
        Visit(ServerPlayer p,boolean baker){
            this.baker=baker;
            plan=new HouseholdPlan(baker?0:1,baker?SettlementPlan.Use.BAKE:SettlementPlan.Use.FORGE);
            id=baker?"household/green/bake":"household/birch/forge";
            check(plan.id.equals(id),"unexpected shift "+plan.id);
            key="journey.crownatlas.household."+(baker?"baker.":"smith.");
            person=Wayfarer.stableId(p.serverLevel(),id);
            hearth=baker?new BlockPos(14,82,-24):new BlockPos(-111,114,-787);
            bench=baker?new BlockPos(13,82,-20):new BlockPos(-106,114,-783);
            table=baker?new BlockPos(13,83,-18):new BlockPos(-108,115,-779);
        }
        void sample(ServerPlayer p){
            var level=p.serverLevel();
            // Only assert fixtures with the player inside. In particular,
            // do not fetch Birchpost while the player is still in town.
            if(!bench.closerToCenterThan(p.position(),12))return;
            if(!(level.getEntity(person) instanceof Wayfarer w)){
                check(actor==-1,"lost nearby "+id);return;
            }
            if(actor<0){
                check(level.getBlockState(table).is(baker?Blocks.CAKE:Blocks.SMITHING_TABLE)&&
                        level.getBlockState(hearth).is(baker?Blocks.SMOKER:Blocks.BLAST_FURNACE)&&
                        level.getBlockState(bench).is(baker?Blocks.CRAFTING_TABLE:Blocks.CHIPPED_ANVIL),
                        "wrong fixtures "+id+" hearth="+level.getBlockState(hearth)+" bench="+level.getBlockState(bench));
                actor=w.getId();
            }
            var at=w.position();
            check(w.getId()==actor&&id.equals(w.identity())&&w.isAlive()&&!w.isInWall()&&
                    plan.inside(at.x,at.y,at.z),"wrong workshop "+id+" at "+at);
            if(last!=null){
                double d=last.distanceTo(at);
                check(d<.45,"worker jumped "+id+" "+d);
                if(d>.02&&w.activity()==Wayfarer.Activity.WALK){distance+=d;steps++;}
            }
            last=at;
            if(w.activity()==Wayfarer.Activity.WORK&&p.hasLineOfSight(w)&&
                    (bench.closerToCenterThan(at,3.1)||hearth.closerToCenterThan(at,3.1)||
                            table.closerToCenterThan(at,3.1)))working++;
            if(w.speakingTo(p)){
                check(w.activity()==Wayfarer.Activity.TALK&&p.hasLineOfSight(w),"stale conversation "+id);
                if(++stopped==7)hushed=at;
                if(hushed!=null){
                    drift=max(drift,hushed.distanceTo(at));
                    check(drift<.05,"walking through conversation "+id+" "+drift);
                }
            }else if(hushed!=null&&w.activity()==Wayfarer.Activity.WALK&&at.distanceToSqr(hushed)>1.1*1.1)resumed=true;
        }
        void verify(){
            check(answered&&working>=5&&distance>2&&steps>14&&stopped>=36&&resumed&&drift<.05,
                    "incomplete "+id+" distance="+distance+" work="+working+" steps="+steps+" stopped="+stopped);
            log("SHOPS_WORKER id="+id+" entity="+actor+" work="+working+" moved="+distance+
                    " stopped="+stopped+" drift="+drift+" resumed="+resumed);
        }
    }

    AtlasSmokeWorkshops(ServerPlayer p){
        last=p.position();
        bake=new Visit(p,true);
        forge=new Visit(p,false);
        coachman=Wayfarer.stableId(p.serverLevel(),Waystation.id(0,1));
        check(Waystation.fare(0,1)==2&&Waystation.fare(0,5)==2&&Waystation.fare(5,78)==4&&
                CoachMotion.direction(0,5)==Routes.W&&CoachMotion.direction(5,78)==Routes.W,"unexpected local fares");
    }
    @Override public List<String> frames(){return PHOTOS;}
    @Override public void sample(ServerPlayer p){
        check(p.isAlive()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.getAbilities().mayfly,"unsafe traveller "+p.position());
        double stride=p.position().subtract(last).horizontalDistance();
        if(p.getVehicle() instanceof CoachEntity c){
            if(car==null){
                check(bake.resumed&&c.from()==0&&c.to()==1&&c.travelled()<1,"wrong coach");
                car=c;
            }
            double d=c.travelled();
            check(c==car&&!arrived&&c.getFirstPassenger()==p&&d>=driven&&d-driven<=CoachMotion.STRIDE+.002&&
                    (seated==0||stride<=CoachMotion.STRIDE+.002),"carriage discontinuity "+stride);
            driven=d;
            seated++;
            // This bend turns from east to west immediately before the
            // blaze. Compare its side at the crossing, not on the approach.
            if(!trail&&abs(p.getZ()-(BLAZE.getZ()+.5))<.55){
                var l=p.serverLevel();
                check(l.hasChunkAt(BLAZE)&&l.getBlockState(BLAZE).is(Blocks.ORANGE_WOOL)&&
                        l.getBlockState(BLAZE.above().west()).is(Blocks.LANTERN)&&p.getX()<BLAZE.getX(),
                        "missing roadside clue "+BLAZE);
                trail=true;
            }
        }else{
            check(!p.isPassenger()&&stride<2,"unexpected walk "+stride);
            if(car!=null&&!arrived){
                var stop=CoachMotion.station(1,0);
                check(abs(driven-CoachMotion.metres(0,1))<.51&&
                        hypot(p.getX()-stop.x(),p.getZ()-stop.z())<.1,"early departure "+driven);
                arrived=true;
            }else walked+=stride;
            (arrived?forge:bake).sample(p);
        }
        last=p.position();
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&book.coins(p.getUUID())==(car==null?6:4)&&
                !book.charts(p.getUUID()).any(),"unexpected money or chart");
    }
    private static boolean local(Component c,String key){
        return c.getContents() instanceof TranslatableContents t&&key.equals(t.getKey())&&
                I18n.exists(key)&&!c.getString().isBlank()&&I18n.get(key).equals(c.getString());
    }
    private static void press(Screen s,Button b){
        check(b!=null&&b.active&&b.visible,"missing action");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(s.getChildAt(x,y).orElse(null)==b&&s.mouseClicked(x,y,0),"covered action");
        s.mouseReleased(x,y,0);
    }
    private static void ask(TravellerClient.Conversation ui,Visit v){
        check(local(ui.spoken(),v.key+"greet"),"unexpected greeting "+ui.spoken());
        for(var widget:ui.children())if(widget instanceof TravellerClient.Reply b&&local(b.getMessage(),v.key+"question")){
            press(ui,b);return;
        }
        throw new IllegalStateException("no local question "+v.id);
    }
    private static boolean correct(Visit v,Component reply){
        if(!local(reply,v.key+"talk"))return false;
        String text=reply.getString();
        return v.baker?text.contains(Waystation.town(5).getString())&&text.contains(Waystation.town(78).getString()):
                text.contains("猎棚")&&text.contains("橙")||text.contains("shelter")&&text.contains("orange");
    }
    private boolean face(Minecraft mc,Wayfarer w){
        return w!=null&&mc.player.hasLineOfSight(w)&&walk.face(mc,w.getX(),w.getY()+1.28,w.getZ());
    }
    private boolean talk(Minecraft mc,Wayfarer w){
        if(!face(mc,w)||!(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
        check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"refused "+w.identity());
        return true;
    }
    private boolean approach(Minecraft mc,double[][] path){
        if(walk.go(mc,path[waypoint][0],path[waypoint][1],.32)&&mc.player.onGround()){
            age=0;
            if(++waypoint==path.length){waypoint=0;return true;}
        }
        return false;
    }
    private void next(){phase++;age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        var p=mc.player;
        var v=leg==0?bake:forge;
        var w=mc.level.getEntity(v.actor) instanceof Wayfarer who?who:null;
        int first=leg==0?0:5;
        if(++age>1800||age%300==0){
            var state="leg="+leg+" phase="+phase+" point="+waypoint+" feet="+p.position()+" screen="+mc.screen+
                    " actor="+(w==null?"absent":w.position()+"/"+w.activity())+" work="+v.working+" stopped="+v.stopped;
            if(age>1800)throw new IllegalStateException(state);
            log("SHOPS_STEP "+state);
        }
        switch(phase){
            case 0->{if(approach(mc,leg==0?BAKERY:FORGE))next();}
            case 1->{
                if(face(mc,w)&&v.working>=5&&w.activity()==Wayfarer.Activity.WORK&&
                        shot.test(mc,PHOTOS.get(first)))next();
            }
            case 2->{
                if(w==null)break;
                face(mc,w);
                if(w.activity()==Wayfarer.Activity.WALK&&w.distanceToSqr(p)<8.3&&talk(mc,w))next();
            }
            case 3->{
                if(w!=null&&v.stopped>=12&&mc.screen instanceof TravellerClient.Conversation ui&&ui.talkingTo(w)){
                    ask(ui,v);next();
                }
            }
            case 4->{
                if(!(mc.screen instanceof TravellerClient.Conversation ui)||age<12||v.stopped<36)break;
                check(w!=null&&ui.talkingTo(w)&&correct(v,ui.spoken()),"wrong answer "+ui.spoken());
                if(shot.test(mc,PHOTOS.get(first+1))){
                    log("SHOPS_ANSWER actor="+v.id+" words="+ui.spoken().getString());
                    v.answered=true;ui.onClose();next();
                }
            }
            case 5->{
                if(face(mc,w)&&v.resumed&&w.activity()==Wayfarer.Activity.WALK&&shot.test(mc,PHOTOS.get(first+2))){
                    if(leg==1)return true;
                    next();
                }
            }
            case 6->{if(approach(mc,NORTH))next();}
            case 7->{
                if(age<6)break;
                for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer driver&&driver.getUUID().equals(coachman)){
                    if(driver.distanceToSqr(p)>7.7)walk.go(mc,driver.getX(),driver.getZ(),2.2);
                    else if(talk(mc,driver))next();
                    break;
                }
            }
            case 8->{
                if(age<10||!(mc.screen instanceof WaystationClient.Desk ui))break;
                var o=ui.offer;
                check(o.npc().equals(coachman)&&o.from()==0&&o.to()==1&&o.cash()==6&&
                        o.fare()==2&&!o.busy()&&!o.owned(),"unexpected Birchpost ticket");
                if(shot.test(mc,PHOTOS.get(3))){press(ui,ui.ride());next();}
            }
            case 9->{
                if(!(p.getVehicle() instanceof CoachEntity c)||c.from()<0)break;
                check(c.from()==0&&c.to()==1,"wrong client coach");
                walk.face(mc,BLAZE.getX()+.5,BLAZE.getY()+1,BLAZE.getZ()+.5);
                if(trail&&shot.test(mc,PHOTOS.get(4)))next();
            }
            case 10->{
                if(p.getVehicle() instanceof CoachEntity c){
                    var t=CoachMotion.route(0,1).at(0,c.travelled()+16);
                    walk.face(mc,t.x(),p.getEyeY()-.3,t.z());
                }else if(arrived&&p.onGround()){
                    leg=1;phase=age=0;
                }
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        bake.verify();forge.verify();
        check(arrived&&trail&&car!=null&&car.isRemoved()&&p.serverLevel().getEntity(car.getUUID())==null&&
                p.serverLevel().getEntity(bake.person)==null&&seated>1100&&walked>400&&p.onGround()&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==4,"incomplete workshops trip "+walked);
        log("REGIONAL_SHOPS_OK workers=2 stopped=true resumed=true ticket=2 silver=4 trail=true walked="+walked+
                " driven="+driven+" seated="+seated+" retired=true");
    }
}
