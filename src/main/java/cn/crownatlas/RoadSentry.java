package cn.crownatlas;

import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;

/** A local sentry's most recent order. No world scans, saved entities or
 * new stamina pool. These three encounters are geographically disjoint.
 * Watching a guard fence a squad member is not the captain's own fight. */
final class RoadSentry {
    private static final WeakHashMap<ServerPlayer,RoadSentry> nearby=new WeakHashMap<>();
    private final int body;
    private final UUID run;
    private long observed=-1,acted=-1;
    private boolean targeted;

    RoadSentry(int body,UUID run){this.body=body;this.run=run;}
    static void order(ServerPlayer player,RoadFighter f,long now,boolean targetsPlayer){
        var last=nearby.get(player);
        if(last==null||last.body!=f.getId()||!last.run.equals(f.run())){
            last=new RoadSentry(f.getId(),f.run());
            nearby.put(player,last);
        }
        last.observe(now,targetsPlayer);
    }
    static void forget(ServerPlayer player){nearby.remove(player);}

    void observe(long now,boolean targetsPlayer){
        if(now<observed||now-observed>1)acted=-1;
        observed=now;targeted=targetsPlayer;
    }
    // The courier, patrol and chamber run in separate level-tick listeners.
    // Either the order for this tick or the previous tick must be present.
    // A verified personal strike can hold the meter between blows when a
    // regular takes the target. A clean opening shot only tags the arrow.
    RoadEngagement resolve(long now,int id,UUID batch,double gapSquared,boolean contact,boolean opening){
        if(observed<0||now<observed||now-observed>1||body!=id||!run.equals(batch)||
                !(gapSquared>=0&&gapSquared<=96*96))return null;
        if(contact)acted=now;
        else if(!opening&&(gapSquared>24*24||!targeted&&(acted<0||now-acted>20)))return null;
        return new RoadEngagement(RoadEngagement.Site.SENTRY,run);
    }
    static RoadEngagement current(ServerPlayer p,RoadFighter contact,boolean opening){
        var last=nearby.get(p);
        if(last==null)return null;
        var level=p.serverLevel();
        long now=level.getGameTime();
        if(now<last.observed||now-last.observed>1){
            forget(p);return null;
        }
        if(!RoadCamp.single(level)||!(level.getEntity(last.body) instanceof RoadFighter f)||
                contact!=null&&contact!=f||!f.sentry()||!RoadCompany.hostile(f,p))return null;
        return last.resolve(now,f.getId(),f.run(),p.distanceToSqr(f),contact!=null,opening);
    }
}
