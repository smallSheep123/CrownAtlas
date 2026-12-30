package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Surveyed public volumes only. No Level reads, chunk requests or per-world grid. */
final class LandCharterSites {
    private LandCharterSites(){}
    enum Site { OPEN, HOUSE, WALL, ROAD, BRIDGE }

    static Site at(int x,int y,int z){
        if(y< -64||y>=512)return Site.OPEN;
        if(oldBridge(x,y,z))return Site.BRIDGE;
        var tile=Atlas.tile(x,z);
        for(var town:tile.towns){
            int dx=x-town.x(),dz=z-town.z();
            if(max(abs(dx),abs(dz))>town.edge())continue;
            // FortRampart's four-block half-width, including curved corners.
            if(town.kind()==4&&abs(CityPlan.of(town).wall(dx,dz))<=4){
                int ground=Atlas.at(x,z).y();
                if(y>=ground&&y<=ground+20)return Site.WALL;
            }
            var plan=SettlementPlan.get(town.id());
            for(var lot:plan.plots){
                if(!publicCore(lot,x,z))continue;
                if(plan.streets!=null&&plan.streets.row(lot)!=null)continue;
                int floor=Atlas.at(lot.doorX(),lot.doorZ()).y();
                // HouseHall floors are five blocks apart. Stop at the eaves,
                // excluding garden, approach, roof extensions and open sky.
                if(y>=floor&&y<=floor+5*lot.floors())return Site.HOUSE;
            }
        }
        if(tile.roads.isEmpty())return Site.OPEN;
        var c=Atlas.at(x,z);
        if(!c.road()||(!c.span()&&c.route()!=KING&&c.route()!=CART))return Site.OPEN;
        // The wearing surface, including its top half-course, and two blocks of passage.
        if(y<c.y()||y>c.y()+(c.step()?3:2))return Site.OPEN;
        return c.span()?Site.BRIDGE:Site.ROAD;
    }

    private static boolean publicCore(SettlementPlan.Plot p,int x,int z){
        // Match HouseHall.publicDoor. HouseFrame's local v is along the facade normal.
        switch(p.use()){
            case HOME,WEAVE,MILL->{return false;}
            default->{}
        }
        int dx=x-p.x(),dz=z-p.z(),u=DZ[p.face()]*dx-DX[p.face()]*dz,v=DX[p.face()]*dx+DZ[p.face()]*dz;
        return abs(u)<=p.a()&&abs(v)<=p.b();
    }

    private static boolean oldBridge(int x,int y,int z){
        // OldBridge's six masonry arches. Do not close the navigation channel below.
        if(x<196||x>280||abs(z)>5)return false;
        int k=(x-196)%14,m=min(k,14-k);
        if(abs(z)==5)return m==0&&y>=54&&y<=69;
        if(abs(z)==4)return m<=1&&y>=54&&y<=71;
        int low=switch(m){case 0,1->53;case 2->66;case 3->68;case 4->69;default->70;};
        return y>=72&&y<=(abs(z)==3&&m==0?75:74)||
            y>=low&&y<72&&y>=Atlas.at(x,z).bed();
    }
}
