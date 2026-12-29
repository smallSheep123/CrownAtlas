package cn.crownatlas;

import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.chunk.ChunkStatus;

import static cn.crownatlas.Wayfarer.Role.*;

/** Oilcloth, dyed wool and a short weather cape. Each piece samples
 * swatches on the actor's clothes, sharing a texture and render pass. */
final class RainWrap {
    private static final class Exposure {
        int next,change;
        boolean wet,worn;
    }
    private static final WeakHashMap<Wayfarer,Exposure> seen=new WeakHashMap<>();
    private static boolean outside(Wayfarer actor){
        var level=actor.level();
        if(!level.isRaining()||!HighlandSky.KEY.equals(level.dimensionType().effectsLocation()))return false;
        var p=BlockPos.containing(actor.getX(),actor.getEyeY(),actor.getZ());
        return level.getChunkSource().getChunk(p.getX()>>4,p.getZ()>>4,ChunkStatus.FULL,false)!=null
                &&level.isRainingAt(p);
    }
    // Sample only visible actors. A short walk beneath a sign or a
    // projecting eave shouldn't make a traveller unpack the whole load.
    static boolean wearing(Wayfarer npc){
        if(!npc.isAlive()||npc.isSwimming()||npc.isInWater()||npc.role()==RAIDER)return false;
        var s=seen.computeIfAbsent(npc,k->new Exposure());
        int now=npc.tickCount;
        if(s.next<=now){
            int name=npc.identity().hashCode();
            boolean rain=outside(npc);
            if(s.next==0||now-s.next>180){
                s.wet=s.worn=rain;
            }else if(s.wet!=rain){
                s.wet=rain;
                s.change=now+(rain?9+(name&31):72+(name&63));
            }else if(now>=s.change)s.worn=rain;
            s.next=now+7+((name>>>7)&3);
        }
        return s.worn;
    }

    private final ModelPart hood,cap,collar,flap,blanket,bag,sleeveL,sleeveR;
    RainWrap(ModelPart root){
        var head=root.getChild("head");
        var body=root.getChild("body");
        hood=head.getChild("cowl");
        cap=head.getChild("stormhat");
        collar=body.getChild("clasp");
        flap=body.getChild("rainflap");
        blanket=body.getChild("raincape");
        bag=body.getChild("oiled");
        sleeveL=root.getChild("left_arm").getChild("epaulet");
        sleeveR=root.getChild("right_arm").getChild("epaulet");
    }
    private static CubeListBuilder cloth(int u,int v){return CubeListBuilder.create().texOffs(u,v);}
    private static void bind(PartDefinition bone,String id,CubeListBuilder b){
        bone.addOrReplaceChild(id,b,PartPose.ZERO);
    }
    static void define(PartDefinition root){
        var h=root.getChild("head");
        var b=root.getChild("body");
        // Keep the brow, eyes and cheeks clear even for actors with braids.
        bind(h,"cowl",cloth(0,32).addBox(-4,-8,-4,8,2,8,new CubeDeformation(.79f))
                .texOffs(0,32).addBox(-4.74f,-6.8f,2.82f,9.48f,6.73f,2.1f)
                .texOffs(0,32).addBox(-4.79f,-6.4f,-2.98f,1.13f,5.96f,6.1f)
                .texOffs(0,32).addBox(3.66f,-6.4f,-2.98f,1.13f,5.96f,6.1f));
        bind(h,"stormhat",cloth(42,32).addBox(-4,-8.97f,-4,8,2,8,new CubeDeformation(.49f))
                .texOffs(0,32).addBox(-4,-7.47f,-4,8,.55f,8,new CubeDeformation(1.62f,.11f,1.76f))
                .texOffs(0,32).addBox(-4,-8.38f,-4,8,.58f,8,new CubeDeformation(.55f,0,.55f)));
        bind(b,"clasp",cloth(0,32).addBox(-4.45f,-.22f,-3.1f,8.9f,3.19f,5.88f)
                .texOffs(84,72).addBox(-.55f,.61f,-3.46f,1.12f,1.19f,.48f));
        bind(b,"raincape",cloth(0,32).addBox(-4.58f,1.44f,2.28f,9.16f,8.75f,1.42f));
        b.addOrReplaceChild("rainflap",cloth(0,32).addBox(-4.46f,-.18f,0,8.92f,4,1.13f)
                .texOffs(42,32).addBox(-4.47f,3.46f,-.06f,8.94f,.58f,1.28f),
                PartPose.offset(0,9.88f,2.77f));
        bind(b,"oiled",cloth(42,32).addBox(-4.37f,-1.16f,2.3f,8.74f,3.63f,4.47f)
                .texOffs(42,32).addBox(-3.76f,2.38f,5.97f,7.52f,3.1f,.74f)
                .texOffs(0,32).addBox(-.49f,-1.24f,2.47f,.98f,6.35f,4.39f));
        for(boolean left:new boolean[]{false,true}){
            var arm=root.getChild(left?"left_arm":"right_arm");
            bind(arm,"epaulet",cloth(0,32).addBox(left?-1:-3,-2,-2,4,3,4,new CubeDeformation(.39f)));
        }
    }
    boolean set(Wayfarer actor,boolean hasBag,float time,float speed){
        boolean wear=wearing(actor);
        boolean head=wear&&actor.role()!=WATCH&&actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        boolean coat=wear&&actor.role()!=WATCH&&actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        boolean brim=actor.role()==PORTER||actor.role()==NETTER||actor.role()==HAND||actor.role()==PILOT;
        cap.visible=head&&brim;
        hood.visible=head&&!brim;
        collar.visible=sleeveL.visible=sleeveR.visible=coat;
        bag.visible=coat&&hasBag;
        blanket.visible=flap.visible=coat&&!hasBag;
        if(flap.visible)flap.xRot=.085f+Math.min(.29f,speed*.32f)+Mth.sin(time*.17f)*.036f;
        return head;
    }
}
