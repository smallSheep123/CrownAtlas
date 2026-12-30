package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.EntityHitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Real client input from the Salt Cliff berth. The server is observed only:
 * no order calls, fake packets, forced positions or writes to voyage data. */
final class AtlasSmokeHelm {
    private static AtlasSmokeHelm run;
    private static AtlasSmokeQuayRelease quay;
    private static volatile UUID previousShip;
    private String surveyView;
    private AtlasSmokeShoal shoal;
    private AtlasSmokeShoalSignal signal;
    static boolean matches(View view){
        if(view.name().equals("helm_signal"))return true;
        if(view.name().equals("helm_shoal"))return true;
        return view.name().equals("quay_release")||view.name().equals("helm_salt")||view.name().equals("helm_posts")||view.name().equals("helm_abandon")
                ||view.name().equals("helm_bindings")||view.name().equals("helm_handoff")||AtlasSmokeTally.matches(view);
    }
    static boolean drive(Minecraft mc,Mark mark){
        if(AtlasSmokeTally.matches(mark.view()))return AtlasSmokeTally.drive(mc,mark);
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(mark.view().name().equals("quay_release")){
            if(quay==null){
                if(mc.screen!=null||!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
                quay=new AtlasSmokeQuayRelease(mc,previousShip);
            }
            try{return quay.tick(mc);}
            catch(RuntimeException failure){quay.restore(mc);throw failure;}
        }
        if(run==null){
            if(mc.screen!=null||!mc.player.onGround()||mc.player.position().distanceToSqr(mark.position())>.04)return false;
            var name=mark.view().name();
            run=new AtlasSmokeHelm(mc,name.equals("helm_posts")||name.equals("helm_abandon"),name.equals("helm_abandon"));
            run.surveyView=name;
            if(name.equals("helm_bindings"))run.rebind();
            run.handoff=name.equals("helm_handoff");
            if(name.equals("helm_shoal"))run.shoal=new AtlasSmokeShoal();
            if(name.equals("helm_signal"))run.signal=new AtlasSmokeShoalSignal();
        }
        try{return run.tick(mc);}
        catch(RuntimeException failure){
            run.restore(mc);
            throw failure;
        }
    }
    static int arrive(ServerPlayer p){
        if(AtlasSmokeTally.pending())return AtlasSmokeTally.finish(p);
        if(quay!=null){var test=quay;quay=null;return test.verify(p);}
        var sample=run;
        run=null;
        return sample.finish(p);
    }
    private enum Phase { PIER,BOARD,HUD,CHINESE,ENGLISH,SIGNED,LOADED,DEPART,WALK,PILOT,HELM,SHOAL,
        PANEL_EN,PANEL_ZH,TURN_RIGHT,CENTER_RIGHT,TURN_LEFT,CENTER_LEFT,HALF_SAIL,FULL_SAIL,
        STEERING,RETURN,END,CARGO_WALK,CARGO_AIM,CARGO_ACK,RIG_WALK,RIG_AIM,RIG_ACK,
        HOLDING,WHEEL_RELEASE,RELEASE_ACK,STILL,CONTINUE,PILOT_MOVES,RETAKE,FURLED,WALK_OFF,
        BOW_WALK,BOW_AIM,BOW_ACK,NPC_AIM,NPC_TALK,WHEEL_AIM,WHEEL_ACK,FARE,REFUND,
        OFFER,DOUBLE_CLICK,BACK,ARM,DISMISS,REOPEN,CONFIRM,FORFEIT,REBOOK,REBOOK_REFUND }
    private record Snapshot(long revision,ShipRecord.Stage stage,ShipRecord.Job job,int cargo,int stations,long balance,
                            VesselCourse course,boolean aboard,boolean owner,boolean previous){}
    private Phase phase=Phase.PIER;
    private final String language;
    private final boolean hidden;
    private final boolean posts;
    private final boolean abandon;
    private final double scale;
    private final UUID player;
    private UUID ship;
    private CompletableFuture<Snapshot> query;
    private Snapshot reading;
    private CompletableFuture<Boolean> saving;
    private int ticks,since,shots,clicks,orders,stuck,opened,uses;
    private int offerX,offerY;
    private long revision,purse;
    private float bow;
    private boolean turned;
    private boolean handoff;
    private int returned;
    private VesselCourse stopped;
    private double peak;
    private Vec3 previous;

    AtlasSmokeHelm(Minecraft mc,boolean posts,boolean abandon){
        this.posts=posts;
        this.abandon=abandon;
        if(abandon)check(previousShip!=null,"helm_abandon follows helm_posts");
        else previousShip=null;
        scale=mc.getWindow().getGuiScale();
        if(posts)mc.getWindow().setGuiScale(min(mc.getWindow().getWidth()/320.0,mc.getWindow().getHeight()/180.0));
        language=mc.getLanguageManager().getSelected();
        hidden=mc.options.hideGui;
        player=mc.player.getUUID();
        previous=mc.player.position();
        log("HELM_START at="+previous+" language="+language+" posts="+posts+" gui="+
                mc.getWindow().getGuiScaledWidth()+"x"+mc.getWindow().getGuiScaledHeight());
    }
    private void next(Phase p){
        phase=p;since=ticks;stuck=0;
        log("HELM_STEP "+p+" tick="+ticks+" revision="+revision);
    }
    private record Binding(KeyMapping key,KeyModifier modifier,InputConstants.Key code){
        static Binding install(KeyMapping key,KeyModifier modifier,int code){
            var old=new Binding(key,key.getKeyModifier(),key.getKey());
            key.setKeyModifierAndCode(modifier,InputConstants.Type.KEYSYM.getOrCreate(code));
            return old;
        }
        void reset(){key.setKeyModifierAndCode(modifier,code);}
    }
    private Binding[] bindings;
    private void rebind(){
        bindings=new Binding[]{Binding.install(SailClient.Keys.PORT,KeyModifier.CONTROL,GLFW_KEY_J),
                Binding.install(SailClient.Keys.STARBOARD,KeyModifier.ALT,GLFW_KEY_L),
                Binding.install(SailClient.Keys.HOIST,KeyModifier.NONE,GLFW_KEY_I),
                Binding.install(SailClient.Keys.LOWER,KeyModifier.NONE,GLFW_KEY_K)};
        KeyMapping.resetMapping();
        log("HELM_BINDINGS "+SailClient.Keys.hint().getString());
    }
    void key(Minecraft mc,int key,int action){
        int mods=0;
        if(bindings!=null)switch(key){
            case GLFW_KEY_LEFT -> {key=GLFW_KEY_J;mods=GLFW_MOD_CONTROL;}
            case GLFW_KEY_RIGHT -> {key=GLFW_KEY_L;mods=GLFW_MOD_ALT;}
            case GLFW_KEY_UP -> key=GLFW_KEY_I;
            case GLFW_KEY_DOWN -> key=GLFW_KEY_K;
        }
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(),key,glfwGetKeyScancode(key),action,mods);
    }
    void board(Minecraft mc){
        if(mc.screen==null)opened++;
        key(mc,GLFW_KEY_B,GLFW_PRESS);
        key(mc,GLFW_KEY_B,GLFW_RELEASE);
    }
    static void language(Minecraft mc,String id){
        var languages=mc.getLanguageManager();
        if(id.equals(languages.getSelected()))return;
        languages.setSelected(id);
        languages.onResourceManagerReload(mc.getResourceManager());
        String caption=SailText.get("openChart").getString();
        check(!caption.startsWith("journey.")&&caption.codePoints().anyMatch(cp->cp>255)==id.equals("zh_cn"),
                "untranslated board "+id+" "+caption);
    }
    void restore(Minecraft mc){
        mc.options.keyUp.setDown(false);
        mc.options.keyUse.setDown(false);
        if(shoal!=null)AtlasSmokeSounding.release(mc);
        if(posts)mc.getWindow().setGuiScale(scale);
        mc.options.hideGui=hidden;
        for(int k=GLFW_KEY_RIGHT;k<=GLFW_KEY_UP;k++)key(mc,k,GLFW_RELEASE);
        if(bindings!=null){
            for(var binding:bindings)binding.reset();
            KeyMapping.resetMapping();
        }
        language(mc,language);
    }
    private void observe(Minecraft mc){
        if(query!=null&&!query.isDone())return;
        if(query!=null)reading=query.join();
        var server=mc.getSingleplayerServer();
        query=CompletableFuture.supplyAsync(()->{
            var p=server.getPlayerList().getPlayer(player);
            check(p!=null&&p.isAlive()&&!p.isInWaterOrBubble()&&!p.isPassenger()
                    &&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.getAbilities().flying,"invalid server traveller");
            var level=p.serverLevel();
            var body=level.getEntity(ship);
            var book=VoyageBook.get(level);
            var v=book.find(ship);
            check(body instanceof Windship&&v!=null,"missing server vessel");
            boolean aboard=((Windship)body).aboard(p);
            if(v.onDuty())check(aboard&&v.owns(p)&&v.load==1&&v.job==ShipRecord.Job.CAPTAIN,"contract or deck lost");
            var old=abandon?book.find(previousShip):null;
            if(old!=null)check(!ship.equals(previousShip)&&old.onDuty()&&old.owns(p)&&old.load==1&&old.work==9&&
                    p.distanceToSqr(old.course.x(),67,old.course.z())>104*104,"wrong outstanding passage");
            return new Snapshot(v.revision,v.stage,v.job,v.load,v.stations,book.coins(player),v.course,aboard,v.owns(p),old!=null);
        },server);
    }
    boolean clicked(Minecraft mc,SailOrder order){
        return clicked(mc,SailText.action(order).getString());
    }
    boolean clicked(Minecraft mc,String text){
        if(!(mc.screen instanceof SailClientPanel board))return false;
        check(!board.isPauseScreen()&&!mc.isPaused(),"board paused the voyage");
        for(var child:board.children())if(child instanceof Button b)
            check(b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=board.width&&b.getY()+b.getHeight()<=board.height,
                    "button outside board "+b.getMessage().getString());
        for(var child:board.children())if(child instanceof Button button&&button.active&&button.visible
                &&text.equals(button.getMessage().getString())){
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            if(phase==Phase.OFFER){offerX=x;offerY=y;}
            if(phase==Phase.ARM||phase==Phase.REOPEN||phase==Phase.DOUBLE_CLICK)
                check(x==offerX&&y==offerY,"same point should never confirm");
            if(phase==Phase.CONFIRM)check(x<offerX&&y==offerY,"confirmation did not move");
            check(board.mouseClicked(x,y,0),"button refused "+text);
            board.mouseReleased(x,y,0);
            clicks++;
            log("HELM_CLICK "+phase+" label="+text+" at="+x+","+y);
            return true;
        }
        return false;
    }
    private boolean accepted(){
        if(reading.revision()==revision)return false;
        check(reading.revision()==revision+1,"duplicate order "+phase+" "+revision+" -> "+reading.revision());
        revision++;
        orders++;
        return true;
    }
    boolean photo(Minecraft mc,String label){
        String name=AtlasSmokeSeries.photo(surveyView,label);
        if(saving==null){
            var directory=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=directory.resolve("atlas-helm_"+name+".png");
            check(!Files.isSymbolicLink(directory)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing shot "+file);
            var task=new CompletableFuture<Boolean>();
            saving=task;
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->task.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!saving.isDone())return false;
        check(saving.join(),"screenshot failed "+name);
        shots++;saving=null;
        log("HELM_SHOT "+name+" screen="+mc.screen);
        return true;
    }
    private static void face(Minecraft mc,float yaw,float pitch){
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(pitch);
    }
    private static void aim(Minecraft mc,Windship vessel,double u,double height,double v){
        var f=vessel.frame();var p=mc.player;
        double dx=f.wx(u,v)-p.getX(),dz=f.wz(u,v)-p.getZ();
        face(mc,(float)toDegrees(atan2(-dx,dz)),(float)toDegrees(atan2(p.getEyeY()-vessel.getY()-height,hypot(dx,dz))));
    }
    private void use(Minecraft mc,Windship vessel,int age,SailOrder order,double x,double y,double z,Phase after){
        aim(mc,vessel,x,y,z);
        if(age>=10&&SailClientPosts.aimed()==order&&photo(mc,"post_"+order.name().toLowerCase(java.util.Locale.ROOT))){
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
            uses++;
            log("HELM_USE "+order+" key="+mc.options.keyUse.getTranslatedKeyMessage().getString());
            next(after);
        }
        if(age==45)log("HELM_AIM wanted="+order+" actual="+SailClientPosts.aimed()+" hit="+mc.hitResult+
                " u="+vessel.frame().u(mc.player.getX(),mc.player.getZ())+" v="+vessel.frame().v(mc.player.getX(),mc.player.getZ()));
    }
    boolean walk(Minecraft mc,Windship vessel,double u,double v){
        var p=mc.player;
        var frame=vessel.frame();
        double dx=frame.wx(u,v)-p.getX(),dz=frame.wz(u,v)-p.getZ();
        if(hypot(dx,dz)<.34)return true;
        face(mc,(float)toDegrees(atan2(-dx,dz)),9);
        mc.options.keyUp.setDown(true);
        stuck=p.horizontalCollision?stuck+1:0;
        check(stuck<50,"walk blocked "+phase+" "+p.position());
        return false;
    }
    private boolean tick(Minecraft mc){
        mc.options.hideGui=false;
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        int age=++ticks-since;
        var p=mc.player;
        peak=max(peak,p.position().subtract(previous).horizontalDistance());previous=p.position();
        check(age<(phase==Phase.PILOT||phase==Phase.SHOAL?2100:500),"timeout "+phase+" screen="+mc.screen+" server="+reading+" feet="+previous);
        check(!p.isInWaterOrBubble()&&p.getY()>65.94&&!p.isPassenger()&&peak<1.55,"lost footing "+previous+" step="+peak);
        if(mc.screen!=null)check((mc.screen instanceof SailClientPanel||
                phase==Phase.NPC_TALK&&mc.screen instanceof TravellerClient.Conversation)&&!mc.isPaused(),"unexpected screen "+mc.screen);
        Windship vessel=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship target&&target.distanceToSqr(p)<40*40){
            check(vessel==null,"multiple hulls");vessel=target;
        }
        if(vessel==null){check(ship==null,"ship disappeared");return false;}
        if(ship==null)ship=vessel.getUUID();
        check(ship.equals(vessel.getUUID()),"different ship");
        observe(mc);
        if(reading==null)return false;
        var c=reading.course();
        switch(phase){
            case PIER -> {
                var gate=mc.level.getBlockState(SeaBerth.gate(6));
                if(age>60&&gate.is(Blocks.SPRUCE_FENCE_GATE)&&gate.getValue(BlockStateProperties.OPEN)){
                    check(reading.stage()==ShipRecord.Stage.BERTH,"fresh berth required");
                    if(abandon)check(reading.previous(),"previous voyage missing");
                    revision=reading.revision();
                    language(mc,"zh_cn");
                    next(Phase.BOARD);
                }
            }
            case BOARD -> {if(walk(mc,vessel,-1.5,0))next(Phase.HUD);}
            case HUD -> {
                face(mc,vessel.getYRot(),-5);
                if(age>20&&reading.aboard()&&vessel.aboard(p)&&photo(mc,abandon?"abandon_aboard":"aboard")){
                    board(mc);next(abandon?Phase.OFFER:Phase.CHINESE);
                }
            }
            case OFFER -> {
                if(age>12&&mc.screen instanceof SailClientPanel&&photo(mc,"abandon_info_zh")){
                    purse=reading.balance();
                    check(SailClient.receipt()==null&&clicked(mc,SailText.get("abandon").getString()),"missing lost-ship offer");
                    next(Phase.DOUBLE_CLICK);
                }
            }
            case DOUBLE_CLICK -> {
                if(age>12&&photo(mc,"abandon_confirm_zh")){
                    check(clicked(mc,SailText.get("cancelAbandon").getString())&&mc.screen==null,"failed to keep passage");
                    next(Phase.BACK);
                }
            }
            case BACK,DISMISS -> {
                if(age>12){
                    check(reading.previous()&&reading.revision()==revision&&reading.balance()==purse,"cancel altered ledger");
                    if(phase==Phase.DISMISS)language(mc,"en_us");
                    board(mc);
                    next(phase==Phase.BACK?Phase.ARM:Phase.REOPEN);
                }
            }
            case ARM,REOPEN -> {
                if(age>12&&mc.screen instanceof SailClientPanel){
                    check(clicked(mc,SailText.get("abandon").getString()),"reopen inherited stale confirmation");
                    if(phase==Phase.ARM){
                        board(mc);check(mc.screen==null,"B failed to dismiss confirmation");
                        next(Phase.DISMISS);
                    }else next(Phase.CONFIRM);
                }
            }
            case CONFIRM -> {
                if(age>15&&photo(mc,"abandon_confirm_en")){
                    check(reading.previous()&&reading.revision()==revision&&clicked(mc,SailText.get("abandon").getString()),
                            "explicit confirmation missing");
                    next(Phase.FORFEIT);
                }
            }
            case FORFEIT -> {
                if(age>12&&!reading.previous()&&"lostContract".equals(SailClient.notice())&&photo(mc,"abandon_done_en")){
                    check(accepted()&&reading.balance()==purse&&SailClient.receipt()==null,"forfeit awarded money");
                    check(clicked(mc,PASSAGE),"cannot rebook");
                    next(Phase.REBOOK);
                }
            }
            case REBOOK -> {
                if(age>12&&reading.owner()&&reading.job()==ShipRecord.Job.PASSAGE&&reading.stage()==ShipRecord.Stage.SIGNED){
                    check(accepted()&&reading.balance()==purse-VoyageBook.FARE&&clicked(mc,CANCEL),"rebook failed");
                    next(Phase.REBOOK_REFUND);
                }
            }
            case REBOOK_REFUND -> {
                if(age>12&&reading.stage()==ShipRecord.Stage.BERTH&&accepted()){
                    check(reading.balance()==purse&&SailClient.receipt()!=null&&SailClient.receipt().key().equals("refund"),
                            "new passage failed to refund");
                    board(mc);
                    check(mc.screen==null,"left menu open");
                    restore(mc);return true;
                }
            }
            case CHINESE -> {
                if(mc.screen instanceof SailClientPanel&&age>12&&photo(mc,"board_zh")){
                    if(posts){
                        purse=reading.balance();
                        check(SailClient.receipt()==null&&clicked(mc,PASSAGE),"unconfirmed fare");
                        next(Phase.FARE);
                    }else {language(mc,"en_us");next(Phase.ENGLISH);}
                }
            }
            case FARE -> {
                if(age>12&&reading.stage()==ShipRecord.Stage.SIGNED&&reading.job()==ShipRecord.Job.PASSAGE){
                    var receipt=SailClient.receipt();
                    check(reading.balance()==purse-VoyageBook.FARE&&receipt!=null&&receipt.key().equals("fareSpent")
                            &&receipt.before()==purse&&receipt.after()==reading.balance(),"fare mismatch "+receipt);
                    if(photo(mc,"fare_zh")){
                        language(mc,"en_us");
                        check(accepted()&&clicked(mc,CANCEL),"ticket could not be cancelled");
                        next(Phase.REFUND);
                    }
                }
            }
            case REFUND -> {
                if(age>12&&reading.stage()==ShipRecord.Stage.BERTH){
                    var receipt=SailClient.receipt();
                    check(reading.balance()==purse&&receipt!=null&&receipt.key().equals("refund")
                            &&receipt.before()==purse-VoyageBook.FARE&&receipt.after()==purse,"refund mismatch "+receipt);
                    if(photo(mc,"refund_en")){
                        check(accepted(),"no refund");
                        log("HELM_RECEIPT fare="+VoyageBook.FARE+" restored="+purse);
                        next(Phase.ENGLISH);
                    }
                }
            }
            case ENGLISH -> {
                if(age>12&&SailClient.receipt()==null&&photo(mc,"board_en")){
                    check(clicked(mc,CAPTAIN),"captain contract missing");next(Phase.SIGNED);
                }
            }
            case SIGNED -> {
                if(age>9&&reading.stage()==ShipRecord.Stage.SIGNED&&reading.owner()&&reading.job()==ShipRecord.Job.CAPTAIN){
                    if(posts){check(accepted(),"signed");board(mc);next(Phase.CARGO_WALK);}
                    else if(clicked(mc,LOAD)){check(accepted(),"contract revision");next(Phase.LOADED);}
                }
            }
            case CARGO_WALK -> {if(mc.screen==null&&walk(mc,vessel,1.18,-3.55))next(Phase.CARGO_AIM);}
            case CARGO_AIM -> use(mc,vessel,age,LOAD,3,.03,-4,Phase.CARGO_ACK);
            case CARGO_ACK -> {
                if(age>12){mc.options.keyUse.setDown(false);if(reading.cargo()==1){board(mc);next(Phase.LOADED);}}
            }
            case LOADED -> {
                if(age>12&&reading.cargo()==1&&vessel.cargo()==1&&photo(mc,"cargo_en")){
                    check(accepted()&&clicked(mc,CAST),"cast-off missing");next(Phase.DEPART);
                }
            }
            case DEPART -> {
                if(age>20&&reading.stage()==ShipRecord.Stage.SAILING&&c.progress()>.1){
                    check(accepted()&&mc.screen instanceof SailClientPanel,"clock did not advance with the board open");
                    board(mc);next(posts?Phase.RIG_WALK:Phase.WALK);
                }
            }
            case RIG_WALK -> {if(mc.screen==null&&walk(mc,vessel,-1.44,5.8))next(Phase.RIG_AIM);}
            case RIG_AIM -> use(mc,vessel,age,REPAIR,0,2.31,5,Phase.RIG_ACK);
            case RIG_ACK -> {
                if(age>10){
                    mc.options.keyUse.setDown(false);
                    if((reading.stations()&2)!=0&&accepted()){language(mc,"zh_cn");next(Phase.BOW_WALK);}
                }
            }
            case BOW_WALK -> {if(walk(mc,vessel,-1.51,7.8))next(Phase.BOW_AIM);}
            case BOW_AIM -> use(mc,vessel,age,LOOKOUT,0,.03,8,Phase.BOW_ACK);
            case BOW_ACK -> {
                if(age>10){
                    mc.options.keyUse.setDown(false);
                    if(reading.stations()==3&&accepted())next(Phase.WALK);
                }
            }
            case WALK -> {if(mc.screen==null&&walk(mc,vessel,-1.5,-7.5))next(Phase.PILOT);}
            case PILOT -> {
                face(mc,vessel.getYRot(),-4);
                if(signal!=null){
                    if(c.progress()<210)break;
                    if(purse==0)purse=reading.balance();
                    if(signal.tick(mc,vessel,c,this)){restore(mc);return true;}
                    break;
                }
                if(shoal!=null){
                    if(c.progress()>248){language(mc,"zh_cn");purse=reading.balance();next(Phase.SHOAL);}
                    break;
                }
                if(c.progress()>137&&!c.pilotage()){
                    if(posts)next(Phase.NPC_AIM);
                    else {board(mc);next(Phase.HELM);}
                }
            }
            case SHOAL -> {
                if(shoal.tick(mc,vessel,c,this)){
                    restore(mc);return true;
                }
            }
            case NPC_AIM -> {
                // Crew have their own vanilla network interpolation. Aim at
                // the actor we can see, never the nominal location of a post.
                for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer npc&&
                        npc.role()==Wayfarer.Role.PILOT&&npc.distanceToSqr(p)<16*16){
                    var f=vessel.frame();
                    aim(mc,vessel,f.u(npc.getX(),npc.getZ()),1.38,f.v(npc.getX(),npc.getZ()));
                    if(age%40==0)log("HELM_PILOT distance="+npc.distanceTo(p)+" pilot="+npc.position()+
                            " player="+p.position()+" hit="+mc.hitResult);
                    break;
                }
                if(age>10&&mc.hitResult instanceof EntityHitResult target&&target.getEntity() instanceof Wayfarer npc
                        &&npc.role()==Wayfarer.Role.PILOT&&SailClientPosts.aimed()==null){
                    KeyMapping.click(mc.options.keyUse.getKey());
                    next(Phase.NPC_TALK);
                }
            }
            case NPC_TALK -> {
                if(age>10&&mc.screen instanceof TravellerClient.Conversation){
                    check(!c.manual()&&reading.revision()==revision,"talk changed helm authority");
                    mc.screen.onClose();next(Phase.WHEEL_AIM);
                }
            }
            case WHEEL_AIM -> use(mc,vessel,age,HELM,-.52,1.34,-8.05,Phase.WHEEL_ACK);
            case WHEEL_ACK -> {
                if(age>10){
                    mc.options.keyUse.setDown(false);
                    if(c.manual()){language(mc,"en_us");board(mc);next(Phase.PANEL_EN);}
                }
            }
            case HELM -> {if(age>9&&clicked(mc,HELM))next(Phase.PANEL_EN);}
            case PANEL_EN -> {
                if(age>12&&c.manual()&&photo(mc,"helm_en")){
                    check(accepted(),"no helm authority");
                    language(mc,"zh_cn");next(Phase.PANEL_ZH);
                }
            }
            case PANEL_ZH -> {
                if(bindings!=null){
                    if(age==3)key(mc,GLFW_KEY_L,GLFW_PRESS);
                    if(age==7)key(mc,GLFW_KEY_L,GLFW_RELEASE);
                    check(c.rudder()==0&&reading.revision()==revision,"bare key bypassed modifier");
                }
                if(age>12&&photo(mc,"helm_zh")){
                    check(mc.screen instanceof SailClientPanel,"helm panel closed");
                    bow=c.yaw();key(mc,GLFW_KEY_RIGHT,GLFW_PRESS);next(Phase.TURN_RIGHT);
                }
            }
            case TURN_RIGHT -> {
                if(age==7||age==13)key(mc,GLFW_KEY_RIGHT,GLFW_REPEAT);
                if(age>=18&&c.rudder()>0&&abs(Mth.wrapDegrees(c.yaw()-bow))>1){
                    check(accepted(),"right key repeated");turned=true;
                    key(mc,bindings==null?GLFW_KEY_RIGHT:GLFW_KEY_LEFT_ALT,GLFW_RELEASE);
                    next(Phase.CENTER_RIGHT);
                }
            }
            case CENTER_RIGHT -> {
                if(age>6&&c.rudder()==0&&accepted()){
                    if(bindings!=null)key(mc,GLFW_KEY_RIGHT,GLFW_RELEASE);
                    board(mc);next(Phase.TURN_LEFT);
                }
            }
            case TURN_LEFT -> {
                if(age==5){check(mc.screen==null,"B failed to close");key(mc,GLFW_KEY_LEFT,GLFW_PRESS);}
                if(age==12)key(mc,GLFW_KEY_LEFT,GLFW_REPEAT);
                if(age>=23&&c.rudder()<0){
                    check(accepted(),"left key repeated");
                    key(mc,GLFW_KEY_LEFT,GLFW_RELEASE);next(Phase.CENTER_LEFT);
                }
            }
            case CENTER_LEFT -> {
                if(age>6&&c.rudder()==0&&accepted()){
                    key(mc,GLFW_KEY_DOWN,GLFW_PRESS);next(Phase.HALF_SAIL);
                }
            }
            case HALF_SAIL -> {
                if(age==6||age==10)key(mc,GLFW_KEY_DOWN,GLFW_REPEAT);
                if(age>14&&c.sail()==1&&accepted()){
                    key(mc,GLFW_KEY_DOWN,GLFW_RELEASE);next(Phase.FULL_SAIL);
                }
            }
            case FULL_SAIL -> {
                if(age==5)key(mc,GLFW_KEY_UP,GLFW_PRESS);
                if(age>11&&c.sail()==2&&accepted()){
                    key(mc,GLFW_KEY_UP,GLFW_RELEASE);next(Phase.STEERING);
                }
            }
            case STEERING -> {
                if(age>8&&photo(mc,"helm_hud")){board(mc);next(Phase.RETURN);}
            }
            case RETURN -> {
                if(age>10&&clicked(mc,handoff?HOLD:RELEASE))next(handoff?Phase.HOLDING:Phase.END);
            }
            // Three real handovers: right-click the wheel while anchored,
            // use the board after furling, and walk away after furling.
            case HOLDING -> {
                if(c.anchor()&&c.manual()&&c.speed()==0&&accepted()){
                    stopped=c;
                    board(mc);next(Phase.WHEEL_RELEASE);
                }
            }
            case WHEEL_RELEASE -> use(mc,vessel,age,RELEASE,-.52,1.34,-8.05,Phase.RELEASE_ACK);
            case RELEASE_ACK -> {
                mc.options.keyUse.setDown(false);
                if(!c.manual()){
                    check(c.anchor()&&c.sail()==0&&c.rudder()==0,"unrequested departure "+c);
                    if(c.speed()==0&&accepted()){
                        if(returned==0)check(c.progress()==stopped.progress(),"wheel raised anchor");
                        stopped=c;next(Phase.STILL);
                    }
                }
            }
            case STILL -> {
                check(c.equals(stopped)&&reading.revision()==revision,"unattended drift "+c);
                if(age>=50){
                    log("HELM_STILL trial="+returned+" progress="+c.progress()+" speed="+c.speed()+
                            " anchor="+c.anchor()+" manual="+c.manual()+" feetV="+vessel.frame().v(p.getX(),p.getZ()));
                    if(mc.screen==null)board(mc);
                    next(Phase.CONTINUE);
                }
            }
            case CONTINUE -> {
                check(stopped.equals(c),"drift while awaiting RESUME");
                if(age>10&&mc.screen instanceof SailClientPanel&&photo(mc,"handoff_"+returned)){
                    check(clicked(mc,RESUME),"no continue button from deck");
                    next(Phase.PILOT_MOVES);
                }
            }
            case PILOT_MOVES -> {
                if(c.progress()>stopped.progress()+6&&c.speed()>.16&&!c.anchor()&&!c.manual()&&accepted()){
                    if(++returned==3){
                        board(mc);
                        check(mc.screen==null,"handover panel did not close");
                        restore(mc);return true;
                    }
                    check(clicked(mc,HELM),"no retake at wheel");
                    next(Phase.RETAKE);
                }
            }
            case RETAKE -> {
                if(age>10&&c.manual()&&accepted()){
                    check(clicked(mc,REEF),"no furl at wheel");
                    next(Phase.FURLED);
                }
            }
            case FURLED -> {
                if(age>10&&c.sail()==0&&accepted()){
                    check(c.manual()&&!c.anchor(),"furl changed authority");
                    if(returned==1){
                        check(clicked(mc,RELEASE),"no furl handover");
                        next(Phase.RELEASE_ACK);
                    }else{
                        board(mc);next(Phase.WALK_OFF);
                    }
                }
            }
            case WALK_OFF -> {
                if(mc.screen==null&&walk(mc,vessel,-1.5,-2.45))next(Phase.RELEASE_ACK);
            }
            case END -> {
                if(age>12&&!c.manual()&&accepted()){
                    board(mc);
                    check(mc.screen==null,"B did not dismiss the board");
                    restore(mc);
                    return true;
                }
            }
        }
        return false;
    }
    private int finish(ServerPlayer p){
        var book=VoyageBook.get(p.serverLevel());
        var v=book.find(ship);
        if(signal!=null){
            check(v!=null&&v.owns(p)&&v.onDuty()&&v.load==1&&v.job==ShipRecord.Job.CAPTAIN&&
                    v.atWheel==0&&book.coins(player)==purse&&!v.sounding.active()&&v.sounding.pay()==0,
                    "auto pilot or ownership lost");
            signal.verify(v);return shots;
        }
        if(shoal!=null){
            check(v!=null&&v.onDuty()&&v.owns(p)&&v.load==1&&v.job==ShipRecord.Job.CAPTAIN&&
                    v.atWheel>60&&book.coins(player)==purse&&v.sounding.pay()==0&&
                    !v.sounding.active()&&!v.course.manual()&&!v.course.anchor()&&v.course.speed()>.35,
                    "lost captaincy or paid during lead trial");
            shoal.verify(v.course);
            return shots;
        }
        if(abandon){
            check(v!=null&&v.free()&&v.revision==revision&&!book.assigned(p)&&book.find(previousShip)==null
                    &&book.coins(player)==purse&&shots==5&&clicks==7&&orders==3&&opened==3,"incomplete abandoned passage");
            log("HELM_ABANDON pass=true shots="+shots+" clicks="+clicks+" orders="+orders+" balance="+purse+
                    " old="+previousShip+" new="+ship+" retainedOnCancel=true rebooked=true");
            previousShip=null;
            return shots;
        }
        check(v!=null&&v.owns(p)&&v.onDuty()&&v.course.progress()>137&&v.course.speed()>0&&v.load==1
                &&v.course.rudder()==0&&!v.course.manual()&&v.atWheel>20&&v.revision==revision
                &&turned&&(handoff?returned==3&&shots==11&&clicks==13&&orders==21&&opened==5&&uses==1
                :shots==(posts?13:7)&&clicks==5&&orders==(posts?15:11)&&opened==(posts?4:3))
                &&(!posts||uses==4&&v.stations==3&&v.work==9),"incomplete helm run");
        if(posts)previousShip=ship;
        log("HELM_END pass=true shots="+shots+" clicks="+clicks+" orders="+orders+" board="+opened+
                " distance="+v.course.progress()+" manualTicks="+v.atWheel+" clientStep="+peak+" postUses="+uses);
        return shots;
    }
}
