package cn.crownatlas;

import net.minecraft.client.gui.GuiGraphics;
import static java.lang.Math.*;

/** Dotted, ochre ink is a purchased route, not world survey data. */
final class ChartRoutes {
    private ChartRoutes(){}
    @SuppressWarnings("deprecation")
    static void draw(GuiGraphics g,ChartView v,RoadCharts sheets){
        if(!sheets.any()||v.scale()>64)return;
        g.drawManaged(()->{
            for(var e:sheets.routes()){
                var a=RoadCharts.town(e.from());
                // A conservative bounding box also rejects far segments of
                // purchased areas on the always-on minimap.
                if(abs(v.centerX()-a.x())>e.metres()+v.width()*.5*v.scale()||
                   abs(v.centerZ()-a.z())>e.metres()+v.height()*.5*v.scale())continue;
                double x=v.screenX(a.x()+.5),y=v.screenY(a.z()+.5),offset=0;
                var line=e.line();
                for(int i=1;i<line.size();i++){
                    var p=line.get(i);
                    double u=v.screenX(p.x()+.5),w=v.screenY(p.z()+.5);
                    double span=hypot(u-x,w-y);
                    if(span>0&&max(x,u)>=v.left()&&min(x,u)<v.right()&&max(y,w)>=v.top()&&min(y,w)<v.bottom()){
                        double gap=v.scale()>=16?3:5;
                        for(double d=(gap-offset%gap)%gap;d<span;d+=gap){
                            int ix=(int)floor(x+(u-x)*d/span),iy=(int)floor(y+(w-y)*d/span);
                            if(!v.contains(ix,iy))continue;
                            int c=e.type()==Routes.HUNT||e.type()==Routes.PASS?0xff675746:0xff914526;
                            g.fill(ix,iy,ix+1,iy+1,c);
                            if(v.scale()<16)g.fill(ix+1,iy,ix+2,iy+1,0xc9fee1a0);
                        }
                    }
                    offset+=span;x=u;y=w;
                }
            }
        });
    }
}
