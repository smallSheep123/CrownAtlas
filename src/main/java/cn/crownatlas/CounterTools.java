package cn.crownatlas;

import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.chunk.ChunkStatus;
import static cn.crownatlas.OutfitParts.*;
import static java.lang.Math.*;

/** Hand props share the armature. Only a nearby smith holding a hammer
 * checks the adjacent, already loaded anvil. No world or entity is held. */
final class CounterTools {
    private static final float GRIP=8.5f, SHAFT=6.8f, FACE=2.08f;
    private final ModelPart hammer,poll,ledger;
    final ModelPart blank;
    private static final class Stop {
        int until;
        Direction direction;
        float angle,last=Float.NaN;
    }
    private final WeakHashMap<Wayfarer,Stop> anvils=new WeakHashMap<>();
    CounterTools(ModelPart root){
        hammer=root.getChild("right_arm").getChild("peen");
        blank=root.getChild("coldIron");
        poll=hammer.getChild("iron");
        ledger=root.getChild("left_arm").getChild("daybook");
    }
    static void define(PartDefinition root){
        var h=root.getChild("right_arm").addOrReplaceChild("peen",
                fabric(HIDE).addBox(-.57f,-.57f,-SHAFT-.3f,1.14f,1.14f,SHAFT+3.6f)
                    .addBox(-.72f,-.72f,2.81f,1.44f,1.44f,.7f),PartPose.offset(-1,GRIP,0));
        var cap=fabric(STEEL).addBox(-1.26f,-1.51f,-1.35f,2.52f,2.95f,2.7f);
        dye(cap,DARK).addBox(-1.1f,1.42f,-1.29f,2.2f,.31f,2.58f);
        dye(cap,STEEL).addBox(-1.26f,1.73f,-1.32f,2.52f,FACE-1.73f,2.64f)
                      .addBox(-.73f,-2.06f,-1.18f,1.46f,.55f,2.36f);
        h.addOrReplaceChild("iron",cap,PartPose.offset(0,0,-SHAFT));
        var iron=fabric(STEEL).addBox(-5.65f,-.92f,-1,9.13f,.91f,2);
        dye(iron,DARK).addBox(3.4f,-.87f,-.55f,2.01f,.86f,1.1f);
        root.addOrReplaceChild("coldIron",iron,PartPose.ZERO);
        // A narrow wood-backed ledger cupped in the left palm.
        var cover=fabric(HIDE).addBox(-5.6f,-2.8f,-.5f,7.4f,5.6f,.59f);
        dye(cover,LINEN).addBox(-5.3f,-2.53f,-.92f,6.84f,5.1f,.44f);
        dye(cover,DARK).addBox(-5.62f,-2.85f,-1.04f,.43f,5.7f,1.2f);
        for(int i=0;i<3;i++)dye(cover,HIDE).addBox(-4.71f,-1.74f+1.03f*i,-.97f,4.6f-i*.65f,.17f,.08f);
        root.getChild("left_arm").addOrReplaceChild("daybook",cover,PartPose.offset(1,8.05f,-1.95f));
    }
    void hide(){hammer.visible=ledger.visible=blank.visible=false;}
    static float height(int n){return .913f+(n*17%7)*.0105f;}
    static float stopAngle(int n,double metres){
        // The head pivots back by this fixed set so its striking face
        // lies flat on the iron at bottom dead centre.
        double y=22.375-FACE-metres*16/height(n);
        return (float)(acos(max(-1,min(1,y/hypot(GRIP,SHAFT))))-atan2(SHAFT,GRIP));
    }
    static double faceHeight(int n,float stop,float lift){
        double y=GRIP*cos(stop+lift)-SHAFT*sin(stop+lift)+FACE*cos(lift)+1.32*abs(sin(lift));
        return height(n)*(22.375-y)/16;
    }
    private static float read(Wayfarer smith,int n,Direction dir){
        var level=smith.level();
        var base=smith.blockPosition().relative(dir);
        if(level.getChunkSource().getChunk(base.getX()>>4,base.getZ()>>4,ChunkStatus.FULL,false)==null)return 0;
        for(int i=-1;i<=1;i++){
            BlockPos pos=base.offset(0,i,0);
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof AnvilBlock))continue;
            double top=state.getCollisionShape(level,pos).max(Direction.Axis.Y)+pos.getY()-smith.getY();
            var plate=pos.above();
            var face=level.getBlockState(plate).getCollisionShape(level,plate);
            if(!face.isEmpty()&&face.min(Direction.Axis.Y)==0)top+=face.max(Direction.Axis.Y);
            if(top>=.73&&top<=1.28)return stopAngle(n,top+.92*height(n)/16);
        }
        return 0;
    }
    static int strikes(float previous,float next){
        if(!(next>previous&&next-previous<5))return 0;
        int mask=0;
        for(int i=0;i<2;i++){
            int cue=i==0?18:35;
            if(floor((next-cue)/168)>floor((previous-cue)/168)||
                    floor((next-cue-62)/168)>floor((previous-cue-62)/168))mask|=1<<i;
        }
        return mask;
    }
    float tools(Wayfarer npc,CounterFolk.Member seller,float elapsed,float blend){
        if(seller.trade()==CityForum.Stall.SCRIBE){
            ledger.visible=npc.getOffhandItem().isEmpty();
        }else if(seller.trade()==CityForum.Stall.TOOLS&&npc.getMainHandItem().isEmpty()){
            hammer.visible=true;
            Direction dir=Direction.fromYRot(npc.yBodyRot);
            var bench=anvils.computeIfAbsent(npc,k->new Stop());
            if(bench.direction!=dir||bench.until<=npc.tickCount){
                bench.direction=dir;
                bench.until=npc.tickCount+8;
                bench.angle=read(npc,seller.number(),dir);
            }
            poll.xRot=bench.angle;
            int n=seller.number();
            float t=(elapsed+CounterHands.offset(n))*168/CounterHands.period(n);
            int tick=strikes(bench.last,t);
            bench.last=t;
            if(bench.angle>0&&blend>.78f&&Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.yBodyRot-dir.toYRot()))<4){
                // Rests flat with the point of the hammer landing on one end.
                // Unlike the tool, this strip does not move with the arm.
                blank.visible=true;
                blank.y=(float)(24.375+.92-faceHeight(n,bench.angle,0)*16/height(n));
                blank.z=-10.14f;
                if(tick!=0&&net.minecraft.client.Minecraft.getInstance().screen==null){
                    npc.level().playLocalSound(npc.getX()+dir.getStepX()*.65,npc.getY()+1,npc.getZ()+dir.getStepZ()*.65,
                            net.minecraft.sounds.SoundEvents.ANVIL_HIT,net.minecraft.sounds.SoundSource.BLOCKS,
                            .19f,tick==1?1.06f:1.14f,false);
                }
            }
            return bench.angle;
        }
        return -1;
    }
}
