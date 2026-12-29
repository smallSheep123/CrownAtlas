package cn.crownatlas;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import static cn.crownatlas.WaysidePlan.*;
import static java.lang.Math.*;

/** A field sheet of the actual pass and its roads. Two metres per pixel.
 * The HTML renders live pins, so no icon or annotation is baked into the terrain. */
final class Wayfinder {
    private static final int N=1780;
    private static int px(double x){return (int)round((x+N)*.5);}
    static void render(File out)throws Exception{
        var m=new BufferedImage(N,N,BufferedImage.TYPE_INT_RGB);
        var y=new int[N*N];
        IntStream.range(0,N).parallel().forEach(r->{
            for(int j=0;j<N;j++)y[r*N+j]=Atlas.at(2*j-N,2*r-N).bed();
        });
        for(int i=0;i<y.length;i++){
            int x=i%N,z=i/N,h=y[i];
            int dx=y[i+min(2,N-1-x)]-y[i-min(x,2)];
            int dz=y[i+min(N-1-z,2)*N]-y[i-min(z,2)*N];
            double rain=Relief.noise(331,2*x-N,2*z-N,63);
            int color=h<63?Chart.lerp(0x253c41,0x456a6c,(h-39)/24.):
                    h<118?Chart.lerp(0x556c5e,0x304942,(h-64)/54.+rain*.45):
                    h<204?Chart.lerp(0x304942,0x888571,(h-118)/86.+rain*.14):
                    Chart.lerp(0x888571,0xc2b999,(h-204)/57.+rain*.26);
            double hill=.96+.35*tanh((dx+.62*dz)*.43)+.07*rain;
            double grain=(Relief.hash(161,x,z)%11-5)*.006;
            m.setRGB(x,z,Chart.shade(color,hill+grain));
        }
        var g=m.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setClip(0,0,N,N);
        for(int i:new int[]{-1500,-1000,-500,0,500,1000,1500}){
            g.setColor(new Color(255,233,185,i==0?55:27));g.setStroke(new BasicStroke(i==0?2:1));
            g.drawLine(px(i),0,px(i),N);g.drawLine(0,px(i),N,px(i));
        }
        for(int pass=0;pass<2;pass++)for(var l:Atlas.graph.legs){
            int a=px(l.a().x()),b=px(l.a().z()),c=px(l.b().x()),d=px(l.b().z());
            if(max(a,c)<0||min(a,c)>=N||max(b,d)<0||min(b,d)>=N)continue;
            double w=Routes.WIDTH[l.type()]*1.48;
            g.setStroke(new BasicStroke((float)(w+(pass==0?3:0)),1,1));
            g.setColor(pass==0?new Color(26,35,31,208):Chart.paints[l.type()]);
            g.drawLine(a,b,c,d);
        }
        for(var t:Atlas.graph.towns){
            int x=px(t.x()),z=px(t.z());
            if(x<0||z<0||x>=N||z>=N)continue;
            int r=t.kind()==4?20:11;
            g.setColor(new Color(0x172b26));g.fillRect(x-r-3,z-r-3,2*r+6,2*r+6);
            g.setColor(new Color(0xe4c189));g.fillRect(x-r,z-r,2*r,2*r);
            g.setColor(new Color(0x5c3f28));g.fillRect(x-r+5,z-r+5,2*r-10,2*r-10);
        }
        g.dispose();
        ImageIO.write(m,"png",new File(out,"nearby.png"));
    }
    static void write(File out)throws Exception{
        var near=new EnumMap<Kind,Integer>(Kind.class);
        var far=new EnumMap<Kind,Integer>(Kind.class);
        var counts=new EnumMap<Kind,Integer>(Kind.class);
        for(int i=0;i<Atlas.graph.places.size();i++){
            var p=Atlas.graph.places.get(i);
            var k=kind(p);
            if(k==Kind.ORIGINAL)continue;
            counts.merge(k,1,Integer::sum);
            if(abs(p.x())<=1199&&abs(p.z())<=1750)near.putIfAbsent(k,i);
            if(max(abs(p.x()),abs(p.z()))>=6500)far.putIfAbsent(k,i);
        }
        var list=new StringJoiner(",\n","[","]");
        for(var k:new Kind[]{Kind.CRYPT,Kind.CAIRN,Kind.FLOOD,Kind.WELL,Kind.POST,Kind.CHAPEL,Kind.SAWMILL,
                Kind.FORT,Kind.ABBEY,Kind.ARCADE,Kind.RUINS,Kind.CAMP,Kind.TOLL}){
            int index=near.get(k);
            var p=Atlas.graph.places.get(index);
            int remote=far.get(k);var q=Atlas.graph.places.get(remote);
            String group=burial(k)?"墓穴":symbol(k)==Kind.RUINS?"废墟":"驿路";
            list.add(String.format(Locale.ROOT,
                    "{id:'%s',group:'%s',label:'%s',n:%d,total:%d,xy:[%d,%d],foot:[%d,%d],door:[%d,%d],face:'%c',hint:'%s',far:%d,remote:[%d,%d]}",
                    k.name().toLowerCase(Locale.ROOT),group,label(p),index,counts.get(k),p.x(),p.z(),p.footX(),p.footZ(),
                    approachX(p),approachZ(p),"北东南西".charAt(p.turn()),SpurSurvey.hint(p),remote,approachX(q),approachZ(q)));
        }
        String template=Files.readString(java.nio.file.Path.of("tools","journey.html"),StandardCharsets.UTF_8);
        Files.writeString(out.toPath().resolve("journey.html"),template.replace("@PLACES@",list.toString()).replace("@SIGNS@",SignViews.index()),StandardCharsets.UTF_8);
    }
    public static void main(String[] args)throws Exception{
        var out=new File(args[0]);Files.createDirectories(out.toPath());
        if(args.length==1)render(out);
        write(out);
    }
}
