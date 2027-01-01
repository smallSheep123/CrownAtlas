package cn.crownatlas;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.List;

import static cn.crownatlas.ChartScreen.text;

/** Cypress rim and the chart's single line of controls. Geometry is in GUI pixels. */
final class ChartFrame {
    static final int BORDER=6,FOOTER=18,PAPER=0xffd8c79e;
    private static final int EDGE=0xff2b211b,WOOD=0xff674935,OIL=0xff8d6542,
            BRASS=0xffceaa66,CREAM=0xfff0deb6,DIM=0xffae946c;
    private ChartFrame(){}

    static int hit(ChartView v,double x,double y){
        double col=x-(v.right()-72);
        return col>=0&&col<72&&y>=v.bottom()&&y<v.bottom()+FOOTER?(int)(col/18):-1;
    }
    private static int grain(int p){
        int hash=(p^0x7bc1a5)*0x9e3779b9;
        return hash^(hash>>>16);
    }
    private static void wood(GuiGraphics g,ChartView v){
        int l=v.left(),t=v.top(),r=v.right(),b=v.bottom()+FOOTER;
        g.fill(l-4,b+6,r+8,b+8,0x6923160d);
        g.fill(r+6,t-3,r+8,b+6,0x6923160d);
        for(int i=6;i>0;i--){
            int c=switch(i){case 1,6->EDGE;case 5->OIL;case 2->0xffae8048;default->WOOD;};
            g.renderOutline(l-i,t-i,v.width()+2*i,b-t+2*i,c);
        }
        for(int x=l+5;x<r-8;x+=12){
            int k=grain(x)&3;
            g.fill(x,t-4,x+3+k,t-3,0xff503727);
            g.fill(x,b+2,x+4+k,b+3,0xff503727);
            g.fill(x-5,t,Math.min(r,x+7),t+1+k/2,0x35624427);
            g.fill(x-5,v.bottom()-1-k/2,Math.min(r,x+7),v.bottom(),0x35624427);
        }
        for(int y=t+5;y<b-8;y+=12){
            int k=grain(y)&3;
            g.fill(l-4,y,l-3,y+3+k,0xff503727);
            g.fill(r+2,y,r+3,y+4+k,0xff503727);
            g.fill(l,y-5,l+1+k/2,Math.min(v.bottom(),y+7),0x35624427);
            g.fill(r-1-k/2,y-5,r,Math.min(v.bottom(),y+7),0x35624427);
        }
        for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
            int x=sx==1?l-5:r+5,y=sy==1?t-5:b+5;
            g.fill(x,y,x+sx*12,y+sy*2,BRASS);
            g.fill(x,y,x+sx*2,y+sy*12,BRASS);
            g.fill(x,y,x+sx*4,y+sy*4,BRASS);
            g.fill(x+sx,y+sy,x+sx*3,y+sy*3,EDGE);
            g.fill(x+sx,y+sy,x+sx*2,y+sy*2,CREAM);
        }
    }
    private static void control(GuiGraphics g,int index,int x,int y,boolean enabled,boolean lit){
        g.fill(x-8,y-8,x+8,y+8,lit?BRASS:0xff775d41);
        g.fill(x-7,y-7,x+7,y+7,lit?0xff475b4b:0xff36291f);
        int c=!enabled?0xff836e54:lit?CREAM:BRASS;
        if(index<2){
            g.fill(x-4,y-1,x+4,y+1,c);
            if(index==1)g.fill(x-1,y-4,x+1,y+4,c);
        }else if(index==2){
            g.renderOutline(x-4,y-4,8,8,c);
            g.fill(x-1,y-1,x+1,y+1,c);
            g.fill(x-1,y-6,x+1,y-3,c);g.fill(x-1,y+3,x+1,y+6,c);
            g.fill(x-6,y-1,x-3,y+1,c);g.fill(x+3,y-1,x+6,y+1,c);
        }else for(int i=-4;i<=3;i++){
            g.fill(x+i,y+i,x+i+1,y+i+1,c);
            g.fill(x+i,y-i-1,x+i+1,y-i,c);
        }
    }
    static Component shorten(Font font,Component label,int room){
        if(font.width(label)<=room)return label;
        String ellipsis="…";
        if(room<font.width(ellipsis))return Component.empty();
        return Component.literal(font.plainSubstrByWidth(label.getString(),room-font.width(ellipsis))+ellipsis);
    }
    // A wide map often has spare binding paper beside the world. Use only
    // that paper; when zoomed or panned into a bank, keep the native tooltip.
    static boolean packetCard(GuiGraphics g,Font f,ChartView v,ChartInk ink,int anchor,List<Component> lines){
        if(v.scale()<64||lines.isEmpty())return false;
        boolean preferLeft=anchor>=v.left()+v.width()/2;
        for(int attempt=0;attempt<2;attempt++){
            boolean left=attempt==0?preferLeft:!preferLeft;
            double edge=left?v.screenX(-SurveySheet.HALF_X)-v.left():v.right()-v.screenX(SurveySheet.HALF_X);
            int w=Math.min(162,(int)Math.min(edge,v.width())-9);
            if(w<64)continue;
            int x=left?v.left()+4:v.right()-4-w;
            var rows=new java.util.ArrayList<List<net.minecraft.util.FormattedCharSequence>>();
            int h=12,step=f.lineHeight+1;
            for(var line:lines){
                var split=f.split(line,w-(rows.isEmpty()?22:10));
                rows.add(split);h+=step*split.size()+3;
            }
            int y=v.top()+(v.height()-h)/2;
            if(h>v.height()-8||!ink.marginFree(x,y,w,h))continue;
            int head=y+rows.get(0).size()*step+7;
            g.fill(x,y,x+w,y+h,EDGE);
            g.fill(x+1,y+1,x+w-1,y+h-1,BRASS);
            g.fill(x+2,y+2,x+w-2,head,WOOD);
            g.fill(x+2,head+1,x+w-2,y+h-2,0xffefdeb6);
            ChartWater.packet(g,x+9,(y+head)/2);
            int cursor=y+5;
            for(int i=0;i<rows.size();i++){
                if(i==1)cursor=head+5;
                if(i>1&&i==rows.size()-1&&lines.size()>=4)
                    g.fill(x+5,cursor-3,x+w-5,cursor-2,BRASS);
                for(var row:rows.get(i)){
                    g.drawString(f,row,x+(i==0?16:5),cursor,i==0?CREAM:i==1?0xff215355:EDGE,false);
                    cursor+=step;
                }
                cursor+=3;
            }
            return true;
        }
        return false;
    }
    @SuppressWarnings("deprecation")
    static List<Component> paint(GuiGraphics g,Font font,ChartCamera camera,int hover,int mx,int my,Component focus){
        var v=camera.view();
        int t=v.bottom(),l=v.left(),r=v.right(),h=t+FOOTER,baseline=t+(FOOTER-font.lineHeight)/2+1;
        int keys=r-72;
        int metre=switch(v.scale()){
            case 1 -> 25;case 2 -> 50;case 4 -> 100;case 8 -> 200;
            case 16 -> 500;case 32 -> 1000;case 64 -> 2000;case 96 -> 3000;
            case 128,160,192 -> 5000;default -> 10000;
        };
        var scale=text("scale",metre);
        int end=keys-5-font.width(scale),start=end-5-metre/v.scale();
        g.drawManaged(()->{
            wood(g,v);
            g.fill(l,t,r,h,0xff33271f);
            g.fill(l,t,r,t+1,0xff98774c);
            g.fill(l,t+1,r,t+2,0xff493427);
            for(int i=0;i<4;i++){
                boolean enabled=i>1||camera.canZoom(i==0?1:-1);
                control(g,i,keys+9+i*18,t+9,enabled,enabled&&(i==hover||i==2&&camera.follows()));
            }
            int m=end-5,mid=(start+m)/2;
            g.fill(start,t+10,m,t+11,BRASS);
            g.fill(start,t+6,start+1,t+11,BRASS);
            g.fill(mid,t+8,mid+1,t+11,BRASS);
            g.fill(m-1,t+6,m,t+11,BRASS);
        });
        g.drawString(font,scale,end,baseline,CREAM,false);
        var hint=text("hint");
        int room=start-l-11;
        var current=focus==null?text("title"):focus;
        var cut=shorten(font,current,room);
        g.drawString(font,cut,l+5,baseline,CREAM,false);
        boolean enough=font.width(cut)+font.width(hint)+10<=room;
        if(enough)g.drawString(font,hint,start-6-font.width(hint),baseline,DIM,false);
        if(mx>=l&&mx<keys&&my>=t&&my<h){
            if(mx<l+7+font.width(cut)&&cut!=current)return List.of(current,hint);
            if(!enough)return List.of(hint);
        }
        return List.of();
    }
}
