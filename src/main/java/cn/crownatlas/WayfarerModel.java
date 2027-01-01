package cn.crownatlas;

import java.util.Set;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import static cn.crownatlas.Wayfarer.Role.*;

/** Fit clothing to the moving bones, including passengers. The renderer shares
 * this rig across actors; every expression and optional layer is set per pose. */
final class WayfarerModel extends HumanoidModel<Wayfarer> {
    private final CounterHands hands=new CounterHands();
    private final WayfarerTailor tailor;
    private final RainWrap weather;
    final ModelPart staff;
    float poleStep,poleLift;
    private final PierWatchGear rounds;
    private final CounterWear sellers;
    final CounterTools trades;
    private final java.util.List<ModelPart> dressed;
    @Override protected Iterable<ModelPart> bodyParts(){return dressed==null?super.bodyParts():dressed;}
    private final RedWorkGear guild;
    private final SouthWalkGear south;
    private final ChandlerGear chandler;
    private final SailmakerGear sailor;
    private final SaltWorkGear salt;
    float parcelLift(){return parcel.y;}
    private final ModelPart parcel,lids,voice,locks,cap,hood,helmet,scarf,roll,pack,
            apron,belt,cord,rightShoulder,leftShoulder,bonnet,mantle,
            rightCuff,leftCuff,rightBoot,leftBoot;
    WayfarerModel(ModelPart root){
        super(root);
        tailor=new WayfarerTailor(head,body);
        weather=new RainWrap(root);
        staff=root.getChild("walkingStick");
        rounds=new PierWatchGear(root);
        sellers=new CounterWear(root);
        trades=new CounterTools(root);
        var bones=new java.util.ArrayList<ModelPart>();
        super.bodyParts().forEach(bones::add);
        bones.add(trades.blank);
        dressed=java.util.List.copyOf(bones);
        guild=new RedWorkGear(root);
        south=new SouthWalkGear(root);
        chandler=new ChandlerGear(root);
        sailor=new SailmakerGear(root);
        salt=new SaltWorkGear(root);
        parcel=body.getChild("parcel");
        lids=head.getChild("lids");voice=head.getChild("voice");
        locks=head.getChild("locks");cap=head.getChild("cap");hood=head.getChild("hood");
        helmet=head.getChild("helmet");scarf=head.getChild("kerchief");
        bonnet=head.getChild("bonnet");mantle=body.getChild("mantle");
        roll=body.getChild("roll");pack=body.getChild("satchel");cord=body.getChild("hemp");
        apron=body.getChild("apron");belt=body.getChild("belt");
        rightShoulder=rightArm.getChild("plate");leftShoulder=leftArm.getChild("plate");
        rightCuff=rightArm.getChild("cuff");leftCuff=leftArm.getChild("cuff");
        rightBoot=rightLeg.getChild("boot");leftBoot=leftLeg.getChild("boot");
    }
    private static CubeListBuilder chart(int u,int v){
        return CubeListBuilder.create().texOffs(u,v);
    }
    private static void fit(PartDefinition bone,String key,CubeListBuilder shape){
        bone.addOrReplaceChild(key,shape,PartPose.ZERO);
    }
    static LayerDefinition definition(){
        var mesh=HumanoidModel.createMesh(CubeDeformation.NONE,0);
        var root=mesh.getRoot();
        var head=root.getChild("head");
        var body=root.getChild("body");
        // The master UV grid uses 128 units, with two actual texels per unit.
        var front=Set.of(Direction.NORTH);
        fit(head,"lids",chart(32,0).addBox(-4,-4.5f,-4.024f,8,2,0,front));
        fit(head,"voice",chart(32,3).addBox(-1,-2,-4.027f,2,1,0,front));
        fit(head,"locks",chart(84,32).addBox(-4,-8,-4,8,2,8,new CubeDeformation(.17f))
                .addBox(-4.19f,-6,-3.95f,1,2,3).addBox(3.19f,-6,-3.95f,1,1,3));
        fit(head,"kerchief",chart(0,32).addBox(-4,-8,-4,8,2,8,new CubeDeformation(.31f))
                .texOffs(42,72).addBox(-4,-6.62f,-4,8,1,8,new CubeDeformation(.38f))
                .addBox(-4.28f,-6.3f,3,2,2,2).addBox(-4.13f,-5,3.9f,1,5,1));
        fit(head,"cap",chart(0,32).addBox(-4,-9,-4,8,3,8,new CubeDeformation(.26f))
                .texOffs(42,72).addBox(-4,-7,-4,8,1,8,new CubeDeformation(.44f))
                .texOffs(40,32).addBox(-4.35f,-6.44f,-5.45f,8.7f,.65f,2));
        // The master's broad folded wool bonnet and pin sit above the brow.
        fit(head,"bonnet",chart(0,32).addBox(-4.5f,-9.18f,-4.25f,9,3,9)
                .addBox(-5.12f,-8.17f,-4.92f,10,1.57f,10)
                .addBox(-4.18f,-9.66f,-3.87f,8,1,8)
                .texOffs(42,72).addBox(-4.58f,-6.74f,-4.61f,9,.76f,9)
                .texOffs(86,72).addBox(2.17f,-8.32f,-5.24f,1.38f,1.37f,1));
        fit(head,"hood",chart(0,32).addBox(-4,-8,-4,8,2,8,new CubeDeformation(.6f))
                .addBox(-4.54f,-6,-4.51f,1,6,9).addBox(3.54f,-6,-4.51f,1,6,9)
                .addBox(-4,-6,3.83f,8,6,1).addBox(-3,-8,4.35f,6,4,2)
                .texOffs(42,72).addBox(-4.5f,-6.16f,-4.64f,9,.7f,1));
        fit(head,"helmet",chart(0,72).addBox(-4,-9,-4,8,3,8,new CubeDeformation(.29f))
                .texOffs(0,92).addBox(-4.87f,-6.65f,-5,9.74f,1,10)
                .addBox(-4.27f,-6,-2.42f,1,5,6).addBox(3.27f,-6,-2.42f,1,5,6)
                .texOffs(86,72).addBox(-.56f,-9.51f,-4.45f,1,3,9));
        fit(body,"apron",chart(0,112).addBox(-3,2.45f,-2.45f,6,10,1));
        fit(body,"mantle",chart(0,52).addBox(-4.34f,.58f,2,8.68f,8,1.21f)
                .texOffs(42,72).addBox(-4.38f,8.46f,2.18f,8.76f,.69f,1.17f)
                .texOffs(44,52).addBox(-4.37f,-.18f,1.31f,8.74f,2.81f,2.41f)
                .addBox(-4.16f,.09f,-2.56f,2,3,1).addBox(2.16f,.09f,-2.56f,2,3,1)
                .texOffs(86,72).addBox(-3.69f,2.43f,-2.98f,1.4f,1.4f,1));
        fit(body,"belt",chart(16,112).addBox(-4,8,-2,8,2,4,new CubeDeformation(.28f))
                .texOffs(86,52).addBox(2.19f,8.45f,-3,2,3,2)
                .texOffs(86,72).addBox(2.45f,9,-3.16f,1,.7f,1));
        fit(body,"satchel",chart(40,112).addBox(-3,1,2,6,9,4)
                .texOffs(40,32).addBox(-3.3f,1.65f,5.2f,6.6f,2,1));
        fit(body,"roll",chart(44,52).addBox(-4,-.81f,3.42f,8,3,3)
                .texOffs(44,32).addBox(-2.6f,-.81f,3.42f,1,3,3,new CubeDeformation(.16f))
                .addBox(1.6f,-.81f,3.42f,1,3,3,new CubeDeformation(.16f)));
        fit(body,"hemp",chart(86,92).addBox(-3,2,2,1.36f,5,1.37f)
                .addBox(1,2,2,1.36f,5,1.37f).addBox(-2.26f,1,2,4,1.21f,1.26f)
                .addBox(-2.26f,6.85f,2,4,1.21f,1.26f).addBox(1.92f,5.31f,2.98f,.57f,4,.61f)
                .texOffs(44,32).addBox(-1,.83f,2,1.5f,2,1.5f,new CubeDeformation(.18f))
                .addBox(.81f,4,2,1.8f,.84f,1.53f));
        for(boolean left:new boolean[]{false,true}){
            var arm=root.getChild(left?"left_arm":"right_arm");
            var leg=root.getChild(left?"left_leg":"right_leg");
            int x=left?-1:-3;
            fit(arm,"plate",chart(64,112).addBox(x,-2,-2,4,3,4,new CubeDeformation(.5f))
                    .texOffs(0,92).addBox(x,1.25f,-2,4,1,4,new CubeDeformation(.32f)));
            fit(arm,"cuff",chart(84,112).addBox(x,5,-2,4,2,4,new CubeDeformation(.19f)));
            fit(leg,"boot",chart(104,112).addBox(-2,8,-2,4,4,4,new CubeDeformation(.13f))
                    .texOffs(40,32).addBox(-2,10.49f,-2.7f,4,1.6f,2));
        }
        WayfarerTailor.cut(head,body);
        RainWrap.define(root);
        NorthStaff.define(root);
        RedWorkGear.define(root);
        SouthWalkGear.define(root);
        ChandlerGear.define(root);
        SailmakerGear.define(root);
        SaltWorkGear.define(root);
        PierWatchGear.define(root);
        CounterWear.define(root);
        CounterTools.define(root);
        return LayerDefinition.create(mesh,128,128);
    }
    private void dress(Wayfarer.Role job,int n,boolean bare,boolean shirt,boolean boots){
        tailor.select(job,n,bare,shirt);
        boolean courier=job==COURIER,herb=job==HERB,foreman=job==FOREMAN;
        cap.zRot=courier&&n==1?-.12f:0;
        cap.xRot=courier&&n==0?.057f:0;
        bonnet.xScale=bonnet.zScale=foreman&&n==1?.94f:1;
        pack.xScale=courier&&n==3?.79f:courier&&n==1?.85f:1;
        pack.yScale=courier&&n==1?.76f:courier&&n==3?1.12f:1;
        pack.zScale=courier&&n==1?.89f:1;
        apron.yScale=foreman&&n==4?.76f:1;
        hat.visible=false;
        cap.visible=bare&&(job==PORTER&&n!=6||job==PILOT||courier&&n!=3);
        bonnet.visible=bare&&(job==MATE||foreman&&n<3);
        mantle.visible=shirt&&(job==MATE||job==COURIER);
        hood.visible=bare&&(job==TRAVELLER&&n!=2||herb&&(n==0||n==3));
        helmet.visible=bare&&job==WATCH;
        scarf.visible=bare&&(job==NETTER&&n!=5||job==HAND||job==RAIDER||foreman&&n==3);
        locks.visible=bare&&!hood.visible&&!(herb&&n==2);
        pack.visible=shirt&&(job==TRAVELLER||job==PORTER&&n<2||job==COURIER||herb&&n!=2&&n!=5);
        roll.visible=shirt&&job==TRAVELLER;
        cord.visible=shirt&&(job==HAND||job==NETTER);
        apron.visible=shirt&&(job==NETTER||job==FOREMAN||job==HERB);
        belt.visible=shirt;
        rightShoulder.visible=shirt&&(job==WATCH||job==RAIDER);
        leftShoulder.visible=shirt&&job==WATCH;
        leftBoot.visible=rightBoot.visible=boots;
        leftCuff.visible=rightCuff.visible=shirt;
    }
    // World displacement includes the vessel moving under the crew. Only
    // walking and fighting on deck should inherit a stride from that motion.
    private static boolean atStation(Wayfarer.Role job,Wayfarer.Activity action){
        if(action==Wayfarer.Activity.TALK||action==Wayfarer.Activity.HELM)return true;
        if(action==Wayfarer.Activity.WALK||action==Wayfarer.Activity.FIGHT)return false;
        return job==MATE||job==HAND||job==PILOT||job==WATCH||job==RAIDER;
    }
    @Override public void setupAnim(Wayfarer npc,float stride,float speed,float age,float yaw,float pitch){
        pose(npc,stride,speed,age,yaw,pitch);
        guild.move(this,npc,age);
        south.move(this,npc,age);
        chandler.move(this,npc,age);
        sailor.move(this,npc,age);
        salt.move(this,npc,age);
        poleStep=poleLift=0;
        NorthLoad.move(this,npc,stride,speed,age);
        if(PackRoad.GUIDE.equals(npc.identity())||BridgeParty.is(npc.identity())&&npc.hauling()){
            boolean checking=npc.activity()==Wayfarer.Activity.WORK;
            rightArm.setRotation(checking?-.96f+.12f*Mth.sin(age*.17f):-.42f+.045f*Mth.sin(stride*.66f),-.08f,.12f);
            if(checking)leftArm.setRotation(-.71f+.15f*Mth.cos(age*.17f),.28f,-.12f);
            if(npc.activity()==Wayfarer.Activity.TALK){
                // Point once with the free hand. The other one keeps the line.
                float beat=Mth.clamp((npc.actingFor(age)-12)/24,0,1);
                float point=Mth.sin(beat*Mth.PI);
                leftArm.setRotation(-.16f-.97f*point,.21f*point,-.10f-.27f*point);
            }
        }
        if(npc.activity()==Wayfarer.Activity.IDLE&&!npc.getMainHandItem().isEmpty()&&CounterErrand.prop(npc.identity())&&
                (npc.getMainHandItem().is(net.minecraft.world.item.Items.ARROW)||npc.getMainHandItem().is(net.minecraft.world.item.Items.STICK))){
            // Offer the sample towards the other person's palm. At rest
            // there is no hammer, arrow-trimming stroke or walking swing.
            float extend=Mth.clamp(npc.actingFor(age)/14,0,1);
            rightArm.setRotation(Mth.lerp(extend,rightArm.xRot,-1.31f),-.41f,.03f);
            leftArm.setRotation(-.51f,.23f,-.04f);
            head.xRot=.30f;
        }
        if(RoadLanternLayer.carried(npc))RoadLanternLayer.pose(this,npc,stride,speed,age);
        else if(npc.greeting()!=0&&attackTime<=0)acknowledge(npc,age);
        if(npc.activity()==Wayfarer.Activity.WORK&&Companion.ID.equals(npc.identity())){
            float point=Mth.clamp((npc.actingFor(age)-3)/9,0,1);
            rightArm.setRotation(Mth.lerp(point,-.18f,-1.5f+head.xRot),-.13f*point,.12f*point);
            leftArm.setRotation(-.11f,0,-.06f);
        }
        if(npc.onWindship()&&attackTime<=0&&!npc.isSwimming()&&npc.isAlive())cover(npc,age);
    }
    private void cover(Wayfarer npc,float age){
        float lift=npc.brace(age);
        if(lift<=0)return;
        float breath=Mth.sin(age*.13f)*.04f;
        if(npc.activity()==Wayfarer.Activity.GUARD){
            if(npc.role()==WATCH){
                // Hold the practice blade close. The open palm behind it
                // keeps passengers back; there is no wind-up or strike.
                rightArm.xRot-=lift*(.68f+breath);
                rightArm.yRot-=lift*.32f;
                leftArm.xRot-=lift*(.94f-breath);
                leftArm.yRot+=lift*.45f;
                leftArm.zRot-=lift*.18f;
                body.yRot+=lift*.12f;
            }else if(npc.role()==MATE&&npc.getMainHandItem().isEmpty()){
                leftArm.xRot-=lift*(.53f+breath);
                leftArm.yRot-=lift*.35f;
                head.xRot+=lift*.08f;
            }
        }else if(npc.activity()==Wayfarer.Activity.SHELTER){
            if(npc.role()==HAND){
                // Shield the eyes with one sleeve and hold the other in.
                rightArm.xRot-=lift*(1.32f+breath);
                rightArm.yRot+=lift*.12f;
                leftArm.xRot-=lift*.17f;
                head.xRot+=lift*.18f;
                head.zRot-=lift*.12f;
            }else if(ShipGuest.is(npc.identity())){
                // Both passengers retain their grip on their own baggage.
                body.yRot+=lift*.15f;
                head.zRot+=lift*.18f;
                head.xRot+=lift*(.16f+breath);
                if(GuestRoute.SAILMAKER.knows(npc.identity())){
                    rightArm.xRot-=lift*1.14f;
                    rightArm.yRot-=lift*.22f;
                }
            }
        }
    }
    private void acknowledge(Wayfarer npc,float age){
        byte code=npc.greeting();
        boolean nod=RoadSalute.nod(code);
        if(!PassingThanks.eligible(npc,nod))return;
        float elapsed=npc.greetedFor(age);
        float lift=RoadSalute.motion(code,elapsed);
        if(nod){
            // Walter keeps his grip and stride; only his eyes and head turn.
            head.yRot+=(code==RoadSalute.LEFT?-.54f:.54f)*lift;
            head.xRot+=.30f*RoadSalute.motion(code,(elapsed-2.5f)*1.33f);
        }else{
            // Lift only the free arm. On a wet crossing the fingers reach
            // the left edge of the cowl and the wearer bows under the brim.
            boolean hood=code==RoadSalute.HOOD&&RainWrap.wearing(npc)&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            float wave=hood?0:Mth.sin((elapsed-8)*.38f);
            float reach=hood?-2.46f:-2.02f+.07f*wave;
            leftArm.xRot=Mth.lerp(lift,leftArm.xRot,reach);
            leftArm.yRot=Mth.lerp(lift,leftArm.yRot,hood?.042f:-.28f-.11f*wave);
            leftArm.zRot=Mth.lerp(lift,leftArm.zRot,hood?.015f:-.225f);
            head.xRot+=(hood?.20f:.07f)*lift;
            head.zRot+=.065f*lift;
        }
        hat.copyFrom(head);
    }
    private void practice(Wayfarer.Activity action,float breath){
        // The wooden sword keeps the same lead foot, including after a
        // deflection. An opening is the only pose with the point lowered.
        if(action!=Wayfarer.Activity.FIGHT&&action!=Wayfarer.Activity.WALK){
            rightLeg.xRot=-.21f;
            leftLeg.xRot=.19f;
            rightLeg.yRot=-.14f;
            leftLeg.yRot=.25f;
        }
        if(attackTime>0){
            float cut=Mth.sin(Mth.HALF_PI*attackTime);
            body.yRot=.27f-.73f*cut;
            rightArm.setRotation(-2.55f+1.81f*cut,.4f-1.28f*cut,.37f-.43f*cut);
            leftArm.setRotation(-1.22f+.49f*cut,.42f,-.33f);
            rightLeg.xRot-=.16f*cut;
            return;
        }
        switch(action){
            case WINDUP -> {
                body.yRot=.30f;
                rightArm.setRotation(-2.55f+breath*.035f,.40f,.37f);
                leftArm.setRotation(-1.22f,.42f,-.33f);
                leftLeg.xRot+=.12f;
            }
            case OPENING -> {
                head.xRot+=.17f;
                rightArm.setRotation(-.22f,-.63f,.63f);
                leftArm.setRotation(-.58f,.32f,-.42f);
                body.yRot=-.27f;
            }
            default -> {
                body.yRot=.13f;
                rightArm.setRotation(-1.08f+.07f*breath,-.55f,.17f);
                leftArm.setRotation(-.92f+.05f*breath,.35f,-.13f);
            }
        }
    }
    private void bow(Wayfarer npc,float age,float breath){
        var arms=WingBowman.arms(npc.activity(),npc.actingFor(age));
        float lift=arms.raised(),pull=arms.pulled(),snap=arms.release(),pace=arms.stride();
        // Right arm carries the actual bow. Draw the other hand towards
        // the cheek, then let it fall away before lowering the bow arm.
        body.yRot=-.08f-.23f*lift+.10f*snap;
        head.zRot=.035f*pull;
        rightArm.setRotation(-.46f-1.18f*lift+.09f*snap+.03f*breath*(1-lift),
                -.22f+.12f*lift,.16f-.13f*lift);
        leftArm.setRotation(-.27f-1.23f*lift-.22f*pull+.26f*snap,
                .13f+.44f*lift+.45f*pull-.36f*snap,-.09f-.11f*lift-.29f*snap);
        rightLeg.xRot=.06f+.09f*lift+.32f*pace;
        leftLeg.xRot=-rightLeg.xRot;
        hat.copyFrom(head);
    }
    private void pose(Wayfarer npc,float stride,float speed,float age,float yaw,float pitch){
        // Reset manual offsets on the shared humanoid rig before vanilla
        // applies walking, riding, injury, swimming and attack transforms.
        var job=npc.role();
        var action=npc.activity();
        int key=npc.identity().hashCode();
        boolean raid=BlacktideLayer.company(npc)!=0;
        boolean casting=job==RAIDER&&(npc.identity().startsWith("deck/escort/")||raid&&!npc.onWindship());
        boolean spar=job==RAIDER&&!casting&&(raid||npc.identity().endsWith("/4")&&npc.identity().startsWith("deck/"));
        boolean glass=(job==WATCH||job==MATE)&&npc.getMainHandItem().is(net.minecraft.world.item.Items.SPYGLASS);
        head.zRot=0;
        body.yRot=body.zRot=0;
        crouching=npc.isCrouching();
        rightArmPose=npc.getMainHandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
        leftArmPose=npc.getOffhandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
        boolean ridingDeck=ShipGuest.is(npc.identity())&&action!=Wayfarer.Activity.WALK;
        if((casting||ridingDeck||atStation(job,action))&&!npc.isSwimming()){
            speed=0;
            stride=0;
        }else if(spar&&action==Wayfarer.Activity.FIGHT){
            // Footwork follows local motion, not the hull's cruising speed.
            speed=.39f;
            stride=(age+(key&31))*.40f;
        }else if(action==Wayfarer.Activity.WALK&&npc.identity().startsWith("deck/")){
            // The deck scheduler advances 1/16 of a metre per local step.
            // World drift at full sail must not turn the walk into a sprint.
            speed=.36f;
            stride=(age+(key&31))*.27f;
        }
        super.setupAnim(npc,stride,speed,age,yaw,pitch);
        dress(job,npc.variant(),npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),
                npc.getItemBySlot(EquipmentSlot.FEET).isEmpty());
        if(BridgeParty.is(npc.identity())){
            boolean bare=npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            boolean shirt=npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            tailor.select(COURIER,2,bare,false);
            bonnet.visible=bare;
            scarf.visible=cord.visible=false;
            mantle.visible=roll.visible=shirt;
        }else if(npc.identity().startsWith("coach/")){
            pack.visible=false;mantle.visible=false;
            cord.visible=npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        }else if(npc.identity().startsWith("roads/")){
            pack.visible=false;
            bonnet.visible=npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();cap.visible=false;
        }
        if(raid){
            tailor.select(job,npc.variant(),false,false);
            scarf.visible=locks.visible=rightShoulder.visible=belt.visible=false;
        }
        float t=age+(key&127),breath=Mth.sin(t*.083f);
        var city=MarketLife.job(npc.identity());
        var passer=FootTraffic.job(npc.identity());
        boolean guest=ShipGuest.is(npc.identity());
        var coast=SaltStreet.job(npc.identity());
        var stall=CounterFolk.member(npc.identity());
        if(city!=null||passer!=null||guest||coast!=null||stall!=null){
            tailor.select(job,npc.variant(),false,false);
            cap.visible=bonnet.visible=mantle.visible=hood.visible=helmet.visible=scarf.visible=false;
            locks.visible=pack.visible=roll.visible=cord.visible=apron.visible=false;
            belt.visible&=city==MarketLife.Job.PORTER||city==MarketLife.Job.FLETCHER||city==MarketLife.Job.SCRIBE;
            leftCuff.visible=rightCuff.visible=false;
        }
        int lamp=PierWatch.port(npc.identity());
        if(lamp!=0){
            tailor.select(job,npc.variant(),false,false);
            pack.visible=roll.visible=hood.visible=false;
        }
        if(NorthWay.POST.equals(npc.identity())||NorthWay.PACK.equals(npc.identity())){
            tailor.select(job,npc.variant(),false,false);
            boolean courier=job==COURIER;
            cap.visible=false;
            hood.visible=courier&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            locks.visible=!courier&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            mantle.visible=npc.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
            if(courier){
                pack.xScale=.90f;pack.zScale=.96f;pack.yScale=.86f;
            }
        }
        // dress() resets the shared parts on every draw. The hunter needs
        // a plain rain cape, while the companion's cover fits over his bag.
        if(GreyHunter.ID.equals(npc.identity()))pack.visible=roll.visible=false;
        boolean rainCap=weather.set(npc,pack.visible,t,speed);
        if(Companion.ID.equals(npc.identity())){
            hood.visible=false;
            locks.visible=!rainCap&&npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        }
        if(lamp!=0){
            boolean bare=npc.getItemBySlot(EquipmentSlot.HEAD).isEmpty()&&!rainCap;
            bonnet.visible=bare&&(lamp==4||lamp==6);
            scarf.visible=bare&&lamp==5;
            locks.visible=bare&&lamp==7;
        }
        rounds.select(npc,lamp,rainCap);
        sellers.select(npc,stall,rainCap);
        trades.hide();
        guild.select(npc,city,rainCap);
        south.select(npc,passer,rainCap);
        chandler.select(npc,guest&&GuestRoute.CHANDLER.knows(npc.identity()),rainCap);
        sailor.select(npc,guest&&GuestRoute.SAILMAKER.knows(npc.identity()),rainCap);
        salt.select(npc,coast,rainCap);
        if(rainCap){
            cap.visible=hood.visible=scarf.visible=bonnet.visible=false;
            mantle.visible=roll.visible=false;
        }
        lids.visible=npc.isSleeping()||npc.isDeadOrDying()||Math.floorMod(npc.tickCount+(key&255),69+((key>>>8)&31))<3;
        voice.visible=false;
        if(npc.isSleeping()){
            // LivingEntityRenderer owns bed orientation. Reset shared props
            // even when the previous draw was a loaded courier in the rain.
            pack.visible=roll.visible=parcel.visible=false;
            head.setRotation(.03f,.09f,.04f);
            head.y=.24f*breath;
            body.setRotation(0,0,0);
            leftArm.setRotation(-.17f,.14f,-.08f);
            rightArm.setRotation(-.28f,-.22f,.08f);
            leftLeg.setRotation(-.025f,.05f,0);
            rightLeg.setRotation(.025f,-.05f,0);
            hat.copyFrom(head);
            return;
        }
        parcel.visible=(job==PORTER||job==FOREMAN)&&npc.hauling()&&!npc.isDeadOrDying()&&!npc.isSwimming();
        if(parcel.visible){
            // Reuse the foreman's grasp but suppress the public wooden
            // crate when the parcel layer is drawing the actual goods.
            parcel.visible=npc.shoreBundle()==0;
            float lift=action==Wayfarer.Activity.WORK?Mth.sin(t*.16f)*.38f:Mth.sin(stride*1.33f)*speed*.14f;
            if(npc.shoreBundle()!=0&&action==Wayfarer.Activity.WORK){
                // Draw the parcel up into the crooks of his elbows, then
                // lower it towards the worktop during the last half-second.
                float elapsed=npc.actingFor(age);
                float reach=Mth.clamp((19-elapsed)/10f,0,1)+Mth.clamp((elapsed-26)/11f,0,1);
                lift=.96f*reach+.08f*breath;
                head.xRot+=.21f*reach;
            }
            parcel.y=lift;
            // The foreman's tally board projects to -3.35. Keep the rear
            // strap clear of it and hold the cuffs outside the box.
            boolean tally=job==FOREMAN;
            parcel.z=tally?-1.38f:0;
            float elbow=(tally?-1.01f:-.95f)+.09f*lift;
            float grip=tally?.035f:-.064f,spread=tally?.055f:.036f;
            rightArm.setRotation(elbow,grip,spread);
            leftArm.setRotation(elbow,-grip,-spread);
            head.xRot+=.065f;
            if(action==Wayfarer.Activity.TALK)voice.visible=Mth.sin(t*.33f)>.12f;
            return;
        }
        if(npc.isDeadOrDying()||npc.isSwimming())return;
        if(WingBowman.is(npc.identity())){
            bow(npc,age,breath);
            return;
        }
        if((passer!=null||coast!=null)&&(action==Wayfarer.Activity.WORK||action==Wayfarer.Activity.WALK))return;
        if(casting){
            if(raid&&BlacktideLayer.move(this,npc,age,breath))return;
            CutterPose.apply(this,action,npc.actingFor(age),breath);
            return;
        }
        if(spar){
            practice(action,breath);
            return;
        }
        if(attackTime>0)return;
        float still=Mth.clamp(1-speed*2.3f,0,1);
        head.zRot=breath*.018f*still;
        if(action!=Wayfarer.Activity.FIGHT&&still<.12f)return;
        // His gaze is authoritative on the road, even while inspecting
        // the line. A missing mule should leave both arms at rest.
        if(action==Wayfarer.Activity.WORK&&BridgeParty.is(npc.identity()))return;
        if(job==TRAVELLER&&hands.move(this,lids,npc,age,still))return;
        switch(action){
            case WORK -> {
                float tug=Mth.sin(t*.23f),pull=Mth.cos(t*.23f);
                head.xRot+=.23f+.06f*pull;
                if(glass){
                    // Briefly lower the glass and point out a bearing to a helper.
                    rightArm.setRotation(-.76f,-.26f,.08f);
                    leftArm.setRotation(-1.48f+.08f*pull,.05f,-.08f);
                }else if(job==MATE&&npc.getMainHandItem().is(net.minecraft.world.item.Items.LEAD)){
                    // Take in the line hand over hand once the hook is away.
                    float haul=Mth.sin(npc.actingFor(age)*.32f);
                    body.xRot=.11f+.08f*haul;
                    rightArm.setRotation(-1.20f-.36f*haul,-.34f,.12f);
                    leftArm.setRotation(-1.20f+.36f*haul,.34f,-.12f);
                }else if(job==NETTER||job==HAND||job==WATCH){
                    if(job==WATCH){tug=-tug;pull=-pull;}
                    rightArm.setRotation(-1.03f-.27f*tug,-.39f+.12f*pull,.13f);
                    leftArm.setRotation(-1.14f+.18f*tug,.33f+.14f*pull,-.1f);
                }else if(job==PILOT||job==MATE||job==FOREMAN||job==COURIER){
                    rightArm.setRotation(-1.24f-.072f*tug,-.31f,.08f);
                    leftArm.setRotation(-.78f+.11f*tug,.37f,-.09f);
                }else if(job==HERB){
                    // Hold the stems steady and gently pick through the
                    // leaves with the free hand, then lift them for a look.
                    float inspect=.5f+.5f*Mth.sin(t*.094f);
                    rightArm.setRotation(-1.09f-.23f*inspect,-.24f,.045f);
                    leftArm.setRotation(-1.03f-.16f*inspect+.09f*pull,.42f+.11f*tug,-.09f);
                    head.xRot+=.12f-.11f*inspect;
                    head.yRot-=.13f;
                }else{
                    rightArm.xRot=-1.09f-.55f*tug;leftArm.xRot=-.71f-.1f*pull;
                    leftArm.yRot=.3f;
                }
            }
            case HELM -> {
                float turn=Mth.sin(t*.091f);
                rightArm.setRotation(-1.34f-.17f*turn,.32f+.05f*turn,.05f);
                leftArm.setRotation(-1.34f+.17f*turn,-.32f+.05f*turn,-.05f);
                head.yRot+=.12f*breath;
            }
            case TALK -> {
                float beat=Mth.sin(t*.24f);
                head.xRot+=beat*.045f;
                head.zRot+=.04f*breath;
                voice.visible=beat>-.42f&&Mth.sin(t*.85f)>.12f;
                if(npc.getMainHandItem().isEmpty()){
                    float point=Math.max(0,breath);
                    rightArm.setRotation(-.28f-point*.69f,-.24f,.12f+point*.19f);
                }
            }
            case REST -> {head.xRot+=.21f;head.zRot+=.09f;rightArm.xRot=-.24f;}
            case GUARD -> {
                head.yRot+=.17f*breath;
                if(job==HAND&&npc.getVehicle() instanceof EscortBoat boat&&boat.lighter()){
                    float t0=npc.actingFor(age)-3;
                    float lift=RoadSalute.motion(RoadSalute.WAVE,t0);
                    boolean lit=npc.getMainHandItem().is(net.minecraft.world.item.Items.LANTERN);
                    rightArm.setRotation(-.38f-(lit?1.32f:2.26f)*lift,-.24f*lift,
                            lift*(lit?.12f:.48f+.29f*Mth.sin(t0*.52f)));
                    leftArm.setRotation(-.32f,.18f,-.12f);
                }else if(glass){
                    rightArm.setRotation(-1.93f+head.xRot,head.yRot-.32f,.09f);
                    leftArm.setRotation(-1.39f+head.xRot*.5f,head.yRot+.42f,-.16f);
                }else if(job==MATE&&npc.getMainHandItem().is(net.minecraft.world.item.Items.LANTERN)){
                    rightArm.setRotation(-1.49f+.04f*breath,-.25f,.12f);
                    leftArm.setRotation(-.54f,.21f,-.06f);
                }else {rightArm.xRot=-.49f;leftArm.xRot=-.41f;}
            }
            case FIGHT -> {
                rightArm.setRotation(-1.08f+.04f*breath,-.61f,.19f);
                leftArm.setRotation(-.78f,.42f,-.08f);
            }
            case WINDUP -> {
                head.xRot-=.08f;
                rightArm.setRotation(-2.43f+.05f*breath,.36f,.43f);
                leftArm.setRotation(-1.33f,.22f,-.32f);
                body.yRot=.22f;
            }
            case OPENING -> {
                head.xRot+=.21f;
                rightArm.setRotation(-.19f,.28f,.52f);
                leftArm.setRotation(-.68f,.13f,-.53f);
                body.yRot=-.21f;
            }
            case SHELTER -> {
                head.xRot+=.16f;
                rightArm.setRotation(-.66f,-.67f,.05f);
                leftArm.setRotation(-.75f,.6f,-.06f);
            }
            default -> {
                if(pack.visible){body.xRot+=.06f;head.xRot+=.04f;}
            }
        }
    }
}
