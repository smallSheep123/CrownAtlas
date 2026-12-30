package cn.crownatlas;

import java.util.ArrayList;
import static java.lang.Math.*;
import static cn.crownatlas.WindshipRendererMesh.Face;
import static cn.crownatlas.WindshipRendererMesh.Vertex;

/** Copper-banded exercise cutter. All woodwork, strakes, fittings, shield
 * bosses and spars have depth. The existing trader atlas is the only skin. */
final class EscortBoatMesh {
    private record P(double x,double y,double z){
        P plus(P p){return new P(x+p.x,y+p.y,z+p.z);}
        P sub(P p){return new P(x-p.x,y-p.y,z-p.z);}
        P scale(double a){return new P(x*a,y*a,z*a);}
        P cross(P p){return new P(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);}
        P unit(){return scale(1/sqrt(x*x+y*y+z*z));}
        Vertex uv(double u,double v){return new Vertex((float)x,(float)y,(float)z,(float)(u/512),(float)(v/512));}
    }
    private record Skin(double x,double y,double w,double h){
        Skin part(double a,double b,double c,double d){return new Skin(x+w*a,y+h*b,w*c,h*d);}
    }
    private static final Skin RED=new Skin(126,174,9,15),TEAL=new Skin(33,449,30,30),OAK=new Skin(65,449,30,30),
            GOLD=new Skin(33,417,30,30),ROPE=new Skin(65,417,30,30),IRON=new Skin(1,449,30,30),
            DARK=new Skin(97,417,30,30),PINE=new Skin(1,417,30,30),SAIL=new Skin(417,169,94,46),
            DECK=new Skin(1,225,158,190),PALE=new Skin(161,385,350,30),
            WOOD=new Skin(161,225,350,94),TAR=new Skin(161,321,350,62),LAMP=new Skin(385,169,30,46);
    private static final P UP=new P(0,1,0),FORE=new P(0,0,1);
    private final ArrayList<Face> faces=new ArrayList<>();
    private static P p(double x,double y,double z){return new P(x,y,z);}
    private void quad(Skin s,P a,P b,P c,P d){
        var n=b.sub(a).cross(d.sub(a)).unit();
        int shade=(int)(226+24*n.y+4*abs(n.x));
        faces.add(new Face(a.uv(s.x,s.y),b.uv(s.x+s.w,s.y),c.uv(s.x+s.w,s.y+s.h),d.uv(s.x,s.y+s.h),
                (float)n.x,(float)n.y,(float)n.z,shade,s==LAMP));
    }
    private void beam(Skin material,P a,P b,double breadth,double depth){
        var axis=b.sub(a).unit();
        var w=axis.cross(abs(axis.y)>.92?FORE:UP).unit().scale(breadth);
        var h=axis.cross(w).unit().scale(depth);
        P p=a.plus(w).plus(h),q=a.sub(w).plus(h),r=a.sub(w).sub(h),s=a.plus(w).sub(h);
        P v=b.plus(w).plus(h),t=b.sub(w).plus(h),u=b.sub(w).sub(h),z=b.plus(w).sub(h);
        quad(material,s,r,q,p);quad(material,v,t,u,z);
        quad(material,p,q,t,v);quad(material,q,r,u,t);
        quad(material,r,s,z,u);quad(material,s,p,v,z);
    }
    private void box(Skin m,double x,double y,double z,double rx,double ry,double rz){
        beam(m,p(x,y,z-rz),p(x,y,z+rz),rx,ry);
    }
    private Face[] finish(){return faces.toArray(Face[]::new);}
    private static final double[] DEPTH={0,-.19,-.39,-.74,-1.02,-1.28,-1.73,-2.1};
    private static final double[] FORM={1,1,.972,.93,.855,.735,.46,.13};
    private static final Skin[] ROW={RED,PALE,WOOD,WOOD,TEAL,TAR,TAR};
    private P section(int index,int side,int depth){
        double v=EscortLines.V[index],w=EscortLines.W[index];
        double y=DEPTH[depth]*(1-.42*pow(abs(v)/4,4));
        return p(side*w*FORM[depth],y,v*(1+.032*y));
    }
    private void hull(boolean lighter){
        int end=EscortLines.V.length-1;
        for(int i=0;i<end;i++){
            double lo=(EscortLines.V[i]+4)/8,hi=(EscortLines.V[i+1]+4)/8;
            quad(DECK.part(0,1-hi,1,hi-lo),section(i+1,-1,0),section(i+1,1,0),section(i,1,0),section(i,-1,0));
            quad(TAR,section(i,1,7),section(i+1,1,7),section(i+1,-1,7),section(i,-1,7));
            for(int s:new int[]{-1,1}){
                for(int r=0;r<ROW.length;r++){
                    var row=ROW[r].part(lo,0,hi-lo,1);
                    P a=section(i,s,r),b=section(i+1,s,r),c=section(i+1,s,r+1),d=section(i,s,r+1);
                    if(s>0)quad(row,a,b,c,d);else quad(row,b,a,d,c);
                    if(r==2||r==4)beam(r==2?DARK:OAK,a,b,.034,.049);
                }
                double h0=.27+pow(abs(EscortLines.V[i])/4,4)*.49;
                double h1=.27+pow(abs(EscortLines.V[i+1])/4,4)*.49;
                P a=section(i,s,0),b=section(i+1,s,0);
                P top=a.plus(p(0,h0,0)),next=b.plus(p(0,h1,0));
                beam(OAK,a,top,.046,.047);
                beam(DARK,top,next,.065,.055);
                beam(GOLD,top.plus(p(0,.053,0)),next.plus(p(0,.053,0)),.04,.014);
                P lip=p(-s*.058,0,0);
                quad(WOOD,a,b,next,top);
                quad(PINE,b.plus(lip),a.plus(lip),top.plus(lip),next.plus(lip));
            }
        }
        for(int r=0;r<7;r++)for(int i:new int[]{0,end})
            quad(r<3?WOOD:TAR,section(i,-1,r),section(i,+1,r),section(i,+1,r+1),section(i,-1,r+1));
        // Keel, raised stem, gilded cap, sternpost and tiller.
        beam(TAR,p(0,-2.06,-2.23),p(0,-2.06,2.2),.115,.07);
        beam(DARK,p(0,-1.08,3.66),p(0,.97,3.96),.07,.083);
        beam(GOLD,p(0,.74,3.9),p(0,.98,3.96),.081,.09);
        beam(DARK,p(0,-1.24,-3.84),p(0,.8,-3.91),.073,.066);
        box(TAR,0,-.75,-3.95,.089,.66,.1);
        if(lighter){
            // The right-hand steering post is forward of the sternpost.
            // Bring the cross handle to the helmsman's outstretched hands.
            beam(OAK,p(0,.73,-3.91),p(-.12,1.10,-2.28),.046,.047);
            beam(OAK,p(-.12,1.10,-2.28),p(.95,1.10,-2.06),.050,.046);
            for(double u:new double[]{.25,.68})box(ROPE,u,1.10,-2.255+u*.205,.073,.055,.055);
        }else beam(OAK,p(0,.73,-3.91),p(-.28,.62,-2.5),.046,.047);
        for(double v:new double[]{-2.6,-.58,2.48}){
            double w=v<-.9?.98:v<0?1.25:1;
            box(PINE,0,.22,v,w,.064,.16);
            for(int s:new int[]{-1,1})box(OAK,.73*s,.11,v,.07,.11,.09);
        }
        for(int s:new int[]{-1,1}){
            // A pair of shipped oars stowed lengthwise, clear of the channel.
            box(OAK,s*1.045,.33,-.13,.035,.043,1.87);
            box(PINE,s*1.045,.329,-1.77,.105,.052,.48);
            for(double v:new double[]{-.62,1.45})box(ROPE,s*1.045,.32,v,.053,.06,.046);
            if(lighter){
                // A pair of unequal crates lashed under the foot of the sail.
                double x=s*.50,h=s>0?.40:.30;
                box(s>0?OAK:PINE,x,h,.20,.40,h,.49);
                for(double y:new double[]{.05,h*2-.05})box(DARK,x,y,.20,.42,.04,.51);
                for(double d:new double[]{-.24,.24})box(ROPE,x+d,h,.20,.028,h+.025,.52);
            }else{
                shield(s,-1.88);shield(s,-.64);shield(s,.6);
            }
        }
        box(DARK,0,2.57,EscortLines.MAST,.091,2.64,.091);
        for(double h:new double[]{.17,1.7,4.37,5.14})box(ROPE,0,h,EscortLines.MAST,.108,.065,.108);
        box(GOLD,0,5.23,EscortLines.MAST,.113,.053,.113);
        for(int side:new int[]{-1,1}){
            beam(ROPE,p(side*.04,4.32,EscortLines.MAST),p(side*1.18,.28,-2),.016,.016);
            beam(ROPE,p(side*.035,3.9,EscortLines.MAST),lighter?p(side*.93,.28,2.53):p(side*.4,.55,3.53),.012,.012);
        }
        // Lantern sheltered at the stern, with solid bands and louvers.
        box(DARK,.48,.64,-3.45,.066,.64,.064);
        box(LAMP,.48,1.28,-3.45,.102,.15,.102);
        for(double y:new double[]{1.11,1.43})box(IRON,.48,y,-3.45,.135,.031,.135);
        box(GOLD,.48,1.49,-3.45,.04,.03,.04);
    }
    private static P round(double x,double z,double r,double angle){
        return p(x,-.116+r*sin(angle),z+r*cos(angle));
    }
    private void shield(int side,double z){
        double x=side*(z<-.8?1.329:1.36);
        for(int i=0;i<12;i++){
            double a=i*PI/6,b=a+PI/6;
            P u=round(x,z,.346,a),v=round(x,z,.346,b);
            P r=round(x+side*.035,z,.305,a),s=round(x+side*.035,z,.305,b);
            quad(GOLD,u,v,s,r);
            quad(i%6<3?RED:SAIL,r,s,round(x+side*.05,z,.071,b),round(x+side*.05,z,.071,a));
            quad(IRON,u,round(x-side*.045,z,.346,a),round(x-side*.045,z,.346,b),v);
        }
        box(GOLD,x+side*.041,-.116,z,.038,.08,.08);
    }
    private P cloth(double t,double h){
        double yTop=4.57-2.45*t,yLow=lighter?2.02:.89+.95*t;
        double fullness=.32*sin(PI*t)*sin(PI*h);
        return p(-.47+1.21*t+.84*fullness,yTop+(yLow-yTop)*h,-3.29+3.35*t+.12*fullness);
    }
    private void sail(){
        beam(DARK,p(-.51,4.65,-3.4),p(.79,2.02,.19),.056,.063);
        beam(OAK,cloth(0,1),cloth(1,1),.044,.041);
        beam(ROPE,p(0,3.17,EscortLines.MAST),cloth(.57,0),.039,.039);
        beam(ROPE,p(0,1.44,EscortLines.MAST),cloth(.57,1),.034,.034);
        beam(ROPE,p(0,4.46,EscortLines.MAST),cloth(.41,0),.015,.015);
        for(int i=0;i<10;i++)for(int j=0;j<8;j++){
            double t=i/10.,r=(i+1)/10.,a=j/8.,b=(j+1)/8.;
            Skin s=i==0||j==7||j==0?(lighter?TEAL:RED):i==1?GOLD:SAIL.part(t,a,.1,.125);
            quad(s,cloth(t,a),cloth(r,a),cloth(r,b),cloth(t,b));
        }
        for(int i=0;i<=10;i+=2){
            double t=i/10.;
            beam(ROPE,cloth(t,.015),cloth(t,0).plus(p(0,.06,0)),.027,.025);
        }
    }
    private boolean lighter;
    private static Face[] build(boolean canvas,boolean lighter){
        var mesh=new EscortBoatMesh();
        mesh.lighter=lighter;
        if(canvas)mesh.sail();else mesh.hull(lighter);
        return mesh.finish();
    }
    static final Face[] WOODWORK=build(false,false),LATEEN=build(true,false),COLOURS=BlacktideMesh.CHECKS;
    static final Face[] LIGHTER=build(false,true),REEFED=build(true,true);
}
