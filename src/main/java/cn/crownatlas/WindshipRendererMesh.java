package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;

/**
 * One metre per block. The gunwales follow the footprint used for deck
 * collisions, including the stepped ends and both three-metre openings.
 * The immutable pieces are built once, never in the per-ship render loop.
 */
final class WindshipRendererMesh {
    record P(float x,float y,float z){}
    record UV(float u,float v,float w,float h) {
        UV region(float a,float b,float c,float d){return new UV(u+a*w,v+b*h,c*w,d*h);}
    }
    record Vertex(float x,float y,float z,float u,float v){}
    record Face(Vertex a,Vertex b,Vertex c,Vertex d,float nx,float ny,float nz,int tone,boolean lit,int argb){
        Face(Vertex a,Vertex b,Vertex c,Vertex d,float nx,float ny,float nz,int tone,boolean lit){
            this(a,b,c,d,nx,ny,nz,tone,lit,0xff000000|tone*0x10101);
        }
    }
    static P p(double x,double y,double z){return new P((float)x,(float)y,(float)z);}
    private static P add(P a,P b){return p(a.x+b.x,a.y+b.y,a.z+b.z);}
    private static P diff(P a,P b){return p(a.x-b.x,a.y-b.y,a.z-b.z);}
    private static P cross(P a,P b){return p(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x);}
    private static P scale(P a,double length){
        double n=length/Math.sqrt(a.x*a.x+a.y*a.y+a.z*a.z);
        return p(a.x*n,a.y*n,a.z*n);
    }
    private static Vertex vertex(P a,double u,double v){return new Vertex(a.x,a.y,a.z,(float)(u/512),(float)(v/512));}
    private final List<Face> faces=new ArrayList<>();
    // Pre-multiply dye into the face once, not per vertex at render time.
    int dye=0xffffff;
    void quad(UV uv,P a,P b,P c,P d){
        var normal=scale(cross(diff(b,a),diff(d,a)),1);
        // Near-axis faces use the same sun and torch light as the world.
        int tone=(int)(225+25*normal.y+5*Math.abs(normal.x));
        double u=uv.u,v=uv.v,r=u+uv.w,t=v+uv.h;
        faces.add(new Face(vertex(a,u,v),vertex(b,r,v),vertex(c,r,t),vertex(d,u,t),
                normal.x,normal.y,normal.z,tone,uv==LAMP,0xff000000|
                        (dye>>16)*tone/255<<16|(dye>>8&255)*tone/255<<8|(dye&255)*tone/255));
    }
    private void top(UV uv,double a,double x,double y,double b,double z){
        quad(uv,p(a,y,z),p(x,y,z),p(x,y,b),p(a,y,b));
    }
    void box(UV uv,double a,double b,double c,double x,double y,double z){
        top(uv,a,x,y,c,z);
        quad(uv,p(a,b,c),p(x,b,c),p(x,b,z),p(a,b,z));
        quad(uv,p(a,y,c),p(x,y,c),p(x,b,c),p(a,b,c));
        quad(uv,p(x,y,z),p(a,y,z),p(a,b,z),p(x,b,z));
        quad(uv,p(x,y,c),p(x,y,z),p(x,b,z),p(x,b,c));
        quad(uv,p(a,y,z),p(a,y,c),p(a,b,c),p(a,b,z));
    }
    private void line(UV uv,P a,P b,double radius){
        // Two crossed ribbons keep the rigging readable end-on.
        P along=diff(b,a),east=scale(cross(along,Math.abs(along.y)>Math.abs(along.z)?Z:Y),radius);
        P up=scale(cross(east,along),radius);
        quad(uv,add(a,east),add(b,east),diff(b,east),diff(a,east));
        quad(uv,add(a,up),add(b,up),diff(b,up),diff(a,up));
    }
    Face[] freeze(){return faces.toArray(Face[]::new);}
    private static final P Y=p(0,1,0),Z=p(0,0,1);
    // Opposing sections deliberately share a chart, not overlapping geometry.
    private static final UV MAIN=new UV(0,0,256,168),FORE=new UV(256,0,256,168),
            ENSIGN=new UV(0,168,120,48),RIVAL=new UV(120,168,120,48),
            COMPASS=new UV(240,168,48,48),CASE=new UV(288,168,48,48),
            GRATE=new UV(336,168,48,48),LAMP=new UV(384,168,32,48),
            CANVAS=new UV(416,168,96,48),PLANK=new UV(0,224,160,192),
            WALE=new UV(160,224,352,96),TAR=new UV(160,320,352,64),
            GOLD=new UV(160,384,352,32),BLUE=new UV(160,416,352,32),
            IRON=new UV(160,448,352,32),BEAM=new UV(160,480,352,32),
            FIR=new UV(0,416,32,32),BRASS=new UV(32,416,32,32),
            HEMP=new UV(64,416,32,32),DARK=new UV(96,416,32,32),
            LASH=new UV(128,416,32,32),STEEL=new UV(0,448,32,32),
            PAINT=new UV(32,448,32,32),OAK=new UV(64,448,32,32);
    private static final double[] LEVEL={0,-.16,-.66,-.8,-2.55,-2.8,-3.12,-4.26,-4.95};
    private static final double[] WIDTH={1,1,.998,1.013,.985,1,.96,.73,.29};
    private static final double[] LENGTH={1,1,.999,1,.974,.97,.96,.89,.78};
    private static final UV[] STRAKE={GOLD,BLUE,IRON,WALE,BEAM,TAR,TAR,TAR};
    private static P rib(P a,int k){
        // Blend the stepped ends into a fine stem below the sheer strake.
        // Project each corner along its diagonal, preserving the vertex order
        // and keeping every deck edge and stanchion at its collision coordinate.
        double inset=k>=4?.5*Math.max(0,Math.abs(a.x)+Math.abs(a.z)-12.5):0;
        return p((a.x-Math.copySign(inset,a.x))*WIDTH[k],LEVEL[k],
                (a.z-Math.copySign(inset,a.z))*LENGTH[k]);
    }
    // Three clear metres between the inside faces of the two gangway posts.
    private static final float GATE_POST=1.625f;
    private void side(P a,P b,boolean far){
        double span=Math.abs(b.z-a.z)+Math.abs(b.x-a.x);
        int[] layers=far?new int[]{0,2,4,8}:new int[]{0,1,2,3,4,5,6,7,8};
        for(int j=1;j<layers.length;j++){
            int hi=layers[j-1],lo=layers[j];
            UV map=far?(j==1?BLUE:j==2?WALE:TAR):STRAKE[hi];
            // Keep horizontal planking to scale on both the stem and midbody.
            float start=(float)(Math.abs(a.z+a.x)%3/22);
            var strip=map.region(start,0,(float)(span/22),1);
            quad(strip,rib(a,hi),rib(b,hi),rib(b,lo),rib(a,lo));
        }
        // Close the hull beneath the waterline, including the triangular ends.
        var lowA=rib(a,8);var lowB=rib(b,8);
        quad(TAR,lowB,lowA,p(lowA.x*.08,-5,lowA.z*.08),p(lowB.x*.08,-5,lowB.z*.08));
    }
    private void rail(P a,P b,boolean far){
        double x1=Math.min(a.x,b.x),x2=Math.max(a.x,b.x);
        double z1=Math.min(a.z,b.z),z2=Math.max(a.z,b.z);
        if(!far){
            // Fit timbers into the posts, without coplanar surfaces at joints.
            box(DARK,a.x-.125,0,a.z-.125,a.x+.125,1.065,a.z+.125);
            double dx=x1==x2?.085:-.10,dz=z1==z2?.085:-.10;
            box(PAINT,x1-dx,.16,z1-dz,x2+dx,.42,z2+dz);
            box(FIR,x1-dx,.83,z1-dz,x2+dx,1,z2+dz);
        }else{
            box(FIR,x1-.085,.23,z1-.085,x2+.085,1,z2+.085);
        }
    }
    // A bedroll on the open starboard deck, centred at (-2.70,-6.65).
    // Soft layers stay within a carpet's height, clear of the wheel and cargo.
    private void bedroll(){
        box(CANVAS,-3.20,.003,-7.65,-2.20,.016,-5.65);
        dye=0x357bb2;
        box(CANVAS,-3.19,.015,-7.13,-2.21,.033,-5.66);
        dye=0xffffff;
        top(CANVAS,-3.19,-2.21,.037,-5.92,-5.88);
        top(GOLD,-3.19,-2.21,.037,-5.84,-5.76);
        // Turned-down linen and a small bolster at the stern end.
        box(CANVAS,-3.20,.032,-7.14,-2.20,.049,-6.98);
        box(CANVAS,-3.07,.015,-7.58,-2.33,.058,-7.23);
        for(double x:new double[]{-3.00,-2.44})
            top(PAINT,x,x+.04,.062,-7.58,-7.23);
    }
    private static Face[] ship(boolean far){
        var h=new WindshipRendererMesh();
        // Floors are one surface only. No plates protrude into the aisle.
        for(int i=-12;i<=12;i++){
            double width=ShipFrame.halfWidth(i);
            var boards=PLANK.region((float)((5-width)/10),Math.floorMod(i,12)/12f,(float)(width/5),1/12f);
            h.top(boards,-width,width,0,i-.5,i+.5);
        }
        var edge=new ArrayList<P>();
        for(int s:new int[]{1,-1}){
            for(double z:new double[]{-8.5,-6,-3.5,-GATE_POST,GATE_POST,3.5,6,8.5})edge.add(p(s*4.5,0,s*z));
            for(int i=1;i<=4;i++){
                edge.add(p(s*(4.5-i),0,s*(7.5+i)));
                edge.add(p(s*(4.5-i),0,s*(8.5+i)));
            }
            for(int i=1;i<=4;i++){
                edge.add(p(s*(.5-i),0,s*(13.5-i)));
                edge.add(p(s*(.5-i),0,s*(12.5-i)));
            }
        }
        for(int i=0;i<edge.size();i++){
            var a=edge.get(i);var b=edge.get((i+1)%edge.size());
            h.side(a,b,far);
            if(a.z==-b.z&&Math.abs(a.z)==GATE_POST){
                if(!far)h.box(DARK,a.x-.125,0,a.z-.125,a.x+.125,1.065,a.z+.125);
            }else h.rail(a,b,far);
        }
        h.box(DARK,-.6,-5,-9.8,.6,-4.93,9.8);
        h.top(COMPASS,-.94,.94,.009,7.06,8.94);
        h.top(GRATE,-1.15,1.15,.009,-1.35,1.35);
        if(!far)h.bedroll();
        // Flush brass corners on the planks mark the six cargo footprints
        // even when the vessel is empty. They never project into the aisle.
        if(!far)for(int i=0;i<6;i++){
            double x=ShipFrame.crateX(i),z=ShipFrame.crateZ(i);
            for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
                double u=x+.427*sx,v=z+.427*sz;
                h.top(BRASS,u-.032,u+.032,.011,v-.032-.16*(sz>0?1:0),v+.032+.16*(sz<0?1:0));
                double mid=u-.112*sx;
                h.top(BRASS,mid-.08,mid+.08,.011,v-.032,v+.032);
            }
        }
        for(int s:new int[]{-1,1}){
            h.box(DARK,-.21,-1.2,s*12.39-.12,.21,1.72,s*12.39+.12);
            h.box(BRASS,-.24,1.48,s*12.39-.17,.24,1.79,s*12.39+.17);
            for(int i:new int[]{-1,1}){
                double x=i*3.47,z=s*9.36;
                h.box(DARK,x-.11,0,z-.11,x+.11,1.68,z+.11);
                h.box(LAMP,x-.177,1.68,z-.177,x+.177,2.15,z+.177);
                h.box(STEEL,x-.218,2.15,z-.218,x+.218,2.24,z+.218);
                if(!far)h.box(BRASS,x-.09,2.24,z-.09,x+.09,2.36,z+.09);
            }
        }
        for(int z:new int[]{-5,5}){
            double height=z<0?18.7:15.3;
            h.box(DARK,-.36,0,z-.36,.36,.74,z+.36);
            h.box(FIR,-.25,.74,z-.25,.25,height*.68,z+.25);
            h.box(FIR,-.145,height*.68,z-.145,.145,height,z+.145);
            h.box(BRASS,-.18,height-.11,z-.18,.18,height+.16,z+.18);
            double nest=z<0?12.37:10.8;
            h.box(DARK,-.87,nest-.14,z-.81,.87,nest+.08,z+.81);
            h.box(PAINT,-.76,nest+.08,z-.69,.76,nest+.65,z+.69);
            if(!far){
                for(double y:new double[]{.65,2.71,6.24,nest-1,nest+.58}){
                    double radius=y<1?.39:y>nest?.78:.28;
                    h.box(y>nest?BRASS:LASH,-radius,y,z-radius,radius,y+.125,z+radius);
                }
                for(int s:new int[]{-1,1}){
                    P peak=p(s*.54,nest,z);
                    // Keep both stays abaft the yard, clear of a billowing sail.
                    double aft=z<0?-8.5:GATE_POST;
                    h.line(HEMP,p(s*4.5,.93,aft),peak,.042);
                    h.line(HEMP,p(s*4.5,.93,z),peak,.042);
                    for(int r=1;r<15;r++){
                        double t=r/16.0,x=s*(4.5-3.96*t),y=.93+(nest-.93)*t;
                        h.line(LASH,p(x,y,aft+(z-aft)*t),p(x,y,z),.024);
                    }
                }
            }
        }
        for(double[] a:new double[][]{{-5,12,7.15},{-5,16.4,4.72},{5,10.4,5.73}}){
            double z=a[0]+.45,y=a[1],x=a[2];
            h.box(DARK,-x,y-.12,z-.11,x,y+.12,z+.11);
            if(!far)for(int i:new int[]{-1,1})h.line(HEMP,p(0,y+2,a[0]),p(x*i*.93,y,z),.033);
        }
        h.line(HEMP,p(0,18.54,-5),p(0,14.96,5),.052);
        h.line(HEMP,p(0,15,5),p(0,1.62,12.41),.052);
        h.line(HEMP,p(0,17.64,-5),p(0,1.69,-12.41),.052);
        h.box(DARK,-.176,0,-7.93,.176,1.38,-7.55);
        h.box(BRASS,-.14,1.19,-8.16,.14,1.44,-7.5);
        return h.freeze();
    }
    private static P wheelPoint(double angle,double r,double lateral,double z){
        return p(r*Math.cos(angle)-lateral*Math.sin(angle),r*Math.sin(angle)+lateral*Math.cos(angle),z);
    }
    private void wheelTimber(UV wood,P a,P b,P c,P d){
        P depth=p(0,0,-a.z*2);
        var e=add(a,depth);var f=add(b,depth);var g=add(c,depth);var h=add(d,depth);
        quad(wood,a,b,c,d);
        quad(wood,h,g,f,e);
        quad(wood,c,b,f,g);
        quad(wood,a,d,h,e);
    }
    private static Face[] wheel(){
        var b=new WindshipRendererMesh();
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6,next=(i+1)*Math.PI/6;
            double x=Math.cos(a),y=Math.sin(a);
            b.wheelTimber(FIR,wheelPoint(a,.628,0,-.072),wheelPoint(a,.492,0,-.072),
                    wheelPoint(next,.492,0,-.072),wheelPoint(next,.628,0,-.072));
            if((i&1)==0){
                b.wheelTimber(OAK,wheelPoint(a,.075,-.047,-.045),wheelPoint(a,.075,.047,-.045),
                        wheelPoint(a,.735,.047,-.045),wheelPoint(a,.735,-.047,-.045));
                b.box(BRASS,.733*x-.065,.733*y-.065,-.07,.733*x+.065,.733*y+.065,.07);
                b.box(BRASS,.56*x-.028,.56*y-.028,-.084,.56*x+.028,.56*y+.028,.084);
            }
        }
        b.box(BRASS,-.135,-.135,-.099,.135,.135,.099);
        b.box(STEEL,-.058,-.058,-.115,.058,.058,.115);
        return b.freeze();
    }
    private static Face[] ropeGate(int s){
        var b=new WindshipRendererMesh();
        for(double y:new double[]{.48,.93}){
            for(int k=0;k<4;k++){
                double a=(k-2)*GATE_POST/2,c=(k-1)*GATE_POST/2;
                b.line(HEMP,p(s*4.47,y-.15+a*a/17,a),p(s*4.47,y-.15+c*c/17,c),.053);
            }
        }
        return b.freeze();
    }
    private static Face[] load(int i){
        var b=new WindshipRendererMesh();
        double x=ShipFrame.crateX(i),z=ShipFrame.crateZ(i);
        b.box(CASE,x-.48,0,z-.48,x+.48,.95,z+.48);
        if(i==0||i==3)b.box(PAINT,x-.45,.95,z-.46,x+.45,.99,z+.46);
        return b.freeze();
    }
    // Local space under the yard. Vertical scale reefs the sail, depth
    // scale supplies the pull of the wind. Each seam meets its neighbour.
    private static P cloth(double u,double v){
        double x=(2*u-1)*(1-.07*v);
        double y=-v*(1+.06*(1-x*x));
        double z=Math.sin(Math.PI*v)*(.34+.66*Math.sin(Math.PI*u))+.14*v;
        return p(x,y,z);
    }
    private static Face[] sail(UV uv,boolean far){
        var b=new WindshipRendererMesh();
        int nx=far?4:12,ny=far?3:8;
        for(int i=0;i<nx;i++)for(int j=0;j<ny;j++){
            float a=i/(float)nx,c=(i+1f)/nx,d=j/(float)ny,e=(j+1f)/ny;
            b.quad(uv.region(a,d,c-a,e-d),cloth(a,d),cloth(c,d),cloth(c,e),cloth(a,e));
        }
        return b.freeze();
    }
    private static Face[] colours(UV uv){
        var b=new WindshipRendererMesh();
        for(int i=0;i<6;i++){
            float u=i/6f,v=(i+1)/6f;
            double a=.18*Math.sin(7*u),c=.18*Math.sin(7*v);
            b.quad(uv.region(u,0,v-u,1),p(a,0,-3*u),p(c,0,-3*v),p(c,-1.17,-3*v),p(a,-1.17,-3*u));
        }
        return b.freeze();
    }

    // Hand props use the same texel colours as the working rig. No new
    // texture upload, inventory items or dynamic geometry in the render loop.
    private static P hempPoint(double x,int edge){
        double a=edge*Math.PI/6+x*19.8;
        double r=switch(edge&3){case 0->.014;case 2->.021;default->.019;};
        return p(x,r*Math.cos(a),r*Math.sin(a));
    }
    private static Face[] hawser(boolean splice){
        var b=new WindshipRendererMesh();
        // Let both ends of a long pull run off the edge of a wide
        // first-person view. Only the short piece has a visible end.
        double a=splice?.41:2.6;
        int steps=splice?40:196;
        // Three strands wind around the same centre. The narrower seams
        // and their shadows travel with the rope as the hands pull.
        for(int i=0;i<steps;i++){
            double x=-a+i*(2*a/steps),end=x+2*a/steps;
            for(int edge=0;edge<12;edge++){
                b.quad(HEMP,hempPoint(x,edge),hempPoint(x,edge+1),
                        hempPoint(end,edge+1),hempPoint(end,edge));
                if((edge&3)==0||(edge&3)==3){
                    int last=b.faces.size()-1;
                    var f=b.faces.get(last);
                    b.faces.set(last,new Face(f.a,f.b,f.c,f.d,f.nx,f.ny,f.nz,f.tone*7/10,false));
                }
            }
        }
        if(splice){
            b.box(HEMP,-.092,-.044,-.031,.071,.007,.024);
            for(int j=0;j<4;j++){
                double x=.035*j-.073;
                b.box(j==1?DARK:LASH,x,-.049,-.034,x+.024,.032,.035);
            }
            b.box(FIR,.048,-.036,.013,.19,-.009,.039);
            b.box(BRASS,.174,-.04,.010,.197,-.005,.042);
        }
        return b.freeze();
    }
    private static Face[] spyglass(){
        var b=new WindshipRendererMesh();
        b.box(DARK,-.32,-.045,-.045,.32,.045,.045);
        b.box(BRASS,-.35,-.059,-.059,-.155,.059,.059);
        b.box(DARK,-.36,-.053,-.053,-.34,.053,.053);
        b.box(PAINT,-.366,-.039,-.039,-.359,.039,.039);
        b.box(BRASS,-.17,-.065,-.065,-.139,.065,.065);
        b.box(BRASS,.01,-.049,-.049,.046,.049,.049);
        b.box(BRASS,.185,-.039,-.039,.328,.039,.039);
        b.box(DARK,.303,-.056,-.056,.36,.056,.056);
        b.box(BRASS,.346,-.063,-.063,.374,.063,.063);
        return b.freeze();
    }
    static final Face[] HAWSER=hawser(false),SPLICE=hawser(true),SCOPE=spyglass();

    private static Face[] mooring(boolean hook){
        var b=new WindshipRendererMesh();
        if(!hook)b.box(HEMP,0,-.018,-.018,1,.018,.018);
        else{
            // Hook and shank are wrapped. The white band and two tails
            // distinguish practice gear from the ironwork on the hull.
            UV red=RIVAL.region(.30f,.16f,.10f,.20f);
            b.box(HEMP,-.11,.015,-.064,.26,.123,.064);
            b.box(DARK,-.128,-.31,-.06,-.043,.074,.06);
            b.box(HEMP,-.105,-.31,-.06,.03,-.246,.06);
            b.box(BRASS,.095,.026,-.08,.205,.143,.08);
            b.box(red,-.156,-.177,-.094,.056,.13,.094);
            b.box(CANVAS,-.166,-.078,-.099,.066,-.015,.099);
            b.box(red,-.149,-.417,-.123,-.104,-.11,-.025);
            b.box(red,-.162,-.337,.015,-.117,-.128,.129);
        }
        return b.freeze();
    }
    private static Face[] weight(){
        var b=new WindshipRendererMesh();
        b.box(STEEL,-.08,-.23,-.08,.08,-.03,.08);
        b.box(IRON,-.105,-.29,-.105,.105,-.21,.105);
        b.box(BRASS,-.049,-.04,-.049,.049,.04,.049);
        return b.freeze();
    }
    static final Face[] LEAD=weight();
    static final Face[] PADDED_HOOK=mooring(true),TRAINING_LINE=mooring(false);
    static final Face[] NEAR=ship(false),FAR=ship(true),WHEEL=wheel(),LEFT_GATE=ropeGate(-1),RIGHT_GATE=ropeGate(1);
    static final Face[][] CARGO={load(0),load(1),load(2),load(3),load(4),load(5)};
    static final Face[][] LARGE={sail(MAIN,false),sail(MAIN,true)},SMALL={sail(FORE,false),sail(FORE,true)};
    static final Face[] HOUSE=colours(ENSIGN),DRILL=colours(RIVAL);
}
