package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;
import static cn.crownatlas.WindshipRendererMesh.Face;
import static cn.crownatlas.WindshipRendererMesh.Vertex;
import static cn.crownatlas.BlacktideMesh.*;
import static cn.crownatlas.RaidLadderPath.*;
import static cn.crownatlas.RaidSeats.*;
import static cn.crownatlas.RaidKit.*;

/** No client, world or renderer initialization. Check the two LODs and
 * the three real deck stations against both sides of the same course. */
public final class BlacktideCheck {
    private static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);}
    private static Vertex[] corners(Face f){return new Vertex[]{f.a(),f.b(),f.c(),f.d()};}
    private static void inspect(Face[] mesh,boolean boat){
        for(var f:mesh){
            check(abs(f.nx()*f.nx()+f.ny()*f.ny()+f.nz()*f.nz()-1)<1e-5,"normal");
            for(var q:corners(f)){
                check(Float.isFinite(q.x()+q.y()+q.z())&&q.u()>0&&q.v()>0&&q.u()<1&&q.v()<1,"atlas");
                if(boat)check(abs(q.x())<=EscortCourse.BEAM&&abs(q.z())<=EscortCourse.LENGTH&&
                    q.y()+EscortCourse.DECK>63&&q.y()+EscortCourse.DECK<71,"collision envelope");
            }
        }
    }
    private static void cloth(Face[] mesh){
        int white=0,gold=0;
        for(var f:mesh){
            if(f.a().u()<.81f)continue;
            int c=f.argb(),r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;
            if(r==g&&g==b)white++;
            else if(r>g&&g>b&&g>120)gold++;
            else throw new AssertionError("wrong sail colour");
        }
        check(white>=4&&gold==2*white,"broken diagonal");
        // Width of the billowing canvas in projection from either bow.
        for(int side:new int[]{-1,1}){
            double lo=100,hi=-100;
            for(var f:mesh)if(f.a().u()>.81f)for(var q:corners(f)){
                double a=q.x()*cos(.25)+side*q.z()*sin(.25);
                lo=min(lo,a);hi=max(hi,a);
            }
            check(hi-lo>.85,"end-on sail too narrow");
        }
    }
    public static void main(String[] args){
        for(var mesh:new Face[][]{CLOSE,FAR,RAKED,DISTANT})inspect(mesh,true);
        for(var mesh:new Face[][]{CHECKS,OAR,HOOK})inspect(mesh,false);
        for(int i=0;i<3;i++)for(var mesh:new Face[][]{HEAD[i],BELT[i],SHOULDER[i]})inspect(mesh,false);
        cloth(RAKED);cloth(DISTANT);
        int near=CLOSE.length+RAKED.length,far=FAR.length+DISTANT.length;
        check(near<450&&far*2<near,"mesh budget");
        check(CHECKS.length==8&&CHECKS[0].argb()!=CHECKS[1].argb(),"practice flag");
        for(int n=1;n<=3;n++)for(int i=-1;i<=1;i++){
            String key="deck/raid/"+n+"/"+(i==1?"port":i<0?"star":"hook")+"/sample";
            check(company(key)==n&&row(key)==i,"seat id");
        }
        for(String key:new String[]{"deck/escort/1","deck/raid/10/","deck/raid/4/hook/","deck/raid/0/port/a"})
            check(company(key)==0,"reserved crew");
        var lines=new EscortLines();
        int checks=0;
        double extent=0,low=100,high=-100,step=0;
        for(int side:new int[]{-1,1}){
            for(int j=0;j<720;j++){
                var f=ShipFrame.of(-12300.43,17125.27,j*.5f);
                lines.orient(f);
                for(int row=-1;row<=1;row++)for(double dx:new double[]{-.3,.3})for(double dz:new double[]{-.3,.3}){
                    double x=f.wx(u(side,row),v(row))+dx,z=f.wz(u(side,row),v(row))+dz;
                    double centre=f.z()+round((z-f.z())*2)*.5;
                    check(lines.strip(centre)&&x>=lines.low&&x<=lines.high,"unsupported feet");
                    checks++;
                }
            }
            var prev=foot(side,0);
            check(abs(prev.u()-side*(EscortCourse.NEAR-.52))<1e-7&&prev.y()==EscortCourse.DECK,"mount");
            for(int i=1;i<=40;i++){
                var next=foot(side,i/40.);
                double delta=hypot(next.u()-prev.u(),next.y()-prev.y());
                check(side*next.u()<=side*prev.u()&&next.v()==1.2&&delta<.35,"boarding step "+i+" "+delta);
                if(i==6)check(abs(next.u()-side*BOTTOM)<1e-7,"ladder foot");
                if(i==28)check(abs(next.u()-side*TOP)<1e-7&&abs(next.y()-68.07)<1e-6,"gunwale");
                step=max(step,delta);prev=next;
            }
            check(abs(prev.u()-side*3.10)<1e-6&&prev.y()==67,"boarding landing");
            for(int i=0;i<128;i++){
                double phase=phase(i/4,(i%4)*.25f);
                double pitch=dip(phase),yaw=sweep(phase);
                double y=HIGH-TIP*sin(pitch);
                low=min(low,y);high=max(high,y);
                for(var f:OAR)for(var q:corners(f)){
                    double x=PIN+(q.x()*cos(pitch)+q.y()*sin(pitch))*cos(yaw)+q.z()*sin(yaw);
                    extent=max(extent,x);
                    check(EscortCourse.NEAR-x>4.5,"oar hit merchantman");
                }
            }
        }
        check(low<-1.25&&high>-1.10&&extent<3.12,"oar never breaks water");
        System.out.printf(Locale.ROOT,"BLACKTIDE_OK close=%d far=%d footCorners=%d bladeX<=%.3f bladeY=%.3f..%.3f climbStep<=%.3f%n",
                near,far,checks,extent,low,high,step);
    }
}
