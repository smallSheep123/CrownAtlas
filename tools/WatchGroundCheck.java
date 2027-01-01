package cn.crownatlas;

/** The night coach cannot change the difficulty of a whole world. */
public final class WatchGroundCheck {
    private static int checks;
    private static void check(boolean ok,String point){
        if(!ok)throw new AssertionError(point);
        checks++;
    }
    public static void main(String[] args){
        check(WatchGround.patrolled(12058,82,10642),"Copperbell fatal encounter");
        check(WatchGround.patrolled(12038,82,10813),"Copperbell felt counter");
        check(!WatchGround.patrolled(12058,20,10642),"underground of gate");
        for(var town:Atlas.graph.towns){
            check(WatchGround.patrolled(town.x(),town.y(),town.z()),"centre");
            for(int dir=0;dir<4;dir++){
                var p=town.gate(dir);
                check(WatchGround.patrolled((int)p.x(),town.y(),(int)p.z()),"gate "+town.id());
            }
        }
        int n=0;
        for(var s:CoachMotion.services()){
            int x=(int)Math.floor(s.stop().x()),z=(int)Math.floor(s.stop().z());
            for(int i=-40;i<=40;i+=2)for(int j=-40;j<=40;j+=2)
                check(WatchGround.patrolled(x+i,(int)s.stop().y(),z+j),"coach apron");
            n++;
        }
        int wild=0;
        for(var t:Atlas.graph.towns)for(int i=0;i<4;i++){
            int x=t.x()+Routes.DX[i]*(t.edge()+256),z=t.z()+Routes.DZ[i]*(t.edge()+256);
            if(!WatchGround.patrolled(x,t.y(),z))wild++;
        }
        check(wild>4*150&&n==20,"wilderness or posts");
        System.out.printf("WATCH_GROUND_OK towns=%d stops=%d unaffected=%d checks=%d%n",Atlas.graph.towns.size(),n,wild,checks);
    }
}
