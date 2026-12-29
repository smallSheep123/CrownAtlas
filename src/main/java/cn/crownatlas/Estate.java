package cn.crownatlas;
import cn.crownatlas.RoyalPlan.Stop;

/** Common survey and navigation data. The two builders stay independent. */
final class Estate {
    final String name,annex,key;
    final Stop[] approach,audience,side;
    final Stop entry,door,seat,room;
    final int left,right,front,back,rise;
    private final RoyalPlan crown;
    private final PalacePlan local;
    Estate(CityPlan c){
        if(c.capital()){
            var p=RoyalPlan.of(c);crown=p;local=null;
            name=p.name;annex=p.annex;key=p.name();
            approach=p.approach;audience=p.audience;side=p.side;
            left=p.left;right=p.right;front=p.front;back=p.back;
        }else{
            var p=PalacePlan.of(c);local=p;crown=null;
            name=p.name;annex=p.annex;key="CITY"+p.id;
            approach=p.approach;audience=p.audience;side=p.side;
            left=p.left;right=p.right;front=p.front;back=p.back;
        }
        entry=approach[0];door=approach[approach.length-1];rise=door.h();
        seat=audience[audience.length-1];room=side[side.length-1];
    }
    int datum(CityPlan c){return crown!=null?crown.datum(c):local.datum(c);}
    int floorY(CityPlan c){return datum(c)+rise;}
    int landing(){return crown!=null?crown.landing():local.landing();}
    int offsetY(int part,int at){return crown!=null?crown.offsetY(part,at):local.offsetY(part,at);}
    boolean inside(int u,int v){return u>=left&&u<=right&&v>=front&&v<=back;}
    String name(){return key;}
    @Override public String toString(){return key;}
}
