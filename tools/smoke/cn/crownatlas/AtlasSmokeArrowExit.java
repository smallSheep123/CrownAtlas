package cn.crownatlas;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import static cn.crownatlas.AtlasSmoke.*;

/**
 * Observe a normal integrated-server shutdown with an arrow in the
 * shooter's own 16-cube. Merely seeing an arrow at the photo or menu
 * does not establish what the section manager was iterating on exit.
 * No entity or world state is changed by this probe.
 */
final class AtlasSmokeArrowExit {
    static final String PREFIX="regional_arrow_exit_";
    static final List<String> FRAMES=List.of("north","south","halt","turn","wheat",
            "copper","ranks","draw","return","fight").stream().map(k->PREFIX+k).toList();

    private record Witness(long section,int slot,UUID bow,UUID shot,UUID other,int spent,int size){}
    private Witness requested,stopping;
    private long askedAt,stopAt;
    private boolean bowLeft,arrowLeft,otherLeft,loadedArrow,back;
    private RuntimeException observationFailure;

    private static long section(Entity e){return SectionPos.asLong(e.blockPosition());}

    // Both an arrow and another soldier must follow the shooter.
    // Removing a last arrow immediately after the penultimate actor
    // could otherwise exhaust the iterator without another next().
    private static Witness find(ServerLevel l,Set<UUID> arrows,UUID preferred){
        Witness best=null;
        int score=-1;
        for(UUID id:arrows){
            if(!(l.getEntity(id) instanceof AbstractArrow a)||a.isRemoved()||a.shouldBeSaved()
                    ||a.getDeltaMovement().lengthSqr()<=.25||!(a.getOwner() instanceof RoadFighter f)
                    ||!f.isAlive()||f.sandIndex()<0||!SandFront.bow(f.sandIndex())||f.arrowsSpent()<1
                    ||l.getEntity(f.getUUID())!=f||section(a)!=section(f))continue;
            long key=section(f);
            // The untyped query visits the section's all-entity list
            // in iteration order. Exclude overlapping neighbouring cubes.
            var row=l.getEntities((Entity)null,f.getBoundingBox().inflate(17),
                    e->section(e)==key&&(e==a||e instanceof RoadFighter r&&r.sandIndex()>=0&&r.isAlive()));
            int owner=row.indexOf(f);
            if(owner<0||row.indexOf(a)<=owner||row.size()-owner<3)continue;
            Entity third=row.get(owner+1);
            if(third==a)third=row.get(owner+2);
            // Prefer a shot heading into its own section: disconnecting
            // normally can take another integrated-server tick.
            int remaining=0;
            for(int n=1;n<=3;n++){
                var to=a.position().add(a.getDeltaMovement().scale(n));
                if(SectionPos.asLong(net.minecraft.core.BlockPos.containing(to))!=key)break;
                remaining++;
            }
            // Ask only with a short margin. At actual shutdown prove the
            // live section independently, even if another arrow is newer.
            if(preferred==null&&remaining<2)continue;
            int priority=id.equals(preferred)?10:remaining;
            if(priority>score){
                score=priority;
                best=new Witness(key,f.sandIndex(),f.getUUID(),id,third.getUUID(),f.arrowsSpent(),row.size());
            }
        }
        return best;
    }

    // Called on the integrated server as part of the normal save audit.
    boolean ready(ServerLevel l,UUID batch,Set<UUID> arrows){
        requested=find(l,arrows,null);
        if(requested==null)return false;
        askedAt=l.getGameTime();
        log("ARROW_EXIT_REQUEST batch="+batch+" at="+askedAt+" arrow="+requested.shot+" slot="+requested.slot);
        return true;
    }

    // Never throw an assertion from the shutdown callbacks themselves.
    // Check all evidence only after the old server has released its lock.
    void stopping(ServerLevel l,Set<UUID> arrows){
        if(requested==null||stopping!=null)return;
        try{
            stopping=find(l,arrows,requested.shot);
            stopAt=l.getGameTime();
        }catch(RuntimeException e){observationFailure=e;}
    }
    void leaving(ServerLevel l,Entity e){
        if(stopping==null||back||e.isRemoved()||section(e)!=stopping.section)return;
        if(e.getUUID().equals(stopping.bow)){
            var arrow=l.getEntity(stopping.shot);
            var other=l.getEntity(stopping.other);
            bowLeft=arrow!=null&&!arrow.isRemoved()&&arrow.isAddedToWorld()
                    &&other!=null&&!other.isRemoved()&&other.isAddedToWorld();
        }else if(bowLeft&&e.getUUID().equals(stopping.shot))arrowLeft=true;
        else if(bowLeft&&e.getUUID().equals(stopping.other))otherLeft=true;
    }
    void loaded(Entity e){
        if(stopping!=null&&e.getUUID().equals(stopping.shot))loadedArrow=true;
    }
    void disk(SandFront f,long clock){
        if(observationFailure!=null)throw new IllegalStateException("shutdown observation",observationFailure);
        check(stopping!=null&&stopAt>=askedAt&&clock==stopAt,
                "missed same-section live arrow at shutdown, requested="+askedAt+" stop="+stopAt+" disk="+clock);
        var w=stopping;
        check(bowLeft&&arrowLeft&&otherLeft,
                "missing live untrack order bow="+bowLeft+" arrow="+arrowLeft+" third="+otherLeft);
        check(f.spent(w.slot)==w.spent&&f.hp(w.slot)>0,"changed archer at shutdown");
        log("ARROW_EXIT_TRACK batch="+f.batch()+" at="+stopAt+" section="+w.section+" size="+w.size+
                " slot="+w.slot+" archer="+w.bow+" arrow="+w.shot+" other="+w.other+" spent="+w.spent+
                " stillPresent=true arrowAfter=true otherAfter=true");
    }
    void resumed(ServerLevel l,SandFront f,Set<UUID> arrows){
        var w=stopping;
        var u=f.scene.fighter(w.slot);
        check(!loadedArrow&&u!=null&&u.getUUID().equals(w.bow)&&u.arrowsSpent()==w.spent&&
                f.spent(w.slot)==w.spent&&arrows.stream().noneMatch(id->l.getEntity(id)!=null),
                "stale projectile or changed archer/quiver on re-entry");
        back=true;
        log("ARROW_EXIT_RETURN batch="+f.batch()+" at="+l.getGameTime()+" slot="+w.slot+
                " archer="+w.bow+" arrow="+w.shot+" spent="+w.spent+" stale=0");
    }
    void verify(ServerLevel l,SandFront f,int resumed,int launches){
        check(back&&!loadedArrow&&l.getEntity(stopping.shot)==null&&f.spent(stopping.slot)>=stopping.spent&&
                f.scene.active()&&resumed>0,"exit did not resume real combat");
        log("REGIONAL_ARROW_EXIT_OK batch="+f.batch()+" at="+l.getGameTime()+" slot="+stopping.slot+
                " arrow="+stopping.shot+" resumedHits="+resumed+" shots="+launches+" neutral=true silver=6 hp=20");
    }
}
