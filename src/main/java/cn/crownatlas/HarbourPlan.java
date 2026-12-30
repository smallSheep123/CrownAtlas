package cn.crownatlas;

import static java.lang.Math.*;

/**
 * The shore is measured from the lake town or the start of the sea
 * channel. Distances here are local to the port. V points out to water.
 * U flips with the berth, so the cog always uses the negative arm.
 * The approach, ship gangways and 33-column fairway are common controls.
 */
final class HarbourPlan {
    static final int SLIP=-15, LIP=179;
    static final int WEST=-1,EAST=1;
    // Each arm is surveyed independently from the quay at (63,152).
    // First the half-opening at the light, then pairs of distance out
    // from town and distance from the fairway. The last pair gives the
    // turn onto the head. The same line is used by the walking test.
    private static final int[][] ARMS={
        {37,166,63, 180,67, 207,67, 221,65, 233,65},  // sail colonnade
        {57,161,63, 175,66, 184,62},
        {34,163,63, 177,59, 199,59, 215,63, 230,58}, // bell
        {53,165,66, 176,65, 193,60, 197,59},
        {57,168,65, 180,68, 192,67, 200,64},         // bathing stairs
        {39,171,63, 188,60, 201,55, 213,50, 225,45},
        {54,164,63, 177,67, 199,67, 218,60},         // pile houses
        {43,201,63, 210,60, 218,55, 226,49},
        {41,164,63, 182,61, 202,61, 219,57, 235,50}, // log crib
        {53,163,60, 178,60, 195,61},
        {56,174,64, 192,60, 207,61, 221,66, 231,65}, // headland
        {47,168,63, 181,59, 190,59, 202,62, 210,62, 221,56},
        {33,170,63, 199,63, 209,60, 221,54, 232,46}, // salt flats
        {55,167,62, 177,60, 186,59},
        {33,177,63, 189,67, 205,67, 218,61, 231,55}, // semaphore arms
        {43,162,63, 177,57, 199,57, 209,60, 223,60},
        {55,168,63, 183,67, 203,67, 214,64},         // customs bastion
        {35,170,63, 183,59, 211,59, 226,54, 236,54}
    };
    static final HarbourPlan[] ALL=plans();
    final int id,x,z,ux,uz,vx,vz;
    final String town;
    private HarbourPlan(int id,String town,int x,int z,int dir){
        this.id=id;this.town=town;this.x=x;this.z=z;
        vx=Routes.DX[(dir+1)&3];vz=Routes.DZ[(dir+1)&3];
        ux=(id%2==0?1:-1)*vz;uz=(id%2==0?-1:1)*vx;
    }
    private static HarbourPlan[] plans(){
        var result=new HarbourPlan[ARMS.length/2];
        String[] towns={"白帆港","寒钟港","琥珀津","南汐湾"};
        for(var h:Inland.ports)result[h.id()]=new HarbourPlan(h.id(),towns[h.id()],h.x(),h.z(),h.dir());
        for(var h:Tidewater.cities)result[h.style()]=new HarbourPlan(h.style(),h.name(),h.x(),h.portZ(),h.dir());
        return result;
    }
    int x(int u,int v){return x+ux*u+vx*v;}
    int z(int u,int v){return z+uz*u+vz*v;}
    int u(int x,int z){return (x-this.x)*ux+(z-this.z)*uz;}
    int v(int x,int z){return (x-this.x)*vx+(z-this.z)*vz;}
    private int[] trace(int side){return ARMS[id*2+(side<0?0:1)];}
    int tip(int side){return side*trace(side)[0];}
    int end(int side){int[] a=trace(side);return a[a.length-2];}
    int stem(int side,int v){
        if(v<=152)return side*63;
        int[] a=trace(side);
        int from=152,x=63;
        for(int k=1;k<a.length;k+=2){
            int to=a[k],y=a[k+1];
            if(v<=to){
                int span=to-from;
                return side*((x*(to-v)+y*(v-from)+span/2)/span);
            }
            from=to;x=y;
        }
        return side*x;
    }
    int corner(int side){return stem(side,end(side));}
    boolean tall(){return id==5;}
    boolean hasSalt(){return id==6;}
    boolean warehouse(){return id==0||id==4||id==8;}
}
