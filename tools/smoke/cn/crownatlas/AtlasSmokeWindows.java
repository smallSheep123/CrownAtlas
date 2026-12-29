package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.log;

/** An arch can exist in plan and read as a solid wall from the marked
 * shipping lane. Sight lines start at the actual survey eye and continue
 * beyond the far side of each stack. No transit underneath is assumed. */
final class AtlasSmokeWindows {
    private AtlasSmokeWindows(){}
    static void visit(ServerLevel world,AtlasSmokeViews.View v){
        switch(v.name()){
            case "voy_window" -> inspect(world,v,-3092,-17146,2,1.9);
            case "voy_estuary" -> inspect(world,v,5756,15633,3,1.33);
            case "voy_joint" -> {
                inspect(world,v,-12229,17199,0,-7);
                inspect(world,v,-12229,17199,0,7);
            }
        }
    }
    private static void inspect(ServerLevel level,AtlasSmokeViews.View v,int x,int z,int dir,double centre){
        int clear=0,total=0;
        int ux=Routes.DX[dir],uz=Routes.DZ[dir];
        var p=new BlockPos.MutableBlockPos();
        for(int k=-2;k<=2;k++)for(int y=67;y<=71;y++){
            double u=centre+k*.7;
            double dx=x+.5+u*ux-v.x(),dz=z+.5+u*uz-v.z(),dy=y+.5-65.62;
            double length=hypot(dx,dz);
            boolean visible=true;
            for(double dist=0;dist<=length+19;dist+=.2){
                double t=dist/length;
                p.set((int)floor(v.x()+dx*t),(int)floor(65.62+dy*t),(int)floor(v.z()+dz*t));
                if(!level.getBlockState(p).isAir()){visible=false;break;}
            }
            total++;
            if(visible)clear++;
        }
        int xx=x+(int)round(centre)*ux,zz=z+(int)round(centre)*uz;
        boolean lintel=false;
        for(int y=72;y<=96;y++)if(!level.getBlockState(p.set(xx,y,zz)).isAir())lintel=true;
        boolean pass=clear>=20&&lintel;
        log("SEA_WINDOW name="+v.name()+" pass="+pass+" opening="+centre+" visible="+clear+"/"+total+" overhead="+lintel);
    }
}
