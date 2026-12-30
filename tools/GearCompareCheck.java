package cn.crownatlas;

import java.util.EnumMap;
import java.util.Map;
import static cn.crownatlas.GearCompare.*;
import static cn.crownatlas.GearCompare.Stat.*;

/** JDK 17 only. Compare item contributions, including the native knockback display scale. */
public final class GearCompareCheck {
    private static int checks;
    private static void check(boolean b,String reason){
        checks++;
        if(!b)throw new AssertionError(reason);
    }
    private static Piece sword(int damage,double attack,double speed){
        return new Piece(Part.SWORD,damage,250,Map.of(DAMAGE,attack,SPEED,speed));
    }
    private static void expect(Piece candidate,Piece worn,String expected){
        var seen=changes(candidate,worn);
        var labels=new StringBuilder();
        for(var d:seen)labels.append(d.stat()).append(d.label()).append(' ');
        check(labels.toString().trim().equals(expected),"expected "+expected+" got "+labels);
        check(changes(candidate,worn).equals(seen),"repeat");
        var copy=new Piece(candidate.part(),candidate.damage(),candidate.max(),candidate.bonuses());
        if(worn!=candidate)check(changes(copy,worn).equals(seen),"rebuilt");
    }
    public static void main(String[] args){
        var iron=sword(249,5,-2.4f);
        var stone=sword(0,4,-2.4f);
        expect(iron,stone,"DAMAGE+1 SPEED0");
        expect(stone,iron,"DAMAGE-1 SPEED0");
        expect(iron,null,"DAMAGE+5 SPEED-2.4");
        expect(iron,iron,"");
        expect(iron,sword(249,5,-2.4f),"DAMAGE0 SPEED0");
        check(iron.remaining()==1&&stone.remaining()==250,"durability");
        for(int wear:new int[]{-1,250,251,Integer.MAX_VALUE}){
            var broken=sword(wear,8,-2);
            check(broken.remaining()==(wear==250?0:-1),"wear "+wear);
            expect(broken,null,"");
            expect(iron,broken,"");
        }
        expect(new Piece(Part.SWORD,0,0,iron.bonuses()),stone,"");
        var unsure=new Piece(Part.SWORD,1,2,Map.of());
        check(unsure.remaining()==1,"durability only");
        expect(unsure,iron,"");
        expect(iron,unsure,"");
        expect(iron,new Piece(Part.OTHER,0,0,Map.of()),"");
        expect(new Piece(Part.SWORD,0,1,Map.of(ARMOR,2d,TOUGHNESS,0d)),null,"");
        expect(new Piece(Part.CHEST,0,1,Map.of(ARMOR,2d)),null,"");
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY}){
            expect(sword(0,bad,0),iron,"");
            expect(iron,sword(0,1,bad),"");
        }
        expect(sword(0,Double.MAX_VALUE,1),sword(0,-Double.MAX_VALUE,1),"");
        expect(iron,sword(0,5.0001,-2.4f),"");
        var plain=Map.of(ARMOR,8d,TOUGHNESS,2d);
        var heavy=new EnumMap<Stat,Double>(Stat.class);
        heavy.putAll(Map.of(ARMOR,8d,TOUGHNESS,3d,RESISTANCE,(double).1f));
        var parts=new Part[]{Part.HEAD,Part.CHEST,Part.LEGS,Part.FEET};
        for(var a:parts){
            var better=new Piece(a,1,2,heavy);
            expect(better,null,"ARMOR+8 TOUGHNESS+3 RESISTANCE+1");
            expect(iron,better,"");
            for(var b:parts){
                var base=new Piece(b,0,3,plain);
                expect(better,base,a==b?"ARMOR0 TOUGHNESS+1 RESISTANCE+1":"");
                expect(base,better,a==b?"ARMOR0 TOUGHNESS-1 RESISTANCE-1":"");
            }
        }
        var original=new Piece(Part.CHEST,0,2,heavy);
        heavy.clear();
        expect(original,null,"ARMOR+8 TOUGHNESS+3 RESISTANCE+1");
        System.out.println("GearCompareCheck OK checks="+checks);
    }
}
