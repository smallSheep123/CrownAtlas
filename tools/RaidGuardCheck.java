package cn.crownatlas;

import static cn.crownatlas.RaidClient.prompt;
import static cn.crownatlas.OffingCourseCheck.check;

/** One logical click per press, including Forge auto-repeat and synthetic clicks
 * which never set the physical key. Combat time remains entirely server-side. */
public final class RaidGuardCheck {
    public static void main(String...args){
        var tap=new RaidClient.GuardTap();
        int held=0,old=0,single=0,server=0;
        for(int t=0;t<390;t++){
            if(t%4==0){old++;if(tap.press(t))held++;}
            if(tap.press(t))held++;
            check(tap.expired(t)==(t>10),"hold display");
        }
        check(held==1&&old==98,"held repeat");
        tap.release();check(!tap.expired(390),"release");
        for(int i=0;i<3;i++){
            int t=390+55*i;
            if(tap.press(t))single++;
            check(!tap.press(t),"event also seen by fallback");tap.release();
        }
        check(single==3,"synthetic clicks");
        tap.reset(true);
        check(!tap.press(1)&&!tap.press(60),"held before boarding");
        tap.release();
        check(tap.press(61),"new battle");
        tap.release();check(!tap.press(64)&&!tap.press(67),"early repress");
        tap.release();check(tap.press(70),"fresh after release");
        long press=-100,guard=-100;
        for(int t=0;t<390;t++){
            if(RaidFight.readyToRaise(t,press,guard)){guard=t;server++;}
            press=t;
        }
        check(server==1,"rapid repeated requests");
        for(int last=0;last<=16;last++)for(int now=last;now<=32;now++)
            check(RaidFight.readyToRaise(now,last,0)==(now-last>=9&&now>=14),"authority");
        check(prompt(false,false,false,true,false).equals("shield"),"main hand shield");
        check(prompt(false,false,true,true,false).equals("ward"),"main hand shield blocking");
        check(prompt(true,false,false,true,true).equals("shield"),"off hand shield");
        check(prompt(true,false,true,true,true).equals("ward"),"off hand shield blocking");
        check(prompt(true,true,true,true,false).equals("counter"),"armed counter");
        check(prompt(false,true,true,true,false).equals("ward"),"unarmed main shield");
        check(prompt(false,true,false,false,false).equals("tangle"),"inappropriate item");
        check(prompt(true,false,false,false,false).equals("raised"),"sword");
        check(prompt(true,false,false,false,true).equals("guardTap"),"bare hands");
        System.out.printf("RaidGuardCheck held=%d previous=%d clicks=%d spamAccepted=%d prompts=9%n",
                held,old,single,server);
    }
}
