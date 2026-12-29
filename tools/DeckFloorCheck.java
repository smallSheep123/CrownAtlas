package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;

/** Pure JDK check of the exact strip builder used by DeckParts. Inputs are
 * world-space foot centres, with no movement or fallback to a former pose. */
public final class DeckFloorCheck {
    private static final DeckFloor floor=new DeckFloor();
    private static long polygons,exits,taper;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static boolean on(ShipFrame f,double x,double y,double z){
        int index=DeckFloor.strip(f,x,z);
        return index>=0&&floor.slice(f,index-DeckFloor.RADIUS)&&
                DeckFloor.touches(x,y,z,67,floor.minX,floor.minZ,floor.maxX,floor.maxZ);
    }
    private static double incident(ShipFrame f,double x,double z,int row){
        check(!f.covers(x,z,.08),"no longer reproduces stepped edge");
        check(DeckFloor.strip(f,x,z)==row+DeckFloor.RADIUS&&on(f,x,67,z),"real deck missed");
        double boundary=floor.minX;
        check(!on(f,boundary-.0001,67,z),"outside centre with overlapping feet");
        check(!on(f,x,66.999,z)&&!on(f,x,67.001,z)&&!on(f,x,64,z),"air or water accepted");
        return x-boundary;
    }
    private static void sweep(ShipFrame f){
        // Independent half-plane checks at strip centres. A non-integral
        // offset keeps the sample lattice off the exact half-open edges.
        for(int row=-13;row<=13;row++){
            boolean enabled=floor.slice(f,row);
            for(int j=-108;j<=108;j++){
                double x=f.x()+j*.125+.0023,z=f.z()+row;
                double u=abs(f.u(x,z)),v=abs(f.v(x,z));
                boolean inside=u<4.5&&v<12.5&&u+v<12.52;
                boolean body=enabled&&DeckFloor.touches(x,67,z,67,floor.minX,floor.minZ,floor.maxX,floor.maxZ);
                check(inside==body,"collision shape changed");
                polygons++;
                if(body&&!f.covers(x,z,.08)){
                    check(on(f,x,67,z),"missing tapered strip");
                    taper++;
                }
            }
        }
        for(int sign=-1;sign<=1;sign+=2){
            for(int i=-50;i<=50;i++){
                double v=i*.25;
                for(double distance:new double[]{4.501,4.59,5.5,6.2}){
                    double u=sign*distance;
                    check(!on(f,f.wx(u,v),67,f.wz(u,v)),"over the side");
                    exits++;
                }
            }
            for(int i=-18;i<=18;i++){
                double u=i*.25,v=sign*12.501;
                check(!on(f,f.wx(u,v),67,f.wz(u,v)),"past tip");
                exits++;
            }
        }
    }
    public static void main(String[] args){
        double a=incident(ShipFrame.of(-16353.451076216345,12241.79348155148,-9.483568f),
                -16357.867197221878,12232.596894318425,-9);
        double b=incident(ShipFrame.of(-16346.334027016954,12272.903685452533,-11.197524f),
                -16350.038728678934,12262.834981113216,-10);
        check(a>.036&&a<.038&&b>.253&&b<.255,"unexpected edge");
        for(int i=0;i<720;i++)sweep(ShipFrame.of(-16346.334,12272.903,i*.5f));
        check(taper>0&&exits>600000,"coverage");
        System.out.printf(Locale.ROOT,"DeckFloorCheck headings=720 polygon=%d taper=%d exit=%d "+
                "centreInset=%.6f,%.6f%n",polygons,taper,exits,a,b);
    }
}
