package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.*;
import static java.lang.Math.*;

/** Ship-side geology. All coordinates are cut against the old water and bed.
 * The approach and turning basins stay outside the entire survey rectangle,
 * including every submerged toe. No fluid, lighting or entity ticks required. */
final class LandfallPainter {
    private LandfallPainter(){}
    static void paint(Painter p){
        int mx=p.x0+8,mz=p.z0+8;
        if(abs(mz)<9500&&mx<11000)return;
        for(var s:Offing.ALL){
            if(abs(s.x-mx)>s.rx+8||abs(s.z-mz)>s.rz+8)continue;
            int minX=max(p.x0,s.x-s.rx),maxX=min(p.x0+15,s.x+s.rx);
            int minZ=max(p.z0,s.z-s.rz),maxZ=min(p.z0+15,s.z+s.rz);
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
                var c=p.cell(x,z);
                if(!c.water()||c.road()||c.span()||c.spur()||c.quay()||c.reserved())continue;
                int u=(x-s.x)*s.dx+(z-s.z)*s.dz,v=(z-s.z)*s.dx-(x-s.x)*s.dz;
                int top=s.floorAt(u,v,c.bed());
                if(top<=c.bed())continue;
                column(p,s,x,z,u,v,top,c.bed());
            }
            if(s.detail!=Landfall.Detail.NONE||s.kind==Landfall.Kind.FIR)
                LandfallWorks.decorate(p,s);
        }
    }
    private static void column(Painter p,Landfall s,int x,int z,int u,int v,int top,int bed){
        boolean basalt=s.kind==Landfall.Kind.BASALT||s.kind==Landfall.Kind.CONE;
        boolean sand=s.kind==Landfall.Kind.STRAND||s.kind==Landfall.Kind.OCHRE||s.kind==Landfall.Kind.ARCHIPELAGO||s.kind==Landfall.Kind.CROWN;
        boolean north=s.z<0&&!basalt;
        int h=top-SEA;
        int seed=hash(371+s.id,x,z);
        double weather=noise(853,x,z,4.8);
        Block base=basalt?BLACKSTONE:sand?SANDSTONE:north?DEEPSLATE:TUFF;
        if(h<1){
            p.solid(x,bed+1,top-1,z,base);
            Block skin=h>=-5&&sand?(weather>-.23?SAND:GRAVEL):
                    h>=-3&&weather>.32?MOSSY_COBBLESTONE:weather<-.12?GRAVEL:base;
            p.set(x,top,z,skin);
            return;
        }
        p.solid(x,bed+1,SEA-1,z,base);
        int step=(int)floor((s.style<0?-u:u)*.16+1.24*weather+.088*v);
        int edge=(int)floor(2+1.31*weather);
        int cut=s.notch(u,v);
        for(int y=SEA+cut;y<=top;y++){
            int dy=y-SEA,band=floorMod(dy+step+s.id,12);
            Block rock;
            if(dy<=edge){
                if(sand)rock=dy==h&&weather>-.2?SAND:dy==h?GRAVEL:SANDSTONE;
                else rock=weather>.04&&!basalt?MOSSY_COBBLESTONE:base;
            }else rock=switch(s.kind){
                case SLATE,FANG,FIR,ICE -> {
                    int seam=floorMod(dy+(s.kind==Landfall.Kind.SLATE?2*step:step),9);
                    if(s.kind==Landfall.Kind.ICE&&dy>=h-1&&weather-.22*v>-1)yield SNOW_BLOCK;
                    if(s.kind==Landfall.Kind.FANG&&dy>h-4&&dy>s.rise*.44&&weather>.29)
                        yield dy==h?CALCITE:DIORITE;
                    yield seam==0?TUFF:seam>=7?ANDESITE:weather>.17?COBBLESTONE:STONE;
                }
                case SALT -> {
                    int stratum=floorMod(dy+step/2,9);
                    yield stratum==0?DIORITE:stratum<=2?CALCITE:
                            dy==h&&weather>.21?CALCITE:weather>-.27?DRIPSTONE_BLOCK:STONE;
                }
                case STRAND -> dy==h?(weather<-.31?GRAVEL:SAND):SANDSTONE;
                case OCHRE,ARCHIPELAGO,CROWN -> band<=1?(band==0?ORANGE_TERRACOTTA:TERRACOTTA):
                        weather<-.22?RED_SANDSTONE:SANDSTONE;
                case SHEAR,RIFT -> north?(band<2?TUFF:weather>.17?STONE:ANDESITE):
                        (band<2?TERRACOTTA:weather>.17?RED_SANDSTONE:SANDSTONE);
                case TWIN -> north?(band<2?DEEPSLATE:weather>.18?TUFF:STONE):band==1?TUFF:band==0?TERRACOTTA:weather<-.13?STONE:DRIPSTONE_BLOCK;
                case BASALT -> {
                    int joint=hash(93,Math.floorDiv(u,3),Math.floorDiv(v,3));
                    yield (joint&7)==0?BLACKSTONE:(joint&3)==0?SMOOTH_BASALT:BASALT;
                }
                case CONE -> {
                    double r=hypot((double)u/(s.a-4),(double)v/(s.b-4));
                    if(r<.53&&band<=2&&dy>3&&weather>-.09)yield band==0?RED_TERRACOTTA:RED_NETHER_BRICKS;
                    yield weather>.11?BLACKSTONE:band<=3?BASALT:SMOOTH_BASALT;
                }
            };
            p.set(x,y,z,rock);
        }
        if(s.kind==Landfall.Kind.FIR&&h>=3&&h>=s.height(u,v-1)-1){
            p.set(x,top,z,weather<-.31?PODZOL:GRASS_BLOCK);
            if((seed&7)==2)p.set(x,top+1,z,FERN);
        }else if(s.kind==Landfall.Kind.SLATE&&h>7&&v>2&&weather>-.17){
            p.set(x,top+1,z,SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS,1+((seed>>>8)&1)));
        }else if((s.kind==Landfall.Kind.OCHRE||s.kind==Landfall.Kind.ARCHIPELAGO)&&h>2&&(seed&63)==0){
            p.set(x,top,z,COARSE_DIRT);
            p.set(x,top+1,z,DEAD_BUSH);
        }
    }
}
