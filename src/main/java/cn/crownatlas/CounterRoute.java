package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

final class CounterRoute {
    private CounterRoute(){}
    static Route[] forYard(java.util.List<CounterFolk.Member> members){
        var city=CityPlan.of(Atlas.graph.towns.get(members.get(0).town()));
        int gate=CityForum.marketGate(city);
        var paths=new Route[members.size()];
        for(int i=0;i<paths.length;i++)paths[i]=at(members.get(i),city,gate);
        return paths;
    }
    static Route at(CounterFolk.Member m){
        var city=CityPlan.of(Atlas.graph.towns.get(m.town()));
        return at(m,city,CityForum.marketGate(city));
    }
    private static Route at(CounterFolk.Member m,CityPlan city,int d){
        int offset=CityForum.standOffset(city,d,m.index());
        var trades=CityForum.Stall.procession(city);
        if(m.town()!=city.t.id()||offset<0||m.index()>=trades.size()||trades.get(m.index())!=m.trade())
            throw new IllegalStateException("Unexpected trade at "+m.id());
        int u0=city.t.x()+offset*DX[d],v0=city.t.z()+offset*DZ[d];
        int dx=DX[d],dz=DZ[d],side=Integer.signum(m.side());
        float facing=(float)toDegrees(atan2(-side*dz,-side*dx));
        Stop[] stops=new Stop[m.far()+(m.roof()?2:1)];
        for(int i=0;i<stops.length;i++){
            boolean cover=i>m.far();
            int u=cover?m.rain():m.start()+i,v=cover?side:m.side();
            int x=u0+u*dx-v*dz,z=v0+u*dz+v*dx;
            int parent=cover?m.rain()-m.start():max(0,i-1);
            stops[i]=new Stop(x,Atlas.at(x,z).y()+1,z,parent,facing);
        }
        return new Route(m.id(),Wayfarer.Role.TRAVELLER,stops,0,m.counter());
    }
}
