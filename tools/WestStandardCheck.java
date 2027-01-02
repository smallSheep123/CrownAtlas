package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static cn.crownatlas.WestStandard.Silk;
import static cn.crownatlas.WestStandard.Silk.*;
import static java.lang.Math.*;

/** No renderer bootstrap. Sample the actual back mount, combat poses,
 * visibility from the south watch, and both cuts of the team's cloth. */
final class WestStandardCheck {
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static void marks() throws Exception {
        var name=Component.translatable("journey.crownatlas.west.banner");
        for(int i=0;i<24;i++){
            int side=2+SandFront.side(i);
            boolean flag=WestColumn.standard(i);
            check(WestStandard.bearer(side,i%6,flag?name:null)==flag,"wrong file");
            check(!WestStandard.bearer(side,i%6,Component.translatable("journey.crownatlas.west.captain"))&&
                    !WestStandard.bearer(5-side,i%6,name)&&!WestStandard.bearer(7-side,i%6,name),"foreign colours");
        }
        var url=WestStandardCheck.class.getResource("/assets/crownatlas/textures/entity/west_standards.png");
        check(url!=null,"missing standard atlas");
        var img=ImageIO.read(url);
        check(img.getWidth()==64&&img.getHeight()==64,"wrong atlas");
        for(int v=0;v<32;v++)for(int u=0;u<64;u++){
            int cut=min(v,31-v);
            check(img.getRGB(u,v)>>>24==(u<=55-cut?255:0),"wheat fork");
            check(img.getRGB(u,v+32)>>>24==(u<=39+cut?255:0),"copper point");
        }
    }
    public static void main(String[] args) throws Exception {
        marks();
        for(int i=-24000;i<48000;i++){
            int day=floorMod(i,24000);boolean lit=day>=12500&&day<23000;
            check(WestStandard.night(i,0,true)==lit&&!WestStandard.night(i,1,true)&&
                    !WestStandard.night(i,0,false),"dusk or death");
        }
        for(int block=0;block<16;block++)for(int sky=0;sky<16;sky++)for(int floor=6;floor<=11;floor++){
            int initial=net.minecraft.client.renderer.LightTexture.pack(block,sky);
            check(WestStandard.raised(initial,floor)==net.minecraft.client.renderer.LightTexture.pack(max(block,floor),sky),
                    "lamp darkened a brighter source or changed the sky");
        }
        var silk=new Silk();var blade=new RoadBladePose();
        var stack=new PoseStack();var turn=new Quaternionf();var pt=new Vector3f();
        double lampHead=100,lampFloor=100,vertical=1;
        double front=10,side=10,watch=10,neck=10,hem=10;
        int samples=0;
        for(var stance:Pose.values())for(int grain=0;grain<2;grain++)for(int tick=0;tick<4096;tick++){
            float gait=(tick/32)%2;
            silk.set(grain==1,tick,.25f,gait,0);
            for(int row=0;row<=ROWS;row++){
                int root=row*STRIDE,tail=root+COLUMNS;
                check(silk.x[root]==0&&silk.z[root]==0&&abs(silk.y[root]-TOP-row*HEIGHT/ROWS)<.0001,"loose tie");
                front=min(front,abs(silk.x[tail]));side=min(side,silk.z[tail]);
                watch=min(watch,(22*silk.z[tail]+16*(grain==1?1:-1)*silk.x[tail])/hypot(22,16));
                for(int k=root+1;k<=tail;k++){
                    double d=hypot(hypot(silk.x[k]-silk.x[k-1],silk.z[k]-silk.z[k-1]),silk.y[k]-silk.y[k-1]);
                    check(abs(d-LENGTH/COLUMNS)<.00005&&silk.z[k]>silk.z[k-1],"stretch or inversion");
                    if(row>0)check(silk.y[k]-silk.y[k-STRIDE]>.29,"collapsed hem");
                }
            }
            blade.sample(stance,(tick%32)*.5f,12,tick%2==0,(tick%7)/7f,false,-1,gait,
                    (float)cos(tick*.6),tick%13<5?tick%13:-1);
            stack.setIdentity();
            stack.mulPose(turn.rotationZYX(blade.roll,blade.turn,blade.lean));
            WestStandard.mount(stack,turn,blade.lean);
            var m=stack.last().pose();
            // Closest point on the pole above the neck, in skin pixels.
            for(int j=2;j<=22;j++){
                m.transformPosition(0,-j/16f,0,pt);
                if(pt.y<=0&&pt.y>=-.55f)neck=min(neck,hypot(pt.x,pt.z)*16-.62);
            }
            stack.pushPose();
            WestStandard.hang(stack,turn,blade.lean,blade.roll,tick*.6f,gait);
            var lamp=stack.last().pose();
            lamp.transformPosition(.5f,.315f,.5f,pt);
            lampHead=min(lampHead,hypot(pt.x,pt.z)*16);
            lampFloor=min(lampFloor,(24-blade.neckY)/16-pt.y);
            lamp.transformDirection(0,1,0,pt);pt.normalize();
            vertical=min(vertical,-pt.y);
            stack.popPose();
            stack.mulPose(turn.rotationY(-.75f*blade.turn));
            for(int k=ROWS*STRIDE;k<SIZE;k++){
                m.transformPosition(silk.x[k],silk.y[k],silk.z[k],pt);
                hem=min(hem,(24-blade.neckY)/16-pt.y);
            }
            samples++;
        }
        System.out.printf(Locale.ROOT,"LAMP_MOUNT poses=%d radialPx=%.3f centreY=%.3f upright=%.4f%n",
                samples,lampHead,lampFloor,vertical);
        check(lampHead>9&&lampFloor>1.8&&vertical>.98,"hanging lantern intersects the wearer or tips");
        check(front>.55&&side>1.45&&watch>1.70,"edge-on on the march");
        check(neck>sqrt(2)*4.5&&hem>2,"shaft or hem too low");
        var still=new Silk();
        silk.set(true,0,0,0,1);still.set(true,200,0,1,1);
        check(java.util.Arrays.equals(silk.x,still.x)&&java.util.Arrays.equals(silk.y,still.y)&&
                java.util.Arrays.equals(silk.z,still.z),"fallen cloth still flying");
        System.out.printf(Locale.ROOT,"OK poses=%d front=%.3f side=%.3f watch=%.3f shaftPixels=%.3f hem=%.3f%n",
                samples,front,side,watch,neck,hem);
    }
}
