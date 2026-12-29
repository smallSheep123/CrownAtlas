package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;
import static cn.crownatlas.WindshipRendererMesh.*;

/** Plain Java checks for the draw envelope, deck, attachments and hull
 * collision coverage. No game boot, mock world or synthetic player. */
public final class EscortHullCheck {
    private static final EscortLines lines=new EscortLines();
    private static int faces;
    private static double span,length,low,high;
    private static long samples;
    private static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static void vertices(Face[] mesh,double h,double z){
        for(var f:mesh){
            faces++;
            require(abs(f.nx()*f.nx()+f.ny()*f.ny()+f.nz()*f.nz()-1)<1e-5,"non-unit face");
            for(var p:new Vertex[]{f.a(),f.b(),f.c(),f.d()}){
                require(Float.isFinite(p.x()+p.y()+p.z())&&p.u()>=0&&p.u()<=1&&p.v()>=0&&p.v()<=1,"invalid vertex");
                low=min(low,p.y()+h);high=max(high,p.y()+h);
                span=max(span,abs(p.x()));length=max(length,abs(p.z()+z));
            }
        }
    }
    private static void footprint(ShipFrame f,double u,double v){
        double x=f.wx(u,v),z=f.wz(u,v);
        int row=(int)round((z-f.z())*2);
        require(abs(row)<=EscortLines.STRIPS/2&&lines.strip(f.z()+row*.5)&&
                x>=lines.low-1e-6&&x<=lines.high+1e-6,"uncovered deck");
        samples++;
    }
    public static void main(String[] args){
        vertices(EscortBoatMesh.WOODWORK,0,0);
        vertices(EscortBoatMesh.LATEEN,0,0);
        vertices(EscortBoatMesh.COLOURS,EscortLines.FLAG,EscortLines.MAST);
        require(span<=EscortCourse.BEAM&&length<=EscortCourse.LENGTH,"drawn outside scan");
        require(low+EscortCourse.DECK>62&&high+EscortCourse.DECK<71,"deck height");
        require(faces<1800,"mesh budget");
        for(int i=0;i<1440;i++){
            var f=ShipFrame.of(-12300.43,17125.27,i*.25f);
            lines.orient(f);
            for(int side:new int[]{-1,1}){
                for(int j=0;j<EscortLines.V.length;j++)
                    footprint(f,side*EscortLines.W[j],EscortLines.V[j]);
                for(double x=-.3;x<=.31;x+=.6)for(double z=-.3;z<=.31;z+=.6)
                    footprint(f,.52*side+f.c()*x+f.s()*z,1.2-f.s()*x+f.c()*z);
            }
        }
        System.out.printf(Locale.ROOT,"EscortHullCheck quads=%d beam=%.3f length=%.3f y=%.3f..%.3f support=%d%n",
                faces,span*2,length*2,low+EscortCourse.DECK,high+EscortCourse.DECK,samples);
    }
}
