package cn.crownatlas;

import java.util.concurrent.ConcurrentHashMap;

import static cn.crownatlas.Relief.SEA;
import static cn.crownatlas.SeaOutlook.Form.*;
import static cn.crownatlas.SeaOutlookPlan.Tile;
import static java.lang.Math.*;

/** Submerged spurs under one offshore landmark. Depth is relative to each
 * local seabed. The navigational silhouette, tide marks and arch stay put. */
final class ReefFoot {
    static final int REACH=30;
    private static final int EDGE=2*REACH+1;
    private static final ConcurrentHashMap<Integer,ReefFoot> PLANS=new ConcurrentHashMap<>();
    static ReefFoot of(SeaOutlook.Site s){
        return PLANS.computeIfAbsent(s.id(),ignored->new ReefFoot(s));
    }
    private static final Tile[] ROCKS={Tile.SLATE,Tile.TUFF,Tile.FLINT,Tile.BASALT,Tile.GRANITE};
    private final byte[] lift=new byte[EDGE*EDGE],cap=new byte[lift.length],face=new byte[lift.length];
    static int column(int u,int v){return (u+REACH)*EDGE+v+REACH;}
    int top(int index,int bed){
        int depth=SEA-bed-cap[index];
        return depth<=0?bed:bed+(depth*lift[index]+50)/100;
    }
    Tile rock(int index){return ROCKS[face[index]];}

    private ReefFoot(SeaOutlook.Site s){
        int id=s.id(),sign=(id&1)==0?1:-1;
        boolean arch=s.form()==ARCH,pier=s.form()==CRANE||s.form()==WEIR;
        int base=s.z()<0?0:id%3==0?4:3;
        double phase=id*1.63,shift=sin(phase)*1.4;
        for(int u=-REACH;u<=REACH;u++)for(int v=-REACH;v<=REACH;v++){
            int range=u*u+v*v;
            if(range>=REACH*REACH||arch&&abs(u)<=3)continue;
            int col=column(u,v),x=u*sign;
            double a=arch?(abs(x)-6.5)*1.13:pier?x+3.6:x-shift;
            double b=v-1.4;
            // Stretched leeward flank, three broken ribs and a displaced
            // secondary buttress. Windward tips are shorter near the lane.
            double r=hypot(a+b*.19,b*(v<0?1.10:.92)-a*.12);
            double wrinkle=.86*sin(.59*x+phase+.15*v)+.68*sin(.47*v-.21*x+id);
            double arc=atan2(b,a);
            double ribs=sin(arc*3+phase+.11*r)*2.4+sin(arc*5-.06*r-id)*1.5;
            double d=r+wrinkle-min(1,r*.085)*ribs;
            double ledge=hypot((x+11.3)*.92,(v-3-shift)*1.34)+6.9+wrinkle*.66;
            double fan=hypot((x-8)*1.38,(v+9.8)*.94)+8.4-wrinkle*.43;
            d=min(d,min(ledge,fan));
            double grade=max(0,min(1,(d-6.2)/19.4));
            double crest=1-grade*grade*(3-2*grade);
            // Cross-cut low pockets and boulder piles beyond the principal toe.
            double waves=sin(.77*x+.37*v+phase)*sin(.57*v-.22*x-id);
            double toe=max(0,1-abs(d-21)*.19);
            crest+=toe*(.13*max(0,waves)-.034);
            double fade=min(1,(REACH-sqrt(range))/6);
            lift[col]=(byte)round(100*min(fade,max(0,min(1,crest))));
            int roof=max(4,min(12,4+(int)floor(.79*(d-5)+waves)));
            if(abs(u)>SeaOutlook.R||abs(v)>SeaOutlook.R)roof=max(10,roof);
            cap[col]=(byte)roof;
            face[col]=(byte)(d>16&&waves<.22||wrinkle>.87?1:wrinkle<-.46||waves>.62?2:base);
        }
    }
}
