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
    // These wrapped canvas practice pads tie to the existing rails. They
    // neither occupy a freight slot nor change the collision of the deck.
    static void cargo(Windship hull,PoseStack poses,MultiBufferSource buffers,int light,float partial){
        int flags=hull.targetBoard()-1;
        for(int lane=1;lane<=2;lane++){
            double x=-side(lane)*CapeGuard.RAIL-.24,z=WingBowman.V-.64;
            boolean lost=(flags&bit(lane))!=0;
            block(poses,buffers,light,lost?Blocks.BROWN_WOOL:Blocks.WHITE_WOOL,x,1.01,z,.48,.92,1.28);
            for(double v:new double[]{.19,.97})
                block(poses,buffers,light,Blocks.SPRUCE_PLANKS,x-.018,1,z+v,.516,.95,.12);
            if(lost)block(poses,buffers,light,Blocks.RED_WOOL,x-.022,1.36,z+.46,.524,.28,.36);
        }
        int flight=(flags>>2)-1;
        if(flight<0)return;
        int lane=1+flight/CapeGuard.FLIGHT;
        double t=flight%CapeGuard.FLIGHT+(hull.lakeUnderWay()?partial:0);
        var tip=CapeGuard.localBolt(lane,t);
        var prev=CapeGuard.localBolt(lane,t-.01);
        var dir=t==0?CapeGuard.localBolt(lane,.01).subtract(tip):tip.subtract(prev);
        poses.pushPose();
        try{
            poses.translate(tip.x,tip.y,tip.z);
            poses.mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(dir.y,dir.x)));
            block(poses,buffers,light,Blocks.SPRUCE_WOOD,-1.18,-.045,-.045,1.12,.09,.09);
            block(poses,buffers,light,Blocks.RED_WOOL,-.16,-.105,-.105,.20,.21,.21);
            block(poses,buffers,light,Blocks.WHITE_WOOL,-1.26,-.12,-.04,.32,.24,.08);
        }finally{poses.popPose();}
    }
    static void draw(Windship hull,PoseStack poses,MultiBufferSource buffers,int light){
        int lane=hull.wingLane();
        var face=local(lane);
        for(int i:new int[]{-1,1})
            block(poses,buffers,light,Blocks.STRIPPED_SPRUCE_LOG,face.minX,.98,FORWARD+.85*i-.09,THICK,.45,.18);
        block(poses,buffers,light,Blocks.TARGET,face.minX,face.minY,face.minZ,THICK,2*HALF,2*HALF);
        if(hull.targetBoard()>=2){
            double x=side(lane)>0?face.maxX+.004:face.minX-.045;
            block(poses,buffers,light,hull.targetBoard()==2?Blocks.LIME_WOOL:Blocks.GRAY_WOOL,
                    x,HEIGHT-.49,FORWARD-.49,.04,.98,.98);
        }
    }
}
