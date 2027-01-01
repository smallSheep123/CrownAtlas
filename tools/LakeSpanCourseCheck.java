package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import cn.crownatlas.PassageClearance.Footprint;
import cn.crownatlas.SouthLanding.Tile;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.LakeSpanCourse.*;
import static cn.crownatlas.LakeSpanLanding.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Pure survey, or a closed QA world's region directory after a real walk.
 * "white DIR" or "bay DIR" inspects just that harbour. "out DIR" and
 * "back DIR" additionally require all intervening chunks on disk. */
public final class LakeSpanCourseCheck implements PassageClearance.Survey {
    private final String mode;
    private final SouthLandingCheck.Saved saved;
    private final BitSet rig=new BitSet(),hull=new BitSet();
    private int depth=999,poses,old,blocks,signs,required;
    private double separation=Double.POSITIVE_INFINITY;
    private boolean replay;
    private LakeSpanCourseCheck(String[] args){
        if(args.length!=0&&(args.length!=2||!Set.of("white","bay","out","back").contains(args[0])))
            throw new IllegalArgumentException("[white|bay|out|back REGION]");
        mode=args.length==0?"chart":args[0];
        saved=args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[1]));
    }
    private boolean inspectBank(boolean bay){
        return saved!=null&&!mode.equals(bay?"white":"bay");
    }
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}

    private static Tile design(Slip a,int x,int y,int z){
        int i=a.i(x,z),d=a.d(x,z);
        if(i== -1)return y<=63?Tile.WATER:y<=65&&a.rung(i,d)?Tile.RUNG:Tile.AIR;
        if(!a.deck(i,d)&&d!=a.first()-1)return Tile.OTHER;
        if(y==65)return a.post(i,d)?Tile.POST:Tile.DECK;
        return y>=66&&!a.lamp(i,d)?Tile.AIR:Tile.OTHER;
    }
    private Tile read(int x,int y,int z){
        String s=saved.at(x,y,z);
        if(s.startsWith("ladder/"))return s.equals(x<4000?"ladder/south":"ladder/east")?Tile.RUNG:Tile.OTHER;
        return saved.read(x,y,z);
    }
    private void board(Slip a,int d,boolean back){
        var p=a.sign(d,back);
        String key=a.bay()?(back?"packet":"bay"):(back?"home":"white");
        String face=a.bay()?(back?"north":"south"):(back?"east":"west");
        int x=p.getX(),y=p.getY(),z=p.getZ(),cx=x>>4,cz=z>>4;
        check(saved.at(x,y,z).equals("spruce_wall_sign/"+face),"bad board "+p);
        var path=saved.folder.resolve("r."+(cx>>5)+"."+(cz>>5)+".mca");
        try(var file=new RandomAccessFile(path.toFile(),"r")){
            file.seek(4L*((cx&31)+32*(cz&31)));
            int loc=file.readInt();check(loc!=0,"missing board chunk");
            file.seek((loc>>>8)*4096L);
            int len=file.readInt();
            check(len>1&&len+4<=(loc&255)*4096&&file.readUnsignedByte()==2,"bad chunk encoding");
            byte[] raw=new byte[len-1];file.readFully(raw);
            try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(raw)))){
                var list=NbtIo.read(in).getList("block_entities",Tag.TAG_COMPOUND);
                for(int i=0;i<list.size();i++){
                    var t=list.getCompound(i);
                    if(t.getInt("x")!=x||t.getInt("y")!=y||t.getInt("z")!=z)continue;
                    check(t.getBoolean("is_waxed")&&t.getCompound("ForgeData").getLong("crownatlas:span_landing_v1")==p.asLong()&&
                            t.getCompound("front_text").getList("messages",Tag.TAG_STRING).toString()
                                    .contains("journey.crownatlas.span_landing."+key),"unsealed or wrong board "+p);
                    signs++;return;
                }
            }
        }catch(IOException e){throw new UncheckedIOException(e);}
        throw new AssertionError("missing board "+p);
    }
    private static void nightWatch(){
        // The arrow came from the static merchant, not from the passenger
        // ship. Cover both old hulls, their planks, and the T at both ports.
        check(patrolled(6542,67,2334)&&patrolled(6548,67,2330)&&patrolled(6553,66,2326),
                "South Bay night transfer");
        for(var h:new HarbourPlan[]{HarbourPlan.ALL[0],HarbourPlan.ALL[3]}){
            for(int v=150;v<=216;v++)for(int u=-46;u<=43;u++){
                boolean pier=abs(u)<=4&&v<=172||u>=-30&&u<=32&&abs(v-169)<=3||
                        v>=166&&(abs(u+27)<=3||abs(u-29)<=3&&v<=203)||
                        abs(v-179)<=5&&u>=-25&&u<=-18||abs(v-190)<=5&&u>=22&&u<=26;
                boolean hull=abs(u+40)<=6&&abs(v-192)<=15||abs(u-39)<=4&&abs(v-184)<=12||
                        u>=-34&&u<=-31&&abs(v-186)<=1||u>=33&&u<=35&&abs(v-179)<=1;
                int x=h.x(u,v),z=h.z(u,v);
                if(pier||hull){
                    check(patrolled(x,Y,z)&&patrolled(x,Y+1,z)&&!patrolled(x,Y-7,z)&&
                            !patrolled(x,Y+7,z),"night watch "+x+","+z);
                }else if(v>=179&&abs(u)<=16)check(!patrolled(x,Y,z),"channel closed "+x+","+z);
            }
        }
    }
    private void dry(HarbourPlan h,int u,int v){
        int x=h.x(u,v),z=h.z(u,v);
        check(patrolled(x,Y,z)&&!patrolled(x,Y-12,z),"watch "+x+","+z);
        if(!inspectBank(h.id==3))return;
        var base=saved.at(x,Y-1,z);
        check(base.equals("spruce_planks")||base.equals("oak_planks")||base.equals("stripped_spruce_log"),"walkway "+x+","+z+" "+base);
        for(int y=Y;y<Y+3;y++)check(read(x,y,z)==Tile.AIR,"blocked access "+x+","+z);
    }
    private void approach(boolean bay){
        var a=slip(bay);
        var h=HarbourPlan.ALL[bay?3:0];
        // Walk from the other packet berth, around the loading crane,
        // across the T and out on the existing finger to its last planks.
        for(int u=-27;u<=29;u++)dry(h,u,169);
        for(int v=169;v<=201;v++)dry(h,-27,v);
        for(int u=-27;u<=-24;u++)dry(h,u,201);
        for(int v=169;v<=203;v++)dry(h,29,v);
        for(int d=a.first();d<=10;d++)for(int i=0;i<=4;i++){
            int x=a.x(i,d),z=a.z(i,d),v=h.v(x,z),u=h.u(x,z);
            var c=Atlas.at(x,z);
            var arm=MoleSection.at(h,1,v);
            check(c.bed()<=61&&!c.road()&&!c.quay()&&v>=204&&abs(u-h.tip(1))>10&&
                    arm.edge(u)>0&&!arm.batter(u,arm.edge(u)),"occupied pier "+x+","+z);
            check(patrolled(x,Y,z)&&!patrolled(x,Y-9,z),"extension watch");
            if(inspectBank(bay)){
                String floor=a.post(i,d)?"spruce_log":i==0||i==2?"oak_planks":"spruce_planks";
                check(saved.at(x,Y-1,z).equals(floor),"deck "+x+","+z);
                if(a.lamp(i,d))check(saved.at(x,Y+3,z).equals("lantern"),"light "+x+","+z);
            }
        }
        record Cell(int x,int y,int z){}
        var keys=new HashSet<Cell>();
        check(inspect(bay,(x,y,z)->{keys.add(new Cell(x,y,z));return design(a,x,y,z);}),"complete slip");
        check(!inspect(bay,(x,y,z)->y<=63?Tile.WATER:Tile.AIR),"accepted old berth");
        for(var k:keys)check(!inspect(bay,(x,y,z)->k.x==x&&k.y==y&&k.z==z?Tile.OTHER:design(a,x,y,z)),"ignored gap "+k);
        required+=keys.size();
        if(inspectBank(bay)){
            check(inspect(bay,this::read),"broken dock");
            for(boolean back:new boolean[]{true,false}){
                board(a,-4,back);
                if(bay)board(a,-47,back);
            }
        }
        var ship=at(bay,0);
        var frame=ship.frame();
        check(nearBank(ship.x(),ship.z(),6)&&nearBay(ship.x(),ship.z(),6)==bay&&
                nearWhite(ship.x(),ship.z(),6)!=bay&&ship.openSide()==1,"wrong bank");
        double px=a.x(0,0)+.5,pz=a.z(0,0)+.5;
        check(abs(frame.u(px,pz)-5.375)<1e-6&&abs(frame.v(px,pz))<1e-6,"boarding gap");
        var floor=new DeckFloor();
        for(int d:new int[]{-9,9}){
            double x=a.x(-1,d)+.5,z=a.z(-1,d)+.5;
            for(int k=-DeckFloor.RADIUS;k<=DeckFloor.RADIUS;k++)if(floor.slice(frame,k))
                check(floor.maxX<=x-.3||floor.minX>=x+.3||floor.maxZ<=z-.3||floor.minZ>=z+.3,"trapped swimmer");
        }
    }
    private void timber(Footprint f,Slip a){
        boolean bay=a.bay();
        double x=a.x(2,0)+.5,z=a.z(2,0)+.5;
        double centre=(a.first()+10)*.5,half=(11-a.first())*.5;
        check(!f.overlaps(x+(bay?0:centre),z-(bay?centre:0),bay?2.5:half,bay?half:2.5,false),"pier collision");
        for(int d:new int[]{-9,9}){
            double dx=a.x(-1,d)+(bay?3./32:.5),dz=a.z(-1,d)+(bay?.5:3./32);
            check(!f.overlaps(dx,dz,bay?3./32:.5,bay?.5:3./32,false),"rung collision");
        }
    }
    private void traffic(Pose p,Footprint f,Pose parked,boolean bay){
        double dx=abs(p.x()-parked.x()),dz=abs(p.z()-parked.z());
        separation=min(separation,hypot(dx,dz));
        check(max(dx,dz)>=16.5,"packet stops for idle vessel");
        check(!f.overlaps(parked.x(),parked.z(),bay?4.5:12.5,bay?12.5:4.5,false)&&
                !f.overlaps(parked.x(),parked.z(),bay?7.25:8,bay?8:7.25,true),"parked vessel contact");
    }
    private void older(Pose p,boolean bay){
        var f=new Footprint(p.frame());
        timber(f,slip(bay));traffic(p,f,at(bay,0),bay);old++;
    }
    private void coexist(){
        for(int i=0;i<=LakeCourse.LAST;i++)older(LakeCourse.at(i),false);
        for(int i=0;i<=LakeConvoy.LAST;i++){
            older(LakeConvoy.at(i),false);
            for(int n=0;n<3;n++)older(LakeConvoy.wing(i,n),false);
        }
        for(boolean up:new boolean[]{false,true})for(int i=0;i<=SouthCourse.last(up);i++){
            older(SouthCourse.at(up,i),true);
            if(!up)for(int n=0;n<SouthConvoy.count();n++)older(SouthConvoy.wing(i,n),true);
        }
    }
    private void column(int x,int z,boolean keel,boolean bay){
        var a=slip(bay);
        var h=HarbourPlan.ALL[bay?3:0];
        int u=h.u(x,z),v=h.v(x,z);
        if(v>280||abs(u)>90)return;
        boolean high=v<=200&&u>=28||abs(u+40)<=11&&abs(v-192)<=27||
                !bay&&abs(u+51)<=15&&abs(v-232)<=5;
        boolean pile=v<=198||v<=216&&u<=-24||v<=203&&u>=26;
        if(abs(u)>=22){
            int side=u<0?-1:1;
            var arm=MoleSection.at(h,side,v);
            int edge=arm.edge(abs(u));
            pile|=edge<=0||arm.batter(abs(u),edge);
            high|=abs(u-h.tip(side))<=10&&abs(v-h.end(side))<=10;
        }
        if(high||keel&&pile)throw new AssertionError("port obstruction "+x+","+z);
        if(saved==null||!inspectBank(bay)||abs(a.d(x,z))>14||abs(a.i(x,z))>17||replay)return;
        physical(x,z,keel);
    }
    private void physical(int x,int z,boolean keel){
        if(saved.chunks.size()>84)saved.chunks.clear();
        if(keel)for(int y=62;y<=63;y++){
            if(read(x,y,z)!=Tile.WATER)throw new AssertionError("saved keel "+x+","+y+","+z);
            blocks++;
        }
        var a=slip(x>4000);
        for(int y=keel?64:71;y<=86;y++){
            var t=read(x,y,z);
            if(t!=Tile.AIR&&!(a.rung(a.i(x,z),a.d(x,z))&&y<=65&&t==Tile.RUNG))
                throw new AssertionError("saved obstruction "+x+","+y+","+z+" "+saved.at(x,y,z));
            blocks++;
        }
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        if(x<2340||x>=6680||z< -145||z>=2355)throw new AssertionError("travel bounds");
        int k=x-2340+(z+145)*4340;
        if(hull.get(k)||!keel&&rig.get(k))return CLEAR;
        var c=Atlas.at(x,z);
        if(c.bed()>61||c.road()||c.span()||c.spur()||c.quay())throw new AssertionError("ground "+x+","+z);
        if(keel)depth=min(depth,63-c.bed());
        for(var mark:Atlas.tile(x,z).lights)
            if(max(abs(x-mark.x()),abs(z-mark.z()))<=(mark.kind()<2?1:4))throw new AssertionError("lamp "+mark);
        for(var site:LakeSpot.ALL)
            if(max(abs(x-site.x),abs(z-site.z))<=LakeSpot.EDGE)throw new AssertionError("lake shoal "+site.id);
        if(x>=2654&&x<=2676&&z>=-139&&z<=IsleWatch.LIP_Z)throw new AssertionError("island pier");
        if(x<2500)column(x,z,keel,false);
        if(x>6480)column(x,z,keel,true);
        if(replay)physical(x,z,keel);
        rig.set(k);if(keel)hull.set(k);
        return CLEAR;
    }
    private void sweep(Pose p){
        var f=new Footprint(p.frame());
        if(!district(p.x(),p.z())||f.scan(this)!=CLEAR)throw new AssertionError("outside corridor "+p);
        if(p.x()<2500){timber(f,slip(false));traffic(p,f,LakeCourse.at(0),false);}
        if(p.x()>6480){timber(f,slip(true));traffic(p,f,SouthCourse.at(false,0),true);}
        poses++;
    }
    private void run(boolean back){
        replay=mode.equals(back?"back":"out");
        if(replay){hull.clear();rig.clear();}
        int n=last(back),crossed=0;
        var prev=at(back,0);
        check(prev.equals(at(!back,last(!back))),"inconsistent reverse heading");
        var deck=new DeckMotion();deck.reset(prev.x(),prev.z(),prev.yaw());
        double length=0,maxYaw=0;
        int[] mark=new int[MARKS];
        double[] distance={9999,9999,9999};
        for(int i=0;i<=n;i++){
            var p=at(back,i);
            double d=hypot(p.x()-prev.x(),p.z()-prev.z()),turn=p.yaw()-prev.yaw();
            length+=d;maxYaw=max(maxYaw,abs(turn));
            if(d>LakeCourse.CRUISE_SPEED+1e-7||abs(turn)>1.4||abs(p.speed()-prev.speed())>.004)
                throw new AssertionError("abrupt manoeuvre "+i);
            double a=toRadians(p.yaw()-turn*.5);
            check(abs(-(p.x()-prev.x())*sin(a)+(p.z()-prev.z())*cos(a)-(p.speed()+prev.speed())*.5)<.0001,"slip");
            check(i==0||i==n?p.openSide()==1&&p.speed()==0:p.openSide()==0&&d>0,"open rail");
            deck.accept(p.x(),p.z());
            check(deck.advance(p.yaw(),round(200*p.speed())/200.),"deck continuity");
            if((prev.x()>=2469.5)!=(p.x()>=2469.5)){
                check(abs(p.z()-38.5)<.001,"white gate");crossed++;
            }
            if((prev.z()>=2257.5)!=(p.z()>=2257.5)){
                check(abs(p.x()-6617.875)<.001,"east of bay gate");crossed++;
            }
            sweep(new Pose((prev.x()+p.x())*.5,(prev.z()+p.z())*.5,(float)(prev.yaw()+turn*.5),0,0));
            sweep(p);prev=p;
            observe(p,i,mark,distance);
        }
        check(crossed==2&&abs(deck.x()-prev.x())<.01&&abs(deck.z()-prev.z())<.01,"wrong end or gates");
        for(int i=0;i<MARKS;i++){
            int k=sight(back,i),t=mark(back,i);
            check(mark[k]==t&&distance[k]<96&&(i==0||t>mark(back,i-1)+900),"missed sight "+k);
        }
        System.out.printf(Locale.ROOT,"LAKE_SPAN back=%s ticks=%d m=%.2f turn=%.3f marks=%d,%d,%d sightGap=%.1f,%.1f,%.1f%n",
                back,n,length,maxYaw,mark(back,0),mark(back,1),mark(back,2),distance[0],distance[1],distance[2]);
    }
    private static final int[] EAST={2654,4836,5500},SOUTH={-176,899,1027};
    private static void observe(Pose p,int i,int[] mark,double[] distance){
        for(int k=0;k<MARKS;k++){
            double gap=hypot(p.x()-EAST[k],p.z()-SOUTH[k]);
            if(gap<distance[k]){distance[k]=gap;mark[k]=i;}
        }
    }
    public static void main(String... args){
        nightWatch();
        var t=new LakeSpanCourseCheck(args);
        t.approach(false);t.approach(true);t.coexist();
        t.run(false);t.run(true);
        System.out.printf(Locale.ROOT,"LAKE_SPAN_OK mode=%s poses=%d old=%d columns=%d minDepth=%d nearest=%.2f required=%d signs=%d blocks=%d%n",
                t.mode,t.poses,t.old,t.rig.cardinality(),t.depth,t.separation,t.required,t.signs,t.blocks);
    }
}
