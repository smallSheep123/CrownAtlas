package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.*;
import static java.lang.Math.*;

/** Silhouettes beyond the coloured lateral marks. Sites were surveyed
 * individually; nothing here decides where a vessel may travel. The three
 * amber groups identify the northern, southern and eastern arms in order. */
final class SeaMarks {
    private SeaMarks(){}
    enum Form { LIGHT, RIBS, SKERRIES, ROOST, NEEDLES, BLADE, WINDOW, TWINS, OFFING, SHOAL, OUTLOOK }
    // Local u follows the long axis of the cliff or keel. Reverse it where
    // the higher buttress should meet the oncoming boat.
    record Site(int x,int z,int turn,Form form,int radius,int relief,int width){
        Site(int x,int z,int turn,Form form,int radius,int relief){
            this(x,z,turn,form,radius,relief,min(8,(radius+1)/2));
        }
        int rx(){return (turn&1)==0?radius:width();}
        int rz(){return (turn&1)==0?width():radius;}
    }
    // Share the measured reservations between the pilotage, boating and
    // fleet checks. Do not reallocate a list for every water column.
    private static final class Reservations {
        static final java.util.List<Site> ALL=merge();
        private static java.util.List<Site> merge(){
            var result=new java.util.ArrayList<>(java.util.List.of(SITES));
            for(var s:Offing.ALL)result.add(new Site(s.x,s.z,s.turn,Form.OFFING,s.a,s.rise,s.b));
            for(var s:LakeSpot.ALL)result.add(new Site(s.x,s.z,s.turn,Form.SHOAL,LakeSpot.EDGE,0,LakeSpot.EDGE));
            for(var s:SeaOutlook.sites())result.add(new Site(s.x(),s.z(),s.turn(),Form.OUTLOOK,
                    SeaOutlook.R,SeaOutlookPlan.TOP,SeaOutlook.R));
            return java.util.List.copyOf(result);
        }
    }
    static java.util.List<Site> sites(){return Reservations.ALL;}
    private static final Site[] SITES={
        // Northern arm. The ribs of a small boat lie below the first bend.
        new Site(6128,-4259,3,Form.LIGHT,10,1),
        new Site(5387,-6905,1,Form.RIBS,10,12),
        new Site(6060,-9079,3,Form.ROOST,11,14),
        new Site(6325,-12317,1,Form.WINDOW,12,17),
        new Site(6021,-15994,3,Form.NEEDLES,14,26),
        // Southern arm.
        new Site(5868,3453,3,Form.LIGHT,11,2),
        new Site(5230,5640,1,Form.SKERRIES,12,10),
        new Site(5357,10272,1,Form.BLADE,12,19),
        new Site(5756,15633,3,Form.WINDOW,14,23),
        // Eastern arm.
        new Site(10354,-1613,0,Form.LIGHT,12,3),
        new Site(13322,-1722,2,Form.ROOST,12,17),
        new Site(17678,-2507,0,Form.RIBS,11,8),
        new Site(20589,-2349,2,Form.NEEDLES,12,20),
        // Long northern crossing. Open water between banks of rock.
        new Site(-8290,-17570,2,Form.SKERRIES,16,12),
        new Site(-6404,-17147,0,Form.ROOST,14,16),
        new Site(-3092,-17146,2,Form.WINDOW,20,31),
        new Site(-1000,-17060,0,Form.SKERRIES,13,8),
        new Site(1621,-17410,0,Form.BLADE,17,30),
        // Southern passages. The double opening is behind the turn light
        // when leaving the middle port, clear of both legs and the approach.
        new Site(-15550,17175,0,Form.ROOST,16,18),
        new Site(-13790,17181,2,Form.RIBS,15,16),
        new Site(-12229,17199,0,Form.TWINS,20,28),
        new Site(-10660,16985,2,Form.NEEDLES,13,24)
    };

    static void paint(Painter p){
        SeaOutlookPainter.paint(p);
        LakePlot.paint(p);
        LandfallPainter.paint(p);
        for(Site s:SITES){
            int a=s.rx(),b=s.rz();
            if(!p.intersects(s.x-a,s.z-b,s.x+a,s.z+b))continue;
            int dx=Routes.DX[s.turn],dz=Routes.DZ[s.turn];
            for(int x=max(p.x0,s.x-a);x<=min(p.x0+15,s.x+a);x++)
                for(int z=max(p.z0,s.z-b);z<=min(p.z0+15,s.z+b);z++){
                    int u=(x-s.x)*dx+(z-s.z)*dz,v=(z-s.z)*dx-(x-s.x)*dz;
                    var c=p.cell(x,z);
                    if(!c.water()||c.reserved()||c.road()||c.span()||c.spur()||c.quay())continue;
                    if(s.form==Form.RIBS)wreck(p,s,x,z,u,v,c.bed());
                    else cliff(p,s,x,z,u,v,c.bed());
                }
        }
    }
    // A steep broken shoulder, with a long axis and a tapered seaward end.
    private static double crag(double u,double v,double a,double b,double h){
        double d=u*u/(a*a)+v*v/(b*b);
        return h-(h+1)*d*(.36+.64*d);
    }
    private static void cliff(Painter p,Site s,int x,int z,int u,int v,int bed){
        double r=s.radius,h=s.relief,t=u/r;
        double seam=noise(814,x,z,5),wave=noise(293,x,z,2.8);
        double w=v+.46*sin(t*4)+.74*seam;
        double crest;
        int foot=bed+1;
        switch(s.form){
            case LIGHT -> {
                int count=s.relief;
                double lip=count==1?5.8:count==2?7.2:9.5;
                crest=max(crag(u,w,lip+1,4.2,6),crag(u+.66*r,w-2,3,2,3.5));
                crest=max(crest,crag(u-.68*r,w+1.5,2.6,2.1,4));
            }
            case SKERRIES -> {
                crest=crag(u+.51*r,w+1.2,.34*r,3.3,r>14?h*.39:h);
                crest=max(crest,crag(u-.16*r,w-1,.27*r,2.6,r>14?h:h*.46));
                crest=max(crest,crag(u-.78*r,w+2,.15*r,1.7,h*.27));
            }
            case ROOST -> {
                double saddle=noise(244,s.x,s.z,26);
                crest=crag(u-.36*r,w-.12*u,.52*r,4,h);
                crest=max(crest,crag(u+.52*r,w+1,.39*r,3.5,h*(.65+.41*saddle)));
                crest=max(crest,crag(u+.2*r,w-2.3,.58*r,2.6,h*.41));
            }
            case NEEDLES -> {
                // Clusters of vertical joints. The top of each finger is
                // displaced by the same fault, not by a fresh random roll.
                double shear=.16*u+seam;
                crest=crag(u+2.4,w-shear,.29*r,3.3,h);
                double split=noise(663,s.x,s.z,73);
                crest=max(crest,crag(u-.43*r,w+1.6,.21*r,2.6,h*(.6+.35*split)));
                crest=max(crest,crag(u+.68*r,w-.6,.19*r,2,h*(.38-.29*split)));
                crest=max(crest,crag(u-.8*r,w-2.5,.14*r,1.7,h*.22));
                crest=max(crest,crag(u,w,.82*r,4.4,h*.17));
            }
            case BLADE -> {
                // A steep scarp to windward and a long, dipping lee face.
                double fault=t+.27;
                crest=h*(1-max(-3.2*fault,.91*fault))-.66*w*w;
                crest=max(crest,crag(u+.7*r,w+1.6,.19*r,2.6,h*.24));
                crest=max(crest,crag(u-.44*r,w-2.1,.36*r,3.4,h*.35));
            }
            case WINDOW,TWINS -> {
                boolean pair=s.form==Form.TWINS;
                double y=h*(.76-.13*t-.45*t*t-1.8*max(0,abs(t)-.76))-.25*w*w;
                // Tidal scour cuts diagonally through the stacks. A square
                // cut would hide the two southern openings behind their
                // near abutments on the approach from the turn light.
                double bore=u-v*(pair?.60:s.turn==3?-.33:s.turn==2?.25:0);
                double span=r*(pair?.255:r<14?.28:.39);
                double centre=pair?(bore<0?-.35*r:.35*r):(r<14?-.08:.095)*r;
                double q=(bore-centre)/span;
                crest=max(y,crag(u+.51*r,w-.4,.43*r,5.2,h));
                crest=max(crest,crag(u-.61*r,w+1.1,.34*r,4.4,h*.62));
                if(abs(q)<1){
                    double arch=h*(pair&&bore>0?.38:.51)*sqrt(1-q*q);
                    // Leave the original water and bed in the open vault.
                    foot=SEA+2+(int)(arch+.1*w*w+.7*wave);
                }
            }
            default -> throw new AssertionError(s.form);
        }
        int top=SEA+(int)floor(crest+1.28*seam+.92*wave);
        if(s.form==Form.LIGHT){
            int count=s.relief;
            for(int k=0;k<count;k++){
                int anchor=(2*k+1-count)*3;
                if(abs(u-anchor)<=2&&abs(v)<=2){
                    int ledge=SEA+(count==1?9:count==2?(k==0?8:5):(k==1?9:5));
                    top=ledge-(max(abs(u-anchor),abs(v))==2?1:0);
                    if(abs(u-anchor)<=1&&abs(v)<=1)
                        lantern(p,x,z,u-anchor,v,ledge,count==1?6:count==2?4:3);
                }
            }
        }
        if(top<SEA||top<foot)return;
        int seed=hash(431,s.x,s.z);
        boolean cold=s.z< -3800,ochre=s.z>9500||s.x>13000;
        Block base=cold?DEEPSLATE:ochre?TUFF:STONE;
        Block body=cold?ANDESITE:ochre?DRIPSTONE_BLOCK:TUFF;
        Block layer=cold?TUFF:ochre?TERRACOTTA:ANDESITE;
        if(foot<SEA)p.solid(x,foot,SEA-1,z,base);
        int shift=(int)floor(.17*u+.8*seam);
        for(int j=max(foot,SEA);j<=top;j++){
            int cut=floorMod(j+shift+seed,11);
            Block rock=j<=SEA+1?base:cut==0||cut==1?layer:
                cut<5&&seam>.23?base:body;
            if(s.form==Form.ROOST&&j>=top-1&&crest>h*.44&&wave>-.38)
                rock=j==top?CALCITE:DIORITE;
            p.set(x,j,z,rock);
        }
    }
    // Low copper hoods and amber lenses cannot be mistaken for red/green
    // buoys. All masonry rests on the ledge directly below it.
    private static void lantern(Painter p,int x,int z,int i,int j,int ledge,int stem){
        int deck=ledge+stem;
        boolean corner=i*j!=0;
        if(!corner)p.box(x,ledge+1,z,x,deck-1,z,POLISHED_ANDESITE);
        p.set(x,deck,z,WAXED_EXPOSED_CUT_COPPER);
        p.box(x,deck+1,z,x,deck+2,z,corner?POLISHED_BLACKSTONE:OCHRE_FROGLIGHT);
        p.set(x,deck+3,z,WAXED_WEATHERED_CUT_COPPER);
        if(i==0&&j==0)p.set(x,deck+4,z,WAXED_CUT_COPPER);
    }

    // A keel lying on a stone shoal, exposed ribs and the torn edge of a
    // furled sail. The taller hull has retained a piece of the forecastle.
    private static void wreck(Painter p,Site s,int x,int z,int u,int v,int bed){
        int r=s.radius,a=abs(v),mast=s.relief,head=SEA+mast;
        double t=(double)u/r;
        int width=(int)round((r>12?3.6:2.8)*(1-.86*t*t));
        if(a<=width&&u<r-1){
            int floor=SEA-2+(int)floor(1.8*t*t);
            if(bed<floor)p.solid(x,bed+1,floor,z,TUFF);
            if(a==0)p.box(x,floor+1,z,x,SEA,z,DARK_OAK_WOOD);
            if(a>0&&floor<SEA-1)p.box(x,floor+1,z,x,SEA-1,z,SPRUCE_WOOD);
            int rail=SEA+(u<0?0:1)+(u>r-6?1:0)+(v<0?1:0);
            if(r>12&&u>r-8)rail+=2;
            if(mast<10&&u<0)rail+=max(0,3-abs(u+6)/2);
            if(a==width||u==r-2){
                boolean rib=(u+r)%3==1||u==r-2;
                if(rib||u>1||mast<10&&u< -3)
                    p.box(x,SEA,z,x,rail+(rib?1:0),z,rib?DARK_OAK_WOOD:SPRUCE_WOOD);
            }
            if(u>r-7&&u<r-2&&a<width){
                p.set(x,SEA,z,STRIPPED_SPRUCE_WOOD);
                if(r>12)p.set(x,SEA+3,z,STRIPPED_SPRUCE_WOOD);
            }
        }
        if(v!=0)return;
        if(mast<10){
            // On the capsized hull the spar leans across the stern.
            if(u>=-3&&u<=5){
                int rise=4+floorDiv(5-u,2);
                p.box(x,SEA+rise-1,z,x,SEA+rise,z,DARK_OAK_WOOD);
                if(u==5)p.box(x,SEA+1,z,x,SEA+rise,z,STRIPPED_SPRUCE_LOG);
            }
            return;
        }
        if(u==-2)p.box(x,SEA+1,z,x,head-1,z,STRIPPED_DARK_OAK_LOG);
        if(u==-1)p.box(x,head-1,z,x,head+1,z,DARK_OAK_WOOD);
        if(u==r-4)p.box(x,SEA+1,z,x,SEA+(r>12?11:4),z,SPRUCE_LOG);
        if(r>12&&abs(u-r+4)<=3)p.set(x,SEA+8,z,DARK_OAK_WOOD);
        int spar=head-4+floorDiv(u+2,5);
        if(u>=-7&&u<=(r>12?4:2)){
            p.set(x,spar,z,DARK_OAK_WOOD);
            if((u+2)%5==0)p.set(x,spar-1,z,DARK_OAK_WOOD);
            if(u< -2||r>12&&u>=0&&u<=3){
                int length=u==-5?1:u==-7?3:u>=0?7-u:4;
                p.box(x,spar-length,z,x,spar-1,z,u==-7||u==3?LIGHT_GRAY_WOOL:WHITE_WOOL);
            }
        }
    }
}
