package cn.crownatlas;
public final class BattleSamplesCheck {
    private static void expect(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        var a=new BattleSamples(101);
        try{a.stats();throw new AssertionError();}catch(IllegalStateException ok){}
        try{a.put(0);throw new AssertionError();}catch(IllegalStateException ok){}
        for(int i=100;i>=1;i--)a.put(1_000_000L*i);
        var s=a.stats();
        expect(s.count()==100&&s.mean()==50.5&&s.p95()==95&&s.p99()==99&&s.max()==100);
        expect(s.low()==10&&s.longCount()==50&&a.get(0)==100_000_000);
        a.put(200_000_000);
        expect(a.stats().low()==2e9/300_000_000&&a.stats().p99()==100&&a.stats().longCount()==51);
        try{a.put(1);throw new AssertionError();}catch(IllegalStateException ok){}
        System.out.println("BATTLE_SAMPLES_OK samples=101 low=slowest_mean");
    }
}
