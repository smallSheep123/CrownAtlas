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
    public enum Kind { CITY,PORT,TOWN,VILLAGE,CROSSING,LANDMARK,SHIP,NPC }
    public record Symbol(double x,double z,Kind kind,Component label,double yaw,boolean aboard) {
        public Symbol(double x,double z,Kind kind,Component label,double yaw){this(x,z,kind,label,yaw,false);}
    }
    public interface Source {
        boolean valid();
        boolean sailing();
        boolean known(int x,int z);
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
    public ChartScreen(Source source){
        super(text("title"));
        this.source=Objects.requireNonNull(source);
    }
    static Component text(String key,Object... args){return Component.translatable("chart.crownatlas."+key,args);}
    public ChartView view(){return camera.view();}
    @Override public boolean isPauseScreen(){return false;}

    private boolean active(){
        return minecraft!=null&&minecraft.level!=null&&minecraft.player!=null
                &&minecraft.player.isAlive()&&source.valid();
    }
    @Override protected void init(){
        if(!active())return;
        boolean ship=source.sailing();
        int x=Math.max(7,width/(ship?8:12))+ChartFrame.BORDER;
        int y=Math.max(7,height/(ship?8:12))+ChartFrame.BORDER;
        camera.layout(x,y,Math.max(1,width-x*2),Math.max(1,height-y*2-ChartFrame.FOOTER),
                ship,minecraft.player.getX(),minecraft.player.getZ());
    }
    @Override public void tick(){if(!active()||view()==null)onClose();}
    @Override public void removed(){camera.cancel();}
    public void recenter(){
        if(active()&&view()!=null)camera.recenter(minecraft.player.getX(),minecraft.player.getZ());
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(ChartClient.matches(key,scan)){onClose();return true;}
        if(key==GLFW.GLFW_KEY_HOME){recenter();return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean mouseScrolled(double x,double y,double amount){
        if(!active()||view()==null||!view().contains(x,y))return false;
        camera.scroll(x,y,amount);
        return true;
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        var v=view();
        if(!active()||v==null)return false;
        if(button>=2&&ChartClient.matchesMouse(button)){onClose();return true;}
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
            if(click.clear())source.pin(null);
            else if(source.known(click.x(),click.z()))source.pin(new BlockPos(click.x(),0,click.z()));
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
            ink.paint(g,font,source,v,p.x,p.z,player.getViewYRot(partial),mx,my);
        }finally{g.disableScissor();}
        var tools=ChartFrame.paint(g,font,camera,control,mx,my,ink.focus());
        if(camera.grabbing())return;
        var tip=switch(control){
            case 0 -> List.of(text("zoomOut"));
            case 1 -> List.of(text("zoomIn"));
            case 2 -> List.of(text("center"),InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_HOME).getDisplayName());
            case 3 -> List.of(text("close"));
            default -> v.contains(mx,my)?ink.tooltip():tools;
        };
        if(!tip.isEmpty())g.renderTooltip(font,tip,Optional.empty(),mx,my);
    }
}
