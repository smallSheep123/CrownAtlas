package cn.crownatlas;

import net.minecraft.core.BlockPos;

/** An oral direction along one road, never a survey, pin or army report.
 * The pass is the public road above the flats, not the fighting ground. */
final class CairnGuide {
    enum Change { NONE, START, PASS, GATE, CANCEL }
    record Turn(BlockPos pointer,int metres,boolean pastPass){}
    private static final int FROM=123,TO=134,PASS_X=11460,PASS_Z=7999;
    private final ChartTrail trail;
    private Turn turn;
    private int lastX,lastZ,afterPass;

    CairnGuide(ChartTrail trail){this.trail=trail;}
    static boolean serves(CoachMotion.Service line){return line!=null&&line.from()==FROM&&line.to()==TO;}
    Turn current(){return turn;}
    void clear(){turn=null;}
    private ChartTrail.Step road(int x,int z){
        return trail.toDriver(x,z,RegionalRoads.at(FROM,Routes.E),CoachMotion.station(TO,FROM),14);
    }
    Change ask(CoachMotion.Service line,int x,int z){
        if(!serves(line))return Change.NONE;
        var stop=CoachMotion.station(FROM,TO);
        if(stop==null||Math.hypot(x+.5-stop.x(),z+.5-stop.z())>11)return Change.NONE;
        if(turn!=null){clear();return Change.CANCEL;}
        var pass=road(PASS_X,PASS_Z);
        var start=road(x,z);
        if(pass==null||start==null||start.metres()<=pass.metres())return Change.NONE;
        afterPass=pass.metres();
        lastX=x;lastZ=z;
        turn=new Turn(start.pointer(),start.metres()-afterPass,false);
        return Change.START;
    }
    Change tick(int x,int z,boolean interrupted){
        if(turn==null)return Change.NONE;
        if(interrupted){clear();return Change.NONE;}
        if(lastX==x&&lastZ==z)return Change.NONE;
        lastX=x;lastZ=z;
        var here=CoachMotion.station(FROM,TO);
        var end=CoachMotion.station(TO,FROM);
        // Keep to the two stands, not their streets through town. Leaving
        // the lane, even for a shortcut, retires the bearing for good.
        if(x+.5<here.x()-14||x+.5>end.x()+6){clear();return Change.NONE;}
        if(Math.hypot(x+.5-end.x(),z+.5-end.z())<6){clear();return Change.GATE;}
        var step=road(x,z);
        if(step==null){clear();return Change.NONE;}
        boolean crossed=!turn.pastPass()&&step.metres()<=afterPass;
        boolean past=turn.pastPass()||crossed;
        turn=new Turn(step.pointer(),step.metres()-(past?0:afterPass),past);
        return crossed?Change.PASS:Change.NONE;
    }
}
