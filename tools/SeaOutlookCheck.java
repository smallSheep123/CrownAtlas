package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.SeaOutlook.*;
import static cn.crownatlas.SeaOutlookPlan.*;

/** Independent of the game client. Check every occupied column and the
 * actual passage in both directions, including the shared leg at port 7. */
public final class SeaOutlookCheck {
    private static final int W=2*R+1,H=TOP-BOTTOM+1;
    private static final Set<Integer> served=new HashSet<>();
    private static final Set<List<Tile>> silhouettes=new HashSet<>();
    private static int lit,cost,maxChunk;
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static int gap(int x,int z,int u,int v,int radius){
        return (int)hypot(max(0,abs(x-u)-radius),max(0,abs(z-v)-radius));
    }
    private static boolean luminous(Tile t){
        return t==Tile.HONEY||t==Tile.COOL||t==Tile.PEARL;
    }
    // Approximate the view from deck height at the nearest 54 m approach.
    // Count the first exposed lamp, never a source buried behind a wall.
    private static int lens(SeaOutlookPlan p,int top){
        int seen=0;
        for(int u=-2;u<=2;u++)for(int y=top-9;y<=top-6;y++){
            for(int v=-R;v<=0;v++){
                int h=(int)floor(y+.5+(v+2)*(y+.5-5.62)/52);
                var t=p.get(column(u,v),h);
                if(t==Tile.SKIP)continue;
                if(luminous(t))seen++;
                break;
            }
        }
        return seen;
    }
    private static void shape(Site s){
        int id=s.id(),height=0,lamps=0,volume=0;
        int deep=0,lip=0,slabs=0;
        var p=SeaOutlookPlan.of(s);
        var writes=new HashMap<Long,Integer>();
        var grid=new Tile[W*W*H];
        var queue=new ArrayDeque<Integer>();
        for(int u=-R;u<=R;u++)for(int v=-R;v<=R;v++){
            int x=s.wx(u,v),z=s.wz(u,v),col=column(u,v);
            check(s.u(x,z)==u&&s.v(x,z)==v&&chunk(x>>4,z>>4)==s,"chunk seam "+id);
            var c=Atlas.at(x,z);
            check(c.water()&&!c.road()&&!c.span()&&!c.quay()&&!c.spur()&&!c.reserved()&&c.bed()<Relief.SEA-2,"shore "+id);
            int work=0,start=max(BOTTOM,c.bed()+1-Relief.SEA);
            for(int h=BOTTOM;h<=TOP;h++){
                var t=h<start?Tile.SKIP:p.get(col,h);
                grid[col+h-BOTTOM]=t;
                if(s.form()==Form.ARCH&&abs(u)<=3&&h<=4)
                    check(t==Tile.SKIP,"blocked tidal channel "+id);
                if(t==Tile.SKIP)continue;
                if(h==start){queue.add(col+start-BOTTOM);work+=Relief.SEA+start-c.bed()-1;}
                if(h==BOTTOM)deep|=1<<(u+R);
                if(h==-2)lip|=1<<(u+R);
                if(luminous(t))lamps++;
                if(t==Tile.STEP)slabs++;
                height=max(height,h);volume++;work++;
            }
            writes.merge(((long)(x>>4)<<32)|((z>>4)&0xffffffffL),work,Integer::sum);
            cost+=work;
        }
        int roots=Integer.bitCount(deep),shelf=Integer.bitCount(lip);
        int face=s.form()==Form.BEACON?lens(p,height):0;
        if(s.form()==Form.BEACON)check(face>=12,"obscured lantern "+id);
        if(s.form()==Form.CRANE||s.form()==Form.WEIR)check(slabs>=4,"missing low landing "+id);
        else check(roots<=14&&roots<shelf,"vertical submarine wall "+id);
        check(silhouettes.add(List.copyOf(Arrays.asList(grid))),"repeated plan "+id);
        for(int amount:writes.values())maxChunk=max(maxChunk,amount);
        int reached=0;
        while(!queue.isEmpty()){
            int i=queue.removeFirst();
            if(grid[i]==Tile.SKIP)continue;
            grid[i]=Tile.SKIP;reached++;
            if(i%H!=0)queue.add(i-1);
            if(i%H!=H-1)queue.add(i+1);
            if(i/H%W!=0)queue.add(i-H);
            if(i/H%W!=W-1)queue.add(i+H);
            if(i>=W*H)queue.add(i-W*H);
            if(i<(W-1)*W*H)queue.add(i+W*H);
        }
        if(reached!=volume){
            for(int i=0;i<grid.length;i++)if(grid[i]!=Tile.SKIP)
                throw new AssertionError("floating "+id+" "+grid[i]+" "+(i/(W*H)-R)+","+(i%H+BOTTOM)+","+(i/H%W-R)+" unrooted="+(volume-reached));
        }
        check(volume>=150&&height>=7,"empty outlook "+id);
        if(lamps!=0)lit++;
        System.out.printf(Locale.ROOT,"OUTLOOK %02d %-7s x=%6d z=%6d top=%d lamps=%d blocks=%d roots=%d shelf=%d lens=%d%n",
                id,s.form(),s.x(),s.z(),height+Relief.SEA,lamps,volume,roots,shelf,face);
    }
    private static void lane(int a,int b){
        var l=SailingLane.between(a,b);
        var line=new TreeMap<Double,Site>();
        double clearance=Double.MAX_VALUE;
        for(var s:sites()){
            // 8 -> 7 doubles back. Start near mid-passage so the return
            // through the shared channel is inside project()'s search range.
            double station=l.project(s.x()+.5,s.z()+.5,l.length()/2);
            var pose=l.at(station);
            double distance=hypot(pose.x()-s.x()-.5,pose.z()-s.z()-.5);
            if(distance>=150)continue;
            check(s.v((int)floor(pose.x()),(int)floor(pose.z()))<0,"wrong shore face "+s.id());
            check(distance<=60&&nearest(pose.x(),pose.z(),61)==s,"six chunk range "+s.id()+" "+distance);
            check(SailingLane.safe(pose.x(),pose.z(),pose.yaw()),"centre blocked");
            int ticks=0,visible=0;
            for(double d=station-125;d<=station+125;d+=.5){
                var v=l.at(d);
                double x=abs(v.x()-s.x()-.5),z=abs(v.z()-s.z()-.5);
                double gap=hypot(max(0,x-R-.5),max(0,z-R-.5));
                clearance=min(clearance,gap);
                // Half-block samples. Even between samples the complete
                // reservation stays at least 30m to the side of the axis.
                check(gap>=30.25,"escort aisle "+s.id()+" gap="+gap);
                double r=hypot(x,z),yaw=toDegrees(atan2(v.x()-s.x()-.5,s.z()+.5-v.z()));
                if(r<=80)ticks++;
                if(r<=88&&abs(IEEEremainder(v.yaw()-yaw,360))<=50)visible++;
            }
            check(ticks>=170&&visible>=15,"short approach "+a+" to "+b+" site "+s.id()+" "+ticks+"/"+visible);
            check(line.put(station,s)==null,"duplicate station");
            served.add(s.id());
        }
        double last=0,shortest=1e9,longest=0;
        for(var station:line.keySet()){
            shortest=min(shortest,station-last);longest=max(longest,station-last);
            last=station;
        }
        shortest=min(shortest,l.length()-last);longest=max(longest,l.length()-last);
        System.out.printf(Locale.ROOT,"SEA_GAP %d>%d count=%d gaps=%.2f..%.2f clearance=%.2f%n",a,b,line.size(),shortest,longest,clearance);
        check(shortest>=1200&&longest<=1800,"spacing "+a+" to "+b);
    }
    public static void main(String[] args){
        int index=0;
        for(var s:sites()){
            check(byId(++index)==s&&nearest(s.x()+.5,s.z()+.5,0)==s,"site identity");
            check(SeaMarks.sites().stream().anyMatch(t->t.form()==SeaMarks.Form.OUTLOOK&&s.x()==t.x()&&
                    s.z()==t.z()&&t.rx()==R&&t.rz()==R),"unmapped hazard "+s.id());
            for(var t:SeaMarks.sites())if(s.x()!=t.x()||s.z()!=t.z())
                check(gap(s.x(),s.z(),t.x(),t.z(),R+max(t.rx(),t.rz()))>=135,"shoreline overlap "+s.id());
            for(var light:Tidewater.lights())check(gap(s.x(),s.z(),light.x(),light.z(),R+5)>=30,"buoy overlap");
            for(var h:Tidewater.cities)check(gap(s.x(),s.z(),h.x(),h.portZ(),R+248)>550,"port overlap");
            shape(s);
        }
        for(var link:Tidewater.lanes){
            var a=Tidewater.cities[link[0]];var b=Tidewater.cities[link[1]];
            var zone=ShippingChart.square(ShippingChart.offshore(a,b),a.sign());
            for(var s:sites())check(gap(s.x(),s.z(),zone.centre().x(),zone.centre().z(),R+zone.side()/2)>=160,"open water deployment");
            lane(a.style(),b.style());lane(b.style(),a.style());
        }
        check(served.size()==sites().size()&&served.size()==28&&lit>=12&&lit<28,"incomplete route");
        check(maxChunk<=18000,"chunk write budget");
        System.out.println("SEA_OUTLOOK_OK sites="+served.size()+" lit="+lit+" writes="+cost+" peakChunk="+maxChunk);
    }
}
