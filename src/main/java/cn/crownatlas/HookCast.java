package cn.crownatlas;

/** A cast has a visible wind-up, a ballistic flight and a short
 * opportunity on the rail. Only the result mask survives a reload. */
final class HookCast {
    static final int WIND=18,FLY=16,LAND=WIND+FLY,WINDOW=90,PERIOD=93;
    static final double U=4.30,Y=1.07;
    private int paid,tried,zone=-1,age;
    private boolean caught;
    static double v(int zone){return (1-zone)*5.85;}
    int paid(){return paid;}
    int wage(){return Integer.bitCount(paid);}
    int zone(){return zone;}
    int age(){return age;}
    boolean hanging(){return zone>=0&&!caught&&age>=LAND&&age<WINDOW;}
    void load(int mask){if(mask<0||mask>7)throw new IllegalArgumentException("rail wages");paid=mask;}
    void clear(){zone=-1;age=tried=0;caught=false;}
    void reset(){clear();paid=0;}
    boolean newZone(){return zone>=0&&(paid&(1<<zone))==0;}
    boolean turnAside(){
        if(!hanging())return false;
        caught=true;paid|=1<<zone;return true;
    }
    private int choose(double position){
        // Keep the first cast approachable. If the guard covers it,
        // work down the rail rather than pitching at their feet again.
        int open=7&~tried;
        int available=open&~paid;
        if(available!=0)open=available;
        double best=Double.MAX_VALUE;
        int chosen=-1;
        for(int i=0;i<3;i++)if((open&(1<<i))!=0){
            double d=Math.abs(position-v(i));
            if(d<best){best=d;chosen=i;}
        }
        return chosen;
    }
    void tick(double position){
        if(age>=PERIOD){zone=-1;age=0;}
        if(zone<0){
            if(tried==7)return;
            zone=choose(position);tried|=1<<zone;caught=false;
        }
        ++age;
    }
    boolean missed(){return zone>=0&&!caught&&age==WINDOW;}
    // Signed station and flight progress. Avoid sending a new value each
    // tick for the much longer wind-up and hooked states.
    int image(int side){
        if(zone<0||caught||age>=WINDOW||age<WIND)return 0;
        return side*(zone*32+Math.min(FLY,age-WIND)+1);
    }
    static int target(int image){return (Math.abs(image)-1)/32;}
    static double travel(int image,float partial){
        return Math.min(1,((Math.abs(image)-1)%32+partial)/FLY);
    }
    static boolean reachable(double dx,double dy,double dz,double lx,double ly,double lz){
        double distance=dx*dx+dy*dy+dz*dz;
        if(distance>3.5*3.5)return false;
        double along=dx*lx+dy*ly+dz*lz;
        return along>0&&distance-along*along<.76*.76&&along*along>.42*distance;
    }
}
