package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortWire.*;
import static java.lang.Math.*;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class EscortClient {
    private EscortClient(){}
    static final KeyMapping PARTY=new KeyMapping("journey.crownatlas.roadJob.key",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_K,"key.categories.gameplay");
    @Mod.EventBusSubscriber(modid="crownatlas",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
    public static final class Keys {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){e.register(PARTY);}
    }
    private static Hint state;
    private static int ttl;
    static boolean active(){return state!=null&&ttl>0;}
    static void hint(Hint h){state=h.stage()==Stage.HOME?null:h;ttl=65;}
    static void pulse(RoadPulse.Sample m){
        var p=Minecraft.getInstance().player;
        if(p!=null&&p.getId()==m.id()&&p.getUUID().equals(m.owner()))RoadPulse.show(m);
    }
    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent e){
        ttl=0;state=null;RoadPulse.show(null);
    }
    private static void vitality(Minecraft mc,GuiGraphics g){
        int pts=RoadPulse.meter();
        if(pts<0||pts>100)return;
        var f=mc.font;
        var meter=RoadPulse.msg("name").copy().append(" "+pts);
        int accent=RoadPulse.low()?0xffe89465:0xffb1d893;
        int l=10+f.width(meter)+6,span=95;
        g.fill(6,46,l+span+4,60,0xc91d1a16);
        g.drawString(f,meter,10,49,accent,false);
        g.fill(l,50,l+span,56,0xff5a4a38);
        g.fill(l,50,l+span*pts/100,56,accent);
        for(int i=1;i<5;i++)g.fill(l+i*19-1,50,l+i*19,56,0x942e2517);
        if(RoadPulse.low())g.drawString(f,RoadPulse.msg(pts<8?"empty":"weak"),9,63,0xffffbf96);
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null){state=null;RoadPulse.show(null);return;}
        if(!mc.isPaused()&&ttl>0&&--ttl==0)state=null;
        while(PARTY.consumeClick())if(mc.screen==null)inspect();
    }
    private static Component direction(Stage s,boolean waiting,boolean paused){
        if(waiting)return msg("wait");
        if(paused)return msg("paused");
        return switch(s){
            case FORK->msg("forkHud",key());
            case FIGHT->msg("battle");
            case ARRIVED->msg("unload");
            default->msg("follow");
        };
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();
        if(state==null||mc.options.hideGui||mc.screen!=null||mc.player==null||!mc.player.isAlive())return;
        var h=state;
        var g=event.getGuiGraphics();
        var f=mc.font;
        if(h.stage()==Stage.FIGHT)vitality(mc,g);
        var action=direction(h.stage(),h.waiting(),h.paused());
        var next=h.stage()==Stage.FIGHT?msg("alive",h.count()):msg("remaining",h.distance());
        var detail=msg("muleHp",h.hp()).copy().append("   ").append(next);
        int w=max(f.width(action),f.width(detail))+12;
        g.fill(6,6,6+w,31,0xc91d1a16);
        g.fill(6,6,8,31,h.hp()<=8?0xffd1593b:0xffc8974a);
        g.drawString(f,action,12,9,0xffffe6a8,false);
        g.drawString(f,detail,12,20,h.hp()<=8?0xffff9470:0xffded3b3,false);
        if(h.stage()!=Stage.FORK)g.drawString(f,msg("report",key()),9,34,0xfff6e7c8);
    }
    static void open(View v){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return;
        Wayfarer actor=null;
        if(v.actor()!=-1){
            if(!(mc.level.getEntity(v.actor()) instanceof Wayfarer a)||!a.getUUID().equals(v.npc()))return;
            actor=a;
        }
        if(mc.screen instanceof Panel ui&&ui.actor==actor&&v.session()==ui.offer.session()){
            ui.offer=v;ui.sending=0;ui.confirm=false;ui.age=0;ui.journal=false;ui.armory=ui.salvaging=ui.directions=false;ui.rebuild();
        }else if(mc.screen==null)mc.setScreen(new Panel(v,actor));
        else if(actor!=null)Travellers.close(actor,v.session());
    }
    static final class Panel extends Screen {
        final Wayfarer actor;
        View offer;
        private int x,y,w,h,header,side,first,row,lower,actionLine,age,sending;
        private boolean confirm;
        private final List<Order> choices=new ArrayList<>();
        private static final int INK=0xff352619,RED=0xff8a3223,GREEN=0xff26493d,GOLD=0xffffdc8d;
        Panel(View v,Wayfarer speaker){
            super(msg("title"));actor=speaker;offer=v;
        }
        void rebuild(){rebuildWidgets();}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void removed(){
            if(actor!=null&&minecraft.getConnection()!=null)Travellers.close(actor,offer.session());
        }
        @Override public void tick(){
            if(sending>0&&--sending==0){onClose();return;}
            if(++age>=870||actor!=null&&(actor.isRemoved()||minecraft.player==null||
                    actor.distanceToSqr(minecraft.player)>33||age>12&&actor.activity()!=Wayfarer.Activity.TALK))onClose();
        }
        @Override public boolean keyPressed(int key,int scan,int modifiers){
            if(PARTY.matches(key,scan)){onClose();return true;}
            return super.keyPressed(key,scan,modifiers);
        }
        private void send(Act act,int index){
            if(sending>0)return;
            if(act==Act.ABORT&&!confirm){confirm=true;rebuild();return;}
            if(act==null){
                if(confirm){confirm=false;rebuild();}
                else onClose();
                return;
            }
            sending=60;
            EscortWire.choose(offer,act,index);
            switch(act){
                case HIRE,HEAL,KIT,FOOD,GIVE,WEAPON,SHIELD,BOW,ARROWS,MAIL,TAKE_BLADE,TAKE_BOW,SELL_SPOIL,FOLLOW,STAND_DOWN,REPORT_TRACKS->{}
                default->onClose();
            }
        }
        private final class Order extends Button {
            final Act act;
            final int slot;
            Order(int left,int top,int width,int height,Act a,int index,Component label){
                super(left,top,width,height,label,b->send(a,index),DEFAULT_NARRATION);
                act=a;slot=index;
            }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
                boolean hover=active&&isHoveredOrFocused();
                int x=getX(),y=getY(),r=x+getWidth(),b=y+getHeight();
                int bg=act==Act.ABORT?0xff6c3427:act==null?0xff554230:0xff28483c;
                g.fill(x,y,r,b,0xff3e2a19);
                g.fill(x+1,y+1,r-1,b-1,!active?0xff77684e:hover?0xff78582a:bg);
                g.fill(x+1,y+1,r-1,y+2,hover?0xffffdc93:0xffb59660);
                var f=Panel.this.font;
                String line=f.plainSubstrByWidth(getMessage().getString(),getWidth()-4);
                g.drawString(f,line,x+(getWidth()-f.width(line))/2,y+(getHeight()-8)/2,
                        active?0xffffefc7:0xffdac9aa,false);
            }
        }
        Button button(Act a,int i){
            for(var o:choices)if(o.act==a&&o.slot==i)return o;
            return null;
        }
        private void add(int x,int y,int width,Act a,int i,Component title,int cost){
            var b=new Order(x,y,width,18,a,i,title);
            if(a==Act.REPORT_TRACKS)b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(title));
            b.active=offer.cash()>=cost;
            if(!b.active)b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(msg("funds")));
            choices.add(addRenderableWidget(b));
        }
        private boolean journal;
        private void readOnly(){
            int at=x+9;
            addRenderableWidget(new TravellerClient.Reply(at,actionLine,w-18,msg("back"),b->{
                journal=false;rebuild();
            }));
        }
        private void bill(GuiGraphics g,CarrierDesk.Slip slip,boolean older,int top){
            if(slip==null)return;
            int left=x+12,span=w-24;
            g.fill(left-4,top-3,x+w-8,top+12,0xffcfb582);
            var name=CarrierDesk.msg(older?"report":"tracking").copy().append("    ")
                    .append(CarrierDesk.msg("heading",CarrierDesk.label(slip.good()),
                            SailText.port(slip.good().home),SailText.port(slip.good().buyer)));
            fit(g,name,left,top,span,INK);
            fit(g,slip.summary(age),left,top+16,span,GREEN);
            if(slip.stage()==Consignment.Stage.PAID){
                fit(g,slip.costs(),left,top+29,span,INK);
                fit(g,slip.receipt(offer.cash()),left,top+42,span,INK);
            }else if(!older){
                if(slip.stage()==Consignment.Stage.BACK&&slip.price()>0)
                    fit(g,slip.costs(),left,top+29,span,INK);
                else if(slip.stage()==Consignment.Stage.OUT||slip.stage()==Consignment.Stage.BACK)
                    fit(g,CarrierDesk.msg("watch"),left,top+29,span,INK);
            }
        }
        private void ledger(GuiGraphics g,int mx,int my,float dt){
            var page=offer.cargo();
            fit(g,CarrierDesk.msg("header"),x+10,y+8,w-140,GOLD);
            var purse=msg("purse",offer.cash());
            g.drawString(font,purse,x+w-font.width(purse)-10,y+8,GOLD,false);
            bill(g,page.active(),false,header+9);
            bill(g,page.report(),true,header+9+(page.active()!=null?min(84,(actionLine-header-10)/2):0));
            super.render(g,mx,my,dt);
        }
        private boolean salvaging;
        private final net.minecraft.world.item.ItemStack[] salvageItems={
                RoadKit.pieces(Act.TAKE_BLADE)[0],RoadKit.pieces(Act.TAKE_BOW)[0]};
        private int salvageTop,salvageRow;
        private Component salvageHelp(){return offer.salvage()>=3?Waystation.msg("picket.pick"):RoadKit.msg("spoilHelp");}
        private Component closer(){return offer.salvage()>=3?Waystation.msg("picket.nearer"):RoadKit.msg("spoilHint",key());}
        private boolean withinReach(){return offer.salvage()==2||offer.salvage()==4;}
        private void salvageButtons(){
            salvageTop=header+min(52,max(23,(actionLine-header)/3));
            salvageRow=min(44,(actionLine-salvageTop-3)/2);
            for(int i=0;i<2;i++){
                var stack=salvageItems[i];
                int durability=stack.getMaxDamage();
                var label=RoadKit.msg(i==0?"tapBlade":"tapBow",durability-stack.getDamageValue(),durability);
                add(x+36,salvageTop+i*salvageRow+max(0,(salvageRow-30)/2),w-48,i==0?Act.TAKE_BLADE:Act.TAKE_BOW,0,label,0);
                var tip=RoadKit.msg("spoilCarry").copy().append("\n").append(value(i));
                choices.get(i).setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
            }
            addRenderableWidget(new TravellerClient.Reply(x+7,actionLine,w-14,RoadKit.msg("spoilSkip"),b->{
                if(sending==0){salvaging=false;rebuild();}
            }));
        }
        private Component value(int i){
            var item=new RoadLoad.View((int)RoadLoadItems.stack(salvageItems[i]));
            return RoadKit.msg("spoilValue",item.kg(),RoadResale.SILVER);
        }
        private void salvagePage(GuiGraphics g,int mx,int my,float dt){
            fit(g,RoadKit.msg("salvage"),x+10,y+8,w-20,GOLD);
            int yy=header+5;
            for(var line:font.split(salvageHelp().copy().append("\n").append(RoadKit.msg("pickupHint")),w-22)){
                if(yy+font.lineHeight>salvageTop)break;
                g.drawString(font,line,x+11,yy,GREEN,false);yy+=font.lineHeight;
            }
            for(int i=0;i<2;i++){
                int top=salvageTop+i*salvageRow,icon=top+(salvageRow-16)/2;
                g.fill(x+6,top,x+w-6,top+salvageRow-1,i==0?0xffdbc08d:0xffe1c999);
                g.renderItem(salvageItems[i],x+12,icon);
                g.renderItemDecorations(font,salvageItems[i],x+12,icon);
                if(salvageRow>=30)fit(g,value(i),x+38,top+(salvageRow-30)/2+20,w-50,GREEN);
            }
            super.render(g,mx,my,dt);
        }
        private boolean armory;
        private boolean directions;
        private static final Act[] PURCHASES={Act.WEAPON,Act.SHIELD,Act.BOW,Act.ARROWS,Act.MAIL};
        private static final String[] PIECES={"blade","shield","bow","quiver","mail"};
        private int kitStart,kitHeight,kitLabel;
        private void gearButtons(){
            kitStart=header+(h<205?20:32);
            kitHeight=min(25,(actionLine-kitStart-25)/PURCHASES.length);
            kitLabel=min(154,w/2-3);
            for(int i=0;i<PURCHASES.length;i++){
                var a=PURCHASES[i];
                int at=kitStart+i*kitHeight+(kitHeight-18)/2;
                add(x+31,at,kitLabel,a,0,RoadKit.msg(PIECES[i],a.price),a.price);
                var button=choices.get(i);
                var hint=RoadKit.msg(PIECES[i]+"Tip").copy();
                if(i<3)hint.append("\n").append(RoadPulse.msg("tip"));
                if(!button.active)hint.append("\n").append(msg("funds"));
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(hint));
            }
            int back=w-14;
            if(offer.resale()>0&&offer.resale()<=salvageItems.length){
                back=(w-16)/3;
                var item=salvageItems[offer.resale()-1];
                add(x+9+back,actionLine,w-16-back,Act.SELL_SPOIL,0,
                        RoadKit.msg("sell",item.getHoverName(),RoadResale.SILVER),0);
                choices.get(PURCHASES.length).setTooltip(net.minecraft.client.gui.components.Tooltip.create(RoadKit.msg("resale")));
            }
            addRenderableWidget(new TravellerClient.Reply(x+7,actionLine,back,RoadKit.msg("back"),b->{
                if(sending==0){armory=false;rebuild();}
            }));
        }
        private void equipment(GuiGraphics g,int mx,int my,float dt){
            fit(g,RoadKit.msg("title"),x+10,y+8,w-125,GOLD);
            var money=RoadKit.msg("total",offer.cash());
            g.drawString(font,money,x+w-font.width(money)-10,y+8,GOLD,false);
            var skill=RoadPulse.msg("level",offer.skill(),4*offer.skill());
            fit(g,skill,x+10,header+4,w-18,GREEN);
            if(kitStart-header>=27)fit(g,RoadPulse.msg(offer.skill()>=3?"limit":"how"),x+10,header+16,w-18,INK);
            int right=x+w-9,desc=x+kitLabel+38;
            for(int i=0;i<PURCHASES.length;i++){
                int top=kitStart+i*kitHeight;
                g.fill(x+6,top,right+3,top+kitHeight-1,i%2==0?0xffdbc08d:0xffe1c999);
                var items=illustrations[i];
                g.renderItem(items[0],x+10,top+(kitHeight-16)/2);
                // A smaller inventory window falls back to actual item icons
                // and the same complete keyboard-accessible tooltips.
                var text=RoadKit.msg(PIECES[i]+"Tip");
                if(kitHeight>=21&&right-desc>167&&font.split(text,right-desc).size()<=2){
                    var lines=font.split(text,right-desc);
                    int yy=top+(kitHeight-lines.size()*font.lineHeight)/2;
                    for(var line:lines){g.drawString(font,line,desc,yy,INK,false);yy+=font.lineHeight;}
                }else{
                    int left=desc;
                    for(var it:items)if(left+17<right){
                        g.renderItem(it,left,top+(kitHeight-16)/2);
                        g.renderItemDecorations(font,it,left,top+(kitHeight-16)/2);
                        left+=19;
                    }
                }
            }
            var lines=font.split(RoadKit.msg("intro"),w-20);
            int top=kitStart+kitHeight*PURCHASES.length+2;
            for(var line:lines)if(top+font.lineHeight<actionLine-2){
                g.drawString(font,line,x+10,top,GREEN,false);top+=font.lineHeight;
            }
            super.render(g,mx,my,dt);
        }
        private final net.minecraft.world.item.ItemStack[][] illustrations=java.util.Arrays.stream(PURCHASES)
                .map(RoadKit::pieces).toArray(net.minecraft.world.item.ItemStack[][]::new);
        private record Option(Act act,Component label){}
        @Override protected void init(){
            choices.clear();
            w=min(468,width-8);h=min(234,height-6);
            x=(width-w)/2;y=(height-h)/2;
            header=y+22;
            side=actor==null?0:min(83,w/5);
            first=y+max(60,h-149);
            row=max(20,min(24,(h-126)/3));
            lower=first+row*3;actionLine=y+h-24;
            var c=offer.team();var at=offer.place();
            if(journal){readOnly();return;}
            if(armory){gearButtons();return;}
            if(salvaging){salvageButtons();return;}
            if(directions){
                addRenderableWidget(new TravellerClient.Reply(x+7,actionLine,w-14,Waystation.msg("roads.return"),b->{
                    directions=false;rebuild();
                }));
                return;
            }
            if(actor==null&&offer.cargo().present()&&!confirm){
                addRenderableWidget(new TravellerClient.Reply(x+w-97,lower+2,88,CarrierDesk.msg("show"),b->{
                    if(sending==0){journal=true;rebuild();}
                }));
            }
            var opts=new ArrayList<Option>();
            if(confirm)opts.add(new Option(Act.ABORT,msg("confirm")));
            else{
                for(int i=0;i<GUARDS;i++){
                    int right=x+w-8,top=first+row*i+(row-18)/2;
                    if(permitted(c,at,Act.HIRE,i))add(right-94,top,94,Act.HIRE,i,msg("hire"),HIRE);
                    if(permitted(c,at,Act.KIT,i)){
                        add(right-88,top,88,Act.KIT,i,msg("kit"),ARM);
                        right-=90;
                    }
                    if(permitted(c,at,Act.HEAL,i))add(right-72,top,72,Act.HEAL,i,msg("care"),HEAL);
                }
                if(at!=Place.FIELD&&!c.active()){
                    if(permitted(c,at,Act.FOOD,0))add(x+w-115,lower+1,107,Act.FOOD,0,msg("quote",offer.cost()),offer.cost());
                    add(x+w-115,lower+21,107,Act.WEAPON,0,msg("personal"),ARM);
                }
                if(at==Place.FARM&&!c.active()&&offer.tracks())opts.add(new Option(Act.REPORT_TRACKS,msg("signOffer")));
                if(permitted(c,at,Act.START,0))opts.add(new Option(Act.START,msg("departure")));
                if(at==Place.FIELD&&!c.active()&&c.count()>0){
                    if(offer.following())opts.add(new Option(Act.STAND_DOWN,Waystation.msg("party.standDown")));
                    else if(offer.mayCall())opts.add(new Option(Act.FOLLOW,Waystation.msg("party.setOut")));
                }
                if(permitted(c,at,Act.DIRECT,0)){
                    opts.add(new Option(Act.DIRECT,msg("main",HIGH)));
                    opts.add(new Option(Act.WOODS,msg("bypass",LOW)));
                }
                if(permitted(c,at,Act.GIVE,0))opts.add(new Option(Act.GIVE,msg("finish",c.pay())));
                if(permitted(c,at,Act.WALK,0))opts.add(new Option(Act.WALK,msg("resume")));
                if(permitted(c,at,Act.STOP,0))opts.add(new Option(Act.STOP,msg("stop")));
                if(permitted(c,at,Act.GUARD,0))opts.add(new Option(Act.GUARD,msg("withdraw")));
                if(permitted(c,at,Act.ATTACK,0))opts.add(new Option(Act.ATTACK,msg("attack")));
                if(c.active())opts.add(new Option(Act.ABORT,msg("flee")));
            }
            opts.add(new Option(null,msg(confirm?"back":"close")));
            boolean store=at!=Place.FIELD&&!c.active()&&!confirm;
            boolean ask=store&&at==Place.FARM;
            boolean spoils=at==Place.FIELD&&offer.salvage()!=0&&!confirm;
            int step=(w-12)/(opts.size()+(store||spoils?1:0)+(ask?1:0));
            if(spoils){
                var b=new TravellerClient.Reply(x+7+step*opts.size(),actionLine,step-2,RoadKit.msg("salvage"),button->{
                    if(sending==0&&withinReach()){salvaging=true;rebuild();}
                });
                b.active=withinReach();
                b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(b.active?salvageHelp():closer()));
                addRenderableWidget(b);
            }
            if(ask)addRenderableWidget(new TravellerClient.Reply(x+7+step*(opts.size()+1),actionLine,step-2,
                    Waystation.msg("roads.ask"),b->{if(sending==0){directions=true;rebuild();}}));
            if(store)addRenderableWidget(new TravellerClient.Reply(x+7+step*opts.size(),actionLine,step-2,
                    RoadKit.msg("open"),b->{if(sending==0){armory=true;rebuild();}}));
            for(int i=0;i<opts.size();i++){
                var opt=opts.get(i);
                add(x+7+step*i,actionLine,step-2,opt.act,0,opt.label,0);
            }
        }
        private Component intro(){
            var c=offer.team();
            if(offer.message()!=null)return offer.message();
            if(offer.salvage()!=0)return withinReach()?salvageHelp():closer();
            if(offer.resale()>0)return RoadKit.msg("sellOffer");
            if(!c.active()&&offer.place()==Place.FIELD&&c.count()>0){
                if(offer.following())return Waystation.msg(offer.gathered()==0?"party.meet":"party.guardian");
                return Waystation.msg(offer.mayCall()?"party.ready":"party.wait");
            }
            if(c.stage==Stage.FORK)return msg("fork");
            if(c.active()&&offer.place()==Place.SHELTER&&c.stage!=Stage.ARRIVED)return msg("noPay");
            if(c.active())return direction(c.stage,false,c.paused);
            return switch(offer.place()){
                case FARM->msg(c.last==Result.NONE?"request":c.last==Result.DELIVERED?"return":"lost");
                case SHELTER->msg(c.last!=Result.NONE&&c.last!=Result.DELIVERED?"missing":"shelter");
                case FIELD->msg("origin",4,45);
            };
        }
        private void fit(GuiGraphics g,Component t,int left,int top,int width,int color){
            if(width<10)return;
            g.drawString(font,font.plainSubstrByWidth(t.getString(),width),left,top,color,false);
        }
        private void info(GuiGraphics g){
            var c=offer.team();
            int left=x+10+side,room=x+w-8-left;
            var name=actor!=null?actor.line("name").copy().append("   ").append(actor.line("title")):Waystation.msg("party.open");
            var cash=msg("purse",offer.cash());
            var load=offer.load();
            var burden=load.slowPercent()>0?
                    Component.translatable("journey.crownatlas.load.heavy",load.kg(),load.limitKg(),load.slowPercent()):
                    Component.translatable("journey.crownatlas.load.normal",load.kg(),load.limitKg());
            int endCash=x+w-font.width(cash)-20;
            int startLoad=max(x+67,endCash-font.width(burden));
            fit(g,name,x+10,y+8,startLoad-x-18,GOLD);
            fit(g,burden,startLoad,y+8,endCash-startLoad,load.slowPercent()>0?0xffffa882:0xffe9dfc8);
            g.drawString(font,cash,x+w-font.width(cash)-10,y+8,GOLD,false);
            if(actor!=null){
                int start=x+6,end=x+side+4,base=w>=390?lower-2:first-2;
                g.fill(start,header,end,base,0xff4a3829);
                g.fill(start+1,header+1,end-1,base-1,0xff725a40);
                int cx=(start+end)/2,feet=base-4;
                int size=min((base-header-7)*10/19,(end-start)*3/4);
                InventoryScreen.renderEntityInInventoryFollowsMouse(g,cx,feet,size,4,-2,actor);
            }
            int top=header+4;
            var lines=font.split(intro(),room);
            for(var line:lines){
                if(top+font.lineHeight>first-23)break;
                g.drawString(font,line,left,top,INK,false);top+=font.lineHeight+1;
            }
            Component purpose;
            if(c.stage==Stage.FORK)purpose=offer.camp()>0?Component.translatable("journey.crownatlas.camp.forkWarn",offer.camp()):
                    offer.camp()==0?Component.translatable("journey.crownatlas.camp.forkSafe"):
                    offer.camp()==-3?Waystation.msg("camp.forkUnknown"):
                    offer.camp()==-2?Component.translatable("journey.crownatlas.camp.closed"):msg("choice");
            else if(c.active())purpose=msg("muleHp",(int)ceil(c.hp[MULE])).copy().append("    ")
                    .append(c.stage==Stage.ROAD?msg("offer",HIGH,LOW):msg("wage",c.pay()));
            else if(offer.place()==Place.FIELD&&offer.message()!=null&&
                    offer.message().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text&&
                    (text.getKey().equals("journey.crownatlas.land.goalFeed")||
                     text.getKey().equals("journey.crownatlas.land.goalIron")))purpose=LandTradeWire.msg("handoff");
            else if(offer.place()==Place.FIELD&&c.count()>0)purpose=Waystation.msg("party.sash");
            else if(offer.place()==Place.FARM)purpose=msg("offer",HIGH,LOW).copy().append("    ").append(msg("decide"));
            else purpose=msg(offer.place()==Place.SHELTER?"shelterHelp":"fieldHelp");
            fit(g,purpose,left,first-24,room,GREEN);
            var stock=msg("morale",c.morale,c.food);
            fit(g,stock,left,first-12,room,INK);
            int width=font.width(stock)+12;
            var count=c.active()?msg("hiredCount",c.count()):offer.following()?
                    Waystation.msg("party.present",offer.gathered(),c.count()):Waystation.msg("party.stationed",c.count());
            fit(g,count,left+width,first-12,room-width,INK);
        }
        private int rowStart(){return x+6+(w>=390?side:0);}
        int rowX(){return rowStart()+12;}
        int rowY(int slot){return first+row*slot+row/2;}
        private Component titleFor(Company c,int slot){
            return msg("name"+c.name(slot)).copy().append("  ").append(msg("service."+
                    switch(c.serviceBonus(slot)){case 2->"veteran";case 1->"hand";default->"novice";}));
        }
        private void recordCard(GuiGraphics g,Company c,int i,int mx,int my){
            var lines=new ArrayList<Component>();
            boolean alive=c.hp[i]>0;
            var name=alive?titleFor(c,i):msg("name"+c.name(i)).copy().append("  ").append(msg("dead"));
            lines.add(name.copy().withStyle(net.minecraft.ChatFormatting.GOLD));
            lines.add(msg("service.service",c.trips[i]));
            if(alive){
                int skill=c.serviceBonus(i);
                lines.add(msg("service."+(c.kit(i)?"mail":"plain")));
                // Same base damage and vanilla swords as RoadFighter.gear.
                lines.add(msg("service.attack",(c.kit(i)?6:5)+skill));
                if(skill>0)lines.add(msg("service.bonus",skill).copy().withStyle(net.minecraft.ChatFormatting.GREEN));
                var next=switch(skill){
                    case 0 -> msg("service.first");
                    case 1 -> msg("service.next",3-c.trips[i]);
                    default -> msg("service.cap");
                };
                lines.add(next.copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            }else lines.add(msg("service.lost").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            g.renderTooltip(font,lines,java.util.Optional.empty(),mx,my);
        }
        @Override public void render(GuiGraphics g,int mx,int my,float dt){
            renderBackground(g);
            var c=offer.team();
            g.fill(x-1,y-1,x+w+1,y+h+1,0xff1c140e);
            g.fill(x,y,x+w,y+h,0xffc69d62);
            g.fill(x+2,y+2,x+w-2,y+h-2,0xff352519);
            g.fill(x+4,header-2,x+w-4,actionLine-2,0xffead5a7);
            if(journal){ledger(g,mx,my,dt);return;}
            if(armory){equipment(g,mx,my,dt);return;}
            if(salvaging){salvagePage(g,mx,my,dt);return;}
            if(directions){
                fit(g,Waystation.msg("roads.where",Waystation.town(0)),x+10,y+8,w-20,GOLD);
                WaystationClient.directions(g,font,0,x+12,header+8,w-24,actionLine-9);
                super.render(g,mx,my,dt);return;
            }
            info(g);
            int start=rowStart(),hover=-1;
            for(int i=0;i<GUARDS;i++){
                int top=first+i*row;
                g.fill(start,top,x+w-6,top+row-1,i%2==0?0xffdbc08d:0xffe1c999);
                g.fill(start,top,start+2,top+row-1,c.hp[i]<=0?0xff926a4a:c.withdrawn(i)?RED:GREEN);
                int edge=x+w-10;
                for(Order item:choices)if(item.slot==i&&item.getY()>=top&&item.getY()<top+row)edge=min(edge,item.getX()-2);
                boolean hired=c.issue[i]>0;
                Component name=hired?msg("name"+c.name(i)):msg("hireNow");
                if(hired&&mx>=start+2&&mx<edge&&my>=top&&my<top+row-1){
                    hover=i;
                    g.fill(start+2,top,edge,top+row-1,0x38fff3c1);
                }
                Component status=msg(c.hp[i]<=0?hired?"dead":"empty":c.withdrawn(i)?"hiding":c.hp[i]<FULL?"wounded":"standing");
                int left=start+6,room=edge-left;
                if(c.hp[i]>0){
                    var health=msg("hp",(int)ceil(c.hp[i]));
                    var headline=titleFor(c,i).copy().append("   ").append(health);
                    fit(g,font.width(headline)<=room?headline:name.copy().append("  ").append(health),left,top+2,room,INK);
                    var details=msg(c.kit(i)?"armour":"cloth").copy().append("  ").append(status);
                    if(c.trips[i]>0)details.append("   ").append(msg("days",c.trips[i]));
                    fit(g,details,left,top+row-10,room,c.withdrawn(i)?RED:GREEN);
                }else fit(g,hired?name.copy().append("    ").append(status):name,left,top+row/2-4,room,hired?RED:INK);
            }
            int room=w-(offer.place()!=Place.FIELD&&!c.active()?128:actor==null&&offer.cargo().present()?110:18);
            var roll=msg("family",c.delivered,c.failed,c.dead);
            fit(g,roll,x+10,lower+3,room,INK);
            if(c.count()>0){
                var hint=msg("service.inspect");
                if(font.width(roll)+12+font.width(hint)<=room)
                    g.drawString(font,hint,x+10+room-font.width(hint),lower+3,GREEN,false);
            }
            fit(g,msg("foodPrice",offer.cost(),offer.tomorrow()),x+10,lower+15,room,GREEN);
            var trend=msg(offer.cost()<2?"reliefTag":offer.cost()>2?"shortageTag":"normalTag");
            if(lower+37<=actionLine-2)fit(g,trend,x+10,lower+27,room,offer.cost()>2?RED:INK);
            if(lower+49<=actionLine-2){
                var hint=c.active()?msg("healHint"):offer.place()==Place.FARM?
                        Waystation.msg("party.first",key()):offer.place()==Place.FIELD&&offer.following()?
                        Waystation.msg("party.auto"):Waystation.msg("party.wounds");
                fit(g,hint,x+10,lower+39,room,INK);
            }
            super.render(g,mx,my,dt);
            if(hover>=0)recordCard(g,c,hover,mx,my);
        }
    }
}
