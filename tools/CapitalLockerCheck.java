package cn.crownatlas;

import cn.crownatlas.InnLocker.Site;
import java.util.HashSet;
import java.util.Set;

/** Address, route and compatibility contracts, without spawning a client.
 * The two survival surveys separately prove physical transfers and saves. */
public final class CapitalLockerCheck {
    private static int tests;
    private static void check(boolean valid,Object what){
        if(!valid)throw new AssertionError(what);
        tests++;
    }
    private static void desk(Site site,int from,int to,FirstStop spawn,Site other,String key){
        check(site.station()&&InnLocker.station(from)==site&&site.to==to&&site.town==from,site);
        check(InnLocker.site(Waystation.id(from,to))==site&&site.key.equals("crownatlas:inn_locker/"+key),key);
        check(InnLocker.site(Waystation.id(from,-1))==null&&InnLocker.site(Waystation.id(to,from))==null,site);
        check(Waystation.Board.at(from,to).here().to()==to,site);
        var home=CoachMotion.station(from,to);
        var at=spawn.feet();
        double walk=Math.hypot(home.x()-at.getX()-.5,home.z()-at.getZ()-.5);
        check(walk>4&&walk<8&&Math.abs(home.y()-at.getY())<1,walk);
        var seller=WaystationSites.primary(Atlas.graph.towns.get(from));
        check(Math.hypot(home.x()-seller.x(),home.z()-seller.z())<500,"map counter cannot guide");
        var direction=Waystation.Board.at(from,-1).rows().stream().filter(r->r.to()==to).findFirst().orElseThrow();
        int others=0;
        for(var r:CoachMotion.services(from)){
            var desk=Waystation.Board.at(from,r.to());
            check(desk.rows().contains(direction)&&desk.here()==r,r);
            if(r.to()==to)continue;
            check(InnLocker.site(Waystation.id(from,r.to()))==null,r);
            double d=Math.hypot(home.x()-r.stop().x(),home.z()-r.stop().z());
            check(d>7&&d<500,"other departure cannot guide "+r);
            others++;
        }
        check(others>0&&InnLocker.site(other.actor)!=site,site);
    }
    public static void main(String[] args){
        check(InnLocker.SLOTS==9&&InnLocker.site(null)==null,"capacity");
        check(InnLocker.site("household/green/1")==Site.GREEN&&Site.GREEN.key.equals("crownatlas:inn_locker/green"),"green v1");
        check(InnLocker.site("household/reed/2")==Site.REED&&Site.REED.key.equals("crownatlas:inn_locker/reed"),"reed v1");
        var keys=new HashSet<String>();
        for(var s:Site.values()){
            check(keys.add(s.key)&&InnLocker.site(s.actor)==s,s);
            for(String broken:Set.of(s.actor+"/0",s.actor+" ","/"+s.actor,s.actor.toUpperCase(java.util.Locale.ROOT)))
                check(InnLocker.site(broken)==null,broken);
        }
        for(var t:Atlas.graph.towns)if(t.id()!=115&&t.id()!=135)check(InnLocker.station(t.id())==null,t);
        for(var service:CoachMotion.services()){
            var s=InnLocker.site(Waystation.id(service.from(),service.to()));
            check(s==null||s.station()&&s.town==service.from()&&s.to==service.to(),service);
        }
        desk(Site.WHEAT,115,123,FirstStop.WHEAT,Site.COPPER,"wheat");
        desk(Site.COPPER,135,136,FirstStop.COPPER,Site.WHEAT,"copper");
        System.out.println("CAPITAL_LOCKER_OK checks="+tests+" separate="+keys.size()+" gates=2");
    }
}
