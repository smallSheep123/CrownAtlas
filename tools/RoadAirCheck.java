package cn.crownatlas;

/** Bound visibility in blocks. In particular, the next diagonal turn in the
 * fen must not vanish even in a downpour at six chunks. */
final class RoadAirCheck {
    private static void require(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    static void main(){
        int count=0;
        for(int chunks:new int[]{5,6,8,12,16,20,32}){
            float far=16*chunks,near=far-Math.min(64,Math.max(4,far/10));
            for(int i=0;i<=8;i++)for(int zone=0;zone<4;zone++){
                float rain=i/8f,thunder=Math.max(0,2*rain-1);
                for(int clock=-6000;clock<=24000;clock+=17){
                    var air=RoadAir.at(clock,rain,thunder,zone==0?1:0,zone==1?1:0,zone==2?1:0,1,1);
                    float d=air.end(far),n=air.start(near,far);
                    require(n>=22&&n<=near&&d<=far&&d>n+1&&d>=Math.min(far,87),"range");
                    require(air.tint()>=0&&air.tint()<.7&&air.red(0)==0&&air.green(0)==0&&air.blue(0)==0,"night");
                    if(chunks>=6)require(d>80,"next lamp");
                    count++;
                }
            }
        }
        var low=RoadAir.at(300,0,0,1,0,0,1,0);
        var noon=RoadAir.at(6000,0,0,1,0,0,1,0);
        var clear=RoadAir.at(300,0,0,0,0,0,1,0);
        var night=RoadAir.at(0,0,0,1,0,0,1,0);
        require(low.mist()>clear.mist()&&low.mist()>noon.mist(),"hollow inversion");
        require(Math.abs(night.mist()-RoadAir.at(23999,0,0,1,0,0,1,0).mist())<.005,"midnight seam");
        require(RoadAir.at(6000,0,0,1,0,0,1,.6f).mist()>noon.mist(),"lingering rain");
        require(RoadAir.at(300,1,1,1,1,1,0,1).tint()==0,"cellar");
        System.out.println("RoadAirCheck OK samples="+count);
    }
    public static void main(String[] args){main();}
}
