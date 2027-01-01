package cn.crownatlas;

import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.CapeKit.Answer.*;
import static cn.crownatlas.BayKit.*;
import static cn.crownatlas.EscortLedger.Act;
import static cn.crownatlas.SouthCourse.*;
import static java.lang.Math.*;

/** Counter separation, real quay footprint and unobstructed route to the
 * forward port aisle. Accept optional read-only old/new region directories. */
public final class BayKitCheck {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("bay counter "+checks);checks++;}
    private static void sale(){
        check(Act.BOW.price==4&&Act.ARROWS.price==1&&item(BOW)==Act.BOW&&item(ARROWS)==Act.ARROWS);
        check(item(SIGN)==null&&item(CapeKit.BOW)==null&&CapeKit.item(ARROWS)==null);
        for(var at:new BlockPos[]{BOW,ARROWS}){
            var bill=item(at);
            var other=bill==Act.BOW?Act.ARROWS:Act.BOW;
            for(int silver=0;silver<10;silver++){
                var bay=new CapeKit.Visit();var cape=new CapeKit.Visit();
                check(bay.ask(bill,false,silver,0)==(silver>=bill.price?PRICE:LOW));
                check(cape.ask(bill,true,silver,1)==FIRST&&bay.ask(other,true,silver,2)==FIRST);
                check(bay.ask(bill,true,silver,3)==FIRST);
                if(silver<bill.price)continue;
                check(bay.ask(bill,false,silver,20)==PRICE&&bay.ask(bill,true,silver+1,25)==FIRST);
                check(bay.ask(bill,false,silver,30)==PRICE&&bay.ask(bill,true,silver,391)==FIRST);
                check(bay.ask(bill,false,silver,400)==PRICE&&bay.ask(bill,true,silver,760)==BUY);
                for(int t=764;t<900;t+=4)check(bay.ask(bill,true,silver-bill.price,t)==HELD);
                check(bay.ask(bill,true,silver,915)==FIRST);
            }
        }
    }
    private static void layout(){
        check(BOW.equals(new BlockPos(6551,67,2316))&&ARROWS.equals(BOW.north())&&SIGN.equals(BOW.above()));
        check(approach(6553.5,66,2329.5)&&approach(6553.5,66,2316.5)&&!approach(6559.9,67,2312));
        for(int z=BAY_Z-3;z<=BAY_Z+14;z++)for(int x=BAY_X-4;x<=BAY_X+1;x++)
            for(int y=65;y<=70;y++)check(item(new BlockPos(x,y,z))==null);
        for(var target:new BlockPos[]{BOW,ARROWS})for(double eyes:new double[]{67.27,67.62})
            check(target.distToCenterSqr(6553.5,eyes,2316.5)<4.5*4.5);
        var pose=SouthCourse.at(false,0);
        var deck=ShipFrame.of(pose.x(),pose.z(),pose.yaw());
        for(int n=0;n<=45;n++){
            double v=.1*n;
            double x=deck.wx(2,v),z=deck.wz(2,v);
            check(deck.covers(x,z,0)&&abs(x-6559.875)<.001&&abs(z-2316.5+v)<.001);
            check(abs(x-pose.x())>1&&abs(deck.u(x,z))<ShipFrame.halfWidth(v)-.6);
            check(!ShipFrame.nearParcel(3,2,v));
        }
    }
    private static void survey(String path){
        var s=new SouthLandingCheck.Saved(Path.of(path));
        int x=BOW.getX(),z=BOW.getZ();
        boolean old=s.at(x,67,z).equals("stripped_spruce_log");
        check(s.at(x,66,z).equals("stripped_oak_wood")&&s.at(x,66,z-1).equals("stripped_spruce_log"));
        check(s.at(x-1,67,z).equals("stripped_spruce_log")&&s.at(x-1,67,z-1).equals("stripped_oak_wood"));
        check(s.at(x,67,z).equals(old?"stripped_spruce_log":"fletching_table")&&
                s.at(x,67,z-1).equals(old?"stripped_oak_wood":"target")&&
                s.at(x,68,z).equals(old?"air":"spruce_sign"));
        for(int i=x+1;i<=6556;i++)for(int j=z-1;j<=2329;j++)if(i==6553||j<=z){
            var b=s.at(i,65,j);
            check(b.equals("oak_planks")||b.equals("spruce_planks")||b.equals("stripped_spruce_log"));
            for(int y=66;y<=68;y++)check(s.at(i,y,j).equals("air"));
        }
        System.out.println("BAY_KIT_REGION stalls="+(old?"legacy":"new")+" approach=true");
    }
    public static void main(String[] args){
        sale();layout();
        for(String dir:args)survey(dir);
        System.out.println("BAY_KIT_OK checks="+checks+" surveys="+args.length+" price=4 refill=1");
    }
}
