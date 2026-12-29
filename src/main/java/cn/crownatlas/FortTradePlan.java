package cn.crownatlas;

/** Pure survey data. Keep the atlas legend independent of the block painter.
 * Span includes the jambs, opening is the distance to the nearest jamb. */
enum FortTradePlan {
    TOLL("行商税秤门",13,9,5,true),
    LACQUER("漆器廊门",18,10,6,false),
    HERBS("药市花棚门",17,8,6,false),
    FOUNDRY("炉市烟楼门",19,8,7,false),
    SILVER("银秤尖塔门",13,9,5,true),
    RAFT("木排桁桥门",20,10,4,false),
    DYE("染市布廊门",17,9,7,false),
    GRAIN("量谷仓门",13,9,5,true),
    BOOKS("书市山墙门",19,9,4,false),
    ARMOUR("甲匠市门",18,8,7,false),
    CARPET("驼队毡棚门",17,10,6,false),
    CANVAS("帆布市门",19,10,5,false),
    LAMPS("铜灯穹顶门",18,9,6,false),
    BELL("商会钟市门",18,10,4,false),
    SPICE("香料拱市门",13,9,5,true);

    final String title;
    final int span,opening,drop;
    final boolean tower;
    FortTradePlan(String title,int span,int opening,int drop,boolean tower){
        this.title=title;this.span=span;this.opening=opening;this.drop=drop;this.tower=tower;
    }
    static FortTradePlan of(CityPlan c){
        return switch(c.t.id()){
            case 37 -> LACQUER;case 53 -> HERBS;case 76 -> FOUNDRY;
            case 86 -> SILVER;case 105 -> RAFT;case 107 -> DYE;case 115 -> GRAIN;
            case 129 -> BOOKS;case 130 -> ARMOUR;case 135 -> CARPET;
            case 142 -> CANVAS;case 144 -> LAMPS;case 163 -> BELL;case 164 -> SPICE;
            default -> TOLL;
        };
    }
}
