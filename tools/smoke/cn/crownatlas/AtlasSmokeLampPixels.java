package cn.crownatlas;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector4f;
import cn.crownatlas.AtlasSmokeNorthGate.Step;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Lamplight.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.*;
import static java.lang.Math.*;

/** Two small same-frame comparisons per gate. NORMAL and LOWEST bracket the
 * LOW light pass. Read only the currently bound main colour attachment.
 * No framebuffer, pixel store, shader or viewport state changes. */
final class AtlasSmokeLampPixels {
    private static final int SIDE=16,BYTES=SIDE*SIDE*4,MIN=12,RETRIES=4;
    private final ByteBuffer dark=ByteBuffer.allocateDirect(BYTES),lit=ByteBuffer.allocateDirect(BYTES);
    private final int[] attempts=new int[2],warm=new int[2],red=new int[2];
    private Vec3 spot;
    private int x,y,skipped;
    private Step stage;
    private RenderLevelStageEvent first;

    private static boolean safe(){
        int main=Minecraft.getInstance().getMainRenderTarget().frameBufferId;
        return main>0&&glGetInteger(GL_READ_FRAMEBUFFER_BINDING)==main&&
                glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)==main&&glGetInteger(GL_READ_BUFFER)==GL_COLOR_ATTACHMENT0&&
                glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING)==0&&glGetInteger(GL_PACK_ROW_LENGTH)==0&&
                glGetInteger(GL_PACK_SKIP_PIXELS)==0&&glGetInteger(GL_PACK_SKIP_ROWS)==0&&glGetInteger(GL_SAMPLES)==0;
    }
    void before(RenderLevelStageEvent e,Step step){
        first=null;
        if(spot==null||stage!=step||attempts[step==Step.WAIT?0:1]>=RETRIES)return;
        Vec3 p=spot.subtract(e.getCamera().getPosition());
        var clip=new Vector4f((float)p.x,(float)p.y,(float)p.z,1).mul(e.getPoseStack().last().pose())
                .mul(RenderSystem.getModelViewMatrix()).mul(RenderSystem.getProjectionMatrix());
        if(!(clip.w>0))return;
        var rt=Minecraft.getInstance().getMainRenderTarget();
        x=(int)((.5+.5*clip.x/clip.w)*rt.viewWidth)-SIDE/2;
        y=(int)((.5+.5*clip.y/clip.w)*rt.viewHeight)-SIDE/2;
        if(x<0||y<0||x+SIDE>rt.viewWidth||y+SIDE>rt.viewHeight)return;
        attempts[step==Step.WAIT?0:1]++;
        if(!safe()){skipped++;return;}
        glReadPixels(x,y,SIDE,SIDE,GL_RGBA,GL_UNSIGNED_BYTE,dark);
        first=e;
    }

    void after(RenderLevelStageEvent e,Step step,Lamplight lamp,Vec3 feet){
        int k=step==Step.WAIT?0:1;
        if(step!=Step.WAIT&&step!=Step.FOLLOW){spot=null;return;}
        if(first==e&&lamp.strength(spot.x,spot.y,spot.z)>.12f&&lamp.visible(spot.x,spot.y,spot.z)){
            if(!safe())skipped++;
            else{
                glReadPixels(x,y,SIDE,SIDE,GL_RGBA,GL_UNSIGNED_BYTE,lit);
                int count=0;
                for(int i=0;i<BYTES;i+=4){
                    int r=delta(i),g=delta(i+1),b=delta(i+2);
                    // The wet overlay may also dim these pixels. It cannot
                    // add a positive red-dominant falloff on its own.
                    if(r>=4&&g>=2&&r>=g+1&&g>=b+1){count++;red[k]=max(red[k],r);}
                }
                warm[k]=max(warm[k],count);
                if(count>=MIN)log("LAMP_PATCH phase="+step+" ground="+spot+" grip="+
                        new Vec3(lamp.x,lamp.y,lamp.z)+" warm="+count+" redMax="+red[k]);
            }
        }
        stage=step;spot=null;first=null;
        if(warm[k]>=MIN||attempts[k]>=RETRIES)return;

        // Select a solid tile beside the feet for the next frame, then
        // project it with that frame's real camera, including view bob.
        Vec3 eye=e.getCamera().getPosition();
        double ax=eye.x-feet.x,az=eye.z-feet.z,len=hypot(ax,az);
        if(len<3||len>10)return;
        double best=0;
        for(int i=0;i<CELLS;i++){
            var t=lamp.top[i];
            if(t==null)continue;
            double cx=lamp.x0+i%N+.5,cz=lamp.z0+i/N+.5,h=lamp.base[i]+t.y(4);
            double dx=cx-feet.x,dz=cz-feet.z;
            if(abs(dx*az-dz*ax)<.65*len||dx*ax+dz*az<-.5*len||abs(h-feet.y)>.65)continue;
            double score=lamp.strength(cx,h,cz);
            if(score<=.16||score<=best||!lamp.visible(cx,h,cz))continue;
            spot=new Vec3(cx,h,cz);best=score;
        }
    }
    private int delta(int i){return (lit.get(i)&255)-(dark.get(i)&255);}
    void verify(String id){
        log("GATE_PIXELS "+id+" approach="+warm[0]+" follow="+warm[1]+" per="+SIDE*SIDE+
                " reads="+attempts[0]+"/"+attempts[1]+" unsafe="+skipped);
        check(warm[0]>=MIN&&warm[1]>=MIN,"missing lamp pixels "+id);
    }
}
