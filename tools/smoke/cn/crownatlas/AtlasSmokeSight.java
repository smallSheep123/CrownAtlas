package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Paired world/map evidence from actual sight lines. Only the regular
 * survey visitor moves. The residents walk home for cover on their own. */
final class AtlasSmokeSight {
    private static AtlasSmokeSight current;
    private final String name,scene,phase,identity;
    private final boolean hidden;
    private int id=-1,departed=-1,wait,observations;
    private UUID uuid;
    private String previous;
    private Vec3 start;
    private boolean opening,done;
    private CompletableFuture<Boolean> picture;
    private AtlasSmokeSight(String name,AtlasSmokeSight prior){
        this.name=name;
        String[] fields=name.split("_");scene=fields[2];phase=fields[3];
        hidden=phase.equals("block")||phase.equals("again");
        identity=switch(scene){
            case "ridge" -> "ridge_traveller";
            case "wall" -> "redwork/2";
            case "bank" -> "sail_porter";
            case "away" -> null;
            default -> throw new IllegalArgumentException(name);
        };
        if(scene.equals("ridge")&&phase.equals("block"))return;
        check(prior!=null&&prior.done&&prior.uuid!=null,"out of order sight survey");
        if(scene.equals(prior.scene)){
            id=prior.id;uuid=prior.uuid;
        }else{
            departed=prior.id;previous=prior.identity;
        }
    }
    private Wayfarer actor(Minecraft mc){
        Wayfarer found=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w){
            check(previous==null||!previous.equals(w.identity()),"distant client actor "+previous);
            if(!w.identity().equals(identity))continue;
            check(found==null&&w.isAlive()&&!w.isInvisibleTo(mc.player),"duplicate or invisible "+identity);
            found=w;
        }
        return found;
    }
    private boolean ray(Minecraft mc,Wayfarer a){
        var p=mc.player;
        var level=mc.level;
        var eye=p.getEyePosition();
        var target=a.getEyePosition();
        var to=target.subtract(eye);
        double dot=p.getLookAngle().dot(to.normalize());
        check(p.distanceToSqr(a)<40*40&&p.distanceToSqr(a)>8*8,"bad focal distance "+name);
        check(phase.equals("back")?dot<-.8:dot>.8,"wrong bearing "+name+" dot="+dot);
        check(ChartSight.loaded((x,z)->level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false)!=null,
                eye.x,eye.z,target.x,target.z),"unloaded foreground");
        var hit=level.clip(new ClipContext(eye,target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        boolean blocked=hit.getType()==HitResult.Type.BLOCK;
        check(blocked==hidden&&p.hasLineOfSight(a)!=blocked,"wrong sight line "+name+" hit="+hit+" actor="+a.position());
        if(blocked){
            var b=hit.getBlockPos();
            var state=level.getBlockState(b);
            switch(scene){
                case "ridge" -> check(b.getZ()>=78&&b.getZ()<=82&&b.getY()<=133&&
                        (state.is(Blocks.GRASS_BLOCK)||state.getBlock() instanceof SlopingStreet),"not the hillside "+hit);
                case "wall" -> check(b.getX()>=-28&&b.getX()<=-24&&b.getZ()<=-1539,"not the wall "+hit);
                case "bank" -> check(state.is(Blocks.STONE_BRICKS)&&b.getX()==2321&&
                        !level.getFluidState(new BlockPos(2325,63,71)).isEmpty(),"missing waterfront "+hit);
            }
            if(observations==0)log("MAP_BLOCK scene="+name+" at="+b+" block="+state.getBlock());
        }
        return !blocked;
    }
    static boolean framed(Minecraft mc,View view){
        if(!view.name().contains("_mlook_")){current=null;return true;}
        if(current==null||!current.name.equals(view.name()))current=new AtlasSmokeSight(view.name(),current);
        var s=current;
        if(s.done)return true;
        check(++s.wait<850,"no settled observer "+s.name);
        if(s.departed>=0)check(mc.level.getEntity(s.departed)==null,"old body retained");
        var a=s.actor(mc);
        if(s.identity!=null){
            if(a==null||a.activity()!=Wayfarer.Activity.SHELTER||!a.onGround()||
                    !ChartClient.known(a.getBlockX(),a.getBlockZ()))return false;
            if(s.uuid==null){s.id=a.getId();s.uuid=a.getUUID();}
            check(a.getId()==s.id&&s.uuid.equals(a.getUUID()),"visitor replaced "+s.identity);
            s.ray(mc,a);
        }
        s.start=mc.player.position();
        s.opening=true;
        AtlasSmokeMap.key(mc,GLFW_KEY_M);
        return false;
    }
    static boolean viewing(Minecraft mc,View view){
        var s=current;
        if(s==null||!s.opening||!s.name.equals(view.name()))return false;
        check(++s.wait<950&&s.start.distanceToSqr(mc.player.position())<.0001,"M drift or timeout "+s.name);
        if(mc.screen==null)return true;
        check(mc.screen instanceof ChartScreen,"lost map "+s.name);
        var ui=(ChartScreen)mc.screen;
        check(ui.view().scale()==1&&!ui.isPauseScreen(),"not on-foot map");
        var a=s.actor(mc);
        boolean seen=false;
        if(s.identity!=null){
            check(a!=null&&a.getId()==s.id&&a.getUUID().equals(s.uuid)&&a.activity()==Wayfarer.Activity.SHELTER&&
                    ui.source.known(a.getBlockX(),a.getBlockZ()),"resident or discovery changed "+s.name);
            s.ray(mc,a);
        }
        for(var m:ui.source.symbols())if(m.kind()==ChartScreen.Kind.NPC){
            double dx=m.x()-s.start.x,dz=m.z()-s.start.z;
            check(dx*dx+dz*dz<=64*64&&ui.source.known((int)Math.floor(m.x()),(int)Math.floor(m.z())),"stale map fix");
            if(a==null)continue;
            boolean sameName=m.label().getString().equals(a.getName().getString());
            boolean samePoint=Math.hypot(m.x()-a.getX(),m.z()-a.getZ())<.15;
            if(sameName||samePoint){
                check(!seen&&sameName&&samePoint,"wrong resident fix "+s.name);
                seen=true;
            }
        }
        check(seen==(a!=null&&!s.hidden),"map leaked or hid target "+s.name);
        if(++s.observations<10)return true;
        if(s.picture==null){
            var d=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var f=d.resolve("atlas-"+s.name+"-chart.png");
            check(!Files.isSymbolicLink(d)&&Files.notExists(f,LinkOption.NOFOLLOW_LINKS),"existing map photo "+f);
            s.picture=new CompletableFuture<>();
            Screenshot.grab(mc.gameDirectory,f.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->s.picture.complete(Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)&&f.toFile().length()>100));
        }
        if(!s.picture.isDone())return true;
        check(s.picture.join(),"missing sight image");
        AtlasSmokeMap.key(mc,GLFW_KEY_M);
        check(mc.screen==null,"chart did not close");
        log("MAP_SIGHT view="+s.name+" actor="+s.identity+" id="+s.id+" departed="+s.departed+
                " visible="+seen+" samples="+s.observations+" drift="+mc.player.position().distanceTo(s.start));
        s.opening=false;s.done=true;
        return true;
    }
}
