package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.AtlasSmoke.*;

/** One unarmed volunteer. Follow the original bearer into real fighting,
 * watching the wound or its fallen marker, then look for a living footman.
 * No campaign actions are invoked by this test. */
final class AtlasSmokeWestFlag {
    static final List<String> FRAMES=List.of("watch","captain","invite","sworn","bearer","saved","raised")
            .stream().map(n->"regional_west_flag_"+n).toList();
    private static final int OPEN=17400,SOURCE=1;
    private enum Step { GAP, BEHIND, LOOK, FOLLOW, CARRY, RAISED, DONE }
    private final AtlasSmokeWestJoin route;
    private final AtlasSmokeTrailWalk walk;
    private int relief,pass=-1,hold;
    private volatile long taken,raised;
    private volatile int fresh=-1;
    private volatile Vec3 drop;
    private volatile int hints,fallen,saved,passed,bad;
    private volatile Step step=Step.GAP;
    private int aim=-1;
    private long clicked=-1;
    private boolean witness;
    AtlasSmokeWestFlag(AtlasSmokeWestJoin route,AtlasSmokeTrailWalk walk){this.route=route;this.walk=walk;}

    void notice(String key){
        switch(key){
            case "journey.crownatlas.west.flag.hint"->hints++;
            case "journey.crownatlas.west.flag.fall"->fallen++;
            case "journey.crownatlas.west.flag.taken"->saved++;
            case "journey.crownatlas.west.flag.raised"->passed++;
            case "journey.crownatlas.west.flag.wrong","journey.crownatlas.west.flag.lost"->bad++;
        }
    }
    private static boolean banner(RoadFighter f){
        return f!=null&&WestStandard.bearer(f.gateSide(),f.slot(),f.getCustomName());
    }
    void inspect(ServerPlayer p,WestCampaign c,PlayerInteractEvent.EntityInteract e){
        var w=c.fight();
        long now=p.level().getGameTime();
        check(e.getTarget() instanceof RoadFighter f&&c.scene.belongs(f)&&c.scene.fighter(f.sandIndex())==f&&
                !e.isCanceled()&&e.getHand()==InteractionHand.MAIN_HAND&&f.gateSide()==3&&!f.gateHostile(p)&&
                p.getInventory().isEmpty()&&p.distanceTo(f)<3.5&&p.hasLineOfSight(f)&&w.permits(p.getUUID(),now)&&
                WestMelee.inside(p.position())&&WestMelee.inside(f.position()),"bad flag interaction");
        var f=(RoadFighter)e.getTarget();
        if(p.isShiftKeyDown()){
            check(relief==0&&f.sandIndex()==SOURCE&&banner(f)&&w.flag()==null&&w.hp(SOURCE)>0&&
                    w.hp(SOURCE)<20,"no original wounded standard bearer");
            relief++;
        }else{
            check(pass<0&&w.carries(p.getUUID(),now)&&WestFlag.footman(1,f.sandIndex())&&!banner(f)&&
                    w.hp(f.sandIndex())>0,"wrong man for the handoff");
            pass=f.sandIndex();
        }
    }
    void observe(ServerPlayer p,WestCampaign c,WestClash w,long now,int[] ids){
        var source=c.scene.fighter(SOURCE);
        check(!w.wing()&&w.ally(p.getUUID())==1&&!w.withdrawn(p.getUUID())&&
                (raised>0||c.phase()==WestCampaign.Phase.WAR&&c.scene.attended(c.batch())&&
                w.permits(p.getUUID(),now)),"battle ended before the handoff at "+now);
        if(now==OPEN){
            check(w.alive(1)==12&&w.alive(2)==12&&w.flag()==null&&w.flagSource()==SOURCE&&banner(source)&&
                    source.getId()==ids[SOURCE]&&p.distanceTo(source)<4&&WestMelee.inside(p.position()),
                    "volunteer missed the bearer at "+p.position());
            log("WEST_FLAG_OPEN batch="+c.batch()+" at="+now+" slot=1 company=12 enemy=12 empty=true");
        }
        var flag=w.flag();
        if(flag==null)return;
        if(flag.drop()!=null){
            drop=flag.drop();
            if(taken==0)hold=p.isShiftKeyDown()&&p.onGround()&&p.distanceToSqr(drop)<=2.25*2.25?hold+1:0;
        }
        if(taken==0&&flag.taken()>0){
            check(w.carries(p.getUUID(),now)&&flag.taken()<=now&&now-flag.taken()<=1&&!banner(source)&&
                    !w.displays(SOURCE,now)&&w.hp(SOURCE)<20&&
                    (drop==null?relief==1:relief==0&&w.hp(SOURCE)==0&&hold>=WestFlag.HOLD),
                    "no real recovery or two flags at "+now+" "+flag+" hold="+hold);
            var copy=WestCampaign.read(c.save(new CompoundTag()));
            check(!copy.locked()&&flag.equals(copy.fight().flag())&&copy.fight().carries(p.getUUID(),now),
                    "reloading duplicated or dropped the carried standard");
            taken=flag.taken();
            log("WEST_FLAG_TAKEN batch="+c.batch()+" at="+taken+" start="+flag.start()+" hp="+w.hp(SOURCE)+
                    " mode="+(drop==null?"wounded":"fallen")+" clicks="+relief+" held="+hold+" roundtrip=true");
        }
        if(raised==0&&flag.raised()>0){
            int i=flag.next();
            var f=c.scene.fighter(i);
            check(taken==flag.taken()&&i==pass&&i==w.bearer(1)&&w.displays(i,now)&&!w.displays(SOURCE,now)&&
                    f!=null&&f.getId()==ids[i]&&banner(f)&&!banner(source)&&w.hp(i)>0&&
                    !w.carries(p.getUUID(),now)&&now-flag.raised()<=1,"wrong live flagbearer");
            fresh=i;
            raised=flag.raised();
            log("WEST_FLAG_RAISED batch="+c.batch()+" at="+raised+" next="+i+" old=false same=true empty=true");
        }
    }

    private void use(Minecraft mc,RoadFighter f,long now){
        check(mc.player.getMainHandItem().isEmpty()&&f.gateSide()==3&&mc.player.hasLineOfSight(f)&&
                mc.gameMode.interact(mc.player,f,InteractionHand.MAIN_HAND).consumesAction(),"no real flag interaction");
        clicked=now;
    }
    private void follow(Minecraft mc,long now,boolean crouched){
        var p=mc.player;
        if(drop!=null&&fallen>0){
            if(p.distanceToSqr(drop)>1.8*1.8)route.go(mc,drop.x,drop.z);
            else{
                walk.face(mc,drop.x,drop.y+.55,drop.z);
                mc.options.keyShift.setDown(true);
            }
            return;
        }
        var f=route.body(mc,SOURCE);
        if(f==null)return;
        if(p.distanceTo(f)>2.55){
            route.go(mc,f.getX()-1.25,f.getZ()-1.25);
            return;
        }
        if(hints>0&&f.getHealth()<20&&banner(f)){
            mc.options.keyShift.setDown(true);
            if(route.face(mc,f)&&crouched&&p.isShiftKeyDown()&&clicked<0)use(mc,f,now);
        }else walk.face(mc,f.getX(),f.getY()+1.55,f.getZ());
    }

    private int nearest(Minecraft mc){
        int best=-1;
        double score=Double.POSITIVE_INFINITY;
        for(int i=6;i<24;i++)if(WestFlag.footman(1,i)){
            var f=route.body(mc,i);
            if(f==null||!mc.player.hasLineOfSight(f)||!WestMelee.inside(f.position()))continue;
            // Prefer a nearby healthy infantryman to a man about to fall.
            double value=mc.player.distanceTo(f)+Math.max(0,10-f.getHealth())*.25;
            if(value<score){score=value;best=i;}
        }
        return best;
    }
    private void deliver(Minecraft mc,long now,boolean crouched){
        if(clicked>=0)return;
        var p=mc.player;
        if(aim<0||route.body(mc,aim)==null)aim=nearest(mc);
        if(aim<0)return;
        var f=route.body(mc,aim);
        if(p.distanceTo(f)>2.35){
            route.go(mc,f.getX()-.8,f.getZ());
            return;
        }
        boolean on=route.face(mc,f);
        if(now<taken+10||p.isShiftKeyDown()||crouched)return;
        if(on){use(mc,f,now);return;}
        // The swordsmen can cross while the player turns. If the reticle
        // now rests on another eligible ally, hand it to that man instead.
        if(mc.hitResult instanceof EntityHitResult hit&&hit.getEntity() instanceof RoadFighter other&&
                p.distanceTo(other)<2.7){
            for(int i=6;i<24;i++)if(WestFlag.footman(1,i)&&route.body(mc,i)==other){
                use(mc,other,now);return;
            }
        }
        if(now%10==0)aim=nearest(mc);
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot,long now,boolean crouched){
        check(now<OPEN+WestClash.LIMIT&&bad==0,"missed standard at "+now+" "+step+" near "+mc.player.position());
        var original=route.body(mc,SOURCE);
        switch(step){
            case GAP->{if(route.go(mc,11447.5,8028.95))step=Step.BEHIND;}
            case BEHIND->{if(route.go(mc,11443.25,8028.95))step=Step.LOOK;}
            case LOOK->{
                boolean on=banner(original)&&walk.face(mc,original.getX(),original.getY()+1.85,original.getZ());
                if(route.photo(mc,shot,4,on&&now>=OPEN-45&&mc.player.distanceTo(original)<3))step=Step.FOLLOW;
            }
            case FOLLOW->{
                if(taken==0)follow(mc,now,crouched);
                else if(route.photo(mc,shot,5,saved==1&&!banner(original))){
                    clicked=-1;step=Step.CARRY;
                }
            }
            case CARRY->{
                if(raised==0)deliver(mc,now,crouched);
                else step=Step.RAISED;
            }
            case RAISED->{
                var f=route.body(mc,fresh);
                boolean look=f!=null&&walk.face(mc,f.getX(),f.getY()+2.05,f.getZ());
                if(banner(f)&&!banner(original))witness=true;
                if(route.photo(mc,shot,6,witness&&passed==1&&look&&banner(f)&&now>=raised+4))step=Step.DONE;
            }
            case DONE->{return true;}
        }
        return false;
    }
    void verify(ServerPlayer p,WestClash w,WestCampaign copy){
        check(step==Step.DONE&&witness&&saved==1&&passed==1&&bad==0&&(drop==null?hints==1:fallen==1)&&
                w.flag().raised()==raised&&copy.fight().bearer(1)==fresh&&copy.fight().flag().equals(w.flag())&&
                !copy.fight().carries(p.getUUID(),raised)&&!w.displays(SOURCE,raised)&&fresh==pass&&
                p.getInventory().isEmpty(),"lost standard or changed owner");
        log("REGIONAL_WEST_FLAG_OK batch="+copy.batch()+" at="+p.level().getGameTime()+" next="+fresh+
                " prompts=1 received=1 passed=1 rendered=true roundtrip=true empty=true hp="+p.getHealth()+" silver=6");
    }
}
