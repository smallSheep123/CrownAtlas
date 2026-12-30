package cn.crownatlas;

import static cn.crownatlas.WindshipRendererMesh.*;
import static cn.crownatlas.EscortLines.*;
import static java.lang.Math.*;

/** The dark hull and the white diagonal are the recognition marks. The
 * sail, the boat and the checked practice burgee share the trader sheet. */
final class BlacktideMesh {
    private BlacktideMesh(){}
    static final UV LINEN=new UV(418,170,91,43),HEMP=new UV(66,418,28,28),IRON=new UV(2,450,28,28);
    static final UV WOOD=new UV(65,449,30,30),TAR=new UV(162,322,348,60),DECK=new UV(2,226,156,188);
    static final int PALE=0xffffff,OCHRE=0xffae30,BLUE=0x407adb,MOSS=0x75995b;
    private static final int SOOT=0x959fb0;
    private static final double[] Y={0,-.27,-1.09,-1.67,-2.10};
    private static final double[] BEAM={1,.99,.90,.61,.10};
    private static final double[] RAIL={.49,.36,.25,.20,.22,.37,.57,.91};
    private static P at(int i,int side,int tier){
        double v=V[i],h=Y[tier]*(1-.40*pow(abs(v)/4,4));
        return p(side*W[i]*BEAM[tier],h,v*(1+.032*h));
    }
    private static P rail(int i,int side){return p(side*W[i],RAIL[i],V[i]);}
    // Constant square section. The main spars and braces all have depth.
    private static void timber(WindshipRendererMesh b,UV uv,P a,P z,double radius){
        double x=z.x()-a.x(),y=z.y()-a.y(),v=z.z()-a.z();
        double n=sqrt(x*x+y*y+v*v);
        double ux=0,uz=1,f=hypot(x,v);
        if(f>.0001){ux=-v/f;uz=x/f;}
        double rx=y*uz/n,ry=(v*ux-x*uz)/n,rz=-y*ux/n;
        P[] q=new P[8];
        for(int i=0;i<8;i++){
            P origin=i<4?a:z;
            double m=(i%4==1||i%4==2)?radius:-radius,k=(i%4<2)?-radius:radius;
            q[i]=p(origin.x()+ux*m+rx*k,origin.y()+ry*k,origin.z()+uz*m+rz*k);
        }
        b.quad(uv,q[3],q[2],q[1],q[0]);b.quad(uv,q[4],q[5],q[6],q[7]);
        for(int i=0;i<4;i++){int j=(i+1)%4;b.quad(uv,q[i],q[j],q[j+4],q[i+4]);}
    }
    private static Face[] hull(boolean near){
        var b=new WindshipRendererMesh();
        int end=V.length-1;
        for(int i=0;i<end;i++){
            double s=(V[i]+4)*.125,w=(V[i+1]-V[i])*.125;
            b.dye=0xb9ad98;
            b.quad(DECK.region(0,(float)(1-s-w),1,(float)w),at(i+1,-1,0),at(i+1,1,0),at(i,1,0),at(i,-1,0));
            b.dye=SOOT;
            b.quad(TAR,at(i,1,4),at(i+1,1,4),at(i+1,-1,4),at(i,-1,4));
            for(int side:new int[]{-1,1}){
                var uv=TAR.region((float)s,0,(float)w,1);
                for(int r=0;r<4;){
                    int k=near?r+1:r+2;
                    b.dye=near&&r==0?0xc7d0d8:SOOT;
                    P a=at(i,side,r),d=at(i,side,k),c=at(i+1,side,k),e=at(i+1,side,r);
                    if(side>0)b.quad(uv,a,e,c,d);else b.quad(uv,e,a,d,c);
                    r=k;
                }
                var a=rail(i,side);var d=rail(i+1,side);
                b.quad(uv,a,d,at(i+1,side,0),at(i,side,0));
                if(near){
                    b.dye=0xd6cdb7;
                    timber(b,WOOD,a,d,.033);
                    timber(b,IRON,at(i,side,1),at(i+1,side,1),.025);
                }
            }
        }
        for(int i:new int[]{0,end}){
            b.dye=SOOT;
            for(int j=0;j<4;j++)b.quad(TAR,at(i,1,j),at(i,-1,j),at(i,-1,j+1),at(i,1,j+1));
            b.quad(TAR,rail(i,-1),rail(i,1),at(i,1,0),at(i,-1,0));
        }
        // The stem follows the reserved point of the bow. No bowsprit
        // beyond the hull envelope and no tall shields across the thrower.
        b.dye=PALE;
        timber(b,IRON,p(0,-.86,3.82),p(0,1.12,3.97),.068);
        b.box(TAR,-.102,0,MAST-.102,.102,5.28,MAST+.102);
        b.box(WOOD,-1.18,.385,-.60,1.18,.48,-.16);
        if(near){
            for(int side:new int[]{-1,1}){
                b.box(TAR,side*.95-.061,.01,-.50,side*.95+.061,.386,-.26);
                b.box(IRON,side*1.30-.058,.17,-.85,side*1.30+.058,.50,-.71);
                timber(b,HEMP,p(side*.07,4.36,MAST),p(side*.98,.36,-3.23),.02);
                timber(b,HEMP,p(0,4.25,MAST),p(side*1.26,.24,-1.93),.017);
                b.box(HEMP,side*1.22-.05,.12,1.81,side*1.22+.05,.36,1.91);
            }
            for(double y:new double[]{.24,1.55,4.32,5.14})b.box(HEMP,-.116,y-.044,MAST-.116,.116,y+.044,MAST+.116);
            b.box(LINEN,-.072,.82,3.84,.072,.95,4.052);
        }
        return b.freeze();
    }
    private static P cloth(double t,double h){
        double crown=2.57+2.47*t,foot=.73+.63*t;
        return p(.17+.82*sin(t*PI)*sin(h*PI),crown+(foot-crown)*h,
                -3.48+2.40*t-.24*h*t);
    }
    private static double seam(double t,int row){
        return switch(row){case 0->0;case 1->.68-.54*t;case 2->.91-.59*t;default->1;};
    }
    private static Face[] sail(boolean near){
        var b=new WindshipRendererMesh();
        timber(b,WOOD,p(.17,2.51,-3.54),p(.17,5.11,-1.01),.057);
        timber(b,WOOD,cloth(0,1),cloth(1,1),.039);
        int n=near?9:4;
        for(int i=0;i<n;i++)for(int j=0;j<3;j++){
            double l=i/(double)n,r=(i+1.)/n;
            double a=seam(l,j),d=seam(l,j+1),e=seam(r,j),c=seam(r,j+1);
            b.dye=j==1?PALE:OCHRE;
            b.quad(LINEN.region((float)l,(float)a,1f/n,(float)(d-a)),
                    cloth(l,a),cloth(r,e),cloth(r,c),cloth(l,d));
        }
        if(near){
            b.dye=PALE;
            timber(b,HEMP,p(0,4.85,MAST),cloth(.9,0),.03);
            timber(b,HEMP,p(0,1.38,MAST),cloth(1,1),.03);
            for(int i=0;i<=4;i+=2){
                var q=cloth(i/4.,0);
                b.box(HEMP,q.x()-.066,q.y()-.048,q.z()-.054,q.x()+.066,q.y()+.069,q.z()+.054);
            }
        }
        return b.freeze();
    }
    private static Face[] training(){
        var b=new WindshipRendererMesh();
        for(int i=0;i<4;i++)for(int j=0;j<2;j++){
            double a=.09*sin(i*PI/2),c=.09*sin((i+1)*PI/2),z=i*-.35,y=j*-.35;
            b.dye=((i+j)&1)==0?BLUE:PALE;
            b.quad(LINEN,p(a,y,z),p(c,y,z-.35),p(c,y-.35,z-.35),p(a,y-.35,z));
        }
        return b.freeze();
    }
    static final Face[] CLOSE=hull(true),FAR=hull(false),RAKED=sail(true),DISTANT=sail(false),CHECKS=training();
}
