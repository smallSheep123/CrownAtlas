package cn.crownatlas;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import static cn.crownatlas.Routes.*;

/** Paper survey exported directly from the height field. It is never used by the renderer. */
public class Chart {
    static final Color[] paints={new Color(0xf8d890),new Color(0xd7ad78),new Color(0xe1e2d9),new Color(0x99ebdc),new Color(0xccd88f)};
    static final Color DARK=new Color(0x222d2a),LABEL=new Color(0xffefd0);
    static final Color GOLD=new Color(0xffcc59),RIVER=new Color(0x73d5e0);
    static final String[] names={"官道","车辙土路","山隘石径","水岸栈道","猎径"};
    final boolean local;
    final int w=1760,h=1460,left,top;
    final double scale;
    final BufferedImage paper=new BufferedImage(w,h+160,BufferedImage.TYPE_INT_RGB);
    final Graphics2D g=paper.createGraphics();
    int X(double x){return (int)Math.round((x-left)/scale);}
    int Z(double z){return (int)Math.round((z-top)/scale)+86;}
    static int lerp(int a,int b,double f){
        int r=0;
        for(int i=0;i<=16;i+=8)r|=(int)Relief.mix((a>>i)&255,(b>>i)&255,Relief.clamp(f))<<i;
        return r;
    }
    static int shade(int c,double f){
        int r=0;
        for(int i=0;i<=16;i+=8)r|=Math.min(255,(int)(((c>>i)&255)*f))<<i;
        return r;
    }
    void caption(String s,int x,int y,int size,Color ink) {
        g.setFont(new Font("Microsoft YaHei",Font.BOLD,size));
        g.setColor(ink);g.drawString(s,x,y);
    }
    void text(String s,int x,int z,int size) {
        Font f=new Font("Microsoft YaHei",Font.BOLD,size);
        Shape label=f.createGlyphVector(g.getFontRenderContext(),s).getOutline(x,z);
        g.setStroke(new BasicStroke(5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(DARK);g.draw(label);g.setColor(LABEL);g.fill(label);
    }
    private void crown(int x,int y,int r){
        Polygon shape=new Polygon(
            new int[]{x-r,x-r/2,x,x+r/2,x+r,x+r*3/4,x-r*3/4},
            new int[]{y-r/2,y-1,y-r,y-1,y-r/2,y+r/2,y+r/2},7);
        g.setStroke(new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(DARK);g.draw(shape);
        g.setColor(GOLD);g.fill(shape);
    }
    private void landmark(int x,int z,WaysidePlan.Kind kind){
        kind=WaysidePlan.symbol(kind);
        Color c=switch(kind){
            case CRYPT->new Color(0xe0bffa);
            case RUINS->new Color(0xf5a47d);
            case CAMP->new Color(0xb8e7aa);
            case TOLL->GOLD;
            default->LABEL;
        };
        Shape mark=switch(kind){
            default->new Ellipse2D.Double(x-3,z-3,6,6);
            case CAMP->new Polygon(new int[]{x,x+6,x-6},new int[]{z-6,z+4,z+4},3);
            case TOLL->new Rectangle(x-4,z-4,8,8);
            case RUINS->new Arc2D.Double(x-6,z-6,12,14,0,180,Arc2D.CHORD);
            case CRYPT->new Polygon(new int[]{x-5,x,x+5,x},new int[]{z,z-7,z,z+7},4);
        };
        g.setStroke(new BasicStroke(4,1,1));g.setColor(DARK);g.draw(mark);
        g.setColor(c);g.fill(mark);
    }
    // Draw the actual thalweg under bridge decks, including turns too narrow
    // to survive point-sampling the full continent at 25.5 blocks per pixel.
    private void channels(boolean sea){
        for(var c:Outflow.channels){
            Path2D path=new Path2D.Double();
            path.moveTo(X(c.x(c.head)),Z(c.z(c.head)));
            for(int v=c.head+6;v<c.end;v+=6)path.lineTo(X(c.x(v)),Z(c.z(v)));
            path.lineTo(X(c.x(c.end)),Z(c.z(c.end)));
            g.setStroke(new BasicStroke(sea?7:5,1,1));g.setColor(new Color(0x315662));g.draw(path);
            g.setStroke(new BasicStroke(sea?3:2.25f,1,1));g.setColor(RIVER);g.draw(path);
        }
    }
    private void riverLabels(boolean sea){
        for(var c:Outflow.channels){
            int v=sea?Math.min(c.end,c.head+320):c.head+(c.end-c.head)*2/3;
            int x=X(c.x(v))+12,z=Z(c.z(v));
            if(x>=18&&x<w-115&&z>124&&z<h+42)text(c.name,x,z,sea?22:18);
        }
    }
    private void legend(boolean sea){
        for(int i=0;i<5;i++){
            int x=i*168+35;
            g.setColor(paints[i]);g.fillRect(x,h+121,42,5);
            caption(names[i],x+52,h+132,20,LABEL);
        }
        int y=h+123;
        if(local){
            int x=897;
            for(var kind:WaysidePlan.Kind.values()){
                if(WaysidePlan.symbol(kind)!=kind)continue;
                landmark(x,y,kind);
                caption(switch(kind){case ORIGINAL->"乡野";case CRYPT->"墓穴";case CAMP->"旅宿工坊";case RUINS->"遗址";default->kind.label;},x+17,y+8,19,LABEL);
                x+=135;
            }
        }else{
            g.setColor(RIVER);g.fillRect(905,y-2,45,4);caption("通海河道",964,y+8,20,LABEL);
            if(sea){
                landmark(1112,y,WaysidePlan.Kind.ORIGINAL);
                caption("岛上地标",1131,y+8,20,LABEL);
            }else{
                g.setStroke(new BasicStroke(3.3f,1,1,1,new float[]{6,6},0));
                g.setColor(new Color(0x8df3ff));g.drawLine(1090,y,1140,y);
                caption("外海航路",1150,y+8,20,LABEL);
            }
            g.setColor(LABEL);g.fillRect(1314,y-5,10,10);caption("村镇",1338,y+8,20,LABEL);
            g.setColor(new Color(0xdc6550));g.fillRect(1447,y-6,12,12);caption("城池",1470,y+8,20,LABEL);
        }
        crown(1605,y,13);caption("王都",1628,y+8,20,GOLD);
    }
    Chart(boolean local,boolean sea,String fileName) throws Exception {
        this.local=local;left=local?-1920:sea?1140:-21420;top=local?-2125:sea?-4460:-18615;scale=local?2.25:sea?5.5:25.5;
        int[] a=new int[w*h],base=new int[w*h];
        var terrain=Atlas.graph;
        IntStream.range(0,h).parallel().forEach(j->{
            int z=top+(int)(j*scale);
            for(int i=0;i<w;i++){
                int x=left+(int)(i*scale);
                var p=Atlas.at(x,z);
                int y=p.bed();
                a[j*w+i]=Math.max(63,y);
                int region=p.district();
                base[j*w+i]=y<64?lerp(0x203b49,0x668b8d,(y-25.)/39):
                    y<=68?0xafab79:y>194?lerp(0x92897b,0xf3f3ea,(y-194.)/128):
                    region==7?0xb27952:region==2?0x435847:region==5?0x758962:region==9?0x536646:
                    lerp(0x98a16a,0x80745e,(y-69.)/99);
            }
        });
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            int k=j*w+i;
            double light=(a[k]-a[Math.max(0,k-w-1)])/(scale*1.6);
            paper.setRGB(i,j+86,shade(base[k],1+Math.atan(light)*.48));
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setClip(0,86,w,h);
        String sheet=local?"valley-relief.jpg":sea?"sea-relief.jpg":"relief.jpg";
        ImageIO.write(paper.getSubimage(0,86,w,h),"jpg",new File(new File(fileName).getParentFile(),sheet));
        if(!local)channels(sea);
        if(!sea&&!local) {
            g.setStroke(new BasicStroke(3.3f,1,1,1,new float[]{6,6},0));
            g.setColor(new Color(0x8df3ff));
            for(var dock:Tidewater.cities){
                Path2D path=new Path2D.Double();
                path.moveTo(X(dock.x()),Z(dock.z()));
                for(int i=335;i<=dock.riverMouth();i+=12)path.lineTo(X(dock.channelX(i)),Z(dock.waterZ(i)));
                g.draw(path);
            }
            for(var link:Tidewater.lanes){
                Path2D path=new Path2D.Double();
                var from=Tidewater.cities[link[0]];var to=Tidewater.cities[link[1]];
                path.moveTo(X(from.x()),Z(Tidewater.offshore(from.x())*from.sign()));
                for(int i=from.x();i<=to.x();i+=32)path.lineTo(X(i),Z(Tidewater.offshore(i)*from.sign()));
                g.draw(path);
            }
        }
        for(int pass=0;pass<2;pass++)for(Leg l:terrain.legs){
            if(local&&l.type()==HUNT&&pass==1)
                g.setStroke(new BasicStroke(2.3f,1,1,1,new float[]{3,5},0));
            else g.setStroke(new BasicStroke((local?l.type()==0?5:3:1.5f)+(pass==0?2:0),1,1));
            g.setColor(pass==0?new Color(0x573f2b):paints[l.type()]);
            g.drawLine(X(l.a().x()),Z(l.a().z()),X(l.b().x()),Z(l.b().z()));
        }
        if(!local)riverLabels(sea);
        if(local||sea)for(Place s:terrain.places) {
            if(sea && (s.kind()>=10||Inland.shore(s.x(),s.z())>-270))continue;
            int x=X(s.x()),y=Z(s.z());
            if(x<0||x>w-120||y<114||y>h+80)continue;
            var stop=WaysidePlan.kind(s);
            landmark(x,y,stop);
            text(WaysidePlan.label(s),x+10,y-5,16);
        }
        for(Town t:terrain.towns) {
            int x=X(t.x()),z=Z(t.z()),r=local?11:t.kind()==4?6:4;
            if(t.kind()==4&&CityPlan.of(t).capital())crown(x,z,local?15:11);
            else{
                g.setColor(DARK);g.fillRect(x-r-2,z-r-2,2*r+4,2*r+4);
                g.setColor(t.kind()==4?new Color(0xdc6550):LABEL);g.fillRect(x-r,z-r,2*r,2*r);
            }
            if((local||sea)&&!t.name().isEmpty() && x>=10&&x<w-160&&z>=145&&z<h+55) {
                text(t.name(),x+20,z-13,28);
                text("X "+t.x()+"   Z "+t.z(),x+20,z+13,16);
            }
        }
        if(sea)text("镜 潮 内 海",X(5070),Z(576),36);
        if(!local&&!sea){
            for(var dock:Tidewater.cities){
                int x=X(dock.x()), y=Z(dock.z());
                text(dock.name(),x+14,y-9,20);
            }
            text("镜潮内海",X(4930),Z(785),21);
        }
        int bar=(int)((local?250:sea?1000:5000)/scale);
        int ruler=sea||local?34:w-68-bar;
        g.setColor(DARK);g.fillRect(ruler,h+14,bar+34,52);g.setColor(LABEL);g.fillRect(ruler+17,h+48,bar,4);
        caption(local?"250 m":sea?"1 km":"5 km",ruler+17,h+39,19,LABEL);
        g.setClip(null);g.setColor(DARK);g.fillRect(0,0,w,86);g.fillRect(0,h+86,w,74);
        caption(local?"山河行记    /    青禾河谷与赤脊山口":sea?"山河行记    /    镜潮内海与四港":"山河行记    /    大陆驿路全图",40,55,34,LABEL);
        caption(local?"由村中十字路口向北    ↑ 北":sea?"从苇湾向东往白帆港    ↑ 北":"中央河谷位于图心    ↑ 北",w-368,53,24,LABEL);
        legend(sea);g.dispose();
        ImageIO.write(paper,"png",new File(fileName));
    }
    public static void main(String[] args)throws Exception{
        new File(args[0]).mkdirs();
        PassageBook.write(new File(args[0]).toPath());
        Directory.write(new File(args[0]));
        Wayfinder.write(new File(args[0]));
        Wayfinder.render(new File(args[0]));
        CityPlates.write(new File(args[0]));
        new Chart(true,false,args[0]+"/valley.png");
        new Chart(false,true,args[0]+"/sea.png");
        new Chart(false,false,args[0]+"/continent.png");
    }
}
