package cn.crownatlas;

import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.*;

/** Real keyboard, mouse and interaction packets. No map writes by the test.
 * A public marker and a paid connection must not turn into a terrain sample. */
final class AtlasSmokeRegionalMap implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_map_mini","regional_map_open","regional_map_realm",
            "regional_map_mark","regional_map_far","regional_map_desk","regional_map_bought","regional_map_route");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Vec3 start;
    private static BlockPos site(int id){var t=RoadCharts.town(id);return new BlockPos(t.x(),0,t.z());}
    private static final BlockPos CAPITAL=site(2),BIRCH=site(1);
    private static final int SEATS=11;
    private int stage,age,crowns;
    private volatile BlockPos pin;
    private volatile long cash;
    private volatile boolean bought,walking;
    private int ticks;
    private Vec3 last;
    private long first;
    private double peak;
    AtlasSmokeRegionalMap(ServerPlayer p){
        start=last=p.position();first=p.serverLevel().getGameTime();
        check(!VoyageBook.get(p.serverLevel()).charts(p.getUUID()).any(),"not an empty account");
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying,"invalid map walk");
        if(!walking)check(p.position().subtract(start).horizontalDistance()<.01,"map moved player");
        double move=p.position().subtract(last).horizontalDistance();peak=Math.max(peak,move);
        check(move<1,"position jump "+p.position());
        last=p.position();ticks++;
        var book=VoyageBook.get(p.serverLevel());
        cash=book.coins(p.getUUID());bought=book.charts(p.getUUID()).bought(0);
        check(cash==(bought?5:6),"map and purse out of sync");
        check(!SurveyMap.known(p,CAPITAL.getX(),CAPITAL.getZ())&&!SurveyMap.known(p,BIRCH.getX(),BIRCH.getZ()),"remote fog revealed");
        pin=SurveyMap.pin(p);
    }
    private void next(){stage++;age=0;}
    private static void press(Minecraft mc,int key){AtlasSmokeMap.key(mc,key);}
    private static void click(ChartScreen s,double x,double y){
        check(s.mouseClicked(x,y,0),"press failed");
        s.mouseReleased(x,y,0);
    }
    private static boolean marker(ChartScreen ui,BlockPos at,boolean action){
        var v=ui.view();
        int ox=(int)Math.floor(v.screenX(at.getX()+.5)),oy=(int)Math.floor(v.screenY(at.getZ()+.5));
        // A labelled crown on top of the player is offset by its leader.
        for(int r=0;r<=18;r++)for(int dx=-r;dx<=r;dx++)for(int dy=-r;dy<=r;dy++){
            if(Math.max(Math.abs(dx),Math.abs(dy))!=r)continue;
            int x=ox+dx,y=oy+dy;
            if(v.contains(x,y)&&at.equals(ui.destination(x,y))){
                if(action)click(ui,x+.1,y+.1);
                return true;
            }
        }
        return false;
    }
    private boolean talk(Minecraft mc){
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer w)||!w.identity().equals(Waystation.id(0,-1)))continue;
            if(w.distanceToSqr(mc.player)>8){
                walk.go(mc,w.getX(),w.getZ(),2.15);return false;
            }
            if(!walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())||!(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
            return mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction();
        }
        return false;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.hideGui=false;
        if(++age>360)throw new IllegalStateException("map step "+stage+" feet="+mc.player.position()+" ui="+mc.screen+
                " server pin="+pin+" cash="+cash+" chart="+ChartClient.pin()+" bought="+bought);
        if(age<6)return false;
        var s=mc.screen instanceof ChartScreen chart?chart:null;
        switch(stage){
            case 0->{
                if(age<30||!ChartClient.known(mc.player.getBlockX(),mc.player.getBlockZ()))break;
                if(shot.test(mc,SHOTS.get(0))){press(mc,GLFW_KEY_M);next();}
            }
            case 1->{
                if(s==null)break;
                check(s.view().scale()==1&&!s.source.known(CAPITAL.getX(),CAPITAL.getZ())&&
                        !s.source.canPin(BIRCH.getX(),BIRCH.getZ()),"unexpected initial permissions");
                if(shot.test(mc,SHOTS.get(1))){click(s,s.view().left()+25,s.view().top()-15);next();}
            }
            case 2->{
                if(s==null||s.crownCount()!=SEATS)break;
                check(s.crownLabelCount()==SEATS,"only "+s.crownLabelCount()+" capital labels visible");
                check(s.realmLabelCount()>=2,"missing realm names");
                check(s.waterVisible(),"no water layer in the overview");
                for(var p:ChartWater.ports)check(!s.source.known(p.x(),p.z())&&!s.source.canPin(p.x(),p.z()),"chart uncovered a port");
                check(!s.source.canPin(site(134).getX(),site(134).getZ()),"public outline exposed a private stop");
                for(var town:RoadCharts.capitals())check(marker(s,site(town.id()),false),"unclickable crown "+town.id());
                if(shot.test(mc,SHOTS.get(2))){
                    var v=s.view();
                    click(s,v.left()+112,v.top()-15);
                    check(!s.waterVisible()&&s.view().equals(v)&&s.source.pin()==null,"hide water");
                    click(s,v.left()+112,v.top()-15);
                    check(s.waterVisible()&&s.view().equals(v)&&s.source.pin()==null,"show water");
                    log("REGIONAL_WATER_OK realms="+s.realmLabelCount()+" lanes="+ChartWater.lanes.size()+
                            " rivers="+ChartWater.rivers.size()+" ports="+ChartWater.ports.size());
                    next();
                }
            }
            case 3->{
                if(s==null)break;
                var capitals=RoadCharts.capitals();
                if(crowns>0){
                    var prior=site(capitals.get(capitals.size()-crowns).id());
                    if(!prior.equals(pin)||!prior.equals(ChartClient.pin()))break;
                    var leg=s.source.trail();
                    int goal=capitals.get(capitals.size()-crowns).id();
                    check(leg!=null&&leg.goal()==goal,"no road directions to "+goal);
                    if(goal==115||goal==135)check(leg.next()==3&&!s.source.canPin(site(3).getX(),site(3).getZ()),
                            "expected road towards Reed Bay without revealing it");
                }
                if(crowns<capitals.size()){
                    var wanted=site(capitals.get(capitals.size()-1-crowns).id());
                    check(marker(s,wanted,true),"lost crown "+wanted);
                    crowns++;age=0;
                    break;
                }
                check(CAPITAL.equals(pin)&&crowns==SEATS,"wrong last capital");
                check(!ChartClient.known(CAPITAL.getX(),CAPITAL.getZ()),"pin revealed terrain");
                if(shot.test(mc,SHOTS.get(3))){press(mc,GLFW_KEY_HOME);next();}
            }
            case 4->{
                if(s==null)break;
                check(s.view().scale()==1,"home failed");
                press(mc,GLFW_KEY_M);next();
            }
            case 5->{if(mc.screen==null){press(mc,GLFW_KEY_Z);next();}}
            case 6->{
                if(ChartClient.miniMode()!=1)break;
                if(shot.test(mc,SHOTS.get(4))){walking=true;next();}
            }
            case 7->{if(talk(mc))next();}
            case 8->{
                if(!(mc.screen instanceof WaystationClient.Desk desk))break;
                check(!desk.offer.owned()&&desk.offer.cash()==6&&desk.offer.from()==0&&desk.ride()==null&&desk.map().active,"bad offer");
                if(shot.test(mc,SHOTS.get(5))){
                    var b=desk.map();int x=b.getX()+b.getWidth()/2,y=b.getY()+9;
                    check(desk.getChildAt(x,y).orElse(null)==b&&desk.mouseClicked(x,y,0),"purchase click missed");
                    desk.mouseReleased(x,y,0);
                    // Replay the old choice after the normal click. It must be a no-op.
                    Waystation.choose(desk.offer,false);next();
                }
            }
            case 9->{
                if(cash!=5||!bought||!ChartClient.roads().bought(0)||mc.screen!=null)break;
                if(shot.test(mc,SHOTS.get(6))){press(mc,GLFW_KEY_M);next();}
            }
            case 10->{
                if(s==null)break;
                check(s.source.canPin(BIRCH.getX(),BIRCH.getZ())&&!s.source.known(BIRCH.getX(),BIRCH.getZ()),"paper chart missing");
                var v=s.view();click(s,v.left()+115,v.top()-16);next();
            }
            case 11->{
                if(s==null||!marker(s,BIRCH,false))break;
                check(marker(s,CAPITAL,false),"next capital outside regional chart");
                if(shot.test(mc,SHOTS.get(7))){check(marker(s,BIRCH,true),"Birchpost missing");next();}
            }
            case 12->{
                if(!BIRCH.equals(pin)||!BIRCH.equals(ChartClient.pin()))break;
                check(s!=null&&s.source.trail()==null,"regional pin still points to a capital");
                press(mc,GLFW_KEY_M);next();
            }
            case 13->{if(mc.screen==null&&talk(mc))next();}
            case 14->{
                if(!(mc.screen instanceof WaystationClient.Desk desk))break;
                check(desk.offer.owned()&&!desk.map().active&&desk.offer.cash()==5,"duplicate purchase enabled");
                desk.onClose();next();
            }
            case 15->{return mc.screen==null&&age>10;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(BIRCH.equals(pin)&&cash==5&&bought&&ticks>40&&p.serverLevel().getGameTime()>first+35,"missing receipt");
        log("REGIONAL_MAP_OK capitals="+SEATS+" labels="+SEATS+" selected="+crowns+" silver=5 unvisited=true duplicate=false minimap=2 peak="+peak+" ticks="+ticks);
    }
}
