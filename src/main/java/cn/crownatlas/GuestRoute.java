package cn.crownatlas;

/** A personal round trip, not a new shipping service. The even-numbered
 * home ports face the same local side of the vessel on either coast. */
enum GuestRoute {
    CHANDLER(6,"guest","chandler","saltPassenger","twinPassenger"),
    SAILMAKER(4,"sailmaker","sailmaker","frostPassenger","capePassenger");

    // Includes the leather and copper palm at the edge of the gate.
    static final float NORTH_WIDTH=.939f;
    final int home,market;
    final String stem,id,back,bank,shop,pier;
    private final String outwardSeat,returnSeat;
    GuestRoute(int home,String stem,String craft,String outwardSeat,String returnSeat){
        this.home=home;this.market=home+1;this.stem=stem;
        id="deck/guest/"+home+"/"+market;
        back="deck/guest/"+market+"/"+home;
        bank="quay/"+market+"/"+craft;
        shop="exchange/"+market+"/"+craft;
        pier="exchange/"+market+"/return";
        this.outwardSeat=outwardSeat;this.returnSeat=returnSeat;
    }
    static GuestRoute at(int port){
        return switch(port){case 6,7 -> CHANDLER;case 4,5 -> SAILMAKER; default -> null;};
    }
    boolean serves(int from,int to){
        return from==home&&to==market||from==market&&to==home;
    }
    int other(int port){return port==home?market:home;}
    String seat(int origin){return origin==home?outwardSeat:returnSeat;}
    boolean ashore(String actor){return bank.equals(actor)||shop.equals(actor)||pier.equals(actor);}
    boolean knows(String actor){return id.equals(actor)||back.equals(actor)||ashore(actor);}
    static GuestRoute forActor(String actor){
        return CHANDLER.knows(actor)?CHANDLER:SAILMAKER.knows(actor)?SAILMAKER:null;
    }
    String voice(String actor){
        return bank.equals(actor)?"bank.":shop.equals(actor)?"market.":back.equals(actor)||pier.equals(actor)?"home.":"";
    }
}
