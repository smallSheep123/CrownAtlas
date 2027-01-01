package cn.crownatlas;

import net.minecraft.world.phys.Vec3;

/** The original four guards and the optional archers keep their old slots.
 * The rear files are real participants in the same dispute, never an escort
 * party. Each column enters and retires along the clear centre of Wayside.toll. */
final class ReedField {
    private ReedField(){}
    static final int FIRST=6,LIMIT=14;
    static final int[] RED={0,1,6,7,8,9,2}, BAY={3,5,10,11,12,13,4};
    static final int[] FOOT={0,1,3,5,6,7,8,9,10,11,12,13};
    static final int[] ALL={0,1,3,5,2,4,6,7,8,9,10,11,12,13};

    static boolean reserve(int slot){return slot>=FIRST&&slot<LIMIT;}
    static int side(int slot){return !reserve(slot)?0:slot<10?1:2;}
    static int skin(int slot){
        if(!reserve(slot))return slot;
        return (side(slot)==1?0:3)+(slot-FIRST)%3;
    }
    // One mailed soldier and three lighter blades per reinforcing detachment.
    static boolean mail(int slot){return slot==0||slot==5||slot==7||slot==10;}
    private static boolean rear(int slot){return ((slot-FIRST)&2)!=0;}
    static int delay(int slot){return !reserve(slot)?0:rear(slot)?42:20;}
    private static Vec3 point(Vec3 arch,int slot,int owner,double depth){
        return arch.add((slot&1)==0?-1.45:1.45,0,side(slot)==owner?depth:-depth);
    }
    static Vec3 post(Vec3 arch,int slot,int owner){
        return point(arch,slot,owner,rear(slot)?8.5:7);
    }
    static Vec3 approach(Vec3 arch,int slot,int owner){
        var p=point(arch,slot,owner,rear(slot)?13:11);
        // The northern approach drops two half courses between the arch
        // and the road. The southern court stays level. The server checks
        // every candidate against the actual blocks before placing a body.
        return side(slot)==owner?p:p.add(0,rear(slot)?-1:-.5,0);
    }
    static int next(int current,long elapsed){
        return (int)Math.floorMod(current-elapsed,(long)ReedMuster.EVERY);
    }
}
