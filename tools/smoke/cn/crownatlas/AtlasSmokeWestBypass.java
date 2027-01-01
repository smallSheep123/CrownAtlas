package cn.crownatlas;

import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestRoute.WATCH;
import static java.lang.Math.*;

/** Side trip within WestBattle. Its clock, 24 identities, arrows, damage,
 * winner and unarmed witness are still checked on every server tick.
 * Keep that encounter live while crossing the carriage lane on foot. */
final class AtlasSmokeWestBypass {
    private static final int N=5,ALL=(1<<N)-1;
    private static final double X=11460.55,Z=7994.70;
    private static final String PREFIX="regional_west_bypass_";
    private enum Step { WAIT, CROSS, NORTH, ASK, REPLY, REAR, EAST, BACK, DONE }
    private final CoachMotion.Line road=CoachMotion.route(134,123);
    private final UUID[] ids=new UUID[N];
    private final Vec3[] last=new Vec3[N];
    private final int[] network=new int[N];
    private final double[] walked=new double[N];
    private volatile Step step=Step.WAIT;
    private volatile boolean ready,spoken,returned,departed;
    private volatile int heard;
    private volatile String report;
    private boolean writing;
    private int age,corners,shelf,centre,merged,far,peak,newPeak,fieldAtArrival,seen,view;
    private double clearance=100;
    private UUID run;
    private long question;

    String label(String base){return base.replace("regional_west_battle_",PREFIX);}
    List<String> frames(List<String> original){
        var frames=new ArrayList<>(original.stream().map(this::label).toList());
        frames.addAll(8,List.of(PREFIX+"north",PREFIX+"reply",PREFIX+"rear",PREFIX+"east"));
        return List.copyOf(frames);
    }
    boolean crossing(Vec3 at){
        return step!=Step.WAIT&&step!=Step.DONE&&abs(at.x-X)<1&&at.z>=Z-.8&&at.z<=WATCH.z+.8;
    }
    boolean departed(){return departed;}

    // The player can hear either a live report or the actual outcome if
    // the last man fell while walking to the officer. Never assume a winner.
    void notice(TranslatableContents line){
        if(!line.getKey().equals("journey.crownatlas.west.bypass.guide"))return;
        var a=line.getArgs();
        if(a.length==2&&a[0] instanceof Component status&&a[1] instanceof Component destination&&
                destination.getString().equals(Waystation.town(134).getString()))report=status.getString();
        heard++;
    }

    private void soldier(ServerPlayer p,WestCampaign c,int i,RoadFighter f,Vec3 expected){
        var l=p.serverLevel();
        Vec3 v=f.position();
        if(last[i]==null){
            ids[i]=RoadCompany.id(l,run,i);
            network[i]=f.getId();
            check(v.x<11424&&v.z>7997&&p.distanceToSqr(f)<67*67,"late passing soldier "+i+" "+v);
        }else{
            double d=last[i].subtract(v).horizontalDistance();
            check(d<.75&&abs(last[i].y-v.y)<=1,"jumped on bypass "+i+" "+last[i]+" -> "+v);
            walked[i]+=d;
        }
        check(expected!=null&&ids[i].equals(f.getUUID())&&network[i]==f.getId()&&l.getEntity(ids[i])==f&&
                f.isAlive()&&f.getHealth()==20&&f.arrowsSpent()==0&&f.getMainHandItem().is(i==0?Items.IRON_SWORD:Items.STONE_SWORD)&&
                f.hasCustomName()&&p.getUUID().equals(f.owner())&&run.equals(f.run())&&f.slot()==i&&f.sandIndex()==i&&
                f.gateSide()==5&&!f.visibleEnemy()&&!f.gateHostile(p)&&!p.getBoundingBox().intersects(f.getBoundingBox())&&
                !c.scene.belongs(f)&&!BattleSight.WEST.deployed(v.x,v.y,v.z),"damaged, replaced or hostile passer "+i+" "+v);
        for(int j=0;j<i;j++){
            var other=c.scene.bypass.fighter(j);
            check(other==null||!other.getBoundingBox().intersects(f.getBoundingBox()),"escort overlap "+i+" and "+j);
        }
        int bit=1<<i;
        if(abs(v.x-11426.5)<1.4&&v.z<7996&&v.z>7993)corners|=bit;
        if(abs(v.x-X)<30){
            var point=road.at(134,11601.5-v.x);
            double yaw=toRadians(point.yaw());
            double gap=-(v.x-point.x())*cos(yaw)-(v.z-point.z())*sin(yaw);
            clearance=min(clearance,gap);
            check(gap>.65,"blocked the lane "+i+" "+v);
        }
        if(v.x>11432&&v.x<11476){
            check((corners&bit)!=0&&abs(v.z-7992.5)<1.25,"missed northern trail "+i+" "+v);
            shelf|=bit;
            if(abs(v.x-X)<.3){
                check(abs(expected.z-7992.5)<.01&&abs(expected.x-v.x)<5,"lost eastbound route "+i+" "+v+" vs "+expected);
                centre|=bit;
            }
        }
        if(v.x>11481.9&&v.z>7994&&v.z<7997.2&&(centre&bit)!=0)merged|=bit;
        last[i]=v;
    }
    private void snapshot(ServerPlayer p,WestCampaign c,long now){
        var tag=c.save(new CompoundTag());
        var copy=WestCampaign.read(tag);
        check(!copy.locked()&&copy.batch().equals(c.batch())&&copy.phase()==c.phase()&&copy.fight()!=null&&
                copy.fight().ally(p.getUUID())==0&&!copy.met(p.getUUID())&&copy.save(new CompoundTag()).equals(tag)&&
                WestBypass.identity(copy.batch()).equals(run),"changed campaign on readback");
        for(int i=0;i<N;i++){
            var there=WestBypass.at(i,copy,now);
            var later=WestBypass.at(i,copy,now+100);
            check(there!=null&&there.equals(WestBypass.at(i,c,now))&&later!=null&&later.x>there.x&&
                    ids[i].equals(RoadCompany.id(p.serverLevel(),WestBypass.identity(copy.batch()),i))&&
                    copy.scene.bypass.fighter(i)==null,"different remote route "+i);
        }
    }
    private void budget(ServerPlayer p,WestCampaign c,long now,int live){
        var around=p.serverLevel().getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(WestColumn.LEAVE),
                RoadFighter::isAlive);
        int passing=0,field=0;
        for(var f:around){
            if(f.gateSide()==5){
                check(c.scene.bypass.fighter(f.sandIndex())==f,"extra passing soldier");
                passing++;
            }else if(f.gateSide()==3||f.gateSide()==4){
                check(c.scene.fighter(f.sandIndex())==f,"extra fighter");
                field++;
                for(int i=0;i<N;i++){
                    var guard=c.scene.bypass.fighter(i);
                    if(guard!=null)check(!f.gateHostile(guard)&&!guard.gateHostile(f)&&
                            !guard.getBoundingBox().intersects(f.getBoundingBox()),"mistook escort for enemy");
                }
            }
        }
        var w=c.fight();
        check(around.size()<=WestColumn.ROAD_BUDGET&&passing==live&&
                field==w.alive(1)+w.alive(2),"wrong nearby roster at "+now+" field="+field+" passing="+passing);
        peak=max(peak,around.size());
        if(!ready&&live==N){
            var battle=new RoadEngagement(RoadEngagement.Site.WEST,c.batch());
            for(int i=0;i<N;i++){
                var f=c.scene.bypass.fighter(i);
                check(!battle.member(f.gateSide(),f.sandIndex(),f.run())&&
                        f.getCustomName().getString().equals(WestCampaign.msg(i==0?"captain":"bypass.guard",
                                Waystation.msg(RealmAtlas.RIVER.key)).getString()),"wrong uniform or command "+i);
            }
            fieldAtArrival=field;
            log("WEST_BYPASS_LINE batch="+c.batch()+" run="+run+" at="+now+" field="+field+" passing=5");
            ready=true;
        }
    }
    void sample(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();var roadFile=c.scene.bypass;
        long age=now-w.opened()+220;
        int added=0;
        for(int i=0;i<24;i++)if((seen&(1<<i))==0&&c.scene.fighter(i)!=null){seen|=1<<i;added++;}
        check(added<=WestColumn.ADD_LIMIT,"battle spawn budget exceeded");
        if(age<0){
            check(WestBypass.age(c,now)<0&&!roadFile.asked(p.getUUID()),"premature escort");
            for(int i=0;i<N;i++)check(roadFile.fighter(i)==null,"early arrival");
            return;
        }
        if(run==null)run=WestBypass.identity(c.batch());
        int live=0;
        for(int i=0;i<N;i++){
            var f=roadFile.fighter(i);
            if(f!=null){
                if(last[i]==null)added++;
                soldier(p,c,i,f,WestBypass.at(i,c,now));live++;
            }else if(last[i]!=null){
                check((merged&(1<<i))!=0&&last[i].x>11535&&p.position().distanceToSqr(last[i])>79*79&&
                        p.serverLevel().getEntity(ids[i])==null,"vanished in view "+i+" "+last[i]);
                far|=1<<i;
            }
        }
        newPeak=max(added,newPeak);
        check(added<=WestColumn.ADD_LIMIT,"spawn budget exceeded");
        if(added>0||now%10==0)budget(p,c,now,live);
        if(!spoken&&roadFile.asked(p.getUUID())){
            var f=roadFile.fighter(0);
            check(ready&&live==N&&step==Step.REPLY&&f!=null&&p.hasLineOfSight(f)&&p.distanceTo(f)<4.5&&
                    !p.isShiftKeyDown()&&p.getMainHandItem().isEmpty()&&p.distanceToSqr(X,p.getY(),Z)<1&&
                    abs(f.getX()-X)<4&&(shelf&1)==1,"unverified conversation");
            snapshot(p,c,now);
            log("WEST_BYPASS_ASK batch="+c.batch()+" at="+now+" side=5 officer="+ids[0]+" empty=true town=134");
            question=now;spoken=true;
        }
        if(!returned&&merged==ALL){
            check(spoken&&heard==1&&live==N,"lost reply before east bend");
            log("WEST_BYPASS_EAST batch="+c.batch()+" at="+now+" north=5 crossed=5 rejoined=5 clearance="+clearance);
            returned=true;
        }
        if(!departed&&far==ALL){
            snapshot(p,c,now);
            log("WEST_BYPASS_FAR batch="+c.batch()+" at="+now+" released=5 east=true nbt=2");
            departed=true;
        }
    }

    private RoadFighter visible(Minecraft mc,int i){
        return mc.level.getEntity(network[i]) instanceof RoadFighter f&&f.getUUID().equals(ids[i])&&
                f.isAlive()&&f.gateSide()==5&&!f.visibleEnemy()&&mc.player.hasLineOfSight(f)?f:null;
    }
    private boolean face(Minecraft mc,AtlasSmokeTrailWalk walk,RoadFighter f){
        return f!=null&&walk.face(mc,f.getX(),f.getEyeY()-.25,f.getZ());
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean aim){
        if(!writing&&!aim)return false;
        writing=!shot.test(mc,PREFIX+name);
        return !writing;
    }
    private void next(Step next){step=next;age=0;}
    boolean drive(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot,long now){
        if(step==Step.DONE)return true;
        var p=mc.player;
        if(++age%100==0)log("WEST_BYPASS_WALK step="+step+" at="+now+" feet="+p.position()+" heard="+heard);
        if(step==Step.WAIT)next(Step.CROSS);
        if(step==Step.CROSS||step==Step.BACK){
            boolean north=step==Step.CROSS;
            if(walk.go(mc,north?X:WATCH.x,north?Z:WATCH.z,.26)&&p.onGround())next(north?Step.NORTH:Step.DONE);
            else mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&p.horizontalCollision&&p.onGround());
            return false;
        }
        if(ready&&view!=ALL)for(int i=0;i<N;i++)if(visible(mc,i)!=null)view|=1<<i;
        var lead=ready?visible(mc,0):null;
        switch(step){
            case NORTH->{
                if(photo(mc,shot,"north",face(mc,walk,lead)&&lead.getX()>=11438&&lead.getX()<X-3))next(Step.ASK);
            }
            case ASK->{
                if(face(mc,walk,lead)&&p.distanceTo(lead)<3.1&&p.getMainHandItem().isEmpty()&&
                        mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==lead){
                    next(Step.REPLY);
                    check(mc.gameMode.interact(p,lead,InteractionHand.MAIN_HAND).consumesAction(),"officer refused");
                }
            }
            case REPLY->{
                if(photo(mc,shot,"reply",face(mc,walk,lead)&&spoken&&heard==1&&age>=5))next(Step.REAR);
            }
            case REAR->{
                var last=visible(mc,N-1);
                if(photo(mc,shot,"rear",face(mc,walk,last)&&last.getX()>X-5))next(Step.EAST);
            }
            case EAST->{
                if(photo(mc,shot,"east",face(mc,walk,lead)&&lead.getX()>11477))next(Step.BACK);
            }
        }
        return false;
    }
    void verify(ServerPlayer p,WestCampaign c,long now){
        double least=Arrays.stream(walked).min().orElseThrow();
        String live=WestCampaign.msg("live").getString(),result=c.result().getString();
        check(step==Step.DONE&&ready&&returned&&departed&&spoken&&heard==1&&
                (question<=c.fight().ended()&&live.equals(report)||question>=c.fight().ended()&&result.equals(report))&&
                corners==ALL&&shelf==ALL&&centre==ALL&&merged==ALL&&far==ALL&&view==ALL&&least>130&&
                !WestArrows.sold(VoyageBook.get(p.serverLevel()),c)&&
                Integer.bitCount(seen)==24&&peak>=fieldAtArrival+N&&peak<=32&&newPeak>0&&newPeak<=4&&
                p.distanceToSqr(WATCH)<1,"incomplete neutral bypass");
        log("REGIONAL_WEST_BYPASS_OK batch="+c.batch()+" at="+now+" asked=1 crew=5 client=5 banner=5 hp=20 stable=true peak="+
                peak+" added="+newPeak+" min="+least+" civilian=true silver=6");
    }
}
