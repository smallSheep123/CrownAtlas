package cn.crownatlas;

import static cn.crownatlas.BlacktideMesh.*;
import static cn.crownatlas.WindshipRendererMesh.*;
import static java.lang.Math.*;

/** Clothing uses the same 16-unit grid as the other paper-doll parts.
 * The oar and grapple are built in metres. No textures or dynamic meshes. */
final class RaidKit {
    private RaidKit(){}
    static final double PIN=1.30,HIGH=.49,LOCK=-.78;
    static final double TIP=2.32;
    static double phase(long tick,float partial){return ((tick&31)+partial)*PI/16;}
    static double dip(double phase){return .837+.105*cos(phase);}
    static double sweep(double phase){return .41*sin(phase);}
    private static final int[] DYE={OCHRE,BLUE,MOSS};
    private static Face[] headdress(int i){
        var b=new WindshipRendererMesh();
        b.dye=DYE[i];
        if(i==0){
            b.box(LINEN,-4.22,-8.37,-4.21,4.22,-6.1,4.21);
            b.box(LINEN,-3.54,-8.95,-3.34,3.54,-8.35,3.86);
            b.box(LINEN,-4.52,-6.67,3.32,-2.95,-5.05,4.95);
            b.box(LINEN,-4.31,-5.18,4.12,-3.38,-1.77,4.77);
        }else if(i==1){
            b.box(LINEN,-4.31,-8.57,-4.2,4.31,-6.1,4.24);
            b.box(LINEN,-4.27,-6.25,3.74,4.27,-2.11,4.64);
            b.box(LINEN,-3.65,-9.18,-3.51,3.38,-8.45,3.82);
        }else{
            b.box(LINEN,-4.04,-8.19,-4.05,4.04,-6.08,4.08);
            b.box(LINEN,3.05,-7.42,2.13,4.82,-5.43,4.81);
            b.box(LINEN,3.43,-6.26,4.06,4.33,-2.96,4.79);
        }
        b.dye=i==1?OCHRE:DYE[i];
        b.box(LINEN,-4.45,-6.93,-4.39,4.45,-5.76,4.39);
        b.dye=PALE;
        b.box(HEMP,-4.47,-6.03,-4.41,4.47,-5.72,4.41);
        return b.freeze();
    }
    private static Face[] belt(int i){
        var b=new WindshipRendererMesh();
        b.dye=DYE[i];
        b.box(LINEN,-4.19,8.34,-2.19,4.19,10.23,2.19);
        b.box(LINEN,2.21,9.45,-2.52,3.59,12.92,-2.22);
        b.dye=PALE;
        b.box(TAR,-4.31,8.99,-2.27,4.31,9.85,2.27);
        b.box(HEMP,-.77,8.73,-2.51,.79,10.03,-2.28);
        b.box(IRON,-.48,9.01,-2.55,.46,9.76,-2.47);
        return b.freeze();
    }
    private static Face[] shoulder(int i){
        var b=new WindshipRendererMesh();
        b.dye=DYE[i];
        b.box(LINEN,-3.36,-2.36,-2.31,1.34,-.28,2.31);
        b.box(LINEN,-3.42,-.31,-2.41,1.24,1.53,2.41);
        b.dye=PALE;
        b.box(TAR,-3.46,1.04,-2.46,1.28,1.65,2.46);
        for(int j=0;j<3;j++)b.box(HEMP,-3.47,-1.14+j*.74,-2.49,-2.91,-.7+j*.74,-2.34);
        return b.freeze();
    }
    private static Face[][] make(int which){
        var result=new Face[3][];
        for(int i=0;i<3;i++)result[i]=switch(which){case 0->headdress(i);case 1->belt(i);default->shoulder(i);};
        return result;
    }
    private static Face[] oar(){
        var b=new WindshipRendererMesh();
        b.box(WOOD,-.94,-.034,-.034,1.85,.034,.034);
        b.box(HEMP,-.83,-.042,-.042,-.36,.042,.042);
        b.box(IRON,-.102,-.043,-.043,.102,.043,.043);
        b.box(TAR,1.55,-.039,-.082,1.87,.039,.082);
        b.box(WOOD,1.87,-.04,-.119,TIP,.04,.119);
        b.dye=OCHRE;
        b.box(LINEN,2.08,-.043,-.121,2.19,.043,.121);
        return b.freeze();
    }
    private static Face[] hook(){
        var b=new WindshipRendererMesh();
        b.box(IRON,-.11,-.043,-.044,.24,.043,.044);
        b.box(IRON,-.14,-.24,-.044,-.064,.04,.044);
        b.box(IRON,-.127,-.282,-.05,.058,-.215,.05);
        b.box(IRON,.019,-.242,-.036,.084,-.154,.036);
        b.box(HEMP,.135,-.064,-.061,.239,.064,.061);
        b.dye=OCHRE;
        b.box(LINEN,-.144,-.126,-.05,-.058,-.045,.05);
        b.box(LINEN,-.133,-.446,-.052,-.067,-.133,.050);
        return b.freeze();
    }
    static final Face[][] HEAD=make(0),BELT=make(1),SHOULDER=make(2);
    static final Face[] OAR=oar(),HOOK=hook();
}
