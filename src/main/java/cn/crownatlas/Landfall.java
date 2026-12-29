package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;

/**
 * Surveyed sea stacks and small reefs. An island is a single continuous
 * field, trimmed once, then clipped by the chunk writer. Local -v faces
 * the shipping lane. Variants change the ridges, breaches and tributary
 * rocks in addition to changing handedness. No new graph destinations.
 */
final class Landfall {
    enum Kind { SLATE, FANG, FIR, ICE, SALT, STRAND, ARCHIPELAGO, TWIN, OCHRE, BASALT, CONE, SHEAR, CROWN, RIFT }
    enum Detail { NONE, CRANE, SPAR, NET, POSTS, STEPS, POLE, CAIRN, TRIPOD, TREE, RUIN }
    final int id,x,z,turn,a,b,rise,style,dx,dz,rx,rz;
    final Kind kind;
    final Detail detail;
    // The small grids contain offsets above Y=63 or positive distances
    // to the nearest above-water cell. They never depend on chunk order.
    private final byte[] height;
    private final float[] coast;
    final int peakU,peakV;
    Landfall(int id,int x,int z,int turn,int a,int b,Kind kind,int rise,int style,Detail detail){
        this.id=id;this.x=x;this.z=z;this.turn=turn;this.kind=kind;this.detail=detail;
        this.a=a;this.b=b;this.rise=rise;this.style=style;
        dx=Routes.DX[turn];dz=Routes.DZ[turn];rx=dx==0?b:a;rz=dz==0?b:a;
        int count=(2*a+1)*(2*b+1);
        height=new byte[count];coast=new float[count];
        int highest=0,pu=0,pv=0;
        for(int v=-b;v<=b;v++)for(int u=-a;u<=a;u++){
            int edge=min(a-abs(u),b-abs(v));
            double h=shape(u,v);
            // Avoid a cliff sliced at the boundary of the survey grid.
            int q=(int)floor(max(0,h)*fade((edge-2)/6.));
            if(q>highest){highest=q;pu=u;pv=v;}
            height[idx(u,v)]=(byte)q;
            coast[idx(u,v)]=q>0?0:1000;
        }
        peakU=pu;peakV=pv;
        for(int s:new int[]{1,-1}){
            for(int v=-b*s;v!=(b+1)*s;v+=s)for(int u=-a*s;u!=(a+1)*s;u+=s){
                int i=idx(u,v);
                if(coast[i]>0){
                    float straight=min(distance(u-s,v),distance(u,v-s))+1;
                    float diagonal=min(distance(u-s,v-s),distance(u+s,v-s))+1.414214f;
                    coast[i]=min(coast[i],min(straight,diagonal));
                }
            }
        }
    }
    private int idx(int u,int v){return (v+b)*(2*a+1)+u+a;}
    int worldX(int u,int v){return x+u*dx-v*dz;}
    int worldZ(int u,int v){return z+u*dz+v*dx;}
    int height(int u,int v){return abs(u)>a||abs(v)>b?0:height[idx(u,v)];}
    float distance(int u,int v){return abs(u)>a||abs(v)>b?1000:coast[idx(u,v)];}
    int floorAt(int u,int v,int bed){
        int h=height(u,v);
        if(h!=0)return SEA+h;
        double d=distance(u,v);
        if(d>=12)return bed;
        // A shallow skirt follows the *coastline*, not the bounding box.
        // At its edge it fades into the old bed without a square cut.
        double taper=fade(min(a-abs(u),b-abs(v))/4.)*fade((12-d)/5.);
        double shelf=SEA-max(1,.53*d+.10*d*d+noise(134,u+x,v+z,4));
        return max(bed,(int)floor(mix(bed,shelf,taper)));
    }
    int notch(int u,int v){
        if((kind!=Kind.SALT&&kind!=Kind.SLATE&&kind!=Kind.OCHRE)||v>=0||height(u,v)<8)return 0;
        // Rain and surf only undercut an outside edge with a continuous
        // ceiling back to a solid supporting column.
        if(height(u,v-1)>1||height(u,v+1)<8||height(u,v+2)<6)return 0;
        return height(u,v)>12?3:2;
    }
    private static double sq(double d){return d*d;}
    private static double mass(double x,double z,double w,double d,double top,double power){
        return top*(1-pow(sq(x/w)+sq(z/d),power/2));
    }
    private double shape(int u,int v){
        int n=abs(style),seed=929+37*id;
        double h=rise;
        double grit=noise(seed+3,x+u,z+v,2.2),fold=noise(seed,x+u,z+v,6.4);
        double s=(style<0?-u:u)/(a-4.)+.042*fold+.021*grit;
        double t=v/(b-4.)+.072*fold+.023*grit;
        double rough=.75*grit+.44*fold;
        double ridge;
        switch(kind){
            case SLATE -> {
                // Interleaved downward-dipping beds, with a wave-cut face.
                ridge=-100;
                for(int j=-1;j<=1;j++){
                    double k=s+.17*j-.09*(n-2);
                    double g=t-.31*j+.18*s-.09*sin(5*s+n);
                    double cap=h*(.81-.19*j-(.33-.055*j)*k-.56*sq(k+.05));
                    double edge=max(0,abs(k)-(.66-.07*j))*h*3;
                    ridge=max(ridge,cap-edge-h*abs(g)*(g<0?5.1:2.7));
                }
            }
            case FANG -> {
                double bend=s+.18+.09*t+.09*sin(t*4+n)+(n==3?.10:0);
                double d=hypot(bend/(.36+.025*n),(t-.05)/.48);
                ridge=h*(1-pow(d,1.32));
                ridge=max(ridge,mass(s-.39,t+.17,.235,n==3?.42:.29,h*(n==3?.49:.26),3.5));
                ridge=max(ridge,mass(s+.52,t-.29,.22,.36,h*.43,2.45));
                if(abs(t+.24*s+.07)<.046&&s<-.23)ridge-=h*.16;
            }
            case FIR -> {
                double u0=s+.1;
                if(n==3)t+=.21*cos(5*s);
                ridge=max(mass(u0,t-.02,.78,.55,h*.73,1.9),
                        mass(s+.39,t-.19,.39,.36,h,2.6));
                ridge=max(ridge,mass(s-.66,t+.18,.22,.29,h*.22,1.5));
            }
            case ICE -> {
                double j=sin(3*s+.9*n)*(n==3?.32:.12);
                ridge=mass(s,t-j,.83,.32,h*.64,3.6);
                ridge=max(ridge,mass(s+.36,t-.28-j,.43,.25,h,4.4));
                ridge=max(ridge,mass(s-.47,t+.36-j,.27,.18,h*.42,3.3));
            }
            case SALT -> {
                double d=t-.06*s-.07*sin(4*s+n);
                ridge=mass(s,d,.9,d<0?.48:.61,h,6.4)-1.7*s;
                double trough=abs(s-(n%2==0?.39:-.42)+.16*d);
                if(d<-.06)ridge-=h*max(0,.75-5*trough);
                ridge=max(ridge,mass(s-.43,t+.53,.36,.15,h*.21,2.65));
            }
            case STRAND -> {
                // A long curved shingle spit. The far horn opens to the lane.
                double tongue=t+(n==1?.70:.45)*s*s-.23+(n==1?.084:.192)*sin(5*s+n);
                double q=abs(tongue)*(tongue>0?2.25:3.65);
                ridge=h*(1-sq(s+.07)-pow(q,1.58))-.75*s;
                if(style==3){
                    // A tide cut through the tail leaves a narrow drying bar.
                    ridge=min(ridge,17*(.48-s+.13*t));
                    ridge=max(ridge,mass(s-.71,t+.046+.61*(s-.71),.196,.256,3.2,2.06));
                }else ridge=max(ridge,mass(s-.72,t-.16,.175,.21,2.8,1.75));
                rough*=.52;
            }
            case ARCHIPELAGO -> {
                if(n==1){
                    // Leave both channels open at high water. The former
                    // four summits had coalesced into two low platforms.
                    ridge=mass(s+.27,t-.23,.48,.373,h,1.77);
                    ridge=max(ridge,mass(s-.52,t+.025,.295,.454,h*.65,2.32));
                    ridge=max(ridge,mass(s+.52,t+.478,.249,.177,h*.38,2.04));
                    ridge=max(ridge,mass(s-.047,t+.434,.163,.192,h*.35,1.79));
                    break;
                }
                s+=.075;t+=.22*sin(4*s);
                ridge=mass(s+.23,t-.19,.55,.44,h,1.65);
                ridge=max(ridge,mass(s-.51,t+.08,.312,.49,h*.56,1.97));
                ridge=max(ridge,mass(s+.45,t+.48,.27,.154,h*.34,1.92));
                ridge=max(ridge,mass(s-.05,t+.31,.13,.23,h*.27,1.59));
            }
            case TWIN -> {
                // Two differently weathered stacks with a low saddle.
                double m=(n-1)*.063;
                ridge=max(mass(s+.43-m,t-.07,.335,.4,h,3.1),
                        mass(s-.4+m,t+.08,.255,.345,h*.66,2.63));
                ridge=max(ridge,mass(s,t-.13,.87,.42,h*.24,1.33));
                ridge=max(ridge,mass(s+.06,t+.38,.275,.155,4,2.66));
            }
            case OCHRE -> {
                // The worn lee side falls away under an inclined sandstone lip.
                double k=s+.1*sin(t*4+n);
                ridge=mass(k,t+.21*k,.86,.48,h*.8,2.55)-h*.24*k;
                ridge=max(ridge,mass(s+.3,t-.21,.49,.342,h,2.3));
                ridge=max(ridge,mass(s-.12,t+.48,.32,.16,3.5,1.83));
            }
            case SHEAR -> {
                // A broken foreland with a tabular beak on a lower sill.
                double d=t-.22*s-.08*sin(7*s);
                double k=s+n*.065-.26;
                ridge=mass(k,d,.73,.40,h*(.72-.40*k),3.28);
                ridge=max(ridge,mass(s+.49,t-.19,.22,.49,h*.47,2.73));
                ridge=max(ridge,mass(s-.43,t+.29,.42,.26,h*.22,1.8));
                if(n==3&&abs(t+.63*s+.085)<.10)ridge*=.27;
                if(n==1){
                    ridge=max(ridge,mass(s+.64,t+.645,.19,.119,4.2,2.63));
                    ridge=max(ridge,mass(s+.02,t+.704,.129,.152,3.6,1.73));
                    ridge=max(ridge,mass(s-.59,t+.721,.145,.096,2.8,1.89));
                }
            }
            case CROWN -> {
                double d=t+.23*sin(3*s);
                ridge=mass(s,d,.89,.42,h*.57,2.2);
                ridge=max(ridge,mass(s-.18,t-.04,.415,.42,h,4.8));
                ridge=max(ridge,mass(s+.57,t+.26,.242,.24,h*.76,3.2));
            }
            case RIFT -> {
                double q=t-.2*cos(4*s+n);
                double k=abs(s+.23*t);
                ridge=mass(k,q,.83,.45,h*(.92-.45*s),2.8);
                ridge-=h*1.47*fade((.21-k)/.17);
                ridge=max(ridge,mass(s-.39,q+.31,.28,.275,h*.27,2.2));
            }
            case BASALT -> {
                // Shared slope across the jointed columns. Stagger alternate rows.
                double row=floor((v+n)/3.);
                double k=(floor((style<0?-u:u)/3.+.5*(row%2))+.5-.5*(row%2))*3/(a-4.);
                double g=(3*row+1.5-n)/(b-4.);
                ridge=mass(k,g-.12*sin(4*k+n),.88,.57,h*(.84-.33*k),2.05);
                ridge=max(ridge,mass(k+.39,g-.27,.32,.31,h,3.8));
                ridge=round(ridge/2.)*2;
                rough=0;
            }
            case CONE -> {
                // The seaward breach opens onto a dark, flooded caldera.
                double r=hypot(s,t),az=atan2(s,t);
                double radius=.535+.046*sin(3*az)+.056*cos(5*az+.7);
                double lip=h*(.70+.24*t+.12*sin(az*4+.7)+.08*fold);
                double grade=r<radius?4.62:2.28;
                ridge=lip-h*grade*abs(r-radius);
                ridge-=h*.72*fade((-t-.08)/.39)*fade((.39-abs(s-.05))/.24);
                ridge=max(ridge,mass(s-.61,t+.23,.155,.142,h*.29,3.8));
            }
            default -> throw new AssertionError(kind);
        }
        return ridge+rough;
    }
}
