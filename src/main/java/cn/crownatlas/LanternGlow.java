package cn.crownatlas;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static cn.crownatlas.Lamplight.*;
import static java.lang.Math.*;

/** Light falling on solid ground under carried lamps. No block or light
 * updates, world writes, chunk tickets, particles or additional textures. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class LanternGlow extends RenderType {
    private static final int BYTES=98304;
    private LanternGlow(){
        super("crownatlas_lamplight",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,
                BYTES,false,false,()->{},()->{});
    }
    private static final RenderType TYPE=RenderType.create("crownatlas_lamplight",
            DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,BYTES,false,false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY).setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setLayeringState(POLYGON_OFFSET_LAYERING)
                    .createCompositeState(false));
    private static final MultiBufferSource.BufferSource BATCH=MultiBufferSource.immediate(new BufferBuilder(BYTES));
    private static final WetRoad.Top[] cuts=new WetRoad.Top[SlopingStreet.COUNT+1];
    private static final Matrix4f inverse=new Matrix4f();
    private static final BlockPos.MutableBlockPos cursor=new BlockPos.MutableBlockPos();
    private static final Lamp[] lamps=new Lamp[LIMIT];
    static {for(int i=0;i<LIMIT;i++)lamps[i]=new Lamp();}
    private static int n,rendered;
    static int sources(){return rendered;}
    static Lamplight source(int i){return lamps[java.util.Objects.checkIndex(i,rendered)].field;}
    private static boolean accepting;
    private static int faces,scans,levelReads,peak;
    static int faces(){return faces;}
    static int scans(){return scans;}
    static int reads(){return levelReads;}
    static int peak(){return peak;}

    // Called with the *actual* lantern model matrix. Only collect grips
    // during the level's entity pass. Never keep a living entity between frames.
    static void grip(PoseStack pose){
        if(!accepting)return;
        var m=pose.last().pose();
        float x=m.m00()*.5f+m.m10()*.315f+m.m20()*.5f+m.m30();
        float y=m.m01()*.5f+m.m11()*.315f+m.m21()*.5f+m.m31();
        float z=m.m02()*.5f+m.m12()*.315f+m.m22()*.5f+m.m32();
        float d2=x*x+y*y+z*z;
        if(!(d2<RANGE*RANGE))return;
        int i=n;
        if(i==LIMIT){
            i=0;
            for(int j=1;j<LIMIT;j++)if(lamps[j].d2>lamps[i].d2)i=j;
            if(lamps[i].d2<=d2)return;
        }else n++;
        lamps[i].d2=d2;
        lamps[i].grip.set(x,y,z);
    }

    private static WetRoad.Top slope(int code){
        if(code<1||code>=cuts.length)return null;
        if(cuts[code]==null)cuts[code]=new WetRoad.Top((float)SlopingStreet.corner(code,0),
                (float)SlopingStreet.corner(code,1),(float)SlopingStreet.corner(code,2),
                (float)SlopingStreet.corner(code,3));
        return cuts[code].valid()?cuts[code]:null;
    }
    private static final class Lamp {
        final Vector3f grip=new Vector3f();
        final Lamplight field=new Lamplight();
        final float[] alpha=new float[5];
        final float[] shade=new float[CELLS];
        final BlockState[] floor=new BlockState[CELLS];
        long tick=Long.MIN_VALUE;
        int columnY;
        float d2;
        // At most one height pass per rendered grip and simulation tick.
        // Offscreen entities cannot request surfaces. A wall, water, unknown
        // chunk, non-solid cover or broken grade closes that whole column.
        void survey(ClientLevel level,int sx,int sy,int sz){
            tick=level.getGameTime();columnY=sy;
            field.centre(sx,sz);
            for(int i=0;i<CELLS;i++){
                field.top[i]=null;floor[i]=null;
                int x=field.x0+i%N,z=field.z0+i/N;
                int dx=x-sx,dz=z-sz;
                if(dx*dx+dz*dz>34)continue;
                var chunk=WetRoadClient.loaded(level,x,z);
                if(chunk==null)continue;
                scans++;
                for(int y=sy+1;y>=sy-3;y--){
                    cursor.set(x,y,z);
                    var s=chunk.getBlockState(cursor);
                    levelReads++;
                    if(s.isAir())continue;
                    if(!s.getFluidState().isEmpty())break;
                    WetRoad.Top t;
                    if(s.getBlock() instanceof SlopingStreet)t=slope(SlopingStreet.code(s));
                    else if(s.getBlock() instanceof SlabBlock&&s.getValue(SlabBlock.TYPE)==SlabType.BOTTOM)t=WetRoad.SLAB;
                    else if(s.isSolidRender(chunk,cursor)&&s.isCollisionShapeFullBlock(chunk,cursor))t=WetRoad.BLOCK;
                    else break;
                    field.base[i]=y;field.top[i]=t;floor[i]=s;
                    // Don't blow out bright paving beneath a street fixture.
                    int light=level.getBrightness(LightLayer.BLOCK,cursor.set(x,y+1,z));
                    shade[i]=1f-.045f*max(0,light-4);
                    break;
                }
            }
        }
        void draw(ClientLevel level,Matrix4f m,double ex,double ey,double ez,VertexConsumer out,float dim){
            inverse.transformPosition(grip);
            double x=ex+grip.x,y=ey+grip.y,z=ez+grip.z;
            if(!Double.isFinite(x+y+z))return;
            int sx=Mth.floor(x),sy=Mth.floor(y),sz=Mth.floor(z);
            if(tick!=level.getGameTime()||field.x0!=sx-REACH||field.z0!=sz-REACH||columnY!=sy)
                survey(level,sx,sy,sz);
            field.source(x,y,z);
            float gain=dim*distanceFade(d2);
            for(int i=0;i<CELLS;i++){
                var top=field.top[i];
                if(top==null)continue;
                int px=field.x0+i%N,pz=field.z0+i/N,py=field.base[i];
                double u=px+.5,v=pz+.5,h=py+top.y(4);
                if(field.strength(u,h,v)*gain<.45f||!field.visible(u,h,v))continue;
                var chunk=WetRoadClient.loaded(level,px,pz);
                if(chunk==null||chunk.getBlockState(cursor.set(px,py,pz))!=floor[i])continue;
                float power=gain*shade[i];
                for(int j=0;j<5;j++){
                    double tx=px+X[j],ty=py+top.y(j),tz=pz+Z[j];
                    float a=field.strength(tx,ty,tz)*power;
                    alpha[j]=a>=.5f&&(j==4||field.visible(tx,ty,tz))?a:0;
                }
                faces++;
                for(int j:FAN)out.vertex(m,(float)(px-ex)+X[j],(float)(py-ey)+top.y(j),(float)(pz-ez)+Z[j])
                        .color(249,147,57,Math.round(alpha[j])).endVertex();
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void frame(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS){
            n=0;
            accepting=e.getCamera().getFluidInCamera()==FogType.NONE;
            return;
        }
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        accepting=false;faces=0;scans=0;levelReads=0;rendered=0;
        var level=Minecraft.getInstance().level;
        if(n==0||level==null||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation()))return;
        var eye=e.getCamera().getPosition();
        var m=e.getPoseStack().last().pose();
        m.invert(inverse);
        float dim=74*Mth.clamp(1.13f-level.getSkyDarken(e.getPartialTick()),.13f,1);
        VertexConsumer out=BATCH.getBuffer(TYPE);
        try{
            for(int i=0;i<n;i++)lamps[i].draw(level,m,eye.x,eye.y,eye.z,out,dim);
            rendered=n;peak=max(peak,faces);
        }finally{BATCH.endBatch(TYPE);n=0;}
    }
}
