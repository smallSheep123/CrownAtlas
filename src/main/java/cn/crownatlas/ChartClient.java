package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static cn.crownatlas.ChartScreen.*;

/** Only the active dimension's surveyed samples and current visible actors.
 * Screen operations have no reference to any transport or command API. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class ChartClient {
    private ChartClient(){}
    @Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        private Keys(){}
        static final KeyMapping MAP=new KeyMapping("chart.crownatlas.key",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_M,"key.categories.gameplay");
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(MAP);}
    }
    private static final Minecraft mc=Minecraft.getInstance();
    private static Chart chart;
    private static boolean modifiers(){
        KeyModifier mod=Keys.MAP.getKeyModifier();
        return mod==KeyModifier.NONE||mod.isActive(KeyConflictContext.UNIVERSAL);
    }
    static boolean matches(int key,int scan){return Keys.MAP.matches(key,scan)&&modifiers();}
    static boolean matchesMouse(int button){return Keys.MAP.matchesMouse(button)&&modifiers();}
    static int scale(){return mc.screen instanceof ChartScreen c&&c.view()!=null?c.view().scale():0;}
    static BlockPos pin(){return chart!=null&&chart.valid()?chart.pin:null;}
    static boolean known(int x,int z){return chart!=null&&chart.valid()&&chart.known(x,z);}
    private static void clear(){
        if(chart!=null)chart.paper.close();
        chart=null;
    }
    @SubscribeEvent public static void left(ClientPlayerNetworkEvent.LoggingOut e){clear();}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        if(chart!=null&&!chart.valid())clear();
        boolean open=false;
        while(Keys.MAP.consumeClick())open=true;
        if(open&&chart!=null&&mc.player.isAlive()&&mc.screen==null&&!mc.player.isSpectator())
            mc.setScreen(new ChartScreen(chart));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        if(chart!=null)ChartCompass.render(event.getGuiGraphics(),chart,event.getPartialTick());
    }
    static void accept(SurveyChannel.Frame f){
        if(mc.player==null||mc.level==null||!mc.player.getUUID().equals(f.owner())||
                !mc.level.dimension().location().equals(f.world()))return;
        if(f.start()){
            clear();
            chart=new Chart(mc.level,f.owner(),f.token());
        }
        if(chart==null||!chart.valid()||!chart.token.equals(f.token()))return;
        chart.update(f);
    }

    private static final class Chart implements Source {
        final UUID owner,token;
        final ClientLevel level;
        final SurveySheet sheet=new SurveySheet();
        final ChartPaper paper=new ChartPaper();
        final SurveyWake wake=new SurveyWake();
        int[] course=new int[0];
        final List<Symbol> landmarks=new ArrayList<>(),visible=new ArrayList<>();
        BlockPos pin;
        int range;
        long lastActors=Long.MIN_VALUE;
        Chart(ClientLevel level,UUID owner,UUID token){this.level=level;this.owner=owner;this.token=token;}
        @Override public boolean valid(){
            return chart==this&&mc.level==level&&mc.player!=null&&owner.equals(mc.player.getUUID());
        }
        @Override public boolean sailing(){return SailClient.onDeck();}
        @Override public boolean known(int x,int z){return sheet.known(x,z);}
        @Override public BlockPos pin(){return pin;}
        @Override public void pin(BlockPos value){
            if(!valid()||value!=null&&!known(value.getX(),value.getZ()))return;
            SurveyChannel.mark(token,value);
        }
        @Override @SuppressWarnings("deprecation") public void paint(GuiGraphics g,ChartView v){
            paper.draw(g,v,sheet);
            if(course.length==0||v.scale()>16)return;
            g.drawManaged(()->{
                // Physical fixes only. A gap in a voyage is a gap on the map.
                for(int point:course){
                    int x=SurveySheet.x(point),z=SurveySheet.z(point);
                    int i=(int)Math.floor(v.screenX(x+.5)),j=(int)Math.floor(v.screenY(z+.5));
                    if(!v.contains(i,j)||!known(x,z))continue;
                    if(v.scale()<=4)g.fill(i-1,j-1,i+2,j+2,0xa333514f);
                    g.fill(i,j,i+1,j+1,0xfff0d69a);
                }
            });
        }
        @Override public List<Symbol> symbols(){
            if(lastActors==level.getGameTime())return visible;
            lastActors=level.getGameTime();
            visible.clear();
            var delivery=WhiteSailClient.destination();
            if(delivery!=null&&known(delivery.getX(),delivery.getZ()))
                visible.add(new Symbol(delivery.getX()+.5,delivery.getZ()+.5,
                        Kind.LANDMARK,WhiteSailClient.objective(),0));
            visible.addAll(landmarks);
            var p=mc.player;
            if(range<=0||p==null)return visible;
            int radius=Math.min(64,range);
            var box=p.getBoundingBox().inflate(radius);
            for(var hull:level.getEntitiesOfClass(Windship.class,box)){
                if(hull.isRemoved()||hull.distanceToSqr(p)>radius*radius||!hull.aboard(p)&&!p.hasLineOfSight(hull))continue;
                visible.add(new Symbol(hull.getX(),hull.getZ(),Kind.SHIP,text("ship"),hull.getYRot()));
            }
            if(scale()<=2)for(var actor:level.getEntitiesOfClass(Wayfarer.class,box)){
                if(!actor.isAlive()||actor.isInvisibleTo(p)||actor.distanceToSqr(p)>radius*radius||
                        !p.hasLineOfSight(actor))continue;
                Component label=actor.getCustomName();
                visible.add(new Symbol(actor.getX(),actor.getZ(),Kind.NPC,label==null?text("person"):label,actor.getYRot()));
            }
            return visible;
        }
        void update(SurveyChannel.Frame f){
            if(f.swatches().length!=0&&SurveySheet.pageKey(f.page())){
                int x=SurveySheet.x(f.page())<<7,z=SurveySheet.z(f.page())<<7;
                int[] a=f.swatches();
                for(int i=0;i<a.length;i++)if(a[i]!=0)sheet.record(x+4*(i&31),z+4*(i>>5),a[i]);
            }
            int[] a=f.changes();
            for(int i=0;i<a.length;i+=2)sheet.record(SurveySheet.x(a[i])<<2,SurveySheet.z(a[i])<<2,a[i+1]);
            if(f.wake().length!=0){
                for(int point:f.wake())wake.note(SurveySheet.x(point),SurveySheet.z(point));
                course=wake.snapshot();
            }
            range=f.range();
            pin=f.pin();
            for(var site:f.places()){
                var kind=switch(site.type()){
                    case 5->Kind.PORT;case 4->Kind.CITY;case 0->Kind.VILLAGE;case 1->Kind.CROSSING;
                    default->Kind.TOWN;
                };
                var label=text((kind==Kind.PORT?"port.":"site.")+site.town());
                landmarks.add(new Symbol(site.x()+.5,site.z()+.5,kind,label,0));
            }
        }
    }
}
