package cn.crownatlas;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** On foot, no contract. Read the real reserve at entity insertion, before
 * the first order on the reloaded server can legitimately advance a timer. */
final class AtlasSmokeEastEffort implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_east_effort_approach","regional_east_effort_return",
            "regional_east_effort_second");
    private enum Step { LANE,EAST,APPROACH,OPEN,WAIT,LOAD,LOOK,AGAIN,FINISH }
    private final Consumer<EntityJoinLevelEvent> join=this::join;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final ServerLevel level;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.LANE;
    private int age;
    private volatile UUID before,after,first,second;
    private volatile long firstAt,secondAt,storedAt,born;
    private volatile long[] reserve,restored;
    private volatile boolean valid;
    private AtlasSmokeFreeMarchSave rejoin;
    AtlasSmokeEastEffort(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();level=p.serverLevel();
        check(p.blockPosition().equals(FirstStop.MAIN.feet())&&level.getDifficulty()==Difficulty.NORMAL&&
                RoadCamp.state(level)==3&&RoadCamp.get(level).arrows()==0,"expected fresh east guard");
        MinecraftForge.EVENT_BUS.addListener(join);
        log("EAST_EFFORT_BEGIN world="+scratch+" player="+owner+" natural=true silver=6");
    }
    @Override public List<String> frames(){return SHOTS;}
    private void join(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l)||e.loadedFromDisk())return;
        var entity=e.getEntity();
        var now=l.getGameTime();
        if(entity instanceof RoadFighter f&&f.raider()&&f.slot()==BOWMAN&&owner.equals(f.owner())&&
                l!=level&&reserve!=null&&after==null){
            after=f.getUUID();born=now;restored=f.effort().save();
            log("EAST_EFFORT_BODY at="+born+" foe="+after+" meter="+Arrays.toString(restored));
        }
        if(entity instanceof AbstractArrow a&&a.getOwner() instanceof RoadFighter f&&f.raider()&&
                f.slot()==BOWMAN&&owner.equals(f.owner())){
            if(l==level&&first==null){
                firstAt=now;before=f.getUUID();first=a.getUUID();
                log("EAST_EFFORT_DRAW at="+now+" foe="+before+" arrow="+first);
            }else if(l!=level&&second==null){
                secondAt=now;second=a.getUUID();
                log("EAST_EFFORT_REPLY at="+now+" foe="+f.getUUID()+" arrow="+second);
            }
        }
    }
    void onDisk(RoadCamp camp,long clock){
        var r=camp.effort(owner,BOWMAN);
        check(first!=null&&clock>=firstAt&&camp.count()==3&&camp.arrows()==1&&r!=null,
                "picket snapshot missing "+clock+" fired="+camp.arrows());
        long[] row=r.save();
        check(row[2]==1&&row[4]>0,"missed reload "+Arrays.toString(row));
        storedAt=clock;
        log("EAST_EFFORT_DISK at="+clock+" spent=1 meter="+Arrays.toString(row));
        reserve=row;
    }
    private void account(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        check(p.getUUID().equals(owner)&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                !p.getAbilities().invulnerable&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&b.coins(owner)==6&&!b.locked()&&b.escorts.live(owner)==null&&
                p.serverLevel().getGameTime()==p.serverLevel().getDayTime(),"changed observer");
    }
    void audit(ServerPlayer p,boolean back){
        account(p);
        var l=p.serverLevel();
        check(back==(l!=level)&&RoadCamp.get(l).count()==3&&RoadCamp.get(l).arrows()>=1,"lost shot on logout");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.LOAD||p.isRemoved())return;
        account(p);
        var l=p.serverLevel();var camp=RoadCamp.get(l);
        if(l==level){check(camp.arrows()<=1,"late disconnect");return;}
        check(camp.count()==3&&camp.arrows()>0&&l.getEntity(first)==null,"missing camp or replayed arrow");
        if(after==null||restored==null)return;
        check(!after.equals(before)&&born>=storedAt&&Arrays.equals(reserve,restored),
                "recovered during load "+Arrays.toString(restored));
        check(l.getEntity(after) instanceof RoadFighter bow&&owner.equals(bow.owner())&&bow.slot()==BOWMAN&&
                bow.arrowsSpent()==camp.arrows(),"mismatched post quiver");
        if(second!=null){
            check(!second.equals(first)&&secondAt>=born+reserve[4]-1,"cooldown skipped "+secondAt+" vs "+born);
            valid=true;
        }
    }
    private boolean go(Minecraft mc,double x,double z){
        boolean at=walk.go(mc,x,z,.18);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return at&&mc.player.onGround();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.LOAD){if(rejoin.rejoin(mc))step=Step.LOOK;return false;}
        check(mc.screen==null&&++age<2100,"picket movement "+step+" "+mc.player.position());
        mc.options.keyUp.setDown(false);mc.options.keyJump.setDown(false);
        switch(step){
            case LANE->{if(age>12&&go(mc,.5,.5))step=Step.EAST;}
            case EAST->{if(go(mc,69,2.1))step=Step.APPROACH;}
            case APPROACH->{if(walk.face(mc,96.5,86,4.5)&&shot.test(mc,SHOTS.get(0)))step=Step.OPEN;}
            case OPEN->{if(go(mc,84.35,2.6))step=Step.WAIT;}
            case WAIT->{
                walk.face(mc,97.5,86.2,4.5);
                if(first!=null){
                    rejoin=AtlasSmokeFreeMarchSave.eastEffort(mc,save,scratch,seed,this);step=Step.LOAD;
                }
            }
            case LOOK->{if(after!=null&&walk.face(mc,97.5,86.2,4.5)&&shot.test(mc,SHOTS.get(1)))step=Step.AGAIN;}
            case AGAIN->{if(valid&&shot.test(mc,SHOTS.get(2)))step=Step.FINISH;}
            case FINISH->{return true;}
            default->throw new IllegalStateException("unknown checkpoint");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        MinecraftForge.EVENT_BUS.unregister(join);account(p);
        var camp=RoadCamp.get(p.serverLevel());
        check(step==Step.FINISH&&rejoin.done()&&valid&&camp.arrows()>=2&&camp.count()==3&&
                Arrays.equals(restored,reserve),"east free engagement");
        log("REGIONAL_EAST_EFFORT_OK world="+scratch+" fired="+firstAt+" disk="+storedAt+" body="+born+
                " reload="+reserve[4]+" next="+secondAt+" silver=6 guards=3 free=true hp="+p.getHealth());
    }
}
