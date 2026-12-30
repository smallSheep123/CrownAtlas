package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import static cn.crownatlas.CoastGulls.*;
import static cn.crownatlas.PortGulls.*;
import static cn.crownatlas.PortGullClient.*;
import static java.lang.Math.*;

/** Outside the two working piers. PortGullClient owns the world, water,
 * day, and render hooks. There are no extra entity or input listeners. */
final class CoastGullClient {
    private CoastGullClient(){}
    private static final class Gull {
        final Pose before=new Pose(),now=new Pose(),frame=new Pose();
        boolean clear;
    }
    private static final Gull[] pair={new Gull(),new Gull()};
    private static ClientLevel world;
    private static Bank bank;
    private static CoastGulls flight;
    private static Windship vessel;
    private static boolean sight;
    private static double opacity,company;

    static void clear(){
        if(bank==null)return;
        world=null;bank=null;flight=null;vessel=null;sight=false;opacity=0;
        for(var gull:pair)gull.clear=false;
    }
    private static boolean exposed(ClientLevel level,Vec3 eye,Bank b){
        if(top(level,(int)floor(eye.x),(int)floor(eye.z))>=eye.y)return false;
        // Old worlds without the island (or a missing perch) stay empty.
        var cap=loaded(level,b.x(),b.z());
        if(cap==null||top(level,b.x(),b.z())!=b.y()-1)return false;
        var pos=new BlockPos(b.x(),b.y()-1,b.z());
        return cap.getBlockState(pos).isSolidRender(level,pos)&&
                water(level,b.x()+b.vx()*14,b.z()+b.vz()*14);
    }
    private static boolean clearBelow(ClientLevel level,Bank b,Pose p){
        int x=(int)floor(b.x(p)),z=(int)floor(b.z(p));
        if(p.y<64.9)return water(level,x,z);
        return top(level,x,z)<=p.y-.99;
    }
    static void tick(ClientLevel level,Vec3 eye,int clock,boolean inner){
        if(world!=level)clear();
        if(inner||abs(eye.z)<11000){clear();return;}
        if(bank==null&&clock%10!=0)return;
        float rain=level.getRainLevel(1),thunder=level.getThunderLevel(1);
        double day=light(level.getDayTime(),0,0);
        if(day<=0){clear();return;}
        var here=near(eye.x,eye.z);
        if(here==null){clear();return;}
        boolean fresh=here!=bank;
        if(fresh){
            clear();world=level;bank=here;flight=new CoastGulls(bank);
        }
        if(fresh||clock%6==0){
            sight=exposed(level,eye,bank);
            vessel=observe(level,eye.x,eye.z,74);
        }
        if(vessel!=null&&vessel.isRemoved())vessel=null;
        opacity+=max(-.12,min(.06,(sight?day*(1-.16*rain):0)-opacity));
        if(opacity<=0){clear();return;}
        company=CoastGulls.pair(rain,thunder);
        long time=level.getGameTime();
        boolean feet=eye.distanceToSqr(bank.x()+.5,bank.y()+.17,bank.z()+.5)<2.3*2.3;
        flight.step(time,rain,thunder,feet);
        for(int i=0;i<pair.length;i++){
            var gull=pair[i];
            boolean sync=!gull.clear;
            if(i!=0&&company<=0){gull.clear=false;continue;}
            gull.before.between(gull.now,gull.now,0);
            flight.sample(gull.now,i!=0,time);
            if(sync)gull.before.between(gull.now,gull.now,0);
            gull.clear=clearBelow(level,bank,gull.now);
        }
    }
    static void draw(RenderLevelStageEvent e){
        if(bank==null||opacity<=0)return;
        var mc=Minecraft.getInstance();
        if(world!=mc.level||mc.player==null||vessel!=null&&(vessel.alert()!=0||vessel.hook()!=0||vessel.drill()))return;
        var eye=e.getCamera().getPosition();var look=e.getCamera().getLookVector();
        boolean guard=mc.player.isUsingItem()||mc.player.swinging||vessel!=null&&!vessel.mooring();
        float partial=e.getPartialTick(),light=.15f+.85f*world.getSkyDarken(partial);
        boolean rendered=false;
        for(int i=0;i<pair.length;i++){
            var gull=pair[i];
            if(!gull.clear)continue;
            var p=gull.frame;
            p.between(gull.before,gull.now,partial);
            double x=bank.x(p),z=bank.z(p),dx=x-eye.x,dy=p.y-eye.y,dz=z-eye.z;
            double forward=look.x()*dx+look.y()*dy+look.z()*dz;
            if(forward< -1)continue;
            double d=sqrt(dx*dx+dy*dy+dz*dz);
            double alpha=opacity*fade(d)*(i==0?1:company);
            if(guard)alpha*=CoastGulls.guard(d,forward);
            if(alpha<.025)continue;
            if(vessel!=null){
                var f=vessel.frame();
                if(inSails(f.u(x,z),f.v(x,z),p.y))continue;
            }
            PortGullModel.draw(e.getPoseStack(),dx,dy,dz,bank.heading(p.yaw),p,bank.hand(),
                    light,alpha,d,i==0?WEST:GLIDER);
            rendered=true;
        }
        if(rendered)PortGullModel.flush();
    }
}
