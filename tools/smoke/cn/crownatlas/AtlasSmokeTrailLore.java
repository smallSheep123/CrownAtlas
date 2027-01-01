package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Two actual exit roads, a real map pin and the very same fog cells before
 * and after. No clock, chart, movement, food, money or equipment fixtures. */
final class AtlasSmokeTrailLore implements AtlasSmokeRegional {
    private enum Step {START,NORTH,STUDY_ONE,FIRST,MAP_ONE,REPEAT,ROAD,SOUTH,BEFORE,STUDY_TWO,
                       LEARN,AFTER,BOOK,SAVE,REOPEN,DONE}
    private static final List<String> PHOTOS=List.of("north","first","route","valley","south","before",
            "learn","after","book","again").stream().map(n->"regional_lore_"+n).toList();
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .filter(n->n.z()<-112&&n.z()>-652).toList();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final String scratch;
    private final Path save;
    private final long seed;
    private final UUID owner;
    private final long initial;
    private volatile Step step=Step.START;
    private volatile BlockPos pin;
    private volatile boolean signed,repeated,normal,wider;
    private volatile int count;
    private volatile int x,z;
    private int held,again,age,node,shots;
    private double walked;
    private Vec3 previous,vantage;
    private TrailLore.Bearing first;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeTrailLore(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        previous=p.position();owner=p.getUUID();initial=p.serverLevel().getDayTime();
        var chart=SurveyMap.get(p);
        check(!chart.locked()&&chart.pin()==null&&TrailLore.EMPTY.equals(chart.lore())&&
                previous.distanceToSqr(.5,84,64.5)<1,"not a fresh ordinary chart");
        log("LORE_START world="+scratch+" day="+initial+" gates=0");
    }
    @Override public List<String> frames(){return PHOTOS;}
    private static boolean green(TrailLore.Bearing b){
        return b.town()==0&&b.to()==1&&b.dir()==Routes.N&&Math.abs(b.x())<=1&&Math.abs(b.z()+112)<=1;
    }
    private static boolean birch(TrailLore.Bearing b){
        return b.town()==1&&b.to()==0&&b.dir()==Routes.S&&Math.abs(b.x()+88)<=1&&Math.abs(b.z()+655)<=1;
    }
    CompoundTag receipt(SurveyMap map){
        var book=map.lore();
        check(!map.locked()&&book!=null&&book.trained()&&book.range()==104&&pin!=null&&pin.equals(map.pin())&&
                green(book.bearings().get(0))&&first.equals(book.bearings().get(0))&&birch(book.bearings().get(1))&&
                map.sheet.known(x-96,z)&&!map.sheet.known(x-112,z)&&!map.sheet.known(746,42),"bad travel notes");
        var record=book.write();record.putLong("pin",pin.asLong());return record;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var ledger=VoyageBook.get(l);var chart=SurveyMap.get(p);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isInWater()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                !p.isPassenger()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&
                !ledger.locked()&&ledger.coins(owner)==6&&!ledger.charts(owner).any()&&!chart.locked()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                chart.lore()!=null&&!chart.sheet.known(746,42),"unexpected travel aid or lost chart");
        double stride=previous.subtract(p.position()).horizontalDistance();
        check(stride<3,"jump in road travel "+stride);walked+=stride;previous=p.position();
        if(pin!=null&&pin.equals(chart.pin()))signed=true;
        if(signed)check(pin.equals(chart.pin()),"lost the first gate's pin");
        var lore=chart.lore();int n=lore.bearings().size();
        boolean studying=p.isShiftKeyDown()&&TrailLore.clear(p);
        held=studying?held+1:0;
        if(n!=count){
            check(n==count+1&&held>=40&&studying&&lore.range()==(n==1?80:104),"unearned bearing "+n+" ticks="+held);
            var b=lore.bearings().get(n-1);
            check(n==1?step==Step.STUDY_ONE&&green(b):step==Step.STUDY_TWO&&birch(b)&&repeated&&normal,
                    "wrong town or premature credit "+b+" in "+step);
            if(n==1)first=b;
            log("LORE_STUDY town="+b.town()+" exit="+b.dir()+" to="+b.to()+" held="+held+" radius="+lore.range());
            count=n;
        }
        if(step==Step.REPEAT&&!repeated){
            again=studying?again+1:0;
            if(again>=52){
                check(n==1&&signed&&first.equals(lore.bearings().get(0))&&lore.range()==80,"repeated study paid");
                log("LORE_REPEAT held="+again+" gates=1 radius=80 pin="+pin.asLong());repeated=true;
            }
        }
        if(step==Step.SOUTH&&!normal&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.01&&
                RoadGuide.facing(p.getYRot())==Routes.S&&TrailLore.clear(p)){
            x=p.getBlockX()&~3;z=p.getBlockZ()&~3;
            if(!chart.sheet.known(x-72,z)||SurveyWalk.actorRadius(p)!=64)return;
            check(n==1&&Math.abs(x+88)<=4&&Math.abs(z+656)<=4&&
                    !chart.sheet.known(x-96,z)&&!chart.sheet.known(x-112,z),"not a fresh western margin");
            vantage=p.position();
            log("LORE_FOG x="+x+" z="+z+" radius=80 west72=true west96=false west112=false actors=64");
            normal=true;
        }
        if(normal){
            check(vantage.distanceToSqr(p.position())<.04&&!chart.sheet.known(x-112,z),"shifted the comparison point");
            if(n==1)check(!chart.sheet.known(x-96,z),"fog lifted before learning");
            if(n==2&&!wider&&chart.sheet.known(x-96,z)){
                check(SurveyWalk.actorRadius(p)==64&&chart.sheet.known(x-72,z),"actor sight or chart changed");
                log("LORE_FOG x="+x+" z="+z+" radius=104 west72=true west96=true west112=false actors=64");
                wider=true;
            }
        }
    }
    private void next(Step s){age=0;step=s;}
    private boolean go(Minecraft mc,double x,double z,boolean run){
        boolean here=walk.go(mc,x,z,run?.52:.28);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return here&&mc.player.onGround();
    }
    private boolean gate(Minecraft mc,boolean north){
        var p=mc.player;
        return walk.face(mc,p.getX(),p.getEyeY()+.6,p.getZ()+(north?-14:14))&&p.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!shot.test(mc,PHOTOS.get(shots)))return false;
        shots++;return true;
    }
    private static BlockPos target(ChartScreen u){
        var v=u.view();
        for(int x:new int[]{24,-24,32,-32})for(int z:new int[]{-96,-128}){
            double sx=v.screenX(x+.5),sy=v.screenY(z+.5);
            if(v.contains(sx,sy)&&u.source.known(x,z)&&u.destination(sx,sy)==null)return new BlockPos(x,0,z);
        }
        return null;
    }
    private void page(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean one=step==Step.MAP_ONE,before=step==Step.BEFORE,wide=!one&&!before;
        int expected=wide?2:1;
        var client=ChartClient.lore();
        if(client==null||client.bearings().size()!=expected||ChartClient.range()!=(wide?104:80))return;
        if(!one&&(!ChartClient.known(x-72,z)||ChartClient.known(x-96,z)!=wide||ChartClient.known(x-112,z)))return;
        if(!one&&!before&&!ChartClient.known(pin.getX(),pin.getZ()))return;
        if(mc.screen==null&&age>=4){AtlasSmokeMap.key(mc,GLFW_KEY_M);return;}
        if(!(mc.screen instanceof ChartScreen u)||u.view()==null||age<14)return;
        var v=u.view();
        check(v.scale()==1&&client.equals(u.source.lore())&&!u.source.known(746,42),"unexpected chart or distant fog");
        if(one&&pin==null){
            var mark=target(u);
            if(mark!=null){pin=mark;AtlasSmokeMap.click(u,mark,0);}
            return;
        }
        if(!signed||!pin.equals(u.source.pin()))return;
        if(!one)check(v.contains(v.screenX(x-96+.5),v.screenY(z+.5))&&
                Math.hypot(v.centerX()-vantage.x,v.centerZ()-vantage.z)<.2,"probe not on paper");
        boolean detail=one||step==Step.BOOK||step==Step.REOPEN;
        if(detail&&u.bearings().isEmpty()){
            int l=v.left()+18,t=u.loreY()+8;
            check(t<u.height&&u.mouseClicked(l,t,0),"binding not clickable");u.mouseReleased(l,t,0);
            age=7;return;
        }
        if(detail){
            check(client.lines().equals(u.bearings())&&u.bearings().size()==4&&u.loreY()<u.height&&
                    green(client.bearings().get(0))&&(one||birch(client.bearings().get(1))),"wrong gate history");
        }else check(u.bearings().isEmpty(),"unprompted foldout");
        if(!photo(mc,shot))return;
        if(step==Step.AFTER){next(Step.BOOK);return;}
        AtlasSmokeMap.key(mc,GLFW_KEY_M);
        if(one)next(Step.REPEAT);
        else if(before)next(Step.STUDY_TWO);
        else if(step==Step.REOPEN)next(Step.DONE);
        else {
            reload=AtlasSmokeFreeMarchSave.wayfinding(mc,save,scratch,seed,this);
            next(Step.SAVE);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.REOPEN);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);mc.options.keyShift.setDown(false);
        if(++age>(step==Step.ROAD?5200:step==Step.START?1600:600))
            throw new IllegalStateException("wayfinding "+step+" at "+mc.player.position()+" node="+node+" count="+count+
                    " chart="+ChartClient.lore()+" radius="+ChartClient.range()+" normal="+normal+" wider="+wider);
        switch(step){
            case START->{if(go(mc,.5,-111.5,mc.player.getZ()>-106))next(Step.NORTH);}
            case NORTH->{if(gate(mc,true)&&age>=16&&ChartClient.known(0,-112)&&photo(mc,shot))next(Step.STUDY_ONE);}
            case STUDY_ONE,STUDY_TWO->{
                boolean north=step==Step.STUDY_ONE;
                if(gate(mc,north)&&age>4)mc.options.keyShift.setDown(true);
                if(count==(north?1:2))next(north?Step.FIRST:Step.LEARN);
            }
            case FIRST,LEARN->{
                if(age>=9&&photo(mc,shot)){
                    next(step==Step.FIRST?Step.MAP_ONE:Step.AFTER);
                }
            }
            case MAP_ONE,BEFORE,AFTER,BOOK,REOPEN->page(mc,shot);
            case REPEAT->{
                if(gate(mc,true)&&age>5)mc.options.keyShift.setDown(true);
                if(repeated)next(Step.ROAD);
            }
            case ROAD->{
                if(node==8&&shots==3){photo(mc,shot);break;}
                if(age%360==0)log("LORE_ROAD node="+node+" feet="+mc.player.position());
                if(node<ROAD.size()){
                    var q=ROAD.get(node);
                    if(go(mc,q.x()+.5,q.z()+.5,true))node++;
                }else if(go(mc,-87.5,-654.5,mc.player.getZ()>-649))next(Step.SOUTH);
            }
            case SOUTH->{if(gate(mc,false)&&age>=22&&normal&&photo(mc,shot))next(Step.BEFORE);}
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        receipt(SurveyMap.get(p));
        long elapsed=p.serverLevel().getDayTime()-initial;
        check(step==Step.DONE&&shots==PHOTOS.size()&&reload.done()&&count==2&&signed&&repeated&&normal&&wider&&
                walked>750&&elapsed>2200&&owner.equals(p.getUUID())&&VoyageBook.get(p.serverLevel()).coins(owner)==6,
                "incomplete gate study "+step+" walked="+walked+" elapsed="+elapsed);
        log("REGIONAL_TRAIL_LORE_OK world="+scratch+" pin="+pin.asLong()+" walked="+walked+
                " elapsed="+elapsed+" radius=104 actors=64 silver=6 gates=2");
    }
}
