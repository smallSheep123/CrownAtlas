package qa.atlasproof;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.lwjgl.glfw.GLFW;

/** Black box test of an installed release jar, with no dependency on its classes.
 * Only called in the existing empty, marked, single player Forge proof profile.
 * Use normal inputs. No server commands, position changes, or direct API calls. */
final class SaltProof {
    private SaltProof(){}
    private static int age,forward,pressed,click;
    private static net.minecraft.world.phys.Vec3 stood;
    private static float facing,tilt;
    private static final BlockPos START=new BlockPos(-16395,66,11973);
    private static void require(boolean ok,String msg){
        if(!ok)throw new IllegalStateException(msg);
    }
    private static String key(Entity e){
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
    }
    private static String controls(Minecraft mc){
        StringBuilder b=new StringBuilder();
        for(var a:mc.screen.children())if(a instanceof AbstractButton btn&&btn.visible)
            b.append('[').append(btn.getMessage().getString()).append(']');
        return b.toString();
    }
    private static void push(Minecraft mc,String caption){
        for(var a:mc.screen.children()){
            if(a instanceof AbstractButton btn&&btn.active&&btn.visible&&caption.equals(btn.getMessage().getString())){
                require(mc.screen.mouseClicked(btn.getX()+btn.getWidth()*.5,btn.getY()+btn.getHeight()*.5,0),
                        "unclickable fare button");
                return;
            }
        }
        throw new IllegalStateException("missing "+caption+" in "+controls(mc));
    }
    static String tick(Minecraft mc){
        if(mc.level==null||mc.player==null)return null;
        var p=mc.player;
        if(++age>1000)throw new IllegalStateException("harbour timeout "+p.position()+" "+mc.screen);
        require(p.isAlive()&&p.getHealth()>=19.99&&!p.isInWater(),"unsafe starting route "+p.position());
        var hulls=mc.level.getEntities(p,p.getBoundingBox().inflate(23),e->
                !(e instanceof net.minecraftforge.entity.PartEntity<?>) && key(e).equals("crownatlas:windship"));
        if(age%80==0)
            System.out.println("ATLAS_PROOF QUAY age="+age+" hulls="+hulls.size()+" ground="+p.onGround()+
                    " facing="+p.getYRot()+" gate="+mc.level.getBlockState(START.offset(9,1,0))+" at="+p.position());
        if(stood!=null){
            require(stood.distanceToSqr(p.position())<.0001&&p.onGround()&&
                    Math.abs(p.getYRot()-facing)<.1&&Math.abs(p.getXRot()-tilt)<.1,
                    "stationary map changed feet or aim "+p.position());
            if(age-pressed<12)return null;
            if(click==3){
                if(mc.screen==null)return null;
                require(mc.screen.getTitle().getString().equals("Travel Map")&&!mc.screen.isPauseScreen(),
                        "wrong map screen "+mc.screen.getTitle().getString());
                require(mc.screen.keyPressed(GLFW.GLFW_KEY_M,0,0),"M did not close");
                pressed=age;click=4;
                return null;
            }
            require(mc.screen==null,"map remained open");
            return "preset=cn.crownatlas.MapGenerator salt=true gates=3 hull=1 crew=4 ticket=true refund=true stationaryMap=true";
        }
        if(pressed==0){
            if(forward==0){
                require(START.equals(p.blockPosition())&&p.getY()==66&&Math.abs(p.getYRot()+90)<.5,
                        "salt starting point "+p.position()+" yaw="+p.getYRot());
                if(age<45||!p.onGround()||hulls.size()!=1)return null;
                for(int z=-1;z<=1;z++){
                    var state=mc.level.getBlockState(START.offset(9,1,z));
                    if(!state.is(Blocks.SPRUCE_FENCE_GATE)||!state.getValue(BlockStateProperties.OPEN))return null;
                }
                System.out.println("ATLAS_PROOF PIER spawn="+p.position()+" gates=3");
            }
            if(p.getX()<-16381.5){
                require(++forward<142,"gangway blocked "+p.position());
                mc.options.keyUp.setDown(true);
                return null;
            }
            mc.options.keyUp.setDown(false);
            if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.022)return null;
            require(hulls.size()==1&&Math.abs(p.getY()-67)<.025,"deck "+p.position());
            var names=new java.util.HashSet<String>();
            int crew=0,guests=0;
            for(var actor:mc.level.getEntities(p,p.getBoundingBox().inflate(15),e->
                    key(e).equals("crownatlas:wayfarer")&&e.getX()>-16385&&Math.abs(e.getY()-67)<.2)){
                var name=actor.getCustomName();
                require(name!=null&&name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents,
                        "unnamed harbour passenger or crew");
                var label=((net.minecraft.network.chat.contents.TranslatableContents)name.getContents()).getKey();
                require(names.add(label),"duplicate traveller "+label);
                if(label.equals("journey.crownatlas.guest.name"))guests++;
                else crew++;
            }
            require(crew==4&&guests<=1&&names.containsAll(java.util.List.of(
                    "journey.crownatlas.mate.name","journey.crownatlas.pilot.name",
                    "journey.crownatlas.hand.name","journey.crownatlas.watch.name")),"crew="+crew+" names="+names);
            System.out.println("ATLAS_PROOF DECK feet="+p.position()+" crew="+crew+" forward="+forward+" guests="+guests);
            KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B));
            pressed=age;
            return null;
        }
        if(mc.screen==null||age-pressed<8)return null;
        var labels=controls(mc);
        if(click==0){
            require(labels.contains("["+TICKET+"]"),"unexpected controls "+labels);
            System.out.println("ATLAS_PROOF ROLES "+labels);
            push(mc,TICKET);
            click=1;pressed=age;
        }else if(click==1){
            if(!labels.contains("[Cancel]"))return null;
            System.out.println("ATLAS_PROOF PASSAGE "+labels);
            push(mc,"Cancel");
            click=2;pressed=age;
        }else if(labels.contains("["+TICKET+"]")){
            mc.screen.onClose();
            stood=p.position();facing=p.getYRot();tilt=p.getXRot();
            KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));
            pressed=age;click=3;
        }
        return null;
    }
    private static final String TICKET="Book Passage";
}
