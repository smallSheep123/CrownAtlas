package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import static cn.crownatlas.Wayfarer.Activity.*;
import static net.minecraft.util.Mth.*;

/** A single scratch pose per humanoid rig. Hands and items both follow
 * the original arm bones. A working phrase has two turns at the bench,
 * followed by one unhurried look back at the street. Times are ticks. */
final class CounterHands {
    float rx,ry,rz,lx,ly,lz,pitch,yaw,tilt,lean,turn,shift;
    boolean blink;

    static boolean handled(Wayfarer.Activity action){return action==WORK||action==IDLE;}
    boolean move(WayfarerModel model,ModelPart lids,Wayfarer npc,float age,float still){
        var action=npc.activity();
        if(!handled(action))return false;
        var vendor=CounterFolk.member(npc.identity());
        if(vendor==null)return false;
        // A distant attendant keeps vanilla's standing and held-item pose.
        // No movement sampling, entity search or equipment changes.
        double distance=npc.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        if(distance>=24*24)return true;
        float elapsed=npc.actingFor(age);
        float weight=weight((float)distance,elapsed,still);
        if(weight<=0)return true;
        float anvil=action==WORK?model.trades.tools(npc,vendor,elapsed,weight):-1;
        sample(vendor.craft(),vendor.number(),elapsed,action==WORK&&anvil!=0,anvil);
        var r=model.rightArm;
        var l=model.leftArm;
        r.setRotation(lerp(weight,r.xRot,rx),lerp(weight,r.yRot,ry),lerp(weight,r.zRot,rz));
        l.setRotation(lerp(weight,l.xRot,lx),lerp(weight,l.yRot,ly),lerp(weight,l.zRot,lz));
        model.body.setRotation(lerp(weight,model.body.xRot,lean),lerp(weight,model.body.yRot,turn),
                lerp(weight,model.body.zRot,shift));
        model.head.setRotation(lerp(weight,model.head.xRot,pitch),lerp(weight,model.head.yRot,yaw),
                lerp(weight,model.head.zRot,tilt));
        if(weight>.85f&&blink)lids.visible=true;
        return true;
    }

    private static float rise(float t,float a,float b){
        float v=clamp((t-a)/(b-a),0,1);
        return v*v*(3-2*v);
    }
    private static float hold(float t,float a,float b,float c,float d){
        return rise(t,a,b)-rise(t,c,d);
    }
    static float weight(float squared,float elapsed,float still){
        return (1-rise(squared,19*19,24*24))*rise(elapsed,0,8)*rise(still,.12f,.8f);
    }
    static int period(int number){return 145+(number*47)%82;}
    static int offset(int number){return number*97%period(number);}

    // Pitch raises or lowers the shared grip, yaw brings the hands
    // together. Wide motions open outwards to clear sleeves and face.
    private void hands(float a,float b,float c,float d,float e,float f){
        rx=a;ry=b;rz=c;lx=d;ly=e;lz=f;
    }
    void sample(CounterFolk.Craft craft,int number,float elapsed,boolean work){
        sample(craft,number,elapsed,work,craft==CounterFolk.Craft.FORGE?CounterTools.stopAngle(number,1):-1);
    }
    void sample(CounterFolk.Craft craft,int number,float elapsed,boolean work,float anvil){
        float cycle=(elapsed+offset(number))%period(number)*(168f/period(number));
        float t=cycle<124?cycle%62:0;
        float rest=hold(cycle,119,132,149,165);
        float look=hold(cycle,124,136,148,161);
        float side=(number&1)==0?1:-1;
        float breath=sin(cycle*(TWO_PI/168)*3);
        float settle=hold(cycle,14,35,65,100);
        blink=cycle>=126&&cycle<128;
        lean=.024f+.013f*breath;
        shift=side*(.026f*settle-.041f*rest);
        turn=side*.062f*rest;
        pitch=.082f+.027f*breath;
        yaw=side*(.09f*settle+.39f*look);
        tilt=side*(.033f*settle-.051f*look);
        // During a lull keep the main hand well below the face. These
        // also serve as the resting poses between turns at the bench.
        switch(craft){
            case SCALE -> hands(-.53f,-.17f,.08f,-.35f,.12f,-.09f);
            case FORGE -> hands(-.22f,.14f,.18f,-.48f,.16f,-.07f);
            case FINE -> hands(-.62f,-.16f,.085f,-.23f,.04f,-.12f);
            case CLERK -> hands(-.49f,-.21f,.08f,-.62f,.19f,-.1f);
            case CLOTH -> hands(-.31f,-.13f,.063f,-.47f,.15f,-.08f);
            case COLD -> hands(-.27f,.11f,.16f,-.26f,.075f,-.14f);
            case GARDEN -> hands(-.44f,-.15f,.09f,-.31f,.09f,-.12f);
        }
        rx+=.035f*breath-.046f*settle;
        lx-=.026f*breath+.069f*rest;
        if(!work||rest>=1)return;
        float lightR=rx,lightL=lx,outR=ry,outL=ly,rollR=rz,rollL=lz;
        float bend=pitch,gaze=yaw,cant=tilt;
        pitch=.34f+.016f*breath;
        yaw=.085f;
        tilt=.029f*side;
        lean+=.054f*(1-rest);
        switch(craft){
            case SCALE -> {
                // A pinch from the right into the left pan. Hold the
                // offering level while the last few grains settle.
                float pinch=hold(t,1,12,16,26),pan=hold(t,7,19,46,58);
                float wait=hold(t,18,27,45,55);
                hands(-1.2f-.26f*pinch,-.18f-.14f*pinch,.074f,
                        -1.16f-.148f*pan,.215f+.086f*pan,-.065f);
                yaw+=.087f*pinch-.257f*wait;
                pitch+=.052f*wait;
                tilt+=.067f*wait;
            }
            case FORGE -> {
                // Separate lifts, quick square blows and a small rebound.
                // Keep the other hand outside the path of the tool.
                float up=hold(t,1,12,14,18)+hold(t,21,30,31,35);
                float rebound=hold(t,18,20,20,24)+hold(t,35,37,37,41);
                float check=hold(t,36,45,52,61);
                if(anvil>0){
                    // Two low blows. Keep the wrist and the rim of the hammer
                    // clear of the chin even at the top of the backswing.
                    float lift=(1.245f-anvil)*up+.078f*rebound;
                    hands(-anvil-lift,-.175f+.047f*up,.052f*up,
                            -1.085f-.107f*check,.186f+.065f*check,-.084f);
                }else{
                    // Timber and ore are sorted by hand, without a smith's swing.
                    hands(-1.04f-.257f*up-.046f*rebound,-.155f+.071f*up,.103f,
                            -1.08f-.153f*check,.159f+.043f*check,-.097f);
                }
                pitch+=.064f*check-.074f*up;
                yaw-=.18f*check;
                turn+=(1-rest)*(.108f*up-.092f*check);
            }
            case FINE -> {
                // Sight along the shaft, rolling it over the supporting palm.
                float align=hold(t,3,18,43,58),brace=hold(t,6,22,38,54);
                float roll=hold(t,20,31,34,44);
                hands(-1.16f-.472f*align,-.225f-.052f*align+.081f*roll,.062f+.251f*roll,
                        -1.17f-.313f*brace,.16f+.143f*brace,-.09f-.061f*roll);
                pitch-=.079f*align;
                yaw+=.122f*align-.075f*roll;
                tilt+=.109f*brace-.085f*roll;
            }
            case CLERK -> {
                // Three separate writing strokes. Lift the quill off the
                // page on each return, then hesitate with the pen raised.
                float line=hold(t,1,8,9,12)+hold(t,13,20,21,24)+hold(t,25,32,33,36);
                float write=hold(t,0,3,9,12)+hold(t,12,15,21,24)+hold(t,24,27,33,36);
                float think=hold(t,36,45,52,61),page=hold(t,2,11,31,47);
                hands(-1.3f+.11f*write-.165f*think,-.312f+.2f*line,.081f,
                        -1.15f-.068f*page,.224f+.07f*page,-.062f);
                pitch+=.044f*page-.166f*think;
                yaw+=.057f*line-.235f*think;
                tilt-=.061f*think;
            }
            case CLOTH -> {
                // Smooth the two halves out from the fold. The nearer
                // palm finishes first and slides back above the cloth.
                float right=hold(t,4,24,28,44),left=hold(t,12,36,39,55);
                float lift=hold(t,27,34,42,54),follow=hold(t,38,44,52,61);
                hands(-1.2f-.13f*lift,-.311f+.461f*right,.06f+.079f*right,
                        -1.19f-.109f*follow,.276f-.419f*left,-.061f-.066f*left);
                yaw+=.161f*right-.275f*left;
                pitch+=.039f*left;
            }
            case COLD -> {
                // Lift the catch, lower it to the ice, flick the wet
                // hand clear to the side without a second full swing.
                float lift=hold(t,3,18,24,34),prop=hold(t,1,10,21,30);
                float flick=hold(t,36,41,42,49),snap=hold(t,42,45,45,52);
                hands(-1.173f-.38f*lift-.156f*flick,-.168f+.313f*flick-.066f*snap,.1f+.112f*flick,
                        -1.16f-.173f*prop,.209f+.076f*prop,-.095f);
                pitch-=.076f*lift;
                yaw+=.162f*flick;
                tilt-=.085f*flick;
            }
            case GARDEN -> {
                // Pick with the free hand, feel the weight twice, sort.
                float pick=hold(t,1,10,12,21),toss=hold(t,9,19,21,27)+.69f*hold(t,27,33,34,41);
                float sort=hold(t,37,46,50,61);
                hands(-1.2f-.278f*toss,-.245f+.284f*sort,.092f+.05f*sort,
                        -1.19f-.172f*pick,.178f+.107f*pick-.213f*sort,-.066f);
                yaw+=.114f*sort-.211f*pick;
                pitch-=.05f*toss;
            }
        }
        rx=lerp(rest,rx,lightR);ry=lerp(rest,ry,outR);rz=lerp(rest,rz,rollR);
        lx=lerp(rest,lx,lightL);ly=lerp(rest,ly,outL);lz=lerp(rest,lz,rollL);
        pitch=lerp(rest,pitch,bend);yaw=lerp(rest,yaw,gaze);tilt=lerp(rest,tilt,cant);
    }
}
