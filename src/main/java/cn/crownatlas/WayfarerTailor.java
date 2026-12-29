package cn.crownatlas;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.PartDefinition;
import static cn.crownatlas.Wayfarer.Role.*;

/**
 * An accessory set belongs to an identity, never to the current entity ID.
 * Use two rigid groups on the existing bones so a portrait adds no renderer,
 * texture bind, packets or wearable entities. Clothing must yield to armour.
 */
final class WayfarerTailor {
    private static final int PEOPLE=28;
    private static final int HAIR=0, EDGE=1, WOOL=2, LEATHER=3, LINEN=4,
            BRASS=5, CLAY=6, LEAF=7, WOOD=8, STEEL=9;
    private final ModelPart[] heads=new ModelPart[PEOPLE], coats=new ModelPart[PEOPLE];

    private int last=-1;
    WayfarerTailor(ModelPart head,ModelPart body){
        for(int i=0;i<PEOPLE;i++){
            heads[i]=head.getChild("portrait"+i);
            coats[i]=body.getChild("tools"+i);
            heads[i].visible=coats[i].visible=false;
        }
    }
    void select(Wayfarer.Role job,int n,boolean bare,boolean shirt){
        int identity=switch(job){
            case COURIER -> n==4?23:n;
            case TRAVELLER -> n==2?24:-1;
            case HERB -> n==4?25:n==5?27:4+n;
            case FOREMAN -> 8+n;
            case NETTER -> n>=2?11+n:-1;
            case PORTER -> n==7?26:n>=2?16+n:-1;
            default -> -1;
        };
        if(last>=0&&identity!=last)heads[last].visible=coats[last].visible=false;
        last=identity;
        if(identity>=0){
            heads[identity].visible=bare;
            coats[identity].visible=shirt;
        }
    }
    // These are accents on the 128-unit UV chart, immediately to the right
    // of the eyelids. Each is 16 by 8 UV units and sampled at double density.
    private static CubeListBuilder piece(CubeListBuilder b,int dye){
        return b.texOffs(44+(dye%5)*16,(dye/5)*8);
    }
    private static void braid(CubeListBuilder b,int side,int length){
        float x=side<0?-4.52f:3.37f;
        for(int i=0;i<length;i++)
            piece(b,i==length-1?EDGE:HAIR).addBox(x+side*.16f*(i%2),-3.85f+i*1.26f,-2.31f,1.24f,1.49f,1.48f);
    }
    private static void whiteLock(CubeListBuilder b,float x){
        piece(b,LINEN).addBox(x,-6.31f,-4.24f,.73f,2.03f,.62f);
    }
    private static void sideBurns(CubeListBuilder b){
        for(float x:new float[]{-4.19f,3.21f})piece(b,HAIR).addBox(x,-5.08f,-4.06f,.98f,4.43f,1.6f);
    }
    private static void wrap(CubeListBuilder b){
        piece(b,WOOL).addBox(-4.19f,-6.42f,-4.29f,4.2f,1.12f,.65f)
                .addBox(-.01f,-6.42f,-4.29f,4.2f,1.12f,.65f)
                .addBox(-4.23f,-6.42f,-4,1,1.12f,5.9f)
                .addBox(3.23f,-6.42f,-4,1,1.12f,5.9f);
    }
    private static void cowl(CubeListBuilder b){
        piece(b,WOOL).addBox(-3.3f,-.45f,2,6.6f,1.34f,1.4f)
                .addBox(-3.56f,-.17f,-2.31f,1.23f,1.44f,4.62f)
                .addBox(2.31f,-.17f,-2.31f,1.23f,1.44f,4.62f);
        piece(b,EDGE).addBox(-2.41f,0,-2.54f,4.82f,1.23f,.75f);
    }
    private static void flask(CubeListBuilder b,float x,float y){
        piece(b,CLAY).addBox(x,y,-3.45f,1.6f,2.41f,1.76f);
        piece(b,LEATHER).addBox(x+.33f,y-.66f,-2.96f,.94f,.74f,.8f);
        piece(b,LINEN).addBox(x+.12f,y-.27f,-3.16f,1.34f,.59f,1.22f);
    }
    static void cut(PartDefinition head,PartDefinition body){
        var crate=CubeListBuilder.create().texOffs(64,16).addBox(-4,2.96f,-9.27f,8,6,7);
        for(float x:new float[]{-3.21f,2.56f}){
            piece(crate,LEATHER).addBox(x,2.85f,-9.41f,.65f,6.23f,.5f)
                    .addBox(x,2.85f,-9.36f,.65f,.4f,7.18f);
            piece(crate,BRASS).addBox(x+.13f,3.47f,-9.53f,.4f,.4f,.37f)
                    .addBox(x+.13f,7.96f,-9.53f,.4f,.4f,.37f);
        }
        body.addOrReplaceChild("parcel",crate,PartPose.ZERO);
        for(int i=0;i<PEOPLE;i++){
            var h=CubeListBuilder.create();
            var b=CubeListBuilder.create();
            switch(i){
                case 0 -> { // Henry. Short beard, dispatch case behind the shoulders.
                    sideBurns(h);
                    piece(h,HAIR).addBox(-2.67f,-.52f,-4.36f,5.34f,1.05f,1.56f);
                    piece(b,LEATHER).addBox(-3.93f,.03f,5.33f,7.85f,1.61f,1.54f);
                    for(float x:new float[]{-4.08f,3.41f})
                        piece(b,BRASS).addBox(x,-.09f,5.2f,.65f,1.86f,1.82f);
                }
                case 1 -> {
                    piece(h,HAIR).addBox(-4.72f,-6.1f,-3.64f,1.82f,1.84f,1.12f)
                            .addBox(-4.95f,-6.62f,-2.61f,1.19f,1.33f,1.42f);
                    piece(b,EDGE).addBox(-2.43f,5.75f,4.96f,4.86f,.78f,.84f);
                    piece(b,BRASS).addBox(-.68f,5.48f,5.42f,1.33f,1.24f,.42f);
                }
                case 2 -> {
                    sideBurns(h);
                    for(int j=0;j<2;j++){
                        piece(h,HAIR).addBox(j==0?-2.04f:.1f,-2.03f,-4.49f,1.94f,.62f,.71f);
                        piece(h,LINEN).addBox(j==0?-2.49f:1.64f,-1.68f,-4.56f,.85f,1,.75f);
                    }
                    piece(b,WOOL).addBox(-3.62f,8.57f,2.29f,7.24f,3.34f,1.1f);
                    piece(b,EDGE).addBox(-3.66f,11.59f,2.24f,7.32f,.52f,1.22f);
                }
                case 3 -> {
                    wrap(h);
                    for(int x=-4;x<4;x+=2)piece(h,HAIR).addBox(x,-8.52f+(x&2)*.18f,-4.31f,2.08f,1.77f,1.8f);
                    piece(b,WOOL).addBox(-2.3f,-.55f,3.93f,4.6f,1.8f,2.41f);
                    piece(b,LEATHER).addBox(-.49f,-.65f,3.77f,.98f,2,2.72f);
                }
                case 4 -> {
                    for(float x:new float[]{-3.51f,2.63f})
                        piece(h,HAIR).addBox(x,-5.51f,-4.48f,.93f,4.2f,1.3f);
                    piece(b,WOOD).addBox(2.78f,3.6f,3.41f,1.05f,5.36f,.9f);
                    for(int j=0;j<3;j++)
                        piece(b,LEAF).addBox(2.69f+j*.35f,.53f+j*.42f,2.61f+j*.68f,1.14f,4.1f,1.36f);
                    piece(b,LINEN).addBox(2.59f,4.05f,2.95f,1.77f,.74f,1.94f);
                }
                case 5 -> {
                    braid(h,-1,5);
                    cowl(b);
                    for(float x:new float[]{-2.64f,.19f}){
                        piece(b,EDGE).addBox(x,6.15f,-2.94f,2.44f,2.54f,.61f);
                        piece(b,LINEN).addBox(x,6.1f,-3.02f,2.44f,.46f,.67f);
                    }
                }
                case 6 -> {
                    sideBurns(h);
                    piece(h,HAIR).addBox(-3.34f,-.61f,-4.45f,6.68f,1.18f,1.63f)
                            .addBox(-2.02f,.54f,-4.28f,4.04f,.72f,1.39f);
                    cowl(b);
                    // Slatted medicine chest. No solid block intersects a pack.
                    for(int k=0;k<3;k++)
                        piece(b,WOOD).addBox(-3.92f,2.12f+k*2.28f,2.02f,7.84f,2.21f,4.7f);
                    for(float x:new float[]{-3.55f,2.61f})
                        piece(b,LEATHER).addBox(x,2,6.49f,.96f,6.95f,.38f);
                    piece(b,BRASS).addBox(-.73f,3.95f,6.66f,1.48f,1.4f,.39f);
                }
                case 7 -> {
                    piece(h,WOOL).addBox(-2.53f,-9.59f,.43f,5.06f,1.53f,4.36f)
                            .addBox(-1.6f,-10.34f,1.95f,3.2f,1.18f,2.62f);
                    flask(b,-3.64f,8.41f);
                    piece(b,LEATHER).addBox(-3.29f,4.15f,-2.54f,.81f,4.64f,.92f);
                }
                case 8 -> {
                    whiteLock(h,-3.52f);whiteLock(h,2.78f);
                    piece(b,LEATHER).addBox(-3.65f,8.12f,-3.16f,2.4f,1.48f,1.14f);
                    for(int j=0;j<2;j++){
                        piece(b,BRASS).addBox(-3.26f+j*1.18f,9.28f,-3.13f,.46f,2.51f-j*.67f,.51f)
                                .addBox(-3.3f+j*1.18f,11.16f-j*.67f,-3.22f,1,.47f,.61f);
                    }
                }
                case 9 -> {
                    braid(h,-1,3);braid(h,1,3);
                    for(int j=0;j<2;j++)piece(b,LINEN).addBox(-2.61f+j*1.42f,4.33f,-2.87f,.68f,4.26f,.81f);
                    piece(b,LEATHER).addBox(-2.98f,7.06f,-3.03f,2.93f,2.22f,.81f);
                }
                case 10 -> {
                    whiteLock(h,-2.12f);
                    piece(h,WOOL).addBox(-3.48f,-10.51f,-2.91f,6.96f,1.46f,5.82f);
                    piece(b,LEATHER).addBox(-.42f,.52f,-2.39f,.84f,2.41f,.71f);
                    piece(b,WOOD).addBox(-2.17f,2.69f,-3.18f,4.34f,4.93f,.87f);
                    for(int j=0;j<3;j++)piece(b,LINEN).addBox(-1.59f,3.58f+j,-3.35f,2.39f-j*.61f,.4f,.31f);
                }
                case 11 -> {
                    for(int j=0;j<3;j++)piece(h,HAIR).addBox(j*2.61f-4.03f,-5.46f,3.59f,2.85f,4-j%2,1.84f);
                    piece(h,WOOL).addBox(-1.34f,-6.6f,4.62f,2.61f,2.91f,1.57f);
                    piece(b,LINEN).addBox(-3.96f,-.39f,-2.42f,2.16f,.91f,5.26f)
                            .addBox(-3.95f,0,-2.8f,2.12f,5.97f,.8f);
                    piece(b,EDGE).addBox(-3.99f,5.21f,-2.97f,2.2f,.66f,1.08f);
                }
                case 12 -> {
                    wrap(h);
                    piece(h,HAIR).addBox(-2.24f,-4.91f,3.76f,4.48f,3.82f,2.81f);
                    piece(b,WOOD).addBox(-3.08f,7.64f,-2.95f,1.24f,3.08f,.85f);
                    piece(b,STEEL).addBox(-2.76f,10.2f,-2.83f,.67f,2.08f,.69f)
                            .addBox(-2.65f,11.9f,-2.82f,1.59f,.59f,.71f)
                            .addBox(-1.58f,11.14f,-2.79f,.57f,1.12f,.65f);
                }
                case 13,14,15,16,17 -> {
                    if(i==13)braid(h,1,4);
                    if(i==14||i==17)sideBurns(h);
                    if(i==15){braid(h,-1,3);braid(h,1,3);}
                    if(i==16)wrap(h);
                    // Net needle, a coil bound with coloured worsted.
                    piece(b,WOOD).addBox(-3.01f,4.75f,-2.99f,.7f,4.33f,.63f);
                    piece(b,LINEN).addBox(-3.19f,5.83f,-3.15f,1.01f,1.74f,.93f);
                    piece(b,EDGE).addBox(-3.21f,6.35f,-3.22f,1.08f,.49f,.99f);
                }
                case 18,19,20,21,22 -> {
                    if(i==20||i==22)sideBurns(h);
                    if(i==19)piece(h,HAIR).addBox(-4.32f,-6.52f,-3.89f,2.45f,1.84f,1.41f);
                    if(i==21)whiteLock(h,-3.2f);
                    if(i==22)wrap(h);
                    // Padded shoulder straps are attached to the torso.
                    for(float x:new float[]{-4.05f,2.27f}){
                        piece(b,LEATHER).addBox(x,-.37f,-2.54f,1.78f,3.37f,5.11f);
                        piece(b,EDGE).addBox(x-.11f,1.53f,-2.71f,1.98f,.76f,.82f);
                    }
                }
                case 23 -> { // Otto, cropped dark hair, sealed dispatch tube.
                    piece(h,HAIR).addBox(-4.23f,-5.2f,-3.85f,1.17f,2.07f,1.71f);
                    piece(b,LEATHER).addBox(-4.08f,1.36f,2.47f,1.27f,7.61f,1.35f);
                    piece(b,BRASS).addBox(-4.17f,1.16f,2.38f,1.44f,.86f,1.51f);
                    piece(b,EDGE).addBox(-4.22f,3.53f,2.28f,1.53f,.61f,1.71f);
                    piece(b,LINEN).addBox(.85f,3.91f,-2.61f,2.22f,2.96f,.71f);
                    piece(b,EDGE).addBox(1.43f,5.27f,-2.89f,1.04f,.85f,.51f);
                }
                case 24 -> { // Frieda, long single braid and a rolled cloth sample.
                    wrap(h);braid(h,-1,5);
                    piece(h,HAIR).addBox(-2.25f,-4.13f,3.85f,4.47f,3.31f,1.74f);
                    cowl(b);
                    piece(b,LINEN).addBox(-3.31f,3.65f,-2.92f,1.63f,4.89f,.87f);
                    for(float y:new float[]{4.29f,7.13f})
                        piece(b,EDGE).addBox(-3.39f,y,-3.05f,1.8f,.62f,1.09f);
                }
                case 25 -> { // Philip, red beard, tied bunches in a side pocket.
                    sideBurns(h);
                    piece(h,HAIR).addBox(-2.73f,-.63f,-4.33f,5.46f,1.33f,1.61f)
                            .addBox(-1.65f,.51f,-4.05f,3.3f,.74f,.97f);
                    flask(b,-3.71f,7.73f);
                    for(int k=0;k<3;k++)piece(b,LEAF).addBox(2.31f+k*.47f,1.54f-k%2,
                            2.53f+k*.61f,.89f,4.21f,.72f);
                    piece(b,LINEN).addBox(2.39f,3.42f,2.49f,1.83f,.59f,2.12f);
                    piece(b,LEATHER).addBox(2.69f,4.17f,2.15f,1.66f,4.09f,2.92f);
                }
                case 26 -> { // Jacob, greying temple and a padded carrying yoke.
                    whiteLock(h,2.73f);
                    for(float x:new float[]{-4.11f,2.09f}){
                        piece(b,LEATHER).addBox(x,-.39f,-2.47f,2.02f,2.67f,5.22f);
                        piece(b,EDGE).addBox(x-.04f,.89f,-2.63f,2.11f,.72f,.54f);
                    }
                    piece(b,WOOD).addBox(-3.85f,.33f,2.16f,7.7f,1.25f,.89f);
                    for(float x:new float[]{-3.55f,2.43f})
                        piece(b,LEATHER).addBox(x,1.23f,2.14f,1.12f,6.47f,.73f);
                }
                case 27 -> { // Hannah, light kerchief over a low bun, herb scissors.
                    wrap(h);
                    piece(h,WOOL).addBox(-3.42f,-8.31f,-2.91f,6.84f,.72f,6.91f)
                            .addBox(-3.76f,-6.63f,3.42f,7.52f,3.79f,1.19f);
                    piece(h,HAIR).addBox(-1.59f,-3.98f,4.24f,3.18f,2.64f,2.27f);
                    piece(b,LEATHER).addBox(-3.16f,5.56f,-2.96f,2.59f,2.62f,.86f);
                    for(float x:new float[]{-2.85f,-1.76f}){
                        piece(b,STEEL).addBox(x,3.95f,-2.94f,.42f,2.16f,.56f);
                        piece(b,BRASS).addBox(x-.21f,3.31f,-3.09f,.82f,.86f,.77f);
                    }
                }
            }
            head.addOrReplaceChild("portrait"+i,h,PartPose.ZERO);
            body.addOrReplaceChild("tools"+i,b,PartPose.ZERO);
        }
    }
}
