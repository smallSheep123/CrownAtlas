package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.BlockSnapshot;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** The west fen is an existing shallow waterway. The two rafts, fishing
 * shelter and high plank walk are built above the water, never dredged.
 * All gameplay fixtures fit in their respective generation chunks. */
final class CreekLanding {
    private CreekLanding(){}
    private static final String KEY="crownatlas:fen_ferry_v1",TEXT="journey.crownatlas.creek.";
    static final BlockPos BARREL_AT=new BlockPos(612,65,292);
    private static final BlockPos ENTRY=new BlockPos(551,70,58),CACHE=BARREL_AT.above(),JUNCTION=new BlockPos(701,70,352);
    private static final int[] RISE={610,130,627,131,628,132,675,133,676,134,683,135,685,136,692,137,694,138};
    private static final int[] LINK={610,297,618,307,635,331,648,338,665,340,687,350,705,350};
    private static final int[] LANE={72,558,85,561,175,561,235,564,270,586,280,605,283,610};
    private static final int[] FLOATS={556,94,566,122,556,152,566,181,557,211,570,233,569,251,587,262,592,279,599,271};
    static int line(int[] knots,int n){
        if(n<=knots[0])return knots[1];
        for(int i=2;i<knots.length;i+=2)if(n<=knots[i])
            return knots[i-1]+(int)round((knots[i+1]-knots[i-1])*(n-knots[i-2])/(double)(knots[i]-knots[i-2]));
        return knots[knots.length-1];
    }
    static int track(int x){return line(LINK,x);}
    static int tread(int x,int z){
        if(x<610||x>704||z<298||abs(z-track(x))>(x<635?2:1))return 0;
        int i=0;
        while(i+2<RISE.length&&x>=RISE[i+2])i+=2;
        return RISE[i+1];
    }
    static boolean waterway(int x,int z){
        if(FenWatch.waterway(x,z))return true;
        if(x<553||x>634||z<68||z>301)return false;
        // Leave the 5 m rowing strip and the casting pool free of lily pads.
        if(x>=606&&z>=279&&z<=300)return true;
        return z<287&&x>=line(LANE,z-2)-4&&x<=line(LANE,z+2)+4;
    }
    static boolean leaveOpen(int x,int z){
        if(FenWatch.leaveOpen(x,z))return true;
        return x>=603&&x<=712&&z>=280&&z<=358&&
                (x<=625&&z<=304||abs(z-track(x))<=10);
    }
    static boolean buoy(int x,int z){
        for(int i=0;i<FLOATS.length;i+=2)if(FLOATS[i]==x&&FLOATS[i+1]==z)return true;
        return false;
    }
    static boolean patrolled(int x,int y,int z){
        if(x>=492&&x<=550&&z>=335&&z<=383&&y>=60&&y<=79)return true;
        if(y<60||y>77||x<518||x>729||z<35||z>375)return false;
        return x<=582&&z<=99||x>=584&&z>=260&&
                (x<=638&&z<=320||abs(z-track(x))<=24);
    }
    private static BlockPos board(HarbourSlip d){return d.post().offset(-d.vx(),1,-d.vz());}
    private static boolean stamp(LevelChunk c,BlockPos sign){
        return c!=null&&c.getBlockState(sign).is(SPRUCE_WALL_SIGN)&&
                c.getBlockEntity(sign,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity s&&
                s.isWaxed()&&s.saveWithoutMetadata().getCompound("ForgeData").getLong(KEY)==sign.asLong();
    }
    static boolean sealed(ServerLevel l,HarbourSlip d){
        var s=board(d);
        var c=l.getChunkSource().getChunkNow(s.getX()>>4,s.getZ()>>4);
        if(!stamp(c,s))return false;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=0;j++)
            if(!d.board(l,d.x()+i*d.ux()+j*d.vx(),d.z()+i*d.uz()+j*d.vz()))return false;
        return true;
    }
    private static BlockState original(LevelChunk c,BlockPos a,List<BlockSnapshot> before){
        for(var e:before)if(e.getPos().equals(a))return e.getReplacedBlock();
        return c.getBlockState(a);
    }
    static boolean protects(ServerLevel l,BlockPos a,List<BlockSnapshot> before){
        int x=a.getX(),y=a.getY(),z=a.getZ();
        boolean watch=x>=512&&x<=527&&z>=355&&z<=365&&y>=62&&y<=79;
        if(!watch&&(x<551||x>704||z<58||z>353||y<62||y>74))return false;
        // The guide signs stand off the walking line. Protect their own
        // supports as well, only in chunks stamped during generation.
        if(a.equals(ENTRY)||x==551&&z==59&&y>=68&&y<=72)
            return stamp(l.getChunkSource().getChunkNow(x>>4,z>>4),ENTRY);
        if(a.equals(JUNCTION)||x==700&&z==352&&y>=64&&y<=71)
            return stamp(l.getChunkSource().getChunkNow(x>>4,z>>4),JUNCTION);
        var d=watch?HarbourSlip.WATCH:x<590?HarbourSlip.FEN:HarbourSlip.HUT;
        if(watch&&x>=517&&y>=64&&(x>=523||z>=358&&z<=362))
            return stamp(l.getChunkSource().getChunkNow(x>>4,z>>4),FenWatch.CASK.above());
        int u=(x-d.x())*d.ux()+(z-d.z())*d.uz(),v=(x-d.x())*d.vx()+(z-d.z())*d.vz();
        if(abs(u)<=2&&v>=(d==HarbourSlip.FEN?-4:-3)&&v<=3){
            var q=board(d);var c=l.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
            if(!stamp(c,q))return false;
            if(d==HarbourSlip.FEN&&v< -1)return z>=72&&y>=64&&y<=66;
            if(v<=0)return y>=64&&(y<=66||u==-2&&v==0&&y<=70);
            if(abs(u)>1||y>66)return false;
            var state=original(c,a,before);
            return y<64?state.is(WATER):state.isAir();
        }
        if(x>=608&&x<=619&&z>=288&&z<=297&&y>=64)
            return stamp(l.getChunkSource().getChunkNow(608>>4,288>>4),CACHE);
        int h=tread(x,z);
        if(h==0||y<h/2-1||y>h/2+2)return false;
        var seal=x<655?CACHE:JUNCTION;
        if(!stamp(l.getChunkSource().getChunkNow(seal.getX()>>4,seal.getZ()>>4),seal))return false;
        var c=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(c==null)return false;
        var base=original(c,a.atY(h/2-1),before);
        if(!base.is(SPRUCE_PLANKS)&&!base.is(DARK_OAK_PLANKS))return false;
        var state=original(c,a,before);
        return y==h/2-1||state.isAir()||y==h/2&&(h&1)==1&&state.is(SPRUCE_SLAB);
    }
    static void paint(Painter p){
        FenWatch.paint(p);
        if(p.x0==512&&p.z0==352){
            Works.dock(p,HarbourSlip.WATCH,2);
            if(p.stockBarrel(FenWatch.CASK,Direction.NORTH,new ItemStack(Items.SPYGLASS)))
                Works.sign(p,FenWatch.CASK.above(),Direction.NORTH,"glass","桶内有望远镜","watch","北出石闸");
        }
        if(!p.intersects(550,57,704,353))return;
        if(p.intersects(550,57,559,74))Works.flag(p);
        if(p.intersects(608,284,619,297))Works.shelter(p);
        if(p.intersects(610,298,704,353))Works.link(p);
        for(int i=0;i<FLOATS.length;i+=2){
            int x=FLOATS[i],z=FLOATS[i+1];
            if(p.intersects(x,z,x,z))Works.lamp(p,x,z);
        }
    }
    private static final class Works {
        private static void sign(Painter p,BlockPos a,Direction face,String key,String fallback,String key2,String fallback2){
            var data=RoadBoard.panel(Component.translatableWithFallback(TEXT+key,fallback),
                    Component.translatableWithFallback(TEXT+key2,fallback2),Component.empty());
            var mark=data.getCompound("ForgeData");
            mark.putLong(KEY,a.asLong());data.put("ForgeData",mark);
            p.roadSign(a.getX(),a.getY(),a.getZ(),SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,face),data);
        }
        static void lamp(Painter p,int x,int z){
            p.set(x,64,z,STRIPPED_DARK_OAK_LOG);
            p.set(x,65,z,WAXED_WEATHERED_CUT_COPPER);
            p.set(x,66,z,LANTERN);
        }
        private static void dock(Painter p,HarbourSlip d,int rows){
            var post=d.post();
            for(int i=-2;i<=2;i++)for(int j=0;j<rows;j++){
                int x=d.x()+i*d.ux()-j*d.vx(),z=d.z()+i*d.uz()-j*d.vz();
                p.set(x,64,z,i==-2&&j==0?SPRUCE_PLANKS:j==0?DARK_OAK_SLAB:SPRUCE_SLAB);
            }
            int x=post.getX(),z=post.getZ();
            p.box(x,65,z,x,67,z,STRIPPED_SPRUCE_LOG);
            p.set(x,68,z,DARK_OAK_FENCE);p.set(x,69,z,WAXED_CUT_COPPER);p.set(x,70,z,LANTERN);
            if(d==HarbourSlip.WATCH){
                sign(p,board(d),Direction.EAST,"watch","北出石闸","loan","空手点木桩");
                return;
            }
            boolean out=d==HarbourSlip.FEN;
            sign(p,board(d),out?Direction.WEST:Direction.SOUTH,out?"out":"home",out?"南去渔棚":"北返红旗棚","loan","空手点木桩");
        }
        static void flag(Painter p){
            // Join the original lower platform beside, not through, the net rack.
            p.box(552,64,73,554,64,74,DARK_OAK_PLANKS);
            dock(p,HarbourSlip.FEN,2);
            p.set(551,68,59,SPRUCE_PLANKS);
            p.box(551,69,59,551,71,59,STRIPPED_SPRUCE_LOG);
            p.set(551,72,59,LANTERN);
            sign(p,ENTRY,Direction.NORTH,"out","南去渔棚","steps","下阶借小艇");
        }
        static void shelter(Painter p){
            dock(p,HarbourSlip.HUT,4);
            if(p.x0!=608||p.z0!=288)return;
            for(int x=608;x<=617;x++)for(int z=288;z<=297;z++)
                p.set(x,64,z,x==608||x==617||z==297?DARK_OAK_PLANKS:SPRUCE_PLANKS);
            p.box(618,64,290,619,64,293,SPRUCE_PLANKS);
            for(int x:new int[]{608,614})for(int z:new int[]{289,295}){
                p.box(x,65,z,x,68,z,STRIPPED_SPRUCE_LOG);
                p.set(x,68,z,WAXED_WEATHERED_CUT_COPPER);
            }
            for(int z:new int[]{289,295})
                p.box(609,68,z,613,68,z,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
            for(int x=608;x<=614;x++){
                int y=69+3-abs(x-611);
                var tile=x==611?STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z):
                        SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,x<611?Direction.EAST:Direction.WEST);
                p.box(x,y,288,x,y,296,tile);
            }
            p.box(611,73,289,611,74,289,DARK_OAK_FENCE);
            p.set(612,74,289,CYAN_WOOL);p.set(613,74,289,WHITE_WOOL);p.set(612,73,289,CYAN_WOOL);
            p.set(610,67,289,LANTERN.defaultBlockState().setValue(HANGING,true));
            p.set(617,65,289,WAXED_WEATHERED_CUT_COPPER);p.set(617,66,289,LANTERN);
            p.box(608,65,290,608,65,294,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.WEST));
            p.box(613,65,292,613,67,292,STRIPPED_SPRUCE_LOG);
            if(p.stockBarrel(BARREL_AT,Direction.WEST,new ItemStack(Items.FISHING_ROD),new ItemStack(Items.COOKED_COD)))
                sign(p,CACHE,Direction.WEST,"cache","桶里有竿和鱼","road","往苇湾柳岸栈道");
        }
        static void link(Painter p){
            for(int x=p.x0;x<p.x0+16;x++){
                int mid=track(x);
                for(int z=mid-2;z<=mid+2;z++){
                    int h=tread(x,z);
                    if(h==0||!p.intersects(x,z,x,z)||p.cell(x,z).road())continue;
                    int y=h/2,bottom=max(64,p.cell(x,z).bed()+1);
                    if(bottom<y-1){
                        if(x%6==0&&z!=mid)p.box(x,bottom,z,x,y-2,z,SPRUCE_LOG);
                        else p.set(x,y-2,z,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
                    }
                    p.set(x,y-1,z,z==mid||x%6==0?SPRUCE_PLANKS:DARK_OAK_PLANKS);
                    p.box(x,y,z,x,y+3,z,AIR);
                    if((h&1)!=0)p.set(x,y,z,SPRUCE_SLAB);
                }
            }
            for(int x:new int[]{620,636,657,677,700}){
                int z=track(x)+(x==620?3:2),y=tread(x,track(x))/2;
                p.box(x,64,z,x,y+1,z,STRIPPED_SPRUCE_LOG);
                p.set(x,y+2,z,LANTERN);
            }
            sign(p,JUNCTION,Direction.EAST,"fork","渔棚与渡口方向","return","船可借回去");
        }
    }
}
