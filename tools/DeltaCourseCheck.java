package cn.crownatlas;

import cn.crownatlas.SouthLanding.Tile;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.DeltaLanding.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** No arguments surveys both steps and the four sailings. Add "ferry DIR"
 * or "cape DIR" for the closed QA world's region directory. An explicit
 * final "pier" restricts the NBT replay to the stepped hull and quay.
 * An optional "down" or "up" checks every column of that sailing from
 * disk as well. Only use it for a continuous, fully generated passage. */
public final class DeltaCourseCheck implements PassageClearance.Survey {
    private final long[] sampled=new long[1<<17];
    private final SeaMarks.Site[] marks=SeaMarks.sites().stream()
            .filter(s->DeltaCourse.district(s.x(),s.z())).toArray(SeaMarks.Site[]::new);
    private final SouthLandingCheck.Saved saved;
    private final boolean atCape,pierOnly;
    private final String full;
    private boolean replay;
    private int depth=999,air=999,cells,columns,poses,notices,blocks,required;
    private DeltaCourseCheck(String... args){
        if(args.length!=0&&(args.length<2||args.length>3||!Set.of("ferry","cape").contains(args[0])||
                args.length==3&&!Set.of("pier","down","up").contains(args[2])))
            throw new IllegalArgumentException("[ferry|cape REGION [pier|up|down]]");
        saved=args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[1]));
        atCape=args.length>0&&args[0].equals("cape");
        pierOnly=args.length==3&&args[2].equals("pier");
        full=args.length==3&&!pierOnly?args[2]:"";
    }
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    private Tile read(int x,int y,int z){
        String id=saved.at(x,y,z);
        if(id.startsWith("ladder/"))return id.equals(x==FERRY_X-1?"ladder/west":"ladder/east")?Tile.RUNG:Tile.OTHER;
        return saved.read(x,y,z);
    }
    private static boolean rung(int x,int z){
        return x==FERRY_X-1&&abs(z-FERRY_Z)==9||x==CAPE_X+1&&abs(z-CAPE_Z)==9||
                x==SpindleLanding.X+1&&abs(z-SpindleLanding.Z)==9;
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        int i=(x*39143+z*61997)&(sampled.length-1);
        long key=((long)x<<32)|((long)z<<1);
        if((sampled[i]&~1L)==key&&(!keel||(sampled[i]&1L)!=0))return CLEAR;
        var c=Atlas.at(x,z);
        if(c.bed()>61||c.reserved()||c.quay()||c.spur()||c.span()!=c.road())
            throw new AssertionError("ground "+x+","+z);
        if(keel)depth=min(depth,63-c.bed());
        if(c.span()){
            int roof=RiverSpan.air(x,z,c);
            if(roof<23)throw new AssertionError("arch "+x+","+z);
            air=min(air,roof);
        }
        for(var lamp:Atlas.tile(x,z).lights)
            if(max(abs(lamp.x()-x),abs(lamp.z()-z))<=(lamp.kind()<2?1:4))throw new AssertionError("lamp "+lamp);
        for(var p:Atlas.tile(x,z).places)
            if(max(abs(p.x()-x),abs(p.z()-z))<=34)throw new AssertionError("landmark "+p);
        for(var p:marks)if(abs(p.x()-x)<=p.rx()&&abs(p.z()-z)<=p.rz())throw new AssertionError("rock "+p);
        if(replay||saved!=null&&abs(z-(atCape?CAPE_Z:FERRY_Z))<=13&&abs(x-(atCape?CAPE_X:FERRY_X))<=32){
            // Bound memory during a six-kilometre replay. Travel is nearly
            // monotone in z and a few dozen chunks cover each turn.
            if(saved.chunks.size()>96)saved.chunks.clear();
            if(keel)for(int y=62;y<=63;y++){
                if(read(x,y,z)!=Tile.WATER)throw new AssertionError("keel "+x+","+y+","+z);
                blocks++;
            }
            for(int y=keel?64:71;y<=86;y++){
                var t=read(x,y,z);
                if(t!=Tile.AIR&&!(rung(x,z)&&y<=65&&t==Tile.RUNG))
                    throw new AssertionError("obstruction "+x+","+y+","+z+" "+saved.at(x,y,z));
                blocks++;
            }
        }
        sampled[i]=key|(keel?1:0);columns++;
        return CLEAR;
    }
    private void sweep(LakeCourse.Pose p){
        var hull=new PassageClearance.Footprint(p.frame());
        check(DeltaCourse.district(p.x(),p.z())&&SailingLane.safe(p.x(),p.z(),p.yaw())&&
                hull.scan(this)==CLEAR,"unsafe water");
        if(abs(p.z()-SpindleLanding.Z)<=30)lip(hull,SpindleLanding.X,SpindleLanding.Z,-1,20);
        if(abs(p.z()-FERRY_Z)<=30)lip(hull,FERRY_X,FERRY_Z,1,36);
        if(abs(p.z()-CAPE_Z)<=30)lip(hull,CAPE_X,CAPE_Z,-1,20);
        poses++;
    }
    private static void lip(PassageClearance.Footprint hull,int x,int z,int dir,int length){
        check(!hull.overlaps(x+.5+dir*2,z+.5,2.5,11.5,false)&&
                !hull.overlaps(x+.5+dir*(length+5)*.5,z+.5,(length-4)*.5,2.5,false),"timber");
        for(int side:new int[]{-9,9})
            check(!hull.overlaps(x+.5-dir*(.5+3./32),z+.5+side,3./32,.5,false),"rung");
    }
    private void sail(boolean cape,boolean upstream){
        replay=atCape==cape&&full.equals(upstream?"up":"down");
        if(replay)Arrays.fill(sampled,0);
        var first=DeltaCourse.at(cape,upstream,0);
        int n=DeltaCourse.last(cape,upstream);
        check(DeltaCourse.nearFerry(first.x(),first.z(),6)==(cape!=upstream)&&
                DeltaCourse.nearCape(first.x(),first.z(),6)==(cape&&upstream)&&
                DeltaCourse.nearBank(first.x(),first.z(),6)==(cape||upstream),"starting bank");
        check(DeltaCourse.at(cape,upstream,n).equals(DeltaCourse.at(cape,!upstream,0)),"turnaround");
        var prev=first;
        double distance=0,turn=0,coast=Double.MAX_VALUE;
        int salt=-1;
        for(int i=0;i<=n;i++){
            var p=DeltaCourse.at(cape,upstream,i);
            double d=hypot(p.x()-prev.x(),p.z()-prev.z()),angle=IEEEremainder(p.yaw()-prev.yaw(),360);
            distance+=d;turn=max(turn,abs(angle));
            check(d<=LakeCourse.CRUISE_SPEED+1e-7&&abs(angle)<1&&abs(p.speed()-prev.speed())<.005,"speed or turn");
            if(i==0||i==n)check(p.openSide()==(DeltaCourse.nearFerry(p.x(),p.z(),6)?1:-1)&&p.speed()==0,"rail");
            else check(p.openSide()==0&&d>0,"motion");
            if(cape){
                coast=min(coast,Relief.coast((int)p.x(),(int)p.z()));
                if(coast<0&&salt<0)salt=i;
            }
            sweep(new LakeCourse.Pose((p.x()+prev.x())*.5,(p.z()+prev.z())*.5,
                    (float)(prev.yaw()+angle*.5),p.speed(),0));
            sweep(p);prev=p;
        }
        int index=cape?DeltaCourse.sea(upstream):DeltaCourse.bridge(upstream);
        var mark=DeltaCourse.at(cape,upstream,index);
        check(n==(cape?(upstream?14685:16478):(upstream?6697:6383))&&
                index==(cape?(upstream?312:14236):(upstream?1061:5615))&&
                abs(distance-(cape?(upstream?5470.81:6143.05):(upstream?2475.36:2318.00)))<.05,"v1 timetable");
        if(cape){
            check(salt==(upstream?144:14080)&&coast<(upstream?-5:-300),"open sea");
            check(upstream?hypot(mark.x()-5652.5,mark.z()-15540.5)<16:
                    hypot(mark.x()-5756.5,mark.z()-15633.5)<60,"sea mark");
        }else check(abs(mark.z()-10366.5)<.25&&Atlas.at((int)mark.x(),(int)mark.z()).span(),"bridge");
        System.out.printf(Locale.ROOT,"DELTA_ROUTE cape=%s upstream=%s ticks=%d metres=%.2f turn=%.3f mark=%d at=%.2f,%.2f salt=%d coast=%.2f%n",
                cape,upstream,n,distance,turn,index,mark.x(),mark.z(),salt,cape?coast:0);
    }
    private static int top(int x,int z){return deck(x,z)?2*Y:tread(x,z);}
    private static void dry(int x,int z){
        var c=Atlas.at(x,z);
        check(!c.road()&&!c.span()&&!c.quay()&&!c.spur()&&!c.water()&&!c.reserved()&&
                !deck(x,z)&&tread(x,z)==0,"misplaced sign or lamp "+x+","+z);
    }
    private void deckOrTrail(boolean cape,int x,int z,int h){
        String key=x+","+z;
        if(deck(x,z)){
            int edge=cape?CAPE_X:FERRY_X,d=abs(z-(cape?CAPE_Z:FERRY_Z));
            String material=x==edge&&d==9?"spruce_log":x==edge||d==2?"oak_planks":"spruce_planks";
            check(saved.at(x,Y-1,z).equals(material),"deck "+key);
        }else if(!pierOnly){
            boolean mid=cape?z==CAPE_Z:x==centre(z);
            String floor=cape?(mid?"cut_sandstone":"smooth_sandstone"):(mid?"packed_mud":"coarse_dirt");
            check(saved.at(x,h/2-1,z).equals(floor),"trail "+key);
            if((h&1)!=0)check(saved.at(x,h/2,z).equals(cape?"smooth_sandstone_slab/bottom":"mud_brick_slab/bottom"),
                    "slab "+key);
            for(int j=0;j<3;j++)check(read(x,(h+1)/2+j,z)==Tile.AIR,"trail overhead "+key);
        }
    }
    // SouthLandingCheck already decodes each palette. Only read the block
    // entities here to check the new charter stamp and actual notice lines.
    private void sign(int x,int y,int z,String direction,String... keys){
        String where=x+","+y+","+z;
        check(saved.at(x,y,z).equals("spruce_wall_sign/"+direction),"board facing "+where);
        int cx=x>>4,cz=z>>4;
        Path path=saved.folder.resolve("r."+(cx>>5)+"."+(cz>>5)+".mca");
        try(var file=new RandomAccessFile(path.toFile(),"r")){
            file.seek(4L*((cx&31)+32*(cz&31)));
            int loc=file.readInt();
            check(loc!=0,"missing sign chunk "+where);
            file.seek((loc>>>8)*4096L);
            int len=file.readInt();
            check(len>1&&len+4<=(loc&255)*4096&&file.readUnsignedByte()==2,"bad sign chunk "+where);
            byte[] bytes=new byte[len-1];file.readFully(bytes);
            try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))){
                var root=NbtIo.read(in);
                var entities=root.getList("block_entities",Tag.TAG_COMPOUND);
                for(int i=0;i<entities.size();i++){
                    var block=entities.getCompound(i);
                    if(block.getInt("x")!=x||block.getInt("y")!=y||block.getInt("z")!=z)continue;
                    check(block.getBoolean("is_waxed")&&block.getCompound("ForgeData").getLong("crownatlas:delta_landing_v1")
                            ==BlockPos.asLong(x,y,z),"unsealed "+where);
                    var lines=block.getCompound("front_text").getList("messages",Tag.TAG_STRING);
                    for(int k=0;k<keys.length;k++)check(lines.getString(k+1).contains("journey.crownatlas.delta_landing."+keys[k]),
                            "notice "+where+" line "+(k+1));
                    notices++;return;
                }
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}
        throw new AssertionError("missing sign "+where);
    }
    private void notices(boolean cape){
        boolean verify=saved!=null&&atCape==cape;
        if(cape){
            for(int x=5539;x<=5541;x++)dry(x,CAPE_Z+3);
            if(!verify)return;
            sign(CAPE_ROOT+1,Y+1,CAPE_Z+2,"west","cape","ferry");
            if(!pierOnly){
                sign(5541,70,CAPE_Z+3,"east","lookout");
                sign(5539,70,CAPE_Z+3,"west","cape");
            }
            check(saved.at(CAPE_X-4,Y+3,CAPE_Z-7).equals("lime_wool"),"cape chart marker");
            return;
        }
        for(int z:new int[]{10422,10445,10487,10508,10547,10567})dry(centre(z)-3,z);
        for(int z:new int[]{10403,10466,10529,10586}){
            int x=centre(z)+3,y=tread(centre(z),z)/2+1;
            for(int j=-1;j<=1;j++)dry(x,z+j);
            if(verify&&!pierOnly){
                sign(x,y,z-1,"north","slope","ferry");
                sign(x,y,z+1,"south","road");
            }
        }
        if(!verify)return;
        sign(FERRY_ROOT-1,Y+1,FERRY_Z+2,"east","ferry","spindle","sea");
        check(saved.at(FERRY_X+4,Y+3,FERRY_Z-7).equals("orange_wool"),"ferry chart marker");
    }
    private static Tile built(int edge,int mid,int x,int y,int z){
        boolean ladder=abs(z-mid)==9;
        if(x==(edge==CAPE_X?CAPE_X+1:FERRY_X-1)){
            if(y<=63)return Tile.WATER;
            return ladder&&y<=65?Tile.RUNG:Tile.AIR;
        }
        if(y>=66)return Tile.AIR;
        if(x==edge&&ladder)return Tile.POST;
        return deck(x,z)&&y==65?Tile.DECK:Tile.OTHER;
    }
    private void boarding(boolean cape,int edge,int mid){
        record Cell(int x,int y,int z){}
        var points=new HashSet<Cell>();
        check(inspect(cape,(x,y,z)->{
            points.add(new Cell(x,y,z));return built(edge,mid,x,y,z);
        }),"intact pier");
        for(var v:points)check(!inspect(cape,(x,y,z)->x==v.x&&y==v.y&&z==v.z?
                Tile.OTHER:built(edge,mid,x,y,z)),"missing cell admitted "+v);
        check(!inspect(cape,(x,y,z)->y<64?Tile.WATER:Tile.AIR),"old bank admitted");
        int dir=cape?-1:1;
        for(int z:new int[]{mid-9,mid+9})for(int y=64;y<=65;y++)
            check(points.contains(new Cell(edge-dir,y,z)),"missing ladder check");
        for(int x=edge;x!=(cape?CAPE_ROOT:FERRY_ROOT)+dir;x+=dir)for(int z=mid-1;z<=mid+1;z++)
            for(int y=65;y<=69;y++)check(points.contains(new Cell(x,y,z)),"unchecked walkway");
        if(saved!=null&&atCape==cape)check(inspect(cape,this::read),"built pier not serviceable");
        required+=points.size();
    }
    private void walk(boolean cape){
        int x0=cape?LOOKOUT:FERRY_X,x1=cape?CAPE_X:FORK_X+1;
        int edge=cape?CAPE_X:FERRY_X,mid=cape?CAPE_Z:FERRY_Z;
        for(int z=cape?mid-11:FORK_Z;z<=mid+11;z++)for(int x=x0;x<=x1;x++){
            int h=top(x,z);
            if(h==0)continue;
            String key=x+","+z;
            var c=Atlas.at(x,z);
            check(!c.road()&&!c.span()&&!c.spur()&&!c.quay()&&!c.reserved()&&leaveOpen(x,z),"occupied "+key);
            check(patrolled(x,h/2,z)&&!patrolled(x,h/2-8,z),"watch "+key);
            var river=Outflow.channels[1];
            check(river.distance(x,z)>river.lightOffset(z),"fairway "+key);
            int a=top(x+1,z),b=top(x,z+1);
            check((a==0||abs(a-h)<=1)&&(b==0||abs(b-h)<=1),"step "+key+" height="+h+" east="+a+" south="+b);
            if(deck(x,z))check(c.bed()<=Y-1&&tread(x,z)==0,"pier "+key);
            else check(!c.water()&&abs(2*c.y()+2-h)<=2,"excessive cut "+key+" bed="+c.y()+" height="+h);
            if(saved!=null&&atCape==cape)deckOrTrail(cape,x,z,h);
            cells++;
        }
        for(int z=mid-13;z<=mid+13;z++){
            int x=edge+(cape?1:-1);
            var river=Outflow.channels[1];
            check(63-Atlas.at(x,z).bed()>=5&&river.distance(x,z)>river.lightOffset(z),"shallow or exposed rung");
        }
        boarding(cape,edge,mid);
        notices(cape);
        if(cape){
            for(int x=LOOKOUT;x<CAPE_ROOT;x++)for(int z=CAPE_Z-1;z<=CAPE_Z+1;z++)
                check(tread(x,z)>0,"narrow headland path");
            check(tread(LOOKOUT,CAPE_Z)==144,"view height");
            return;
        }
        for(int z=FORK_Z;z<=FERRY_Z;z++){
            check(abs(centre(z)-centre(z-1))<=1,"gap in approach");
            for(int x=centre(z)-1;x<=centre(z)+1;x++)check(tread(x,z)>0,"narrow approach");
        }
        check(centre(FERRY_Z)==FERRY_ROOT+2,"missing turn onto pier");
        var road=RegionalRoads.at(108,Routes.E);
        check(road.to()==116&&road.type()==Routes.KING,"wrong road "+road.type());
        for(int x=FORK_X-1;x<=FORK_X+1;x++){
            var c=Atlas.at(x,FORK_Z-1);
            check(c.road()&&!c.span()&&c.route()==Routes.KING&&
                    abs(2*c.y()+2+(c.step()?1:0)-tread(x,FORK_Z))<=1,"road seam "+x+" "+c);
        }
    }
    public static void main(String... args){
        check(patrolled(FERRY_ROOT+30,Y+3,FERRY_Z-3)&&patrolled(FORK_X,75,FORK_Z-40)
                &&patrolled(LOOKOUT-36,72,CAPE_Z)&&!patrolled(FORK_X+57,75,FORK_Z)
                &&!patrolled(FORK_X,68,FORK_Z)&&!patrolled(CAPE_X+8,Y,CAPE_Z),
                "night watch approaches, caves and open channel");
        var c=new DeltaCourseCheck(args);
        check(DeltaCourse.at(false,false,0).equals(SpindleCourse.at(true,0))&&
                DeltaCourse.at(false,false,0).equals(SpindleCourse.at(false,SpindleCourse.last(false))),"Spindle transfer");
        check(DeltaCourse.at(true,false,0).equals(DeltaCourse.at(false,true,0)),"ferry transfer");
        c.sail(false,false);c.sail(false,true);c.sail(true,false);c.sail(true,true);
        c.walk(false);c.walk(true);
        check(c.air>=23&&c.air<999&&c.depth>=2&&c.cells==1271,"draught or trail");
        System.out.printf("DELTA_OK path+deck=%d poses=%d columns=%d depth=%d air=%d required=%d survey=%s replay=%s notices=%d shipBlocks=%d%n",
                c.cells,c.poses,c.columns,c.depth,c.air,c.required,c.saved==null?"chart":args[0],
                c.saved==null?"none":c.pierOnly?"pier":c.full.isEmpty()?"shore":c.full,c.notices,c.blocks);
    }
}
