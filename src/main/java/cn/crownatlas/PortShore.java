package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.*;

/** Finish exposed banks after the nine working yards. No change to the
 * height survey, water, reserved mask, or the area available for shipping. */
final class PortShore {
    private PortShore(){}

    static void paint(Painter p){
        for(var h:HarbourPlan.ALL){
            // A port is always aligned with the grid. Reject entire chunks
            // including the open approach down the middle of the harbour.
            int a=abs(h.u(p.x0+7,p.z0+7)),b=h.v(p.x0+7,p.z0+7);
            if(a<52||a>132||b<91||b>174)continue;
            for(int i=0;i<256;i++){
                int x=p.x0+(i&15),z=p.z0+(i>>4),u=h.u(x,z),v=h.v(x,z);
                if(!edge(h,u,v))continue;
                var c=p.cells[i];
                if(c.y()<SEA||c.y()>77||c.water()||c.spur()||c.span()||c.quay()||c.road()||c.dist()<9)continue;
                finish(p,h,c,x,z,abs(u),v);
            }
        }
    }

    private static boolean edge(HarbourPlan h,int u,int v){
        int a=abs(u);
        if(v<99||v>166||a>124||a<60)return false;
        if(a>76)return true;
        // The quay ends at 65. Leave the flared stone foot of the mole
        // and the oversailing houses of the southern bay completely alone.
        if(v>=152)return a>=67&&abs(u-h.stem(u<0?-1:1,v))>9&&!(h.id==3&&u>0&&v>=155);
        if(v>=135)return a>=(v<150?68:67);
        if(h.id==0&&u>0&&a<=62&&v>=106)return false;
        if(h.id==2&&u>0&&a<=64&&v>=126)return false;
        if(h.id==4&&u>0||h.id==6&&u<0)return false;
        return h.id<5||h.id>7||u<0||a>68;
    }

    private static void finish(Painter p,HarbourPlan h,Atlas.Cell c,int x,int z,int a,int v){
        int y=c.y();
        Block old=p.localState(x,y,z).getBlock();
        // The working yards replace turf with tread, stone and piles of
        // cargo. Even exposed red sandstone may be part of an apron.
        if(old!=GRASS_BLOCK){
            boolean red=old==TERRACOTTA||old==RED_SANDSTONE||old==ORANGE_TERRACOTTA;
            if(a<=76){
                if(!red||h.id!=3||c.district()!=7||!p.localState(x,y-1,z).is(RED_SANDSTONE))return;
            }else if(!red&&old!=SAND&&old!=PODZOL)return;
        }
        if(!p.localState(x,y+1,z).isAir()||!p.localState(x,y+2,z).isAir()||!p.localState(x,y+3,z).isAir())return;
        if(old!=Surface.skin(c,x,z))return;
        boolean pine=h.id==1||h.id==4||h.id==5;
        double shoal=noise(4820,x+.31*z,z-.28*x,13)+.36*noise(4821,x,z,5);
        double drift=noise(4823,x,z,7)+.28*noise(4824,x,z,3);
        int k=hash(4825,x,z)%100;
        // Let the soil beyond the planning boundary come inland in lobes.
        // A sand finger at water level alternates with damp, darker gravel.
        double wash=fade((a-62+shoal*9)/13.)*fade((123-a)/34.);
        if(y<=65&&v>=150&&a<=80)wash=max(wash,fade((a-65)/4.));
        Block top=old;
        if(old==GRASS_BLOCK&&wash>.36+(k-50)*.003){
            top=Surface.skin(c,x,z,false);
            if(y<=65&&v>=140)top=drift>.29?GRAVEL:shoal<-.52?CLAY:SAND;
            else if(y==66&&v>=133&&drift+.43*shoal>.35)top=drift>.64?GRAVEL:SAND;
            else if(top==GRASS_BLOCK&&drift<-.43)top=pine?PODZOL:h.id==3?TERRACOTTA:COARSE_DIRT;
        }
        if(top!=old)p.set(x,y,z,top);
        // Reuse the ordinary two-sided turf bevel where the reservation
        // suppresses it. Neither this nor the patches read another chunk.
        if(c.reserved()&&h.id<4&&v<150)SlopingStreet.bank(p,x,z,c);
        if(wash<.05||!p.localState(x,y,z).is(top)||!p.localState(x,y+1,z).isAir())return;
        if(y<=64&&v>=150&&a>=77&&drift>.19&&k<min(84,(drift+.09)*105)*wash){
            p.set(x,y+1,z,shoal>.18?ANDESITE_SLAB:COBBLESTONE_SLAB);
        }else if(c.reserved()&&(top==GRASS_BLOCK||top==PODZOL)&&k<min(69,32+drift*53)*wash){
            p.set(x,y+1,z,pine&&k%4!=0?FERN:GRASS);
        }
    }
}
