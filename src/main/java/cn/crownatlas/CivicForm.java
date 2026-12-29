package cn.crownatlas;

/** The gazetteer keeps the generic facility type for search. These are
 * the local building names, independent of both actors and game state. */
final class CivicForm {
    private CivicForm(){}
    // The same local trade determines all three courtyards, including their
    // physical plan. The general stables / market / forge category is retained
    // by the directory, and the capital still uses its national name.
    enum Trade {
        SALT(19,"运盐马院","晒盐集市","煮盐炉场"),
        SHIP(40,"船坞挽马棚","鱼干冬市","船钉锻场"),
        AMBER(50,"秤梁车马院","琥珀珠市","琥珀磨坊"),
        REFUGE(53,"山地救护马厩","药草晾市","医具锻坊"),
        ASSAY(77,"运矿马站","验矿秤场","试金炉群"),
        ABBEY(104,"修院客厩","拱廊烛市","大钟铸场"),
        CLOTH(107,"运布马栈","水巷染市","织机修造坊"),
        SHEAF(115,"麦秸马棚","量谷市集","风车农具坊"),
        LIBRARY(129,"信使换马院","书商廊市","活字铸坊"),
        GARRISON(130,"戍军练马场","弩箭军市","攻具修造院"),
        CARAVAN(135,"商旅饮马院","驼铃毡市","铜壶炉院"),
        APIARY(139,"蜜车驿厩","蜂巢蜜市","熔蜡工坊"),
        EXCHANGE(142,"商会货马栈","海商议价厅","锚链工场"),
        STARS(144,"日晷驿站","星盘市集","浑仪铸坊"),
        SIGNAL(153,"烽使马站","旗布市集","灯塔铸炉");

        final int id;
        final String stable,market,forge;
        Trade(int id,String stable,String market,String forge){
            this.id=id;this.stable=stable;this.market=market;this.forge=forge;
        }
    }
    private static final Trade[] sites=new Trade[256];
    static {for(var t:Trade.values())sites[t.id]=t;}
    static Trade trade(int id){return id>=0&&id<sites.length?sites[id]:null;}
    static String label(CityPlan city,int kind){
        var t=trade(city.t.id());
        if(t==null)return label(city.style,kind);
        return switch(kind){
            case 1 -> t.stable;
            case 2 -> t.market;
            case 3 -> t.forge;
            default -> throw new IllegalArgumentException("Unknown public court "+kind);
        };
    }
    static String label(Tradition style,int kind){
        return switch(kind){
            case 1 -> switch(style){
                case RED -> "比武场马厩"; case RIVER -> "纤马歇脚棚"; case FIR -> "山道驿厩";
                case IRON -> "驮煤马院"; case FROST -> "避雪长厩"; case BAY -> "货栈车马院";
                case SAND -> "商队饮马庭"; case MAPLE -> "林间牧马场"; case GRAIN -> "草料车场";
            };
            case 2 -> switch(style){
                case RED -> "钟楼市集"; case RIVER -> "渠桥鱼市"; case FIR -> "回廊药市";
                case IRON -> "矿石拍卖场"; case FROST -> "冬市长屋"; case BAY -> "帆布市集";
                case SAND -> "泉庭香料市"; case MAPLE -> "水榭布市"; case GRAIN -> "谷仓集市";
            };
            case 3 -> switch(style){
                case RED -> "铸甲院"; case RIVER -> "水碓锻坊"; case FIR -> "铸钟坊";
                case IRON -> "高炉兵工院"; case FROST -> "炭火锻屋"; case BAY -> "船锚工场";
                case SAND -> "铜器院"; case MAPLE -> "刀匠竹庭"; case GRAIN -> "农具修造场";
            };
            default -> throw new IllegalArgumentException("Unknown public court "+kind);
        };
    }
}
