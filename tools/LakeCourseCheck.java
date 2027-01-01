package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.LakeCourse.*;
import static cn.crownatlas.PassageClearance.Status.*;
import static java.lang.Math.*;

/** Survey the single launch, not a new ocean service. An optional read-only
 * 1.20.1 QA region directory adds a strict replay against every required block.
 * In that mode a missing chunk fails rather than falling back to the chart. */
public final class LakeCourseCheck implements PassageClearance.Survey {
    private static final HarbourPlan H=HarbourPlan.ALL[0];
    private static final int X=2336,Z=0,W=224,D=80;
    private final Saved real;
    private final byte[] flags=new byte[W*D];
    private PassageClearance.Footprint hull;
    private int columns,minimum=999;
    private LakeCourseCheck(Saved real){this.real=real;}
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static int index(int x,int z){
        if(x<X||x>=X+W||z<Z||z>=Z+D)throw new AssertionError("outside lake sample "+x+","+z);
        return (z-Z)*W+x-X;
    }

    // Keep only the 25 vertical layers read by the production footprint.
    private static final class Saved {
        private final String[] states=new String[25*W*D];
        Saved(Path folder)throws IOException{
            try(var file=new RandomAccessFile(folder.resolve("r.4.0.mca").toFile(),"r")){
                for(int x=X;x<X+W;x+=16)for(int z=Z;z<Z+D;z+=16)read(file,x>>4,z>>4);
            }
        }
        private void read(RandomAccessFile file,int cx,int cz)throws IOException{
            file.seek(4L*((cx&31)+32*(cz&31)));
            int loc=file.readInt();
            if(loc==0)return;
            file.seek((loc>>>8)*4096L);
            int size=file.readInt();
            check(size>1&&size<=(loc&255)*4096-4&&file.readUnsignedByte()==2,"unsupported region chunk");
            byte[] compressed=new byte[size-1];
            file.readFully(compressed);
            try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(compressed)))){
                var root=NbtIo.read(in);
                if(!root.getString("Status").endsWith("full"))return;
                check(root.getInt("xPos")==cx&&root.getInt("zPos")==cz,"wrong saved chunk");
                for(var tag:root.getList("sections",Tag.TAG_COMPOUND)){
                    var section=(net.minecraft.nbt.CompoundTag)tag;
                    int y0=section.getByte("Y")*16;
                    if(y0<48||y0>80)continue;
                    var blocks=section.getCompound("block_states");
                    var palette=blocks.getList("palette",Tag.TAG_COMPOUND);
                    if(palette.isEmpty())continue;
                    var names=new String[palette.size()];
                    for(int i=0;i<names.length;i++){
                        var state=palette.getCompound(i);
                        var props=state.getCompound("Properties");
                        String name=state.getString("Name");
                        if(name.equals("minecraft:water")&&!props.getString("level").equals("0"))name="flow";
                        if(name.equals("minecraft:ladder"))name+="/"+props.getString("facing");
                        names[i]=name;
                    }
                    int bits=max(4,32-Integer.numberOfLeadingZeros(names.length-1)),per=64/bits;
                    long[] data=blocks.getLongArray("data");
                    for(int y=max(62,y0);y<=min(86,y0+15);y++)for(int k=0;k<256;k++){
                        int slot=(y-y0)*256+k;
                        int id=names.length==1?0:(int)(data[slot/per]>>>((slot%per)*bits))&((1<<bits)-1);
                        int col=index(cx*16+(k&15),cz*16+(k>>4));
                        states[25*col+y-62]=names[id];
                    }
                }
            }
        }
        String block(int x,int y,int z){
            String result=states[25*index(x,z)+y-62];
            if(result==null)throw new AssertionError("missing QA column "+x+","+y+","+z);
            return result;
        }
        void require(int x,int y,int z,String material){
            var value=block(x,y,z);
            if(!value.equals("minecraft:"+material))throw new AssertionError(x+","+y+","+z+" "+value+" expected "+material);
        }
        private void walkway(int x,int z){
            String floor=block(x,PIER_Y-1,z);
            check(floor.equals("minecraft:spruce_planks")||floor.equals("minecraft:oak_planks")||
                    floor.equals("minecraft:stripped_spruce_log"),"cargo walk "+x+","+z+" "+floor);
            for(int y=PIER_Y;y<PIER_Y+2;y++)require(x,y,z,"air");
        }
        void pier(){
            // Check the walking route after climbing back from the skiff
            // slip. Neither the crane nor freight should occupy the aisle.
            for(int z=53;z<65;z++)walkway(2339,z);
            for(int x=2339;x<=PIER_X;x++)walkway(x,65);
            for(int z=PIER_Z;z<65;z++)walkway(PIER_X,z);
            for(int x=PIER_X-1;x<=PIER_X+1;x++){
                for(int z=PIER_Z;z<=PIER_Z+1;z++){
                    var floor=block(x,65,z);
                    check(floor.equals("minecraft:spruce_planks")||floor.equals("minecraft:oak_planks"),"pier "+floor);
                }
                for(int z=PIER_Z-1;z<=PIER_Z+1;z++)for(int y=66;y<=69;y++)require(x,y,z,"air");
            }
            for(int x:new int[]{PIER_X+3,PIER_X+9}){
                for(int y=64;y<=65;y++){
                    require(x,y,PIER_Z-1,"ladder/north");require(x,y,PIER_Z,"spruce_log");
                }
                for(int z=PIER_Z-1;z<=PIER_Z;z++)for(int y=66;y<=69;y++)require(x,y,z,"air");
            }
            require(2349,66,55,"stripped_spruce_log");
            require(2349,64,53,"dark_oak_slab");
            for(int x=2350;x<=2352;x++)for(int z=52;z<=54;z++){
                require(x,63,z,"water");
                for(int y=64;y<=66;y++)require(x,y,z,"air");
            }
            for(int x=PIER_X+9;x<=PIER_X+13;x++){
                require(x,63,PIER_Z-1,"water");
                if(x>PIER_X+9)for(int y=64;y<=66;y++)require(x,y,PIER_Z-1,"air");
            }
            require(2469,66,15,"shroomlight");
            require(2469,66,61,"verdant_froglight");
        }
    }

    private static final byte CHECKED=1,BLOCK=2,HIGH=4,LADDER=8;
    private byte survey(int x,int z){
        int u=H.u(x,z),v=H.v(x,z);
        var cell=Atlas.at(x,z);
        byte mask=CHECKED;
        columns++;
        // The sea-port audit excludes all piers. Here the eastern axis is a
        // real inland harbour. Bound both arms and the static cargo vessels.
        if(cell.road()||cell.span()||cell.spur()||cell.quay()||cell.bed()>61||
                v<=184||v<=216&&(u<=-24||u>=22))mask|=BLOCK;
        if(abs(u+40)<=11&&abs(v-192)<=27||abs(u-39)<=11&&abs(v-184)<=23||
                abs(u+51)<=15&&abs(v-232)<=5||v<=184&&u<=-16)mask|=HIGH;
        if(abs(u)>=22){
            int side=u<0?-1:1;
            var arm=MoleSection.at(H,side,v);
            int edge=arm.edge(abs(u));
            if(edge<=0||arm.batter(abs(u),edge))mask|=BLOCK;
            if(abs(u-H.tip(side))<=10&&abs(v-H.end(side))<=10)mask|=BLOCK|HIGH;
        }
        if(u==-23&&(v==204||v==210))mask|=LADDER;
        for(var b:Atlas.tile(x,z).lights)
            if(max(abs(x-b.x()),abs(z-b.z()))<=(b.kind()<2?1:4))mask|=BLOCK|HIGH;
        if(real!=null)for(int y=62;y<=86;y++){
            String name=real.block(x,y,z);
            if(y<=63){
                if(!name.equals("minecraft:water"))mask|=BLOCK;
            }else if(!name.equals("minecraft:air")&&!name.equals("minecraft:cave_air")){
                if(name.equals("minecraft:ladder/north")&&y<=65)mask|=LADDER;
                else mask|=y>=71?BLOCK|HIGH:BLOCK;
            }
        }
        if((mask&BLOCK)==0)minimum=min(minimum,Relief.SEA-cell.bed());
        return mask;
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        int key=index(x,z);
        if(flags[key]==0)flags[key]=survey(x,z);
        int mask=flags[key];
        // The north-facing ladder occupies less than the south quarter of
        // the block. Keep that quarter clear even on the stern approach.
        if((mask&HIGH)!=0||keel&&((mask&BLOCK)!=0||(mask&LADDER)!=0&&
                hull.overlaps(x+.5,z+.875,.5,.125,false)))
            throw new AssertionError("hull or rig collision "+x+","+z+" keel="+keel+" flags="+mask);
        return CLEAR;
    }
    private void coexist(){
        check(PIER_X==H.x(-24,201)&&PIER_Z==H.z(-24,201)&&PIER_Y==DECK_Y-1,"wrong shared pier");
        var p=at(0);
        check(p.equals(at(LAST))&&p.openSide()==-1&&p.yaw()==-90&&p.speed()==0,"berth did not close");
        var floor=new DeckFloor();
        check(floor.slice(p.frame(),4)&&abs(floor.maxZ-PIER_Z+.374)<1e-6&&
                PIER_Z-floor.maxZ<.6&&floor.minX<PIER_X&&floor.maxX>PIER_X+1,"deck-to-pier gap");
        check(H.x(HarbourPlan.SLIP,HarbourPlan.LIP+2)==2351&&H.z(HarbourPlan.SLIP,HarbourPlan.LIP+2)==53,
                "small-boat launch changed");
        // A stationary launch must not steal the skiff's entry. Traffic
        // crossing the same lights later still needs a live occupancy check.
        var dock=new PassageClearance.Footprint(p.frame());
        // A player with a 0.6-wide foot box can reach the outer ladder
        // from the east. Test the deck's actual collision strips as well.
        double ladderX=PIER_X+9.5,ladderZ=PIER_Z-.5;
        check(!dock.overlaps(ladderX,ladderZ,.3,.3,false),"blocked water ladder");
        for(int i=-DeckFloor.RADIUS;i<=DeckFloor.RADIUS;i++)if(floor.slice(p.frame(),i))
            check(floor.maxX<=ladderX-.3||floor.maxZ<=ladderZ-.3||floor.minZ>=ladderZ+.3,"blocked ladder strip");
        for(int i=0;i<=100;i++){
            double t=i/100.;
            check(!dock.overlaps(2351.5+9*t,53.5-15*t,1.5,1.5,false)&&
                    !dock.overlaps(2360.5+68*t,38.5,1.5,1.5,false),"blocked rowing approach");
        }
        check(Inland.lights().stream().filter(b->b.x()==2469&&
                (b.z()==15&&b.kind()==0||b.z()==61&&b.kind()==1)).count()==2,"lamp pair changed");
        if(real!=null)real.pier();
    }
    private void inspect(){
        coexist();
        var last=at(0);
        var motion=new DeckMotion();
        motion.reset(last.x(),last.z(),last.yaw());
        double length=0,turn=0,step=0;
        int passes=0;
        for(int i=1;i<=LAST;i++){
            var p=at(i);
            double d=hypot(p.x()-last.x(),p.z()-last.z());
            double angle=p.yaw()-last.yaw();
            check(d<=.5&&abs(angle)<2&&abs(p.speed()-last.speed())<=.00401,"speed or yaw at "+i);
            check((i==LAST?p.openSide()==-1:p.openSide()==0)&&
                    (i==BACKING||i==LAST?p.speed()==0:i<BACKING?p.speed()>0:p.speed()<0),"boarding or reverse at "+i);
            double a=toRadians((p.yaw()+last.yaw())*.5);
            double along=-(p.x()-last.x())*sin(a)+(p.z()-last.z())*cos(a);
            check(abs(along-(p.speed()+last.speed())*.5)<.0001,"motion mismatch "+i);
            motion.accept(p.x(),p.z());
            check(motion.advance(p.yaw(),round(p.speed()*200)/200.),"deck disconnected "+i);
            if((p.x()>=2469.5)!=(last.x()>=2469.5)){
                check(abs(p.z()-38.5)<.001,"missed channel centre");
                passes++;
            }
            // The actual server full-hull collision scan plus half steps.
            for(int j=1;j<=2;j++){
                var f=ShipFrame.of(last.x()+(p.x()-last.x())*j*.5,last.z()+(p.z()-last.z())*j*.5,
                        (float)(last.yaw()+angle*j*.5));
                hull=new PassageClearance.Footprint(f);
                check(hull.scan(this)==CLEAR,"blocked at "+i);
            }
            length+=d;turn=max(turn,abs(angle));step=max(step,d);
            last=p;
        }
        check(passes==2&&abs(at(LIGHTS).x()-2469.5)<.2&&abs(at(TURN).x()-2540.5)<.2,"incomplete lake circuit");
        check(abs(motion.x()-last.x())<.01&&abs(motion.z()-last.z())<.01&&abs(motion.yaw()-last.yaw())<.01,"deck missed return");
        System.out.printf(Locale.ROOT,"LAKE_COURSE mode=%s ticks=%d lights=%d turn=%d backing=%d metres=%.2f maxStep=%.4f maxYaw=%.3f passes=%d columns=%d chartDepth=%d%n",
                real==null?"chart":"saved+chart",LAST,LIGHTS,TURN,BACKING,length,step,turn,passes,columns,minimum);
    }
    public static void main(String[] args)throws IOException{
        if(args.length>1)throw new IllegalArgumentException("Expected optional QA region directory");
        new LakeCourseCheck(args.length==0?null:new Saved(Path.of(args[0]))).inspect();
    }
}
