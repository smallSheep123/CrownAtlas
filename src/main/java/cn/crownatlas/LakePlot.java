package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.LakeSpot.EDGE;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Rotated, chunk-clipped local coordinates for the freshwater shallows.
 * Paint foundations before all woodwork. Never sample a neighbouring
 * generated chunk or depend on the order in which chunks become live. */
final class LakePlot {
    private final Painter p;
    private final LakeSpot s;
    private final Rotation rotation;
    private LakePlot(Painter p,LakeSpot s){
        this.p=p;this.s=s;
        rotation=switch(s.turn){
            case 1->Rotation.CLOCKWISE_90;
            case 2->Rotation.CLOCKWISE_180;
            case 3->Rotation.COUNTERCLOCKWISE_90;
            default->Rotation.NONE;
        };
    }
    static void paint(Painter p){
        if(!p.intersects(3200,-2500,8900,1600))return;
        for(var site:LakeSpot.ALL){
            if(!p.intersects(site.x-EDGE,site.z-EDGE,site.x+EDGE,site.z+EDGE))continue;
            var patch=new LakePlot(p,site);
            patch.shoal();
            if(!p.intersects(site.x-18,site.z-18,site.x+18,site.z+18))continue;
            switch(site.type){
                case WILLOW->LakeMeadow.willow(patch);
                case REEDS->LakeMeadow.bundles(patch);
                case CHAPEL->LakeRemains.chapel(patch);
                case CAUSEWAY->LakeRemains.causeway(patch);
                case MILL->LakeCraft.mill(patch);
                case WEIR->LakeCraft.weir(patch);
                case SHINGLE->LakeMeadow.pebbles(patch);
                case LILIES->LakeMeadow.lilies(patch);
            }
        }
    }
    private void shoal(){
        boolean reeds=s.type==LakeSpot.Type.LILIES;
        boolean plant=reeds||s.type==LakeSpot.Type.REEDS||s.type==LakeSpot.Type.WILLOW;
        boolean gravel=s.type==LakeSpot.Type.SHINGLE;
        for(int x=max(p.x0,s.x-EDGE);x<=min(p.x0+15,s.x+EDGE);x++)
            for(int z=max(p.z0,s.z-EDGE);z<=min(p.z0+15,s.z+EDGE);z++){
                var c=p.cell(x,z);
                if(!c.water()||c.reserved()||c.road()||c.quay()||c.spur()||c.span())continue;
                int u=s.u(x,z),v=s.v(x,z),top=s.bed(u,v,c.bed());
                if(top<=c.bed())continue;
                int seed=hash(848+s.id,x,z);
                double grain=noise(962-s.id,s.z+v,s.x+u,2.8);
                p.solid(x,c.bed()+1,top-1,z,top<SEA-7?TUFF:ANDESITE);
                Block cap;
                if(top<SEA){
                    cap=grain<-.31?CLAY:s.type==LakeSpot.Type.MILL||grain>.28?SAND:GRAVEL;
                    if(top>=SEA-3&&top<SEA-1&&(seed&7)==0)p.set(x,top+1,z,SEAGRASS);
                    if(plant&&top==SEA-1&&(seed&(reeds?7:31))==4&&(abs(v)>3||abs(u)>9))p.set(x,SEA+1,z,LILY_PAD);
                }else if(plant){
                    cap=top==SEA?SAND:grain<-.16?COARSE_DIRT:GRASS_BLOCK;
                    if(top==SEA&&(abs(u)>8||abs(v)>5||reeds&&(v>0||v< -2))&&(seed&3)!=2&&edge(u,v)){
                        p.solid(x,SEA+1,SEA+1+(reeds?(seed>>>5)%3:(seed>>>4)&1),z,SUGAR_CANE);
                    }else if(top>SEA&&(abs(u)>7||abs(v)>4)&&(seed&3)==0)
                        p.set(x,top+1,z,(seed&15)==4?AZURE_BLUET:GRASS);
                }else cap=gravel?(grain>.09?GRAVEL:ANDESITE):SAND;
                p.set(x,top,z,cap);
            }
    }
    private boolean edge(int u,int v){
        return ground(u+1,v)<-1||ground(u-1,v)<-1||ground(u,v-1)<-1||ground(u,v+1)<-1;
    }
    int ground(int u,int v){
        return s.bed(u,v,p.cell(s.x(u,v),s.z(u,v)).bed())-SEA-1;
    }
    private boolean owns(int u,int v){
        return ((s.x(u,v)-p.x0|s.z(u,v)-p.z0)&~15)==0;
    }
    void set(int u,int y,int v,Block b){set(u,y,v,b.defaultBlockState());}
    void set(int u,int y,int v,BlockState b){
        if(owns(u,v))p.set(s.x(u,v),SEA+1+y,s.z(u,v),b.rotate(rotation));
    }
    void box(int u1,int y1,int v1,int u2,int y2,int v2,Block b){
        for(int u=u1;u<=u2;u++)for(int v=v1;v<=v2;v++)
            if(owns(u,v))for(int y=y1;y<=y2;y++)set(u,y,v,b);
    }
    void pile(int u,int cap,int v,Block b){
        if(!owns(u,v))return;
        int x=s.x(u,v),z=s.z(u,v);
        int start=max(p.cell(x,z).bed(),SEA-1+ground(u,v));
        for(int y=start;y<=SEA+1+cap;y++)p.set(x,y,z,b);
    }
    void bar(int u,int y,int v,int count,boolean alongU,Block log){
        var axis=alongU?Direction.Axis.X:Direction.Axis.Z;
        var state=log.defaultBlockState().setValue(BlockStateProperties.AXIS,axis);
        for(int i=0;i<count;i++)set(u+(alongU?i:0),y,v+(alongU?0:i),state);
    }
}
