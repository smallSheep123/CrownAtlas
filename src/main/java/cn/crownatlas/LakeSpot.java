package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.LakeSpot.Type.*;

/**
 * Small, deliberately asymmetric shoals. They stand beside suggested
 * rowing tracks but have no harbour, road endpoint or freight service.
 * Negative local v faces the approach. Local y=0 is the first dry block.
 */
final class LakeSpot {
    enum Type { WILLOW, CHAPEL, MILL, CAUSEWAY, WEIR, REEDS, SHINGLE, LILIES }
    static final int EDGE=30;
    final int id,x,z,turn,dx,dz;
    final Type type;
    LakeSpot(int id,int x,int z,int turn,Type type){
        this.id=id;this.x=x;this.z=z;this.turn=turn;this.type=type;
        dx=Routes.DX[turn];dz=Routes.DZ[turn];
    }
    int x(int u,int v){return x+dx*u-dz*v;}
    int z(int u,int v){return z+dz*u+dx*v;}
    int u(int px,int pz){return (px-x)*dx+(pz-z)*dz;}
    int v(int px,int pz){return (pz-z)*dx-(px-x)*dz;}
    int bed(int u,int v,int old){
        int edge=EDGE-max(abs(u),abs(v));
        if(edge<=0)return old;
        double r=hypot((u+.8*sin(v*.34))/21.,(v+sin(u*.25))/17.);
        double swell=noise(485+id,x+u,z+v,6.7),grit=noise(962-id,z+v,x+u,2.8);
        double d=r+.09*swell+.035*grit;
        double taper=fade((1.34-d)/.61)*fade(edge/6.);
        if(taper<=0)return old;
        double grade=-1.6-3*d+1.1*grit+.85*swell;
        int cap=(int)min(-2,floor(grade));
        switch(type){
            case WILLOW -> {
                double rise=2.4-3.04*hypot((u+2+.3*v)/13.,(v-1.7*sin(.32*u))/8.)+.82*grit;
                double toe=1.3-2.4*hypot((u-7)/6.,(v-2)/6.)+.78*swell;
                cap=max(cap,(int)floor(max(rise,toe)));
                if(abs(u)<=3&&abs(v)<=3)cap=max(1,cap);
            }
            case REEDS -> {
                double bank=2.15-2.05*hypot((u+1)/13.7,(v-.16*u-.9*sin(.4*u))/7.);
                cap=max(cap,(int)floor(bank+.67*grit));
                if(abs(u)<=7&&abs(v)<=3)cap=max(0,cap);
            }
            case MILL -> {
                if(abs(u)<=7&&v>=-2&&v<=3)cap=-2;
                if(v>3)cap=max(cap,(int)floor(.9-1.8*hypot((u-2)/10.,(v-4+.24*u)/5.5)+.75*grit));
            }
            case WEIR -> {
                double ridge=-1.1-.27*abs(v+1-.18*abs(u))-.03*abs(u)+.29*grit;
                cap=max(cap,min(-2,(int)floor(ridge)));
            }
            case CHAPEL,CAUSEWAY -> {
                double sill=type==CHAPEL?max(abs(u)-7.,abs(v)-3.):max(abs(u)-13.,abs(v)-2.);
                cap=max(cap,min(-2,(int)floor(-1.7-.67*max(0,sill)+.62*grit)));
            }
            case LILIES -> {
                // A cut-off, flooded crescent, with exposed silt at two roots.
                double arc=v-.034*u*u+2+.57*sin(.42*u);
                cap=max(cap,(int)floor(.76-.054*abs(u)-.41*abs(arc)+.56*grit));
                if(u>=-7&&u<=-4&&abs(v)<=1)cap=max(0,cap);
            }
            case SHINGLE -> {
                double band=abs(v-1.6*sin(.22*u)+.18*u);
                double crest=1.23-.095*abs(u)-.38*band+.85*grit;
                cap=max(cap,(int)floor(crest));
            }
        }
        return max(old,(int)floor(mix(old,SEA+1+cap,taper)));
    }

    static final LakeSpot[] ALL={
        new LakeSpot(1,4201,-1597,3,MILL),
        new LakeSpot(2,4836,899,0,WILLOW),
        new LakeSpot(3,6534,-762,1,CHAPEL),
        new LakeSpot(4,5582,-300,3,WEIR),
        new LakeSpot(5,6918,119,2,CAUSEWAY),
        new LakeSpot(6,5500,1027,0,REEDS),
        new LakeSpot(7,7943,-195,2,SHINGLE),
        new LakeSpot(8,5330,-1632,3,LILIES)
    };
}
