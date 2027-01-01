package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.PacketChart.Stop.*;
import static org.lwjgl.glfw.GLFW.*;

/** Watch the freshly generated passenger slip via M. No commands, chart
 * edits, forced discovery or interaction with the ship. */
final class AtlasSmokeWaterGuide implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_water_quay","regional_water_near",
            "regional_water_chart","regional_water_guide","regional_water_fog","regional_water_fold","regional_water_back");
    private final Vec3 start;
    private final UUID owner;
    private volatile UUID ship;
    private int step,age;
    private ChartView overview;
    private int countries,marginCards;
    AtlasSmokeWaterGuide(ServerPlayer p){
        start=p.position();owner=p.getUUID();
        check(p.blockPosition().equals(FirstStop.VINEYARD.feet())&&
                p.getPersistentData().getBoolean(FirstStop.VINEYARD.seen())&&SouthLanding.ready(p.serverLevel()),
                "wrong natural vineyard spawn");
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var book=VoyageBook.get(l);
        check(p.position().distanceToSqr(start)<.0001&&owner.equals(p.getUUID())&&p.onGround()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                book.coins(owner)==6&&!book.charts(owner).any()&&book.contract(owner)==null&&!book.locked()&&
                SurveyMap.pin(p)==null&&!SurveyMap.known(p,BAY.x,BAY.z)&&!SurveyMap.known(p,SPINDLE.x,SPINDLE.z)&&
                l.getDayTime()==l.getGameTime(),"map changed position, time, money or fog");
        var trip=LakeLaunch.savedSouth(l);
        if(ship==null&&(trip==null||l.getEntity(trip.ship())==null))return;
        check(trip!=null&&trip.atVineyard()&&trip.visitor()==null&&trip.tick()==0&&
                (ship==null||ship.equals(trip.ship()))&&l.getEntity(trip.ship()) instanceof Windship boat&&
                !boat.aboard(p)&&boat.mooring(),"map displaced the passenger boat");
        ship=trip.ship();
    }
    private void next(){step++;age=0;}
    private static void click(ChartScreen s,double x,double y){
        check(s.mouseClicked(x,y,0),"map ignored click");
        s.mouseReleased(x,y,0);
    }
    private static void inspect(ChartScreen s,PacketChart.Stop stop){
        var d=s.dock(stop);
        check(d!=null&&s.destination(d.x(),d.y())==null,"missing or clickable destination "+stop);
        click(s,d.x()+.5,d.y()+.5);
        var lines=s.timetable();
        check(lines.equals(PacketChart.tip(stop,s.source))&&lines.size()==(stop==VINEYARD?5:stop==WEST||stop==SPINDLE?4:2),
                "wrong timetable "+stop+" "+lines);
        for(var line:lines)check(!line.getString().contains(BAY.title().getString())&&
                !line.getString().contains(WEST.title().getString())&&!line.getString().contains(CAPE.title().getString())&&
                !line.getString().contains(WHITE.title().getString())&&
                !line.getString().contains(SPINDLE.title().getString())&&!line.getString().contains("crownatlas."),
                "untranslated or leaked terminal "+line);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(++age>420)throw new IllegalStateException("water chart step "+step+" ui="+mc.screen+" ship="+ship);
        if(age<9)return false;
        var s=mc.screen instanceof ChartScreen c?c:null;
        if(step>0&&step<6){
            if(s==null||s.view()==null)return false;
            check(s.source.pin()==null&&!s.source.roads().any()&&!s.source.canPin(BAY.x,BAY.z)&&
                    !s.source.canPin(SPINDLE.x,SPINDLE.z),"public pier became a destination");
        }
        switch(step){
            case 0->{
                if(age<36||ship==null||!ChartClient.known(VINEYARD.x,VINEYARD.z))break;
                if(shot.test(mc,SHOTS.get(step))){AtlasSmokeMap.key(mc,GLFW_KEY_M);next();}
            }
            case 1->{
                if(s.dock(VINEYARD)==null)break;
                check(s.view().scale()==1&&!s.waterVisible()&&s.packetLegCount()==0&&
                        VINEYARD.present(mc.level)&&s.dock(BAY)==null&&s.dock(SPINDLE)==null,"unseen local pier");
                if(shot.test(mc,SHOTS.get(step))){
                    log("WATER_LOCAL scale=1 physical=true docks=1 ship="+ship);
                    AtlasSmokeMap.key(mc,GLFW_KEY_END);next();
                }
            }
            case 2->{
                if(s.crownCount()!=11||!s.waterVisible()||s.packetLegCount()!=5)break;
                check(s.crownLabelCount()==11&&s.realmLabelCount()==11,
                        "lost royal captions "+s.crownLabelCount()+"/"+s.realmLabelCount()+" "+s.view());
                for(var stop:PacketChart.stops)check(s.dock(stop)!=null&&stop.named(s.source)==(stop==VINEYARD),"pier "+stop);
                if(shot.test(mc,SHOTS.get(step))){
                    overview=s.view();countries=s.realmLabelCount();
                    log("WATER_ATLAS legs=5 docks=7 crowns=11 countries="+countries+" scale="+overview.scale());
                    inspect(s,VINEYARD);next();
                }
            }
            case 3->{
                check(s.timetable().size()==5,"transfer card lost");
                if(shot.test(mc,SHOTS.get(step))){
                    if(s.marginCard())marginCards++;
                    log("WATER_TRANSFER name=true exits=2 unknown=2 minutes=4,14");
                    inspect(s,BAY);next();
                }
            }
            case 4->{
                check(s.timetable().size()==2,"bay card lost");
                if(shot.test(mc,SHOTS.get(step))){
                    if(s.marginCard())marginCards++;
                    if(overview.width()>=420&&overview.height()>=216&&
                            overview.width()-2.*SurveySheet.HALF_X/overview.scale()>=176)
                        check(marginCards==2,"water cards cover the overview "+overview);
                    inspect(s,SPINDLE);
                    inspect(s,WEST);
                    inspect(s,CAPE);
                    inspect(s,WHITE);
                    inspect(s,LAKE);
                    log("WATER_FOG terminals=6 pinned=false names=false");
                    click(s,overview.left()+112,overview.top()-15);next();
                }
            }
            case 5->{
                check(s.view().equals(overview)&&!s.waterVisible()&&s.packetLegCount()==0&&s.timetable().isEmpty(),
                        "hidden water still active");
                check(!s.marginCard()&&s.crownLabelCount()==11&&s.realmLabelCount()==11,"fold lost realm labels");
                for(var stop:PacketChart.stops)check(s.dock(stop)==null,"invisible hit target "+stop);
                if(shot.test(mc,SHOTS.get(step))){
                    log("WATER_CAPTIONS folded="+s.realmLabelCount()+" cards="+marginCards+
                            " width="+overview.width()+" height="+overview.height());
                    click(s,overview.left()+112,overview.top()-15);next();
                }
            }
            case 6->{
                if(s==null||s.packetLegCount()!=5)break;
                check(s.waterVisible()&&overview.equals(s.view())&&s.crownLabelCount()==11&&
                        s.realmLabelCount()==countries&&s.dock(VINEYARD)!=null,"failed to restore water layer");
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next();
            }
            case 7->{
                if(mc.screen==null&&shot.test(mc,SHOTS.get(6))){next();return true;}
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        sample(p);
        check(step==8&&ship!=null&&SurveyMap.known(p,VINEYARD.x,VINEYARD.z),"missing return to landing");
        log("REGIONAL_WATER_GUIDE_OK m=2 toggles=2 cash=6 fog=true pinned=false moved=false ship="+ship+" feet="+p.position());
    }
}
