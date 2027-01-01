package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeMap.key;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** The original toll-road walk with no clock fixture. First walk back beyond
 * sight while every guard is still stationed, then return to see the first
 * blows. Both chart readings use the normal M key and a real paper drag. */
final class AtlasSmokeReedMark implements AtlasSmokeRegional {
    private enum Step {STREET,CENTRE,ROAD,NEAR,FLAGS,PAPER,OUT,BLIND,FOG,BACK,RETURN,STEEL,CLASH,LEAVE,AWAY,INK,DONE}
    private static final List<String> SHOTS=List.of("flags","paper","blind","fog","steel","clash","away","ink")
            .stream().map(s->"regional_reed_mark_"+s).toList();
    private static final int[] SLOTS={0,1,3,5};
    private final Vec3 arch=Vec3.atBottomCenterOf(ReedGate.center().north(5));
    private final CoachMotion.Line east=CoachMotion.route(3,158);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final UUID[] bodies=new UUID[6];
    private UUID batch;
    private Vec3 last;
    private double walked;
    private long opened;
    private volatile long tick,impact;
    private volatile boolean stationed,detached;
    private volatile Step step=Step.STREET;
    private int age,metres,frame,drags;
    private long previous=-1;
    private boolean writing;

    AtlasSmokeReedMark(ServerPlayer p){
        last=p.position();owner=p.getUUID();
        check(FirstStop.REED.feet().equals(p.blockPosition())&&RoadCamp.single(p.serverLevel())&&
                ReedFront.get(p.serverLevel()).phase()==Phase.PEACE&&!SurveyMap.known(p,1109,75)&&east!=null,
                "fresh Reed Bay arrival required");
    }
    @Override public List<String> frames(){return SHOTS;}

    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var f=ReedFront.get(l);
        var map=SurveyMap.get(p);
        long now=l.getGameTime();
        double stride=p.position().subtract(last).horizontalDistance();
        check(p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                !p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.3&&!b.locked()&&b.coins(owner)==6&&
                b.contract(owner)==null&&b.escorts.live(owner)==null&&b.mounts.owned(owner)==null&&
                !f.locked()&&f.allegiance(owner)==0&&f.service(owner,1).rank()==ReedService.Rank.CIVILIAN&&
                !f.field()&&!f.bows()&&f.supplied()==0&&!map.locked()&&map.intel()==null&&map.pin()==null&&
                now==l.getDayTime()&&(tick==0||now==tick+1),"changed civilian, map or clock "+now+" at "+last);
        tick=now;walked+=stride;last=p.position();
        if(f.phase()==Phase.PEACE){check(batch==null,"lost first encounter");return;}
        if(batch==null){
            check(f.phase()==Phase.STANDOFF&&f.remaining(now)==ReedFront.MUSTER&&f.owner()==1&&
                    ReedGate.intact(l)&&last.distanceToSqr(arch)<100*100,"skipped gate encounter");
            batch=f.batch();opened=now;
            for(int i:SLOTS)bodies[i]=RoadFighter.id(l,batch,i);
            log("REED_MARK_OPEN batch="+batch+" tick="+opened);
        }
        check(batch.equals(f.batch()),"changed gate battle");
        boolean active=ReedGate.active(l);
        if(active){
            boolean struck=false;
            for(int i:SLOTS){
                if(f.hp(i)==0)continue;
                var actor=l.getEntity(bodies[i]);
                check(actor instanceof RoadFighter a&&a.isAlive()&&batch.equals(a.run())&&a.slot()==i&&
                        a.gateSide()==ReedFront.side(i)&&a.getHealth()==f.hp(i)&&!a.gateHostile(p),"gate unit "+i);
                if(f.hp(i)<20)struck=true;
            }
            if(impact==0&&struck){
                check(f.phase()==Phase.WAR&&now>=opened+ReedFront.MUSTER&&ReedGate.inside(last),"missed live damage");
                impact=now;log("REED_MARK_HIT batch="+batch+" tick="+now);
            }
        }
        stationed=active&&f.phase()==Phase.STANDOFF&&f.red()==2&&f.bay()==2;
        detached=impact>0&&last.distanceToSqr(arch)>110*110&&!active;
        if(detached)for(int i:SLOTS)check(l.getEntity(bodies[i])==null,"lingering gate slot "+i);
    }
    private void move(Step to){step=to;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc){
        var at=east.at(3,metres);
        return go(mc,at.x(),at.z());
    }
    private boolean capture(Minecraft mc,BiPredicate<Minecraft,String> shot){
        writing=!shot.test(mc,SHOTS.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    // Recount the client bodies independently of BattleSight and of the
    // server's saved strength. Never accept a rumour or an unseen back rank.
    private boolean visible(Minecraft mc,BattleSight.Report r,boolean fighting){
        var p=mc.player;var site=r.site();
        long now=mc.level.getGameTime();
        int radius=Math.min(64,ChartClient.range());
        check(site.x()==1109&&site.z()==75&&site.first().banner()==1&&site.second().banner()==2&&
                site.first().realm()==RealmAtlas.RED&&site.second().realm()==RealmAtlas.BAY,"wrong gate colours");
        if(r.tick()<=previous||r.tick()>now||now-r.tick()>=BattleSight.PERIOD||r.fighting()!=fighting||
                !ChartClient.known(1109,75)||!ReedGate.inside(p.position()))return false;
        int red=0,bay=0;
        for(var a:mc.level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(radius))){
            if(!a.isAlive()||a.retreating()||a.isInvisibleTo(p)||!p.hasLineOfSight(a)||
                    a.distanceToSqr(p)>radius*radius||!ChartClient.known(a.getBlockX(),a.getBlockZ())||
                    !ReedGate.inside(a.position())||a.gateSide()!=ReedFront.side(a.slot()))continue;
            check(a.getUUID().equals(bodies[a.slot()])&&!a.visibleEnemy(),"wrong gate body or hostile civilian");
            if(a.gateSide()==1)red++;else if(a.gateSide()==2)bay++;
        }
        return red==r.left()&&bay==r.right()&&red>0&&bay>0&&red<=2&&bay<=2&&(fighting||red+bay==4);
    }
    private boolean hover(Minecraft mc,ChartScreen paper,BattleInk.Mark mark){
        var w=mc.getWindow();
        int x=(int)(mc.mouseHandler.xpos()*w.getGuiScaledWidth()/w.getScreenWidth());
        int y=(int)(mc.mouseHandler.ypos()*w.getGuiScaledHeight()/w.getScreenHeight());
        if(!mark.over(x,y)){
            if(age%6!=0||!paper.view().contains(x,y))return false;
            check(paper.mouseClicked(mark.x(),mark.y(),0)&&paper.mouseDragged(x,y,0,x-mark.x(),y-mark.y())&&
                    paper.mouseReleased(x,y,0),"gate paper drag failed");
            drags++;return false;
        }
        return paper.battleTip().size()==4&&paper.battleTip().equals(mark.tip());
    }
    private void read(Minecraft mc,ChartScreen paper,BiPredicate<Minecraft,String> shot){
        boolean map=paper!=null,clash=step==Step.STEEL||step==Step.CLASH;
        if(!writing){
            var mark=map?paper.battle():ChartClient.miniBattle();
            if(mark==null||!visible(mc,mark.report(),clash)||map&&!hover(mc,paper,mark))return;
            var r=mark.report();
            check(clash?impact>0:stationed,"no live gate encounter");
            previous=r.tick();
            log("REED_MARK_SEEN layer="+(map?"M":"HUD")+" crossed="+clash+" red="+r.left()+
                    " bay="+r.right()+" tick="+previous+" lines="+(map?4:0));
        }
        if(!capture(mc,shot))return;
        key(mc,GLFW_KEY_M);
        if(map){metres=160;move(clash?Step.LEAVE:Step.OUT);}
        else move(clash?Step.CLASH:Step.PAPER);
    }
    private void distant(Minecraft mc,ChartScreen paper,BiPredicate<Minecraft,String> shot){
        boolean map=paper!=null,far=step==Step.AWAY||step==Step.INK;
        int distance=(int)mc.player.position().subtract(arch).horizontalDistance();
        if(far?!detached:!stationed)return;
        check((far?distance>110:distance>64&&distance<90)&&ChartClient.known(1109,75),"lost visited gate");
        if(map){
            var v=paper.view();
            if(!v.contains(v.screenX(arch.x),v.screenY(arch.z))){
                paper.mouseScrolled(v.left()+v.width()/2.,v.top()+v.height()/2.,-1);
                return;
            }
            check(v.scale()<=4&&paper.battle()==null&&paper.source.battle()==null&&paper.battleTip().isEmpty(),
                    "remote strength still available");
        }else check(!mc.options.hideGui&&!mc.options.renderDebug&&ChartClient.miniMode()==0&&
                ChartClient.range()>0&&ChartClient.miniBattle()==null,"hidden HUD or remote mini marker");
        if(!capture(mc,shot))return;
        log("REED_MARK_CLEAR layer="+(map?"M":"HUD")+" metres="+distance+" stationed="+!far+" tick="+tick);
        key(mc,GLFW_KEY_M);
        move(map?(far?Step.DONE:Step.BACK):(far?Step.INK:Step.FOG));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%480==0)log("REED_MARK_WAIT step="+step+" tick="+tick+" at="+mc.player.position()+
                " mini="+ChartClient.miniBattle()+" impact="+impact+" stationed="+stationed);
        int limit=switch(step){
            case ROAD->2600; // 310 m from the square across the station and uphill.
            case STEEL->ReedFront.MUSTER+ReedFront.BATTLE;
            default->1500;
        };
        check(age<limit,"gate chart timeout "+step);
        if(mc.screen instanceof ChartScreen paper){
            if(age<10||paper.view()==null)return false;
            check(paper.source.pin()==null&&paper.source.intel()==null,"touched another chart layer");
            if(step==Step.PAPER||step==Step.CLASH)read(mc,paper,shot);
            else if(step==Step.FOG||step==Step.INK)distant(mc,paper,shot);
            return false;
        }
        if(mc.screen!=null)return false;
        switch(step){
            case STREET->{if(go(mc,746.5,38.5))move(Step.CENTRE);}
            case CENTRE->{if(go(mc,800.5,38.5))move(Step.ROAD);}
            case ROAD,BACK->{if(road(mc)){
                if(metres==160)move(step==Step.ROAD?Step.NEAR:Step.RETURN);else metres+=20;
            }}
            case NEAR,RETURN->{if(go(mc,arch.x,67.5))move(step==Step.NEAR?Step.FLAGS:Step.STEEL);}
            case FLAGS,STEEL->{
                boolean aimed=walk.face(mc,arch.x,arch.y+1.5,arch.z);
                if(writing||aimed&&age>=14&&(step==Step.FLAGS?stationed:impact>0))read(mc,null,shot);
            }
            case OUT,LEAVE->{if(road(mc)){
                boolean first=step==Step.OUT;
                if(metres==(first?100:40))move(first?Step.BLIND:Step.AWAY);else metres-=20;
            }}
            case BLIND,AWAY->{
                if(age>=12&&walk.face(mc,arch.x,arch.y+1.5,arch.z))distant(mc,null,shot);
            }
            case DONE->{return age>=12;}
            default->{}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&frame==SHOTS.size()&&detached&&batch!=null&&impact>opened&&
                walked>680&&walked<755&&SurveyMap.known(p,1109,75)&&SurveyMap.pin(p)==null,
                "incomplete gate chart trip "+walked);
        log("REGIONAL_REED_MARK_OK batch="+batch+" walked="+walked+" maps=4 hud=4 drags="+drags+
                " civilian=true silver=6 hp=20 natural=true");
    }
}
