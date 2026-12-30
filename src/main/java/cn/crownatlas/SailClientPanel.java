package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static cn.crownatlas.SailOrder.*;
import static cn.crownatlas.SailText.*;
import static org.lwjgl.glfw.GLFW.*;

/** A live manifest. Buttons are a projection of the current server offer. */
final class SailClientPanel extends Screen {
    private static final int GOLD=0xfff4d49a,INK=0xfff0e9d8,MUTED=0xffb7bbaa;
    private static final int EDGE=0xff715c40;
    private SailState state;
    private final QuayRelease.View berth;
    private int x,y,w,h,left,right,hintSpace;
    private boolean compact,confirm;

    SailClientPanel(SailState state){
        super(get("openChart"));
        this.state=state;
        berth=null;
    }
    SailClientPanel(QuayRelease.View shore){
        super(get("outstandingVoyage"));
        berth=shore;
    }
    private boolean outstanding(){return berth!=null||state.has(ABANDON);}
    private boolean live(){return berth==null?SailClient.current(state):SailClient.atQuay(berth);}
    void update(SailState previous,SailState s){
        if(berth!=null||state!=previous||state.entity()!=s.entity()||!state.ship().equals(s.ship())||s.has(RESCUE)){onClose();return;}
        boolean changed=state.options()!=s.options()||state.stage()!=s.stage()||state.to()!=s.to()
                ||state.drill()!=s.drill()||state.manual()!=s.manual()||state.sail()!=s.sail()
                ||state.pilotage()!=s.pilotage()||state.anchor()!=s.anchor()
                ||confirm&&state.revision()!=s.revision();
        if(changed)confirm=false;
        state=s;
        if(changed&&minecraft!=null)rebuildWidgets();
    }
    @Override public void removed(){
        if(berth!=null)SailClient.reply(berth,CANCEL);
        confirm=false;
        super.removed();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        if(!live())onClose();
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(SailClient.Keys.BOARD.matches(key,scan)&&SailClient.modified(SailClient.Keys.BOARD,mods)){
            if(SailClient.toggleReady())onClose();
            return true;
        }
        // Poll the helm once a tick; arrow repeats must not also move focus.
        if(SailClient.steer(key,scan,mods,false,true))return true;
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean keyReleased(int key,int scan,int mods){
        if(SailClient.steer(key,scan,mods,false,false))return true;
        return super.keyReleased(key,scan,mods);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0&&super.mouseClicked(x,y,button))return true;
        int mods=(hasShiftDown()?GLFW_MOD_SHIFT:0)|(hasControlDown()?(net.minecraft.client.Minecraft.ON_OSX?
                GLFW_MOD_SUPER:GLFW_MOD_CONTROL):0)|(hasAltDown()?GLFW_MOD_ALT:0);
        if(SailClient.Keys.BOARD.matchesMouse(button)&&SailClient.modified(SailClient.Keys.BOARD,mods)){onClose();return true;}
        if(SailClient.steer(button,0,mods,true,true))return true;
        return button!=0&&super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        SailClient.steer(button,0,0,true,false);
        return super.mouseReleased(x,y,button);
    }
    private void group(List<List<SailOrder>> rows,int columns,SailOrder... choices){
        List<SailOrder> row=new ArrayList<>();
        for(var action:choices)if(state.has(action)){
            if(row.size()==columns){rows.add(row);row=new ArrayList<>();}
            row.add(action);
        }
        if(!row.isEmpty())rows.add(row);
    }
    private List<List<SailOrder>> rows(){
        List<List<SailOrder>> rows=new ArrayList<>();
        switch(state.stage()){
            case BERTH -> {
                group(rows,2,TO4,TO5,TO6,TO7,TO8);
                group(rows,2,PASSAGE,HAND,WATCH,CAPTAIN);
            }
            case SIGNED -> {
                group(rows,1,PROTECT,PLAIN);
                group(rows,2,LOAD,CAST,HELM,CANCEL);
            }
            case SAILING -> {
                group(rows,1,CEDE);
                group(rows,2,REST_EVENT,REST_PORT,WAKE);
                if(state.drill())group(rows,2,RETIRE,HOLD,RESUME);
                else {
                    group(rows,2,HELM,RELEASE,HOLD,RESUME);
                    if(SailClientHelm.enabled(state))group(rows,3,REEF,HALF,FULL);
                    else group(rows,2,LOOKOUT,REPAIR,DRILL,ESCORT,RECALL);
                }
            }
            case ARRIVAL -> group(rows,2,UNLOAD,SETTLE);
        }
        return rows;
    }
    @Override protected void init(){
        var rows=berth==null?rows():List.<List<SailOrder>>of();
        w=Math.min(236,width-16);
        h=berth!=null?152:outstanding()?128:148+21*rows.size();
        compact=h>height-12;
        if(compact)h=berth!=null?height-12:111+19*rows.size();
        hintSpace=SailClientHelm.enabled(state)?Math.min(Math.max(0,height-h-12),
                Math.max(0,font.split(SailClient.Keys.hint(),w-20).size()-2)*font.lineHeight):0;
        h+=hintSpace;
        x=width-w-10;y=Math.max(6,(height-h)/2);
        left=x+10;right=x+w-10;
        if(outstanding()){
            // Keep the final action away from the initial press. A stray
            // double click on the right will back out, never end a passage.
            int half=(right-left-4)/2;
            boolean armed=confirm;
            // Keyboard navigation should encounter the safe choice first.
            addRenderableWidget(new TravellerClient.Reply(armed?right-half:left,y+h-26,half,
                    get(armed?"cancelAbandon":"close"),b->onClose()));
            addRenderableWidget(new TravellerClient.Reply(armed?left:right-half,y+h-26,half,get("abandon"),b->{
                if(armed!=confirm||!outstanding()||!live())return;
                if(berth!=null){
                    if(SailClient.reply(berth,armed?ABANDON:OPEN)){
                        if(armed)onClose();
                        else {confirm=true;rebuildWidgets();}
                    }
                    return;
                }
                confirm=!armed;
                if(armed)SailClient.choose(state,ABANDON);
                rebuildWidgets();
            }));
            return;
        }
        int top=y+(compact?87:117)+hintSpace;
        for(var row:rows){
            int size=(right-left+4)/row.size();
            for(int i=0;i<row.size();i++){
                var order=row.get(i);
                int bx=left+i*size;
                int bw=i+1==row.size()?right-bx:size-4;
                var label=order==SETTLE&&state.job()==ShipRecord.Job.PASSAGE?get("finish"):action(order);
                if(order.destination()!=0)label=get("next").copy().append("  →  ").append(label);
                var button=addRenderableWidget(new TravellerClient.Reply(bx,top,bw,label,
                        b->{
                            if(SailClient.choose(state,order)&&(order==REST_EVENT||order==REST_PORT||order==WAKE))onClose();
                        }));
                String help=switch(order){
                    case LOAD,UNLOAD -> "helpLoad";
                    case LOOKOUT -> "helpLook";
                    case REPAIR -> "helpSail";
                    case HELM -> "helpHelm";
                    case DRILL -> "hitHint";
                    case ESCORT -> "escort.help";
                    case CEDE -> "pursuit.cost";
                    case REST_EVENT,REST_PORT -> "berth.rest";
                    default -> "";
                };
                if(!help.isEmpty())button.setTooltip(Tooltip.create(get(help)));
                if(order==PROTECT)button.setTooltip(Tooltip.create(
                        Component.translatable(state.job()==ShipRecord.Job.WATCH?
                                "journey.crownatlas.watchCoast.guard":"journey.crownatlas.watchCoast.detail",
                                ShipRecord.PROTECTION_PAY)));
                if(order==PASSAGE){
                    var fare=Component.translatable("journey.crownatlas.fareCost",amount(VoyageBook.FARE,"money"));
                    if(state.balance()<VoyageBook.FARE)fare.append("\n").append(get("fareShort"));
                    button.setTooltip(Tooltip.create(fare));
                }
                if((order==WATCH||order==CAPTAIN||order==HAND)&&Freight.kind(FreightClient.carried(minecraft.player),1)!=null){
                    button.active=false;
                    button.setTooltip(Tooltip.create(FreightClient.msg("capacity")));
                }
                if(order==FULL&&state.sail()==2||order==HALF&&state.sail()==1||order==REEF&&state.sail()==0)
                    button.active=false;
            }
            top+=compact?19:21;
        }
        addRenderableWidget(new TravellerClient.Reply(left,y+h-(compact?22:27),right-left,get("close"),b->onClose()));
    }
    private static Component amount(long n,String unit){
        return Component.literal(n+" ").append(get(unit));
    }
    private Component position(){
        if(!state.owner())return get("free");
        return get(switch(state.job()){
            case PASSAGE -> "ticket";
            case HAND -> "hand.title";
            case WATCH -> "watch.title";
            case CAPTAIN -> "mate.title";
        });
    }
    private void pair(GuiGraphics g,int row,String label,Component value){
        int dy=outstanding()?34:compact?32+11*row:46+14*row;
        var caption=get(label);
        if(font.width(caption)+font.width(value)+6<=right-left)
            g.drawString(font,caption,left,y+dy,MUTED,false);
        g.drawString(font,value,right-font.width(value),y+dy,INK,false);
    }
    private void badge(GuiGraphics g,int x,int y){
        g.fill(x+7,y,x+8,y+12,GOLD);
        for(int i=0;i<5;i++){
            g.fill(x+5-i,y+3+i,x+7,y+4+i,INK);
            g.fill(x+9,y+4+i,x+10+i,y+5+i,GOLD);
        }
        g.fill(x,y+10,x+15,y+11,INK);
        g.fill(x+2,y+11,x+13,y+12,INK);
        g.fill(x+4,y+13,x+12,y+14,0xff80a497);
    }
    /** The cargo belongs to the person. Never infer their balance or
     * ownership from the number of wage crates visible on a nearby ship. */
    private void belongings(GuiGraphics g,int mx,int my){
        int note=FreightClient.receipt(minecraft.player);
        if(note==0)return;
        int count=Freight.kind(note,1)==null?1:2;
        boolean stowed=Freight.worn(note)==0;
        int space=Math.min(185,x-17);
        if(space<45)return;
        boolean narrow=space<132;
        int edge=x-space-9,at=edge+7,span=space-14;
        int cost=0;
        var lines=new ArrayList<Component>();
        var colors=new ArrayList<Integer>();
        lines.add(FreightClient.msg(stowed?"stowed":"pack",count,2));colors.add(GOLD);
        for(int i=0;i<count;i++){
            var kind=Freight.kind(note,i);
            var cord=Freight.cord(note,i);
            cost+=kind.cost;
            var name=FreightClient.name(kind);
            lines.add(FreightClient.msg("carry",FreightClient.name(cord),name));
            colors.add(FreightClient.colour(cord));
            lines.add(FreightClient.msg("rumor",port(kind.buyer),Freight.note(note,i),name));
            colors.add(MUTED);
        }
        lines.add(FreightClient.msg("cost",cost));colors.add(INK);
        lines.add(FreightClient.msg(stowed?"ship":count>1?"capacity":"choice"));colors.add(MUTED);
        int full=17;
        for(var line:lines)full+=font.wordWrapHeight(line,span)+5;
        narrow|=full>height-14;
        int panel=narrow?36+count*19:full;
        int py=Math.min(height-7-panel,y);
        g.fill(edge-1,py-1,edge+space+1,py+panel+1,0xffab8853);
        g.fillGradient(edge,py,edge+space,py+panel,0xf9242420,0xfa141718);
        int top=py+8;
        if(!narrow){
            for(int k=0;k<lines.size();k++){
                var line=lines.get(k);
                g.drawWordWrap(font,line,at,top,span,colors.get(k));
                top+=font.wordWrapHeight(line,span)+5;
                if(k==0||k==2*count)g.fill(at,top-3,at+span,top-2,EDGE);
            }
        }else{
            g.drawCenteredString(font,""+count+"/2",edge+space/2,top,GOLD);
            for(int i=0;i<count;i++){
                var name=FreightClient.name(Freight.kind(note,i));
                top+=18;
                g.fill(edge+3,top-3,edge+5,top+12,FreightClient.colour(Freight.cord(note,i)));
                g.drawString(font,font.substrByWidth(name,span).getString(),at,top,INK,false);
            }
            if(mx>=edge&&mx<edge+space&&my>=py&&my<py+panel){
                var wrap=new ArrayList<net.minecraft.util.FormattedCharSequence>();
                for(var line:lines)wrap.addAll(font.split(line,Math.min(194,width-30)));
                g.renderTooltip(font,wrap,mx,my);
            }
        }
    }
    private void manifest(GuiGraphics g){
        var route=port(state.from()).copy().append("  →  ").append(port(state.to()));
        var role=position();
        boolean signed=state.stage()==ShipRecord.Stage.SIGNED&&state.owner();
        boolean freight=state.job()==ShipRecord.Job.CAPTAIN||state.job()==ShipRecord.Job.HAND;
        boolean arrived=state.stage()==ShipRecord.Stage.ARRIVAL;
        boolean cargoAtPort=arrived&&freight&&state.load()+state.delivered()>0;
        boolean showRole=!signed&&(!arrived||cargoAtPort);
        if(showRole&&font.width(route)+font.width(role)>right-left-5)
            route=port(state.from()).copy().append("→").append(port(state.to()));
        int routeY=y+(compact?21:31);
        g.drawString(font,route,left,routeY,GOLD,false);
        if(showRole&&font.width(route)+font.width(role)<=right-left-5)
            g.drawString(font,role,right-font.width(role),routeY,MUTED,false);
        if(state.stage()==ShipRecord.Stage.SAILING){
            pair(g,0,"distance",amount(state.metres(),"meters"));
            if(state.drill()&&state.owner()){
                pair(g,1,"score",Component.literal(""+state.points()));
                pair(g,2,"threats",Component.literal(""+state.threats()));
            }else{
                var speed=Component.literal((Math.round(state.speed()*10)/10f)+" ").append(get("courseUnit"));
                pair(g,1,"speed",speed);
                int bearing=Math.floorMod(Math.round(state.yaw())+180,360);
                var heading=Component.literal(bearing+"°    ").append(get(state.sail()==2?"full":state.sail()==1?"half":"reef"));
                pair(g,2,"course",heading);
            }
        }else{
            pair(g,0,"balance",amount(state.balance(),"money"));
            if(arrived&&state.owner()&&state.job()!=ShipRecord.Job.PASSAGE)
                pair(g,1,"earned",amount(state.wage(),"money"));
            else if(arrived&&state.owner())pair(g,1,"fareSettled",amount(VoyageBook.FARE,"money"));
            else if(signed)pair(g,1,"aboard",role);
            else pair(g,1,"fare",amount(VoyageBook.FARE,"money"));
            if(cargoAtPort)pair(g,2,"unloadedCargo",SailClient.cargoCount(state));
            else if(arrived)pair(g,2,"aboard",role);
            else if(signed&&freight)pair(g,2,"cargo",SailClient.cargoCount(state));
            else pair(g,2,"distance",amount(state.metres(),"meters"));
        }
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta){
        g.fill(x-2,y-2,x+w+2,y+h+2,0xef14110f);
        g.fill(x-1,y-1,x+w+1,y+h+1,0xffab8853);
        g.fillGradient(x,y,x+w,y+h,0xf1252420,0xf6171918);
        g.fillGradient(x+3,y+3,x+w-3,y+(compact?18:24),0xff374b44,0xff273630);
        badge(g,left,y+(compact?3:6));
        int titleY=y+(compact?6:9);
        g.drawString(font,get(outstanding()?"outstandingVoyage":"ship"),left+22,titleY,GOLD,false);
        var stage=berth!=null?port(berth.from()):outstanding()?port(state.from()):get(switch(state.stage()){
            case BERTH,SIGNED,ARRIVAL -> "moored";
            case SAILING -> state.anchor()?"hold":state.pilotage()?"pilot.title":"sailing";
        });
        g.drawString(font,stage,right-font.width(stage),titleY,INK,false);
        if(outstanding()){
            pair(g,0,"balance",amount(berth==null?state.balance():berth.cash(),"money"));
            g.fill(left,y+49,right,y+50,EDGE);
            var text=get(confirm?"confirmAbandon":berth!=null||SailClient.notice().isBlank()?"outstandingHint":SailClient.notice());
            if(berth!=null)text=text.copy().append("\n").append(get("quayLoss"));
            g.drawWordWrap(font,text,left,y+55,right-left,confirm?0xfff0ab82:GOLD);
            super.render(g,mouseX,mouseY,delta);
            return;
        }
        belongings(g,mouseX,mouseY);
        manifest(g);
        int ruleY=y+(compact?64:87);
        g.fill(left,ruleY,right,ruleY+1,EDGE);
        String tip=SailClient.notice();
        if(state.danger())tip="berth.mark";
        if(tip.equals("atWheel"))tip="helmHint";
        if(tip.isEmpty())tip=state.stage()!=ShipRecord.Stage.BERTH&&!state.owner()?"busyShip":
                state.drill()?"hitHint":switch(state.stage()){
            case BERTH -> state.options()==0?"noOrders":state.has(PASSAGE)&&state.balance()<VoyageBook.FARE?"fareShort":"startJob";
            case SIGNED -> state.job()==ShipRecord.Job.PASSAGE?
                    (minecraft.hasSingleplayerServer()&&!minecraft.getSingleplayerServer().isPublished()?"berth.ready":"passageReady"):
                    state.has(LOAD)?"helpLoad":state.load()==6?"fullHold":"waiting";
            case SAILING -> state.anchor()?"holding":state.job()==ShipRecord.Job.PASSAGE?
                    (state.danger()?"berth.mark":state.has(WAKE)?"berth.wait":state.has(REST_PORT)?"berth.rest":
                    !minecraft.hasSingleplayerServer()||minecraft.getSingleplayerServer().isPublished()?"berth.shared":"berth.locate"):
                    SailClientHelm.enabled(state)?"helmHint":state.pilotage()?"pilot.title":"deck.post";
            case ARRIVAL -> state.has(UNLOAD)?"jobSaved":"landed";
        };
        int hintY=y+(compact?67:93);
        var receipt=SailClient.receipt();
        if(receipt==null){
            var hint=tip.equals("helmHint")?SailClient.Keys.hint():tip.equals("hitHint")?SailClient.Keys.drill():get(tip);
            var offer=CrewClient.panel(state,tip,hint);
            if(state.owner()&&state.job()==ShipRecord.Job.WATCH&&SailClient.notice().isEmpty()&&!state.drill()){
                if(state.stage()==ShipRecord.Stage.SAILING&&state.escortPay()>0)offer=Component.translatable("journey.crownatlas.escort.tally",state.escortPay());
                else if(state.has(RECALL))offer=get("escort.help");
                else if(state.stage()==ShipRecord.Stage.SIGNED||state.has(ESCORT))
                    offer=Component.translatable("journey.crownatlas.escort.ready",SailClient.Keys.BOARD.getTranslatedKeyMessage());
            }
            if(SailClient.notice().isEmpty()&&state.owner()){
                if(state.has(PLAIN))offer=get("watchCoast.accept");
                else if(state.has(PROTECT))offer=Component.translatable("journey.crownatlas.watchCoast.offer",ShipRecord.PROTECTION_PAY);
                else if(state.guardingCoast())offer=get(state.anchor()?"watchCoast.parked":"watchCoast.hold");
                else if(state.protection()&&state.stage()==ShipRecord.Stage.ARRIVAL)
                    offer=state.protectionPay()==0?get("watchCoast.none"):
                            Component.translatable("journey.crownatlas.watchCoast.tally",state.protectionPay());
                else if(state.protectionPay()>0&&!state.drill()&&!state.has(RECALL)&&state.help().ticks()==0)
                    offer=Component.translatable("journey.crownatlas.watchCoast.pay",state.protectionPay());
            }
            if(state.has(CEDE)){
                var cost=state.load()>0?get("pursuit.tollBox"):state.balance()==0?get("pursuit.tollFree"):
                        Component.translatable("journey.crownatlas.pursuit.tollCoin",Math.min(2,state.balance()));
                offer=action(CEDE).copy().append("   ").append(cost);
            }
            if(font.split(offer,right-left).size()<=2)hint=offer;
            g.drawWordWrap(font,hint,left,hintY,right-left,GOLD);
        }
        else {
            var label=receipt.label();var change=receipt.change();
            if(font.width(label)>right-left)g.drawWordWrap(font,label,left,hintY,right-left,receipt.color());
            else g.drawString(font,label,left,hintY,receipt.color(),false);
            if(font.width(label)+font.width(change)+8<=right-left)
                g.drawString(font,change,right-font.width(change),hintY,INK,false);
        }
        super.render(g,mouseX,mouseY,delta);
    }
}
