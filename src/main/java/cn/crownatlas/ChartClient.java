package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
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
        static final KeyMapping MINI=new KeyMapping("journey.crownatlas.royal.mapToggle",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_Z,"key.categories.gameplay");
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event){event.register(MAP);event.register(MINI);}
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
    static CoachMotion.Service guide(){return chart!=null&&chart.valid()?chart.guide.current():null;}
    static void guide(CoachMotion.Service target){
        if(chart==null||!chart.valid()||target==null)return;
        chart.cairn.clear();
        chart.directions.clear();
        chart.guide.choose(target);
    }
    static CairnGuide.Turn cairn(){return chart!=null&&chart.valid()?chart.cairn():null;}
    static void askWest(CoachMotion.Service line){
        if(chart==null||!chart.valid()||chart.interrupted(chart.sailing()))return;
        var p=mc.player;
        var result=chart.cairn.ask(line,p.getBlockX(),p.getBlockZ());
        if(result==CairnGuide.Change.START){
            chart.guide.clear();chart.directions.clear();
            p.displayClientMessage(Waystation.msg("cairn.start",chart.cairn().metres(),Keys.MAP.getTranslatedKeyMessage()),false);
        }else if(result==CairnGuide.Change.CANCEL)p.displayClientMessage(Waystation.msg("find.off"),false);
    }
    static PostDirections.Place asking(){return chart!=null&&chart.valid()?chart.directions.current():null;}
    static void ask(PostDirections.Place target){
        if(chart==null||!chart.valid()||chart.interrupted(chart.sailing()))return;
        var result=chart.directions.choose(target,mc.player.position());
        if(result==PostDirections.Reply.IGNORE)return;
        chart.cairn.clear();
        chart.guide.clear();
        if(result==PostDirections.Reply.ARRIVE)arrived(target);
        else mc.player.displayClientMessage(Waystation.msg(result==PostDirections.Reply.CANCEL?
                "find.off":"find."+target.key()+"Way"),false);
    }
    private static void arrived(PostDirections.Place place){
        mc.player.displayClientMessage(Waystation.msg("find.arrive",Waystation.msg("find."+place.key())),false);
    }
    static boolean known(int x,int z){return chart!=null&&chart.valid()&&chart.known(x,z);}
    private static void clear(){
        if(chart!=null){chart.paper.close();chart.mini.close();}
        chart=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void dispatch(ClientChatReceivedEvent.System event){
        if(event.isCanceled()||event.isOverlay()||chart==null||chart.dawn!=null||!chart.valid()||mc.options.hideGui||
                mc.options.chatVisibility().get()==ChatVisiblity.HIDDEN||mc.getOverlay()!=null||
                !(event.getMessage().getContents() instanceof TranslatableContents line)||
                !line.getKey().equals("journey.crownatlas.west.dawn.order")||chart.interrupted(chart.sailing()))return;
        var p=mc.player;
        chart.dawn=DawnBearing.hear(line.getKey(),line.getArgs(),chart.level.getGameTime(),p.getX(),p.getY(),p.getZ());
    }
    @SubscribeEvent public static void left(ClientPlayerNetworkEvent.LoggingOut e){clear();}
    @SubscribeEvent public static void unload(ChunkEvent.Unload e){
        if(e.getLevel().isClientSide()&&chart!=null&&chart.level==e.getLevel())chart.forgetActors();
    }
    @SubscribeEvent public static void removed(EntityLeaveLevelEvent e){
        if(chart!=null&&chart.level==e.getLevel()&&chart.owner.equals(e.getEntity().getUUID())){
            chart.dawn=null;chart.directions.clear();chart.cairn.clear();chart.field.clear();chart.forgetActors();
        }
        if(e.getLevel().isClientSide()&&chart!=null&&chart.level==e.getLevel()&&
                (e.getEntity() instanceof Windship||e.getEntity() instanceof Wayfarer||
                        e.getEntity() instanceof RoadFighter))chart.forgetActors();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        if(chart!=null&&!chart.valid())clear();
        if(chart!=null){
            boolean sailing=chart.sailing();
            chart.guide.tick(sailing);
            if(chart.cairn()!=null){
                var change=chart.cairn.tick(mc.player.getBlockX(),mc.player.getBlockZ(),chart.interrupted(sailing));
                if(change==CairnGuide.Change.PASS||change==CairnGuide.Change.GATE)
                    mc.player.displayClientMessage(Waystation.msg(change==CairnGuide.Change.PASS?"cairn.pass":"coach.byGate"),false);
            }
            if(chart.dawn!=null&&(chart.interrupted(sailing)||!chart.dawn.active(chart.level.getGameTime(),
                    mc.player.getX(),mc.player.getY(),mc.player.getZ())))chart.dawn=null;
            if(chart.directions.current()!=null){
                var place=chart.directions.tick(mc.player.position(),chart.interrupted(sailing));
                if(place!=null)arrived(place);
            }
        }
        while(Keys.MINI.consumeClick())if(chart!=null&&mc.screen==null)chart.mini.cycle();
        boolean open=false;
        while(Keys.MAP.consumeClick())open=true;
        if(open&&chart!=null&&mc.player.isAlive()&&mc.screen==null&&!mc.player.isSpectator())
            mc.setScreen(new ChartScreen(chart));
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        if(chart!=null)chart.mini.render(event.getGuiGraphics(),chart,chart.sheet,event.getPartialTick());
    }
    static void accept(SurveyChannel.Sheets m){
        if(chart!=null&&chart.valid()&&chart.token.equals(m.token()))chart.roads=RoadCharts.restore(m.ids());
    }
    static void accept(SurveyChannel.Note m){
        if(chart!=null&&chart.valid()&&chart.token.equals(m.token())&&m.report()!=null&&
                (chart.intel==null||chart.intel.heard()<=m.report().heard()))chart.intel=m.report();
    }
    static void accept(SurveyChannel.Lore m){
        if(chart!=null&&chart.valid()&&chart.token.equals(m.token()))chart.lore=m.book();
    }
    static TrailLore lore(){return chart!=null&&chart.valid()?chart.lore:null;}
    static int range(){return chart!=null&&chart.valid()?chart.range:0;}
    static RoadCharts roads(){return chart!=null&&chart.valid()?chart.roads:RoadCharts.empty();}
    static int miniMode(){return chart!=null&&chart.valid()?chart.mini.mode():-1;}
    static DawnBearing.Mark miniDawn(){return chart!=null&&chart.valid()?chart.mini.dawn():null;}
    static BattleInk.Mark miniBattle(){return chart!=null&&chart.valid()?chart.mini.battle():null;}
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
        final TravellerMap mini=new TravellerMap();
        final CoachGuide guide=new CoachGuide();
        final PostDirections directions=new PostDirections();
        final ChartTrail trail=new ChartTrail();
        final CairnGuide cairn=new CairnGuide(trail);
        @Override public CairnGuide.Turn cairn(){return cairn.current();}
        @Override public void stopCairn(){
            if(!valid()||cairn()==null)return;
            cairn.clear();
            mc.player.displayClientMessage(Waystation.msg("find.off"),false);
        }
        RoadCharts roads=RoadCharts.empty();
        private SandIntel intel;
        private TrailLore lore=TrailLore.EMPTY;
        @Override public TrailLore lore(){return lore;}
        @Override public SandIntel intel(){return intel;}
        final SurveyWake wake=new SurveyWake();
        int[] course=new int[0];
        final List<Symbol> landmarks=new ArrayList<>(),visible=new ArrayList<>();
        final List<Symbol> companies=new ArrayList<>();
        final BattleSight field=new BattleSight();
        private DawnBearing dawn;
        @Override public DawnBearing dawn(){return mc.options.hideGui||!valid()?null:dawn;}
        void forgetActors(){
            lastActors=Long.MIN_VALUE;
            field.invalidate();companies.clear();mini.forgetActors();
        }
        @Override public BattleSight.Report battle(){
            if(!valid()||!mc.player.isAlive()||mc.player.isSpectator()||mc.player.isRemoved())return null;
            var p=mc.player;
            return field.view(level.getGameTime(),p.getX(),p.getY(),p.getZ(),Math.min(64,range));
        }
        private final Symbol office=new Symbol(GreenReeve.door().getX()+.5,GreenReeve.door().getZ()+.5,
                Kind.OFFICE,Waystation.msg("reeve.office"),0);
        BlockPos pin;
        int range;
        long lastActors=Long.MIN_VALUE;
        int lastScale;
        final ChartSight.Loaded loaded;
        Chart(ClientLevel level,UUID owner,UUID token){
            this.level=level;this.owner=owner;this.token=token;
            loaded=(cx,cz)->level.getChunkSource().getChunk(cx,cz,ChunkStatus.FULL,false)!=null;
        }
        @Override public boolean valid(){
            return chart==this&&mc.level==level&&mc.player!=null&&owner.equals(mc.player.getUUID());
        }
        @Override public boolean sailing(){return SailClient.onDeck();}
        private boolean interrupted(boolean sailing){
            var p=mc.player;
            var ride=p.getVehicle();
            return sailing||!p.isAlive()||p.isRemoved()||p.isSpectator()||ride instanceof CoachEntity||
                    ride instanceof net.minecraft.world.entity.vehicle.Boat||
                    ride instanceof net.minecraft.world.entity.vehicle.AbstractMinecart;
        }
        @Override public boolean known(int x,int z){return sheet.known(x,z);}
        @Override public RoadCharts roads(){return roads;}
        @Override public ChartTrail.Step trail(){
            if(cairn()!=null)return null;
            var parcel=pin==null?FreightClient.parcel(mc.player):null;
            if(pin==null&&parcel==null||guide.current()!=null||directions.current()!=null||interrupted(sailing()))return null;
            int x=mc.player.getBlockX(),z=mc.player.getBlockZ();
            return parcel==null?trail.step(pin,x,z):trail.delivery(parcel.kind(),x,z);
        }
        @Override public BlockPos pin(){return pin;}
        @Override public void pin(BlockPos value){
            if(!valid()||value!=null&&!canPin(value.getX(),value.getZ()))return;
            cairn.clear();
            guide.clear();
            directions.clear();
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
        // The lintel and both posts are in one chunk. Validate the same
        // landmarks as ReedGate.intact without requesting it from the server.
        private boolean reedArch(){
            var arch=ReedGate.center().north(5);
            var chunk=level.getChunkSource().getChunk(arch.getX()>>4,arch.getZ()>>4,ChunkStatus.FULL,false);
            return chunk!=null&&chunk.getBlockState(arch.above(6)).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK)&&
                    !chunk.getBlockState(ReedGate.post(1)).isAir()&&!chunk.getBlockState(ReedGate.post(2)).isAir();
        }
        private boolean detects(Entity target,int radius){
            var p=mc.player;
            return target.isAlive()&&!target.isInvisibleTo(p)&&target.level()==level&&level.getEntity(target.getId())==target
                    &&target.distanceToSqr(p)<=radius*radius&&known(target.getBlockX(),target.getBlockZ())
                    &&ChartSight.loaded(loaded,p.getX(),p.getZ(),target.getX(),target.getZ())&&p.hasLineOfSight(target);
        }
        @Override public List<Symbol> symbols(){
            if(!valid()||!mc.player.isAlive()||mc.player.isSpectator()||mc.player.isRemoved()){
                field.clear();forgetActors();return List.of();
            }
            if(lastActors==level.getGameTime()&&lastScale==scale())return visible;
            lastScale=scale();
            lastActors=level.getGameTime();
            visible.clear();
            var delivery=WhiteSailClient.destination();
            if(delivery!=null&&known(delivery.getX(),delivery.getZ()))
                visible.add(new Symbol(delivery.getX()+.5,delivery.getZ()+.5,
                        Kind.LANDMARK,WhiteSailClient.objective(),0));
            var provisions=RationClient.destination();
            if(provisions!=null)visible.add(provisions);
            visible.addAll(landmarks);
            // A public packet line is not evidence of a physical landing.
            if(lastScale<=16)for(var stop:PacketChart.stops)
                if(known(stop.x,stop.z)&&stop.present(level))
                    visible.add(new Symbol(stop.x+.5,stop.z+.5,Kind.LANDING,stop.title(),0));
            // A surveyed public door remains on the map even after the
            // workday ends. The person follows normal live sight below.
            if(lastScale<=4&&known(GreenReeve.door().getX(),GreenReeve.door().getZ()))visible.add(office);
            var p=mc.player;
            if(range<=0){field.clear();companies.clear();return visible;}
            int radius=Math.min(64,range);
            var box=p.getBoundingBox().inflate(radius);
            boolean badge=false;
            for(var hull:level.getEntitiesOfClass(Windship.class,box)){
                if(!detects(hull,radius))continue;
                boolean aboard=hull.aboard(p);
                visible.add(new Symbol(hull.getX(),hull.getZ(),Kind.SHIP,text("ship"),hull.getYRot(),aboard));
                if(aboard&&sailing()&&lastScale==2&&mc.screen instanceof ChartScreen c&&c.view()!=null){
                    var v=c.view();
                    badge=v.contains(v.screenX(p.getX()),v.screenY(p.getZ()));
                }
            }
            if(lastScale<=2)for(var actor:level.getEntitiesOfClass(Wayfarer.class,box)){
                // The default sailing scale puts these deckhands well inside
                // the 12 px ship emblem. No need to raycast hidden marks.
                if(badge&&actor.onWindship()&&actor.distanceToSqr(p)<400)continue;
                if(!detects(actor,radius))continue;
                if(GreenReeve.ID.equals(actor.identity())){
                    visible.add(new Symbol(actor.getX(),actor.getZ(),Kind.REEVE,
                            Waystation.msg("reeve.contact"),actor.getYRot()));
                    continue;
                }
                Component label=actor.getCustomName();
                visible.add(new Symbol(actor.getX(),actor.getZ(),Waystation.is(actor.identity())?Kind.STOP:Kind.NPC,
                        label==null?text("person"):label,actor.getYRot()));
            }
            // Both maps consume one local sample. Don't cast a second set of
            // rays at the ranks, or consult the off-screen simulation.
            var site=lastScale<=4?BattleSight.nearby(p.getX(),p.getY(),p.getZ(),radius):null;
            if(site!=null&&(!known(site.x(),site.z())||site==BattleSight.REED&&!reedArch()))site=null;
            if(site==null||!field.reusable(site,lastActors,p.getX(),p.getY(),p.getZ(),radius)){
                companies.clear();
                if(site==null)field.clear();
                var contacts=site==null?visible:companies;
                var tally=site==null?null:new BattleSight.Tally(site);
                if(lastScale<=2||tally!=null)for(var body:level.getEntitiesOfClass(RoadFighter.class,box)){
                    if(!detects(body,radius))continue;
                    if(tally!=null&&(site!=BattleSight.REED||BattleSight.gateFile(body.gateSide(),body.slot(),
                            body.detailSide(),body.patrolling(),body.freelance())))
                        tally.count(body.gateSide(),body.getX(),body.getY(),body.getZ(),
                            body.retreating(),body.swinging||body.hurtTime>0||
                            body.pose()==cn.crownatlas.combat.Duelist.Pose.WINDUP||
                            body.isUsingItem()&&body.getUseItem().getItem() instanceof net.minecraft.world.item.BowItem);
                    contacts.add(new Symbol(body.getX(),body.getZ(),body.visibleEnemy()?Kind.HOSTILE:Kind.NPC,
                            body.getDisplayName(),body.getYRot()));
                }
                if(tally!=null)field.record(tally,lastActors,level.getDayTime(),p.getX(),p.getY(),p.getZ(),radius);
            }
            if(site!=null&&lastScale<=2)visible.addAll(companies);
            return visible;
        }
        private void record(int x,int z,int sample){
            if(sheet.record(x,z,sample)){paper.changed(x,z);mini.changed(x,z);}
        }
        void update(SurveyChannel.Frame f){
            if(f.swatches().length!=0&&SurveySheet.pageKey(f.page())){
                int x=SurveySheet.x(f.page())<<7,z=SurveySheet.z(f.page())<<7;
                int[] a=f.swatches();
                for(int i=0;i<a.length;i++)if(a[i]!=0)record(x+4*(i&31),z+4*(i>>5),a[i]);
            }
            int[] a=f.changes();
            for(int i=0;i<a.length;i+=2)record(SurveySheet.x(a[i])<<2,SurveySheet.z(a[i])<<2,a[i+1]);
            if(f.wake().length!=0){
                for(int point:f.wake())wake.note(SurveySheet.x(point),SurveySheet.z(point));
                course=wake.snapshot();
            }
            if(f.range()!=range)forgetActors();
            else if(!f.places().isEmpty())lastActors=Long.MIN_VALUE;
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
