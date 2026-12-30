package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

final class CounterRoute {
    private CounterRoute(){}
    static Route at(CounterFolk.Member m){
        var plan=SettlementPlan.get(m.town());
        var f=plan.forum;
        if(f==null||m.index()>=f.stands.size()||f.procession.get(m.index())!=m.trade())
            throw new IllegalStateException("Unexpected trade at "+m.id());
        int[] base=f.stands.get(m.index());
        int u0=plan.t.x()+base[0],v0=plan.t.z()+base[1],d=f.gate;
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
