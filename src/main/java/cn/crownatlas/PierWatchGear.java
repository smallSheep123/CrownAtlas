package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.EquipmentSlot;

/** Small port-specific cuts on the normal skin and joints. The coat opens
 * into separately articulated panels so it does not block long steps. */
final class PierWatchGear extends OutfitParts<PierWatchGear.Cut> {
    enum Cut { FUR, SHAWL, SALT, BRAID, CUSTOMS }
    private static final String KEY="lampRound";
    private static final Cut[] CUTS=Cut.values();
    PierWatchGear(ModelPart model){super(model,KEY,CUTS);}
    private static CubeListBuilder cloth(int x,int y){return CubeListBuilder.create().texOffs(x,y);}
    private static void wear(PartDefinition root,Cut cut,int bone,CubeListBuilder pattern){
        fit(root,KEY,cut,bone,pattern);
    }
    static void define(PartDefinition root){
        // Thick sheltered ears and turned sheepskin shoulders.
        wear(root,Cut.FUR,HEAD,cloth(62,16)
                .addBox(-4.57f,-6.55f,-2.63f,.76f,3.79f,5.3f)
                .addBox(3.81f,-6.55f,-2.63f,.76f,3.79f,5.3f)
                .addBox(-1,-10.46f,-1,2,1.21f,2));
        wear(root,Cut.FUR,BODY,cloth(62,16)
                .addBox(-4.65f,.18f,-2.52f,9.3f,2.5f,5.21f)
                .addBox(-3.4f,2.68f,-2.48f,6.8f,.64f,.6f));
        // The scarf continues from the left shoulder across the sternum.
        wear(root,Cut.SHAWL,HEAD,fabric(HAIR).addBox(1.2f,-4.5f,3.46f,2.8f,2.53f,2.34f));
        wear(root,Cut.SHAWL,BODY,cloth(62,16)
                .addBox(-4.15f,.19f,-2.44f,8.3f,1.57f,5)
                .addBox(-4.16f,1.68f,-2.4f,5.75f,1.37f,4.98f)
                .addBox(-4.15f,3.02f,-2.42f,3.18f,1.15f,4.99f));
        // Wide rush brim and salt worker's thick apron bib.
        wear(root,Cut.SALT,HEAD,cloth(82,0).addBox(-5.83f,-6.57f,-5.94f,11.66f,.58f,11.88f));
        wear(root,Cut.SALT,BODY,fabric(HIDE)
                .addBox(-3.32f,2.88f,-2.47f,6.64f,5.68f,.69f)
                .addBox(-3.75f,9.77f,-2.46f,7.5f,3.84f,.6f));
        // Copper plait and a coil with a real opening, set against the hip.
        wear(root,Cut.BRAID,HEAD,cloth(82,0)
                .addBox(3.37f,-4.83f,.8f,1.47f,4.15f,1.83f)
                .addBox(3.43f,-.99f,1.12f,1.2f,2.14f,1.55f)
                .texOffs(114,0).addBox(3.31f,.76f,1.08f,1.45f,.63f,1.65f));
        wear(root,Cut.BRAID,BODY,cloth(62,0)
                .addBox(-4.06f,7.42f,-3.36f,.72f,3.52f,.63f)
                .addBox(-1.52f,7.42f,-3.36f,.72f,3.52f,.63f)
                .addBox(-3.64f,6.98f,-3.33f,2.41f,.72f,.66f)
                .addBox(-3.64f,10.72f,-3.33f,2.41f,.69f,.66f));
        // Flat topped felt, narrow brass strip, pair of weighted tabs.
        wear(root,Cut.CUSTOMS,HEAD,fabric(CAP)
                .addBox(-4.47f,-9.19f,-4.41f,8.94f,2.73f,8.82f)
                .texOffs(42,72).addBox(-4.55f,-7.62f,-4.52f,9.1f,.65f,9.04f)
                .texOffs(0,32).addBox(-5.22f,-6.8f,-5.25f,10.44f,.51f,10.5f));
        wear(root,Cut.CUSTOMS,BODY,cloth(62,16)
                .addBox(-4.38f,.18f,-2.46f,8.76f,1.71f,5.01f)
                .addBox(-4.13f,1.85f,1.94f,8.26f,3.46f,.79f)
                .texOffs(86,72).addBox(-.92f,.42f,-2.88f,1.84f,1.32f,.61f));
        for(int bone:new int[]{RLEG,LLEG}){
            float x=bone==RLEG?-2.22f:-1.99f;
            wear(root,Cut.FUR,bone,fabric(COAT).addBox(x,.03f,-2.19f,4.21f,3.89f,4.45f));
            wear(root,Cut.SHAWL,bone,fabric(COAT).addBox(x,.04f,-2.18f,4.21f,7.17f,4.39f)
                    .texOffs(62,16).addBox(x,6.78f,-2.21f,4.21f,.67f,4.45f));
            wear(root,Cut.CUSTOMS,bone,fabric(COAT).addBox(x,.05f,-2.14f,4.21f,2.6f,4.39f));
        }
        wear(root,Cut.BRAID,RIGHT,fabric(HIDE).addBox(-3.06f,4.3f,-2.09f,4.14f,3.81f,4.17f));
    }
    void select(Wayfarer actor,int port,boolean wet){
        var c=port==0?null:CUTS[port-4];
        if(!change(c))return;
        var row=kit[c.ordinal()];
        for(int bone=0;bone<row.length;bone++)if(row[bone]!=null)
            row[bone].visible=switch(bone){
                case HEAD -> !wet&&actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
                case RLEG,LLEG -> actor.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
                default -> !wet&&actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            };
    }
}
