package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import static net.minecraft.core.Direction.Axis.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static cn.crownatlas.Relief.*;
import static java.lang.Math.*;

/** Dry banks of the three navigable rivers. No bed, fluid or terrain
 * samples are changed. The channel plan is used only as a frame. */
final class RiverBanks {
    private RiverBanks(){}

    static void paint(Painter p){
        int mx=p.x0+8,mz=p.z0+8;
        var river=Outflow.near(mx,mz);
        if(river==null||river.distance(mx,mz)>182)return;
        for(int i=0;i<256;i++){
            var c=p.cells[i];
            if(c.water()||c.y()<SEA||c.y()>=86||c.reserved()||c.span()||c.quay()||
                    c.road()||c.spur()||c.dist()<=70)continue;
            int x=p.x0+(i&15),z=p.z0+(i>>4),v=river.v(x,z);
            if(v<river.head+920||v>river.end-2200)continue;
            int d=river.u(x,z)-centre(river,v);
            if(abs(d)<30||abs(d)>144||!free(x,z))continue;
            int y=c.y();
            if(!p.localState(x,y+1,z).isAir()||!p.localState(x,y+2,z).isAir())continue;
            var top=p.localState(x,y,z).getBlock();
            if(top==SAND||top==GRAVEL||top==CLAY||top==PODZOL||top==COARSE_DIRT||
                    top==GRASS_BLOCK||top==TUFF||top==STONE||top==ANDESITE||
                    top==TERRACOTTA||top==RED_SANDSTONE||top==ORANGE_TERRACOTTA)
                finish(p,c,x,z,river,v,d,top);
        }
    }
    private static boolean free(int x,int z){
        var tile=Atlas.tile(x,z);
        if(!tile.towns.isEmpty())for(var t:tile.towns)if(max(abs(t.x()-x),abs(t.z()-z))<t.edge()+94)return false;
        if(!tile.banks.isEmpty())for(var s:tile.banks)if(max(abs(s.x()-x),abs(s.z()-z))<142)return false;
        if(!tile.lights.isEmpty())for(var m:tile.lights)if(max(abs(m.x()-x),abs(m.z()-z))<=20)return false;
        if(!Inland.within(x,z))return true;
        for(var h:Inland.ports)if(abs(h.u(x,z))<=265&&abs(h.v(x,z))<=690)return false;
        return Inland.shore(x,z)>180;
    }
    private static int centre(Outflow.Channel c,int v){return c.u(c.x(v),c.z(v));}
    private static double height(Atlas.Cell c){return c.y()+c.grade();}
    private static void finish(Painter p,Atlas.Cell c,int x,int z,Outflow.Channel river,int v,int d,Block old){
        int y=c.y(),h=y-SEA,s=Integer.signum(d),u=river.u(x,z),roll=hash(3427,x,z);
        double drift=noise(3409,u+.32*v,.52*v,17);
        // Fade to the existing biome well before the high rock mantle.
        double inland=max(fade((h-10+4*drift)/12),fade((abs(d)-97+8*drift)/42.));
        if(inland*997>roll%997)return;
        // The side towards the centre of curvature gains a low silt bar.
        // The opposite face exposes ledges. Smaller bars follow the water,
        // not a line of constant altitude across the whole valley.
        int bend=s*(centre(river,v-112)+centre(river,v+112)-2*centre(river,v));
        var a=p.cell(x+1,z);var b=p.cell(x-1,z);
        var e=p.cell(x,z+1);var f=p.cell(x,z-1);
        double slope=.5*hypot(height(a)-height(b),height(e)-height(f));
        double run=noise(3413,u-.26*v,.45*v,6)+.48*drift;
        double wash=noise(3419,.21*v,u*.73,35)+.33*drift+max(-1,min(1,bend/45.));
        double pull=.48*run+.6*wash-1.55*(slope-.23);
        boolean north=river.axis<0,east=river.axis==0,dry=c.district()==7;
        boolean cut=pull<-.34||slope>.49;
        double grain=noise(3421,u+.25*v-1.12*y,.37*v+.44*y,4.7);
        int pick=roll/997%100;
        Block cover=old,above=null;
        if(cut){
            if(h<6||grain>-.35){
                if(dry)cover=grain>.49?ORANGE_TERRACOTTA:grain<-.28?TERRACOTTA:RED_SANDSTONE;
                else if(north)cover=grain>.4?ANDESITE:grain<-.16?TUFF:STONE;
                else if(east)cover=grain>.66?CALCITE:grain<-.33?STONE:ANDESITE;
                else cover=grain>.32?STONE:grain<-.35?GRAVEL:TUFF;
            }
            if(h<9&&slope<.44&&pick<11&&grain>.12)
                above=dry?RED_SANDSTONE_SLAB:north?COBBLED_DEEPSLATE_SLAB:ANDESITE_SLAB;
        }else if(pull>.33&&h<8){
            if(dry){
                cover=grain>.24?TERRACOTTA:grain<-.43?RED_SANDSTONE:h<2?CLAY:COARSE_DIRT;
                if(h>1&&cover==COARSE_DIRT&&pick<9)above=DEAD_BUSH;
            }else if(h<2&&run<.02){
                cover=grain>.25?CLAY:grain<-.41?GRAVEL:COARSE_DIRT;
            }else{
                cover=run>.37?MOSS_BLOCK:grain<-.38?COARSE_DIRT:GRASS_BLOCK;
                if(pick<38&&run>-.19){
                    if(pick<3&&run>.61)above=AZALEA;
                    else if(pick<9&&grain>.16)above=north?LARGE_FERN:TALL_GRASS;
                    else above=north||east&&run<.23?FERN:GRASS;
                }
            }
        }else if(h<5){
            // Keep some beaches. Gravel bars are coherent deposits instead
            // of one independently rolled sand, gravel or clay per column.
            if(dry)cover=grain<-.21?TERRACOTTA:h<2?SAND:RED_SANDSTONE;
            else if(h<2)cover=grain<-.23?CLAY:grain>.35||north?GRAVEL:SAND;
            else if(run<-.18)cover=grain<0?GRAVEL:COARSE_DIRT;
            else if(run>.23)cover=north?PODZOL:GRASS_BLOCK;
        }
        if(cover!=old)p.set(x,y,z,cover);
        if(h<=3&&slope<.35&&snag(p,river,v,s,u,x,y,z))return;
        if(above==TALL_GRASS||above==LARGE_FERN){
            p.set(x,y+1,z,above.defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER));
            p.set(x,y+2,z,above.defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
        }else if(above!=null)p.set(x,y+1,z,above);
        else if(h>0)SlopingStreet.bank(p,x,z,c);
    }

    // A few lengths of stranded timber, parallel to the current. Every
    // exposed segment bears on dry ground in its own column; a tree or a
    // buried section can break the run without depending on chunk order.
    private static boolean snag(Painter p,Outflow.Channel river,int v,int side,int u,int x,int y,int z){
        int cell=floorDiv(v,47),key=hash(3479+river.axis,cell,side);
        if(key%3!=0)return false;
        int origin=cell*47+5+(key/3)%32,along=v-origin;
        if(along<0||along>3+(key/119)%4)return false;
        int across=side*(u-centre(river,origin))-32-(key/509)%32;
        if(across==0){
            var wood=river.axis<0?SPRUCE_LOG:river.axis>0?OAK_LOG:STRIPPED_OAK_LOG;
            p.set(x,y+1,z,wood.defaultBlockState().setValue(AXIS,river.axis==0?X:Z));
            return true;
        }
        if(abs(across)==1&&along==0){
            p.set(x,y+1,z,MANGROVE_ROOTS);
            return true;
        }
        return false;
    }
}
