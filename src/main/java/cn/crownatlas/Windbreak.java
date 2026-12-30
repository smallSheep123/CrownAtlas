package cn.crownatlas;

import static cn.crownatlas.Relief.*;

/**
 * Small sheltered stands between the forest and bare rock. Shares the
 * woodland sampling grid. Decisions use the surveyed bed, so a tree with
 * boughs in another chunk never depends on which chunk was drawn first.
 */
final class Windbreak {
    enum Kind { OPEN, PINE, JUNIPER, SCREE, HEATH }
    private Windbreak(){}
    static boolean possible(Atlas.Cell c){
        return c.y()>=94&&c.y()<=253&&c.dist()>=9&&
               !c.reserved()&&!c.spur()&&!c.water()&&!c.quay()&&!c.span();
    }
    static Kind cover(Atlas.Cell c,int x,int z,double grade){
        int y=c.y();
        if(grade<.36||grade>3.82)return Kind.OPEN;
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
        // Keep full-height timber below the old gradient limit. On harder
        // cuts, small damp seams follow the stratum down towards the road.
        // They can hold a low mat of leaves even where a trunk would float.
        if(!dry&&y<225&&grade>1.12&&c.dist()<94){
            double seam=noise(3493,x+.45*z-.16*y,z+.37*y,16)
                       +.31*noise(3499,x-.28*y,z+.10*x,5)+.23*shelter;
            double moisture=fade((seam+.21)/.54)*fade((y-94)/13.)*fade((225.-y)/33.);
            double exposure=fade((grade-1.12)/.69)*fade((3.82-grade)/1.26)*fade((94.-c.dist())/34.);
            if(hash(3503,x,z)%1000<740*moisture*exposure)return Kind.HEATH;
        }
        if(grade<1.52&&shelter<-.08&&chance<.38*weight*fade((-shelter-.08)/.46))
            return Kind.SCREE;
        return Kind.OPEN;
    }
}
