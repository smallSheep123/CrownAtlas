package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static java.lang.Math.*;
import static cn.crownatlas.ShipWatch.*;
import static cn.crownatlas.Shoal.*;

/** A glimpse affects only a pose. Check the real service schedule against a
 * second unmodified watch and round-trip mixed manifests through the book. */
public final class ShoalWatchCheck {
    private static int passes,seen,points,tests;
    private static void check(boolean ok,String message){tests++;if(!ok)throw new AssertionError(message);}
    private static void trial(int leg,Shoal b,int weather){
        var c=VesselCourse.start(leg/10,leg%10).order(false,2,0,false);
        var w=new ShipWatch();var old=new ShipWatch();
        var lane=SailingLane.between(c.from(),c.to());
        int ticks=0,mask=0,start=0,point=0;
        boolean dim=weather>0,storm=weather==3,wet=weather>=2;
        var bottom=Atlas.at(b.x,b.z);
        check(bottom.bed()>=58&&bottom.bed()<=60,"not a valid mark "+bottom);
        while(!c.arrived()&&ticks++<60000){
            c=c.tick();
            boolean range=false;
            if(abs(c.x()-b.x)<105&&abs(c.z()-b.z)<105){
                var f=ShipFrame.of(c.x(),c.z(),c.yaw());
                range=b.visible(f,f.wx(-1.5,-7.5),f.wz(-1.5,-7.5),6,dim,storm)&&w.showShoal(b,mask,f,dim);
                if(range){
                    check(!w.bearing.ready()&&!w.bearing.taking(),"started a rope");
                    if(start==0){start=ticks;seen++;}
                }
            }
            if(!range)w.bearing.clear();
            w.tick(true,false,false,false,wet,storm,c.from(),2,c.progress(),lane.length());
            old.tick(true,false,false,false,wet,storm,c.from(),2,c.progress(),lane.length());
            check(w.task()==old.task()&&w.available()==old.available(),"work changed");
            if(range&&w.hand(3).pose==Pose.WORK&&w.hand(3).gear==Gear.GLASS){
                mask|=w.pointedShoal();check(mask==b.bit,"wrong mark");
                var h=w.hand(3);
                check(abs(h.yaw-w.bearing.face(h))<1.01&&abs(h.pitch-w.bearing.pitch(h))<1.01,"wrong side");
                point++;
            }
            if(mask!=0&&ticks>start+160){
                var f=ShipFrame.of(b.x+.5,b.z-55,0);
                check(!w.showShoal(b,mask,f,dim),"same mark twice");break;
            }
        }
        check(point<=44,"repeated pointing");
        if(weather<2)check(point>0,"lost clear-weather gesture "+leg);
        if(point>0)points++;
        passes++;
        System.out.println("SHOAL_SIGNAL route="+leg+" weather="+weather+" start="+start+" pointing="+point);
    }
    private static void ledger(){
        var a=new UUID(71,63);var b=new UUID(122,49);
        var salt=new ShipRecord(6);var frost=new ShipRecord(4);
        var book=new VoyageBook();
        check(book.offer(salt)&&book.bookPassage(salt,a,ShipRecord.Job.CAPTAIN,7),"captain");
        check(book.offer(frost)&&book.bookPassage(frost,b,ShipRecord.Job.HAND,5),"deckhand");
        for(var v:new ShipRecord[]{salt,frost}){
            v.load=1;v.stage=ShipRecord.Stage.SAILING;v.course=v.course.order(false,2,0,false);
            while(v.course.progress()<390){v.course=v.course.tick();v.sailingTicks++;}
        }
        check(frost.sounding.earn(frost),"ordinary work");
        salt.shoalsSeen=SALT.bit;frost.shoalsSeen=FROST.bit;
        var start=book.save(new CompoundTag());
        var pocket=book.coins(a);var second=book.coins(b);
        for(int i=0;i<8;i++){
            book=VoyageBook.read(start);
            salt=book.find(salt.id);frost=book.find(frost.id);
            check(!book.locked()&&salt.customer.equals(a)&&frost.customer.equals(b)&&
                    salt.shoalsSeen==SALT.bit&&frost.shoalsSeen==FROST.bit,"marks crossed owners");
            check(pocket==book.coins(a)&&second==book.coins(b)&&salt.sounding.pay()==0&&
                    frost.sounding.pay()==1&&salt.wage()==0&&frost.wage()==0,"cue changed pay");
            start=book.save(new CompoundTag());
        }
        var legacy=salt.write();legacy.remove("shoalsSeen");
        check(new ShipRecord(legacy).shoalsSeen==0,"missing field");
        legacy.putString("shoalsSeen","1");
        check(new ShipRecord(legacy).shoalsSeen==0,"bad field");
        legacy.putByte("shoalsSeen",(byte)127);
        check(new ShipRecord(legacy).shoalsSeen==0,"forged mark");
        salt.release();check(salt.shoalsSeen==0,"released mark");
        salt.commission(b,ShipRecord.Job.PASSAGE,7);check(salt.shoalsSeen==0,"commission mark");
        var f=ShipFrame.of(SALT.x-7,SALT.z-12,0);
        var lead=new Sounding.Lead(1,SALT.x+.5,SALT.z+.5,4,16);
        check(Shoal.measured(f,lead,new Sounding.Reading(4,Sounding.Advice.DEEP,0))==SALT.bit,"cast lost");
        check(Shoal.measured(f,new Sounding.Lead(1,lead.x(),lead.z(),17,21),
                new Sounding.Reading(17,Sounding.Advice.DEEP,0))==0,"old bottom guessed");
        check(!SALT.visible(f,SALT.x+.5,SALT.z-90,6,false,false)&&
                !SALT.visible(f,SALT.x+.5,SALT.z-74,6,true,true)&&
                !SALT.visible(f,SALT.x+.5,SALT.z-55,3,false,false),"beyond sight");
    }
    public static void main(String[] args){
        ledger();
        for(int leg:new int[]{45,54,67,76,78,87})for(int weather=0;weather<=3;weather++)
            trial(leg,leg<60?FROST:leg==67||leg==76?SALT:AMBER,weather);
        System.out.println("SHOAL_SIGNAL_OK routes="+passes+" seen="+seen+" pointed="+points+" checks="+tests);
    }
}
