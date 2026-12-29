package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import static cn.crownatlas.Relief.SEA;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/** Inspect the actual blocks, including timber and gravel foundations,
 * across the whole rotated plot. Every dry part must have a face-connected
 * path to a supporting block. Lily pads are the sole floating vegetation. */
final class AtlasSmokeShoals {
    private AtlasSmokeShoals(){}
    private static final int WIDTH=41,AREA=WIDTH*WIDTH,LAYERS=19;
    static void visit(ServerLevel world,AtlasSmokeViews.View view){
        if(!view.name().startsWith("shoal_"))return;
        int id=Integer.parseInt(view.name().substring(6));
        LakeSpot s=LakeSpot.ALL[id-1];
        var pos=new BlockPos.MutableBlockPos();
        int lights=0,unstable=0,broken=0,dry=0,high=0;
        String detail="";
        int[] queue=new int[AREA*LAYERS];
        boolean[] unchecked=new boolean[queue.length];
        int put=0;
        for(int i=0;i<AREA;i++){
            int u=i%WIDTH-20,v=i/WIDTH-20;
            int x=s.x(u,v),z=s.z(u,v);
            int bed=Atlas.at(x,z).bed(),top=s.bed(u,v,bed);
            for(int y=bed+1;y<=min(top,SEA-1);y++){
                var block=world.getBlockState(pos.set(x,y,z));
                if(block.isAir()||block.is(Blocks.WATER))broken++;
            }
            var base=world.getBlockState(pos.set(x,SEA,z));
            boolean foot=!base.isAir()&&base.getFluidState().isEmpty();
            for(int layer=0;layer<LAYERS;layer++){
                int y=SEA+1+layer,k=layer*AREA+i;
                var block=world.getBlockState(pos.set(x,y,z));
                if(block.isAir())continue;
                if(!block.canSurvive(world,pos)){
                    unstable++;
                    if(detail.isEmpty())detail=" unstable="+u+","+layer+","+v+"/"+block;
                }
                if(block.getLightEmission()>0)lights++;
                dry++;high=max(high,layer+1);
                if(layer==0&&(foot||block.is(Blocks.LILY_PAD)))queue[put++]=k;
                else unchecked[k]=true;
            }
        }
        int[] offsets={1,-1,WIDTH,-WIDTH,AREA,-AREA};
        for(int read=0;read<put;read++){
            int here=queue[read];
            for(int off:offsets){
                int k=here+off;
                if(k<0||k>=unchecked.length||!unchecked[k])continue;
                if(abs(off)==1&&here/WIDTH!=k/WIDTH||abs(off)==WIDTH&&here/AREA!=k/AREA)continue;
                unchecked[k]=false;queue[put++]=k;
            }
        }
        if(put!=dry)for(int k=0;k<unchecked.length;k++)if(unchecked[k]){
            int u=k%WIDTH-20,v=k%AREA/WIDTH-20;
            detail+=" loose="+u+","+k/AREA+","+v+"/"+world.getBlockState(pos.set(s.x(u,v),SEA+1+k/AREA,s.z(u,v)));
            break;
        }
        int px=(int)floor(view.x()),pz=(int)floor(view.z());
        boolean wet=true;
        for(int h=0;h<5;h++)wet&=world.getFluidState(pos.set(px,SEA-h,pz)).is(FluidTags.WATER);
        boolean pass=wet&&dry>=16&&high>=3&&unstable==0&&put==dry&&broken==0&&lights==(id<=6?1:0);
        log("SHOAL id="+id+" pass="+pass+" blocks="+dry+" height="+high+" lights="+lights+
                " water="+wet+" unstable="+unstable+" loose="+(dry-put)+" hollow="+broken+detail);
    }
}
