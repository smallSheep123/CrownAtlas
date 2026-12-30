package cn.crownatlas;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/**
 * Read the actual text of the waxed sign. A pair of broad painted boards
 * is legible at a trot, with no HUD and no changes to vanilla signs in
 * other dimensions. The tiny cache holds terrain data only, never a level,
 * a chunk, a player or text supplied by a world.
 */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class Lettering {
    private static final ResourceLocation SKY=ResourceLocation.tryParse("crownatlas:sky");
    private static final RenderType WOOD=RenderType.entityCutout(
        ResourceLocation.tryParse("minecraft:textures/block/dark_oak_planks.png"));
    private static final MultiBufferSource.BufferSource INK=MultiBufferSource.immediate(new BufferBuilder(4096));
    private static final IdentityHashMap<RoadNotes.Board,Integer> heights=new IdentityHashMap<>();
    // Candidate selection depends only on the camera's block in the fixed
    // atlas. Keep one cell, and always re-read live sign text and lighting.
    private record Panel(BlockPos at,String title,int hand){}
    private static final ArrayList<Panel> nearby=new ArrayList<>(4);
    private static int cellX=Integer.MIN_VALUE,cellZ=Integer.MIN_VALUE;
    private Lettering(){}

    @SubscribeEvent public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        var mc=Minecraft.getInstance();
        ClientLevel world=mc.level;
        if(world==null||!SKY.equals(world.dimensionType().effectsLocation()))return;
        Vec3 eye=e.getCamera().getPosition();
        int x=(int)floor(eye.x),z=(int)floor(eye.z);
        if(x!=cellX||z!=cellZ)select(x,z);
        boolean emitted=false;
        for(int i=0;i<nearby.size();i++){
            var a=nearby.get(i);
            emitted|=paint(e,mc,world,eye,a.at,a.title,a.hand);
        }
        if(emitted)INK.endBatch();
    }
    private static void select(int x,int z){
        nearby.clear();
        var marks=Atlas.tile(x,z).markers;
        for(int i=0;i<marks.size();i++){
            var m=marks.get(i);
            if(abs(x-m.x())>17||abs(z-m.z())>17)continue;
            var b=Atlas.graph.notes.at(m);
            if(b==null)continue;
            int y=heights.computeIfAbsent(b,RoadNotes.Board::ground)+2;
            for(int u=-1;u<=1;u+=2){
                var to=u<0?b.left():b.right();
                nearby.add(new Panel(new BlockPos(b.x(u,0),y,b.z(u,0)),to.line(u<0),u));
            }
        }
        for(var h:HarbourPlan.ALL){
            if(abs(x-h.x)>205||abs(z-h.z)>205)continue;
            int u=h.u(x,z),v=h.v(x,z);
            if(u>14||u< -36||v<145||v>198)continue;
            dock(h,-4,163,h.town);
            dock(h,DockNotices.POST,171,DockNotices.BOARD);
            dock(h,HarbourPlan.SLIP-2,HarbourPlan.LIP+1,h.town);
        }
        cellX=x;
        cellZ=z;
    }
    private static void dock(HarbourPlan h,int u,int v,String mark){
        nearby.add(new Panel(new BlockPos(h.x(u,v),Port.PIER+2,h.z(u,v)),mark,0));
    }
    private static boolean paint(RenderLevelStageEvent e,Minecraft mc,ClientLevel world,Vec3 eye,
                                 BlockPos at,String expected,int hand){
        var centre=Vec3.atCenterOf(at);
        if(eye.distanceToSqr(centre)>16*16||!e.getFrustum().isVisible(new AABB(at).inflate(.74))||
           !world.hasChunkAt(at)||!(world.getBlockEntity(at) instanceof SignBlockEntity sign)||
           !sign.isWaxed()||!sign.getBlockState().hasProperty(HORIZONTAL_FACING))return false;
        Direction face=sign.getBlockState().getValue(HORIZONTAL_FACING);
        Vec3 delta=centre.subtract(eye);
        if(delta.x*face.getStepX()+delta.z*face.getStepZ()>.21)return false;
        var front=sign.getFrontText();
        if(!front.hasGlowingText())return false;
        boolean filtered=mc.isTextFilteringEnabled();
        String title=front.getMessage(1,filtered).getString();
        if(!expected.equals(title)||!front.getMessage(0,filtered).getString().isEmpty()||
           !front.getMessage(3,filtered).getString().isEmpty())return false;
        String length=front.getMessage(2,filtered).getString();
        int light=LevelRenderer.getLightColor(world,at);
        PoseStack pose=e.getPoseStack();
        pose.pushPose();
        pose.translate(delta.x,delta.y,delta.z);
        pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(.26*hand,0,-.295);
        float side=hand==0?.83f:.89f;
        VertexConsumer out=INK.getBuffer(WOOD);
        quad(out,pose,-side,-.45f,side,.45f,0,light,161,136,116);
        quad(out,pose,-side+.035f,-.387f,side-.035f,.387f,.005f,light,255,247,216);
        // Narrow pale bands and pegs belong to the timber. They follow
        // the real light level and disappear behind a post or a passer-by.
        for(int n=-1;n<=1;n+=2){
            float y=.371f*n;
            quad(out,pose,-side+.037f,y-.012f,side-.037f,y+.012f,.008f,light,255,195,110);
            float x=(side-.087f)*n;
            quad(out,pose,x-.03f,-.03f,x+.03f,.03f,.009f,light,125,122,132);
        }
        int ink=LightTexture.pack(max(12,LightTexture.block(light)),LightTexture.sky(light));
        line(mc,pose,title,.15f,2*side-.24f,.031f,0xfffcecc3,ink);
        line(mc,pose,length,-.153f,2*side-.24f,hand==0?.0275f:.0245f,0xffffce76,ink);
        pose.popPose();
        return true;
    }
    private static void line(Minecraft mc,PoseStack pose,String s,float y,float width,float limit,int colour,int light){
        int pixels=mc.font.width(s);
        if(pixels<1)return;
        float scale=min(width/pixels,limit);
        pose.pushPose();
        pose.translate(0,y,.019);
        pose.scale(scale,-scale,scale);
        mc.font.drawInBatch(s,-pixels*.5f,-4,colour,false,pose.last().pose(),INK,
            net.minecraft.client.gui.Font.DisplayMode.NORMAL,0,light);
        pose.popPose();
    }
    private static void quad(VertexConsumer v,PoseStack p,float x,float y,float a,float b,float z,int light,
                             int r,int g,int blue){
        corner(v,p,x,y,z,0,.75f,light,r,g,blue);
        corner(v,p,a,y,z,1,.75f,light,r,g,blue);
        corner(v,p,a,b,z,1,.25f,light,r,g,blue);
        corner(v,p,x,b,z,0,.25f,light,r,g,blue);
    }
    private static void corner(VertexConsumer v,PoseStack p,float x,float y,float z,float u,float t,
                               int light,int r,int g,int b){
        v.vertex(p.last().pose(),x,y,z).color(r,g,b,255).uv(u,t).overlayCoords(OverlayTexture.NO_OVERLAY)
            .uv2(light).normal(p.last().normal(),0,0,1).endVertex();
    }
}
