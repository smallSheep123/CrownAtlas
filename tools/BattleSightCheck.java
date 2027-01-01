package cn.crownatlas;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import static cn.crownatlas.BattleSight.*;

/** No simulated battle state. Feed just the subset of banners which a
 * personal chart has already seen. Removed bodies and hidden terrain are
 * represented by the absence of a sighting, never by a second source. */
public final class BattleSightCheck {
    private static int checks;
    private static void check(boolean value){
        if(!value)throw new AssertionError("field marks #"+checks);
        checks++;
    }
    private static final double X=11742.5,Y=70,Z=8209.5;
    private static BattleSight.Tally company(Site site,int left,int right,boolean fighting){
        var t=new Tally(site);
        for(int j=0;j<left;j++)t.count(3,site.x()+j,site.y()+1,site.z()+10,false,fighting&&j==0);
        for(int j=0;j<right;j++)t.count(4,site.x()+j,site.y()+2,site.z()-10,false,false);
        return t;
    }
    private static Report tally(BattleSight eye,long now,int left,int right,boolean exchange){
        var t=company(SAND,left,right,exchange);
        t.count(1,11750,70,8201,false,true); // east gate banners
        t.count(2,11760,70,8216,false,true);
        t.count(3,11750,70,8194,true,true); // withdrawing
        t.count(4,11460,78,8024,false,true); // same colours elsewhere
        t.count(3,11754,100,8205,false,true);
        eye.record(t,now,now,X,Y,Z,64);
        return eye.view(now,X,Y,Z,64);
    }
    private static void observations(){
        check(SandField.center().x==SAND.x()+.5&&SandField.center().z==SAND.z()+.5&&
                SandField.center().y==SAND.y());
        check(nearby(X,Y,Z,24)==SAND&&nearby(X,Y,Z,22)==null&&nearby(X,Y,Z,0)==null);
        check(nearby(11700,70,8209,96)==null&&nearby(X,Y-30,Z,64)==null);
        var eye=new BattleSight();
        check(eye.view(0,X,Y,Z,64)==null);
        check(tally(eye,0,0,0,false)==null&&tally(eye,4,6,0,false)==null&&tally(eye,8,0,7,true)==null);
        for(int n=1;n<=24;n++)for(int m=1;m<=24;m++){
            var report=tally(eye,10,n,m,false);
            check(report.site()==SAND&&!report.fighting()&&report.left()<=n&&report.right()<=m&&
                    n-report.left()<=1&&m-report.right()<=1&&report.left()>0&&report.right()>0);
        }
        var a=tally(eye,100,12,12,false);
        for(int d=0;d<PERIOD;d++)check(eye.reusable(SAND,100+d,X,Y,Z,64)&&eye.view(100+d,X,Y,Z,64)==a);
        check(!eye.reusable(SAND,100+PERIOD,X,Y,Z,64)&&eye.view(100+PERIOD,X,Y,Z,64)==null);
        check(eye.view(101,X+3,Y,Z,64)==null&&eye.view(102,X,Y,Z,48)==null);
        check(eye.view(99,X,Y,Z,64)==null&&eye.view(100,X,Y,Z,64)==null);
        check(tally(eye,104,11,9,true).fighting());
        for(int elapsed=PERIOD;elapsed<=EXCHANGE;elapsed+=PERIOD)
            check(tally(eye,104+elapsed,11,8,false).fighting()==(elapsed<EXCHANGE));
        check(tally(eye,168,7,7,true).fighting());
        eye.invalidate();
        check(eye.view(168,X,Y,Z,64)==null&&!eye.reusable(SAND,168,X,Y,Z,64));
        check(tally(eye,169,6,7,false).fighting()&&tally(eye,170,0,1,true)==null);
    }
    private static void expiration(){
        var eye=new BattleSight();
        check(tally(eye,10,2,4,true).fighting()&&tally(eye,11,1,0,false)==null);
        check(!tally(eye,12,1,1,false).fighting());
        check(tally(eye,16,5,3,true).fighting()&&!tally(eye,30,5,3,false).fighting());
        check(tally(eye,34,3,2,true).fighting()&&!tally(eye,1,3,2,false).fighting());
        eye.clear();
        check(eye.view(1,X,Y,Z,64)==null&&!eye.reusable(SAND,1,X,Y,Z,64));
        var west=ford("some.other.key",11460,78,8024);
        var old=tally(eye,2,5,6,true);
        eye.record(company(west,3,6,false),3,41500,11465,78,8028,64);
        var area=eye.view(3,11465,78,8028,64);
        check(area.site()==west&&!area.fighting()&&area.left()==3&&area.right()==6&&
                old.site()==SAND&&old.fighting()&&eye.view(3,X,Y,Z,64)==null);
        check(area.day()==2&&area.time().equals("23:30")&&old.day()==1&&old.time().equals("06:00"));
        check(tally(eye,18000,8,11,false).time().equals("00:00")&&tally(eye,23999,3,4,false).time().equals("05:59"));
        eye.record(company(SAND,2,4,true),24001,24001,X,Y,Z,96);
        check(eye.view(24001,X,Y,Z,96)==null);
    }
    private static void paper(){
        var eye=new BattleSight();
        var report=tally(eye,650,12,12,false);
        for(int span:new int[]{64,82,132,360})for(int scale:new int[]{1,2,4}){
            int mid=span/2;
            for(int offset=-mid;offset<mid;offset++){
                var v=new ChartView(0,0,span,span,SAND.x()+.5-offset*scale,SAND.z()+.5,scale);
                var a=BattleInk.place(report,v,mid,mid,(l,t,r,b)->true);
                check(a!=null&&a.report()==report&&a.over(a.x(),a.y())&&!a.over(mid,mid)&&
                        a.left()>0&&a.top()>0&&a.bottom()<span&&a.right()<span&&
                        (Math.abs(mid-a.x())>16||Math.abs(mid-a.y())>14));
                var spare=BattleInk.place(report,v,mid,mid,(l,t,r,b)->t>a.y()||b<a.y());
                check(spare!=null&&!spare.over(a.x(),a.y()));
            }
        }
        var paper=new ChartView(0,0,160,160,X,Z,1);
        check(BattleInk.place(null,paper,80,80,(l,t,r,b)->true)==null);
        check(BattleInk.place(report,paper,80,80,(l,t,r,b)->false)==null);
        check(BattleInk.place(report,new ChartView(0,0,320,160,X,Z,64),160,80,(l,t,r,b)->true)==null);
        check(BattleInk.place(report,new ChartView(0,0,160,160,0,0,1),80,80,(l,t,r,b)->true)==null);
    }
    public static void main(String...args)throws Exception{
        observations();expiration();paper();
        for(var name:java.util.List.of("zh_cn","en_us")){
            var json=JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/crownatlas/lang/"+name+".json"))).getAsJsonObject();
            for(var k:new String[]{"flags","clash","seen","time"}){
                String pattern=json.get("chart.crownatlas.battle."+k).getAsString();
                String result=String.format(pattern,"aa","bb");
                check(result.contains("aa")&&result.contains("bb")==(k.equals("seen")||k.equals("time")));
            }
            check(json.has(SAND.title())&&json.has("journey.crownatlas."+SAND.first().realm().key)&&
                    json.has("journey.crownatlas."+SAND.second().realm().key));
        }
        System.out.println("BATTLE_SIGHT_OK checks="+checks+" banners=3/4 ranks=1..24 fog=local only");
    }
}
