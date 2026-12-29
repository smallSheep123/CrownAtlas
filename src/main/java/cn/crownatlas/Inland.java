package cn.crownatlas;

import static cn.crownatlas.Relief.*;

/** The Serein basin. Shoreline is a signed distance in metres. Lighthouse
 * quays require an unobstructed channel to the main water body. */
final class Inland {
    static final int X=5840,Z=-400;
    record PortSite(int x,int z,int dir,int id){
        int u(int px,int pz){return switch(dir){case 0->px-x;case 1->pz-z;case 2->x-px;default->z-pz;};}
        int v(int px,int pz){return switch(dir){case 0->pz-z;case 1->x-px;case 2->z-pz;default->px-x;};}
        int east(int u,int v){return x+switch(dir){case 0->u;case 1->-v;case 2->-u;default->v;};}
        int south(int u,int v){return z+switch(dir){case 0->v;case 1->u;case 2->-v;default->-u;};}
    }
    static final PortSite[] ports={
        new PortSite(2170,38,3,0),new PortSite(4990,-3297,0,1),
        new PortSite(9520,-470,1,2),new PortSite(6580,2517,2,3)
    };
    // One lateral pair per town, no shipping service. U here points to
    // port on departure, independent of the handedness of the warehouses.
    static java.util.List<Tidewater.Beacon> lights(){
        var marks=new java.util.ArrayList<Tidewater.Beacon>(ports.length*2);
        for(var h:ports){
            int v=h.id()==0?299:260,d=h.id()==0?23:21;
            marks.add(new Tidewater.Beacon(h.east(d,v),h.south(d,v),0,h.id()));
            marks.add(new Tidewater.Beacon(h.east(-d,v),h.south(-d,v),1,h.id()));
        }
        return marks;
    }
    static boolean within(int x,int z){return Math.abs(x-X)<4490 && Math.abs(z-Z)<3780;}
    static double shore(int x,int z){
        double a=(x-X)/3540.,b=(z-Z)/2830.;
        double contour=(Math.sqrt(a*a+b*b)-1)*2970;
        if(contour<-2700 || contour>1090)return contour;
        // Long fingers of bedrock and an eastern inlet interrupt the basin.
        double u=x+noise(179,x,z,420)*110,v=z+noise(84,x,z,321)*92;
        contour=Math.max(contour,head(u,v,3850,-2580,342,837,.42));
        contour=Math.max(contour,head(u,v,7580,-2380,287,1150,-.53));
        contour=Math.max(contour,head(u,v,7900,-1550,460,313,.52));
        contour=Math.max(contour,head(u,v,4260,1620,339,928,.67));
        contour=Math.max(contour,head(u,v,3740,1180,400,195,-.6));
        contour=Math.max(contour,head(u,v,8530,993,575,226,.78));
        contour=Math.max(contour,head(u,v,3025,-1497,703,198,-.32));
        return contour + 197*noise(729,x,z,602)+87*noise(824,x,z,169)
                +24*noise(435,x,z,58)+5*noise(327,x,z,11);
    }
    private static double head(double x,double z,int cx,int cz,int rx,int rz,double shear){
        double a=(x-cx-shear*(z-cz))/rx,b=(z-cz)/rz;
        return (1-a*a-b*b)*207;
    }
    record Island(int x,int z,int rx,int rz,int peak,int relic) {
        double top(int a,int b){
            double i=(double)(a-x)/rx,j=(double)(b-z)/rz;
            if(i*i+j*j>1.7)return 0;
            double d=Math.sqrt(i*i+j*j)+.086*noise(78,a,b,79)+.033*noise(737,a,b,24);
            return 23+(peak-23)*fade(1-d*.89)+noise(403,a,b,24)*3;
        }
    }
    static final Island[] isles={
        new Island(4530,-705,422,227,93,8),new Island(4890,-918,103,167,109,-1),
        new Island(6045,-369,373,639,261,0),new Island(6182,193,217,163,119,1),
        new Island(6770,-1240,279,147,90,2),new Island(7058,-1390,106,174,112,-1),
        new Island(6883,-1547,81,92,84,-1),new Island(7600,341,277,181,97,1),
        new Island(4300,995,150,224,104,-1),
        new Island(2654,-176,118,92,89,1),new Island(2870,-167,137,79,94,-1),
        new Island(3333,75,305,162,145,0),new Island(3550,281,125,107,97,-1),
        new Island(8805,-722,185,90,105,2),new Island(5570,-1820,121,279,126,1),
        new Island(6964,1556,238,175,132,8)
    };
    static double distance(int x,int z){return within(x,z)?shore(x,z):Double.POSITIVE_INFINITY;}
    static double bed(int x,int z,double natural){return bed(x,z,natural,distance(x,z));}
    static double bed(int x,int z,double natural,double d){
        if(d>579)return natural;
        double beach=62.8+Math.max(-38,d*.093)+noise(17,x,z,34)*1.35+noise(62,x,z,117)*2.3;
        double y=mix(beach,Math.max(natural,79),fade(d/320));
        y=mix(y,natural,fade((d-335)/219));
        if(d<220)for(Island island:isles)y=Math.max(y,island.top(x,z));
        // Sculpt the harbour shelf and a broad channel first, before lots.
        for(PortSite p:ports){
            int u=Math.abs(p.u(x,z)),v=p.v(x,z);
            if(u>215||v<-90||v>670)continue;
            double mask=fade((204-u)/126.)*fade((v+90)/150.)*fade((670-v)/260.);
            double channel=v<=149?66:v<=167?66-(v-149)*10./18:Math.min(56,56-(v-167)*.09);
            y=mix(y,channel,mask);
        }
        return y;
    }
}
