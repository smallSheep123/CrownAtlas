package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.SailOrder.*;
import static cn.crownatlas.SailText.get;
import static org.lwjgl.glfw.GLFW.*;

/** Input only. Authority, availability and progress belong to the server. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class SailClient {
    private SailClient(){}
    @Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        private Keys(){}
        static final KeyMapping BOARD=new KeyMapping("journey.crownatlas.openChart",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW_KEY_B,"journey.crownatlas.helmGroup");
        private static final IKeyConflictContext STEERING=new IKeyConflictContext(){
            @Override public boolean isActive(){
                if(!show||!SailClientHelm.enabled(state))return false;
                var mc=Minecraft.getInstance();
                return (mc.screen==null||mc.screen instanceof SailClientPanel)&&!mc.isPaused()&&mc.getOverlay()==null;
            }
            @Override public boolean conflicts(IKeyConflictContext other){
                return other==this||other==KeyConflictContext.IN_GAME||other==KeyConflictContext.UNIVERSAL;
            }
        };
        private static KeyMapping helmKey(String label,int code){
            return new KeyMapping("journey.crownatlas."+label,STEERING,InputConstants.Type.KEYSYM,code,"journey.crownatlas.helmGroup");
        }
        static final KeyMapping PORT=helmKey("turnL",GLFW_KEY_LEFT),STARBOARD=helmKey("turnR",GLFW_KEY_RIGHT),
                HOIST=helmKey("sailUp",GLFW_KEY_UP),LOWER=helmKey("sailDown",GLFW_KEY_DOWN);
        private static final KeyMapping[] HELM={PORT,STARBOARD,HOIST,LOWER};
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent e){
            e.register(BOARD);
            e.register(CrewClient.ASSIST);
            e.register(MooringClient.CAST);
            for(var k:HELM)e.register(k);
        }
        static Component cap(KeyMapping k){
            if(k.getKeyModifier()==KeyModifier.NONE&&k.getKey().getType()==InputConstants.Type.KEYSYM){
                String glyph=switch(k.getKey().getValue()){
                    case GLFW_KEY_LEFT->"←";case GLFW_KEY_RIGHT->"→";case GLFW_KEY_DOWN->"↓";case GLFW_KEY_UP->"↑";
                    default->null;
                };
                if(glyph!=null)return Component.literal(glyph);
            }
            return k.getTranslatedKeyMessage();
        }
        static Component hint(){
            return Component.translatable("journey.crownatlas.helmKeys",cap(PORT),cap(STARBOARD),cap(HOIST),cap(LOWER));
        }
        static Component drill(){
            return Component.translatable("journey.crownatlas.drillQuick",Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage());
        }
    }

    private static Windship vessel;
    private static SailState state;
    private static QuayRelease.View berth;
    static void quay(QuayRelease.View next){
        var mc=Minecraft.getInstance();
        if(next.from()==0){
            if(berth!=null&&next.token().equals(berth.token()))berth=null;
            return;
        }
        if(!QuayRelease.standing(mc.player,next.from())||
                next.armed()&&(berth==null||!next.token().equals(berth.token())||!(mc.screen instanceof SailClientPanel))){
            if(mc.getConnection()!=null)QuayRelease.request(next,CANCEL);
            return;
        }
        berth=next;
    }
    static boolean ashore(){
        return !show&&berth!=null&&QuayRelease.standing(Minecraft.getInstance().player,berth.from());
    }
    static boolean atQuay(QuayRelease.View offer){
        return ashore()&&offer.token().equals(berth.token());
    }
    static boolean reply(QuayRelease.View offer,SailOrder action){
        if(berth==null||!offer.token().equals(berth.token()))return false;
        if(action!=CANCEL&&(!ashore()||berth.armed()!=(action==ABANDON)))return false;
        if(Minecraft.getInstance().getConnection()!=null)QuayRelease.request(berth,action);
        if(action!=OPEN)berth=null;
        return true;
    }
    static CrewWork.View workView(){
        return state!=null&&state.owner()&&state.help().ticks()>0&&current(state)?state.help():null;
    }
    private static int clock,openAfter,openUntil,actionAfter,noticeUntil,haulingUntil,arrivalUntil;
    private static String notice="";
    private static boolean show,boardHeld,focused;
    private static boolean confirmedAboard;
    private static SailClientReceipt receipt;
    private static int receiptUntil;
    private static int arrows;
    private static final SailClientHelm helm=new SailClientHelm();

    private static void clearManifest(){
        state=null;
        receipt=null;
        confirmedAboard=false;
        notice="";
        show=false;
        arrows=0;
        helm.clear();
        SailClientPosts.clear();
        SoundingClient.clear();
        openAfter=openUntil=actionAfter=haulingUntil=arrivalUntil=clock;
    }
    private static void track(Windship ship){
        if(vessel==ship)return;
        vessel=ship;
        clearManifest();
    }
    // Respawn can replace a player inside the same client level and reuse
    // the same entity id. A cached manifest belongs to one body, not its id.
    @SubscribeEvent public static void session(ClientPlayerNetworkEvent event){
        vessel=null;
        berth=null;
        clearManifest();
        boardHeld=focused=false;
        while(Keys.BOARD.consumeClick()){}
    }
    static void open(Windship ship){
        var mc=Minecraft.getInstance();
        if(mc.player==null||ship==null||ship.level()!=mc.level||ship.isRemoved()||clock<openAfter
                ||!ship.aboard(mc.player))return;
        track(ship);
        openAfter=clock+8;
        openUntil=clock+100;
        Voyages.request(ship,OPEN,0);
    }
    static String feedback(SailState previous,SailState current){
        String result=current.notice();
        if(result.isEmpty())result=CrewClient.notice(previous,current);
        if(result.equals("inUse"))return "busyShip";
        if(result.equals("hold"))return "holding";
        if(result.equals("noMoney"))return "fareShort";
        if(result.equals("claim")&&previous!=null&&previous.owner()&&previous.job()==ShipRecord.Job.PASSAGE
                &&previous.stage()==ShipRecord.Stage.ARRIVAL&&current.stage()==ShipRecord.Stage.BERTH)
            return "voyageDone";
        if(result.equals("done")&&previous!=null&&previous.owner()&&current.owner()
                &&previous.stage()==ShipRecord.Stage.SAILING&&current.stage()==ShipRecord.Stage.SAILING
                &&previous.revision()+1==current.revision()){
            if(previous.has(LOOKOUT)&&!current.has(LOOKOUT))return "poleStar";
            if(previous.has(REPAIR)&&!current.has(REPAIR))return "repairDone";
        }
        return result;
    }
    static void accept(SailState s){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!mc.player.isAlive()||mc.player.isSpectator()
                ||!(mc.level.getEntity(s.entity()) instanceof Windship ship)||ship.isRemoved()
                ||!ship.getUUID().equals(s.ship()))return;
        if(vessel!=null&&vessel!=ship&&vessel.aboard(mc.player)&&!ship.aboard(mc.player))return;
        boolean aboard=ship.aboard(mc.player);
        if(s.open()&&(vessel!=ship||clock>=openUntil||!aboard))return;
        if(s.open())openUntil=clock;
        if(!aboard&&!s.has(RESCUE)&&!s.notice().equals("rescueProgress")){
            if(vessel==ship&&state!=null&&state.has(RESCUE)&&s.revision()>=state.revision())clearManifest();
            return;
        }
        if(aboard&&s.has(RESCUE))return;
        track(ship);
        if(state!=null&&s.revision()<state.revision())return;
        String message=feedback(state,s);
        boolean changed=state==null||s.revision()!=state.revision();
        if(changed||s.help().ticks()>0&&(notice.equals("crew.ended")||notice.equals("crew.earned")||
                notice.equals("done")))notice="";
        if(!aboard||!confirmedAboard||changed){
            receipt=aboard&&confirmedAboard?SailClientReceipt.between(state,s):null;
            if(receipt!=null){
                receiptUntil=clock+75;
                notice="";
            }
        }
        var previous=state;
        confirmedAboard=aboard;
        state=s;
        CrewClient.sync(s.help());
        if(aboard&&s.owner()&&s.drill()&&(previous==null||!previous.drill()))
            mc.gui.setOverlayMessage(Keys.drill(),false);
        if(aboard||s.has(RESCUE))haulingUntil=clock;
        else if(message.equals("rescueProgress"))haulingUntil=clock+70;
        show=aboard||s.has(RESCUE);
        if(!show)return;
        if(!(changed&&receipt!=null)&&!message.isBlank()&&!message.equals("claim")){
            notice=message;
            noticeUntil=clock+65;
            receipt=null;
        }
        if(mc.screen instanceof SailClientPanel panel)panel.update(previous,s);
        else if(s.open()&&mc.screen==null)mc.setScreen(new SailClientPanel(s));
    }
    static boolean choose(SailState s,SailOrder order){
        if(state!=s||s==null||!s.has(order)||clock<actionAfter)return false;
        if(order==RESCUE?!canRescue():!current(s))return false;
        actionAfter=clock+4;
        Voyages.request(vessel,order,s.revision());
        return true;
    }
    static boolean current(SailState s){
        var p=Minecraft.getInstance().player;
        return s!=null&&state==s&&show&&p!=null&&vessel!=null&&!vessel.isRemoved()&&vessel.aboard(p);
    }
    static boolean commanding(Wayfarer actor){
        if(actor==null||!actor.isAlive()||!confirmedAboard||state==null||!state.owner()
                ||state.job()!=ShipRecord.Job.CAPTAIN||!current(state)||actor.level()!=vessel.level())return false;
        String id=actor.identity();
        return id.startsWith("deck/")?id.startsWith("deck/"+state.ship()+"/"):vessel.aboard(actor);
    }
    // A rescue is the only possible order while overboard. Recheck the
    // swimmer on this tick, not just the last manifest received at sea.
    static boolean canRescue(){
        if(!show||state==null||state.options()!=RESCUE.bit()||vessel==null||vessel.isRemoved())return false;
        var p=Minecraft.getInstance().player;
        return p!=null&&p.isAlive()&&!p.isSpectator()&&p.level()==vessel.level()
                &&p.isInWater()&&!vessel.aboard(p)&&p.getY()>61
                &&vessel.frame().covers(p.getX(),p.getZ(),2.6);
    }
    static String notice(){return clock<noticeUntil?notice:"";}
    // Route only our own arrival into the ship notice slot. Otherwise the
    // vanilla action bar peeks out behind the manifest on a narrow display.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void landed(ClientChatReceivedEvent.System event){
        if(!event.isOverlay()||!event.isCancelable()||!confirmedAboard||state==null||!state.owner()
                ||!current(state)||!event.getMessage().equals(get("landed")))return;
        arrivalUntil=clock+60;
        event.setCanceled(true);
    }
    static Component cargoCount(SailState s){
        return s.stage()==ShipRecord.Stage.ARRIVAL
                ?Component.literal(s.delivered()+" / "+(s.load()+s.delivered()))
                :Component.literal(s.load()+" / 6");
    }
    static SailClientReceipt receipt(){return confirmedAboard&&clock<receiptUntil?receipt:null;}
    private static boolean held(long window,int key){return InputConstants.isKeyDown(window,key);}
    static boolean onDeck(){
        var p=Minecraft.getInstance().player;
        return p!=null&&vessel!=null&&!vessel.isRemoved()&&p.level()==vessel.level()&&vessel.aboard(p);
    }
    static boolean toggleReady(){return !boardHeld;}
    static boolean modified(KeyMapping mapping,int mods){
        return switch(mapping.getKeyModifier()){
            case NONE -> true;
            case ALT -> (mods&GLFW_MOD_ALT)!=0;
            case CONTROL -> (mods&(Minecraft.ON_OSX?GLFW_MOD_SUPER:GLFW_MOD_CONTROL))!=0;
            case SHIFT -> (mods&GLFW_MOD_SHIFT)!=0;
        };
    }
    static boolean steer(int key,int scan,int mods,boolean mouse,boolean press){
        if(press?!Keys.STEERING.isActive():arrows==0)return false;
        int plain=0,chord=0;
        for(int i=0;i<Keys.HELM.length;i++){
            var mapping=Keys.HELM[i];
            if(mapping.isUnbound())continue;
            boolean match=mouse?mapping.matchesMouse(key):mapping.matches(key,scan);
            var modifier=mapping.getKeyModifier();
            if(!press&&!mouse&&modifier!=KeyModifier.NONE&&modifier.matches(InputConstants.getKey(key,scan)))
                arrows&=~(1<<i);
            if(!match)continue;
            if(!press||(modifier==KeyModifier.NONE))plain|=1<<i;
            else if(modified(mapping,mods))chord|=1<<i;
        }
        int mask=chord!=0?chord:plain;
        if(press)arrows|=mask;
        else arrows&=~mask;
        return mask!=0;
    }
    @SubscribeEvent public static void key(InputEvent.Key e){
        // The keyboard handler owns input, including key-up events while an
        // overlay is open. Never turn on an OS repeat after regaining focus.
        if(e.getAction()==GLFW_RELEASE||e.getAction()==GLFW_PRESS&&Minecraft.getInstance().screen==null)
            steer(e.getKey(),e.getScanCode(),e.getModifiers(),false,e.getAction()==GLFW_PRESS);
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Post e){
        if(e.getAction()==GLFW_RELEASE||e.getAction()==GLFW_PRESS&&Minecraft.getInstance().screen==null)
            steer(e.getButton(),0,e.getModifiers(),true,e.getAction()==GLFW_PRESS);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void use(InputEvent.InteractionKeyMappingTriggered e){
        if(!show||!e.isUseItem()||e.getHand()!=InteractionHand.MAIN_HAND)return;
        if(RaidClient.use(Minecraft.getInstance(),vessel,state)||
                HookRenderer.use(Minecraft.getInstance(),vessel,state)||
                SoundingClient.use(Minecraft.getInstance(),vessel,state)||
                SailClientPosts.use(Minecraft.getInstance(),vessel,state)){
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }
    private static boolean cape(Windship ship){
        return ship.river()&&ship.mooring()&&DeltaCourse.nearCape(ship.getX(),ship.getZ(),10);
    }
    private static boolean offersEscort(Windship ship){
        return !ship.span()&&(!ship.river()||!SouthCourse.west(ship.getX())||cape(ship));
    }
    private static boolean vineyard(Windship ship){
        return ship.river()&&ship.mooring()&&SouthCourse.west(ship.getX())&&
                SouthCourse.nearBank(ship.getX(),ship.getZ(),10);
    }
    private static String downKey(Windship ship){
        if(!ship.river()||!ship.mooring())return null;
        if(SpindleCourse.nearSpindle(ship.getX(),ship.getZ(),10))return "downFerry";
        if(DeltaCourse.nearFerry(ship.getX(),ship.getZ(),10))return "downCape";
        return vineyard(ship)?"downChoice":null;
    }
    private static String reverseKey(Windship ship){
        if(DeltaCourse.nearCape(ship.getX(),ship.getZ(),10))return "toFerryKey";
        if(DeltaCourse.nearFerry(ship.getX(),ship.getZ(),10))return "toSpindleKey";
        return vineyard(ship)?"southbay":"vineyard";
    }
    static SailOrder lakeAction(Windship ship,net.minecraft.world.entity.player.Player p){
        if(ship==null||p==null||!ship.lake()||ship.wing()||ship.isRemoved()||p.level()!=ship.level()||
                !p.isAlive()||p.isSpectator()||p.isPassenger())return null;
        if(ship.aboard(p)){
            if(ship.riverResting())return WAKE;
            if(ship.lakeUnderWay())return HOLD;
            if(ship.riverBed()&&p.isShiftKeyDown()&&SpindleRest.atBed(ship,p.getX(),p.getZ()))return REST_EVENT;
            if(!ship.mooring())return RESUME;
            if(!p.isShiftKeyDown())return CAST;
            return downKey(ship)!=null?DOWNRIVER:offersEscort(ship)?DRILL:CAST;
        }
        return !ship.lakeUnderWay()&&p.isInWater()&&p.getY()>61&&
                ship.frame().covers(p.getX(),p.getZ(),2.6)?RESCUE:null;
    }
    private static void sampleBoard(Minecraft mc){
        var key=Keys.BOARD.getKey();
        boolean down=switch(key.getType()){
            case KEYSYM -> key.getValue()>=0&&held(mc.getWindow().getWindow(),key.getValue());
            case MOUSE -> glfwGetMouseButton(mc.getWindow().getWindow(),key.getValue())==GLFW_PRESS;
            default -> Keys.BOARD.isDown();
        };
        boolean pressed=false;
        for(var k:Keys.HELM)while(k.consumeClick()){}
        while(Keys.BOARD.consumeClick())pressed=true;
        if(pressed&&!boardHeld&&mc.screen==null){
            var lake=lakeAction(vessel,mc.player);
            if(lake!=null){
                if(clock>=openAfter){Voyages.request(vessel,lake,vessel.lakeToken());openAfter=clock+8;}
            }else if(show){
                if(canRescue())choose(state,RESCUE);
                else if(state!=null&&state.has(WAKE))choose(state,WAKE);
                else open(vessel);
            }else if(ashore()&&!berth.armed())mc.setScreen(new SailClientPanel(berth));
        }
        boardHeld=down;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        clock++;
        var mc=Minecraft.getInstance();
        CrewClient.tick(mc,state);
        MooringClient.tick(mc,vessel,state);
        RaidClient.tick(mc,vessel,state);
        var p=mc.player;
        if(berth!=null&&!QuayRelease.standing(p,berth.from()))reply(berth,CANCEL);
        if(p==null||mc.level==null||!p.isAlive()||p.isSpectator()){
            track(null);
            boardHeld=false;
            while(Keys.BOARD.consumeClick()){}
            return;
        }
        if(vessel!=null&&(vessel.isRemoved()||vessel.level()!=mc.level||p.distanceToSqr(vessel)>48*48))track(null);
        boolean aboard=vessel!=null&&vessel.aboard(p);
        // Bootstrap the first interaction even if the server sent no HUD update yet.
        if(!aboard&&clock%6==0&&Math.abs(p.getY()-SailingLane.DECK_Y)<6){
            for(var ship:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(16,6,16))){
                if(!ship.wing()&&(ship.aboard(p)||lakeAction(ship,p)==RESCUE)){track(ship);aboard=ship.aboard(p);break;}
            }
        }
        if(vessel!=null&&vessel.lake()){
            show=false;
            sampleBoard(mc);
            return;
        }
        // Crossing the rail invalidates every decision from the last deck
        // visit, even if this very same ship is still within render range.
        if(!aboard&&(confirmedAboard||clock<openUntil)||aboard&&state!=null&&state.has(RESCUE))
            clearManifest();
        show=aboard||state!=null&&state.has(RESCUE)&&p.isInWater()&&p.getY()>61
                &&vessel.frame().covers(p.getX(),p.getZ(),2.6);
        if(aboard)haulingUntil=clock;
        if(!aboard){confirmedAboard=false;receipt=null;}
        SailClientPosts.tick(mc,aboard?vessel:null,state);
        SoundingClient.tick(mc,aboard?vessel:null,state);
        sampleBoard(mc);
        boolean lostFocus=focused&&!mc.isWindowActive();
        focused=mc.isWindowActive();
        boolean control=aboard&&!lostFocus&&!mc.isPaused()&&mc.getOverlay()==null
                &&(mc.screen==null||mc.screen instanceof SailClientPanel)&&SailClientHelm.enabled(state);
        if(!control)arrows=0;
        int turn=Boolean.compare((arrows&2)!=0,(arrows&1)!=0);
        int trim=Boolean.compare((arrows&4)!=0,(arrows&8)!=0);
        var order=control?helm.update(state,turn,trim,clock):helm.stop(state);
        if(order!=null&&vessel!=null&&state!=null)Voyages.request(vessel,order,state.revision());
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.screen!=null||mc.options.hideGui||mc.options.renderDebug)return;
        GuiGraphics g=event.getGuiGraphics();
        var lake=lakeAction(vessel,mc.player);
        if(lake!=null){
            String key=switch(lake){case CAST->"ready";case HOLD->"sailing";case RESCUE->"rescue";default->"resume";};
            if(lake==CAST&&vessel.river())key=reverseKey(vessel);
            String downstream=downKey(vessel);
            var board=Keys.BOARD.getTranslatedKeyMessage();
            var crouch=mc.options.keyShift.getTranslatedKeyMessage();
            Component line=lake==DOWNRIVER?Component.translatable("journey.crownatlas.lake."+downstream,crouch,board):
                    lake==DRILL?Component.translatable("journey.crownatlas.lake."+(cape(vessel)?"capeWings":"wingsReady"),crouch,board):
                    Component.translatable("journey.crownatlas.lake."+key,board);
            Component choice=lake==CAST&&(offersEscort(vessel)||downstream!=null)?Component.translatable(
                    "journey.crownatlas.lake."+(downstream!=null?downstream:cape(vessel)?"capeWings":vessel.river()?"riverWings":"wings"),crouch,board):null;
            if((lake==CAST||lake==DRILL)&&cape(vessel)&&CapeGuard.requested(mc.player,vessel)){
                var action=CapeGuard.msg("hint",crouch,board);
                if(lake==DRILL)line=action;
                else choice=action;
            }
            if(lake==CAST&&vessel.span())line=Component.translatable("journey.crownatlas.span."+
                    (LakeSpanCourse.nearBay(vessel.getX(),vessel.getZ(),12)?"bayKey":"whiteKey"),board);
            if(lake==WAKE)line=SpindleRest.msg("wait",board);
            else if(lake==REST_EVENT)line=SpindleRest.msg("rest",crouch,board);
            else if(vessel.longReach()){
                if(lake==HOLD&&vessel.restAhead())choice=vessel.span()?SailText.get("span.guide"):SpindleRest.msg("guide");
                else if(lake==RESUME)choice=!vessel.riverBed()?(vessel.span()?SailText.get("span.near"):SpindleRest.msg("near")):
                        SpindleRest.msg(SpindleRest.atBed(vessel,mc.player.getX(),mc.player.getZ())?"rest":"mat",crouch,board);
            }
            int width=Math.max(mc.font.width(line),choice==null?0:mc.font.width(choice)),bottom=choice==null?23:35;
            g.fill(7,7,15+width,bottom,0xc1191b19);
            g.fill(7,bottom-1,15+width,bottom,0xffae8a53);
            g.drawString(mc.font,line,11,11,0xfff7d594,false);
            if(choice!=null)g.drawString(mc.font,choice,11,23,0xfff2e7d1,false);
            return;
        }
        if(show&&state!=null&&state.has(WAKE)&&current(state)){
            int mid=g.guiWidth()/2,top=g.guiHeight()/2;
            g.fillGradient(0,0,g.guiWidth(),g.guiHeight(),0xec09151c,0xe319252a);
            g.drawCenteredString(mc.font,get("berth.wait"),mid,top-11,0xfff7d594);
            g.drawCenteredString(mc.font,BerthPassage.text("rise",Keys.BOARD.getTranslatedKeyMessage()),mid,top+6,0xffeee4cf);
            return;
        }
        if(!show&&!ashore()){
            if(clock<haulingUntil){
                var line=get("rescueProgress");
                g.fill(7,7,15+mc.font.width(line),22,0xc1191b19);
                g.drawString(mc.font,line,11,10,0xfff7d594,false);
            }
            return;
        }
        if(show){
            if(!SoundingClient.hud(g,mc,vessel,state))SailClientPosts.draw(g,mc);
            HookRenderer.prompt(g,mc,vessel,state);
            MooringClient.hud(g,mc,vessel,state);
            RaidClient.hud(g,mc,vessel,state);
        }
        var font=mc.font;
        var key=Keys.BOARD.getTranslatedKeyMessage();
        var prompt=get(!show?"outstandingVoyage":canRescue()?"rescue":state!=null&&state.has(REST_EVENT)?"berth.button":"openChart");
        int x=7,y=7,k=font.width(key)+8,right=x+k+font.width(prompt)+12;
        g.fill(x,y,right,y+15,0xc1191b19);
        g.fill(x,y,x+k,y+15,0xd53c5048);
        g.fill(x,y+14,x+k,y+15,0xffae8a53);
        g.drawString(font,key,x+4,y+3,0xfff7d594,false);
        g.drawString(font,prompt,x+k+6,y+3,0xffeee4cf,false);
        if(!show)return;
        y+=19;
        if(state!=null&&state.drill()&&state.owner()){
            var score=get("score").copy().append(" "+state.points()+" / 3    ")
                    .append(get("threats")).append(" "+state.threats()+" / 3");
            g.fill(x,y-2,x+font.width(score)+8,y+11,0xcf191b19);
            g.drawString(font,score,x+4,y,0xffffe5b1,false);
            y+=13;
        }else if(SailClientHelm.enabled(state)){
            var hint=Keys.cap(Keys.PORT).copy().append(" ").append(Keys.cap(Keys.STARBOARD)).append("  ").append(get(helm.direction()))
                    .append("    ").append(Keys.cap(Keys.HOIST)).append(" ").append(Keys.cap(Keys.LOWER)).append("  ")
                    .append(get(state.sail()==2?"full":state.sail()==1?"half":"reef"));
            if(font.width(hint)>g.guiWidth()-24)
                hint=get(helm.direction()).copy().append("   ").append(get(state.sail()==2?"full":state.sail()==1?"half":"reef"));
            g.fill(x,y-2,x+font.width(hint)+6,y+11,0xb2191b19);
            g.drawString(font,hint,x+2,y,0xffffe5b1);
            y+=13;
        }
        var payment=receipt();
        if(payment!=null){
            var label=payment.label();
            var delta=payment.change();
            var value=font.width(label)+font.width(delta)+26<g.guiWidth()?label.copy().append("   ").append(delta):label;
            g.fill(x,y-2,x+font.width(value)+8,y+11,0xcf191b19);
            g.drawString(font,value,x+4,y, payment.color(),false);
        }
        var message=notice();
        if(message.isEmpty()&&clock<arrivalUntil&&state!=null&&state.owner()
                &&state.stage()==ShipRecord.Stage.ARRIVAL)message="landed";
        // During pilotage a held ship cannot be steered. A recurring
        // shallows prompt must not hide the only legal order.
        if((message.isEmpty()||message.equals("risk"))&&state!=null&&state.owner()&&state.anchor()&&
                state.guardingCoast()&&state.has(RESUME))message="watchCoast.parked";
        if(message.isEmpty()&&payment==null)CrewClient.hud(g,state,x,y);
        if(message.equals("atWheel")||message.equals("hitHint")||message.equals("raider.hit"))return;
        if(!message.isEmpty()){
            Component line=get(message);
            if(message.equals("done")&&state!=null){
                if(state.stage()==ShipRecord.Stage.SIGNED||state.stage()==ShipRecord.Stage.ARRIVAL)
                    line=get(state.stage()==ShipRecord.Stage.SIGNED?"cargo":"unloadedCargo")
                            .copy().append("  ").append(cargoCount(state));
                else if(SailClientPosts.aimed()!=null)return;
            }
            // Keep the deck notice readable against a bright sail or a pale sky.
            int limit=Math.max(70,Math.min(260,g.guiWidth()-x-51));
            var lines=font.split(line,limit);
            int width=0;
            for(var row:lines)width=Math.max(width,font.width(row));
            if(width==0)return;
            if(payment!=null)y+=15;
            int bottom=y+lines.size()*(font.lineHeight+1)+1;
            g.fill(x,y-3,x+width+10,bottom,0xcf191b19);
            g.fill(x,y-3,x+1,bottom,0xffae8a53);
            for(var row:lines){
                g.drawString(font,row,x+5,y,0xfff7da9e,false);
                y+=font.lineHeight+1;
            }
        }
    }
}
