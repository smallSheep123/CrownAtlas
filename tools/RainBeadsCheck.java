package cn.crownatlas;

/** No GL context. Counts the proposed samples, not guaranteed emissions. */
public final class RainBeadsCheck {
    public static void main(String[] args){
        var expected=new java.util.HashMap<String,String>();
        expected.put("textures/environment/rain.png","crownatlas:wayfarer");
        expected.put("particles/rain.json","vanilla");
        expected.put("atlases/particles.json","vanilla");
        for(String name:new String[]{"generic_0","generic_1","splash_0","splash_1","splash_2","splash_3"}){
            expected.put("textures/particle/"+name+".png","vanilla");
            expected.put("textures/particle/"+name+".png.mcmeta",null);
        }
        if(!RainBeads.compatible(expected::get))throw new AssertionError("vanilla and Wayfarer");
        for(var path:expected.keySet())
            if(RainBeads.compatible(p->p.equals(path)?"external":expected.get(p)))throw new AssertionError(path);
        if(RainBeads.compatible(p->"vanilla")||RainBeads.compatible(p->null))throw new AssertionError("pack fallback");
        int previous=0;
        for(int i=0;i<=1000;i++){
            float f=i/1000f;
            int rgb=RainBeads.colour(f);
            int hi=Math.max(rgb>>16,Math.max(rgb>>8&255,rgb&255));
            int lo=Math.min(rgb>>16,Math.min(rgb>>8&255,rgb&255));
            if((hi-lo)*4>hi||hi>160||lo<100||rgb<previous)throw new AssertionError("tint jump "+i);
            previous=rgb;
            for(boolean fancy:new boolean[]{false,true})for(boolean reduced:new boolean[]{false,true}){
                float rain=f/(fancy?1:2);
                int samples=(int)(100*rain*rain)/(reduced?2:1);
                if(RainBeads.budget(f,fancy,reduced)!=samples)throw new AssertionError("budget "+i);
            }
        }
        System.out.printf("RainBeadsCheck samples=4004 packChecks=18 day=%06x night=%06x%n",RainBeads.colour(1),RainBeads.colour(0));
    }
}
