package qa.atlasproof;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Release client only. Use vanilla key mappings, the actual pick result and
 * button hit boxes. No project classes, reflection, gifts or commands. */
final class FarmProof {
    private FarmProof(){}
    private static final BlockPos START=new BlockPos(0,84,64);
    private static final String JOB="journey.crownatlas.roadJob.",KIT="journey.crownatlas.kit.";
    private static final UUID MARTIN=UUID.nameUUIDFromBytes(
            "crownatlas/resident/minecraft:overworld/rye/merchant".getBytes(StandardCharsets.UTF_8));
    private static int age,stage,since,walk,shots,hotbar;
    private static float yaw,pitch;
    private static double metres;
    private static Vec3 previous,desk;
    private static CompletableFuture<String> image;
    private static CompletableFuture<Void> audit;
    private static String file;
    private static void check(boolean ok,String why){
        if(!ok)throw new IllegalStateException("farm "+stage+": "+why);
    }
    private static void next(){stage++;since=age;}
    private static boolean delay(int ticks){return age-since<ticks;}
    private static boolean named(Component text,String key){
        return text!=null&&text.getContents() instanceof TranslatableContents t&&t.getKey().equals(key);
    }
    private static void press(int key){
        KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(key));
    }
    private static void shot(Minecraft mc,String label){
        file="farm_"+label+".png";
        var task=new CompletableFuture<String>();image=task;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),msg->task.complete(msg.getString()));
    }
    private static void turn(Player p,double x,double y,double z){
        double dx=x-p.getX(),dz=z-p.getZ();
        float head=(float)Math.toDegrees(Math.atan2(-dx,dz));
        float tilt=(float)-Math.toDegrees(Math.atan2(y-p.getEyeY(),Math.hypot(dx,dz)));
        p.turn(Mth.clamp(Mth.wrapDegrees(head-p.getYRot()),-12f,12f)/.15,
                Mth.clamp(tilt-p.getXRot(),-8f,8f)/.15);
    }
    private static Entity merchant(Minecraft mc){
        for(var a:mc.level.entitiesForRendering())if(MARTIN.equals(a.getUUID())){
            check(a.isAlive()&&a.distanceToSqr(4.5,83,45.5)<4&&
                    BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString().equals("crownatlas:wayfarer")&&
                    named(a.getCustomName(),JOB+"hirer")&&a.getCustomName().getString().equals("Martin"),"unexpected farmer");
            return a;
        }
        return null;
    }
    private static boolean party(Minecraft mc){
        return mc.screen!=null&&named(mc.screen.getTitle(),JOB+"title")&&!mc.screen.isPauseScreen();
    }
    private static int count(Minecraft mc,String key){
        int n=0;
        if(mc.screen!=null)for(var w:mc.screen.children())
            if(w instanceof AbstractButton b&&b.visible&&named(b.getMessage(),key))n++;
        return n;
    }
    private static AbstractButton top(Minecraft mc,String key){
        AbstractButton found=null;
        if(mc.screen!=null)for(var w:mc.screen.children())if(w instanceof AbstractButton b&&b.visible&&
                named(b.getMessage(),key)&&(found==null||b.getY()<found.getY()))found=b;
        check(found!=null,"missing button "+key);
        return found;
    }
    private static void click(Minecraft mc,String key){
        var screen=mc.screen;
        var button=top(mc,key);
        int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
        check(button.active&&x>=0&&y>=0&&x<screen.width&&y<screen.height&&
                screen.getChildAt(x,y).orElse(null)==button&&screen.mouseClicked(x,y,0),"covered button "+key);
        screen.mouseReleased(x,y,0);
        System.out.println("ATLAS_PROOF COUNTER click="+key+" at="+x+","+y);
    }
    private static boolean quiver(Player p){
        return p.getInventory().countItem(Items.BOW)==1&&p.getInventory().countItem(Items.ARROW)==12;
    }
    // The K screen paints its purse and roster directly. Compare the
    // screenshots and enabled buttons with the actual owner's saved record
    // using vanilla SavedData. Serialize to a detached tag, never to disk.
    private static void inspect(Minecraft mc,int balance){
        var server=mc.getSingleplayerServer();
        UUID who=mc.player.getUUID();
        Vec3 feet=mc.player.position();
        check(server!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null,"not the local proof world");
        audit=CompletableFuture.runAsync(()->{
            var level=server.overworld();
            var p=server.getPlayerList().getPlayer(who);
            check(server.getPlayerCount()==1&&p!=null&&server.isSingleplayerOwner(p.getGameProfile())&&
                    p.serverLevel()==level&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                    level.getDifficulty()==Difficulty.NORMAL&&level.getSeed()==143748L&&
                    level.getSharedSpawnPos().equals(START)&&p.isAlive()&&p.onGround()&&
                    p.position().distanceToSqr(feet)<.01,"wrong server, mode or position");
            if(balance==6){
                check(p.getInventory().isEmpty()&&p.blockPosition().equals(START),"not a new inventory");
                System.out.println("ATLAS_PROOF FARM spawn=gravel north=true mode=SURVIVAL difficulty=NORMAL");
                return;
            }
            var merchant=level.getEntity(MARTIN);
            check(merchant!=null&&p.distanceToSqr(merchant)<=25&&p.hasLineOfSight(merchant)&&quiver(p)&&
                    (balance==2||p.getMainHandItem().is(Items.BOW)),"server inventory or merchant mismatch");
            SavedData book=level.getDataStorage().get(tag->{
                throw new IllegalStateException("missing live farm ledger");
            },"crownatlas_voyages_v1");
            check(book!=null,"missing purse");
            var data=book.save(new CompoundTag());
            var accounts=data.getList("purses",Tag.TAG_COMPOUND);
            var rows=data.getCompound("ryeEscort").getList("records",Tag.TAG_COMPOUND);
            check(accounts.size()==1&&rows.size()==1,"not a single traveller");
            var money=accounts.getCompound(0);var team=rows.getCompound(0);
            check(who.equals(money.getUUID("player"))&&money.getLong("silver")==balance&&
                    who.equals(team.getUUID("owner"))&&team.getString("stage").equals("HOME")&&
                    !team.contains("run")&&team.getInt("success")==0&&team.getInt("failed")==0&&
                    team.getInt("dead")==0&&team.getInt("food")==0,"wrong purse or an unexpected journey");
            int militia=balance==2?0:1;
            var roll=team.getIntArray("roll");
            check(roll.length==3,"missing three recruitment slots");
            for(int i=0;i<3;i++){
                int filled=i<militia?1:0;
                check(roll[i]==filled&&team.getFloat("hp"+i)==20*filled,"bad recruit slot "+i);
            }
            System.out.println("ATLAS_PROOF FARM balance="+balance+" militia="+militia+" bows=1 arrows=12");
        },server);
    }
    static String tick(Minecraft mc)throws Exception{
        if(mc.level==null||mc.player==null)return null;
        var p=mc.player;var pos=p.position();
        if(++age%100==0)System.out.println("ATLAS_PROOF COUNTER age="+age+" step="+stage+" feet="+pos+
                " yaw="+p.getYRot()+" screen="+(mc.screen==null?"none":mc.screen.getTitle().getString()));
        check(age<2200&&delay(420),"timeout");
        check(p.isAlive()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&!p.isPassenger(),"unexpected player state");
        if(age<8)return null;
        if(stage<=4)check(pos.distanceToSqr(Vec3.atBottomCenterOf(START))<.0001&&
                Math.abs(Mth.wrapDegrees(p.getYRot()-180))<.5,"wrong or displaced start "+pos);
        if(stage>0&&stage<=4)check(p.onGround()&&Math.abs(Mth.wrapDegrees(p.getYRot()-yaw))<.1&&
                Math.abs(p.getXRot()-pitch)<.1,"M changed camera");
        if(desk!=null)check(pos.distanceToSqr(desk)<.01,"counter moved player");
        if(audit!=null){
            if(!audit.isDone())return null;
            audit.join();audit=null;
        }
        if(image!=null){
            if(!image.isDone())return null;
            var at=mc.gameDirectory.toPath().resolve("screenshots").resolve(file);
            check(Files.isRegularFile(at,LinkOption.NOFOLLOW_LINKS)&&Files.size(at)>=23000,"screenshot "+image.join());
            image=null;shots++;
        }
        switch(stage){
            case 0->{
                if(age<55||!p.onGround()||mc.screen!=null||mc.getOverlay()!=null||mc.levelRenderer.countRenderedChunks()<6)break;
                check(mc.level.getBlockState(START.below()).is(Blocks.GRAVEL)&&mc.level.getBlockState(START).isAir()&&
                        mc.level.getBlockState(START.above()).isAir()&&p.getInventory().isEmpty(),"unexpected terrain or kit");
                yaw=p.getYRot();pitch=p.getXRot();
                inspect(mc,6);shot(mc,"spawn");next();
            }
            case 1->{press(GLFW.GLFW_KEY_M);next();}
            case 2->{
                if(mc.screen==null||delay(12))break;
                check(mc.screen.getTitle().getString().equals("Travel Map")&&!mc.screen.isPauseScreen(),"M did not open the map");
                shot(mc,"map");next();
            }
            case 3->{check(mc.screen.keyPressed(GLFW.GLFW_KEY_M,0,0),"M did not close the map");next();}
            case 4->{
                check(mc.screen==null,"map reopened");
                if(delay(12))break;
                System.out.println("ATLAS_PROOF FARM stationaryMap=true");
                previous=pos;next();
            }
            case 5->{
                check(mc.screen==null&&!p.isSprinting(),"interrupted walk");
                var delta=pos.subtract(previous);previous=pos;
                check(delta.horizontalDistance()<.65&&Math.abs(delta.y)<.75,"walk discontinuity "+delta);
                metres+=delta.horizontalDistance();
                if(Math.hypot(pos.x-2.34,pos.z-47.35)>.35){
                    turn(p,2.34,p.getEyeY()-.5,47.35);
                    mc.options.keyUp.setDown(true);walk++;break;
                }
                mc.options.keyUp.setDown(false);
                if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>.01)break;
                check(walk>=60&&walk<130&&metres>16&&metres<19,"wrong approach length "+metres);
                desk=pos;next();
            }
            case 6->{
                var a=merchant(mc);
                if(a==null)break;
                turn(p,a.getX(),a.getY()+1.17,a.getZ());
                if(!(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=a||delay(10))break;
                check(p.distanceToSqr(a)<16&&p.hasLineOfSight(a),"not in reach");
                System.out.println("ATLAS_PROOF FARM merchant=Martin metres="+metres+" forward="+walk);
                shot(mc,"martin");next();
            }
            case 7->{
                check(mc.hitResult instanceof EntityHitResult h&&MARTIN.equals(h.getEntity().getUUID()),"lost the farmer");
                KeyMapping.click(mc.options.keyUse.getKey());next();
            }
            case 8->{
                if(!party(mc)||delay(8))break;
                check(count(mc,JOB+"hire")==3&&top(mc,JOB+"quote").active,"not a fresh farm offer");
                click(mc,KIT+"open");next();
            }
            case 9->{
                if(!party(mc)||delay(8))break;
                check(top(mc,KIT+"bow").getMessage().getString().equals(Component.translatable(KIT+"bow",4).getString()),
                        "wrong quoted bow price");
                shot(mc,"gear");next();
            }
            case 10->{click(mc,KIT+"bow");next();}
            case 11->{
                if(!party(mc)||delay(10)||!quiver(p)||count(mc,JOB+"hire")!=3)break;
                check(top(mc,JOB+"quote").active,"expected two silver left after buying a bow");
                inspect(mc,2);next();
            }
            case 12->{click(mc,JOB+"hire");next();}
            case 13->{
                if(!party(mc)||delay(10)||count(mc,JOB+"hire")!=2)break;
                check(count(mc,JOB+"kit")==1&&!top(mc,JOB+"kit").active&&!top(mc,JOB+"quote").active&&
                        top(mc,JOB+"hire").active&&quiver(p),"wrong recruit or remaining funds");
                shot(mc,"hire");next();
            }
            case 14->{click(mc,JOB+"close");next();}
            case 15->{
                if(mc.screen!=null||delay(6))break;
                hotbar=0;
                while(hotbar<9&&!p.getInventory().getItem(hotbar).is(Items.BOW))hotbar++;
                check(hotbar<9,"no selectable bow");
                KeyMapping.click(mc.options.keyHotbarSlots[hotbar].getKey());next();
            }
            case 16->{
                if(delay(8)||!p.getMainHandItem().is(Items.BOW))break;
                press(GLFW.GLFW_KEY_K);next();
            }
            case 17->{
                if(!party(mc)||delay(12))break;
                check(count(mc,JOB+"close")==1&&count(mc,JOB+"hire")==0&&count(mc,KIT+"open")==0&&
                        count(mc,JOB+"departure")==0&&quiver(p)&&p.getMainHandItem().is(Items.BOW),"K is not the field roster");
                inspect(mc,1);shot(mc,"party");next();
            }
            case 18->{check(mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"K did not close the roster");next();}
            case 19->{
                if(delay(10))break;
                check(mc.screen==null&&p.onGround()&&quiver(p)&&p.getMainHandItem().is(Items.BOW)&&shots==6,
                        "lost inventory or missing pictures");
                return "farm=true stationaryMap=true walk=true merchant=Martin heldBow=true arrows=12 militia=1 silver=1 party=true shots=6";
            }
        }
        return null;
    }
}
