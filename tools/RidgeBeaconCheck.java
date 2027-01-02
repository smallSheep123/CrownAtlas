package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.RidgeBeacon.*;
import static java.lang.Math.*;

/** Optional read-only replay against a finished QA save.
 * old overlays the design on a surveyed, untouched mountain. built or spent
 * compare every generated block and the actual sealed inventory on disk. */
public final class RidgeBeaconCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private final Disk disk;
    private final boolean old;
    private int samples,parts,clear;
    private double steepest,least=99,verge=999;
    private RidgeBeaconCheck(Disk disk,boolean old){this.disk=disk;this.old=old;}

    private static String key(Part p){
        return switch(p){
            case CLEAR -> "air";
            case ROUGH -> "red_sandstone";
            case RED -> "cut_red_sandstone";
            case CARVED -> "chiseled_red_sandstone";
            case PALE -> "cut_sandstone";
            case STAIR -> "cut_red_sandstone_slab";
            case CRACK -> "cracked_stone_bricks";
            case SLAB -> "sandstone_slab";
            case SOOT -> "polished_blackstone_bricks";
            case UPRIGHT -> "stripped_dark_oak_log";
            case CROSS,JOIST -> "dark_oak_log";
            case LINK -> "chain";
            case LIGHT,DROPLIGHT -> "lantern";
            case EMBER -> "campfire";
            case BARREL_SEAT -> "barrel";
        };
    }

    private void site(){
        int boxes=0,fires=0;
        for(int x=X-1;x<=X+16;x++)for(int z=Z-1;z<=Z+16;z++){
            var cell=Atlas.at(x,z);
            for(int y=LOW-1;y<=HIGH+1;y++){
                var p=at(x,y,z);
                if(p==null)continue;
                var where=new BlockPos(x,y,z);
                check((x>>4)==(X>>4)&&(z>>4)==(Z>>4)&&!cell.road()&&!cell.spur()&&
                        !cell.span()&&!cell.water()&&!cell.quay()&&!LandCharter.protectedAt(where),
                        "road, water or settlement "+where);
                verge=min(verge,cell.dist());
                if(p==Part.CLEAR)clear++;else parts++;
                if(p==Part.BARREL_SEAT){boxes++;check(CASK.equals(where),"second cache");}
                if(p==Part.EMBER){fires++;check(at(x,y-1,z)==Part.SOOT,"unsupported fire");}
                if(p==Part.DROPLIGHT)check(at(x,y+1,z)==Part.LINK||at(x,y+1,z)==Part.JOIST,"loose lantern");
                if(disk!=null){
                    var actual=disk.get(x,y,z);
                    if(old){
                        check(actual.equals("air")||actual.startsWith("crownatlas:cliff_")||
                                actual.startsWith("crownatlas:pave_")||Set.of("stone","red_sandstone","terracotta",
                                "orange_terracotta","sandstone","granite","granite_slab").contains(actual),"old structure "+where+" "+actual);
                    }else{
                        check(actual.equals(key(p)),"missing "+p+" at "+where+", got "+actual);
                        var properties=disk.state(x,y,z).getCompound("Properties");
                        if(p==Part.STAIR||p==Part.SLAB)check("bottom".equals(properties.getString("type")),"high stair");
                        if(p==Part.EMBER)check("true".equals(properties.getString("lit")),"extinguished");
                    }
                }
            }
        }
        check(boxes==1&&BREAD==2&&fires==1&&verge>7,"site or supplies");
        var data=new CompoundTag();
        check(!marked(data),"ordinary barrel");
        data.putLong(SEAL,CASK.north().asLong());check(!marked(data),"foreign barrel");
        data.putDouble(SEAL,CASK.asLong());check(!marked(data),"wrong type");
        data.putLong(SEAL,CASK.asLong());check(marked(data),"real seal");
    }

    private double height(int x,int y,int z){
        var p=at(x,y,z);
        if(p==null){
            if(disk!=null)return disk.get(x,y,z).equals("air")?0:1;
            return Atlas.at(x,z).y()>=y?1:0;
        }
        return p==Part.CLEAR?0:p==Part.STAIR||p==Part.SLAB?.5:1;
    }
    private void ray(Vec3 eye,Vec3 end){
        int n=(int)ceil(eye.distanceTo(end)*16);
        var target=BlockPos.containing(end);
        for(int i=0;i<n;i++){
            var q=eye.lerp(end,i/(double)n);
            int x=(int)floor(q.x),y=(int)floor(q.y),z=(int)floor(q.z);
            if(!target.equals(new BlockPos(x,y,z))&&q.y-y<height(x,y,z)-.0001)
                throw new AssertionError("blocked sight "+eye+" -> "+end+" at "+q);
        }
    }
    // Test the same out-and-back walk with small approach errors on both
    // sides. A heightmap alone would return the deck over the stairs.
    private static final double[][] WALK={{12,15.5},{12,10},{4,10},{4,5},{9,5},{9,10.3},{6.7,10.3}};
    private void stairs(double dx,double dz){
        double prev=155.5;
        for(int k=0;k<2*WALK.length-2;k++){
            int a=k<WALK.length-1?k:2*WALK.length-2-k;
            var p=WALK[a];var q=WALK[a+(k<WALK.length-1?1:-1)];
            int steps=(int)ceil(hypot(p[0]-q[0],p[1]-q[1])*16);
            for(int i=0;i<=steps;i++){
                double x=X+p[0]+dx+(q[0]-p[0])*i/steps,z=Z+p[1]+(q[1]-p[1])*i/steps;
                if(k!=0&&k!=2*WALK.length-3)z+=dz;
                double feet=-99,head=999;
                for(int u=(int)floor(x-.31);u<ceil(x+.31);u++)for(int v=(int)floor(z-.31);v<ceil(z+.31);v++){
                    for(int y=(int)floor(prev)-2;y<=ceil(prev)+6;y++){
                        double h=height(u,y,v);
                        if(h==0)continue;
                        if(y+h>prev+.6)head=min(head,y);else feet=max(feet,y+h);
                    }
                }
                if(abs(feet-prev)>.51||head-feet<2)throw new AssertionError("stair "+x+","+z+" "+prev+"->"+feet+" head "+head);
                steepest=max(steepest,abs(feet-prev));least=min(least,head-feet);prev=feet;samples++;
            }
            if(k==WALK.length-2)check(prev==168,"missed top");
        }
        check(prev==155.5,"missed return at "+prev);
    }
    private void road(Path path){
        var d=new WestRouteCheck.Saved(path);
        var line=CoachMotion.route(123,134);
        for(double r:new double[]{.31,.72}){
            double last=0;
            for(int i=0;i<=640;i++){
                var p=line.at(123,1180+i*.125);
                double h=d.foot(p.x(),p.z(),r);
                if(i!=0)check(abs(last-h)<=.6,"riding line");
                last=h;
            }
        }
        for(double x:new double[]{10683.75,10684,10684.25}){
            double last=153;
            for(int i=0;i<=145;i++){
                double h=d.foot(x,8569.5-i*.0625,.31);
                check(abs(last-h)<=.6,"wild approach");last=h;
            }
            check(abs(last-155.5)<=.6,"first step");
        }
    }
    private void inspect(){
        site();
        for(double x:new double[]{-.21,0,.21})for(double z:new double[]{-.21,0,.21})stairs(x,z);
        ray(new Vec3(10690.78,155.09,8569.67),new Vec3(X+3.83,170.34,Z+11.83));
        ray(new Vec3(10743.92,166.34,8522.58),new Vec3(X+5.5,176.5,Z+7.5));
        ray(new Vec3(10664.23,150.3,8592.07),new Vec3(X+5.5,176.5,Z+7.5));
        ray(new Vec3(10678.7,169.62,8554.3),Vec3.atCenterOf(CASK));
        ray(new Vec3(10681,169.62,8554.3),new Vec3(10664,149.7,8592));
    }
    public static void main(String[]args){
        if(args.length!=0&&(args.length!=2||!Set.of("old","built","spent").contains(args[0])))
            throw new IllegalArgumentException("RidgeBeaconCheck [old|built|spent <QA region directory>]");
        String source=args.length==0?"plan":args[0];
        var disk=args.length==0?null:new Disk(Path.of(args[1]));
        var run=new RidgeBeaconCheck(disk,source.equals("old"));
        run.inspect();
        if(disk!=null){
            run.road(disk.dir);
            if(source.equals("old"))check(disk.cask==null,"unexpected container");
            else{
                var box=disk.cask;
                check(box!=null&&box.getString("id").equals("minecraft:barrel")&&marked(box.getCompound("ForgeData")),"unmarked container");
                var list=box.getList("Items",Tag.TAG_COMPOUND);
                if(source.equals("spent"))check(list.isEmpty(),"refilled");
                else check(list.size()==1&&list.getCompound(0).getString("id").equals("minecraft:bread")&&
                        list.getCompound(0).getByte("Count")==BREAD,"wrong provisions");
            }
        }
        System.out.println("RIDGE_BEACON_OK source="+source+" parts="+run.parts+" clear="+run.clear+
                " minRoad="+run.verge+" samples="+run.samples+" step="+run.steepest+" head="+run.least+" rays=5 bread="+BREAD);
    }

    private static final class Disk {
        final Path dir;
        final Map<Integer,CompoundTag[]> all=new HashMap<>();
        CompoundTag cask;
        Disk(Path dir){this.dir=dir;}
        static final int MIN=144,MAX=192;
        private CompoundTag[] load(int x,int z){
         var out=new CompoundTag[256*(MAX-MIN)];
         try(var f=new RandomAccessFile(dir.resolve("r."+(x>>5)+"."+(z>>5)+".mca").toFile(),"r")){
           f.seek(4L*((x&31)+32*(z&31)));
           int loc=f.readInt();
           if(loc==0)throw new IOException("missing chunk "+x+" "+z);
           f.seek((loc>>>8)*4096L);
           int len=f.readInt();
           if(len<2||len+4>(loc&255)*4096||f.readUnsignedByte()!=2)throw new IOException("corrupt chunk");
           byte[] buf=new byte[len-1];f.readFully(buf);
           try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(buf)))){
             var root=NbtIo.read(in);
             if(root.getInt("xPos")!=x||root.getInt("zPos")!=z||!root.getString("Status").endsWith("full"))
               throw new IOException("partial chunk");
             for(var item:root.getList("block_entities",Tag.TAG_COMPOUND)){
               var b=(CompoundTag)item;
               if(new BlockPos(b.getInt("x"),b.getInt("y"),b.getInt("z")).equals(CASK))cask=b;
             }
             for(var item:root.getList("sections",Tag.TAG_COMPOUND)){
               var sec=(CompoundTag)item;int y=sec.getByte("Y")*16;
               if(y<MIN||y>=MAX)continue;
               var b=sec.getCompound("block_states");var palette=b.getList("palette",Tag.TAG_COMPOUND);
               int n=palette.size();if(n==0)continue;
               int bits=max(4,32-Integer.numberOfLeadingZeros(n-1)),per=64/bits;
               var data=b.getLongArray("data");
               for(int k=0;k<4096;k++)out[(y-MIN)*256+k]=palette.getCompound(n==1?0:(int)(data[k/per]>>>((k%per)*bits))&((1<<bits)-1));
             }
           }
         }catch(IOException io){throw new UncheckedIOException(io);}
         return out;
        }
        CompoundTag state(int x,int y,int z){var a=all.computeIfAbsent((x>>4)*65536+(z>>4),key->load(x>>4,z>>4));return Objects.requireNonNull(a[(y-MIN)*256+(z&15)*16+(x&15)]);}
        String get(int x,int y,int z){return state(x,y,z).getString("Name").replace("minecraft:","");}
    }
}
