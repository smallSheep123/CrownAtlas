package cn.crownatlas;

/** Founding jurisdictions on the public map. CityPlan and Tradition describe
 * masonry, so a new seat of government must never change either of them. */
enum RealmAtlas {
    RED(2,"red",0xb14234),
    MAPLE(37,"maple",0x934736),
    GRAIN(39,"grain",0xb09a3a,19,50),
    IRON(76,"iron",0x85749b,77,130),
    FIR(86,"fir",0x318964,53,104,129,139),
    FROST(94,"frost",0x82a5d4,40),
    RIVER(105,"river",0x44a999,107),
    WHEAT(115,"wheat",0xa8c762),
    COPPER(135,"copper",0xe4774c),
    BAY(163,"bay",0x399ecd,142,153),
    SAND(164,"sand",0xe6ad5f,144);

    final int capital,colour;
    final String key;
    private final int[] cities;

    RealmAtlas(int capital,String key,int colour,int... cities){
        this.capital=capital;
        this.colour=colour;
        this.key="realm."+key;
        this.cities=cities;
    }

    private static final RealmAtlas[] ALL=values();
    private static RealmAtlas city(int id){
        for(var r:ALL){
            if(r.capital==id)return r;
            for(int other:r.cities)if(id==other)return r;
        }
        return null;
    }
    static boolean capital(int id){
        var r=city(id);
        return r!=null&&id==r.capital;
    }

    /** Follow the same measured roads the signposts use. Some historic
     * cities lie across a neighbour's territory from their capital. */
    static RealmAtlas of(int town){
        if(town<0||town>=Atlas.graph.towns.size())return null;
        if(Atlas.graph.towns.get(town).kind()==4)return city(town);
        var course=RegionalRoads.city(town);
        return course==null?null:city(course.city());
    }
}
