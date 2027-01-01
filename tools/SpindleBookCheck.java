package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.LakeCourse.DECK_Y;

/** One real timetable and one persistent ship from the bay through the
 * vineyard to Spindle. The survey of water and bridge geometry is separate. */
public final class SpindleBookCheck {
    private static final UUID A=new UUID(77,1),B=new UUID(77,2),ZERO=new UUID(0,0);
    private static final double U=-.75,V=2.25;
    private static int checks,reads,rejected,crossings;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(LakeLaunch boat){return boat.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var stream=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,stream);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(stream.toByteArray()));
    }
    private static LakeLaunch reload(LakeLaunch boat)throws IOException{
        var tag=zip(save(boat));
        var next=boat.river()?LakeLaunch.readSouth(tag):LakeLaunch.read(tag);
        check(!next.locked()&&!next.sailing()&&next.ship().equals(boat.ship())&&
                Objects.equals(next.visitor(),boat.visitor())&&next.hasFoot()==boat.hasFoot()&&
                next.tick()==boat.tick()&&next.pose().equals(boat.pose())&&next.length()==boat.length()&&
                next.spindle()==boat.spindle()&&next.atSpindle()==boat.atSpindle()&&
                next.atVineyard()==boat.atVineyard()&&next.upstream()==boat.upstream(),"load changed trip");
        check((boat.river()?LakeLaunch.read(tag):LakeLaunch.readSouth(tag)).locked(),"wrong service accepted record");
        if(boat.sailing())tag.putString("state","STOPPED");
        check(tag.equals(save(next)),"load changed more than sailing latch");
        return next;
    }
    private static void bad(LakeLaunch boat,Consumer<CompoundTag> change)throws IOException{
        var t=save(boat);change.accept(t);t=zip(t);
        var l=LakeLaunch.readSouth(t);
        check(l.locked()&&!l.isDirty()&&l.ship()==null&&!l.docked()&&!l.sailing()&&!l.atVineyard()&&
                !l.atSpindle()&&!l.start(A)&&!l.startSpindle(A)&&!l.start(A,true)&&!l.advance(A)&&
                !l.pause(A)&&!l.resume(A)&&!l.stop(A)&&!l.abandon(A)&&!l.recall()&&!l.missBerth(A)&&
                !l.remember(A,0,DECK_Y,0)&&l.rejoin(A,0,DECK_Y,0)==null&&t.equals(save(l)),
                "damaged packet became usable or changed");
        rejected++;
    }
    private static void board(LakeLaunch boat){
        var frame=boat.pose().frame();
        check(boat.remember(A,frame.wx(U,V),DECK_Y,frame.wz(U,V))&&boat.hasFoot(),"board guest");
    }
    private static void atFoot(LakeLaunch boat){
        var frame=boat.pose().frame();
        double x=frame.wx(U,V),z=frame.wz(U,V);
        var spot=boat.rejoin(A,x+.02,DECK_Y,z);
        check(spot!=null&&Math.abs(spot.x()-x)<1e-6&&Math.abs(spot.z()-z)<1e-6&&spot.y()==DECK_Y&&
                boat.rejoin(B,x,DECK_Y,z)==null&&boat.rejoin(A,x+1.1,DECK_Y,z)==null&&
                boat.rejoin(A,x,DECK_Y+1,z)==null,"deck join changed passenger or position");
    }
    private static LakeLaunch spindle(){
        return LakeLaunch.freshSouth(SpindleLanding.X+.5,SpindleLanding.Z+.5);
    }
    private static void choices()throws IOException{
        var white=LakeLaunch.fresh();
        check(!white.atSpindle()&&!white.atVineyard()&&!white.startSpindle(A)&&save(white).getInt("v")==1,
                "Whiteport became the river packet");
        check(white.start(A,true)&&!white.startSpindle(A)&&save(white).getInt("v")==2,"Whiteport convoy");
        reload(white);
        var bay=LakeLaunch.freshSouth(SouthCourse.BAY_X+.5,SouthCourse.BAY_Z+.5);
        check(!bay.atVineyard()&&!bay.atSpindle()&&!bay.startSpindle(A)&&save(bay).getInt("v")==3,
                "Bay cannot jump straight to Spindle");
        var vine=LakeLaunch.freshSouth(SouthLanding.X+.5,SouthLanding.Z+.5);
        check(vine.atVineyard()&&!vine.spindle()&&vine.pose().equals(SpindleCourse.at(false,0))&&
                !vine.startSpindle(null)&&!vine.startSpindle(vine.ship())&&!vine.startSpindle(ZERO)&&
                !vine.start(A,true)&&vine.start(A)&&vine.upstream()&&!vine.spindle(),"old Vineyard key");
        var end=reload(spindle());
        check(end.ship()!=null&&end.spindle()&&end.river()&&end.atSpindle()&&!end.atVineyard()&&
                end.upstream()&&end.tick()==0&&end.pose().equals(SpindleCourse.at(true,0))&&
                !end.startSpindle(A)&&!end.start(A,true)&&end.start(A)&&end.spindle()&&end.upstream(),"terminal key");
        check(LakeLaunch.freshSouth(SpindleLanding.X+.5,SpindleLanding.Z+.5-112).atSpindle()&&
                !LakeLaunch.freshSouth(SpindleLanding.X+.5,SpindleLanding.Z+.5-113).atSpindle(),
                "first sight on a different shore");
    }
    private static LakeLaunch cross(LakeLaunch boat,boolean upstream)throws IOException{
        var id=boat.ship();var berth=boat.pose();
        check(boat.docked()&&boat.atSpindle()==upstream&&boat.atVineyard()!=upstream,"wrong embarking station");
        board(boat);boat=reload(boat);atFoot(boat);
        check(!boat.start(B)&&!boat.startSpindle(B)&&!boat.start(A,true)&&boat.pose().equals(berth),"guest or convoy leak");
        check((upstream?boat.start(A):boat.startSpindle(A))&&boat.tick()==0&&boat.spindle()&&
                boat.upstream()==upstream&&boat.pose().equals(berth)&&boat.owns(A)&&!boat.convoy(),"jump on departure");
        var tags=save(boat);
        check(tags.getInt("v")==5&&tags.getInt("course")==SpindleCourse.VERSION&&
                tags.getString("leg").equals("spindle")&&!tags.contains("wings")&&!tags.contains("diverted"),"v5 route");
        int last=SpindleCourse.last(upstream);
        int first=SpindleCourse.bridge(upstream,0),second=SpindleCourse.bridge(upstream,1);
        check(first>0&&second>first&&second<last&&boat.length()==last,"bridge schedule");
        for(int tick=0;tick<last;tick++){
            var here=boat.pose();
            check(boat.sailing()&&boat.tick()==tick&&here.equals(SpindleCourse.at(upstream,tick))&&
                    !boat.atSpindle()&&!boat.atVineyard()&&!boat.start(A)&&!boat.startSpindle(A)&&
                    !boat.advance(B)&&boat.ship().equals(id),"wrong leg, owner or tick");
            if(tick==0||tick==1||tick%997==0||tick==first||tick==second||tick+1==last){
                if(tick==first||tick==second)crossings++;
                if(tick==second)check(boat.pause(A)&&!boat.resume(B),"wrong pause owner");
                boat=reload(boat);atFoot(boat);
                check(boat.state()==LakeLaunch.State.STOPPED&&boat.owns(A)&&!boat.recall()&&!boat.abandon(A)&&
                        !boat.start(A)&&!boat.startSpindle(A)&&!boat.advance(A)&&boat.resume(A),"restart bypassed passenger");
            }
            check(boat.advance(A)&&boat.tick()==tick+1,"missed a step");
            var next=boat.pose();
            check(Math.hypot(next.x()-here.x(),next.z()-here.z())<=LakeCourse.CRUISE_SPEED+1e-7&&
                    Math.abs(Math.IEEEremainder(next.yaw()-here.yaw(),360))<2,"world jump or raw yaw wrap");
        }
        check(boat.docked()&&boat.visitor()==null&&boat.hasFoot()&&boat.ship().equals(id)&&
                boat.atSpindle()!=upstream&&boat.atVineyard()==upstream&&
                boat.pose().equals(SpindleCourse.at(!upstream,0))&&boat.pose().openSide()==-1,
                "wrong final mooring");
        boat=reload(boat);atFoot(boat);
        return boat;
    }
    private static void roundTrip()throws IOException{
        var boat=LakeLaunch.freshSouth(false);
        var id=boat.ship();var bay=boat.pose();
        board(boat);
        check(boat.start(A,true)&&boat.convoy()&&save(boat).getInt("v")==4,"original three escorts");
        while(!boat.docked())check(boat.advance(A),"out from bay");
        var junction=boat.pose();
        check(junction.equals(SouthCourse.at(true,0))&&junction.equals(SpindleCourse.at(false,0))&&
                boat.atVineyard()&&!boat.convoy()&&save(boat).getInt("v")==3,"drop wings before new reach");
        boat=cross(boat,false);
        boat=cross(boat,true);
        check(boat.ship().equals(id)&&boat.pose().equals(junction)&&!boat.start(A,true),"same hull at junction");
        var repeat=reload(boat);
        check(repeat.startSpindle(A)&&!repeat.upstream()&&repeat.spindle()&&repeat.pose().equals(junction),
                "second southbound choice");
        check(boat.start(A)&&boat.upstream()&&!boat.spindle()&&boat.pose().equals(junction)&&
                save(boat).getInt("v")==3,"default key still returns north");
        boat=reload(boat);atFoot(boat);
        check(boat.resume(A),"resume north arm");
        while(!boat.docked())check(boat.advance(A),"return north");
        check(boat.ship().equals(id)&&boat.pose().equals(bay)&&boat.clear(A)&&!boat.startSpindle(A)&&
                boat.start(B,true)&&save(boat).getInt("v")==4,"guest handover at bay");
    }
    private static void abandon(LakeLaunch boat,UUID id,LakeCourse.Pose home)throws IOException{
        check(boat.stop(A)&&!boat.hasFoot()&&!boat.abandon(B)&&!boat.recall(),"swimmer privacy");
        boat=reload(boat);
        check(boat.rejoin(A,boat.pose().x(),DECK_Y,boat.pose().z())==null&&boat.abandon(A)&&
                !boat.resume(A)&&!boat.start(B),"unattended boat still moving");
        boat=reload(boat);
        check(boat.recall()&&boat.docked()&&boat.tick()==0&&boat.ship().equals(id)&&
                boat.pose().equals(home)&&!boat.recall()&&!boat.hasFoot(),"wrong recall berth");
        reload(boat);
    }
    private static void diversion(boolean upstream)throws IOException{
        var boat=upstream?spindle():LakeLaunch.freshSouth(true);
        var home=boat.pose();var id=boat.ship();
        board(boat);
        check((upstream?boat.start(A):boat.startSpindle(A))&&boat.advance(A)&&!boat.missBerth(A),"early reverse");
        abandon(reload(boat),id,home);
        while(boat.tick()+1<boat.length())check(boat.advance(A),"approach closed quay");
        var old=boat.pose().frame();var end=boat.at(boat.length());
        check(!boat.missBerth(B)&&boat.missBerth(A)&&boat.spindle()&&boat.tick()==0&&boat.owns(A)&&
                !boat.docked()&&!boat.sailing()&&!boat.atSpindle()&&!boat.atVineyard()&&!boat.convoy()&&
                boat.upstream()!=upstream&&boat.pose().equals(end)&&save(boat).getBoolean("diverted"),
                "closed landing must not grant berth or change position");
        boat=reload(boat);
        check(boat.rejoin(A,old.wx(U,V),DECK_Y,old.wz(U,V))!=null&&!boat.start(A)&&!boat.startSpindle(A),
                "passenger lost at rejected landing");
        bad(boat,t->t.remove("diverted"));bad(boat,t->t.putBoolean("upstream",upstream));
        abandon(reload(boat),id,home);
        check(boat.resume(A)&&boat.advance(A),"manual diversion");
        abandon(reload(boat),id,home);
        while(boat.tick()+1<boat.length())check(boat.advance(A),"return to original bank");
        var bothClosed=reload(boat);
        check(bothClosed.resume(A)&&bothClosed.missBerth(A)&&bothClosed.pose().equals(home)&&
                !bothClosed.docked()&&!save(bothClosed).contains("diverted"),"second refused landing");
        abandon(reload(bothClosed),id,home);
        check(boat.advance(A)&&boat.docked()&&boat.ship().equals(id)&&boat.pose().equals(home)&&
                boat.atSpindle()==upstream&&boat.atVineyard()!=upstream,"original quay not recovered");
        atFoot(reload(boat));
    }
    private static void damaged()throws IOException{
        var boat=LakeLaunch.freshSouth(true);board(boat);
        bad(boat,t->t.putString("leg","spindle"));
        check(boat.startSpindle(A)&&boat.advance(A),"prepare crossing");
        int length=boat.length();
        bad(boat,t->t.putInt("v",3));bad(boat,t->t.putInt("v",4));bad(boat,t->t.putInt("v",6));
        bad(boat,t->t.remove("leg"));bad(boat,t->t.putString("leg","south"));
        bad(boat,t->t.putLong("course",SpindleCourse.VERSION));bad(boat,t->t.putInt("course",0));
        bad(boat,t->t.putInt("wings",3));bad(boat,t->t.putInt("tick",length));bad(boat,t->t.putInt("tick",-1));
        bad(boat,t->t.remove("upstream"));bad(boat,t->t.putBoolean("upstream",true));
        bad(boat,t->t.remove("origin"));bad(boat,t->t.putString("origin","spindle"));
        bad(boat,t->t.putBoolean("diverted",true));bad(boat,t->t.putInt("diverted",0));
        bad(boat,t->t.remove("visitor"));bad(boat,t->t.putUUID("visitor",ZERO));
        bad(boat,t->t.putUUID("visitor",t.getUUID("ship")));bad(boat,t->t.putString("state","BERTH"));
        bad(boat,t->t.getCompound("deck").putUUID("who",B));bad(boat,t->t.getCompound("deck").putDouble("u",13));
        bad(boat,t->t.putString("unexpected","future"));
        bad(spindle(),t->{t.putString("origin","vineyard");t.putBoolean("diverted",true);});
        var path=Files.createTempFile("spindle-unreadable-",".fixture");
        try{
            Files.writeString(path,"original");
            var missing=LakeLaunch.readSouth(null);
            check(missing.locked(),"unreadable boat reappeared");
            missing.setDirty();missing.save(path.toFile());
            check(Files.readString(path).equals("original"),"forced write destroyed unreadable save");
        }finally{Files.deleteIfExists(path);}
    }
    public static void main(String[] args)throws IOException{
        choices();roundTrip();diversion(false);diversion(true);damaged();
        check(crossings==4,"missed a bridge load");
        System.out.println("SPINDLE_BOOK_OK checks="+checks+" compressed="+reads+" rejected="+rejected+
                " bridges="+crossings+" outward="+SpindleCourse.last(false)+" home="+SpindleCourse.last(true)+
                " versions=1,2,3,4,5");
    }
}
