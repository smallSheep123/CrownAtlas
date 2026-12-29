package cn.crownatlas;

import net.minecraft.core.Direction;
import static net.minecraft.core.Direction.*;

/** Resolve each building from the same town plan on either side of a chunk boundary. */
final class Villages {
    private static final Direction[] FACE={EAST,SOUTH,WEST,NORTH};
    static void paint(Painter p,int cx,int cz,int kind,int variant){
        var plan=SettlementPlan.get(variant);
        if(kind!=4&&p.intersects(cx-95,cz-95,cx+95,cz+95)){
            HouseGardens.paint(new HouseFrame(p,cx,cz,FACE[(plan.rotation+1)&3],0,kind,plan.seed));
        }
        for(var site:plan.plots){
            int r=Math.max(site.a()+4,site.b()+site.approach()+1);
            if(!p.intersects(site.x()-r,site.z()-r,site.x()+r,site.z()+r))continue;
            var f=new HouseFrame(p,site.x(),site.z(),FACE[site.face()],
                    p.ground(site.doorX(),site.doorZ()),kind,site.seed(),
                    kind==4?plan.streets.city.district(site.x()-cx,site.z()-cz):null);
            var row=kind==4?plan.streets.row(site):null;
            if(row!=null){
                HouseRow.paint(f,site,row,plan.streets);
                continue;
            }
            var h=new HouseHall(f,site.use(),site.a(),site.b(),site.floors(),site.ridge());
            h.build(site.approach());
            if(kind==4)OuterWard.front(h,site,plan.streets.city);
        }
    }
}
