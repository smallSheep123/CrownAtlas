package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.model.data.ModelData;
import static cn.crownatlas.DeckArrow.*;

/** Archery boards fixed to the escort's inboard gunwale. */
final class CapeTargetRenderer {
    private CapeTargetRenderer(){}
    private static void block(PoseStack poses,MultiBufferSource buffers,int light,Block block,
                              double x,double y,double z,double w,double h,double d){
        poses.pushPose();
        try{
            poses.translate(x,y,z);
            poses.scale((float)w,(float)h,(float)d);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(),
                    poses,buffers,light,OverlayTexture.NO_OVERLAY,ModelData.EMPTY,null);
        }finally{poses.popPose();}
    }
    static void draw(Windship hull,PoseStack poses,MultiBufferSource buffers,int light){
        int lane=hull.wingLane();
        var face=local(lane);
        for(int i:new int[]{-1,1})
            block(poses,buffers,light,Blocks.STRIPPED_SPRUCE_LOG,face.minX,.98,FORWARD+.85*i-.09,THICK,.45,.18);
        block(poses,buffers,light,Blocks.TARGET,face.minX,face.minY,face.minZ,THICK,2*HALF,2*HALF);
        if(hull.targetBoard()==2){
            double x=side(lane)>0?face.maxX+.004:face.minX-.045;
            block(poses,buffers,light,Blocks.LIME_WOOL,x,HEIGHT-.49,FORWARD-.49,.04,.98,.98);
        }
    }
}
