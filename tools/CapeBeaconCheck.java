package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.CapeBeacon.*;
import static java.lang.Math.*;

/** Run with an optional fresh QA world's region directory. Never creates
 * missing chunks or falls back to the plan when checking a recorded walk. */
public final class CapeBeaconCheck {
    private static final int WEST=116;
    private static int checks;
    private static void check(boolean valid,String label){
        if(!valid)throw new AssertionError(label);
        checks++;
    }
    private static void accounts()throws IOException{
        var owner=new UUID(201,1);var other=new UUID(201,2);
        var town=RoadCharts.town(WEST);
        check(PacketChart.Stop.WEST.town==WEST&&town.x()==6308&&town.z()==10579,"west sheet");
        for(int mask=0;mask<8;mask++){
            var b=new VoyageBook();
            if((mask&1)!=0)check(b.buyChart(owner,WEST,6),"old paid copy");
            if((mask&2)!=0)check(b.copyIsleCharts(owner)==2,"old island sheets");
            if((mask&4)!=0)b.credit(owner,-b.coins(owner));
            var old=b.save(new CompoundTag());
            b=VoyageBook.read(old.copy());
            int sheets=b.charts(owner).ids().length,added=(mask&1)==0?1:0;
            long coins=b.coins(owner);
            check(!b.locked()&&!b.isDirty()&&b.copyCapeChart(null)<0&&!b.isDirty(),"invalid principal");
            check(b.copyCapeChart(owner)==added&&b.isDirty()==(added>0),"copy count");
            check(b.charts(owner).bought(WEST)&&b.charts(owner).lists(WEST)&&b.charts(owner).allows(town.x(),town.z())&&
                    b.charts(owner).routes().stream().anyMatch(r->r.from()==WEST),"no roads");
            check(b.charts(owner).ids().length==sheets+added&&b.charts(owner).bought(161)==((mask&2)!=0)&&
                    !b.charts(other).any()&&b.account(owner)&&b.coins(owner)==coins,"chart isolation");
            var nbt=b.save(new CompoundTag());
            if(added==0)check(nbt.equals(old),"already paid");
            var bytes=new ByteArrayOutputStream();
            NbtIo.writeCompressed(nbt,bytes);
            var after=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
            check(!after.locked()&&after.copyCapeChart(owner)==0&&!after.buyChart(owner,WEST,coins)&&
                    after.coins(owner)==coins&&!after.isDirty()&&after.save(new CompoundTag()).equals(nbt),"disk replay");
            check(after.copyCapeChart(other)==1&&after.coins(other)==6&&after.charts(other).ids().length==1,"second visitor");
            nbt.putInt("version",1001);
            var locked=VoyageBook.read(nbt.copy());
            check(locked.locked()&&locked.copyCapeChart(owner)<0&&locked.save(new CompoundTag()).equals(nbt),"unknown ledger");
        }
    }
    private static void floor(SouthLandingCheck.Saved saved,int u,int v,int h){
        int x=X+u,z=Z+v,y=(h-1)/2;
        check(DeltaLanding.patrolled(x,y+1,z)&&DeltaLanding.leaveOpen(x,z),"night coverage");
        if(saved==null)return;
        String kind=saved.at(x,y,z);
        check(kind.equals(h==2*Y&&v==5?"stripped_dark_oak_log":h<=156?(h%2==0?"cut_sandstone":"smooth_sandstone_slab/bottom"):
                (h%2==0?"spruce_planks":"spruce_slab/bottom")),"tread "+x+" "+y+" "+z+" "+kind);
        for(int i=1;i<=2;i++)check(saved.at(x,y+i,z).equals("air"),"headroom "+x+" "+y+" "+z);
    }
    private static void route(SouthLandingCheck.Saved saved){
        check(X%16==0&&Z%16==0&&DeltaLanding.tread(X+2,Z+9)==144&&DeltaLanding.tread(X+3,Z+9)==144,
                "no seam from the original trail");
        for(int u=0;u<=15;u++)for(int v=0;v<=8;v++){
            var c=Atlas.at(X+u,Z+v);
            check(!c.road()&&!c.span()&&!c.water()&&!c.reserved()&&!c.spur()&&
                    !DeltaLanding.deck(X+u,Z+v)&&DeltaLanding.tread(X+u,Z+v)==0,"occupied");
            int h=step(u,v);
            if(h>0){
                floor(saved,u,v,h);
                check(!gallery(u,v)||Y-h*.5>=3.5,"crossing too low");
            }
        }
        for(int lane=0;lane<2;lane++){
            int[][] turn={{2+lane,8},{2+lane,1+lane},{13-lane,1+lane},{13-lane,7-lane},{3,7-lane}};
            int u=turn[0][0],v=8,h=144,rises=0;
            for(int i=1;i<turn.length;i++){
                int a=turn[i][0],b=turn[i][1];
                while(u!=a||v!=b){
                    u+=Integer.compare(a,u);v+=Integer.compare(b,v);
                    int n=i==4&&u==3&&gallery(u,v)?2*Y:step(u,v);
                    check(n==h||n==h+1,"uneven stair "+u+","+v);
                    rises+=n-h;h=n;
                }
            }
            check(rises==24&&h==2*Y,"lost flight");
            for(v=7;v>=3;v--)floor(saved,2+lane,v,2*Y);
            for(u=2;u<=14;u++)floor(saved,u,3+lane,2*Y);
        }
        check(target(DESK)&&target(NOTICE)&&!target(ENTRY)&&!target(DESK.below()),"wrong desk");
        check(inside(NOTICE.getX(),NOTICE.getY(),NOTICE.getZ())&&!inside(X,84,Z+9),"ward");
        int end=DeltaLanding.CAPE_X;
        check((end+6>>4)-(X+14>>4)==5&&hypot(end+5.875-X-14.5,DeltaLanding.CAPE_Z-Z-4)<77,"distant quay");
        if(saved!=null)check(saved.at(X+15,Y,Z+4).equals("dark_oak_fence"),"open gallery edge");
        for(int x=X+15;x<end;x++){
            double t=(x-X-14.)/(end-X-14);
            int y=(int)Math.floor(Y+1.62+(66-Y-1.62)*t),z=(int)Math.floor(Z+4.5+t*6);
            check(Atlas.at(x,z).y()<y&&DeltaLanding.leaveOpen(x,z),"blocked vista "+x);
            if(saved!=null)check(saved.at(x,y,z).equals("air"),"obscured pier "+x+","+y+","+z);
        }
        check(Atlas.at(5594,15495).water(),"expected open water");
        for(int x=X+15;x<=5594;x++){
            double t=(x-X-14.)/76.;
            int y=(int)Math.floor(Y+1.62+(64.1-Y-1.62)*t),z=(int)Math.floor(Z+4.5-t*13);
            check(Atlas.at(x,z).y()<y,"blocked water "+x);
            if(saved!=null)check(saved.at(x,y,z).equals("air"),"obscured water "+x+","+y+","+z);
        }
        if(saved!=null)check(saved.at(X+9,Y,Z+2).equals("cartography_table")&&
                saved.at(X+4,73,Z+8).equals("spruce_wall_sign/south")&&saved.at(X+9,Y+1,Z+2).equals("spruce_wall_sign/south")&&
                saved.at(X+7,91,Z+3).equals("shroomlight"),"survey post or beacon");
    }
    public static void main(String... args)throws IOException{
        route(args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[0])));
        accounts();
        System.out.println("CAPE_BEACON_OK steps=24 lanes=2 gallery=84 shore=5chunks ledgers=8 checks="+checks+
                " survey="+(args.length==0?"plan":"saved"));
    }
}
