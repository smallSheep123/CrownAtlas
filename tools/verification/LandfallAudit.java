package cn.crownatlas;

import java.util.Locale;
import java.util.function.IntUnaryOperator;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.SEA;

/** Horizontal proximity measured on the same eleven routes before/after
 * the offshore pass. Station spacing and thresholds are explicit. This
 * is not a sight, fog, client render distance or nautical mileage test. */
public final class LandfallAudit {
    private LandfallAudit(){}
    private static final int STEP=12;
    private int oldMax,newMax,withLand,probes,legs;
    private double berth=Double.POSITIVE_INFINITY,standoff=Double.POSITIVE_INFINITY;
    private static void require(boolean ok,String what){
        if(!ok)throw new IllegalStateException(what);
    }
    private static boolean original(int x,int z){
        for(var s:SeaMarks.sites())
            if(s.form()!=SeaMarks.Form.OFFING&&hypot(x-s.x(),z-s.z())<=142)return true;
        for(var s:Atlas.graph.spans)if(hypot(x-s.x,z-s.z)<=142)return true;
        for(var h:HarbourPlan.ALL)if(hypot(h.x(0,190)-x,h.z(0,190)-z)<205)return true;
        for(int i=-132;i<=132;i+=22)for(int j=-132;j<=132;j+=22)if(i*i+j*j<=132*132){
            var c=Atlas.at(x+i,z+j);
            if(!c.water()&&c.y()>=66)return true;
        }
        return false;
    }
    private static double gap(Landfall s,int x,int z,int radius){
        return hypot(max(0,abs(x-s.x)-s.rx-radius),max(0,abs(z-s.z)-s.rz-radius));
    }
    private void line(String label,int start,int end,IntUnaryOperator x,IntUnaryOperator z){
        int before=0,after=0,prev=0,now=0;
        for(int d=start;d<=end;d+=STEP){
            int px=x.applyAsInt(d),pz=z.applyAsInt(d);
            boolean old=original(px,pz),near=old;
            for(var s:Offing.ALL){
                if(hypot(px-s.x,pz-s.z)<=142)near=true;
                berth=min(berth,gap(s,px,pz,0));
            }
            prev=old?0:prev+STEP;
            now=near?0:now+STEP;
            before=max(before,prev);after=max(after,now);
            probes++;if(!old&&near)withLand++;
        }
        require(after<=before&&after<=1020,"open station run "+label+" "+after);
        legs++;oldMax=max(oldMax,before);newMax=max(newMax,after);
        System.out.println("OPEN "+label+" before="+before+" now="+after);
    }
    private void check(){
        int dry=0,shelf=0,cut=0,id=0;
        var kinds=java.util.EnumSet.noneOf(Landfall.Kind.class);
        for(var s:Offing.ALL){
            require(++id==s.id&&s.height(s.peakU,s.peakV)>2,"empty reef "+id);
            kinds.add(s.kind);
            int ridge=0;
            for(int u=-s.a;u<=s.a;u++)for(int v=-s.b;v<=s.b;v++){
                int x=s.worldX(u,v),z=s.worldZ(u,v);
                var c=Atlas.at(x,z);
                int y=s.floorAt(u,v,c.bed());
                require(y>=c.bed(),"dredged "+id);
                if(y==c.bed())continue;
                require(abs(u)<s.a&&abs(v)<s.b,"clipped "+id);
                require(c.water()&&!c.road()&&!c.span()&&!c.spur()&&!c.quay()&&!c.reserved(),"protected "+id);
                if(y>SEA){
                    require(y==s.height(u,v)+SEA,"height "+id);
                    if(s.notch(u,v)>0){
                        require(s.height(u,v+1)>s.notch(u,v)&&s.notch(u,v+1)==0,"unsupported arch "+id);
                        cut++;
                    }
                    dry++;ridge++;
                }else shelf++;
            }
            require(ridge>=32,"unreadable silhouette "+id);
        }
        require(id==27&&kinds.size()==Landfall.Kind.values().length&&cut>0,"landform variety");
        for(var h:Tidewater.cities)line("port"+h.style(),350,h.riverMouth(),h::channelX,h::waterZ);
        for(var j:Tidewater.lanes){
            var a=Tidewater.cities[j[0]];var b=Tidewater.cities[j[1]];
            line("sea"+a.style()+"-"+b.style(),a.x(),b.x(),i->i,i->a.sign()*(int)round(Tidewater.offshore(i)));
            var zone=ShippingChart.square(ShippingChart.offshore(a,b),a.sign());
            for(var s:Offing.ALL)
                standoff=min(standoff,gap(s,zone.centre().x(),zone.centre().z(),zone.side()/2));
        }
        for(var c:Outflow.channels)line("river"+c.axis,c.head,c.end,c::x,c::z);
        System.out.printf(Locale.ROOT,
            "LANDFALL sites=%d forms=%d dry=%d underwater=%d notches=%d waypoints=%d nearby=%d open=%d..%d gap=%.2f encounters=%.2f%n",
            id,kinds.size(),dry,shelf,cut,probes,withLand,oldMax,newMax,berth,standoff);
        require(legs==11&&withLand>0&&berth>=60&&standoff>=160,"reef clearance");
    }
    public static void main(String[] args){new LandfallAudit().check();}
}
