package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** One assignment for the player's effort. An arrow belongs to the whole
 * battle, never to one of the four or eight six-person companies inside it. */
record RoadEngagement(Site site,UUID batch) {
    enum Site { ESCORT, PICKET, REED, SAND, WEST, SENTRY, BEND }
    boolean escort(){return site==Site.ESCORT;}
    static RoadEngagement picket(UUID id){return id==null?null:new RoadEngagement(Site.PICKET,id);}
    static RoadEngagement reed(ReedFront f,UUID who,boolean ready){
        return ready&&!f.locked()&&f.phase()==Phase.WAR&&f.sideOf(who)>0?
                new RoadEngagement(Site.REED,f.batch()):null;
    }
    static RoadEngagement sand(SandFront f,UUID who,boolean ready){
        return ready&&!f.locked()&&f.phase()==Phase.WAR&&f.sideOf(who)>0?
                new RoadEngagement(Site.SAND,f.batch()):null;
    }
    static RoadEngagement west(WestCampaign c,UUID who,boolean ready){
        return ready&&!c.locked()&&c.phase()==WestCampaign.Phase.WAR&&c.fight()!=null&&
                c.fight().ally(who)>0?new RoadEngagement(Site.WEST,c.batch()):null;
    }
    // A direct delivery can transfer ownership of the same three live
    // bandits in this tick. Only the current ledger is allowed to charge.
    static RoadEngagement choose(EscortLedger.Company c,RoadEngagement open){
        if(c==null||!c.active())return open;
        return c.stage==EscortLedger.Stage.FIGHT&&!c.woods&&c.run!=null?
                new RoadEngagement(Site.ESCORT,c.run):null;
    }
    static boolean waiting(EscortLedger.Company c){
        return c!=null&&c.stage==EscortLedger.Stage.FORK&&!c.woods&&!c.publicFight&&c.run!=null;
    }
    // No route was chosen. The independent picket still owns the three
    // bodies (with the same run as this mule). Only a personal contact can
    // start spending. An alarm alone cannot enrol a passer-by or observer.
    static RoadEngagement fork(EscortLedger.Company c,UUID post,boolean personal,RoadEngagement previous){
        if(!waiting(c)||!c.run.equals(post))return null;
        var watch=picket(post);
        return personal||watch.equals(previous)?watch:null;
    }
    static RoadEngagement current(ServerPlayer p,VoyageBook b,RoadFighter contact){
        return current(p,b,contact,null);
    }
    static RoadEngagement current(ServerPlayer p,VoyageBook b,RoadFighter contact,RoadEngagement previous){
        var l=p.serverLevel();var who=p.getUUID();
        var company=b.escorts.live(who);
        if(waiting(company)){
            if(contact!=null&&!contact.onWatch())return null;
            return fork(company,b.march.pressure(p,contact,false),contact!=null,previous);
        }
        if(company!=null&&company.active())return choose(company,null);
        if(BendScene.near(p)){
            var run=BendJourney.get(l);
            if(run.scene.defending(p))return new RoadEngagement(Site.BEND,run.batch());
        }
        if(SandField.inside(p.position())){
            var f=SandFront.get(l);
            return sand(f,who,f.scene.active()&&RoadCamp.single(l));
        }
        if(WestMelee.inside(p.position())){
            var c=WestCampaign.get(l);
            var west=west(c,who,c.scene.attended(c.batch())&&RoadCamp.single(l));
            if(west!=null)return west;
        }
        if(ReedGate.inside(p.position()))return reed(ReedFront.get(l),who,ReedGate.active(l)&&RoadCamp.single(l));
        var post=picket(b.march.pressure(p,contact,false));
        return post!=null?post:RoadSentry.current(p,contact,false);
    }
    boolean member(int banner,int index,UUID run){
        if(run==null)return false;
        return switch(site){
            case WEST -> index>=0&&index<WestCampaign.COUNT&&banner==2+SandFront.side(index)&&
                    run.equals(SandFront.group(batch,index));
            case SAND -> banner>=3&&banner==2+SandFront.side(index)&&run.equals(SandFront.group(batch,index));
            case REED -> (banner==1||banner==2)&&batch.equals(run);
            case PICKET,ESCORT -> banner==0&&batch.equals(run);
            case BEND -> banner==BendScene.RAID&&index>BendJourney.PACK&&index<BendJourney.SIZE&&batch.equals(run);
            case SENTRY -> banner==0&&index==-1&&batch.equals(run);
        };
    }
    CompoundTag shot(boolean full){
        var mark=new CompoundTag();
        mark.putUUID("run",batch);mark.putBoolean("full",full);
        if(!escort())mark.putString("site",site.name());
        return mark;
    }
    boolean matches(CompoundTag mark){
        return mark.hasUUID("run")&&batch.equals(mark.getUUID("run"))&&
                (escort()?!mark.contains("site"):site.name().equals(mark.getString("site")));
    }
}
