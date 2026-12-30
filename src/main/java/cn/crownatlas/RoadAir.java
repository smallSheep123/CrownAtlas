package cn.crownatlas;

/**
 * The air between the walker and the last visible tree line. The values are
 * distances in blocks; no artificial wall is placed at a biome boundary.
 * No client or world dependency, so the reach of the beacons is testable.
 */
record RoadAir(float mist,float rain,float frost,float coast,float light,float amber) {
    private static float unit(float v){return Math.max(0,Math.min(1,v));}
    private static float smooth(float a,float b,float v){
        float t=unit((v-a)/(b-a));
        return t*t*(3-2*t);
    }
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static float union(float a,float b){return a+b-a*b;}

    static RoadAir at(long time,float rain,float thunder,float river,float coast,float frost,
                      float outside,float damp){
        float t=Math.floorMod(time,24000);
        // A cold hollow gathers mist in the last hour of night. Sun on the
        // water burns it off before the sun is high. Sunset is much clearer.
        float morning=t>18000?t-24000:t;
        float dawn=smooth(-2550,-180,morning)*(1-smooth(350,3000,morning));
        float dusk=smooth(9800,11900,t)*(1-smooth(12100,13700,t));
        float sun=smooth(-1200,1000,morning)*(1-smooth(11000,13400,t));
        float low=unit(.12f+.88f*river+.63f*coast);
        float lingering=low*unit(damp-rain)*.43f;
        float veil=union((dawn*.83f+dusk*.28f)*low,lingering);
        float front=unit(rain*(.56f+.23f*frost+.10f*coast)+.35f*thunder);
        float air=outside*unit(union(veil,front)+.045f*frost);
        float warmth=(dawn*.80f+dusk*.93f)*(1-rain)*outside;
        return new RoadAir(air,rain*outside,frost*outside,coast*outside,sun*outside,warmth);
    }

    // At low draw distances the next turn must remain visible. On high
    // settings actual weather, rather than a huge far plane, limits sight.
    private static float horizon(float far,float aboard){
        float target=Math.min(far,Math.max(88,far*.78f));
        target=Math.min(target,158);
        return mix(target,Math.max(target,Math.min(96,far)),aboard);
    }
    float end(float far){return end(far,0);}
    float end(float far,float aboard){return mix(far,horizon(far,aboard),mist);}
    float start(float near,float far){return start(near,far,0);}
    float start(float near,float far,float aboard){
        float clear=Math.min(near,far*(.77f-.065f*coast-.06f*frost));
        float thick=Math.min(near,Math.max(23,Math.min(33,far*.20f)));
        // At six chunks a lookout sees a boat about 80 m away. Keep that
        // within the first 63% of the fog ramp (30% silhouette contrast).
        // Wider horizons already do so, and vanilla's own planes win.
        if(aboard>0){
            float shoulder=Math.min(.55f*far,(80-.63f*horizon(far,1))/.37f);
            thick=mix(thick,Math.max(thick,Math.min(clear,shoulder)),aboard);
        }
        return Math.min(near,mix(clear,thick,mist*(2-mist)));
    }

    // Blend against vanilla light, including darkness, lightning and time of
    // day. A moonless view never receives a flat daylight colour.
    float tint(){return unit(.05f*light+.18f*amber+.29f*mist+.06f*frost);}
    float red(float luminance){return luminance*(.94f-.055f*rain-.05f*frost+.19f*amber);}
    float green(float luminance){return luminance*(1.025f+.026f*coast);}
    float blue(float luminance){return luminance*(1.047f+.07f*frost+.05f*rain-.185f*amber);}
}
