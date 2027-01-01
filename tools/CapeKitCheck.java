package cn.crownatlas;

import java.nio.file.Path;
import static cn.crownatlas.CapeKit.Answer.*;
import static cn.crownatlas.DeltaLanding.*;
import static cn.crownatlas.EscortLedger.Act;

/** Quote, replay and quay geometry checks. Physical stock, load, coins
 * and the still-moored packet are asserted by regional_cape_bow. */
public final class CapeKitCheck {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("cape kit "+checks);checks++;}
    public static void main(String...args){
        var l=CapeKit.BOW;var r=CapeKit.ARROWS;
        check(Act.BOW.price==4&&Act.ARROWS.price==1);
        check(CapeKit.item(l)==Act.BOW&&CapeKit.item(r)==Act.ARROWS&&CapeKit.item(CapeKit.SIGN)==null);
        check(l.getZ()>r.getZ()&&l.north().above().equals(CapeKit.SIGN)&&l.getX()==CAPE_X-4);
        for(int z=CAPE_Z-10;z<=CAPE_Z+10;z++){
            var p=l.offset(0,0,z-l.getZ());
            check((p.getZ()>>4)==(l.getZ()>>4)||CapeKit.item(p)==null);
            check(CapeKit.item(p)==null||deck(p.getX(),z)&&Math.abs(z-CAPE_Z)>1&&Math.abs(z-CAPE_Z)<8);
            check(CapeKit.item(p.east())==null&&CapeKit.item(p.west())==null&&CapeKit.item(p.above())==null);
        }
        for(var item:new Act[]{Act.ARROWS,Act.BOW}){
            var other=item==Act.ARROWS?Act.BOW:Act.ARROWS;
            for(int balance=0;balance<=10;balance++){
                var visit=new CapeKit.Visit();
                check(visit.ask(item,true,balance,10)==FIRST);
                check(visit.ask(item,false,balance,11)==(balance>=item.price?PRICE:LOW));
                check(visit.ask(item,true,balance,12)==(balance>=item.price?BUY:FIRST));
                for(int i=16;i<420;i+=4)check(visit.ask(item,true,balance,i)==HELD);
                check(visit.ask(item,true,balance,438)==FIRST);
                check(visit.ask(item,false,6,440)==PRICE&&visit.ask(other,true,6,445)==FIRST&&visit.ask(item,true,6,452)==FIRST);
                check(visit.ask(item,false,6,460)==PRICE&&visit.ask(item,true,5,461)==FIRST);
                check(visit.ask(item,false,6,462)==PRICE&&visit.ask(item,true,6,460)==FIRST);
                check(visit.ask(item,false,6,500)==PRICE&&visit.ask(item,true,6,861)==FIRST);
                check(visit.ask(item,false,6,900)==PRICE&&visit.ask(item,true,6,1260)==BUY);
                check(visit.ask(item,true,6,1300)==FIRST);
            }
        }
        String survey="plan";
        if(args.length>0){
            var s=new SouthLandingCheck.Saved(Path.of(args[0]));
            boolean legacy=args.length==2&&args[1].equals("legacy");
            int x=l.getX(),z=CapeKit.SIGN.getZ();
            check(s.at(x,Y,z).equals("white_wool")&&s.at(x,Y+3,z).equals("white_wool"));
            check(s.at(x,Y+1,z).equals(legacy?"air":"spruce_sign"));
            check(s.at(x,Y,l.getZ()).equals(legacy?"stripped_oak_log":"fletching_table")&&
                    s.at(x,Y,r.getZ()).equals(legacy?"stripped_oak_log":"target"));
            for(int side:new int[]{1,-1})check(s.at(x,Y+3,z+side).equals("lime_wool")&&
                    s.at(x,Y,z+2*side).equals("stripped_spruce_log"));
            check(inspect(true,s));
            for(int i=CAPE_X-3;i<=CAPE_X;i++)for(int j=r.getZ();j<=CAPE_Z;j++){
                check(deck(i,j)&&s.at(i,Y,j).equals("air")&&s.at(i,Y+1,j).equals("air"));
            }
            survey=legacy?"legacy":"new";
        }
        System.out.println("CAPE_KIT_OK checks="+checks+" left="+l+" right="+r+" survey="+survey);
    }
}
