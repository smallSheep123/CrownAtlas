package cn.crownatlas;

import static cn.crownatlas.Relief.*;
import static java.lang.Math.*;

/** Local underwater landforms, never a navigation rule. Pillows of salt
 * sand, glacial ribs in the north, and a recurved shingle bar at Amber. */
enum Shoal {
    SALT(1,-16296,12331,-12,15,23),
    FROST(2,-8839,-17281,-169,20,26),
    AMBER(4,-9654,16480,38,18,25);

    // Explicit voyage bits; adding another site cannot rename older ones.
    final int bit,x,z;
    private final int width,length;
    private final ShipFrame axis;
    Shoal(int bit,int x,int z,float yaw,int width,int length){
        this.bit=bit;this.x=x;this.z=z;this.width=width;this.length=length;
        axis=ShipFrame.of(x+.5,z+.5,yaw);
    }
    static Shoal near(int x,int z,int range){
        // A cheap rejection on the ordinary terrain path. No tile lists.
        if(z<0)return FROST.contains(x,z,range)?FROST:null;
        if(z<14500)return SALT.contains(x,z,range)?SALT:null;
        return AMBER.contains(x,z,range)?AMBER:null;
    }
    private boolean contains(int x,int z,int d){
        return x>=this.x-d&&x<=this.x+d&&z>=this.z-d&&z<=this.z+d;
    }
    boolean crest(int x,int z){
        double u=axis.u(x+.5,z+.5)/width,v=axis.v(x+.5,z+.5)/length;
        return u*u+v*v<.46;
    }
    boolean visible(ShipFrame f,double px,double pz,int view,boolean dim,boolean thunder){
        int range=min(16*view-8,thunder?66:dim?74:86);
        double dx=x+.5-px,dz=z+.5-pz;
        return range>0&&dx*dx+dz*dz<=range*range&&f.v(x+.5,z+.5)>8;
    }
    static int measured(ShipFrame f,Sounding.Lead lead,Sounding.Reading r){
        var b=near((int)floor(f.x()),(int)floor(f.z()),88);
        if(b==null)return 0;
        if(lead.depth()<=5&&b.crest((int)floor(lead.x()),(int)floor(lead.z())))return b.bit;
        // A reading taken short of a ridge can cover it by the forward
        // sweep instead. Never identify unrelated shallows abeam.
        double v=f.v(b.x+.5,b.z+.5);
        return r.ahead()>0&&r.ahead()<=5&&v>=12&&v<=75&&abs(f.u(b.x+.5,b.z+.5))<12?b.bit:0;
    }
    static int bed(int x,int z,int original){
        var bar=near(x,z,30);
        if(bar==null||original>=SEA-3)return original;
        double v=bar.axis.v(x+.5,z+.5)/bar.length;
        if(abs(v)>=1)return original;
        double u=bar.axis.u(x+.5,z+.5)/bar.width;
        if(abs(u)>1.25)return original;
        double grit=noise(472,x,z,4),wave=noise(971,x,z,9);
        double drop;
        switch(bar){
            case SALT -> {
                u+=.17*sin(v*4)+.08*wave;
                // A shallow gutter opens up between two tongues of sand.
                drop=3.45+.6*grit+1.75*fade((v-.07)*3)*fade(1-abs(u-.24)*5);
            }
            case FROST -> {
                u+=.12*wave;
                double seam=sin(u*13+v*1.7+grit);
                drop=3.55+2.1*seam*seam+.65*grit;
            }
            default -> {
                u+=.27*v*v-.10+wave*.08;
                drop=3.7+.7*grit+.8*wave+1.2*fade((u-.1)*2);
            }
        }
        double q=u*u+v*v;
        if(q>=1)return original;
        double edge=fade((q-.20)/.8);
        double top=SEA-max(3,drop)-6*q*q;
        return max(original,(int)round(mix(top,original,edge)));
    }
}
