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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import static java.lang.Math.*;

/** Installed Forge release, empty survival player. Commands, gifts and
 * relocation are deliberately unavailable. The independent server observer
 * tracks identities through the K dismissal and handoff to the mule. */
@Mod.EventBusSubscriber(modid="atlasproof",value=Dist.CLIENT)
public final class CompanyProof {
    private CompanyProof(){}
    private static final int N=Integer.getInteger("atlas.company",0);
    private static final String JOB="journey.crownatlas.roadJob.",PARTY="journey.crownatlas.party.";
    private static final BlockPos START=new BlockPos(0,84,64);
    private static final UUID MARTIN=UUID.nameUUIDFromBytes(
            "crownatlas/resident/minecraft:overworld/rye/merchant".getBytes(StandardCharsets.UTF_8));
    private enum Step {
        SPAWN, DESK, SELLER, HIRE, BLADE, OPEN, FOLLOW, FORMED, DEPART, LINE,
        ASSEMBLY, TURN, STRIDE, NORTH, SOUTH, LANE, SQUARE, EAST, RALLY,
        FORK, NOTICE, APPROACH, FALL_BACK, CONTACT, WEST, QUIET, STAND,
        RETIRED, CROSS, LANE_BACK, FARM, RETURN, STOCK, SIGN, CONVOY, END
    }
    private static Step step=Step.SPAWN;
    private static volatile CompanyAudit audit;
    private static volatile Throwable fault;
    private static volatile UUID owner;
    private static int ticks,age,hires,held,shots;
    private static int points;
    private static boolean chasing;
    private static Step recorded;
    private static double markX,markZ,radius,minimum,lastWalked;
    private static boolean contactFrame,retired,tradeFrame;
    private static float lowest=20;
    private static double walked,startZ;
    private static Vec3 previous;
    private static CompletableFuture<Void> inspection;
    private static CompletableFuture<String> image;
    private static String file;
    private static void log(String text){System.out.println("ATLAS_PROOF COMPANY "+text);}
    private static void check(boolean ok,String reason){
        if(!ok)throw new IllegalStateException("company "+N+" "+step+" at "+ticks+": "+reason);
    }
    private static void next(Step to){step=to;age=0;}
    @SubscribeEvent public static void observe(TickEvent.PlayerTickEvent e){
        var probe=audit;
        if(probe==null||fault!=null||e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p))return;
        try{
            check(p.getUUID().equals(owner),"unexpected observer player");
            probe.sample(p);
        }catch(RuntimeException|AssertionError t){fault=t;}
    }
    private static boolean type(Entity e,String key){
        var id=ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id!=null&&id.getNamespace().equals("crownatlas")&&id.getPath().equals(key);
    }
    private static boolean named(Component c,String key){
        return c!=null&&c.getContents() instanceof TranslatableContents t&&t.getKey().equals(key);
    }
    private static boolean fighter(Entity e){
        return e instanceof LivingEntity&&type(e,"road_fighter")&&named(e.getCustomName(),JOB+"bandit");
    }
    private static void photo(Minecraft mc,String label){
        check(image==null,"unfinished photograph");
        file="company_"+label+".png";
        var task=new CompletableFuture<String>();
        image=task;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),m->task.complete(m.getString()));
    }
    private static boolean pending(Minecraft mc)throws Exception{
        if(inspection!=null){
            if(!inspection.isDone())return true;
            inspection.join();inspection=null;
        }
        if(image!=null){
            // Taking a picture during the approach must not pause combat.
            if(!image.isDone())return step!=Step.CONTACT&&step!=Step.WEST;
            var path=mc.gameDirectory.toPath().resolve("screenshots").resolve(file);
            check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&Files.size(path)>23000,"image "+image.join());
            image=null;shots++;
        }
        return false;
    }
    private static boolean menu(Minecraft mc){
        return mc.screen!=null&&named(mc.screen.getTitle(),JOB+"title")&&!mc.screen.isPauseScreen();
    }
    private static AbstractButton button(Minecraft mc,String key){
        if(menu(mc))for(var child:mc.screen.children())
            if(child instanceof AbstractButton b&&b.visible&&named(b.getMessage(),key))return b;
        return null;
    }

    private static void click(Minecraft mc,String key){
        var screen=mc.screen;
        var b=button(mc,key);
        check(b!=null&&b.active,"missing or disabled "+key);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered "+key);
        screen.mouseReleased(x,y,0);
        log("click key="+key+" at="+x+","+y);
    }
    private static boolean roster(Minecraft mc){
        if(mc.screen==null&&age%16==1)KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_K));
        return menu(mc)&&age>=10;
    }
    private static void close(Minecraft mc){
        check(menu(mc)&&mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"cannot close K");
    }
    private static boolean aim(Player p,double x,double y,double z,float tolerance){
        double dx=x-p.getX(),dz=z-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz)),pitch=(float)toDegrees(atan2(p.getEyeY()-y,hypot(dx,dz)));
        p.turn(Mth.clamp(Mth.wrapDegrees(yaw-p.getYRot()),-15f,15f)/.15,
                Mth.clamp(pitch-p.getXRot(),-10f,10f)/.15);
        return abs(Mth.wrapDegrees(yaw-p.getYRot()))<tolerance&&abs(pitch-p.getXRot())<tolerance;
    }
    // Shortest possible travel between the two accepted waypoint discs.
    // The northeast turn and the straight retreat are shorter here than on
    // the other proof route, which also goes into the woods and reloads.
    private static void checkpoint(double x,double z,double within){
        if(recorded==step)return;
        if(recorded!=null){
            double leg=max(0,hypot(x-markX,z-markZ)-radius-within);
            check(walked-lastWalked+1e-5>=leg,"short leg "+recorded+" -> "+step);
            minimum+=leg;
        }
        points++;recorded=step;markX=x;markZ=z;radius=within;lastWalked=walked;
    }
    private static boolean go(Minecraft mc,double x,double z,double within){
        check(mc.screen==null,"menu during travel");
        var p=mc.player;
        double gap=hypot(x-p.getX(),z-p.getZ());
        if(gap<=within){
            if(step!=Step.CONVOY)checkpoint(x,z,within);
            return true;
        }
        if(aim(p,x,p.getEyeY()-.09*gap,z,7)){
            mc.options.keyUp.setDown(true);
        }
        return false;
    }
    private static boolean stopped(Player p){
        return p.onGround()&&p.getDeltaMovement().horizontalDistance()<.01;
    }
    private static boolean talk(Minecraft mc){
        if(mc.screen!=null||!stopped(mc.player))return false;
        for(var e:mc.level.entitiesForRendering())if(e.getUUID().equals(MARTIN)){
            check(e.isAlive()&&type(e,"wayfarer")&&named(e.getCustomName(),JOB+"hirer")&&
                    e.distanceToSqr(4.5,83,45.5)<4,"wrong seller");
            if(!aim(mc.player,e.getX(),e.getY()+1.17,e.getZ(),1)||age<10||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=e)return false;
            check(mc.player.distanceToSqr(e)<16&&mc.player.hasLineOfSight(e),"seller out of reach");
            KeyMapping.click(mc.options.keyUse.getKey());
            return true;
        }
        return false;
    }

    private static int buttons(Minecraft mc,String key){
        int n=0;
        if(menu(mc))for(var item:mc.screen.children())
            if(item instanceof AbstractButton b&&b.visible&&b.active&&named(b.getMessage(),key))n++;
        return n;
    }
    private static void north(Minecraft mc){
        var p=mc.player;
        check(mc.options.keyUp.isDown()&&!mc.options.keySprint.isDown()&&!mc.options.keyJump.isDown()&&
                !mc.options.keyDown.isDown()&&!mc.options.keyLeft.isDown()&&!mc.options.keyRight.isDown()&&
                !mc.options.keyShift.isDown()&&!mc.isPaused()&&mc.screen==null&&!p.isSprinting()&&
                abs(Mth.wrapDegrees(p.getYRot()-180))<.2&&abs(p.getX()-.5)<.6,"north walk interrupted");
        held++;
        if(p.getZ()<=-117.8){
            mc.options.keyUp.setDown(false);
            check(held>=650&&held<=800&&startZ-p.getZ()>150&&audit.near()==3,"failed north walk "+audit.summary());
            checkpoint(.5,-117.8,.7);
            log("stride held="+held+" distance="+(startZ-p.getZ())+" feet="+p.position()+" arrived=3 "+audit.summary());
            next(Step.NORTH);
        }
    }
    private static void clash(Minecraft mc){
        var p=mc.player;
        check(p.getHealth()>5&&audit.group()==N,"failed to hold the line");
        LivingEntity closest=null;
        for(var f:mc.level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(13),
                e->fighter(e)&&e.isAlive()&&p.hasLineOfSight(e))){
            if(closest==null||p.distanceToSqr(f)<p.distanceToSqr(closest))closest=f;
        }
        if(closest!=null&&aim(p,closest.getX(),closest.getY()+1.11,closest.getZ(),4)&&age>=7&&!contactFrame){
            photo(mc,"contact");contactFrame=true;
        }
        if(contactFrame&&audit.contact()){
            log("contact feet="+p.position()+" health="+p.getHealth()+" "+audit.summary());
            next(Step.WEST);
        }
    }
    private static void convoy(Minecraft mc){
        if(mc.screen!=null)return;
        var p=mc.player;
        Entity mule=null;
        for(var e:mc.level.entitiesForRendering())if(type(e,"road_mule")&&e.isAlive()&&p.distanceToSqr(e)<28*28){
            check(mule==null,"second mule");mule=e;
        }
        if(mule==null)return;
        // Repeated W taps on one distance threshold start a vanilla sprint.
        // Hold a walking stride until the party has closed the whole gap.
        double gap=p.distanceToSqr(mule);
        if(gap>7*7)chasing=true;
        else if(gap<3.25*3.25)chasing=false;
        if(chasing){
            go(mc,1.02,mule.getZ(),2);return;
        }
        if(!aim(p,mule.getX(),mule.getY()+1.02,mule.getZ(),1)||!p.hasLineOfSight(mule)||!audit.convoy())return;
        checkpoint(p.getX(),p.getZ(),0);
        var server=mc.getSingleplayerServer();
        check(server!=null&&mc.getCurrentServer()==null&&retired,"no isolated host");
        photo(mc,"convoy");
        inspection=CompletableFuture.runAsync(()->{
            var player=server.getPlayerList().getPlayer(owner);
            check(player!=null&&server.getPlayerCount()==1&&server.isSingleplayerOwner(player.getGameProfile())&&
                    player.serverLevel()==server.overworld(),"changed owner");
            audit.verify(player);
        },server);
        next(Step.END);
    }
    public static String tick(Minecraft mc)throws Exception{
        if(fault!=null)throw new IllegalStateException("company server sample",fault);
        if(mc.level==null||mc.player==null)return null;
        var p=mc.player;var pos=p.position();
        ticks++;age++;
        if(ticks%120==0)log("step="+step+" feet="+pos+" hp="+p.getHealth()+" walked="+walked+
                " screen="+(mc.screen==null?"none":mc.screen.getTitle().getString())+
                (audit==null?"":" near="+audit.near()+" group="+audit.group()));
        if(ticks>=4900||age>=(step==Step.STRIDE?850:700))
            check(false,"timeout "+(audit==null?"":audit.summary()));
        if(step!=Step.STRIDE)mc.options.keyUp.setDown(false);
        if(step==Step.SPAWN&&(age<55||!p.onGround()||mc.screen!=null||mc.getOverlay()!=null||
                mc.levelRenderer.countRenderedChunks()<6))return null;
        check(p.isAlive()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.getAbilities().mayfly&&!p.isSprinting()&&
                !p.isPassenger()&&!mc.options.keyJump.isDown(),"lost walking traveller at "+pos+" sprint="+p.isSprinting());
        if(previous!=null){
            var d=pos.subtract(previous);
            check(d.horizontalDistance()<1.3&&abs(d.y)<1.3,"discontinuous travel "+d);
            walked+=d.horizontalDistance();
        }
        previous=pos;lowest=min(lowest,p.getHealth());
        if(pending(mc)||mc.getOverlay()!=null){
            check(step!=Step.STRIDE,"overlay during stride");return null;
        }
        switch(step){
            case SPAWN->{
                check((N==3||N==1)&&mc.isLocalServer()&&mc.getCurrentServer()==null&&
                        pos.distanceToSqr(Vec3.atBottomCenterOf(START))<.001&&abs(Mth.wrapDegrees(p.getYRot()-180))<.5&&
                        mc.level.getBlockState(START.below()).is(Blocks.GRAVEL)&&p.getInventory().isEmpty(),"wrong start");
                owner=p.getUUID();audit=new CompanyAudit(N);checkpoint(.5,64.5,.032);
                log("spawn hires="+N+" feet="+pos);next(Step.DESK);
            }
            case DESK->{if(go(mc,2.34,47.35,.35)&&stopped(p))next(Step.SELLER);}
            case SELLER->{if(talk(mc))next(Step.HIRE);}
            case HIRE->{
                if(age<8||!menu(mc)||buttons(mc,JOB+"hire")!=3-hires)break;
                if(hires<N){click(mc,JOB+"hire");hires++;age=0;}
                else if(N==1){click(mc,JOB+"personal");next(Step.BLADE);}
                else{close(mc);next(Step.OPEN);}
            }
            case BLADE->{
                if(age>=10&&p.getInventory().countItem(Items.IRON_SWORD)==1&&buttons(mc,JOB+"personal")==0){
                    check(p.getMainHandItem().is(Items.IRON_SWORD),"sword not in hand");
                    close(mc);next(Step.OPEN);
                }
            }
            case OPEN->{
                if(roster(mc)){
                    check(buttons(mc,PARTY+"setOut")==1&&audit.group()==0,"no fresh party");
                    log("hires count="+hires+" sword="+(N==1));
                    photo(mc,"hires");next(Step.FOLLOW);
                }
            }
            case FOLLOW->{click(mc,PARTY+"setOut");next(Step.FORMED);}
            case FORMED->{
                if(age>=10&&buttons(mc,PARTY+"standDown")==1){
                    close(mc);next(N==3?Step.DEPART:Step.LANE);
                }
            }
            case DEPART->{if(go(mc,.5,42,.3))next(Step.LINE);}
            case LINE->{if(go(mc,.5,34,.35)&&audit.near()==N&&stopped(p))next(Step.ASSEMBLY);}
            case ASSEMBLY->{
                if(roster(mc)){
                    check(buttons(mc,PARTY+"standDown")==1&&audit.near()==3,"incomplete departure");
                    close(mc);next(Step.TURN);
                }
            }
            case TURN->{
                if(mc.screen==null&&age>8&&aim(p,p.getX(),p.getEyeY()-3,-118,.1f)){
                    check(audit.near()==3&&abs(p.getX()-.5)<.4&&p.getZ()>33&&p.getZ()<35,"wrong departure");
                    startZ=p.getZ();mc.options.keyUp.setDown(true);next(Step.STRIDE);
                }
            }
            case STRIDE->north(mc);
            case NORTH->{
                if(roster(mc)){
                    check(audit.near()==3&&buttons(mc,PARTY+"standDown")==1,"lost north party");
                    photo(mc,"north");next(Step.SOUTH);
                }
            }
            case SOUTH->{
                if(mc.screen!=null){close(mc);break;}
                if(go(mc,.5,-4.5,.4))next(Step.SQUARE);
            }
            case LANE->{if(go(mc,.95,5.5,.4))next(Step.SQUARE);}
            case SQUARE->{if(go(mc,1.8,1.8,.4))next(Step.EAST);}
            case EAST->{if(go(mc,5.5,.65,.4))next(Step.RALLY);}
            case RALLY->{if(go(mc,36,.75,.4)&&audit.near()==N)next(Step.FORK);}
            case FORK->{if(go(mc,68.6,1.95,.35))next(Step.NOTICE);}
            case NOTICE->{if(go(mc,77,.5,.4)&&audit.near()==N)next(Step.APPROACH);}
            case APPROACH->{if(go(mc,84.85,2.25,.35))next(Step.FALL_BACK);}
            case FALL_BACK->{if(go(mc,81.55,.45,.35))next(Step.CONTACT);}
            case CONTACT->clash(mc);
            case WEST->{if(go(mc,55,.55,.4))next(Step.QUIET);}
            case QUIET->{
                if(age<115||audit.near()!=N||!stopped(p))break;
                if(roster(mc)){
                    check(buttons(mc,PARTY+"standDown")==1&&audit.contact(),"no safe recall");
                    photo(mc,"stop");next(Step.STAND);
                }
            }
            case STAND->{click(mc,PARTY+"standDown");next(Step.RETIRED);}
            case RETIRED->{
                if(age>=10&&audit.clear()&&audit.group()==0&&buttons(mc,PARTY+"setOut")==1){
                    retired=true;log("retired "+audit.summary());close(mc);next(Step.CROSS);
                }
            }
            case CROSS->{if(go(mc,5.5,.5,.44))next(Step.LANE_BACK);}
            case LANE_BACK->{if(go(mc,1,4.8,.45))next(Step.FARM);}
            case FARM->{if(go(mc,2.34,46.9,.28)&&stopped(p))next(Step.RETURN);}
            case RETURN->{if(talk(mc))next(Step.STOCK);}
            case STOCK->{
                if(age<9||!menu(mc))break;
                if(N==3)click(mc,JOB+"quote");
                next(Step.SIGN);
            }
            case SIGN->{
                if(age<10||buttons(mc,JOB+"quote")!=0)break;
                check(button(mc,JOB+"quote")!=null&&buttons(mc,JOB+"departure")==1&&audit.clear()&&
                        audit.group()==0,"unavailable escort at Martin");
                if(!tradeFrame){tradeFrame=true;photo(mc,"trade");break;}
                click(mc,JOB+"departure");next(Step.CONVOY);
            }
            case CONVOY->convoy(mc);
            case END->{
                check(points==(N==3?18:15)&&walked+1e-5>=minimum,"wrong route count="+points+" walked="+walked+" floor="+minimum);
                check(shots==(N==3?6:5)&&contactFrame&&retired&&
                        audit.convoy()&&fault==null,"missing evidence");
                log("convoy ticks="+ticks+" shots="+shots+" points="+points+" minimum="+minimum+" "+audit.summary());
                audit=null;
                return "company="+N+" stride="+(N==3)+" contact=true retired=true convoy=true shots="+shots+
                        " walked="+walked+" lowest="+lowest;
            }
        }
        return null;
    }
}
