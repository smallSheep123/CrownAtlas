package cn.crownatlas;

/** Transient admission window for dormant road walkers. The ordinary
 * 88 m test is inside the 96 m tracking distance. On a clear, straight
 * road the visibility guard otherwise suppresses an oncoming traveller
 * until the observer has walked past. Prepare only just beyond tracking,
 * still inside the existing 100 m retirement radius. */
final class RoadApproach {
    static final int ACTIVE=100;
    private static final int NORMAL=88, WATCH=117;
    enum Entry { WAIT, NORMAL_VIEW, OUTSIDE_TRACKING }
    private long watchUntil=-1;
    private boolean edge;
    private double previous;

    boolean due(long now,int number){
        long slot=now+3L*number;
        return slot%20==0||now<=watchUntil&&(edge||(now+number)%3==0);
    }

    // A fast mount and an oncoming walker close up to 17 m between
    // one-second checks. Recheck this short approach every three ticks.
    Entry entry(long now,double nearest2,double spectator2,int tracking){
        boolean closing=nearest2<previous;
        previous=nearest2;
        watchUntil=-1;
        if(nearest2>WATCH*WATCH)return Entry.WAIT;
        // The server can cap the normal tracking range for a short view,
        // or raise it. Never use another player's view as a blind spot.
        double limit=(double)tracking*tracking;
        if(tracking>0&&tracking<ACTIVE-1&&nearest2>limit&&spectator2>limit&&closing){
            watchUntil=now+20;
            // A section may start ticking part-way through these few metres.
            edge=nearest2<=(tracking+3)*(tracking+3);
            if(nearest2<=(ACTIVE-1)*(ACTIVE-1))return Entry.OUTSIDE_TRACKING;
        }
        return nearest2<=NORMAL*NORMAL?Entry.NORMAL_VIEW:Entry.WAIT;
    }
}
