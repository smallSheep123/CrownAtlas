package cn.crownatlas;

import net.minecraft.core.BlockPos;
import static java.lang.Math.*;

/** Short local walks from the cloth seller and from the lake gangway.
 * Waypoints never cross water and grant neither pins nor exploration. */
final class CanvasWalk {
    private CanvasWalk(){}
    private static BlockPos old(boolean bay,int u,int v){
        var h=HarbourPlan.ALL[bay?3:0];
        return new BlockPos(h.x(u,v),0,h.z(u,v));
    }
    private static BlockPos dock(boolean bay,int i){
        var h=LakeSpanLanding.slip(bay);
        return new BlockPos(h.x(i,0),0,h.z(i,0));
    }
    private static final BlockPos[] WHITE={new BlockPos(2046,0,38),old(false,0,169),
            old(false,29,169),old(false,29,203),dock(false,2),dock(false,0)};
    private static final BlockPos[] BAY={dock(true,0),dock(true,2),old(true,29,203),
            old(true,29,169),old(true,0,169),old(true,-27,169),old(true,-27,201),old(true,-24,201)};
    static ChartTrail.Step at(int x,int z){
        if(x>=2037&&x<=2392&&z>=-1&&z<=47)return walk(x,z,WHITE,158,PacketPier.HARBOR);
        if(x>=6547&&x<=6620&&z>=2258&&z<=2353)return walk(x,z,BAY,161,PacketPier.SOUTH);
        return null;
    }
    private static ChartTrail.Step walk(int x,int z,BlockPos[] path,int town,PacketPier dock){
        int n=path.length-1;
        if(hypot(x-path[n].getX(),z-path[n].getZ())<2.5)return null;
        double through=0,best=Double.MAX_VALUE,left=0;
        BlockPos aim=null;
        for(int i=n;i>0;i--){
            var a=path[i-1];var b=path[i];
            double dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ(),d=hypot(dx,dz);
            if(d==0)continue;
            double sx=x-a.getX(),sz=z-a.getZ();
            double t=max(0,min(1,(sx*dx+sz*dz)/(d*d)));
            double gap=hypot(sx-t*dx,sz-t*dz);
            if(gap<best&&gap<=(path==WHITE&&i==1?7:2.9)){
                best=gap;
                double toCorner=hypot(x-b.getX(),z-b.getZ());
                left=through+toCorner;
                aim=toCorner<1.5&&i<n?path[i+1]:b;
            }
            through+=d;
        }
        int m=(int)round(left);
        return aim==null?null:new ChartTrail.Step(town,town,m,m,aim,false,dock);
    }
}
