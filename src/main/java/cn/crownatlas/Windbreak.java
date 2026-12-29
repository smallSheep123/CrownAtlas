package cn.crownatlas;

import static cn.crownatlas.Relief.*;

/**
 * Small sheltered stands between the forest and bare rock. Shares the
 * woodland sampling grid. Decisions use the surveyed bed, so a tree with
 * boughs in another chunk never depends on which chunk was drawn first.
 */
final class Windbreak {
    enum Kind { OPEN, PINE, JUNIPER, SCREE }
    private Windbreak(){}
    static boolean possible(Atlas.Cell c){
        return c.y()>=94&&c.y()<=253&&c.dist()>=9&&
               !c.reserved()&&!c.spur()&&!c.water()&&!c.quay()&&!c.span();
    }
    static Kind cover(Atlas.Cell c,int x,int z,double grade){
        int y=c.y();
        if(grade<.36||grade>2.04)return Kind.OPEN;
        boolean dry=c.district()==7||y>=172&&district(x,z,150)==7;
        // The same breaks in a long crag feed a clump of trees below
        // and retain a smaller patch of shrubs higher up.
        double shelter=noise(3473,x+.29*z,z-.28*y,22)+.34*noise(3475,x,z,7);
        double chance=(hash(3461,x,z)%1000)*.001;
        // Continue above passes even when the road is out of sight.
        double weight=(.72+.28*fade((94-c.dist())/51))*fade((y-94)/26.);
        if(!dry&&shelter>-.33){
            double lee=weight*fade((shelter+.33)/.69);
            double stand=.59*lee*fade((234-y)/38.)*fade((1.58-grade)/.58);
            if(chance<stand)return Kind.PINE;
            double scrub=.67*lee*fade((254-y)/38.)*fade((2.05-grade)/.48);
            if(chance<stand+(1-stand)*scrub)return Kind.JUNIPER;
        }
        if(grade<1.52&&shelter<-.08&&chance<.38*weight*fade((-shelter-.08)/.46))
            return Kind.SCREE;
        return Kind.OPEN;
    }
}
