package cn.crownatlas;

/** Metres relative to the middle of the main deck. Port is +x, bow +z;
 * both the server and renderer use Minecraft's clockwise yaw when facing south. */
record ShipFrame(double x,double z,double c,double s){
    static ShipFrame of(double x,double z,float yaw){
        double r=Math.toRadians(yaw);
        return new ShipFrame(x,z,Math.cos(r),Math.sin(r));
    }
    double wx(double u,double v){return x+c*u-s*v;}
    double wz(double u,double v){return z+s*u+c*v;}
    double u(double wx,double wz){return c*(wx-x)+s*(wz-z);}
    double v(double wx,double wz){return c*(wz-z)-s*(wx-x);}
    static double halfWidth(double v){
        int row=(int)Math.floor(Math.abs(v)+.5);
        return row>12?0:Math.min(4.5,12.5-row);
    }
    boolean covers(double wx,double wz,double margin){
        double u=Math.abs(u(wx,wz)),v=Math.abs(v(wx,wz));
        return v<12.5+margin&&u<halfWidth(Math.max(0,v-margin))+margin;
    }
    static double crateX(int i){return (i&1)==0?3:-3;}
    static double crateZ(int i){return -4+i/2;}

    // The two small loads sit in line just forward of the after mast.
    // Their slots are independent of the six numbered freight cases.
    static final double PARCEL_U=.31,PARCEL_V=.24,PARCEL_H=.50;
    static double parcelX(int slot){return 0;}
    static double parcelZ(int slot){return slot==0?-3.80:-3.10;}
    double parcelHalfX(){return Math.abs(c)*PARCEL_U+Math.abs(s)*PARCEL_V;}
    double parcelHalfZ(){return Math.abs(s)*PARCEL_U+Math.abs(c)*PARCEL_V;}
    // A rotated box plus a 60 cm body projects at most .31+.24+.30√2
    // metres onto either local axis, even at a 45-degree turn.
    static boolean nearParcel(int mask,double u,double v){
        if(mask==0||Math.abs(u)>=1)return false;
        return (mask&1)!=0&&Math.abs(v-parcelZ(0))<1||
                (mask&2)!=0&&Math.abs(v-parcelZ(1))<1;
    }
}
