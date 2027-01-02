package cn.crownatlas;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Personal chart. The client may move a viewport and edit a pin, never the actor. */
public final class ChartScreen extends Screen {
    public enum Kind { CITY,PORT,TOWN,VILLAGE,CROSSING,LANDMARK,SHIP,NPC,CAPITAL,GUIDE,HOSTILE,STOP,OFFICE,REEVE,LANDING }
    public record Symbol(double x,double z,Kind kind,Component label,double yaw,boolean aboard) {
        public Symbol(double x,double z,Kind kind,Component label,double yaw){this(x,z,kind,label,yaw,false);}
    }
    public interface Source {
        boolean valid();
        boolean sailing();
        boolean known(int x,int z);
        default RoadCharts roads(){return RoadCharts.empty();}
        default SandIntel intel(){return null;}
        default DawnBearing dawn(){return null;}
        default BattleSight.Report battle(){return null;}
        default TrailLore lore(){return null;}
        default ChartTrail.Step trail(){return null;}
        default CairnGuide.Turn cairn(){return null;}
        default void stopCairn(){}
        default boolean canPin(int x,int z){return known(x,z)||roads().allows(x,z);}
        /** Paint only explored terrain. The paper underlay and scissor are already in place. */
        void paint(GuiGraphics g,ChartView view);
        /** Discoveries and currently visible mobile actors, never the world catalogue. */
        List<Symbol> symbols();
        /** Null clears the mark. Only X and Z matter. */
        BlockPos pin();
        void pin(BlockPos value);
    }

    final Source source;
    private final ChartCamera camera=new ChartCamera();
    private final ChartInk ink=new ChartInk();
    private boolean showRoutes=true,showWater=true;
    private PacketChart.Stop reading;
    private boolean readingNote;
    private boolean readingLore;
    private TrailLore displayed;
    private final List<net.minecraft.util.FormattedCharSequence> rows=new java.util.ArrayList<>();
    private int heading,loreHeight;
    private boolean marginCard;
    boolean marginCard(){return marginCard;}
    private static Component label(String id){return Component.translatable("journey.crownatlas."+id);}
    public ChartScreen(Source source){
        super(text("title"));
        this.source=Objects.requireNonNull(source);
    }
    static Component text(String key,Object... args){return Component.translatable("chart.crownatlas."+key,args);}
    static Component waypoint(ChartTrail.Step leg){
        if(leg.boat()!=null)return MarchWire.msg(leg.boat()==PacketPier.HARBOR?"white":"bay");
        return leg.coach()?Waystation.coachName(leg.next()):text("site."+leg.next());
    }
    static Component itinerary(ChartTrail.Step leg){
        var next=waypoint(leg);
        return leg.goal()==leg.next()?Waystation.msg("roads.next",next).copy().append(" ")
                .append(Waystation.msg("roads.metres",leg.metres())):
                Waystation.msg("roads.via",text("site."+leg.goal()),next,leg.total());
    }
    public ChartView view(){return camera.view();}
    int crownCount(){return ink.crownCount();}
    int crownLabelCount(){return ink.crownLabels();}
    int realmLabelCount(){return ink.realmLabels();}
    int packetLegCount(){return ink.packetLegs();}
    DawnBearing.Mark dawn(){return ink.dawn(view());}
    BattleInk.Mark battle(){return ink.battle(view());}
    List<Component> battleTip(){return ink.hoveredBattle(view());}
    ChartInk.Dock dock(PacketChart.Stop stop){return ink.dock(stop,view());}
    List<Component> timetable(){
        return reading==null||dock(reading)==null?List.of():PacketChart.tip(reading,source);
    }
    BlockPos destination(double mx,double my){return ink.destination(mx,my,view());}
    @Override public boolean isPauseScreen(){return false;}

    private boolean active(){
        return minecraft!=null&&minecraft.level!=null&&minecraft.player!=null
                &&minecraft.player.isAlive()&&source.valid();
    }
    @Override protected void init(){
        if(!active())return;
        boolean ship=source.sailing();
        int x=Math.max(7,width/(ship?8:12))+ChartFrame.BORDER;
        int y=Math.max(25,height/(ship?8:12))+ChartFrame.BORDER;
        int paperWidth=Math.max(1,width-x*2);
        displayed=source.lore();
        rows.clear();loreHeight=18;
        if(displayed==null)readingLore=false;
        else {
            var lines=displayed.lines();
            var header=TrailLore.text("tab").copy().append("    ").append(lines.get(0));
            int available=Math.max(1,paperWidth-23);
            if(readingLore){
                rows.addAll(font.split(header,available));heading=rows.size();
                for(int i=1;i<lines.size();i++)rows.addAll(font.split(lines.get(i),available));
                loreHeight=9+rows.size()*(font.lineHeight+1);
            }else rows.add(ChartFrame.shorten(font,header,available).getVisualOrderText());
        }
        // Fold out the binding under the scale. The original top controls,
        // centre point, zoom level and all marker hitboxes stay on the paper.
        camera.layout(x,y,paperWidth,Math.max(1,height-y*2-ChartFrame.FOOTER-(loreHeight-18)),
                ship,minecraft.player.getX(),minecraft.player.getZ());
    }
    @Override public void tick(){
        if(!active()||view()==null)onClose();
        else if(displayed!=source.lore())init();
    }
    int loreY(){return view().bottom()+ChartFrame.FOOTER+ChartFrame.BORDER+2;}
    List<Component> bearings(){return readingLore&&displayed!=null?displayed.lines():List.of();}
    private boolean onLore(double x,double y){
        return displayed!=null&&x>=view().left()&&x<view().right()&&y>=loreY()&&y<loreY()+loreHeight;
    }
    private void binding(GuiGraphics g,boolean hover){
        if(displayed==null)return;
        int l=view().left(),r=view().right(),t=loreY();
        g.fill(l,t,r,t+loreHeight,0xff37291f);
        g.fill(l+1,t+1,r-1,t+loreHeight-1,readingLore||!hover?0xff32483f:0xff815637);
        g.fill(l+1,t+1,r-1,t+2,0xffd7b56b);
        for(int i=0;i<rows.size();i++)g.drawString(font,rows.get(i),l+6,t+5+i*(font.lineHeight+1),
                !readingLore||i<heading?0xffffd780:0xffffedbf,false);
        g.drawCenteredString(font,readingLore?"×":"+",r-10,t+5,hover?0xffffffff:0xffe8c480);
    }
    @Override public void removed(){camera.cancel();}
    public void recenter(){
        reading=null;readingNote=false;
        if(active()&&view()!=null)camera.local(minecraft.player.getX(),minecraft.player.getZ(),source.sailing());
    }
    private void toggleWorld(){reading=null;readingNote=false;if(view().scale()>=64)recenter();else camera.overview();}
    boolean waterVisible(){return showWater&&view().scale()>=64;}
    private int layers(){return (source.roads().any()?3:1)+(view().scale()>=64?1:0);}
    private int buttons(){return layers()+(source.intel()==null?0:1)+(source.cairn()==null?0:1);}
    private int buttonWidth(){return Math.min(86,(view().width()+3)/buttons()-3);}
    private int buttonId(int index){
        if(source.cairn()!=null&&index==buttons()-1)return 9;
        return index==layers()?8:index==1&&!source.roads().any()?7:index+4;
    }
    int cairnX(){return source.cairn()==null?-1:view().left()+(buttons()-1)*(buttonWidth()+3)+buttonWidth()/2;}
    int noteX(){return source.intel()==null?-1:view().left()+layers()*(buttonWidth()+3)+buttonWidth()/2;}
    List<Component> notes(){
        var report=source.intel();
        return readingNote&&report!=null?report.lines(minecraft.level.getGameTime()):List.of();
    }
    private int topControl(double x,double y){
        var v=view();
        if(readingNote)return y>=v.top()-30&&y<v.top()-7&&x>=v.left()&&x<v.right()?8:-1;
        if(y<v.top()-26||y>=v.top()-8)return -1;
        int width=buttonWidth();
        for(int i=0;i<buttons();i++){
            int a=v.left()+i*(width+3);
            if(x>=a&&x<a+width)return buttonId(i);
        }
        return -1;
    }
    private void titleBar(GuiGraphics g,int hover){
        var v=view();int l=v.left(),t=v.top()-26,width=buttonWidth();
        if(readingNote){
            // Reuse the binding *above* the chart. Leave the entire viewport,
            // markers, ship timetable and personal pin hitboxes untouched.
            int right=v.right(),row=0;
            g.fill(l,t-4,right,t+19,0xff37291f);
            g.fill(l+1,t-3,right-1,t+18,0xff32483f);
            for(var line:notes()){
                g.drawString(font,ChartFrame.shorten(font,line,v.width()-24),l+5,t-2+10*row,
                        row==0?0xffffd780:0xffffedbf,false);
                row++;
            }
            g.drawCenteredString(font,"×",right-10,t+3,hover==8?0xffffffff:0xffe8c480);
            return;
        }
        for(int i=0;i<buttons();i++){
            int a=l+i*(width+3),b=a+width,id=buttonId(i);
            if(b<=a+8)continue;
            var text=ChartFrame.shorten(font,label(switch(id){
                case 4->v.scale()>=64?"royal.nearby":"royal.overview";
                case 5->"roads.showLocal";
                case 6->showRoutes?"roads.hide":"roads.show";
                case 8->"sand.intel.tab";
                case 9->"cairn.stop";
                default->showWater?"water.hide":"water.show";
            }),b-a-4);
            g.fill(a,t,b,t+18,0xff37291f);g.fill(a+1,t+1,b-1,t+17,hover==id?0xff815637:0xff32483f);
            g.fill(a+1,t+1,b-1,t+2,0xffd7b56b);
            g.drawCenteredString(font,text,(a+b)/2,t+5,0xffffedbf);
        }
        int start=l+buttons()*(width+3);
        var hint=label(v.scale()>=64?"royal.focus":"royal.all");
        var leg=source.trail();
        var turn=source.cairn();
        if(waterVisible())start=ChartWater.legend(g,font,start,t,v.right()-(leg==null&&turn==null?0:84));
        if(turn!=null)hint=ChartCompass.caption(font,turn,v.right()-start-12);
        else if(leg!=null)hint=itinerary(leg);
        int end=Math.min(v.right(),start+font.width(hint)+12);
        if(end-start>78||turn!=null&&end-start>=font.width(hint)+12){
            g.fill(start,t+1,end,t+17,0xda2b231c);
            g.drawString(font,ChartFrame.shorten(font,hint,end-start-10),start+5,t+5,0xfff9e4ba,false);
        }
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(ChartClient.matches(key,scan)){onClose();return true;}
        if(key==GLFW.GLFW_KEY_HOME){recenter();return true;}
        if(key==GLFW.GLFW_KEY_END&&active()&&view()!=null){toggleWorld();return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean mouseScrolled(double x,double y,double amount){
        if(!active()||view()==null||!view().contains(x,y))return false;
        reading=null;readingNote=false;
        camera.scroll(x,y,amount);
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        var v=view();
        if(!active()||v==null)return false;
        reading=null;
        if(button>=2&&ChartClient.matchesMouse(button)){onClose();return true;}
        if(button==0&&onLore(x,y)){
            readingLore=!readingLore;init();return true;
        }
        int top=topControl(x,y);
        if(top!=8)readingNote=false;
        if(button==0&&top>=0){
            camera.cancel();
            if(top==8)readingNote=!readingNote;
            else if(top==9)source.stopCairn();
            else if(top==4)toggleWorld();
            else if(top==5){
                showRoutes=true;
                camera.region(source.roads().nearest(minecraft.player.getX(),minecraft.player.getZ()));
            }else if(top==6)showRoutes=!showRoutes;
            else showWater=!showWater;
            return true;
        }
        if(v.contains(x,y)&&(button==0||button==1)){
            camera.press(x,y,button);
            return true;
        }
        if(button!=0)return false;
        int control=ChartFrame.hit(v,x,y);
        if(control<0)return false;
        camera.cancel();
        switch(control){
            case 0,1 -> camera.zoom(v.left()+v.width()*.5,v.top()+v.height()*.5,control==0?1:-1);
            case 2 -> recenter();
            case 3 -> onClose();
        }
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(!camera.grabbing())return false;
        camera.drag(x,y,button);
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(!camera.grabbing())return false;
        var click=camera.release(x,y,button);
        if(click!=null&&active()){
            // Keep the timetable open until the next gesture. Its displaced
            // marker must never pin an unrelated block underneath the glyph.
            if(!click.clear()&&(reading=ink.packetAt(x,y,view()))!=null)return true;
            if(click.clear())source.pin(null);
            else {
                var target=ink.destination(x,y,view());
                if(target!=null&&source.canPin(target.getX(),target.getZ()))source.pin(target);
                else if(source.known(click.x(),click.z()))source.pin(new BlockPos(click.x(),0,click.z()));
            }
        }
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(!active()||view()==null)return;
        var player=minecraft.player;
        var p=player.getPosition(partial);
        camera.follow(p.x,p.z);
        var v=view();
        int control=ChartFrame.hit(v,mx,my);
        g.enableScissor(v.left(),v.top(),v.right(),v.bottom());
        try{
            g.fill(v.left(),v.top(),v.right(),v.bottom(),ChartFrame.PAPER);
            source.paint(g,v);
            ink.paint(g,font,source,v,p.x,p.z,player.getViewYRot(partial),mx,my,showRoutes,waterVisible());
        }finally{g.disableScissor();}
        var tools=ChartFrame.paint(g,font,camera,control,mx,my,ink.focus());
        int top=topControl(mx,my);
        titleBar(g,top);
        binding(g,onLore(mx,my));
        marginCard=false;
        if(camera.grabbing())return;
        var stop=reading!=null?reading:ink.packetAt(mx,my,v);
        if(stop!=null){
            var dock=dock(stop);
            if(dock==null)reading=null;
            else if(top<0&&control<0){
                var lines=reading==null?ink.tooltip():timetable();
                marginCard=ChartFrame.packetCard(g,font,v,ink,dock.x(),lines);
                if(!marginCard)g.renderTooltip(font,lines,Optional.empty(),dock.x()+4,dock.y());
                return;
            }
        }
        var tip=switch(top<0?control:top){
            case 4 -> List.of(label("royal.all"),label("royal.zoom"));
            case 5 -> List.of(label("roads.learn"));
            case 6 -> List.of(label("roads.guide"));
            case 7 -> List.of(label(showWater?"water.hide":"water.show"),label("water.river"),label("water.packet"),label("water.lane"));
            case 8 -> List.<Component>of();
            case 9 -> List.of(ChartCompass.caption(font,source.cairn(),view().width()-10),label("cairn.stop"));
            case 0 -> List.of(text("zoomOut"));
            case 1 -> List.of(text("zoomIn"));
            case 2 -> List.of(text("center"),InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_HOME).getDisplayName());
            case 3 -> List.of(text("close"));
            default -> v.contains(mx,my)?ink.tooltip():tools;
        };
        if(!tip.isEmpty())g.renderTooltip(font,tip,Optional.empty(),mx,my);
    }
}
