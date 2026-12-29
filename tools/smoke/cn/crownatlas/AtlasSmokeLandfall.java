package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import static cn.crownatlas.Relief.SEA;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/** Test the realised chunks, including the submerged continuation of each
 * rock. A projected chart symbol alone cannot satisfy any of these probes. */
final class AtlasSmokeLandfall {
    private AtlasSmokeLandfall(){}
    static void visit(ServerLevel level,AtlasSmokeViews.View view){
        if(!view.name().startsWith("offing_"))return;
        int id=Integer.parseInt(view.name().substring(7));
        var s=Offing.ALL[id-1];
        var pos=new BlockPos.MutableBlockPos();
        int dry=0,foot=0,top=0,cut=0,blocks=0,errors=0;
        String first="";
        for(int u=-s.a;u<=s.a;u++)for(int v=-s.b;v<=s.b;v++){
            int x=s.worldX(u,v),z=s.worldZ(u,v);
            var c=Atlas.at(x,z);
            int bed=c.bed(),y=s.floorAt(u,v,bed);
            if(y<=bed)continue;
            boolean beach=y>SEA;
            if(beach){dry++;top=max(top,y);}
            else foot++;
            int notch=s.notch(u,v);
            if(notch>0)cut++;
            for(int j=bed+1;j<=y;j++){
                pos.set(x,j,z);
                var real=level.getBlockState(pos);
                boolean opening=j>=SEA&&j<SEA+notch;
                boolean open=real.isAir()||!real.getFluidState().isEmpty();
                if(opening!=open){
                    errors++;
                    if(first.isEmpty())first=" first="+x+","+j+","+z+":"+real;
                }
                blocks++;
            }
        }
        int x=(int)floor(view.x()),z=(int)floor(view.z());
        boolean wet=true;
        for(int h=0;h<4;h++)wet&=level.getFluidState(pos.set(x,SEA-h,z)).is(FluidTags.WATER);
        double range=hypot(s.x-x,s.z-z);
        boolean pass=s.id==id&&wet&&range>=64&&range<=132&&errors==0&&dry>0&&foot>0&&top>SEA;
        log("OFFING id="+id+" pass="+pass+" solid="+dry+" shelf="+foot+
                " highest="+top+" notches="+cut+" water="+wet+" distance="+round(range)+
                " blocks="+blocks+" errors="+errors+first);
    }
}
