package cn.crownatlas;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static cn.crownatlas.SoundingWire.Step.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** A new voyage from the departure pier. No edits to a save or vessel,
 * no elapsed-time skips. Use only the player's helm, board and lead line. */
final class AtlasSmokeShoal {
    // Give the resting hand (-1.5,-5) room, then cross ahead of the
    // forward mast and of the lookout at (2.5,6.5).
    private static final double[][] AISLE={{-2.83,-7.1},{-2.83,-2.4},{-1.48,.25},{-1.48,7.74}};
    private int step;
    private int stage,age,foam,depth;
    private long cast;
    private float heading;
    private VesselCourse held;
    private CompletableFuture<Integer> serverBottom;
    private void next(int step,VesselCourse c){
        stage=step;age=0;
        log("SHOAL_STEP "+stage+" s="+c.progress()+" xz="+c.x()+","+c.z()+" yaw="+c.yaw()+" rudder="+c.rudder());
    }
    private static double offset(VesselCourse c){
        var p=SailingLane.between(c.from(),c.to()).at(c.progress());
        return hypot(c.x()-p.x(),c.z()-p.z());
    }
    private static void face(Minecraft mc,double yaw,double pitch){
        var p=mc.player;p.setYRot((float)yaw);p.setYHeadRot((float)yaw);p.setXRot((float)pitch);
    }
    private static void use(Minecraft mc){
        mc.options.keyUse.setDown(true);
        KeyMapping.click(mc.options.keyUse.getKey());
    }
    boolean tick(Minecraft mc,Windship ship,VesselCourse c,AtlasSmokeHelm helm){
        var p=mc.player;
        check(++age<480,"shoal stage="+stage+" at="+p.position()+" course="+c+" line="+AtlasSmokeSounding.message());
        AtlasSmokeSounding.release(mc);
        check(ship.aboard(p)&&!p.isInWaterOrBubble(),"lost deck");
        if(held!=null&&stage<=14)check(held.equals(c),"anchor drift "+c);
        var b=Shoal.SALT;
        var sea=StormSail.TIDE.shoal();
        if(sea!=null&&sea.site==b)foam=max(foam,sea.foam);
        double dx=b.x+.5-p.getX(),dz=b.z+.5-p.getZ();
        face(mc,toDegrees(atan2(-dx,dz)),toDegrees(atan2(p.getEyeY()-64,hypot(dx,dz))));
        var m=AtlasSmokeSounding.message();
        if(m!=null)check(m.step()!=ABORT,"lead rejected");
        switch(stage){
            case 0 -> {
                check(!c.manual()&&!c.anchor()&&offset(c)<.01,"failed automatic passage");
                if(c.progress()>284){helm.board(mc);next(1,c);}
            }
            case 1 -> {
                if(c.progress()>=313.5&&helm.clicked(mc,HELM))next(2,c);
            }
            case 2 -> {
                if(c.manual()&&age>=5){
                    heading=c.yaw();
                    helm.key(mc,GLFW_KEY_LEFT,GLFW_PRESS);next(3,c);
                }
            }
            case 3 -> {
                check(c.manual()&&!c.atRisk(),"left helm lost");
                if(c.rudder()<0&&heading-c.yaw()>34.5){
                    helm.key(mc,GLFW_KEY_LEFT,GLFW_RELEASE);
                    helm.key(mc,GLFW_KEY_RIGHT,GLFW_PRESS);next(4,c);
                }
            }
            case 4 -> {
                check(c.manual()&&!c.atRisk(),"right helm lost");
                if(age>=22&&c.rudder()>0){
                    helm.key(mc,GLFW_KEY_RIGHT,GLFW_RELEASE);next(5,c);
                }
            }
            case 5 -> {
                if(age>=5&&c.rudder()==0&&helm.clicked(mc,HOLD))next(6,c);
            }
            case 6 -> {
                check(c.manual(),"stopped without captain");
                if(c.anchor()&&c.speed()==0&&c.helm()==0&&helm.clicked(mc,RELEASE))next(7,c);
            }
            case 7 -> {
                if(c.manual()||age<10)break;
                check(c.speed()==0&&c.anchor()&&offset(c)>15,"false stop");
                held=c;helm.board(mc);next(8,c);
            }
            case 8 -> {
                if(mc.screen==null&&age>8&&helm.walk(mc,ship,AISLE[step][0],AISLE[step][1])){
                    if(++step==AISLE.length)next(9,c);
                }
            }
            case 9 -> {
                if(age>9&&helm.walk(mc,ship,3.08,7.70))next(10,c);
            }
            case 10 -> {
                if(age>16&&sea!=null&&sea.site==b&&foam>0&&helm.photo(mc,"shoal_comb")){
                    check(Sounding.station(ship.frame(),p.getX(),p.getZ())==1,"not on port bow");
                    log("SHOAL_COMB peak="+foam+" probes="+sea.probes+" offset="+offset(c));
                    next(11,c);
                }
            }
            case 11 -> {
                face(mc,ship.getYRot()-61,35);
                mc.options.keyShift.setDown(true);
                if(age>12&&p.isShiftKeyDown()&&p.onGround()){use(mc);next(12,c);}
            }
            case 12 -> {
                mc.options.keyShift.setDown(true);face(mc,ship.getYRot()-61,35);
                if(m==null)break;
                check(m.side()==1&&(m.step()==SINK||m.step()==READY),"wrong lead side");
                if(serverBottom==null){
                    int x=(int)floor(m.x()),z=(int)floor(m.z());
                    check(b.crest(x,z),"missed bar "+x+","+z);
                    var server=mc.getSingleplayerServer();var id=p.getUUID();
                    serverBottom=CompletableFuture.supplyAsync(()->{
                        var l=server.getPlayerList().getPlayer(id).serverLevel();
                        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
                        check(chunk!=null,"missing sounding chunk");
                        int d=0;
                        while(d<64&&chunk.getFluidState(new net.minecraft.core.BlockPos(x,63-d,z)).isSource())d++;
                        return d;
                    },server);
                    cast=m.stamp();
                    log("SHOAL_CAST xz="+x+","+z+" stamp="+cast);
                }
                if(m.step()==READY&&age>21&&serverBottom.isDone()){use(mc);next(13,c);}
            }
            case 13 -> {
                if(m==null||m.step()!=RESULT||age<8)break;
                depth=serverBottom.join();
                check(m.stamp()==cast&&!m.paid()&&m.depth()==depth&&depth>=3&&depth<=5&&
                        (Sounding.near(depth,m.advice())||m.advice()==Sounding.Advice.SHOAL&&m.ahead()>=3&&m.ahead()<=5),
                        "false or missing warning "+m+" water="+depth);
                if(helm.photo(mc,"shoal_lead")){
                    log("SHOAL_LEAD depth="+depth+" warning="+m.advice()+" ahead="+m.ahead()+" wage="+m.paid());
                    next(14,c);
                }
            }
            case 14 -> {
                if(age==10)helm.board(mc);
                if(age>19&&helm.clicked(mc,RESUME))next(15,c);
            }
            case 15 -> {
                if(age>9&&!c.anchor()&&c.speed()>0){
                    check(!c.manual(),"automatic recovery lost");
                    helm.board(mc);next(16,c);
                }
            }
            case 16 -> {
                face(mc,ship.getYRot(),8);
                check(!c.anchor()&&!c.manual(),"blocked recovery");
                if(age>20&&offset(c)<.04&&c.speed()>.4&&mc.screen==null&&helm.photo(mc,"shoal_return")){
                    next(17,c);return true;
                }
            }
        }
        return false;
    }
    void verify(VesselCourse c){
        check(stage==17&&foam>0&&depth>0&&c.progress()>held.progress()+20&&offset(c)<.1,"recovery not complete");
        log("SHOAL_SALT_OK wheel=both captain=true depth="+depth+" stopped="+held.progress()+
                " return="+c.progress()+" gap="+offset(c)+" foam="+foam+" paid=0");
    }
}
