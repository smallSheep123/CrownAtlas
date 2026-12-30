package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BridgeLane.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Four transient reservations shared by the travellers on the wetland
 * road. No additional entities, broad-phase scans or timetable records. */
final class BridgeWalk {
    private static final class Row {
        int id,attempt,idle,retry;
        Vec3 at;
        Bay bay;
        boolean turning,following,east;
        void reset(){
            bay=null;attempt=idle=retry=0;turning=following=false;
        }
    }
    private final Row[] rows=new Row[ThroughWay.NUMBER+1-PilgrimWay.COUNT];
    private PackRoad.Step step;
    private int phase=-1;
    BridgeWalk(){for(int i=0;i<rows.length;i++)rows[i]=new Row();}
    void track(int number,Wayfarer npc,boolean east){
        var row=rows[number-PilgrimWay.COUNT];
        if(npc==null||!npc.isAlive()||!inside(npc.getX(),npc.getZ())){
            if(row.at!=null){row.at=null;row.reset();}
            return;
        }
        if(row.id!=npc.getId()){row.reset();row.id=npc.getId();}
        row.at=npc.position();row.east=east;
    }
    boolean advance(ServerLevel level,int number,Wayfarer actor,StreetLifeGround gait,boolean east,PilgrimWay.Point goal){
        var row=rows[number-PilgrimWay.COUNT];
        if(row.at==null)return false;
        var train=PackTrain.present(level);
        if(train==null||abs(train.actor().getX()-row.at.x)>17)return file(level,row,actor,gait,goal);
        if(phase!=train.phase()){
            phase=train.phase();
            step=PackRoad.at(phase,0,0);
        }
        var front=step.guide();var here=row.at;
        double d=along(front,here.x,here.z),offset=across(front,here.x,here.z);
        if(abs(offset)>3.2||abs(train.actor().getY()-here.y)>3.2){
            row.reset();return false;
        }
        if(step.east()==east){
            if(!follows(d)){row.reset();return false;}
            if(!row.following){row.reset();gait.stop(actor);row.following=true;}
            double gap=along(front,step.mule().x(),step.mule().z())-d;
            // Include a helper walking behind the mule, and the walker
            // immediately ahead of us, rather than steering into either.
            for(var o:rows)if(o!=row&&o.at!=null)gap=ahead(front,here,o.at,gap);
            for(var p:NearbyPlayers.around(level,here.x,here.z))if(!p.isSpectator())gap=ahead(front,here,p.position(),gap);
            move(level,row,actor,gait,goal.x(),goal.z(),speed(gap));return true;
        }
        if(!meets(d)&&row.bay==null)return file(level,row,actor,gait,goal);
        if(row.bay==null){
            if(row.attempt==0&&row.retry==0)gait.stop(actor);
            if(row.retry>0){row.retry--;rest(actor);return true;}
            reserve(level,row,gait,d,offset);
            if(row.bay==null){rest(actor);return true;}
        }
        var bay=row.bay;
        // Wait for both saddlebags. The handler being past is not enough.
        if(d<=-TRAIN-1.8){
            if(hypot(here.x-bay.x(),here.z-bay.z())<.17){row.reset();return false;}
            // Do not cut between the last bag and its escort.
            if(hypot(here.x-bay.edgeX(),here.z-bay.edgeZ())<.20){
                for(var o:rows)if(o!=row&&o.at!=null&&o.following&&coming(front,bay,o.at)){
                    rest(actor);return true;
                }
                for(var p:NearbyPlayers.around(level,here.x,here.z))if(!p.isSpectator()&&abs(p.getY()-here.y)<1.7&&coming(front,bay,p.position())){
                    rest(actor);return true;
                }
            }
            move(level,row,actor,gait,bay.x(),bay.z(),.085);
            return true;
        }
        if(!row.turning&&hypot(here.x-bay.x(),here.z-bay.z())<.155)row.turning=true;
        if(!row.turning)move(level,row,actor,gait,bay.x(),bay.z(),.111);
        else if(hypot(here.x-bay.edgeX(),here.z-bay.edgeZ())>.055){
            move(level,row,actor,gait,bay.edgeX(),bay.edgeZ(),.099);
        }else{
            rest(actor);
            var back=step.mule();
            double x=d>0?front.x():back.x(),z=d>0?front.z():back.z();
            float yaw=(float)toDegrees(atan2(here.x-x,z-here.z));
            actor.setYRot(Mth.approachDegrees(actor.getYRot(),yaw,7));
            actor.getLookControl().setLookAt(x,train.actor().getY()+1.25,z,10,4);
        }
        return true;
    }
    // A courier can catch the slower walker well before the mule comes
    // into sight. Keep their order until the planks widen on the bank.
    private boolean file(ServerLevel level,Row row,Wayfarer npc,StreetLifeGround gait,PilgrimWay.Point goal){
        double x=goal.x()-row.at.x,z=goal.z()-row.at.z,d=hypot(x,z),gap=5.3;
        if(d>.2)for(var o:rows)if(o!=row&&o.at!=null&&o.east==row.east){
            double u=o.at.x-row.at.x,v=o.at.z-row.at.z;
            double ahead=(x*u+z*v)/d;
            if(ahead>0&&ahead<gap&&abs(x*v-z*u)<d*1.08)gap=ahead;
        }
        if(gap>=5.3){row.reset();return false;}
        if(!row.following){row.reset();gait.stop(npc);row.following=true;}
        double regular=switch(npc.role()){case COURIER->.82;case HERB->.56;default->.72;};
        double pace=gap<=1.31?0:min(normal(regular),.012+(gap-1.31)*.024);
        move(level,row,npc,gait,goal.x(),goal.z(),pace);return true;
    }
    private static boolean coming(PackRoad.Mark front,Bay bay,Vec3 at){
        double x=at.x-bay.x(),z=at.z-bay.z();
        double d=x*front.dx()+z*front.dz();
        return d> -3&&d<1.15&&abs(x*front.dz()-z*front.dx())<1.12;
    }
    private static double ahead(PackRoad.Mark front,Vec3 here,Vec3 target,double limit){
        if(abs(here.y-target.y)>1.65)return limit;
        double x=target.x-here.x,z=target.z-here.z;
        double gap=x*front.dx()+z*front.dz();
        return gap>0&&gap<limit&&abs(x*front.dz()-z*front.dx())<.98?gap:limit;
    }
    private boolean taken(ServerLevel level,Row self,double x,double z,double radius){
        for(var o:rows)if(o!=self&&o.at!=null&&abs(o.at.y-self.at.y)<1.65&&
                hypot(o.at.x-x,o.at.z-z)<radius)return true;
        for(var p:NearbyPlayers.around(level,x,z))if(!p.isSpectator()&&abs(p.getY()-self.at.y)<1.65&&
                hypot(p.getX()-x,p.getZ()-z)<radius)return true;
        return false;
    }
    private void reserve(ServerLevel level,Row row,StreetLifeGround gait,double d,double offset){
        // At most two ends of one cross-section per tick. The check also
        // covers the walk from the middle to the refuge, not just the end.
        search:for(int i=0;i<2&&row.attempt<ATTEMPTS;i++){
            var next=bay(phase,d,offset,row.attempt++);
            for(var o:rows)if(o!=row&&conflict(next,o.bay))continue search;
            if(taken(level,row,next.edgeX(),next.edgeZ(),1.06)||
                    taken(level,row,next.x(),next.z(),1.06))continue;
            var here=row.at;
            var centre=gait.probe(level,next.x(),here.y,next.z());
            if(centre==null||abs(centre.y-here.y)>.601)continue;
            double height=centre.y;
            for(int j=1;j<=4;j++){
                double x=next.x()+(next.edgeX()-next.x())*.25*j;
                double z=next.z()+(next.edgeZ()-next.z())*.25*j;
                if(!level.isPositionEntityTicking(BlockPos.containing(x,height,z)))continue search;
                var foot=gait.probe(level,x,height,z);
                if(foot==null||abs(foot.y-height)>.601||abs(foot.y-centre.y)>.601)continue search;
                height=foot.y;
            }
            row.bay=next;row.idle=0;
            return;
        }
        if(row.attempt==ATTEMPTS){row.attempt=0;row.retry=8;}
    }
    private static void rest(Wayfarer npc){
        npc.setActivity(IDLE);
        npc.getMoveControl().setWantedPosition(npc.getX(),npc.getY(),npc.getZ(),0);
    }
    private static boolean closing(Vec3 here,double u,double v,PackRoad.Mark mark,double radius){
        double old=max(abs(here.x-mark.x()),abs(here.z-mark.z()));
        double next=max(abs(u-mark.x()),abs(v-mark.z()));
        return next<radius&&next<old;
    }
    private void move(ServerLevel level,Row row,Wayfarer npc,StreetLifeGround gait,double x,double z,double speed){
        var p=row.at;
        double dx=x-p.x,dz=z-p.z,dist=hypot(dx,dz);
        if(speed==0||dist<.035){rest(npc);return;}
        double q=min(1,.32/dist),u=p.x+dx*q,v=p.z+dz*q;
        // PackTrain brakes for a person in the lane, but a walker must
        // also brake for a stationary handler if admission was very late.
        if(row.bay!=null&&!row.turning&&(closing(p,u,v,step.guide(),.83)||closing(p,u,v,step.mule(),1.18))){
            rest(npc);row.reset();return;
        }
        boolean busy=taken(level,row,u,v,row.bay!=null&&!row.turning?1.12:.91)||!level.isPositionEntityTicking(BlockPos.containing(u,p.y,v));
        var top=busy?null:gait.probe(level,u,p.y,v);
        if(top==null||abs(top.y-p.y)>.601){
            rest(npc);
            if(row.bay!=null&&!row.turning&&++row.idle>=26)row.reset();
            return;
        }
        row.idle=0;
        float yaw=(float)toDegrees(atan2(-dx,dz));
        if(abs(Mth.wrapDegrees(npc.getYRot()-yaw))>32){
            rest(npc);
            npc.setYRot(Mth.approachDegrees(npc.getYRot(),yaw,19));
            return;
        }
        npc.setActivity(WALK);
        npc.getMoveControl().setWantedPosition(x,p.y,z,modifier(speed,dist));
    }
}
