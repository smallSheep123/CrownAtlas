package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.CounterFolk.Craft.*;

/** Small pieces of the working costume. The two apron panels follow
 * separate legs. Hoods and real armour claim their joints first. */
final class CounterWear extends OutfitParts<CounterFolk.Craft> {
    private static final String PREFIX="tradeWear";
    private static final int OVER=6, SEAM=10;
    private static final CounterFolk.Craft[] TRADES=CounterFolk.Craft.values();
    CounterWear(ModelPart root){super(root,PREFIX,TRADES);}
    private static void cut(PartDefinition root,CounterFolk.Craft job,int joint,CubeListBuilder shape){
        fit(root,PREFIX,job,joint,shape);
    }
    private static CubeListBuilder panel(int colour,int bone,float length,boolean allAround){
        float centre=bone==LLEG?-.02f:.02f;
        var cloth=fabric(colour).addBox(centre-1.94f,-.17f,-2.42f,3.88f,length,allAround?4.84f:.57f);
        return dye(cloth,SEAM).addBox(centre-1.96f,length-.71f,-2.49f,3.92f,.58f,allAround?4.98f:.62f);
    }
    static void define(PartDefinition root){
        // Close-fitting cap, short mantle and brass balance needle.
        var scale=fabric(CAP).addBox(-4.31f,-8.88f,-4.27f,8.62f,2.06f,8.54f)
                .addBox(-3.56f,-9.36f,-3.51f,7.12f,.66f,7.02f);
        cut(root,SCALE,HEAD,dye(scale,EDGE).addBox(-4.46f,-7.22f,-4.42f,8.92f,.73f,8.84f));
        var cape=fabric(OVER).addBox(-4.36f,.14f,-2.39f,8.72f,2.04f,4.78f)
                .addBox(-4.68f,2.18f,-2.57f,9.36f,1.17f,5.14f);
        dye(cape,GILT).addBox(-.61f,2.11f,-2.84f,1.22f,1.38f,.4f);
        dye(cape,HIDE).addBox(1,8.27f,-3.59f,2.9f,3.27f,1.52f);
        cut(root,SCALE,BODY,dye(cape,SEAM).addBox(.88f,8.01f,-3.79f,3.07f,1.22f,1.85f));
        // Hammer worker. Rolled outer cuffs leave the wrist and palm clear.
        var leather=fabric(OVER).addBox(-3.21f,2.65f,-2.47f,6.42f,6.7f,.54f)
                .addBox(-3.97f,8.83f,-2.44f,7.94f,3.14f,.64f);
        for(float x:new float[]{-2.93f,1.93f})dye(leather,HIDE).addBox(x,0,-2.41f,1,3,.51f);
        for(float x:new float[]{-2.89f,1.99f})dye(leather,STEEL).addBox(x,3.21f,-2.65f,.9f,.83f,.3f);
        cut(root,FORGE,BODY,dye(leather,DARK).addBox(-4.12f,8.24f,-2.65f,8.24f,1.06f,5.3f));
        cut(root,FORGE,HEAD,fabric(CAP).addBox(-4.19f,-6.92f,-4.21f,8.38f,1.01f,8.42f)
                .addBox(2.43f,-7.22f,3.76f,1.72f,2.11f,1.38f)
                .addBox(2.84f,-5.7f,4.23f,.92f,3.04f,.57f));
        // Narrow waxed apron, cross strap and a case of reeds or tapers.
        var wax=fabric(OVER).addBox(-2.21f,2.52f,-2.34f,4.42f,9.48f,.55f)
                .addBox(1.08f,5.71f,2.08f,2.57f,6.13f,2.31f);
        for(int k=0;k<7;k++)dye(wax,HIDE).addBox(-3.91f+k*.94f,.17f+k*1.14f,-2.58f,1.38f,1.45f,.63f);
        for(int i=0;i<2;i++)dye(wax,LINEN).addBox(1.47f+i*.94f,2.87f+i*.89f,2.73f,.64f,3.17f,.64f);
        cut(root,FINE,BODY,dye(wax,SEAM).addBox(.97f,5.53f,2,2.82f,.83f,2.6f));
        var plait=fabric(HAIR).addBox(-2.43f,-6,3.67f,4.86f,4.45f,1.9f)
                .addBox(-1.3f,-2.42f,4.21f,2.6f,3.96f,1.23f);
        cut(root,FINE,HEAD,dye(plait,EDGE).addBox(-1.49f,.04f,4.1f,2.98f,.8f,1.66f));
        // Folded scholar's cap, overlapping robe and a tablet tucked under the belt.
        var soft=fabric(CAP).addBox(-4.42f,-9.21f,-4.36f,8.84f,2.26f,8.72f)
                .addBox(-3.02f,-10.1f,-3.68f,7.71f,1.4f,7.23f);
        cut(root,CLERK,HEAD,dye(soft,OVER).addBox(-4.56f,-7.36f,-4.51f,9.12f,.89f,9.02f));
        var robe=fabric(COAT).addBox(-4.19f,3,-2.19f,8.38f,9,4.38f);
        dye(robe,EDGE).addBox(-1.6f,.27f,-2.48f,1.04f,11.69f,.57f);
        dye(robe,OVER).addBox(.11f,7.58f,-3.33f,3.81f,3.67f,1.38f);
        cut(root,CLERK,BODY,dye(robe,LINEN).addBox(.47f,7.01f,-2.99f,2.97f,1.11f,.44f));
        // Three visible folds over one shoulder rather than a full bodice.
        var cloth=fabric(OVER).addBox(1.17f,-.32f,-2.39f,2.92f,4.93f,4.78f)
                .addBox(.18f,4.47f,-2.61f,3.46f,3.12f,.67f)
                .addBox(-2.44f,6.08f,-2.49f,3.08f,2.81f,.57f);
        dye(cloth,SEAM).addBox(.04f,6.66f,-2.79f,3.88f,.5f,.42f);
        cut(root,CLOTH,BODY,dye(cloth,LINEN).addBox(-2.47f,7.79f,-2.61f,2.64f,.5f,.58f));
        var kerchief=fabric(CAP).addBox(-4.3f,-8.59f,-4.12f,8.6f,2.29f,8.56f)
                .addBox(-2.31f,-7.27f,3.57f,5.37f,3.43f,2.19f);
        cut(root,CLOTH,HEAD,dye(kerchief,LINEN).addBox(-4.41f,-6.91f,-4.26f,8.82f,.86f,8.82f));
        // Ribbed wool cap, oiled coat and braced sleeves.
        var wool=fabric(CAP).addBox(-4.31f,-9.46f,-4.31f,8.62f,3.16f,8.62f)
                .addBox(-3.57f,-9.98f,-3.57f,7.14f,.71f,7.14f);
        cut(root,COLD,HEAD,dye(wool,LINEN).addBox(-4.46f,-7.46f,-4.49f,8.92f,1.36f,8.98f));
        var oil=fabric(OVER).addBox(-4.31f,2.53f,-2.35f,8.62f,9.42f,4.7f);
        dye(oil,LINEN).addBox(-4.38f,.24f,-2.52f,8.76f,2.39f,5.04f);
        cut(root,COLD,BODY,dye(oil,HIDE).addBox(-4.41f,8.18f,-2.59f,8.82f,1.21f,5.18f));
        // Broad straw brim above the brow and an open seed purse.
        var straw=fabric(CAP).addBox(-4,-9.39f,-4,8,1.65f,8)
                .addBox(-5.97f,-7.6f,-5.86f,11.94f,.67f,11.72f);
        cut(root,GARDEN,HEAD,dye(straw,EDGE).addBox(-4.14f,-8.17f,-4.14f,8.28f,.62f,8.28f));
        var seeds=fabric(OVER).addBox(-3.83f,8.11f,-2.52f,7.66f,3.88f,.77f)
                .addBox(-3.54f,8.66f,-3.74f,3.34f,3.18f,1.7f);
        dye(seeds,LINEN).addBox(-3.69f,8.44f,-3.88f,3.63f,.64f,1.98f);
        cut(root,GARDEN,BODY,dye(seeds,SEAM).addBox(-4.11f,7.82f,-2.68f,8.22f,.99f,5.36f));
        for(int leg:new int[]{RLEG,LLEG}){
            cut(root,FORGE,leg,panel(OVER,leg,4.75f,false));
            cut(root,CLERK,leg,panel(COAT,leg,6.82f,true));
            cut(root,COLD,leg,panel(OVER,leg,4.25f,true));
            cut(root,GARDEN,leg,panel(OVER,leg,3.15f,false));
        }
        for(int arm:new int[]{LEFT,RIGHT}){
            float x=arm==LEFT?-1.21f:-3.21f;
            cut(root,FORGE,arm,fabric(LINEN).addBox(x,2.16f,-2.21f,4.42f,1.59f,4.42f));
            cut(root,COLD,arm,fabric(HIDE).addBox(x,4.23f,-2.21f,4.42f,3.61f,4.42f));
            cut(root,CLOTH,arm,fabric(SEAM).addBox(x,5.5f,-2.21f,4.42f,1.06f,4.42f));
        }
    }
    void select(Wayfarer w,CounterFolk.Member seller,boolean wet){
        if(!change(seller==null?null:seller.craft()))return;
        var row=kit[last.ordinal()];
        boolean near=w.activity()==Wayfarer.Activity.TALK||
                Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(w.position())<1600;
        for(int bone=0;bone<row.length;bone++){
            var part=row[bone];
            if(part==null)continue;
            part.visible=switch(bone){
                case HEAD -> !wet&&w.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
                case RLEG,LLEG -> w.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
                case RIGHT,LEFT -> near&&!wet&&w.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
                default -> !wet&&w.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            };
        }
    }
}
