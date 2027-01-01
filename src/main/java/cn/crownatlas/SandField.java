package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The red sandstone hollow east of Sandstone Ford's south road. Coordinates
 * are the soldiers' soles, including the half steps on the sloping shoulders.
 * A site survey is not permission to flatten the ground or replace a save. */
final class SandField {
    private SandField(){}
    private static final Vec3 CENTER=new Vec3(11765.5,68,8209.5);
    private static final Vec3 WATCH=new Vec3(11742.5,70,CENTER.z);
    private static final BlockPos WHEAT=new BlockPos(11742,70,8205);
    private static final BlockPos COPPER=new BlockPos(11742,70,8213);
    private static final Vec3[] LINE=new Vec3[SandFront.MAX],REAR=new Vec3[LINE.length];
    static {
        // Each file has its own open shooting lane two metres to the east.
        // The northern line descends to the hollow; the southern one climbs
        // back to its terrace. REAR is the short retreat after the battle.
        for(int g=0;g<4;g++){
            double x=CENTER.x-6+4*g;
            double south=g<2?69:68;
            rank(6*g,  x,  -12,g<2?71:g==2?70.5:70,71);
            rank(6*g+1,x,  -16,71,71);
            rank(6*g+2,x+2,-20,71,71);
            rank(6*g+3,x,   12,g==1?68.5:south,south);
            rank(6*g+4,x+2, 20,south,south);
            rank(6*g+5,x,   16,south,g==2?68.5:south);
        }
        // The extra files deploy east of the hollow. Keep the western
        // standards and the route behind the first two bows unobstructed.
        // Each pair is the measured height at the post and five metres back.
        east(4, 70,71, 71,71,   71,71,     67.5,68, 67.5,67.5, 68,68);
        east(5, 70,71, 70.5,71, 71,70,     67,67,   67,67,     67,67);
        east(6, 69.5,70, 70,70, 70,70,     67,67,   67,67,     67,67);
        east(7, 69,70, 69.5,70, 69.5,69.5, 68,67.5, 67,66.5,   67.5,67);
    }
    private static void east(int file,double... h){
        int i=6*file;
        double x=CENTER.x-6+4*file;
        rank(i,  x,  -12,h[0], h[1]);
        rank(i+1,x,  -16,h[2], h[3]);
        rank(i+2,x+2,-20,h[4], h[5]);
        rank(i+3,x,   12,h[6], h[7]);
        rank(i+4,x+2, 20,h[8], h[9]);
        rank(i+5,x,   16,h[10],h[11]);
    }
    private static void rank(int i,double x,int depth,double y,double rear){
        LINE[i]=new Vec3(x,y,CENTER.z+depth);
        REAR[i]=new Vec3(x,rear,CENTER.z+depth+Integer.signum(depth)*5);
    }
    static Vec3 center(){return CENTER;}
    static Vec3 watch(){return WATCH;}
    static Vec3 post(int i){return LINE[i];}
    static Vec3 approach(int i){return REAR[i];}
    static BlockPos flag(int side){
        return switch(side){
            case 1->WHEAT;
            case 2->COPPER;
            default->throw new IllegalArgumentException("no standard for this side");
        };
    }
    static boolean inside(Vec3 p){
        if(p==null||!(p.x>11730.5&&Math.abs(p.y-CENTER.y)<=10))return false;
        double dx=p.x-CENTER.x,dz=p.z-CENTER.z;
        return dx*dx+dz*dz<=35*35;
    }
}
