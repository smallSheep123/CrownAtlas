package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static cn.crownatlas.ShipRecord.Stage.*;
import static java.lang.Math.*;

/** Real B, menu clicks, purse and save. Only the closed QA world's middle
 * distance is staged. The final 44 m run on the real server, not in a menu. */
final class AtlasSmokeTally {
    private static AtlasSmokeTally active;
    static boolean matches(View v){
        return v.name().equals("helm_passenger")||v.name().equals("helm_freight");
    }
    static boolean drive(Minecraft mc, Mark mark){
        try{
            if(active==null){
                if(mc.player==null||mc.level==null||mc.screen!=null||!mc.player.onGround()
                        ||mc.player.position().distanceToSqr(mark.position())>.04)return false;
                active=new AtlasSmokeTally(mc,mark.view().name().equals("helm_freight"));
            }
            return active.tick(mc);
        }catch(IOException invalid){throw new UncheckedIOException(invalid);}
    }
    static boolean pending(){return active!=null;}
    static int finish(ServerPlayer p){
        var t=active;
        active=null;
        var book=VoyageBook.get(p.serverLevel());
        var v=book.find(t.ship);
        check(v!=null&&v.free()&&v.port()==7&&!book.assigned(p)&&book.coins(t.owner)==t.result
                &&t.result==t.initial+(t.freight?7:-VoyageBook.FARE)&&t.shots==(t.freight?6:5)
                &&v.revision==t.finalRev&&t.moving,"incomplete tally");
        log("TALLY_END pass=true job="+t.job+" start="+t.initial+" end="+t.result+
                " shots="+t.shots+" endpointOnly=true readOnly="+!t.freight+" ship="+t.ship);
        return t.shots;
    }

    private enum Phase { PIER, WALK, CHOOSE, SIGNED, LOADED, SAIL, MENU, LOGIN, DOCK, DUE, PAID }
    private record Account(long rev,ShipRecord.Stage stage,ShipRecord.Job job,boolean aboard,boolean mine,
                           long purse,int cargo,int delivered,int due,double progress,double left){}
    private Phase phase=Phase.PIER;
    private int age,shots;
    private boolean moving,accepted;
    private final AtlasSmokeHelm ui;
    private final boolean freight;
    private final ShipRecord.Job job;
    private final UUID owner;
    private UUID ship;
    private final Path save,marker;
    private final String world,token;
    private final long seed;
    private long initial,result,finalRev;
    private CompletableFuture<Account> pending;
    private Account view;

    private AtlasSmokeTally(Minecraft mc,boolean freight)throws IOException{
        this.freight=freight;
        job=freight?ShipRecord.Job.HAND:ShipRecord.Job.PASSAGE;
        var host=mc.getSingleplayerServer();
        check(host!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null,"local QA only");
        owner=mc.player.getUUID();world=host.getWorldData().getLevelName();
        seed=host.overworld().getSeed();
        save=host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        marker=save.resolve(".atlas-tally-"+job.name());
        token=world+owner+UUID.randomUUID();
        identity(mc,false);
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
        ui=new AtlasSmokeHelm(mc,true,false);
        log("TALLY_START world="+world+" job="+job);
    }
    private void identity(Minecraft mc,boolean marked)throws IOException{
        var root=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(world.startsWith("AtlasQA-")&&world.equals("AtlasQA-"+UUID.fromString(world.substring(8)))
                &&root.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")
                &&root.getParent().endsWith(".localbuild")&&root.toRealPath().equals(root)
                &&mc.getLevelSource().getBaseDir().toRealPath().equals(root.resolve("saves"))
                &&save.equals(root.resolve("saves").resolve(world))&&save.toRealPath().equals(save)
                &&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong QA world");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&Files.readString(marker).equals(token),
                "lost scratch marker");
    }
    private void stage(Minecraft mc)throws IOException{
        identity(mc,true);
        check(mc.player==null&&mc.level==null&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null
                &&mc.screen instanceof TitleScreen,"live save");
        var file=save.resolve("level.dat");
        var data=save.resolve("data/crownatlas_voyages_v1.dat");
        for(var path:List.of(file,data))check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&path.toRealPath().equals(path),
                "missing/redirected QA file");
        var state=NbtIo.readCompressed(file.toFile());
        var root=state.getCompound("Data");
        var player=root.getCompound("Player");
        check(world.equals(root.getString("LevelName"))&&seed==root.getCompound("WorldGenSettings").getLong("seed")
                &&owner.equals(player.getUUID("UUID")),"wrong player");
        var ledger=NbtIo.readCompressed(data.toFile());
        var ships=ledger.getCompound("data").getList("vessels",Tag.TAG_COMPOUND);
        check(ships.size()==1,"expected only one passage");
        var entry=ships.getCompound(0);
        var v=new ShipRecord(entry);
        check(v.id.equals(ship)&&owner.equals(v.customer)&&v.job==job&&v.stage==SAILING
                &&v.course.from()==8&&v.course.to()==7&&v.course.progress()>1&&v.course.progress()<55,"wrong voyage");
        if(freight)new AtlasSmokeArrival(7).prepare(entry,player);
        else{
            var pos=player.getList("Pos",Tag.TAG_DOUBLE);
            var frame=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
            double x=pos.getDouble(0),z=pos.getDouble(2);
            check(frame.covers(x,z,0)&&abs(pos.getDouble(1)-67)<.02&&v.load==0,"passenger left");
            double u=frame.u(x,z),w=frame.v(x,z);
            v.course=v.course.order(false,2,0,false);
            int ticks=0;
            while(v.remaining()>44){
                v.course=v.course.tick();v.sailingTicks++;
                check(!v.course.anchor()&&++ticks<120000,"approach stalled");
            }
            check(v.remaining()>43&&v.course.pilotage()&&v.course.speed()<0,"wrong endpoint");
            frame=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
            pos.set(0,DoubleTag.valueOf(frame.wx(u,w)));pos.set(2,DoubleTag.valueOf(frame.wz(u,w)));
            entry.merge(v.write());
        }
        check(new ShipRecord(entry).id.equals(ship),"wrong staged ship");
        for(var path:List.of(file,data)){
            var tag=path.equals(file)?state:ledger;
            var tmp=Files.createTempFile(path.getParent(),".atlas-tally-",".tmp");
            check(tmp.toRealPath().equals(tmp),"redirected scratch file");
            NbtIo.writeCompressed(tag,tmp.toFile());
            check(tag.equals(NbtIo.readCompressed(tmp.toFile())),"scratch round trip");
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }
        log("TALLY_FIXTURE endpointOnly=true remaining="+new ShipRecord(entry).remaining()+" ship="+ship);
    }
    private void next(Phase p){age=0;phase=p;log("TALLY_STEP "+p+" view="+view);}
    private void observe(Minecraft mc){
        if(pending!=null&&!pending.isDone())return;
        if(pending!=null)view=pending.join();
        var server=mc.getSingleplayerServer();
        pending=CompletableFuture.supplyAsync(()->{
            var p=server.getPlayerList().getPlayer(owner);
            check(p!=null&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.getAbilities().flying
                    &&!p.isInWaterOrBubble(),"invalid traveller");
            var book=VoyageBook.get(p.serverLevel());
            var v=book.find(ship);
            check(v!=null&&p.serverLevel().getEntity(ship) instanceof Windship,"lost ship");
            boolean deck=((Windship)p.serverLevel().getEntity(ship)).aboard(p);
            return new Account(v.revision,v.stage,v.job,deck,v.owns(p),book.coins(owner),v.load,v.delivered,
                    v.wage(),v.course.progress(),v.remaining());
        },server);
    }
    private boolean shot(Minecraft mc,String name){
        if(!ui.photo(mc,(freight?"freight_":"passenger_")+name))return false;
        shots++;return true;
    }
    private static void only(Minecraft mc,String... expected){
        check(mc.screen instanceof SailClientPanel&&!mc.isPaused(),"no live panel");
        var names=new HashSet<String>();
        for(var key:expected)names.add(SailText.get(key).getString());
        names.add(SailText.get("close").getString());
        for(var widget:mc.screen.children())if(widget instanceof Button b&&b.visible)
            check(names.remove(b.getMessage().getString()),"unexpected control "+b.getMessage().getString());
        check(names.isEmpty(),"missing controls "+names);
    }
    private boolean tick(Minecraft mc)throws IOException{
        check(++age<1900,"tally timeout "+phase+" "+view+" "+mc.screen);
        if(phase==Phase.MENU){
            if(age<15||mc.getSingleplayerServer()!=null||mc.player!=null||mc.level!=null||mc.getOverlay()!=null)return false;
            stage(mc);next(Phase.LOGIN);mc.createWorldOpenFlows().loadLevel(mc.screen,world);return false;
        }
        if(phase==Phase.LOGIN){
            if(!accepted&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt
                    &&prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identity(mc,true);
                for(var c:prompt.children())if(c instanceof Button b&&b.active&&b.visible&&b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return false;
                }
            }
            if(mc.screen!=null||mc.getOverlay()!=null||mc.player==null||mc.level==null||mc.getSingleplayerServer()==null)return false;
            identity(mc,true);
            check(owner.equals(mc.player.getUUID())&&mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
                    .toAbsolutePath().normalize().equals(save)&&SailClient.receipt()==null,"wrong player or stale receipt");
            next(Phase.DOCK);
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        mc.options.hideGui=false;mc.options.keyUp.setDown(false);
        var p=mc.player;
        Windship actor=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship s&&p.distanceToSqr(s)<400&&(ship==null||s.getUUID().equals(ship)))actor=s;
        if(actor==null)return false;
        if(ship==null)ship=actor.getUUID();
        observe(mc);
        if(view==null)return false;
        check(!p.isPassenger()&&!p.isInWaterOrBubble()&&p.getY()>65.93,"lost physical support");
        switch(phase){
            case PIER -> {
                if(age>55&&mc.level.getBlockState(SeaBerth.gate(8)).getOptionalValue(BlockStateProperties.OPEN).orElse(false)){
                    initial=view.purse();AtlasSmokeHelm.language(mc,"zh_cn");next(Phase.WALK);
                }
            }
            case WALK -> {if(ui.walk(mc,actor,-1.5,0)&&view.aboard()){ui.board(mc);next(Phase.CHOOSE);}}
            case CHOOSE -> {
                if(age>12&&mc.screen instanceof SailClientPanel&&shot(mc,"choose")){
                    check(ui.clicked(mc,freight?HAND:PASSAGE),"missing role");next(Phase.SIGNED);
                }
            }
            case SIGNED -> {
                if(age>14&&view.stage()==SIGNED&&view.mine()&&view.job()==job){
                    check(view.purse()==initial-(freight?0:VoyageBook.FARE),"fare mismatch");
                    if(!freight)only(mc,"cast","cancel");
                    if(freight)check(SailClient.receipt()==null,"charged crew");
                    else check(SailClient.receipt()!=null&&SailClient.receipt().key().equals("fareSpent"),"missing ticket receipt");
                    if(shot(mc,"signed")){
                        check(ui.clicked(mc,freight?LOAD:CAST),"missing departure action");
                        next(freight?Phase.LOADED:Phase.SAIL);
                    }
                }
            }
            case LOADED -> {
                if(age>12&&view.cargo()==1&&actor.cargo()==1){
                    check(ui.clicked(mc,CAST),"cast off refused");next(Phase.SAIL);
                }
            }
            case SAIL -> {
                if(view.stage()==SAILING&&view.progress()>2&&age>75){
                    if(!freight)only(mc);
                    check(view.mine()&&view.job()==job&&view.aboard()&&p.onGround()&&actor.aboard(p)&&!mc.isPaused(),"voyage not running");
                    if(!shot(mc,"sea"))return false;
                    ui.board(mc);check(mc.screen==null,"B left menu open");
                    identity(mc,true);
                    pending=null;view=null;
                    mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
                    next(Phase.MENU);
                }
            }
            case DOCK -> {
                if(view.stage()==SAILING&&view.left()>0&&view.left()<43)moving=true;
                if(view.stage()==ARRIVAL&&view.mine()&&view.aboard()&&actor.mooring()&&p.onGround()){
                    AtlasSmokeArrival.gates(mc.level,7,true);
                    AtlasSmokeHelm.language(mc,freight?"en_us":"zh_cn");
                    ui.board(mc);next(Phase.DUE);
                }
            }
            case DUE -> {
                if(age<14||!(mc.screen instanceof SailClientPanel))return false;
                if(view.cargo()>0){
                    only(mc,"unload");
                    if(shot(mc,"cargo")){check(ui.clicked(mc,UNLOAD),"missing unload");age=0;}
                }else{
                    only(mc,freight?"pay":"finish");
                    check(view.delivered()==(freight?1:0)&&view.due()==(freight?7:0),"wrong amount due");
                    if(shot(mc,"due")){
                        result=view.purse()+view.due();finalRev=view.rev()+1;
                        check(ui.clicked(mc,SailText.get(freight?"pay":"finish").getString()),"missing finish");
                        next(Phase.PAID);
                    }
                }
            }
            case PAID -> {
                if(age>14&&view.stage()==BERTH){
                    check(view.rev()==finalRev&&view.purse()==result,"incorrect settlement");
                    var receipt=SailClient.receipt();
                    if(freight)check(receipt!=null&&receipt.key().equals("balanceAdded")&&receipt.before()==initial
                            &&receipt.after()==result,"missing earned wages "+receipt);
                    else check(receipt==null&&"voyageDone".equals(SailClient.notice()),"false passenger wage");
                    if(shot(mc,"result")){
                        ui.board(mc);check(mc.screen==null,"tally did not close");ui.restore(mc);return true;
                    }
                }
            }
            default -> {}
        }
        return false;
    }
}
