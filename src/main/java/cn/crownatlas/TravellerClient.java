package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class TravellerClient {
    private TravellerClient(){}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(Travellers.ACTOR.get(),WayfarerRenderer::new);
        event.registerEntityRenderer(Voyages.SHIP.get(),WindshipRenderer::new);
        event.registerEntityRenderer(EscortBoat.TYPE.get(),EscortBoatRenderer::new);
    }
    static void open(Travellers.Hello hello){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||!(mc.level.getEntity(hello.id()) instanceof Wayfarer actor)||
                !actor.getUUID().equals(hello.uuid()))return;
        if(mc.screen==null)mc.setScreen(new Conversation(actor,hello.session(),hello.offer()));
        else Travellers.close(actor,hello.session());
    }

    static Component text(String key){return Component.translatable("journey.crownatlas."+key);}

    @Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
    public static final class DialogueNames {
        private DialogueNames(){}
        // The portrait and the background draw the same live entity. Suppress
        // its two labels only while the title of this conversation is visible.
        @SubscribeEvent public static void name(RenderNameTagEvent event){
            var mc=Minecraft.getInstance();
            if(mc.screen instanceof Conversation ui&&ui.actor==event.getEntity()&&ui.actor.level()==mc.level)
                event.setResult(Event.Result.DENY);
        }
    }

    static final class Conversation extends Screen {
        private final Wayfarer actor;
        private String saying="greet";
        private int x,y,w,h,portrait,age;
        private final int session;
        private final WhiteSailRelay.Offer offer;
        private final Component note;
        private int extra;
        Conversation(Wayfarer actor,int session,WhiteSailRelay.Offer offer){
            super(actor.line("name"));
            this.actor=actor;
            this.session=session;
            this.offer=offer;
            note=offer==null?null:WhiteSailClient.line(offer.action()==WhiteSailRelay.Action.RETURN
                    ?"carrying":actor.role()==Wayfarer.Role.PORTER?"porter":"offer",offer.kind());
            var city=MarketLife.job(actor.identity());
            if(city!=null)saying=MarketLife.opening(city,actor);
            if(actor.harbour()!=0||FootTraffic.job(actor.identity())!=null){
                if(actor.level().isRaining())saying="rain";
                else if(actor.level().isNight())saying="night";
            }
            if(actor.role()==Wayfarer.Role.PILOT){
                var nearby=actor.level().getEntitiesOfClass(Windship.class,actor.getBoundingBox().inflate(14));
                for(var ship:nearby)if(ship.aboard(actor)){
                    saying=actor.level().isRaining()?"storm":actor.level().isNight()?"dusk":ship.mooring()?"board":"sea";
                    break;
                }
            }
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void removed(){
            if(minecraft.getConnection()!=null)Travellers.close(actor,session);
        }
        @Override public void tick(){
            var visitor=minecraft.player;
            if(visitor==null||!actor.isAlive()||visitor.distanceToSqr(actor)>37||
                    (++age>8&&actor.activity()!=Wayfarer.Activity.TALK))onClose();
        }
        @Override protected void init(){
            w=Math.min(offer==null?402:446,width-20);
            portrait=w/3;
            int column=w-portrait-26;
            extra=offer==null?0:font.wordWrapHeight(note,column)+35;
            h=Math.min(154+extra,height-16);
            x=(width-w)/2;
            y=height-h-Math.max(8,(height-h)/7);
            String local=GreenWay.ask(actor.identity());
            var city=MarketLife.job(actor.identity());
            if(city!=null)local=city.stem+".question";
            var errand=FootTraffic.job(actor.identity());
            if(errand!=null)local=errand.stem+".question";
            String ask=local!=null?local:actor.harbour()!=0?actor.portJob()+".question":switch(actor.role()){
                case NETTER -> "askPort";
                case PORTER -> "askReed";
                case TRAVELLER -> "askRidge";
                case HERB,COURIER -> "askJourney";
                case FOREMAN -> "askWharf";
                case PILOT,HAND,WATCH,MATE -> actor.role().name().toLowerCase(java.util.Locale.ROOT)+".question";
                default -> "askSea";
            };
            int a=x+portrait+13,available=w-portrait-26;
            var level=actor.level();
            String third=level.isRaining()?"rain":level.isNight()?"night":null;
            int gap=4,half=(available-gap)/2;
            if(offer!=null){
                String verb=offer.action()==WhiteSailRelay.Action.TAKE?"take":"return";
                addRenderableWidget(new Reply(a,y+h-70,available,WhiteSailClient.line(verb,offer.kind()),b->{
                    WhiteSailWire.choose(actor,session,offer);
                    onClose();
                }));
            }
            choice(ask,"talk",a,y+h-48,available);
            if(third!=null)choice(third.equals("rain")?"weatherTalk":"nightTalk",third,a,y+h-26,half);
            choice("stop",null,a+available-half,y+h-26,half);
        }
        private void choice(String key,String action,int x,int y,int w){
            addRenderableWidget(new Reply(x,y,w,text(key),b->{
                if(action==null)onClose();else saying=action;
            }));
        }
        @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta){
            g.fillGradient(0,0,width,height,0x10090a09,0x8b0e100f);
            g.fill(x-2,y-2,x+w+2,y+h+2,0xeb14110f);
            g.fill(x-1,y-1,x+w+1,y+h+1,0xffab8853);
            g.fillGradient(x,y,x+w,y+h,0xf1252420,0xf6171918);
            g.fillGradient(x+4,y+4,x+portrait,y+h-4,0xff4d534a,0xff222320);
            g.fill(x+portrait,y+4,x+portrait+1,y+h-4,0xff745e3e);
            int center=x+portrait/2,feet=y+h-12;
            int size=Math.min((h-21)/2,(portrait-10)/2);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g,center,feet,size,
                    Math.max(-20,Math.min(20,center-mouseX)),Math.max(-11,Math.min(11,feet-size*1.6f-mouseY)),actor);
            int left=x+portrait+13,right=x+w-13;
            g.drawString(font,title,left,y+14,0xfff4d49a,false);
            var trade=actor.role()==Wayfarer.Role.MATE&&SailClient.commanding(actor)
                    ?text("officerOnDuty"):actor.line("title");
            if(font.width(title)+font.width(trade)<right-left-8)
                g.drawString(font,trade,right-font.width(trade),y+14,0xffb7bbaa,false);
            g.fill(left,y+30,right,y+31,0xff715c40);
            Component line=actor.line(saying);
            if(saying.equals("talk")&&actor.role()==Wayfarer.Role.FOREMAN)
                line=Component.translatable("journey.crownatlas.foreman.to"+(4+actor.variant()),
                        SailClient.Keys.BOARD.getTranslatedKeyMessage());
            g.drawWordWrap(font,line,left,y+42,right-left,0xfff0e9d8);
            if(offer!=null){
                int top=y+h-48-extra;
                g.fill(left,top,right,top+1,0xff715c40);
                g.drawWordWrap(font,note,left,top+6,right-left,0xffefcc8f);
            }
            super.render(g,mouseX,mouseY,delta);
        }
    }

    static final class Reply extends Button {
        Reply(int x,int y,int w,Component text,OnPress press){
            super(x,y,w,18,text,press,DEFAULT_NARRATION);
        }
        @Override public void renderWidget(GuiGraphics g,int mouseX,int mouseY,float delta){
            boolean hot=isHoveredOrFocused()&&active;
            int x=getX(),y=getY();
            g.fill(x,y,x+width,y+height,hot?0xffcfab6b:0xff635740);
            g.fill(x+1,y+1,x+width-1,y+height-1,hot?0xff374b44:0xff292c28);
            renderScrollingString(g,Minecraft.getInstance().font,5,active?hot?0xffffe5b1:0xffe1d8c7:0xff969788);
        }
    }
}
