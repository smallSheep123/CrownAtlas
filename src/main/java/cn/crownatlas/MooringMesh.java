package cn.crownatlas;

import static cn.crownatlas.WindshipRendererMesh.*;
import static cn.crownatlas.MooringRig.*;
import static java.lang.Math.*;

/** Original skiff, wreckage and sling pieces. All swatches are from
 * the Windship sheet. Both levels of detail use the same contact points. */
final class MooringMesh {
    private static final UV TIMBER=new UV(2,418,27,27),OAK=new UV(66,450,27,27),
            LASH=new UV(130,418,27,27),TAR=new UV(163,322,82,36),
            BRASS=new UV(34,418,27,27),HEMP=new UV(66,418,27,27),
            IRON=new UV(2,450,27,27),SAIL=new UV(420,172,84,39),
            PLANK=new UV(4,225,55,84),NET=new UV(341,173,38,37),
            LAMP=new UV(393,181,12,19);
    private static final int NATURAL=0xffffff, ORANGE=0xff6122, INK=0x326584,
            LINEN=0xf1ebdd, RUST=0xa9472e;
    private final WindshipRendererMesh b=new WindshipRendererMesh();
    private void box(UV skin,int dye,double x,double y,double z,double w,double h,double d){
        b.dye=dye;
        b.box(skin,x-w*.5,y,z-d*.5,x+w*.5,y+h,z+d*.5);
    }
    private void quad(UV skin,int dye,P a,P c,P d,P e){
        b.dye=dye;b.quad(skin,a,c,d,e);
    }
    private static P offset(P a,double x,double y,double z){return p(a.x()+x,a.y()+y,a.z()+z);}
    // A spar with a square section, also used for the furled sail's yard.
    private void beam(UV skin,int dye,P a,P c,double r){
        double x=c.x()-a.x(),y=c.y()-a.y(),z=c.z()-a.z();
        double len=sqrt(x*x+y*y+z*z),h=hypot(x,z);
        double u=h>1e-6?z/h:1,v=h>1e-6?-x/h:0;
        double ex=y*v/len,ey=(z*u-x*v)/len,ez=-y*u/len;
        P[] lo=new P[4],hi=new P[4];
        for(int i=0;i<4;i++){
            double f=i==0||i==3?-r:r,g=i<2?-r:r;
            lo[i]=offset(a,u*f+ex*g,ey*g,v*f+ez*g);
            hi[i]=offset(c,u*f+ex*g,ey*g,v*f+ez*g);
        }
        for(int i=0;i<4;i++){
            int j=(i+1)&3;
            quad(skin,dye,lo[i],lo[j],hi[j],hi[i]);
        }
        quad(skin,dye,lo[3],lo[2],lo[1],lo[0]);
        quad(skin,dye,hi[0],hi[1],hi[2],hi[3]);
    }
    private static final double[] Z={-2.58,-2.09,-1.23,-.22,.71,1.36,2.01,2.60};
    private static final double[] W={.41,.70,.88,.943,.92,.80,.52,.065};
    private static P hull(int i,int side,int level){
        double z=Z[i],rise=pow(abs(z)/2.60,3)*(z<0?.28:.44);
        double x=side*W[i];
        return switch(level){
            case 0 -> p(x,1.128+rise,z);
            case 1 -> p(x*.997,.997+rise,z);
            case 2 -> p(x*.994,DECK,z);
            case 3 -> p(x*.964,.68,z*.987);
            case 4 -> p(x*.777,.067,z*.953);
            default -> p(x*.18,-.46,z*.78);
        };
    }
    private void boards(boolean low){
        UV[] wood={SAIL,HEMP,SAIL,TIMBER,TAR};
        int[] colours={INK,NATURAL,LINEN,NATURAL,NATURAL};
        int[] levels=low?new int[]{0,2,4,5}:new int[]{0,1,2,3,4,5};
        int last=Z.length-1;
        for(int i=0;i<last;i++){
            quad(PLANK,NATURAL,hull(i+1,-1,2),hull(i+1,1,2),hull(i,1,2),hull(i,-1,2));
            quad(TAR,NATURAL,hull(i,-1,5),hull(i,1,5),hull(i+1,1,5),hull(i+1,-1,5));
            for(int s:new int[]{-1,1}){
                for(int j=1;j<levels.length;j++){
                    int l=levels[j-1],m=levels[j];
                    int u=s<0?i+1:i,v=s<0?i:i+1;
                    quad(wood[l],colours[l],hull(u,s,l),hull(v,s,l),hull(v,s,m),hull(u,s,m));
                }
                if(!low){
                    beam(OAK,NATURAL,hull(i,s,0),hull(i+1,s,0),.046);
                    if(i>0)beam(LASH,NATURAL,offset(hull(i,s,0),-s*.045,0,0),
                            offset(hull(i,s,2),-s*.045,0,0),.037);
                }
            }
        }
        for(int i:new int[]{0,last})for(int j=1;j<levels.length;j++){
            int s=i==0?-1:1,l=levels[j-1],m=levels[j];
            quad(wood[l],colours[l],hull(i,s,l),hull(i,-s,l),hull(i,-s,m),hull(i,s,m));
        }
        beam(TAR,NATURAL,p(0,-.31,2.11),p(0,1.72,2.61),.069);
        beam(TAR,NATURAL,p(0,-.23,-2.15),p(0,1.39,-2.59),.072);
        box(BRASS,NATURAL,0,1.63,2.61,.154,.146,.158);
    }
    private Face[] skiff(boolean low){
        boards(low);
        // Foremast with a short, snapped heel and a slack, patched lug.
        box(LASH,NATURAL,0,DECK,MAST,.155,3.73,.155);
        beam(OAK,NATURAL,p(-.10,3.29,.37),p(.12,4.30,2.33),.047);
        box(BRASS,NATURAL,0,4.49,MAST,.168,.089,.17);
        box(PLANK,NATURAL,0,DECK,-1.48,1.56,.184,.27);
        box(TIMBER,NATURAL,0,DECK,1.62,1.18,.163,.25);
        box(HEMP,NATURAL,-.26,DECK,-1.92,.60,.417,.484);
        box(NET,NATURAL,-.26,1.305,-1.92,.643,.053,.513);
        if(!low){
            box(TAR,NATURAL,0,DECK,MAST,.38,.256,.39);
            box(HEMP,NATURAL,0,1.37,MAST,.18,.11,.18);
            for(int s:new int[]{-1,1}){
                // Shipped oars, two worn thole pins and line on the stern.
                beam(OAK,NATURAL,p(.73*s,1.16,-1.42),p(.85*s,1.18,.85),.041);
                box(HEMP,NATURAL,s*.84,1.135,.73,.131,.09,.35);
                box(LASH,NATURAL,s*.81,1.10,-.94,.092,.2,.08);
                box(OAK,NATURAL,s*.82,1.10,-.71,.091,.16,.078);
                box(HEMP,NATURAL,-.26+.18*s,1.027,-1.92,.082,.36,.54);
            }
            beam(HEMP,NATURAL,p(.03,4.38,MAST),p(0,1.64,2.58),.017);
            box(SAIL,INK,.33,DECK,-1.87,.388,.30,.45);
            box(SAIL,LINEN,.33,1.141,-1.87,.395,.085,.46);
        }
        return b.freeze();
    }
    private static P cloth(double t,double f){
        double hem=t<.24?2.59:t<.72?2.13:2.31;
        double y=3.31+t*.95;
        return p(-.10+.22*t+.355*sin(t*PI)*sin(.72*PI*f),y+(hem-y)*f,.40+t*1.83+.18*f);
    }
    private Face[] sail(boolean low){
        int strips=low?3:7;
        double[] rows=low?new double[]{0,.78,1}:new double[]{0,.37,.66,.81,1};
        for(int i=0;i<strips;i++){
            double a=(double)i/strips,c=(i+1.)/strips;
            for(int j=1;j<rows.length;j++){
                if(!low&&i==1&&j==rows.length-1)continue;
                double f=rows[j-1],g=rows[j];
                int dye=j==rows.length-1?INK:!low&&i==4&&j==2?0xd0a669:LINEN;
                quad(SAIL,dye,cloth(a,f),cloth(c,f),cloth(c,g),cloth(a,g));
            }
        }
        if(!low)for(int i=0;i<3;i++){
            double a=.15*i+.28;
            beam(HEMP,NATURAL,cloth(a,1),offset(cloth(a,1),.012,-.22,.04),.016);
        }
        return b.freeze();
    }
    private Face[] drift(boolean low){
        for(int i=-1;i<=1;i++){
            double z=i*.51;
            box(i==0?OAK:TIMBER,NATURAL,.12*i,-.235,z,2.12-.17*abs(i),.395,.416);
        }
        for(int i:new int[]{-1,1}){
            box(LASH,NATURAL,i*.69,.132,.015,.235,.158,1.855);
            box(SAIL,ORANGE,i*.69,.111,-.54,.259,.192,.182);
            box(SAIL,ORANGE,i*.69,.111,.56,.259,.192,.182);
        }
        box(OAK,NATURAL,.58,.15,-.805,.141,2.65,.141);
        box(SAIL,ORANGE,.58,2.48,-.805,.182,.291,.174);
        if(!low){
            beam(HEMP,NATURAL,p(-.80,.17,-.61),p(.58,1.78,-.81),.024);
            box(HEMP,NATURAL,.58,.39,-.805,.172,.17,.18);
            box(TAR,NATURAL,.58,1.79,-.80,.254,.109,.266);
            box(TAR,NATURAL,.58,2.11,-.80,.254,.109,.266);
            box(PLANK,NATURAL,0,.176,.15,1.54,.112,.86);
        }
        return b.freeze();
    }
    private Face[] flag(){
        P a=p(0,.12,0),b=p(-.72,.055,.13),c=p(-1.58,.14,.03),
                d=p(-1.10,-.21,.12),e=p(-1.63,-.52,.03),f=p(-.72,-.61,.13),g=p(0,-.55,0),
                mid=p(-.72,-.21,.13);
        quad(SAIL,ORANGE,a,b,f,g);
        quad(SAIL,ORANGE,b,c,d,mid);
        quad(SAIL,ORANGE,mid,d,e,f);
        quad(SAIL,LINEN,p(-.24,.106,.046),p(-.39,.08,.074),
                p(-.39,-.583,.074),p(-.24,-.57,.046));
        return this.b.freeze();
    }
    private Face[] load(boolean fish,boolean low){
        double w=fish?.608:1.16,d=fish?.48:.866,h=fish?.473:.782;
        box(fish?HEMP:SAIL,fish?NATURAL:INK,0,0,0,w,h,d);
        box(fish?NET:SAIL,fish?NATURAL:LINEN,0,h*.83,0,w+.021,.15*h,d+.025);
        int dye=fish?RUST:ORANGE;
        for(int k:new int[]{-1,1}){
            double x=k*w*.315;
            box(SAIL,dye,x,.007,0,w*.123,h+.021,d+.052);
            if(!low)beam(HEMP,NATURAL,p(x,h+.032,0),p(0,fish?FISH_EYE:BALE_EYE,0),fish?.021:.032);
        }
        box(SAIL,dye,0,h*.33,0,w+.033,h*.15,d+.049);
        if(!low){
            box(BRASS,NATURAL,0,h*.35,d*.52,.13,.134,.064);
            box(IRON,NATURAL,0,fish?.597:.97,0,.14,.09,.11);
            if(fish){
                box(OAK,NATURAL,0,h-.02,0,w+.02,.034,d+.012);
                box(SAIL,0x93aecc,.13,h,.046,.135,.074,.215);
            }else{
                box(SAIL,LINEN,0,h+.005,0,w*.462,.087,d*.796);
                box(SAIL,RUST,0,h+.018,0,.118,.099,d*.846);
            }
        }
        return b.freeze();
    }
    private Face[] grab(){
        box(HEMP,NATURAL,0,.02,0,.109,.293,.118);
        box(SAIL,ORANGE,0,.095,0,.148,.148,.148);
        box(IRON,NATURAL,0,-.058,0,.404,.091,.091);
        for(int i:new int[]{-1,1})box(IRON,NATURAL,.177*i,-.038,0,.063,.16,.087);
        return b.freeze();
    }
    private Face[] length(){
        double r=.029;
        quad(HEMP,NATURAL,p(0,-r,0),p(1,-r,0),p(1,r,0),p(0,r,0));
        quad(HEMP,NATURAL,p(0,0,r),p(1,0,r),p(1,0,-r),p(0,0,-r));
        return b.freeze();
    }
    private Face[] light(boolean boat){
        box(LAMP,NATURAL,boat?0:.58,boat?1.70:1.89,boat?2.61:-.80,.164,.23,.17);
        return b.freeze();
    }
    static final Face[][] SKIFF={new MooringMesh().skiff(false),new MooringMesh().skiff(true)},
            SAILS={new MooringMesh().sail(false),new MooringMesh().sail(true)},
            WOOD={new MooringMesh().drift(false),new MooringMesh().drift(true)},
            BASKET={new MooringMesh().load(true,false),new MooringMesh().load(true,true)},
            BALE={new MooringMesh().load(false,false),new MooringMesh().load(false,true)};
    static final Face[] TAIL=new MooringMesh().flag(),HOOK=new MooringMesh().grab(),
            LINE=new MooringMesh().length(),BOW=new MooringMesh().light(true),FLARE=new MooringMesh().light(false);
}
