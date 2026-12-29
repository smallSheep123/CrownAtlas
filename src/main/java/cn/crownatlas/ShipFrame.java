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
}
