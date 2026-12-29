package cn.crownatlas;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import static cn.crownatlas.Routes.*;

/** Twenty-four comparable, true-scale street plans. The closed outlines, gate
 * positions and street widths come from generation, without sampling chunks. */
final class CityPlates {
    private static final int[] TINT={0x9b3d32,0x7b5a89,0x387569,0x916648,0xc7862c};
    private static final Color INK=new Color(0x192826),PAPER=new Color(0xf2e4c4),GOLD=new Color(0xdec285);
    private static void type(Graphics2D g,String text,int x,int y,int size,Color ink){
        g.setFont(new Font("Microsoft YaHei",Font.BOLD,size));g.setColor(ink);g.drawString(text,x,y);
    }
    private static final Color SIDE=new Color(0x39ddce),ROUTE=new Color(0xffcd65);
    private static byte[] roofs(File shots,Estate plan)throws Exception{
        if(shots==null)return null;
        byte[] raw=java.nio.file.Files.readAllBytes(new File(shots,"roof-"+plan.name()+".bin").toPath());
        if(raw.length!=16900)throw new IllegalArgumentException("height data "+plan);
        return raw;
    }
    private static int height(byte[] raw,int x,int z){
        return (raw[Math.max(0,Math.min(129,z))*130+Math.max(0,Math.min(129,x))]&255)-64;
    }
    private static int shade(byte[] data,int i,int j){
        int h=height(data,i,j);
        int dx=height(data,i-1,j)-height(data,i+1,j);
        int dz=height(data,i,j-1)-height(data,i,j+1);
        int light=(int)Math.round(25*(dx+dz)/Math.sqrt(1.0+dx*dx+dz*dz));
        int n=Math.max(42,Math.min(248,84+h*2+light));
        return ((n+6)<<16)|(n<<8)|(n-9);
    }
    private static void line(Graphics2D p,Estate plan,boolean side,Color ink,float width){
        p.setColor(ink);p.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        RoyalPlan.Stop last=null;
        for(var part:side?new RoyalPlan.Stop[][]{plan.side}:
                new RoyalPlan.Stop[][]{plan.approach,plan.audience})
            for(var a:part){
                if(last!=null)p.drawLine(72+last.u(),-last.v(),72+a.u(),-a.v());
                last=a;
            }
    }
    private static void court(Graphics2D g,Estate q,byte[] data,boolean close){
        var p=(Graphics2D)g.create();
        for(int i=0;i<130;i++)for(int j=0;j<130;j++){
            int u=i-66,v=135-j;
            if(data==null){
                if(!q.inside(u,v))continue;
                p.setColor(new Color(0xb66652));
            }else if(close)p.setColor(new Color(shade(data,i,j)));
            else{
                int h=height(data,i,j)-q.rise;
                if(!q.inside(u,v)&&h<4)continue;
                int light=Math.min(26,Math.max(0,h/2));
                p.setColor(new Color((h<4?0xd5987e:0x984838)+light*0x010101));
            }
            p.fillRect(72+u,-v,1,1);
        }
        p.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        for(boolean branch:new boolean[]{false,true}){
            line(p,q,branch,INK,close?2.05f:3.5f);
            line(p,q,branch,branch?SIDE:ROUTE,close?1.12f:2);
        }
        for(var a:new RoyalPlan.Stop[]{q.entry,q.seat,q.room}){
            int u=72+a.u(),v=-a.v();
            p.setColor(INK);p.fillOval(u-3,v-3,6,6);
            p.setColor(a==q.room?SIDE:a==q.seat?ROUTE:Color.WHITE);p.fillOval(u-2,v-2,4,4);
        }
        p.dispose();
    }
    static void write(File folder)throws Exception{write(folder,null,false);write(folder,null,true);}
    private static void write(File folder,File shots,boolean province)throws Exception{
        int height=province?2784:1746, foot=height-49;
        var page=new BufferedImage(1524,height,BufferedImage.TYPE_INT_RGB);
        var g=page.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(INK);g.fillRect(0,0,page.getWidth(),page.getHeight());
        type(g,province?"十五城街巷图":"九地王都街巷图",42,62,38,PAPER);
        type(g,"北向上       每幅边长 440 格",1108,59,22,GOLD);
        var detail=new BufferedImage(1524,height,BufferedImage.TYPE_INT_RGB);
        var h=detail.createGraphics();
        h.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        h.setColor(INK);h.fillRect(0,0,1524,height);
        type(h,province?"十五座城主府的入府路":"九座王庭的入府路",42,62,38,PAPER);
        type(h,"统一朝向  /  每幅 130 × 130 格",1030,59,22,GOLD);
        int i=0;
        for(var t:Atlas.graph.towns.stream()
            .filter(v->v.kind()==4&&CityPlan.of(v).capital()!=province)
            .sorted(java.util.Comparator.comparingInt(v->CityPlan.of(v).style.ordinal())).toList()){
            var style=CityPlan.of(t).style;
            var plan=SettlementPlan.get(t.id());
            var city=plan.streets.city;
            int left=42+i%3*500,top=146+i/3*519;
            i++;
            String number=(i<10?"0":"")+i;
            type(g,number+"   "+t.name()+"   "+style.realm,left,top-19,22,GOLD);
            type(g,plan.plots.size()+" 栋",left+357,top-19,21,PAPER);
            var plate=new BufferedImage(440,440,BufferedImage.TYPE_INT_RGB);
            int ox=220-(city.radius[0]-city.radius[2])/2,oz=220-(city.radius[1]-city.radius[3])/2;
            for(int u=0;u<440;u++)for(int v=0;v<440;v++){
                int x=u-ox,z=v-oz;
                double wall=city.wall(x,z);
                int street=plan.forum.tile(x,z);
                int colour=wall>4?0x75816e:wall>=-4?0x253833:street>=2?0xfdf3d9:
                    street==1?0xe1cfa9:street<0?0x8a522a:0xc7bb93;
                if(city.high(x,z))colour=0xe6b39a;
                int value=Relief.hash(31,u,v)%6-4;
                if(street==0&&wall< -4&&!city.high(x,z)){
                    double y=city.height(x,z)-t.y();
                    value+=Math.max(-24,Math.min(19,(int)(y*1.55)));
                }
                plate.setRGB(u,v,colour+value*0x010101);
            }
            var p=plate.createGraphics();
            for(var site:plan.plots){
                int x=site.x()-t.x(),z=site.z()-t.z();
                int a=DX[site.face()]==0?site.a():site.b(),b=site.a()+site.b()-a;
                p.setColor(new Color(0x574e40));p.fillRect(ox+x-a,oz+z-b,2*a+2,2*b+2);
                p.setColor(new Color(TINT[city.district(x,z).ordinal()]));p.fillRect(ox+x-a,oz+z-b,2*a,2*b);
            }
            p.setColor(new Color(0x524839));
            for(var yard:plan.streets.courts)p.drawRect(ox+yard.x()-15,oz+yard.z()-15,30,30);
            for(int d=0;d<4;d++){
                p.setColor(INK);p.fillOval(ox+city.bx[d]-10,oz+city.bz[d]-10,20,20);
                int x=ox+city.gateX(d,0),z=oz+city.gateZ(d,0);
                p.fillRect(x-11,z-11,22,22);if(!city.hasGate(d))continue;
                p.setColor(PAPER);p.fillRect(x-5,z-5,11,11);
            }
            p.translate(ox,oz);p.rotate(Math.PI/2*city.turn);
            Estate q=city.estate;
            byte[] data=roofs(shots,q);
            court(p,q,data,false);
            type(h,number+"   "+q.name,left,top-19,25,GOLD);
            type(h,"入院上升 "+q.rise+" 格",left+301,top-19,18,PAPER);
            var panel=(Graphics2D)h.create();
            panel.setColor(new Color(0x384641));panel.fillRect(left,top,438,438);
            panel.translate(left+8,top+8);panel.scale(3.245,3.245);panel.translate(-5.5,135.5);
            court(panel,q,data,true);panel.dispose();
            type(h,"入口   "+RoyalPlan.x(city,q.entry)+" / "+RoyalPlan.z(city,q.entry),left,top+460,17,PAPER);
            type(h,q.annex,left+323,top+460,17,SIDE);
            p.dispose();g.drawImage(plate,left,top,null);
            type(g,"X  "+t.x()+"      Z  "+t.z(),left,top+462,16,PAPER);
            type(g,style.style,left+335,top+462,16,GOLD);
        }
        int x=42;
        for(var w:CityPlan.Ward.values()){
            g.setColor(new Color(TINT[w.ordinal()]));g.fillRect(x,foot-23,28,28);
            type(g,w.label,x+41,foot,22,PAPER);x+=174;
        }
        type(g,"金线通往接见处，青线为支路，白点是入口",919,foot,20,PAPER);
        type(h,"白点  街边入口",42,foot+1,22,PAPER);
        type(h,"金线  前往接见处",262,foot+1,22,ROUTE);
        type(h,"青线  前往偏房",535,foot+1,22,SIDE);
        type(h,shots==null?"建筑用地示意图，具体方向见街巷簿":"实机方块高度图，阴影表示坡度。路线可从屋顶下方穿过。",840,foot+1,20,PAPER);
        h.dispose();ImageIO.write(detail,"png",new File(folder,province?"governors.png":"seats.png"));
        g.dispose();ImageIO.write(page,"png",new File(folder,province?"provinces.png":"capitals.png"));
    }
    public static void main(String[] args)throws Exception{
        File output=new File(args[0]);
        write(output,args.length>1?new File(args[1]):null,false);
        write(output,args.length>2?new File(args[2]):null,true);
    }
}
