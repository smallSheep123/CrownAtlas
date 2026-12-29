package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** The street outfits ride the regular humanoid bones. No extra actors or draw pass. */
abstract class OutfitParts<E extends Enum<E>> {
    private static final String[] BONES={"head","body","right_arm","left_arm","right_leg","left_leg"};
    static final int HEAD=0,BODY=1,RIGHT=2,LEFT=3,RLEG=4,LLEG=5;
    static final int CAP=0,DARK=1,HAIR=2,COAT=3,LINEN=4,HIDE=5,
            IRON=6,EDGE=7,GILT=8,STEEL=9,ROPE=11,WOOD=12,RED=13;
    final ModelPart[][] kit;
    E last;

    OutfitParts(ModelPart root,String prefix,E[] jobs){
        kit=new ModelPart[jobs.length][BONES.length];
        for(var j:jobs)for(int n=0;n<BONES.length;n++){
            var parent=root.getChild(BONES[n]);
            String name=prefix+j.ordinal();
            if(parent.hasChild(name)){
                var part=parent.getChild(name);
                kit[j.ordinal()][n]=part;
                part.visible=false;
            }
        }
    }
    static CubeListBuilder dye(CubeListBuilder parts,int tile){
        return switch(tile){
            case WOOD -> parts.texOffs(92,8);
            case RED -> parts.texOffs(60,8);
            default -> parts.texOffs(tile%3*42,32+tile/3*20);
        };
    }
    static CubeListBuilder fabric(int tile){
        return dye(CubeListBuilder.create(),tile);
    }
    static void fit(PartDefinition root,String prefix,Enum<?> job,int joint,CubeListBuilder cubes){
        root.getChild(BONES[joint]).addOrReplaceChild(prefix+job.ordinal(),cubes,PartPose.ZERO);
    }
    boolean change(E job){
        if(last!=null&&last!=job)for(var p:kit[last.ordinal()])if(p!=null)p.visible=false;
        last=job;
        return job!=null;
    }
}
