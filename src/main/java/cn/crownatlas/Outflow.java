package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;

import static cn.crownatlas.Relief.*;
import static java.lang.Math.*;

/** Three estuaries fed by the inland sea. The lake, navigable arms and sea
 * share a water datum. The long profiles are measured outward from the lake.
 * Surveyed bends avoid the existing settlements, their approaches and docks.
 * Channels are immutable after initialization, independent of chunk order. */
final class Outflow {
    // Half-width kept free of piers and low bridge braces.
    static final int FAIRWAY=14;
    static final Channel[] channels={
        new Channel("北出河",-1,
            2190,6330, 2740,6365, 3330,6310, 3530,6330, 4250,6090,
            4960,5690, 5360,5640, 5840,5690, 6490,5450, 6890,5420,
            8010,5775, 8800,6090, 9310,6010, 9870,6210, 10500,6010,
            11150,5985, 12270,6330, 12870,6730, 13470,6130, 13830,6010,
            14300,5930, 14940,6045, 15650,5880, 16280,6050, 17430,5970),
        new Channel("南出河",1,
            1440,5700, 2010,5655, 2540,5710, 2860,5780, 3540,5800,
            5160,5260, 5590,5300, 5880,5180, 6660,5540, 7100,5560,
            7820,5340, 8280,5500, 8540,5460, 9380,5710, 10200,5380,
            10940,5400, 12400,4930, 13200,5240, 14160,5580,
            14710,5510, 15470,5700, 16160,5600, 17400,5680),
        new Channel("东出河",0,
            8270,-1000, 8660,-1320, 9230,-2080, 9470,-2320, 9710,-2160,
            10310,-1600, 10910,-1720, 11690,-1670, 12560,-1720,
            13190,-1800, 14150,-1480, 14950,-1460, 15710,-1680,
            16310,-1560, 16910,-2160, 17510,-2520, 18590,-2540,
            19310,-2320, 20180,-2380, 21140,-2190, 22550,-2340)
    };
    static final class Channel {
        final String name;
        final int axis,head,end;
        private final int[] center;
        private final double[] span;
        Channel(String name,int axis,int... nodes){
            this.name=name;this.axis=axis;
            head=nodes[0];end=nodes[nodes.length-2];
            center=new int[end-head+1];span=new double[center.length];
            // Cubic interpolation with the slope of adjacent reaches. The
            // small sinuous component breaks up the straighter valley floors.
            for(int i=0;i<nodes.length-2;i+=2){
                int a=max(0,i-2),b=min(nodes.length-2,i+4);
                int begin=nodes[i],finish=nodes[i+2],len=finish-begin;
                double from=nodes[i+1],to=nodes[i+3];
                double m=len*(to-nodes[a+1])/(finish-nodes[a]);
                double n=len*(nodes[b+1]-from)/(nodes[b]-begin);
                for(int v=begin;v<=finish;v++){
                    double f=(double)(v-begin)/len;
                    double u=mix(from,to,fade(f))+f*(1-f)*((1-f)*m-f*n);
                    double bend=noise(610+axis,v,0,171)*24+noise(675+axis,v,0,96)*7;
                    center[v-head]=(int)round(u+bend);
                    // Braided shores narrow in the high passes and widen out at sea.
                    span[v-head]=41+8*sin(v*.0051+axis)+7*noise(619,v,axis*271,216)
                            +55*fade((head+670-v)/508.)+95*fade((v-end+3180)/1690.);
                }
            }
        }
        int x(int v){return axis==0?v:center[v-head];}
        int z(int v){return axis==0?center[v-head]:axis*v;}
        int v(int x,int z){return axis==0?x:axis*z;}
        int u(int x,int z){return axis==0?z:x;}
        int distance(int x,int z){
            int v=v(x,z);
            return v<head||v>end?Integer.MAX_VALUE:abs(u(x,z)-center[v-head]);
        }
        int lightOffset(int v){
            return Tidewater.buoyGap(19,center[v+6-head]-center[v-6-head]);
        }
        int east(int v,int cross){return x(v)+(axis==0?0:axis*cross);}
        int south(int v,int cross){return z(v)+(axis==0?-cross:0);}
        double carve(int x,int z,double land){
            int v=v(x,z),offset=v-head,d=distance(x,z);
            if(d>478)return land;
            double core=span[offset];
            if(d>core+318)return land;
            // Vary the bank independently of the central sounding; keep a
            // minimum depth even through a pinch or a cliff-backed bend.
            double bank=d-core+noise(604,x,z,68)*7+noise(311,x,z,15)*2;
            double bankHeight=52+12*fade((bank+23)/28)+.19*max(0,bank)
                    +noise(631,x,z,31)*1.4+noise(726,x,z,9)*.55;
            // Keep the buoy chains in at least four blocks of water. Even at
            // the narrowest bends they sit outside the clear bridge opening.
            if(d<=28)bankHeight=min(bankHeight,55+13*fade((d-15)/14.));
            double bed=min(bankHeight,land);
            double shoulders=175+110*fade((land-73)/160.);
            double erosion=1-fade((bank-8)/shoulders);
            return mix(land,bed,erosion*fade((v-head)/120.)*fade((end-v)/260.));
        }
    }
    static Channel near(int x,int z){
        if(z<=-2190&&x>=4700&&x<=7520)return channels[0];
        if(z>=1440&&x>=4120&&x<=6610)return channels[1];
        if(x>=8270&&z>=-3400&&z<=-280)return channels[2];
        return null;
    }
    static double bed(int x,int z,double land){
        Channel c=near(x,z);
        return c==null?land:c.carve(x,z,land);
    }
    static int distance(int x,int z){
        Channel c=near(x,z);
        return c==null?Integer.MAX_VALUE:c.distance(x,z);
    }
    static List<Tidewater.Beacon> lights(){
        List<Tidewater.Beacon> lamps=new ArrayList<>();
        for(Channel c:channels){
            // The red side is on the left when sailing out of the basin.
            for(int slot=c.head+174;slot<c.end-550;slot+=179){
                if(!clear(c,slot))continue;
                int v=station(c,slot);
                if(v<0)continue;
                for(int i=0;i<=1;i++){
                    int u=(i==0?1:-1)*c.lightOffset(v);
                    lamps.add(new Tidewater.Beacon(c.east(v,u),c.south(v,u),i,v));
                }
            }
            int v=c.end-1860;
            for(int i=0;i<=1;i++) {
                int u=i==0?42:-42;
                lamps.add(new Tidewater.Beacon(c.east(v,u),c.south(v,u),2,i));
            }
        }
        return lamps;
    }
    // At a steep bank, widening the pair can put its outside corner
    // in a shoal. Keep both marks together and try nearby stations,
    // downstream first. The channel cut is available before Atlas.at().
    private static int station(Channel c,int slot){
        if(c.lightOffset(slot)==19)return slot;
        search:for(int i=0;i<=24;i++){
            int v=slot+((i&1)==0?-i/2:(i+1)/2);
            if(!clear(c,v))continue;
            int w=c.lightOffset(v);
            for(int u=-w;u<=w;u+=2*w){
                int x=c.east(v,u),z=c.south(v,u);
                for(int a=x-1;a<=x+1;a++)for(int b=z-1;b<=z+1;b++)
                    if(c.carve(a,b,SEA+32)>=SEA-3)continue search;
            }
            return v;
        }
        return -1;
    }
    private static boolean clear(Channel c,int v){
        int x=c.x(v),z=c.z(v);
        for(var r:Atlas.tile(x,z).roads)if(r.distanceSq(x,z,r.factor(x,z))<45*45)return false;
        return true;
    }
}
