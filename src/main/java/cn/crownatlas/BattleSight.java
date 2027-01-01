package cn.crownatlas;

import java.util.List;

/** An impression from the same visible bodies as the personal chart. Never
 * read the strategic roster, save a strength figure or infer the other wing.
 * Banner numbers are local to a site and may recur in a separate valley. */
final class BattleSight {
    record Side(int banner,RealmAtlas realm){}
    record Site(String title,int x,int y,int z,Side first,Side second){
        Site {
            if(title==null||title.isBlank()||first==null||second==null||first.realm==null||second.realm==null||
                    first.realm==second.realm||first.banner<=0||second.banner<=0||first.banner==second.banner)
                throw new IllegalArgumentException("invalid chart banners");
        }
        boolean contains(double px,double py,double pz,int radius){
            double dx=px-(x+.5),dz=pz-(z+.5);
            return radius>0&&Math.abs(py-y)<=20&&dx*dx+dz*dz<=radius*radius;
        }
        boolean deployed(double px,double py,double pz){
            // The same colours pass one another on the coach road and on
            // the northern shelf. Only the ranks on the southern meadow
            // count. An observer on the road may still see those ranks.
            if(this==WEST)return Math.abs(px-(x+.5))<=24&&Math.abs(pz-(z+.5))<=10&&Math.abs(py-(y+.5))<=8;
            if(this==REED){
                // Inside the arch's combat yard. The rearmost arriving
                // file is 13 m north. Defeated guards retire 16–18 m north.
                double dx=px-(x+.5),dy=py-y,dz=pz-(z+.5);
                return Math.abs(dy)<=5&&dz>=-14&&dx*dx+dy*dy+dz*dz<=20*20;
            }
            return contains(px,py,pz,64);
        }
    }
    static Site ford(String key,int x,int y,int z){
        return new Site(key,x,y,z,new Side(3,RealmAtlas.WHEAT),new Side(4,RealmAtlas.COPPER));
    }
    static final Site SAND=ford("chart.crownatlas.site.134",11765,68,8209);
    static final Site WEST=ford("journey.crownatlas.west.place",11460,78,8024);
    static final Site REED=new Site("journey.crownatlas.front.place",1109,91,75,
            new Side(1,RealmAtlas.RED),new Side(2,RealmAtlas.BAY));
    private static final List<Site> SITES=List.of(SAND,WEST,REED);
    // The two regular patrolmen can wear exactly the same colours as a
    // gate file. Their detail is a uniform, never a battle standard.
    static boolean gateFile(int banner,int slot,int detail,boolean patrolling,boolean hired){
        return (banner==1||banner==2)&&detail==0&&!patrolling&&!hired&&
                ReedFront.formationSide(slot)==banner;
    }
    static Site nearby(double x,double y,double z,int range){
        for(var site:SITES)if(site.contains(x,y,z,Math.min(64,range)))return site;
        return null;
    }

    /** Only pass bodies which already went through ChartClient.detects. */
    static final class Tally {
        final Site site;
        private int left,right;
        private boolean attack;
        Tally(Site site){this.site=site;}
        void count(int banner,double x,double y,double z,boolean withdrawing,boolean fighting){
            if(withdrawing||!site.deployed(x,y,z))return;
            if(banner==site.first.banner)left++;
            else if(banner==site.second.banner)right++;
            else return;
            attack|=fighting;
        }
    }
    record Report(Site site,int left,int right,boolean fighting,long tick,long dayTime){
        int day(){return (int)(dayTime/24000+1);}
        String time(){
            int t=(int)(dayTime%24000),h=(6+t/1000)%24,m=t%1000*60/1000;
            return (h<10?"0":"")+h+":"+(m<10?"0":"")+m;
        }
    }
    // At most five samples per second while observing a battle. Showing a
    // crossed blade for a full clash keeps it legible between separate blows.
    static final int PERIOD=4,EXCHANGE=60;
    private Site current;
    private int range;
    private long sample=-1,exchange=-1;
    private double x,y,z;
    private Report report;

    void clear(){
        report=null;current=null;sample=exchange=-1;
    }
    // A disappearing body invalidates both counts immediately. If a fresh
    // scan still sees both sides, their last exchange need not blink off.
    void invalidate(){report=null;range=-1;}
    private boolean fresh(long now,double px,double py,double pz,int radius){
        if(now<sample)clear();
        if(current==null||now-sample>=PERIOD||radius!=range||!current.contains(px,py,pz,radius))return false;
        double dx=x-px,dy=y-py,dz=z-pz;
        return dx*dx+dy*dy+dz*dz<=2.25;
    }
    boolean reusable(Site site,long now,double px,double py,double pz,int radius){
        return current==site&&fresh(now,px,py,pz,radius);
    }
    private static int estimate(int seen){return seen<5?seen:seen&~1;}
    void record(Tally tally,long now,long dayTime,double px,double py,double pz,int radius){
        if(tally==null||now<0||dayTime<0||radius>64||!tally.site.contains(px,py,pz,radius)){clear();return;}
        if(tally.site!=current||now<sample||now-sample>PERIOD+1)clear();
        sample=now;current=tally.site;x=px;y=py;z=pz;range=radius;
        if(tally.left==0||tally.right==0){
            report=null;exchange=-1;
            return;
        }
        if(tally.attack)exchange=now;
        report=new Report(current,estimate(tally.left),estimate(tally.right),exchange>=0&&now-exchange<EXCHANGE,now,dayTime);
    }
    Report view(long now,double px,double py,double pz,int radius){
        return report!=null&&fresh(now,px,py,pz,radius)?report:null;
    }
}
