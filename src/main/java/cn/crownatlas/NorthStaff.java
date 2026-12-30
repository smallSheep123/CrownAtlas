package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.OutfitParts.*;
import static net.minecraft.util.Mth.*;

/** The northern walker's ordinary held stick is a full-length ash staff.
 * Unrelated stacks, other arms and calls from other layers stay vanilla. */
final class NorthStaff extends ItemInHandLayer<Wayfarer,WayfarerModel> {
    private final WayfarerRenderer renderer;
    private int id,checked;
    private float ground;
    NorthStaff(WayfarerRenderer parent,ItemInHandRenderer items){
        super(parent,items);
        this.renderer=parent;
    }
    static void define(PartDefinition root){
        var handle=fabric(HIDE).addBox(-.55f,-6,-.55f,1.1f,20.05f,1.1f);
        dye(handle,GILT).addBox(-.64f,-4.68f,-.64f,1.28f,.86f,1.28f);
        dye(handle,WOOD).addBox(-.76f,-6.98f,-.76f,1.52f,1.42f,1.52f);
        dye(handle,STEEL).addBox(-.6f,13.14f,-.6f,1.2f,1.16f,1.2f);
        dye(handle,DARK).addBox(-.63f,-3.66f,-.63f,1.26f,7.72f,1.26f);
        root.addOrReplaceChild("walkingStick",handle,PartPose.ZERO);
    }
    static boolean uses(Wayfarer p){
        return NorthWay.PACK.equals(p.identity())&&p.activity()==Wayfarer.Activity.WALK
                &&p.getMainArm()==HumanoidArm.RIGHT&&p.isAlive()&&!p.isSwimming()&&!p.isPassenger()
                &&!p.isUsingItem()&&p.getOffhandItem().isEmpty()&&p.getMainHandItem().is(Items.STICK);
    }
    // One short trace per tick only for the nearby owner of the prop.
    // Extra height is local to the foot of the staff, not the walker's tile.
    private float floorDelta(Wayfarer p,float x,float z){
        if(p.getId()==id&&p.tickCount==checked)return ground;
        boolean reset=p.getId()!=id||p.tickCount!=checked+1;
        id=p.getId();checked=p.tickCount;
        if(p.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())>18*18)return ground=0;
        float yaw=p.yBodyRot*DEG_TO_RAD,unit=.931f/16;
        double dx=(x*cos(yaw)+z*sin(yaw))*unit,dz=(x*sin(yaw)-z*cos(yaw))*unit;
        Vec3 foot=p.position().add(dx,0,dz);
        var at=BlockPos.containing(foot);
        if(p.level().getChunkSource().getChunk(at.getX()>>4,at.getZ()>>4,ChunkStatus.FULL,false)==null)return ground=0;
        var hit=p.level().clip(new ClipContext(foot.add(0,.65,0),foot.add(0,-.65,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        float now=hit.getType()==HitResult.Type.BLOCK?(float)(p.getY()-hit.getLocation().y)/unit:0;
        return ground=reset?now:approach(ground,now,2.7f);
    }
    @Override protected void renderArmWithItem(LivingEntity who,ItemStack stack,ItemDisplayContext display,
            HumanoidArm hand,PoseStack matrix,MultiBufferSource buffers,int light){
        if(hand!=HumanoidArm.RIGHT||!(who instanceof Wayfarer p)||!uses(p)||!stack.is(Items.STICK)){
            super.renderArmWithItem(who,stack,display,hand,matrix,buffers,light);
            return;
        }
        if(p.isInvisible())return;
        var model=getParentModel();
        var a=model.rightArm;
        float cx=cos(a.xRot),sx=sin(a.xRot),cy=cos(a.yRot),sy=sin(a.yRot),cz=cos(a.zRot),sz=sin(a.zRot);
        // Rotate the actual palm (-1, 8.9, -.6) in the same ZYX order as ModelPart.
        float fore=8.9f*sx-.6f*cx,down=8.9f*cx+.6f*sx,side=-cy+fore*sy;
        float gx=a.x+cz*side-sz*down,gy=a.y+sz*side+cz*down,gz=a.z+sy+cy*fore;
        float tx=-8.88f,tz=-5.04f+7.85f*model.poleStep;
        float ty=24.31f+floorDelta(p,tx,tz)-3.25f*model.poleLift;
        float dx=tx-gx,dy=ty-gy,dz=tz-gz;
        float length=sqrt(dx*dx+dy*dy+dz*dz);
        matrix.pushPose();
        try{
            matrix.translate(gx/16,gy/16,gz/16);
            // The entire staff swings around the grip. Only a small hand
            // slide is needed at the extremes of a stride.
            matrix.mulPose(Axis.ZP.rotation((float)Math.atan2(-dx,dy)));
            matrix.mulPose(Axis.XP.rotation((float)Math.atan2(dz,sqrt(dx*dx+dy*dy))));
            matrix.translate(0,(clamp(length,8,19.8f)-14.3f)/16,0);
            model.staff.render(matrix,buffers.getBuffer(RenderType.entityCutoutNoCull(renderer.getTextureLocation(p))),
                    light,LivingEntityRenderer.getOverlayCoords(p,0));
        }finally{matrix.popPose();}
    }
}
