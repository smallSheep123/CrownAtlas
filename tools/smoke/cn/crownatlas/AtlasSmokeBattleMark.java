package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeMap.click;
import static cn.crownatlas.AtlasSmokeMap.key;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Native map gestures and a civilian round trip. No turns of the world
 * clock, chart edits outside the screen, or visits to the army standards. */
final class AtlasSmokeBattleMark implements AtlasSmokeRegional {
    private static final Vec3 WATCH=SandField.watch(),FIELD=SandField.center(),START=new Vec3(11721.5,71,8124.5);
    private static final String PREFIX="regional_battle_mark_";
    private static final List<String> SHOTS=List.of("road","flags","paper","steel","clash","away","ink")
            .stream().map(n->PREFIX+n).toList();
    private enum Step { START, ROAD, SOUTH, EAST, FLAGS, PAPER, STEEL, CLASH, WEST, NORTH, AWAY, INK, DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private Vec3 last;
    private double walked;
    private volatile Step step=Step.START;
    private volatile BlockPos pin;
    private volatile long tick,formed,impact,opening;
    private volatile boolean pinned,detached;
    private UUID batch;
    private int frame,age,drags,reads,panels;
    private boolean writing;
    private long seen=-1;
    private BattleSight.Report before;

    AtlasSmokeBattleMark(ServerPlayer p){
        owner=p.getUUID();last=p.position();
        check(last.distanceToSqr(START)<1&&SurveyMap.pin(p)==null&&!SurveyMap.known(p,11765,8209),
                "not a fresh Sandford arrival");
    }
    @Override public List<String> frames(){return SHOTS;}

    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var f=SandFront.get(l);
        long now=l.getGameTime();
        double stride=p.position().subtract(last).horizontalDistance();
        check(p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                !p.isPassenger()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.3&&!b.locked()&&b.coins(owner)==6&&
                b.contract(owner)==null&&b.escorts.live(owner)==null&&!f.locked()&&f.allegiance(owner)==0&&
                now==l.getDayTime()&&(tick==0||now==tick+1),"civilian or clock changed "+tick+" -> "+now+" "+last);
        tick=now;last=p.position();walked+=stride;
        var map=SurveyMap.get(p);
        check(!map.locked()&&map.intel()==null,"consulted a remote report");
        if(pin!=null&&pin.equals(map.pin()))pinned=true;
        check(!pinned||pin.equals(map.pin()),"personal pin overwritten");
        if(f.phase()==Phase.PEACE){
            check(batch==null&&!f.scene.active(),"battle reset");
            return;
        }
        if(batch==null){
            check(now==f.opened()&&f.phase()==Phase.STANDOFF&&pinned,"missed the call");
            batch=f.batch();opening=now;
            log("MARK_ENCOUNTER batch="+batch+" opened="+opening);
        }
        check(batch.equals(f.batch())&&f.count()==24&&!f.relief(),"not the initial field");
        if(f.phase()==Phase.STANDOFF&&formed==0&&f.scene.active()&&p.position().distanceToSqr(WATCH)<1){
            for(int i=0;i<24;i++){
                var a=f.scene.fighter(i);
                if(a==null||!a.isAlive()||a.sandIndex()!=i||a.gateSide()!=SandFront.side(i)+2||
                        a.position().distanceToSqr(SandField.post(i))>1.5)return;
            }
            formed=now;
            log("MARK_READY bodies=24 tick="+now);
        }
        if(f.phase()==Phase.WAR&&impact==0&&f.scene.active()){
            check(formed>0&&f.tick()==opening+SandFront.MUSTER,"missing deployment");
            int volley=0;boolean hit=false;
            for(int i=0;i<24;i++){
                if(f.spent(i)>0)volley|=SandFront.side(i);
                if(f.hp(i)<20)hit=true;
            }
            if(volley==3&&hit){impact=now;log("MARK_HIT sides=2 tick="+now);}
        }
        detached=impact>0&&!f.scene.active()&&last.distanceToSqr(START)<1;
    }
    private void next(Step to){age=0;step=to;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot){
        writing=!shot.test(mc,SHOTS.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private void paperAtHome(Minecraft mc,ChartScreen screen,BiPredicate<Minecraft,String> shot){
        boolean back=step==Step.INK;
        check(screen.battle()==null&&screen.source.battle()==null&&screen.battleTip().isEmpty()&&
                screen.source.intel()==null&&screen.noteX()<0&&ChartClient.known(11765,8209)==back,
                "stale mark, rumor or unexpected fog");
        if(pin==null){
            for(int dx:new int[]{-18,-23,17,24})for(int dz:new int[]{13,18,-14}){
                var at=new BlockPos(11721+dx,0,8124+dz);
                var v=screen.view();
                double x=v.screenX(at.getX()+.5),y=v.screenY(at.getZ()+.5);
                if(!v.contains(x,y)||screen.destination(x,y)!=null||!screen.source.known(at.getX(),at.getZ()))continue;
                pin=at;click(screen,pin,0);return;
            }
            return;
        }
        if(!pinned||!pin.equals(screen.source.pin())||!photo(mc,shot))return;
        log("MARK_PAPER visit="+(back?"BACK":"OUT")+" pin="+pin.asLong()+" known="+back+" intel=false icon=false");
        key(mc,GLFW_KEY_M);next(back?Step.DONE:Step.SOUTH);
    }
    /** Cross-check against actual, loaded, visible client entities. Allow a
     * tick for a casualty to leave the map before taking a frame. */
    private boolean visible(Minecraft mc,BattleSight.Report r){
        var p=mc.player;
        long now=mc.level.getGameTime();
        if(r.site()!=BattleSight.SAND||r.tick()<seen||r.tick()>now||now-r.tick()>BattleSight.PERIOD)return false;
        int a=0,b=0;
        for(var f:mc.level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(64))){
            if(!f.isAlive()||f.retreating()||f.isInvisibleTo(p)||!p.hasLineOfSight(f)||
                    f.distanceToSqr(p)>64*64||!ChartClient.known(f.getBlockX(),f.getBlockZ()))continue;
            if(f.gateSide()==3)a++;else if(f.gateSide()==4)b++;
        }
        return r.left()>0&&r.right()>0&&a>=r.left()&&b>=r.right()&&a-r.left()<=1&&b-r.right()<=1&&a<=12&&b<=12;
    }
    /** Drag the sheet under the actual cursor. No renderer call or synthetic
     * tooltip. Releasing a dragged sheet must not drop a second waypoint. */
    private boolean read(Minecraft mc,ChartScreen screen,BattleInk.Mark mark){
        var w=mc.getWindow();
        int mx=(int)(mc.mouseHandler.xpos()*w.getGuiScaledWidth()/w.getScreenWidth());
        int my=(int)(mc.mouseHandler.ypos()*w.getGuiScaledHeight()/w.getScreenHeight());
        if(!mark.over(mx,my)){
            if(age%8!=0||!screen.view().contains(mx,my))return false;
            int dx=mx-mark.x(),dy=my-mark.y();
            check(screen.mouseClicked(mark.x(),mark.y(),0)&&screen.mouseDragged(mx,my,0,dx,dy)&&
                    screen.mouseReleased(mx,my,0),"paper did not follow cursor");
            drags++;
            return false;
        }
        var tip=screen.battleTip();
        return tip.size()==4&&tip.equals(mark.tip())&&screen.source.intel()==null&&pin.equals(screen.source.pin());
    }
    private void observe(Minecraft mc,ChartScreen screen,BiPredicate<Minecraft,String> shot){
        boolean map=screen!=null,hit=step==Step.STEEL||step==Step.CLASH;
        if(!writing){
            var mark=map?screen.battle():ChartClient.miniBattle();
            if(mark==null||mark.report().fighting()!=hit||!visible(mc,mark.report()))return;
            var r=mark.report();
            if(map&&!read(mc,screen,mark))return;
            if(map){
                check(before!=null&&before.fighting()==hit&&before.site()==r.site()&&r.tick()>before.tick(),
                        "wrong field or stale battlefield");
                reads++;
            }else{
                check(ChartClient.miniMode()==0&&pin.equals(ChartClient.pin()),"lost local map");
                before=r;
            }
            seen=r.tick();
            panels++;
            log("MARK_SEEN layer="+(map?"M":"HUD")+" crossed="+hit+" left="+r.left()+" right="+r.right()+
                    " tick="+seen+" day="+r.day()+" time="+r.time()+" lines="+(map?4:0));
        }
        if(!photo(mc,shot))return;
        key(mc,GLFW_KEY_M);
        next(map?(hit?Step.WEST:Step.STEEL):(hit?Step.CLASH:Step.PAPER));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%180==0)log("MARK_WAIT step="+step+" age="+age+" tick="+tick+" formed="+formed+" damage="+impact+
                " at="+mc.player.position()+" screen="+mc.screen+" mini="+ChartClient.miniBattle()+
                (mc.screen instanceof ChartScreen u?" mark="+u.battle()+" lines="+u.battleTip().size():""));
        check(age<1800,"battle marker stalled "+step+" at "+mc.player.position());
        if(mc.screen instanceof ChartScreen u){
            if(age<10||u.view()==null)return false;
            if(step==Step.ROAD||step==Step.INK)paperAtHome(mc,u,shot);
            else if(step==Step.PAPER||step==Step.CLASH)observe(mc,u,shot);
            return false;
        }
        if(mc.screen!=null)return false;
        switch(step){
            case START->{
                if(age>=14&&ChartClient.range()>0&&mc.player.onGround()){
                    check(ChartClient.miniBattle()==null,"mark before arrival");
                    key(mc,GLFW_KEY_M);next(Step.ROAD);
                }
            }
            case SOUTH->{if(go(mc,START.x,WATCH.z))next(Step.EAST);}
            case EAST->{if(go(mc,WATCH.x,WATCH.z))next(Step.FLAGS);}
            case FLAGS,STEEL->{
                boolean oriented=walk.face(mc,FIELD.x,FIELD.y+1.4,FIELD.z);
                if(writing||oriented&&age>=15&&(step==Step.FLAGS?formed>0&&tick>=formed+10:impact>0))
                    observe(mc,null,shot);
            }
            case WEST->{if(go(mc,START.x,WATCH.z))next(Step.NORTH);}
            case NORTH->{if(go(mc,START.x,START.z))next(Step.AWAY);}
            case AWAY->{
                if(age<14||!detached||!walk.face(mc,FIELD.x,FIELD.y+2,FIELD.z))return false;
                check(ChartClient.miniBattle()==null&&pin.equals(ChartClient.pin())&&
                        mc.level.getEntitiesOfClass(RoadFighter.class,mc.player.getBoundingBox().inflate(128),
                                a->a.gateSide()>=3&&a.isAlive()).isEmpty(),"remote mini mark or lingering army");
                if(photo(mc,shot)){
                    log("MARK_AWAY clear=true entities=false pin="+pin.asLong());
                    key(mc,GLFW_KEY_M);next(Step.INK);
                }
            }
            case DONE->{return age>=10;}
            default->{}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&pinned&&pin.equals(SurveyMap.pin(p))&&detached&&p.position().distanceToSqr(START)<1&&
                frame==SHOTS.size()&&before!=null&&before.fighting()&&panels==4&&reads==2&&drags>=2&&
                opening>0&&formed>opening&&impact>formed&&walked>200&&walked<237,"invalid battle chart round trip");
        log("REGIONAL_BATTLE_MARK_OK batch="+batch+" pin="+pin.asLong()+" drags="+drags+
                " walked="+walked+" maps=2 hud=2 sight=true intel=false silver=6 hp=20 natural=true");
    }
}
