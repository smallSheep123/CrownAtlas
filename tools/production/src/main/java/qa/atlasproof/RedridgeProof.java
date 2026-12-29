package qa.atlasproof;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Installed jar, fresh single player world. No commands, teleports,
 * camera manipulation, time controls, chunk requests or artificial actors. */
final class RedridgeProof {
    private RedridgeProof(){}
    private static final BlockPos SPAWN=new BlockPos(-71,152,-1336);
    private static final UUID WATCH=UUID.nameUUIDFromBytes(
            "crownatlas/resident/minecraft:overworld/redwork/3".getBytes(StandardCharsets.UTF_8));
    private static int age,phase,since,forward;
    private static float yaw,pitch;
    private static Vec3 stood,before,guard;
    private static double patrol;
    private static CompletableFuture<String> saved;
    private static String file;

    private static void check(boolean ok,String message){
        if(!ok)throw new IllegalStateException(message);
    }
    private static void capture(Minecraft mc,String name){
        var done=new CompletableFuture<String>();
        file=name+".png";saved=done;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),msg->done.complete(msg.getString()));
    }
    private static void next(){phase++;since=age;}

    static String tick(Minecraft mc) throws Exception {
        if(mc.level==null||mc.player==null)return null;
        var p=mc.player;
        var level=mc.level;
        if(++age%100==0)System.out.println("ATLAS_PROOF REDGATE t="+age+" phase="+phase+
                " feet="+p.position()+" yaw="+p.getYRot()+" walk="+forward+" guard="+guard+" patrol="+patrol);
        check(age<1800,"redridge timeout at "+phase);
        check(p.isAlive()&&p.getHealth()>=19.99&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&
                !p.isPassenger()&&!mc.options.keyJump.isDown(),"unsafe approach "+p.position());
        if(age<8)return null;
        check(Math.abs(Mth.wrapDegrees(p.getYRot()-180))<.5,"did not face north, yaw="+p.getYRot());
        if(phase<3)check(Vec3.atBottomCenterOf(SPAWN).distanceToSqr(p.position())<.0001,
                "wrong initial position "+p.position());
        if(stood!=null&&phase<3)check(p.onGround()&&Math.abs(Mth.wrapDegrees(p.getYRot()-yaw))<.1&&
                Math.abs(p.getXRot()-pitch)<.1&&p.position().distanceToSqr(stood)<.0001,"map displaced player");
        if(saved!=null){
            if(!saved.isDone())return null;
            var path=mc.gameDirectory.toPath().resolve("screenshots").resolve(file);
            check(Files.isRegularFile(path)&&Files.size(path)>23000,"capture failed "+saved.join());
            saved=null;
        }
        if(phase==0){
            if(age<65||!p.onGround()||mc.screen!=null||mc.levelRenderer.countRenderedChunks()<6)return null;
            check(level.getSharedSpawnPos().equals(SPAWN)&&level.getBlockState(SPAWN.below()).is(Blocks.ANDESITE)
                    &&level.getBlockState(SPAWN).isAir()&&level.getBlockState(SPAWN.above()).isAir()
                    &&level.canSeeSky(SPAWN),"unexpected shared spawn or approach surface");
            stood=p.position();yaw=p.getYRot();pitch=p.getXRot();
            System.out.println("ATLAS_PROOF REDGATE initial="+stood+" yaw="+yaw+" ground=andesite");
            capture(mc,"redridge_approach");
            next();
            return null;
        }
        if(phase==1){
            if(age-since<5)return null;
            KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));
            next();return null;
        }
        if(phase==2){
            if(mc.screen==null||age-since<14)return null;
            check(mc.screen.getTitle().getString().equals("Travel Map")&&!mc.screen.isPauseScreen(),"wrong map");
            check(mc.screen.keyPressed(GLFW.GLFW_KEY_M,0,0),"map did not close");
            next();return null;
        }
        if(phase==3){
            check(mc.screen==null&&p.onGround()&&p.position().distanceToSqr(stood)<.0001&&
                    Math.abs(Mth.wrapDegrees(p.getYRot()-yaw))<.1&&Math.abs(p.getXRot()-pitch)<.1,
                    "M close moved player");
            if(age-since<12)return null;
            before=p.position();next();
        }
        var step=p.position().subtract(before);
        check(step.horizontalDistance()<.65&&Math.abs(step.y)<=.65&&Math.abs(p.getX()-stood.x)<.25,
                "discontinuity "+step+" at "+p.position());
        before=p.position();
        if(phase==4||phase==6){
            // Walk through the outer half of the arch. Wait at the side
            // of the patrol lane before passing through the inner opening.
            double goal=phase==4?-1372:-1386;
            if(p.getZ()>goal){
                mc.options.keyUp.setDown(true);
                check(++forward<370,"obstructed at "+p.position());
                return null;
            }
            mc.options.keyUp.setDown(false);
            if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.015)return null;
            next();
        }
        if(phase==5){
            check(!level.canSeeSky(p.blockPosition()),"not under the gate");
            for(Entity e:level.getEntities(p,p.getBoundingBox().inflate(35),e->WATCH.equals(e.getUUID()))){
                check(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("crownatlas:wayfarer")
                        &&e.isAlive()&&Math.abs(e.getX()+74.5)<1.2,"wrong patrol");
                if(guard!=null){
                    double d=e.position().subtract(guard).horizontalDistance();
                    check(d<.8,"patrol jumped "+d);patrol+=d;
                }
                guard=e.position();
                double ahead=p.getZ()-e.getZ();
                if(patrol<3||ahead<6||ahead>15||!p.hasLineOfSight(e))return null;
                System.out.println("ATLAS_PROOF REDGATE arch="+p.position()+" guard="+guard+" walked="+patrol);
                capture(mc,"redridge_patrol");
                next();break;
            }
            return null;
        }
        check(phase==7&&level.canSeeSky(p.blockPosition())&&stood.z-p.getZ()>50&&forward>160,"short passage");
        System.out.println("ATLAS_PROOF REDGATE inside="+p.position()+" forward="+forward+" metres="+(stood.z-p.getZ()));
        return "redridge=true spawn=andesite north=true stationaryMap=true patrol=true gate=true shots=2";
    }
}
