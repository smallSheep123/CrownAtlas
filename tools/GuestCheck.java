package cn.crownatlas;

import static java.lang.Math.*;

/** Pure real deck paths at 20 Hz with both order changes and moving crew. */
public final class GuestCheck {
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private int steps,searches,stops,restores;
    private double minCrew=10;
    private void through(boolean wet,int sign){
        GuestWalk g=new GuestWalk();
        var watch=new ShipWatch();
        var spar=new SparFloor();
        int landed=0,moving=0,riding=0;
        double x=g.u(),z=g.v(),h=g.y();
        for(int t=0;t<5200;t++){
            boolean here=t<215,there=t>=4790,hold=t>=1140&&t<1300;
            boolean alongside=t>=2520&&t<3100,training=t>=3470&&t<4090;
            boolean rain=wet&&t>1450&&t<=3750;
            double along=here?0:there?2260:(t-215)*2260./(4790-215);
            double pu=t<90?-14:t<=156?-14+(t-90)*.19:-1.46;
            double pv=t<225?0:t<=265?-(t-225)*.19:-7.6;
            watch.clearVisitors();watch.avoid(pu,pv);
            if(g.aboard())watch.avoid(g.u(),g.v());
            watch.flank(alongside?sign:0);
            watch.tick(!here&&!there,t>960&&t<1100,hold,training||alongside,rain,rain,
                    t<4330?6:7,here||there?0:2,along,2260);
            g.clear();
            for(int j=0;j<4;j++)g.avoid(watch.hand(j).u(),watch.hand(j).v());
            g.avoid(pu,pv);
            boolean chat=t>=790&&t<840;
            g.tick(here,there,false,here||there,pu> -10,chat,rain,t>=4610,alongside?sign:0);
            double delta=hypot(g.u()-x,g.v()-z);
            check(delta<=GuestWalk.STEP+.0001&&abs(g.y()-h)<=.5001,"stride");
            check(g.walking==(delta>0),"false walk animation");
            if(chat){check(delta==0,"walked while speaking");stops++;}
            if(g.walking)moving++;
            check(hypot(pu-g.u(),pv-g.v())>=.90,"player lane occupied");
            if(t>112&&!there){
                check(g.aboard()&&g.y()==67,"missed voyage");
                if(abs(g.u())<=3)check(SparFloor.walkable(g.u(),g.v(),6),"prop overlap");
                riding++;
                for(int j=0;j<4;j++){
                    double d=hypot(g.u()-watch.hand(j).u(),g.v()-watch.hand(j).v());
                    minCrew=min(minCrew,d);
                    check(d>=.90,"crew overlap "+j+" @"+t);
                }
                if(training){
                    spar.scene(6,pu,pv);
                    for(int j=0;j<4;j++)spar.avoid(watch.hand(j).u(),watch.hand(j).v());
                    spar.avoid(g.u(),g.v());
                    check(spar.place()&&hypot(g.u()-spar.x,g.v()-spar.z)>=.90,"spar overlap");
                }
            }
            if(t==318||t==925||t==2538||t==4603){
                searches+=g.searches();
                var recovered=GuestWalk.fromSeat(g.seat());
                check(recovered!=null&&recovered.u()==g.u()&&recovered.v()==g.v(),"lost seat");
                g=recovered;restores++;
            }
            if(g.phase()==GuestWalk.Phase.LANDED){
                check(there&&g.u()>=12&&g.y()==66&&g.seat()==0,"destination pier");
                landed++;
            }
            x=g.u();z=g.v();h=g.y();steps++;
        }
        searches+=g.searches();
        check(landed>=150&&moving>270&&moving<960&&riding>4550,"unfinished crossing");
    }
    private void missed(){
        for(int early=1;early<=108;early++){
            var g=new GuestWalk();
            boolean ashore=true;
            for(int t=0;t<550;t++){
                boolean here=t<early;
                if(t==early)ashore=!g.aboard();
                g.clear();
                g.tick(here,false,false,here,t>=early-32,false,false,false,0);
                if(!here)check(ashore?!g.aboard()&&g.seat()==0:g.aboard()&&g.seat()!=0,
                        "crossing changed after departure "+early);
            }
            check(ashore?g.ended():g.aboard(),"no dismissal");
        }
        var g=new GuestWalk();
        for(int i=0;i<100;i++)g.tick(true,false,false,false,false,false,false,false,0);
        check(g.u()==-12.75&&!g.walking,"closed gate");
        for(int i=0;i<140;i++){
            g.clear();g.avoid(-7,1);
            g.tick(true,false,false,true,false,false,false,false,0);
            check(g.u()<=-7.90&&g.seat()==0,"walked through visitor");
        }
        for(int bad:new int[]{-1,0,1,65535,64+(112<<8),Integer.MAX_VALUE})
            check(GuestWalk.fromSeat(bad)==null,"invalid seat");
    }
    private static void manifest()throws Exception{
        for(var job:ShipRecord.Job.values()){
            var ship=new ShipRecord(6);
            ship.commission(new java.util.UUID(56,12),job,7);ship.stage=ShipRecord.Stage.SAILING;
            var clean=ship.write();
            check(!clean.contains("saltPassenger"),"new voyage invented a passenger");
            int seat=112+(104<<8);
            var active=clean.copy();active.putInt("saltPassenger",seat);
            var bytes=new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.writeCompressed(active,bytes);
            var restored=new ShipRecord(net.minecraft.nbt.NbtIo.readCompressed(
                    new java.io.ByteArrayInputStream(bytes.toByteArray())));
            var saved=restored.write();
            check(saved.getInt("saltPassenger")==seat,"lost saved guest");
            saved.remove("saltPassenger");
            check(saved.equals(clean)&&restored.wage()==ship.wage(),"passenger altered manifest");
            active.putInt("saltPassenger",-5);
            check(new ShipRecord(active).write().equals(clean),"damaged cosmetic seat changed account");
            var back=new ShipRecord(7);back.commission(new java.util.UUID(56,12),job,6);
            var reverse=back.write();reverse.putInt("saltPassenger",seat);
            check(new ShipRecord(reverse).write().equals(back.write()),"passenger returned on wrong route");
        }
    }
    public static void main(String[] args)throws Exception{
        var test=new GuestCheck();
        for(int side:new int[]{-1,1})for(boolean rain:new boolean[]{false,true})test.through(rain,side);
        test.missed();
        manifest();
        check(test.searches<180,"unexpected replans");
        System.out.println("GUEST_OK steps="+test.steps+" plots="+test.searches+" held="+test.stops+
                " rejoined="+test.restores+" early=108 closestCrew="+test.minCrew);
    }
}
