package cn.crownatlas;

import static cn.crownatlas.WindshipRendererMesh.*;
import static java.lang.Math.*;

/** Open mail coach. All parts use our trader's oak, paint, cloth and metal
 * swatches. Model units are blocks, origin at the axle midpoint on the road,
 * +Z towards the horse. No mesh construction in the render loop. */
final class CoachMesh {
    private CoachMesh(){}
    static final float REAR=.49f,FRONT=.405f;
    private static final UV OAK=new UV(65,449,30,30),PINE=new UV(1,417,30,30),
            LEATHER=new UV(97,417,30,30),BRASS=new UV(33,417,30,30),HEMP=new UV(65,417,30,30),
            STEEL=new UV(1,449,30,30),CANVAS=new UV(417,169,94,46),GREEN=new UV(33,449,30,30),
            LIVERY=new UV(168,417,96,30),RED=new UV(126,174,9,15),
            FLOOR=new UV(4,232,116,137),CHEST=new UV(289,169,46,46),
            LANTERN=new UV(387,171,26,42),PLANKS=new UV(165,227,72,34);

    private static Face[] cabin(boolean near){
        var m=new WindshipRendererMesh();
        for(int s=-1;s<=1;s+=2){
            double x=s*.47;
            m.box(LEATHER,x-.063,.505,-1.125,x+.063,.65,1.115);
            for(int axle=-1;axle<=1;axle+=2){
                double z=axle*.74;
                m.box(STEEL,x-.10,.375,z-.088,x+.10,.61,z+.088);
            }
        }
        m.box(STEEL,-.825,REAR-.052,-.79,.825,REAR+.052,-.69);
        m.box(STEEL,-.825,FRONT-.052,.69,.825,FRONT+.052,.79);
        m.box(FLOOR,-.674,.64,-1.18,.674,.761,1.19);
        m.box(PLANKS,-.631,.76,-.42,.631,.94,1.17);
        m.box(OAK,-.67,.76,-1.19,.67,1.41,-.37);
        m.box(PLANKS,-.66,.94,-.37,.66,1.45,.184);
        // Raised passenger bench, low off-centre box for the driver.
        m.box(GREEN,-.64,1.446,-.34,.64,1.565,.223);
        m.box(LEATHER,-.64,1.47,-.412,.64,1.842,-.303);
        m.box(GREEN,-.611,1.554,-.304,.611,1.807,-.252);
        m.box(PINE,-.667,1.829,-.43,.667,1.891,-.284);
        m.box(OAK,-.09,.94,.76,.668,1.135,1.208);
        m.box(LEATHER,-.105,1.13,.76,.685,1.202,1.215);
        m.box(PINE,-.075,.915,1.13,.65,.99,1.575);
        m.box(STEEL,-.084,.965,1.545,.665,1.061,1.604);
        // Mail chest, blanket roll and a clear rear view over the seat.
        m.box(CHEST,-.52,1.404,-1.071,.52,1.699,-.50);
        m.box(RED,-.527,1.687,-1.081,.527,1.782,-.49);
        m.box(BRASS,-.06,1.606,-1.094,.06,1.742,-1.074);
        m.box(CANVAS,-.48,1.779,-.92,.48,1.942,-.649);
        m.box(CANVAS,-.465,1.819,-.947,.465,1.9,-.625);
        m.box(LIVERY,-.64,1.01,-1.202,.64,1.265,-1.182);
        for(int s=-1;s<=1;s+=2){
            double x=s*.661;
            m.box(GREEN,x-.049,.91,-1.175,x+.049,1.33,.196);
            m.box(LIVERY,x-.055,1.069,-1.16,x+.055,1.255,.183);
            m.box(PINE,x-.056,1.326,-1.195,x+.056,1.415,.205);
            m.box(OAK,x-.046,1.398,-.44,x+.046,1.782,-.319);
            m.box(PINE,x-.06,1.75,-.452,x+.06,1.831,.182);
            m.box(OAK,x-.044,1.407,.07,x+.044,1.766,.156);
            m.box(LEATHER,x-.049,.933,.69,x+.049,1.181,1.195);
            m.box(BRASS,x-.065,1.141,.669,x+.065,1.204,1.214);
            m.box(OAK,x-.045,1.015,-1.144,x+.045,1.515,-1.045);
            m.box(LEATHER,x-.096,1.442,-1.184,x+.096,1.511,-.998);
            m.box(LANTERN,x-.081,1.507,-1.169,x+.081,1.711,-1.017);
            m.box(BRASS,x-.095,1.707,-1.183,x+.095,1.764,-1.001);
            m.box(BRASS,x-.048,1.764,-1.145,x+.048,1.818,-1.043);
            if(!near)continue;
            double strap=.327*s;
            m.box(LEATHER,strap-.033,1.409,-1.089,strap+.033,1.792,-.481);
            m.box(HEMP,strap-.024,1.781,-.951,strap+.024,1.953,-.623);
            m.box(BRASS,strap-.048,1.619,-1.101,strap+.048,1.679,-1.087);
            double tread=.759*s;
            m.box(STEEL,tread-.055,.441,-.228,tread+.055,.721,-.16);
            m.box(STEEL,tread-.055,.441,.164,tread+.055,.721,.232);
            m.box(PINE,tread-.146,.393,-.251,tread+.146,.476,.25);
            for(double z:new double[]{-1.082,-.572,.102}){
                m.box(LEATHER,x-.063,.915,z-.049,x+.063,1.418,z+.049);
                m.box(BRASS,x-.07,1.278,z-.028,x+.07,1.331,z+.028);
            }
        }
        return m.freeze();
    }
    private static P rim(double x,double r,double angle){return p(x,r*cos(angle),r*sin(angle));}
    private static void hoop(WindshipRendererMesh m,UV mat,double r,double outer,double thick,int count){
        for(int i=0;i<count;i++){
            double a=2*PI*i/count,b=2*PI*(i+1)/count;
            var p=rim(thick,r,a);var q=rim(thick,outer,a);
            var h=rim(thick,r,b);var k=rim(thick,outer,b);
            var u=rim(-thick,r,a);var v=rim(-thick,outer,a);
            var w=rim(-thick,r,b);var z=rim(-thick,outer,b);
            m.quad(mat,p,q,k,h);m.quad(mat,w,z,v,u);
            m.quad(mat,v,z,k,q);m.quad(mat,p,h,w,u);
        }
    }
    private static Face[] wheel(double r,boolean near){
        var m=new WindshipRendererMesh();
        if(near){
            hoop(m,OAK,r-.088,r-.023,.057,16);
            hoop(m,STEEL,r-.023,r,.061,16);
        }else hoop(m,LEATHER,r-.08,r,.056,12);
        int count=near?10:6;
        for(int i=0;i<count;i++){
            double a=2*PI*i/count;
            for(int side=-1;side<=1;side+=2){
                double x=.031*side;
                m.quad(PINE,rim(x,.079,a-.22*side),rim(x,r-.072,a-.058*side),
                        rim(x,r-.072,a+.058*side),rim(x,.079,a+.22*side));
                if(near)m.quad(OAK,rim(x,.079,a+.22*side),rim(x,r-.072,a+.058*side),
                        rim(-x,r-.072,a+.058*side),rim(-x,.079,a+.22*side));
            }
        }
        m.box(LEATHER,-.093,-.105,-.105,.093,.105,.105);
        m.box(STEEL,-.125,-.086,-.086,.125,.086,.086);
        m.box(BRASS,-.141,-.052,-.052,.141,.052,.052);
        return m.freeze();
    }
    private static Face[] traces(){
        var m=new WindshipRendererMesh();
        for(int s=-1;s<=1;s+=2){
            double x=.466*s;
            m.box(PINE,x-.034,-.038,0,x+.034,.038,1);
            for(double z:new double[]{.03,.56,.91}){
                m.box(LEATHER,x-.043,-.048,z,x+.043,.048,z+.062);
                m.box(BRASS,x-.047,-.054,z+.038,x+.047,.054,z+.052);
            }
        }
        return m.freeze();
    }
    private static Face[] tack(){
        var m=new WindshipRendererMesh();
        m.box(GREEN,-.363,1.145,-.377,.363,1.344,.077);
        m.box(PINE,-.375,1.308,-.378,.375,1.368,.079);
        for(double z:new double[]{-.226,.392}){
            m.box(LEATHER,-.357,.656,z,.357,1.383,z+.098);
            for(int side=-1;side<=1;side+=2){
                double x=side*.37;
                m.box(LEATHER,x-.027,.757,z,x+.027,1.339,z+.098);
                m.box(BRASS,x-.036,1.16,z+.01,x+.036,1.237,z+.088);
                m.box(LEATHER,x-.121,.888,z-.009,x+.121,1.002,z+.107);
            }
        }
        return m.freeze();
    }
    private static Face[] rein(){
        var m=new WindshipRendererMesh();
        m.box(LEATHER,-.013,-.014,0,.013,.014,1);
        m.box(BRASS,-.016,-.017,.055,.016,.017,.082);
        return m.freeze();
    }
    // One paving stone wide. Leave the clerk's sightline and the seven
    // blocks of the royal road unobstructed, including at the angled gate.
    private static Face[] post(){
        var m=new WindshipRendererMesh();
        m.box(STEEL,.14,0,-.15,.435,.294,.15);
        m.box(OAK,.195,.289,-.089,.383,2.85,.089);
        for(double y:new double[]{.318,1.216,2.424,2.715})
            m.box(BRASS,.178,y,-.11,.4,y+.06,.11);
        m.box(GREEN,.154,2.811,-.131,.425,2.908,.131);
        m.box(BRASS,.212,2.906,-.072,.374,2.981,.072);
        m.box(OAK,-.414,2.54,-.081,.409,2.69,.081);
        m.box(BRASS,-.427,2.526,-.09,-.363,2.706,.09);
        m.box(GREEN,-.351,2.561,-.084,.184,2.658,.084);
        for(double x:new double[]{-.24,.06})m.box(STEEL,x-.021,2.36,-.025,x+.021,2.548,.025);
        m.box(STEEL,-.301,1.56,-.04,.247,1.627,.04);
        m.box(BRASS,-.214,1.475,-.02,-.179,1.598,.02);
        m.box(STEEL,-.339,1.393,-.141,-.054,1.487,.141);
        m.box(BRASS,-.353,1.359,-.155,-.04,1.409,.155);
        m.box(STEEL,-.338,1.018,-.141,-.055,1.089,.141);
        // Sealed mail and a canvas parcel under the light.
        m.box(CHEST,-.418,0,-.318,.135,.371,.318);
        m.box(GREEN,-.428,.356,-.33,.148,.437,.33);
        m.box(CANVAS,-.36,.433,-.259,.108,.617,.26);
        for(double z:new double[]{-.175,.175}){
            m.box(LEATHER,-.435,.065,z-.026,.157,.452,z+.026);
            m.box(HEMP,-.366,.444,z-.017,.116,.627,z+.017);
        }
        m.box(BRASS,-.435,.278,-.05,-.397,.414,.05);
        return m.freeze();
    }
    private static Face[] lamp(){
        var m=new WindshipRendererMesh();
        m.box(LANTERN,-.318,1.085,-.121,-.075,1.363,.121);
        return m.freeze();
    }
    static final Face[] POST=post(),LAMP=lamp();
    static final Face[] CAR=cabin(true),FAR=cabin(false),HITCH=traces(),HARNESS=tack(),REIN=rein();
    static final Face[] BIG=wheel(REAR,true),SMALL=wheel(FRONT,true),
            BIG_FAR=wheel(REAR,false),SMALL_FAR=wheel(FRONT,false);
}
