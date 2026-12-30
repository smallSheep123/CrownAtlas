package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedVault.*;
import static java.lang.Math.*;

/** Fresh Reed Bay survival world. Walk in, use the actual crosshair, leave
 * by the side passage, quit and walk back in to try the same plinth again. */
final class AtlasSmokeReedVault implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_vault_entry","regional_vault_water",
            "regional_vault_first","regional_vault_second","regional_vault_reward",
            "regional_vault_exit","regional_vault_rejoin");
    private static final double[][] ROAD={{739.5,42.5},{739.5,95.5}};
    private static final double[][] DOWN={{739.5,100.5},{739.5,116.5},{739.5,118.5}};
    private static final double[][] RIM={{738.5,118.5},{738.5,122.5},{741.5,122.5}};
    private static final double[][] ALTAR={{741.5,126.5},{746.5,126.5}};
    private static final double[][] LATCH={{747.5,126.5},{747.5,120.5}};
    private static final double[][] OUT={{739.5,118.5},{739.5,100.5},{739.5,95.5}};
    private static final double[][] BACK={{739.5,100.5},{739.5,118.5},{747.5,118.5},{747.5,126.5},{746.5,126.5}};
    private enum Step { ROAD,ENTRY,DOWN,WET,WEST_USE,FIRST,RIM,EAST_USE,SECOND,ALTAR,TAKE,REWARD,
        LATCH,OPEN,EXIT,OUT,SAVE,TITLE,LOGIN,BACK,RETRY,REJOIN,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Thread original;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private volatile Step step=Step.ROAD;
    private volatile int clicks;
    private volatile boolean wet,first,dry,claimed,shortcut,exited,reopened,retried;
    private volatile Vec3 saved;
    private Vec3 last;
    private ListTag inventory;
    private int still,after;
    private double distance;
    private boolean crossed,returned;
    private int age,waypoint,aimed;
    private boolean pending,accepted;

    AtlasSmokeReedVault(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        original=p.serverLevel().getServer().getRunningThread();
        marker=save.resolve(".atlas-reed-vault");
        token=scratch+" "+owner+" "+UUID.randomUUID();
        check(FirstStop.REED.feet().equals(p.blockPosition())&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500,"unexpected Reed Bay start");
        last=p.position();host(p,false);
    }
    @Override public List<String> frames(){return SHOTS;}
    private void host(ServerPlayer p,boolean back){
        var level=p.serverLevel();var s=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==back&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&level==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.REED&&
                owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"wrong vault host");
    }
    private static boolean hasSword(Player p){
        var sword=p.getInventory().getItem(0);
        return sword.is(Items.IRON_SWORD)&&sword.getCount()==1&&p.getInventory().countItem(Items.IRON_SWORD)==1&&
                sword.hasCustomHoverName()&&sword.getHoverName().getContents() instanceof TranslatableContents title&&
                title.getKey().equals("journey.crownatlas.reed.loot")&&sword.getTag()!=null&&
                sword.getTag().getString("crownatlas:relic").equals("reed_warden");
    }
    private static boolean lever(Level l,BlockPos at,boolean powered){
        var state=l.getBlockState(at);
        return state.is(Blocks.LEVER)&&state.getValue(LeverBlock.POWERED)==powered;
    }
    private static boolean all(Level l,List<BlockPos> points,Block type){
        for(var at:points)if(!l.hasChunkAt(at)||!l.getBlockState(at).is(type))return false;
        return !points.isEmpty();
    }
    private static boolean wetRoom(Level l,boolean west){
        return lever(l,WEST,west)&&lever(l,EAST,false)&&lever(l,RETURN,false)&&
                all(l,WATER,Blocks.WATER)&&all(l,GATE,Blocks.WAXED_OXIDIZED_CUT_COPPER)&&
                all(l,SHORTCUT,Blocks.WAXED_OXIDIZED_CUT_COPPER);
    }
    private static boolean openRoom(Level l,boolean side){
        return lever(l,WEST,true)&&lever(l,EAST,true)&&lever(l,RETURN,side)&&
                all(l,WATER,Blocks.MOSSY_STONE_BRICKS)&&all(l,GATE,Blocks.AIR)&&
                all(l,SHORTCUT,side?Blocks.AIR:Blocks.WAXED_OXIDIZED_CUT_COPPER);
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.TITLE||step==Step.LOGIN||p.isRemoved())return;
        var l=p.serverLevel();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&!p.isInWall(),"unsafe vault walk "+p.position());
        var delta=p.position().subtract(last);
        check(delta.horizontalDistance()<1.4&&abs(delta.y)<1.4,"vault jump "+last+" -> "+p.position());
        distance+=delta.horizontalDistance();last=p.position();
        if(!wet&&last.z<115)return;
        if(!l.hasChunkAt(RELIC)||!l.hasChunkAt(WEST))return;
        // Observe the generated room and the actual reward. No dependence
        // on how the server stores sluice progress or records claimants.
        boolean arrived=step.ordinal()>=Step.BACK.ordinal();
        if(!wet){
            check(clicks==0&&wetRoom(l,false)&&l.getBlockState(SIGNATURE).is(Blocks.CRYING_OBSIDIAN)&&
                    l.getBlockState(RELIC).is(Blocks.LODESTONE),"vault not pristine at first sight");
            wet=true;log("VAULT_WATER wet=true cells="+WATER.size()+" gate=closed at="+last);
        }
        if(!first&&clicks==1&&wetRoom(l,true)){
            first=true;log("VAULT_WEST wet=true gate=closed");
        }
        if(!dry&&all(l,GATE,Blocks.AIR)){
            check(first&&clicks==2&&openRoom(l,false),"wrong sluice order or undrained room");
            dry=true;log("VAULT_EAST dry=true gate=open");
        }
        if(!claimed&&!p.getInventory().isEmpty()){
            check(dry&&clicks==3&&hasSword(p),"wrong or premature vault reward");
            inventory=p.getInventory().save(new ListTag());
            check(inventory.size()==1,"unexpected extra reward");
            claimed=true;log("VAULT_REWARD id=reed_warden swords=1");
        }
        if(!shortcut&&all(l,SHORTCUT,Blocks.AIR)){
            check(claimed&&clicks==4&&openRoom(l,true),"outside shortcut or unlatched too early");
            shortcut=true;log("VAULT_LATCH open=true inside="+last);
        }
        if(shortcut){
            check(openRoom(l,true)&&hasSword(p),"lost vault progress "+step);
            if(abs(last.x-745.5)<.46&&abs(last.z-118.5)<.47&&abs(last.y-60)<.25){
                if(arrived)returned=true;else crossed=true;
            }
            if(crossed&&!exited&&last.z<97&&last.y>69){
                exited=true;log("VAULT_OUTSIDE shortcut=true feet="+last);
            }
        }
        if(step==Step.SAVE&&saved==null){
            still=p.onGround()&&delta.lengthSqr()<.00004?still+1:0;
            if(still>=10){
                host(p,false);
                check(exited&&inventory.equals(p.getInventory().save(new ListTag())),"changed before exit");
                saved=last;
            }
        }
        if(arrived&&!reopened){
            host(p,true);
            check(shortcut&&saved.distanceToSqr(last)<.04&&inventory.equals(p.getInventory().save(new ListTag())),
                    "changed vault login");
            log("VAULT_LOGIN world="+scratch+" dry=true claimed=true shortcut=true swords=1 feet="+last);
            reopened=true;
        }
        if(clicks==5&&++after>=24&&!retried){
            check(returned&&reopened&&inventory.equals(p.getInventory().save(new ListTag()))&&
                    l.getBlockState(RELIC).is(Blocks.LODESTONE),"second visit changed loot");
            retried=true;
        }
    }

    // Only reopen the freshly marked disposable save. Read the exact
    // inventory on disk before a new server can reconstruct the level.
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong vault scratch folder");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"wrong vault marker");
    }
    private void reload(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            if(saved==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||!mc.player.onGround())return;
            check(s!=null&&s.getRunningThread()==original&&mc.level!=null&&mc.isLocalServer()&&
                    mc.getCurrentServer()==null&&saved.distanceToSqr(mc.player.position())<.04,"wrong vault logout");
            identify(mc,false);Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);identify(mc,true);
            next();mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||original.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"missing vault title screen");
            identify(mc,true);
            try(var paths=Files.walk(save)){
                for(var file:(Iterable<Path>)paths::iterator)check(file.equals(file.toRealPath())&&
                        (Files.isDirectory(file,LinkOption.NOFOLLOW_LINKS)||Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)),
                        "redirected vault path");
            }
            check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                    !DirectoryLock.isLocked(save),"vault still saving");
            var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
            var player=world.getCompound("Player");var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            check(world.getString("LevelName").equals(scratch)&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                    owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                    saved.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                    inventory.equals(player.getList("Inventory",Tag.TAG_COMPOUND)),"wrong vault disk state");
            log("VAULT_DISK world="+scratch+" swords=1 feet="+saved);
            next();mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
        }else{
            if(!accepted&&s==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt&&
                    prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identify(mc,true);
                for(var child:prompt.children())if(child instanceof Button b&&b.visible&&b.active&&
                        b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return;
                }
            }
            if(s==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                    !mc.player.onGround()||mc.player.tickCount<15)return;
            identify(mc,true);
            check(s.getRunningThread()!=original&&mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&
                    saved.distanceToSqr(mc.player.position())<.04&&hasSword(mc.player),"changed vault client");
            next();
        }
    }
    private void next(){age=aimed=waypoint=0;step=Step.values()[step.ordinal()+1];}
    private void go(Minecraft mc,double[][] route){
        var to=route[waypoint];
        if(walk.go(mc,to[0],to[1],.27)&&mc.player.onGround()&&++waypoint==route.length)next();
        else if(step==Step.ROAD&&mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
    }
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> capture,int index,boolean ready){
        if(!pending){
            aimed=ready?aimed+1:0;
            if(aimed<3)return;
        }
        pending=!capture.test(mc,SHOTS.get(index));
        if(!pending)next();
    }
    private boolean look(Minecraft mc,BlockPos pos){
        var shape=mc.level.getBlockState(pos).getShape(mc.level,pos);
        if(shape.isEmpty())return false;
        var c=shape.bounds().getCenter();
        return walk.face(mc,pos.getX()+c.x,pos.getY()+c.y,pos.getZ()+c.z);
    }
    private void use(Minecraft mc,BlockPos pos){
        if(!mc.player.getMainHandItem().isEmpty()){
            if(age%10==1)KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
            return;
        }
        if(!look(mc,pos)||!mc.player.onGround()||!(mc.hitResult instanceof BlockHitResult hit)||
                hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(pos))return;
        log("VAULT_USE index="+(++clicks)+" step="+step+" at="+pos+" face="+hit.getDirection()+
                " feet="+mc.player.position());
        KeyMapping.click(mc.options.keyUse.getKey());next();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(++age<2200,"vault timeout "+step+" screen="+mc.screen);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{reload(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(mc.screen==null,"unexpected vault menu "+mc.screen);
        if(age%200==0)log("VAULT_WAIT step="+step+" waypoint="+waypoint+" at="+mc.player.position()+
                " hit="+mc.hitResult+" wet="+wet+" west="+first+" dry="+dry+" claimed="+claimed+
                " shortcut="+shortcut+" clicks="+clicks+" rejoined="+reopened);
        switch(step){
            case ROAD->go(mc,ROAD);
            case ENTRY->shot(mc,capture,0,walk.face(mc,739.5,71.9,101.5));
            case DOWN->go(mc,DOWN);
            case WET->shot(mc,capture,1,walk.face(mc,741.5,59.7,120)&&wet&&wetRoom(mc.level,false));
            case WEST_USE->use(mc,WEST);
            case FIRST->shot(mc,capture,2,look(mc,WEST)&&first&&wetRoom(mc.level,true));
            case RIM->go(mc,RIM);
            case EAST_USE->use(mc,EAST);
            case SECOND->shot(mc,capture,3,walk.face(mc,741.5,61,125)&&dry&&openRoom(mc.level,false));
            case ALTAR->go(mc,ALTAR);
            case TAKE->use(mc,RELIC);
            case REWARD->shot(mc,capture,4,look(mc,RELIC)&&claimed&&hasSword(mc.player)&&age>=12);
            case LATCH->go(mc,LATCH);
            case OPEN->use(mc,RETURN);
            case EXIT->{
                if(shortcut&&openRoom(mc.level,true)&&walk.go(mc,747.5,118.5,.27))
                    shot(mc,capture,5,walk.face(mc,745.5,61.2,118.5)&&hasSword(mc.player));
            }
            case OUT->go(mc,OUT);
            case BACK->{if(reopened)go(mc,BACK);}
            case RETRY->use(mc,RELIC);
            case REJOIN->shot(mc,capture,6,look(mc,RELIC)&&retried&&hasSword(mc.player)&&openRoom(mc.level,true));
            case DONE->{return age>=6;}
            default->throw new IllegalStateException("unexpected reload state");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        check(step==Step.DONE&&!pending&&clicks==5&&wet&&first&&dry&&claimed&&shortcut&&crossed&&exited&&
                reopened&&returned&&retried&&distance>155&&hasSword(p)&&inventory.equals(p.getInventory().save(new ListTag()))&&
                openRoom(p.serverLevel(),true),"incomplete vault walk "+distance);
        log("REGIONAL_VAULT_OK wet=true dry=true claimed=true shortcut=true rejoin=true swords=1 clicks=5"+
                " retry=true walked="+distance+" feet="+last);
    }
}
