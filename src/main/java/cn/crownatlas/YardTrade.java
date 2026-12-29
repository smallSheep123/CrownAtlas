package cn.crownatlas;

/** Read-only selection for both the directory and physical yard construction. */
enum YardTrade {
    POTTERY, BRINERY, WAX_SHED, BLOOMERY, WOODSHED, OIL_PRESS,
    SPICE_MILL, PAPER_SHED, GRAIN_CRIB, FELTING, HARNESS, JOINERY,
    WHEEL, SALT, TAPERS, NAILS, SAWBUCK, CORK, MORTAR, LACQUER,
    MEAL, CARDING, SADDLERY, CUTTING;

    static YardTrade choose(int variant,Tradition style,CityPlan.Ward ward,SettlementPlan.Use home,boolean large){
        // The caller mixes both world coordinates into the variant.
        // Supply a neighbouring trade before selecting a domestic craft.
        boolean extra=(variant&1)!=0;
        switch(home){
            case WEAVE: return large?FELTING:CARDING;
            case FORGE: return large?(extra?WOODSHED:BLOOMERY):(extra?CUTTING:NAILS);
            case ARMOURY: return large?(extra?HARNESS:BLOOMERY):(extra?SADDLERY:NAILS);
            case FISH: return large?BRINERY:SALT;
            case MILL,BARN,BAKE: return large?GRAIN_CRIB:MEAL;
            case STABLE: return large?HARNESS:SADDLERY;
            case STORE: return large?(extra?HARNESS:JOINERY):(extra?SAWBUCK:CORK);
            case LODGE: return large?(extra?POTTERY:OIL_PRESS):(extra?TAPERS:MORTAR);
            default: break;
        }

        // One slot in three favours the local staple or the humbler job
        // in a low ward. The others are shared evenly by four trades.
        int slot=(variant>>>8)&3;
        if((variant>>>16)%6>=4)slot=ward==CityPlan.Ward.LOW?3:0;
        if(large)return switch(style){
            case RED -> pick(slot,POTTERY,OIL_PRESS,GRAIN_CRIB,WOODSHED);
            case RIVER -> pick(slot,BRINERY,JOINERY,GRAIN_CRIB,FELTING);
            case FIR -> pick(slot,WAX_SHED,PAPER_SHED,POTTERY,WOODSHED);
            case IRON -> pick(slot,BLOOMERY,HARNESS,JOINERY,WOODSHED);
            case FROST -> pick(slot,WOODSHED,FELTING,HARNESS,BRINERY);
            case BAY -> pick(slot,OIL_PRESS,SPICE_MILL,POTTERY,BRINERY);
            case SAND -> pick(slot,SPICE_MILL,POTTERY,OIL_PRESS,FELTING);
            case MAPLE -> pick(slot,PAPER_SHED,FELTING,WAX_SHED,JOINERY);
            case GRAIN -> pick(slot,GRAIN_CRIB,HARNESS,WAX_SHED,WOODSHED);
        };
        return switch(style){
            case RED -> pick(slot,WHEEL,CUTTING,MEAL,SAWBUCK);
            case RIVER -> pick(slot,SALT,CORK,CARDING,SAWBUCK);
            case FIR -> pick(slot,TAPERS,LACQUER,MORTAR,CARDING);
            case IRON -> pick(slot,NAILS,CUTTING,SADDLERY,SAWBUCK);
            case FROST -> pick(slot,SAWBUCK,SADDLERY,SALT,CARDING);
            case BAY -> pick(slot,CORK,SALT,WHEEL,MORTAR);
            case SAND -> pick(slot,MORTAR,WHEEL,CARDING,MEAL);
            case MAPLE -> pick(slot,LACQUER,CARDING,TAPERS,SAWBUCK);
            case GRAIN -> pick(slot,MEAL,SADDLERY,TAPERS,SAWBUCK);
        };
    }

    private static YardTrade pick(int slot,YardTrade a,YardTrade b,YardTrade c,YardTrade d){
        return switch(slot){case 0 -> a;case 1 -> b;case 2 -> c;default -> d;};
    }
}
