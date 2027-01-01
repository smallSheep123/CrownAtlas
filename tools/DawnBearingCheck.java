package cn.crownatlas;

/** No level, renderer, packet or generated terrain is needed. */
public final class DawnBearingCheck {
    private static final double PX=11742.5,PZ=8209.5;
    private static final String ORDER="journey.crownatlas.west.dawn.order";
    private static final BattleInk.Space CLEAR=(l,t,r,b)->true;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    public static void main(String[] args){
        int range=(int)Math.round(Math.hypot(PX-DawnBearing.X,PZ-DawnBearing.Z));
        var memo=DawnBearing.hear(ORDER,new Object[]{range,67L},70,PX,70,PZ);
        check(memo!=null&&memo.equals(DawnBearing.hear(ORDER,new Object[]{range+"","67"},70,PX,70,PZ)),
                "serialised order");
        check(DawnBearing.X==WestRoute.CENTER.x&&DawnBearing.Z==WestRoute.CENTER.z,"wrong destination");
        for(var fields:new Object[][]{{},{range},{range,67,7},{range,-1},{range,"71"},{range,"one"},{84,60}}){
            check(DawnBearing.hear(ORDER,fields,70,PX,70,PZ)==null,"malformed order");
        }
        check(DawnBearing.hear("journey.crownatlas.west.notice",new Object[]{range,60},70,PX,70,PZ)==null&&
                DawnBearing.hear(ORDER,new Object[]{range,60},70,11721.5,71,8124.5)==null,"unsolicited direction");
        check(memo.active(70,PX,70,PZ)&&memo.active(1409,11588.5,80,8107.1)&&
                memo.active(1000,11601.5,72,7996.5)&&!memo.active(1410,PX,70,PZ)&&
                !memo.active(69,PX,70,PZ)&&!memo.active(510,PX,70,7850)&&
                !memo.active(1100,11483.5,79,8029.1)&&!memo.active(1100,11460.5,76,8008.5),
                "time, area, ridge or arrival");
        int cases=0;
        for(int span=64;span<=132;span+=2){
            var v=new ChartView(10,4,span,span,PX,PZ,2);
            var a=memo.place(v,PX,PZ,true,CLEAR);
            check(a!=null&&a.metres()==range&&a.edge()!=null&&a.edge().x()<0&&a.edge().y()<0&&
                    v.contains(a.x()-5,a.y()-5)&&v.contains(a.x()+5,a.y()+5),"mini projection");
            var b=memo.place(v,PX,PZ,true,(l,t,r,f)->l>a.x()+5||t>a.y()+5||r<a.x()-5||f<a.y()-5);
            check(b!=null&&b.x()>a.x()+10&&b.y()>a.y()&&b.edge().equals(a.edge()),"occupied rim");
            cases++;
        }
        var local=new ChartView(40,40,280,148,PX,PZ,1);
        var arrow=memo.place(local,PX,PZ,false,CLEAR);
        check(arrow!=null&&arrow.edge()!=null&&arrow.edge().x()<0&&arrow.edge().y()<0&&
                memo.place(local,PX,PZ,false,(l,t,r,b)->false)==null,"map edge or priority");
        for(int height=360;height<=390;height++){
            var v=new ChartView(25,15,720,height,PX,PZ,1);
            var m=memo.place(v,PX,PZ,false,CLEAR);
            check(m!=null&&v.contains(m.x()-5,m.y()-5)&&v.contains(m.x()+5,m.y()+5),
                    "mark disappears or clips at edge "+height);
        }
        var region=new ChartView(20,20,300,180,PX,PZ,4);
        var actual=memo.place(region,PX,PZ,false,CLEAR);
        check(actual!=null&&actual.edge()==null&&actual.x()==(int)region.screenX(DawnBearing.X)&&
                actual.y()==(int)region.screenY(DawnBearing.Z)&&
                memo.place(region,PX,PZ,false,(l,t,r,b)->false)==null&&
                memo.place(new ChartView(20,20,300,180,0,0,256),PX,PZ,false,CLEAR)==null&&
                memo.place(new ChartView(20,20,300,180,0,0,1),PX,PZ,false,CLEAR)==null,"false location");
        System.out.println("Dawn bearing OK, "+cases+" rim and collision sizes, order, timing, local and region");
    }
}
