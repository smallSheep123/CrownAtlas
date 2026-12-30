package cn.crownatlas;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import cn.crownatlas.StreetLifeRoutes.Route;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** District index for stall keepers. Cold cities keep just their saved
 * route records. Only the streets within a short walk of a player have
 * controllers. A region change never requests a ticket, tick or chunk. */
final class CounterDistrict {
    private static final String LABEL="stalls";
    // A saved stop lies up to 63 m from the centre. Leave room for
    // district polling, slot staggering and two approach samples before
    // a rider reaches 99 m. This indexes controllers, not active mobs.
    static final int RADIUS=204;
    private static final int PERIOD=20;
    private static final class Yard {
        final int x,z;
        final List<CounterFolk.Member> stands=new ArrayList<>(3);
        Yard(int town){
            var t=Atlas.graph.towns.get(town);
            x=t.x();z=t.z();
        }
    }
    /** Each cell holds only tiny references. The static index never contains
     * a player, a block, a SettlementPlan or a world. */
    private static final class Cells {
        static final java.util.Map<Long,Yard[]> INDEX=build();
        static long key(int x,int z){return (long)x<<32|(z&0xffffffffL);}
        static java.util.Map<Long,Yard[]> build(){
            var cities=new LinkedHashMap<Integer,Yard>();
            for(var m:CounterFolk.ALL) cities.computeIfAbsent(m.town(),Yard::new).stands.add(m);
            var grid=new LinkedHashMap<Long,Yard[]>();
            for(var yard:cities.values()){
                for(int x=(yard.x-RADIUS)>>9;x<=(yard.x+RADIUS)>>9;x++)
                    for(int z=(yard.z-RADIUS)>>9;z<=(yard.z+RADIUS)>>9;z++){
                        long k=key(x,z);
                        var a=grid.get(k);
                        var b=a==null?new Yard[1]:java.util.Arrays.copyOf(a,a.length+1);
                        b[b.length-1]=yard;
                        grid.put(k,b);
                    }
            }
            return java.util.Map.copyOf(grid);
        }
    }
    private static final class Group {
        final Yard yard;
        final StreetLife.Resident[] keepers;
        long requested;
        Group(Yard y,CompoundTag saved,Route[] paths){
            yard=y;
            keepers=new StreetLife.Resident[y.stands.size()];
            for(int i=0;i<keepers.length;i++){
                var member=y.stands.get(i);
                var owner=new StreetLife.Resident(paths[i]);
                var id=member.id();
                if(saved.contains(id,Tag.TAG_COMPOUND))owner.read(saved.getCompound(id));
                keepers[i]=owner;
            }
        }
        void write(CompoundTag out){
            for(var owner:keepers)
                if(owner.saved!=null||owner.absentUntil>0)out.put(owner.route.id(),owner.write());
        }
    }
    private final ArrayList<Group> active=new ArrayList<>();
    // Level-bound, lazily visited yards only. Reuse the surveyed feet, never
    // an actor, its clock, the save record or the loaded state of a block.
    private final IdentityHashMap<Yard,Route[]> routes=new IdentityHashMap<>(2);
    private CompoundTag cold=new CompoundTag();
    private Tag unsupported;
    private long arrival=-1;
    private net.minecraft.world.phys.Vec3 landing;

    // In a remote city the first player can join before their street
    // starts ticking. Spend the short restore window on usable chunks.
    private boolean reopening(ServerLevel level,StreetLife.Resident r,long now){
        if(landing==null||r.saved==null||r.saved.distanceToSqr(landing)>=10000||r.lastPresent<=0||
                r.lastPresent>arrival||arrival-r.lastPresent>40)return false;
        if(r.readyAt<0&&level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(r.saved)))r.readyAt=now;
        return r.readyAt>=0&&now-r.readyAt<10;
    }
    private int made,retired,live,peak,probes,scans;
    record Budget(int districts,int live,int peak,int made,int retired,int probes,int scans){}
    static Budget budget(ServerLevel level){
        var d=StreetLife.counters(level);
        return d==null?new Budget(0,0,0,0,0,0,0):
                new Budget(d.active.size(),d.live,d.peak,d.made,d.retired,d.probes,d.scans);
    }

    void read(CompoundTag street){
        if(!street.contains(LABEL))return;
        if(!street.contains(LABEL,Tag.TAG_COMPOUND)||street.getCompound(LABEL).getInt("version")!=1)
            unsupported=street.get(LABEL).copy();
        else cold=street.getCompound(LABEL).copy();
    }
    void write(CompoundTag street){
        if(unsupported!=null){street.put(LABEL,unsupported.copy());return;}
        var save=cold.copy();
        for(var group:active)group.write(save);
        if(!save.isEmpty()){
            save.putInt("version",1);
            street.put(LABEL,save);
        }
    }
    private void visit(Yard yard,long now){
        for(int i=0;i<active.size();i++){
            var g=active.get(i);
            if(g.yard==yard){g.requested=now;return;}
        }
        var paths=routes.computeIfAbsent(yard,y->CounterRoute.forYard(y.stands));
        var group=new Group(yard,cold,paths);
        group.requested=now;
        active.add(group);
    }
    // Access only the local duty records, never a remote chunk or the world entity list.
    StreetLife.Resident present(String id){
        for(int i=0;i<active.size();i++)for(var r:active.get(i).keepers){
            if(r.body!=null&&id.equals(r.route.id()))return r;
        }
        return null;
    }
    boolean tick(ServerLevel level){
        if(unsupported!=null)return false;
        long now=level.getGameTime();
        boolean empty=level.players().isEmpty();
        int slot=(int)(now%PERIOD);
        if(!empty&&arrival<0){
            arrival=now;
            if(level.players().size()==1)landing=level.players().get(0).position();
        }
        if(landing!=null&&(now-arrival>=100||level.players().size()!=1||
                level.players().get(0).distanceToSqr(landing)>.01))landing=null;
        if(!empty&&(slot==3||now==arrival)){
            for(var p:level.players()){
                var cell=Cells.INDEX.get(Cells.key(p.getBlockX()>>9,p.getBlockZ()>>9));
                if(cell==null)continue;
                for(var yard:cell)
                    if(Math.abs(yard.x-p.getX())<RADIUS&&Math.abs(yard.z-p.getZ())<RADIUS)
                        visit(yard,now);
            }
        }
        boolean dirty=false;
        live=0;
        for(int i=active.size()-1;i>=0;i--){
            var group=active.get(i);
            boolean visible=!empty&&now-group.requested<PERIOD;
            int present=0;
            for(var r:group.keepers){
                boolean had=r.body!=null;
                // The save contains feet, not mobs. Recreate only a keeper who
                // was active at shutdown, while the first player loads in.
                boolean opening=!had&&visible&&reopening(level,r,now);
                // Preserve each stand's existing staggered slot. Only an
                // approaching rider at the tracking edge gets faster retries.
                if(!had&&(!visible||!opening&&!r.approach.due(now+PERIOD-r.slot,0)))continue;
                int old=r.gait.probes,scan=r.gait.scans;
                dirty|=r.tick(level,opening);
                probes+=r.gait.probes-old;
                scans+=r.gait.scans-scan;
                boolean has=r.body!=null;
                if(has)present++;
                if(has&&!had)made++;
                if(!has&&had)retired++;
            }
            live+=present;
            if(!visible&&present==0){
                group.write(cold);
                active.remove(i);
            }
        }
        peak=Math.max(peak,live);
        return dirty;
    }
}
