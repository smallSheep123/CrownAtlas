package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;

/** One scratch pose per model. No clocks or previous actor: shadow passes,
 * off-screen ticks and switching from an archer cannot advance a stroke.
 * Angles in radians, local points in model pixels (+Y down, -Z forward). */
final class RoadBladePose {
    float turn,lean,roll,nod;
    float rx,ry,rz,wrist,edge,lx,ly,lz,cover;
    float right,left,spread,plant;
    float hipX,hipY,hipZ,neckX,neckY,neckZ;
    float shoulderX,shoulderY,shoulderZ,outX,outY,outZ;

    private static float curve(float t){
        return t<=0?0:t>=1?1:t*t*(3-2*t);
    }
    private static float mix(float a,float b,float weight){return a+(b-a)*weight;}

    // BlockCrown's two Hermite arcs share the blade's velocity at contact.
    // A held pose is still, but the sword does not stop at the hit frame.
    private static float sweep(float t,float before,float after,float a,float hit,float b){
        if(t<=-before)return a;
        if(t>=after)return b;
        float u=(hit-a)/before,v=(b-hit)/after;
        float speed=u*v>0?2*u*v/(u+v):0;
        if(t<0){
            float f=1+t/before;
            return mix(a,hit,curve(f))-before*speed*f*f*(1-f);
        }
        float f=t/after;
        return mix(hit,b,curve(f))+after*speed*f*(1-f)*(1-f);
    }

    // Negative useAge means the off hand is not actually using a shield.
    // Swing is the vanilla attack progress. It adds follow-through once.
    void sample(Pose stance,float age,int windup,boolean pressing,float swing,
                boolean shield,float useAge,float walk,float stride,float hurtAge){
        float gait=Math.min(1,Math.max(0,walk));
        float march=gait*stride;
        turn=.11f-.06f*march;lean=.084f+.038f*gait;roll=-.013f;nod=0;
        rx=-.35f+.18f*march;ry=.18f;rz=.16f;wrist=1.03f;edge=.14f;
        lx=shield?-.46f-.13f*march:-.17f-.41f*march;
        ly=.04f;lz=-.14f;cover=shield?.14f:0;
        right=.09f;left=-.09f;spread=.084f;plant=.12f;
        hipX=-.13f*march;hipZ=0;

        if(stance==Pose.WINDUP||stance==Pose.RECOVERY){
            float t=stance==Pose.WINDUP?Math.min(0,age-windup):age;
            float amount=stance==Pose.WINDUP?curve(age/4):curve((13-age)/5);
            cut(t,amount,pressing,swing,shield,gait);
        }else if(stance==Pose.GUARD&&shield&&useAge>=0){
            float up=curve(Math.min(useAge,age)/5);
            turn=mix(turn,.34f,up);lean=mix(lean,.14f,up);roll=mix(roll,.06f,up);
            // Keep the sword close on the sheltered side of the plate.
            rx=mix(rx,-.89f,up);ry=mix(ry,-.36f,up);rz=mix(rz,.025f,up);
            wrist=mix(wrist,-.43f,up);edge=mix(edge,.29f,up);
            lx=mix(lx,-.765f,up);ly=mix(ly,.46f,up);lz=mix(lz,.035f,up);
            cover=mix(cover,1,up);
            right=mix(right,.26f,up);left=mix(left,-.28f,up);
            spread=mix(spread,.14f,up);plant=mix(plant,.86f,up);
            hipZ=-.28f*up;
        }
        if(hurtAge>=0){
            float recoil=curve(hurtAge/1.35f)*curve((5-hurtAge)/3.65f);
            lean-=.119f*recoil;nod-=.14f*recoil;
            hipZ+=.29f*recoil;
        }
        anchor();
    }

    private void cut(float t,float amount,boolean pressing,float swing,boolean shield,float gait){
        // Settle onto the rear foot. The step begins at direction lock
        // (-5), then the belt, shoulder and finally the blade come through.
        float approach=pressing?curve((-5-t)/2):0;
        float step=curve((t+5)/5);
        float follow=curve(t/1.4f)*curve((6-t)/1.8f)*4*swing*(1-swing);
        turn=mix(turn,sweep(t+.7f,4.3f,3.5f,.42f,-.12f,-.34f),amount);
        lean=mix(lean,sweep(t+.45f,4.55f,3.2f,.015f+.08f*approach,.207f,.293f)+.027f*follow,amount);
        roll=mix(roll,-.105f+.174f*step,amount);nod=.134f*step*amount;
        hipX=mix(hipX,-.38f+.65f*step,amount);
        hipZ=mix(hipZ,.64f-1.56f*step-.4f*approach,amount);
        // High outside the right temple, level on contact, low beside
        // the thigh through recovery. No second arm swing underneath.
        rx=mix(rx,sweep(t,3.2f,3.55f,-2.53f,-1.36f,-.57f),amount);
        ry=mix(ry,sweep(t,3.2f,3.55f,.42f,-.18f,-.29f),amount);
        rz=mix(rz,sweep(t,3.2f,3.55f,-.235f,.034f,.12f),amount);
        wrist=mix(wrist,sweep(t,3.05f,3.55f,.68f,1.145f,1.37f)+.075f*follow,amount);
        edge=mix(edge,sweep(t,3.2f,3.55f,.17f,-.025f,.39f),amount);
        lx=mix(lx,shield?-.61f:-.75f+.46f*step,amount);
        ly=mix(ly,-.11f,amount);lz=mix(lz,-.22f-.12f*step,amount);
        right=mix(right,.27f-.63f*step,amount);left=mix(left,-.285f+.57f*step,amount);
        spread=mix(spread,.148f,amount);
        plant=mix(plant,.95f-.51f*approach*gait,amount);
    }

    // Anchor both shoulder sockets and the neck to the same breastplate.
    // ModelPart uses Z * Y * X. Tilting the torso pivots about the belt.
    private void anchor(){
        float sy=(float)Math.sin(turn),cy=(float)Math.cos(turn);
        float sx=(float)Math.sin(lean),cx=(float)Math.cos(lean);
        float sz=(float)Math.sin(roll),cz=(float)Math.cos(roll);
        float dx=cz*sy*sx-sz*cx,dy=sz*sy*sx+cz*cx,dz=cy*sx;
        float bend=Math.min(right*right,left*left)+spread*spread;
        hipY=12+Math.min(.62f,3.85f*bend)*plant;
        neckX=hipX-12*dx;neckY=hipY-12*dy;neckZ=hipZ-12*dz;
        shoulderX=hipX-10*dx;shoulderY=hipY-10*dy;shoulderZ=hipZ-10*dz;
        outX=5*cz*cy;outY=5*sz*cy;outZ=-5*sy;
    }
}
