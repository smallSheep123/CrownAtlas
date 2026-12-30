package cn.crownatlas;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Read-only comparison of item bonuses. Neither player stats nor damage estimates. */
final class GearCompare {
    private GearCompare(){}
    enum Part { HEAD, CHEST, LEGS, FEET, SWORD, OTHER }
    enum Stat { ARMOR, TOUGHNESS, RESISTANCE, DAMAGE, SPEED }
    private static final Set<Stat> BLADE=Set.of(Stat.DAMAGE,Stat.SPEED);
    private static final Set<Stat> SUIT=Set.of(Stat.ARMOR,Stat.TOUGHNESS);
    private static final Set<Stat> REINFORCED=Set.of(Stat.ARMOR,Stat.TOUGHNESS,Stat.RESISTANCE);

    // Empty bonuses mean unavailable, not an empty slot. An exhausted item can still show 0/max.
    record Piece(Part part,int damage,int max,Map<Stat,Double> bonuses){
        Piece {
            Objects.requireNonNull(part);
            bonuses=Map.copyOf(bonuses);
        }
        int remaining(){return max>0&&damage>=0&&damage<=max?max-damage:-1;}
        boolean comparable(){
            if(part==Part.OTHER||remaining()<=0)return false;
            var keys=bonuses.keySet();
            boolean known=part==Part.SWORD?keys.equals(BLADE):keys.equals(SUIT)||keys.equals(REINFORCED);
            if(!known)return false;
            for(double v:bonuses.values())if(!Double.isFinite(v))return false;
            return true;
        }
    }

    record Delta(Stat stat,BigDecimal value){
        String label(){return (value.signum()>0?"+":"")+value.toPlainString();}
    }

    /** Only an actually empty reference slot (null) contributes a zero baseline.
     * An empty result suppresses all numerical comparisons, including partial ones. */
    static List<Delta> changes(Piece candidate,Piece worn){
        if(candidate==worn||!candidate.comparable()
                ||worn!=null&&(candidate.part!=worn.part||!worn.comparable()))return List.of();
        var before=worn==null?Map.<Stat,Double>of():worn.bonuses;
        var out=new ArrayList<Delta>();
        for(var stat:Stat.values()){
            if(!candidate.bonuses.containsKey(stat)&&!before.containsKey(stat))continue;
            double diff=candidate.bonuses.getOrDefault(stat,0d)-before.getOrDefault(stat,0d);
            // Match the native item tooltip, where 0.1 knockback resistance displays as 1.
            if(stat==Stat.RESISTANCE)diff*=10;
            if(!Double.isFinite(diff))return List.of();
            var shown=BigDecimal.valueOf(diff).setScale(2,RoundingMode.HALF_UP).stripTrailingZeros();
            if(diff!=0&&shown.signum()==0)return List.of();
            out.add(new Delta(stat,shown));
        }
        return List.copyOf(out);
    }
}
