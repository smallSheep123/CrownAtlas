package cn.crownatlas;

import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Four empty-hand uses. Inspect the speaker's rendered line before any
 * choice is pressed. A weather button is not evidence of an opening. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSnowTrade {
    private static final List<String> ROWS=List.of("rain_trade_snow","rain_trade_rain","sky_trade_night","sky_trade_greet");
    private static volatile AtlasSmokeSnowTrade current;
    private final AtlasSmokeViews.View view;
    private final String opening;
    private final CounterFolk.Member seller;
    private final UUID actor,visitor;
    private final int previous;
    private volatile boolean used,closed;
    private volatile int speaking;
    private volatile RuntimeException fault;
    private Wayfarer tracked;
    private int age,steps,aim,frames,shots,wait;
    private boolean asked;
    private CompletableFuture<Boolean> picture;

    static boolean matches(AtlasSmokeViews.View view){return ROWS.contains(view.name());}
    private AtlasSmokeSnowTrade(ServerPlayer p,AtlasSmokeViews.View v,int previous){
        view=v;
        opening=v.name().substring(v.name().lastIndexOf('_')+1);
        this.previous=previous;
        seller=CounterFolk.member(opening.equals("snow")?"stall/153/0":"stall/39/1");
        actor=Wayfarer.stableId(p.serverLevel(),seller.id());visitor=p.getUUID();
    }
    static void begin(ServerPlayer p,AtlasSmokeField.Mark at){
        check(at!=null&&!at.flying(),"invalid trade camera");
        var last=current;
        check(ROWS.indexOf(at.view().name())==(last==null?0:ROWS.indexOf(last.view.name())+1),"run snowtrade separately");
        current=new AtlasSmokeSnowTrade(p,at.view(),last==null||!last.seller.id().equals("stall/39/1")?-1:last.tracked.getId());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void talk(TickEvent.ServerTickEvent e){
        var t=current;
        if(t==null||!t.used||t.closed||e.phase!=TickEvent.Phase.END||t.fault!=null)return;
        try{
            var p=e.getServer().getPlayerList().getPlayer(t.visitor);
            check(p!=null&&p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty(),"expected empty hands");
            var a=(Wayfarer)p.serverLevel().getEntity(t.actor);
            check(a!=null&&t.seller.id().equals(a.identity()),"lost speaker");
            if(a.speakingTo(p)){
                check(a.activity()==TALK,"speaker not in conversation");
                check(p.serverLevel().getDayTime()==t.view.time()&&
                        p.serverLevel().isNight()==t.opening.equals("night"),"different server clock");
                t.speaking++;
            }
        }catch(RuntimeException x){t.fault=x;}
    }
    private static Object value(TravellerClient.Conversation ui,String key){
        try{
            var field=TravellerClient.Conversation.class.getDeclaredField(key);
            field.setAccessible(true);
            return field.get(ui);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("missing dialogue field "+key,e);}
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void drawn(ScreenEvent.Render.Post event){
        var t=current;
        if(t==null||!t.used||t.closed||t.fault!=null||!(event.getScreen() instanceof TravellerClient.Conversation ui))return;
        try{
            if(t.frames++!=0)return;
            String expected=t.asked?"talk":t.opening;
            String field=(String)value(ui,"saying");
            String question=t.seller.stem()+".question";
            check(ui.talkingTo(t.tracked)&&value(ui,"opening")==null&&value(ui,"counter")==null&&
                    (t.asked?question.equals(value(ui,"asked")):value(ui,"asked")==null)&&expected.equals(field),
                    "different rendered line "+field+" expected "+expected);
            String key="journey.crownatlas."+t.seller.stem()+"."+expected;
            var line=t.tracked.line(field);
            check(line.getContents() instanceof TranslatableContents c&&key.equals(c.getKey())&&I18n.exists(key)&&
                    !line.getString().isBlank()&&line.getString().equals(I18n.get(key)),"untranslated "+key);
            log("TRADE_LINE view="+t.view.name()+" answer="+t.asked+" key="+key+" text="+line.getString());
        }catch(RuntimeException x){t.fault=x;}
    }
    private static void press(TravellerClient.Conversation ui,String suffix){
        String key="journey.crownatlas."+suffix;
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&
                b.getMessage().getContents() instanceof TranslatableContents c&&c.getKey().equals(key)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(I18n.exists(key)&&b.active&&b.visible&&ui.mouseClicked(x,y,0),"disabled "+key);
            ui.mouseReleased(x,y,0);
            return;
        }
        throw new IllegalStateException("missing choice "+key);
    }
    private boolean shot(Minecraft mc){
        if(picture==null){
            var dir=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
            var file=dir.resolve("atlas-"+view.name()+(asked?"-answer":"")+".png");
            check(!Files.isSymbolicLink(dir)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing shot "+file);
            var result=picture=new CompletableFuture<Boolean>();
            Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                    msg->result.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        }
        if(!picture.isDone())return false;
        check(picture.join(),"no trade image");picture=null;shots++;
        return true;
    }
    static boolean drive(Minecraft mc){return current.advance(mc);}
    private boolean advance(Minecraft mc){
        if(fault!=null)throw fault;
        check(++age<950,"trade timeout "+view.name()+" actor="+tracked+" steps="+steps+" used="+used+" screen="+mc.screen);
        if(mc.getOverlay()!=null||mc.level==null||mc.player==null)return false;
        if(closed)return mc.screen==null&&tracked.activity()!=TALK;
        if(mc.screen instanceof TravellerClient.Conversation ui){
            check(used&&ui.talkingTo(tracked),"unexpected conversation");
            if(frames<4||++wait<6||speaking<4)return false;
            if((!asked||opening.equals("snow"))&&!shot(mc))return false;
            if(!asked){
                press(ui,seller.stem()+".question");
                asked=true;frames=wait=0;
            }else{
                closed=true;press(ui,"stop");
            }
            return false;
        }
        if(used||mc.screen!=null)return false;
        if(tracked==null){
            for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer a&&a.getUUID().equals(actor))tracked=a;
        }
        // The survey freezes its clock. Wait for the exact time packet,
        // not the stale client skyDarken cache used by Level.isNight().
        long clock=Math.floorMod(mc.level.getDayTime(),24000);
        if(age%100==0)log("TRADE_WAIT view="+view.name()+" clock="+clock+" rain="+mc.level.getRainLevel(1)+
                " tracked="+(tracked==null?"no":tracked.activity())+" skyDarken="+mc.level.getSkyDarken());
        if(tracked==null||clock!=view.time()||!AtlasSmokeWeather.ready(mc,view))return false;
        var a=tracked;
        check(a.isAlive()&&a.identity().equals(seller.id())&&(previous<0||previous==a.getId()),"speaker changed");
        var expected=switch(opening){case "snow"->SHELTER;case "night"->REST;default->WORK;};
        mc.options.keyUp.setDown(false);
        if(a.activity()!=expected||a.actingFor(a.tickCount)<5)return false;
        var p=mc.player;
        var d=a.position().add(0,1.27,0).subtract(p.getEyePosition());
        p.setYRot((float)Math.toDegrees(Math.atan2(-d.x,d.z)));p.setYHeadRot(p.getYRot());
        p.setXRot((float)-Math.toDegrees(Math.atan2(d.y,d.horizontalDistance())));
        if(d.horizontalDistance()>2.42&&steps<view.walk()){
            steps++;mc.options.keyUp.setDown(true);return false;
        }
        if(++aim<6||!p.onGround()||!p.hasLineOfSight(a)||p.distanceToSqr(a)>8||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=a)return false;
        var pos=a.blockPosition().above();
        var weather=mc.level.getBiome(pos).value().getPrecipitationAt(pos);
        boolean snow=opening.equals("snow"),rain=opening.equals("rain");
        check(mc.level.isRaining()==(rain||snow)&&(!snow||weather==Biome.Precipitation.SNOW)&&
                (!rain||weather==Biome.Precipitation.RAIN&&mc.level.isRainingAt(pos)),"wrong precipitation "+weather);
        check(p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty(),"not empty-handed");
        log("TRADE_USE view="+view.name()+" id="+a.getId()+" activity="+a.activity()+" precipitation="+weather+
                " rain="+mc.level.getRainLevel(1)+" time="+clock+" skyDarken="+mc.level.getSkyDarken()+" steps="+steps);
        used=true;
        KeyMapping.click(mc.options.keyUse.getKey());
        return false;
    }
    static int arrive(ServerPlayer p){
        var t=current;
        if(t.fault!=null)throw t.fault;
        var actor=(Wayfarer)p.serverLevel().getEntity(t.actor);
        check(t.closed&&t.asked&&t.speaking>=4&&t.shots==(t.opening.equals("snow")?2:1)&&
                actor!=null&&!actor.busy()&&actor.getId()==t.tracked.getId(),"trade not closed");
        log("TRADE_PASS view="+t.view.name()+" speaking="+t.speaking+" shots="+t.shots);
        if(t.opening.equals("greet"))current=null;
        return t.shots;
    }
}
