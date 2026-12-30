package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** A server-side witness at the Green inn while the camera stays in the bakery.
 * No chunk tickets, schedule calls, actor updates or clock changes. */
final class AtlasSmokeLodgeWitness {
    private static final String ID="household/green/1";
    private static final BlockPos BED=new BlockPos(-25,87,18);
    private final HouseholdPlan inn=new HouseholdPlan(0);
    private final UUID identity;
    private int actor=-1,up,down,ascent,descent,slept,back,wait;
    private boolean woke;
    private volatile boolean sleeping,returned;
    private double farthest;
    private Vec3 last;

    AtlasSmokeLodgeWitness(ServerPlayer p){
        identity=Wayfarer.stableId(p.serverLevel(),ID);
        check(ID.equals(inn.id)&&inn.lot.x()==-18&&inn.lot.z()==19&&inn.floor==82,
                "wrong Green inn");
    }
    boolean sleeping(){return sleeping;}
    boolean returned(){return returned;}

    private void steps(Wayfarer w,Vec3 at,boolean night){
        double stride=at.subtract(last).horizontalDistance(),rise=at.y-last.y;
        check(stride<.5&&abs(rise)<.61,"innkeeper skipped a step "+last+" -> "+at);
        if(at.y<82.25||at.y>86.75)return;
        check(at.x>=-20.65&&at.x<=-14.25&&abs(at.z-14.5)<.36,"missed the inn stairs "+at);
        if(w.activity()!=WALK||stride<.005)return;
        int band=(int)floor(at.y-82);
        if(night){
            ascent++;
            up|=1<<band;
        }else if(woke){
            descent++;
            down|=1<<band;
        }
    }
    private boolean onDuty(Wayfarer w){
        if(w.activity()!=WORK||w.isSleeping())return false;
        for(var stop:inn.circuit){
            if(stop.task()!=HouseholdPlan.Task.TABLE&&stop.task()!=HouseholdPlan.Task.COUNTER)continue;
            if(w.distanceToSqr(stop.feet().x(),inn.floor,stop.feet().z())<.27)return true;
        }
        return false;
    }
    void sample(ServerPlayer p){
        var l=p.serverLevel();
        double gap=sqrt(p.distanceToSqr(inn.lot.x()+.5,inn.floor,inn.lot.z()+.5));
        boolean night=!HouseholdPlan.daytime(l.getDayTime());
        if(!(l.getEntity(identity) instanceof Wayfarer w)){
            check(actor<0&&!night,"innkeeper absent, range="+gap);return;
        }
        check(gap<64&&l.isPositionEntityTicking(w.blockPosition())&&l.isPositionEntityTicking(BED)&&
                l.isPositionEntityTicking(BED.east()),"inn beyond active range "+gap);
        farthest=max(farthest,gap);
        if(actor<0){
            actor=w.getId();
            for(int i=0;i<5;i++){
                var stair=new BlockPos(-16-i,82+i,14);
                check(l.isPositionEntityTicking(stair)&&l.getBlockState(stair).is(BlockTags.STAIRS),
                        "missing live stair "+stair);
            }
            log("VILLAGE_LODGE actor="+actor+" at="+w.position()+" range="+gap+" stairs=5");
        }
        check(actor==w.getId()&&w.isAlive()&&!w.busy()&&ID.equals(w.identity()),"innkeeper replaced or talking");
        var head=l.getBlockState(BED);var foot=l.getBlockState(BED.east());
        check(head.is(Blocks.BLUE_BED)&&head.getValue(BedBlock.PART)==BedPart.HEAD&&
                foot.is(Blocks.BLUE_BED)&&foot.getValue(BedBlock.PART)==BedPart.FOOT,"missing blue inn bed");
        var at=w.position();
        boolean occupied=head.getValue(BedBlock.OCCUPIED);
        if(w.isSleeping()){
            check(!woke&&occupied&&w.activity()==REST&&w.getSleepingPos().filter(BED::equals).isPresent()&&
                    last!=null&&BED.closerToCenterThan(last,2)&&BED.closerToCenterThan(at,2),"invalid inn sleep");
            if(++slept==1){
                check(night&&up==31&&ascent>=26,"incomplete climb "+up+"/"+ascent);
                log("VILLAGE_LODGE_SLEEP occupied=true actor="+actor+" bed="+BED+" climb="+ascent);
            }
            sleeping=slept>=24;
        }else{
            check(!occupied,"blue bed remained occupied");
            if(!woke&&slept>0){
                check(!night&&sleeping&&BED.closerToCenterThan(at,2),"invalid inn wake "+at);
                sleeping=false;woke=true;
                log("VILLAGE_LODGE_WAKE occupied=false actor="+actor+" slept="+slept+" at="+at);
            }else if(last!=null)steps(w,at,night);
            if(woke&&!returned&&onDuty(w)&&++back>=6){
                check(down==31&&descent>=26,"incomplete descent "+down+"/"+descent);
                returned=true;
            }
        }
        if((night&&!sleeping||woke&&!returned)&&++wait%120==0)
            log("VILLAGE_LODGE_WAIT night="+night+" at="+at+" activity="+w.activity()+" up="+up+" down="+down);
        last=at;
    }
    void verify(ServerPlayer p){
        var l=p.serverLevel();
        check(woke&&returned&&!sleeping&&farthest>48&&farthest<64&&l.getEntity(identity) instanceof Wayfarer w&&
                w.getId()==actor&&!w.isSleeping()&&l.isPositionEntityTicking(BED)&&
                !l.getBlockState(BED).getValue(BedBlock.OCCUPIED),"incomplete upstairs witness");
        log("VILLAGE_LODGE_OK upstairs=true sleep=true wake=true back=true same=true actor="+actor+
                " up="+ascent+" down="+descent+" slept="+slept+" farthest="+farthest);
    }
}
