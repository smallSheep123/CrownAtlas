package cn.crownatlas;

/**
 * Small stand-alone places. All sizes and directions are local to the
 * entrance: +Z faces the visitor, +X is east of a visitor looking north.
 * The painter owns only the current chunk. No neighbouring chunks, entity
 * data, random streams, delayed decoration or stored world state are used.
 */
final class Landmarks {
    private Landmarks(){}
    static final int RADIUS=19;
    static void paint(Painter p,int cx,int cz,int kind,int turn,int variant){
        if(!p.intersects(cx-RADIUS,cz-RADIUS,cx+RADIUS,cz+RADIUS))return;
        var site=new RelicSite(p,cx,cz,turn,variant);
        var stop=WaysidePlan.kind(cx,cz,kind,variant);
        if(stop!=WaysidePlan.Kind.ORIGINAL){
            switch(stop){
                case CRYPT -> Crypt.paint(site);
                case CAIRN,WELL,FLOOD -> BurialGround.paint(site,stop);
                case POST -> RoadHouses.paint(site,0);
                case CHAPEL -> RoadHouses.paint(site,1);
                case SAWMILL -> RoadHouses.paint(site,2);
                case ARCADE -> FallenSites.paint(site,0);
                case ABBEY -> FallenSites.paint(site,1);
                case FORT -> FallenSites.paint(site,2);
                default -> Wayside.paint(site,stop);
            }
            return;
        }
        switch(kind){
            case 0 -> RelicStone.watch(site);
            case 1 -> RelicStone.ring(site);
            case 2 -> RelicStone.henge(site);
            case 3 -> RelicTimber.manor(site);
            case 4 -> RelicTimber.inn(site);
            case 5 -> RelicTimber.hunter(site);
            case 6 -> RelicTimber.coalers(site);
            case 7 -> RelicStone.conduit(site);
            case 8 -> RelicStone.abbey(site);
            case 9 -> RelicTimber.mill(site);
        }
    }
}
