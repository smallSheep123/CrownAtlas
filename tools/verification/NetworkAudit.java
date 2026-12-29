package cn.crownatlas;
import static java.lang.Math.*;
import java.util.Locale;
/** Headless survey of the finished surface along each road leg, shipping
 * lane and navigable channel. Summaries include repeated endpoints. */
public final class NetworkAudit {
    static long count,deck,ground,wet,bridges,marks,fail;
    static int minDepth;
    static void start(){count=deck=ground=wet=bridges=marks=fail=0;minDepth=999;}
    static Atlas.Cell sample(int x,int z,int mode){
        var c=Atlas.at(x,z);count++;
        long t=x*1069L+z;
        deck=deck*787+t+Double.doubleToLongBits(c.y()+c.grade());
        ground=ground*7831+t+c.bed();
        int mask=(c.span()?1:0)+(c.road()?2:0)+(c.water()?4:0)+(c.spur()?8:0)+(c.reserved()?16:0)+(c.quay()?32:0);
        marks=marks*1021+mask;
        if(c.water()){wet++;minDepth=min(minDepth,63-c.bed());}
        if(c.span())bridges++;
        if(mode==1&&(!c.road()||c.y()<64))fail++;
        if(mode==2&&(c.bed()>59||c.road()&&(!c.span()||c.y()<68)||c.reserved()||c.spur()))fail++;
        if(mode==3&&(c.bed()>59||c.road()||c.span()))fail++;
        return c;
    }
    static void done(String key){
        System.out.printf(Locale.ROOT,"%s samples=%d wet=%d minDepth=%d spans=%d faults=%d height=%d bed=%d masks=%d%n",key,count,wet,minDepth==999?0:minDepth,bridges,fail,deck,ground,marks);
        if(fail>0)throw new IllegalStateException("Unexpected obstruction on "+key);
    }
    public static void main(String... args){
        start();
        for(var l:Atlas.graph.legs){
            int n=(int)ceil(l.len()*1.5),old=0;
            for(int i=0;i<=n;i++){
                var point=l.a().at(l.b(),i/(double)n);
                var c=sample((int)round(point.x()),(int)round(point.z()),1);
                int y=2*c.y()+(c.step()?1:0);
                if(i>0&&abs(y-old)>1)fail++;
                old=y;
            }
        }
        done("allRoads");
        start();
        for(var c:Outflow.channels)for(int v=c.head;v<=c.end;v++)
            for(int u=-Outflow.FAIRWAY;u<=Outflow.FAIRWAY;u++)sample(c.east(v,u),c.south(v,u),2);
        done("allRiverArms");
        start();
        for(var h:Tidewater.cities)for(int v=348;v<=h.riverMouth();v++)
            for(int u=-5;u<=5;u++)sample(h.channelX(v)+u,h.waterZ(v),3);
        for(var leg:Tidewater.lanes){
            var a=Tidewater.cities[leg[0]];var b=Tidewater.cities[leg[1]];
            for(int x=a.x();x<=b.x();x++)for(int u=-5;u<=5;u++)sample(x,a.sign()*(int)round(Tidewater.offshore(x))+u,3);
        }
        done("allSeaLanes");
        start();
        for(var p:Inland.ports)for(int u=-80;u<=80;u++)for(int v=98;v<=253;v++){
            var c=sample(p.east(u,v),p.south(u,v),0);
            if(v>=135&&v<=149&&c.bed()!=66||v>=168&&c.bed()>56)fail++;
        }
        done("lakeHarbours");
        start();
        for(var h:Tidewater.cities)for(int u=-80;u<=80;u++)for(int v=258;v<=413;v++){
            var c=sample(h.x()+u,h.waterZ(v),0);
            if(v<=295&&abs(u)<=2&&(!c.road()||c.water()))fail++;
        }
        done("oceanHarbours");
        start();
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var p=CityPlan.of(t);
            for(int g=0;g<4;g++)if(p.hasGate(g))for(int d=-16;d<=23;d++)for(int j=-11;j<=11;j++)
                sample(t.x()+p.gateX(g,d)-Routes.DZ[g]*j,t.z()+p.gateZ(g,d)+Routes.DX[g]*j,0);
        }
        done("landGates");
    }
}
