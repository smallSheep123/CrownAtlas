package cn.crownatlas;

import net.minecraft.util.Mth;

/** The free hand tends the coil, rather than mimicking the swordsman's
 * block. The actor stands on both feet while the boat carries them. */
final class CutterPose {
    private CutterPose(){}
    private static float ease(float t){
        float f=Mth.clamp(t,0,1);
        return f*f*(3-2*f);
    }
    static void apply(WayfarerModel m,Wayfarer.Activity activity,float ticks,float breath){
        float gather=0,extend=0;
        switch(activity){
            case WINDUP -> gather=ease(ticks/(HookCast.WIND-3f));
            case FIGHT -> {
                float forward=ease((ticks+1)/4);
                gather=1-forward;
                extend=forward;
            }
            case GUARD -> extend=1-ease(ticks/8);
            default -> { }
        }
        float held=activity==Wayfarer.Activity.WORK?0:1;
        m.body.yRot=.34f*gather-.19f*extend;
        m.body.xRot=-.11f*gather+.14f*extend;
        m.head.zRot=.042f*gather+breath*.02f;
        m.rightLeg.setRotation(.12f+.07f*extend,.10f,.055f);
        m.leftLeg.setRotation(-.12f-.07f*extend,-.10f,-.055f);
        m.rightArm.setRotation(-.54f-2.15f*gather-1.12f*extend+breath*.03f,
                .19f+.50f*gather-.39f*extend,.16f+.46f*gather-.05f*extend);
        m.leftArm.setRotation(-.61f-.22f*held-.39f*gather-.29f*extend,
                .21f-.41f*gather+.29f*extend,-.11f-.08f*extend);
    }
}
