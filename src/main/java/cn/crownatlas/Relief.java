package cn.crownatlas;

/** Elevations in metres, east positive X, south positive Z. No game classes. */
final class Relief {
    static final int SEA=63, HALF_X=20480, HALF_Z=15360;
    static int hash(int seed,int x,int z) {
        int a=x*0x9e3779b9+Integer.rotateLeft(z*0x85ebca6b,13)+seed*0xc2b2ae35;
        a=(a^(a>>>16))*0x7feb352d;
        a=(a^(a>>>15))*0x846ca68b;
        return (a^(a>>>16)) & Integer.MAX_VALUE;
    }
    static double mix(double a,double b,double t) {return a+(b-a)*t;}
    static double clamp(double x){return Math.min(1,Math.max(0,x));}
    static double fade(double x){double t=clamp(x); return t*t*(3-2*t);}
    static double noise(int seed,double x,double z,double scale) {
        x/=scale; z/=scale;
        int a=(int)Math.floor(x),b=(int)Math.floor(z);
        double u=fade(x-a),v=fade(z-b);
        return mix(mix(hash(seed,a,b),hash(seed,a+1,b),u),
                   mix(hash(seed,a,b+1),hash(seed,a+1,b+1),u),v)/1073741824.-1;
    }
    private static double dome(double x,double z,double w,double h) {
        x/=w;z/=h;
        double d=x*x+z*z;
        return d>=1?0:1-Math.sqrt(d);
    }
    static double river(int z) {
        return 268+67*Math.sin(z*.005)+32*Math.sin(z*.012)+noise(17,0,z,340)*57;
    }
    static double coast(int x,int z) {
        double u=(double)x/HALF_X,v=(double)z/HALF_Z;
        double inlets=noise(379,x,z,2480)*1060+noise(4,x,z,710)*308+noise(33,x,z,133)*94;
        return (1-u*u*(.38+.62*u*u)-v*v*(.38+.62*v*v))*3550 + inlets;
    }
    static double marsh(int x,int z) {
        return Math.max(dome(x-671,z-348,405,767),dome(x-384,z+465,205,384));
    }
    static double natural(int x,int z) {
        if (Math.abs(x)>HALF_X+2300 || Math.abs(z)>HALF_Z+2300) return 27;
        return natural(x,z,coast(x,z),Inland.distance(x,z));
    }
    // Keep the distance fields local to the column. No mutable noise cache
    // is shared between generation threads or retained after the query.
    static double natural(int x,int z,double shore,double lake){
        if (Math.abs(x)>HALF_X+2300 || Math.abs(z)>HALF_Z+2300) return 27;
        if (shore<-520) return 27+noise(31,x,z,80)*7;
        // Both terms carrying upland into the lake floor have zero
        // weight below the shoreline. Islands and harbour masks still run.
        if(lake<=0)return channelBed(x,z,79,lake);
        double broken=noise(12,x,z,55)*6+noise(75,x,z,23)*2.4+noise(39,x,z,9)*.84;
        // At submerged coastal cells the upland has zero weight and
        // crags cannot contribute. Preserve the sea-channel excavation.
        if(shore<=0)return channelBed(x,z,62+Math.max(-34,shore*.096)+broken*.44,lake);
        double a=x+noise(53,x,z,305)*89,b=z+noise(172,x,z,235)*71;
        double high=fade((noise(44,a,b,970)+.19)*1.49);
        double ridge=1-Math.abs(noise(77,a,b,321));
        double upland=93+noise(231,a,b,462)*35+noise(121,a,b,202)*25+
                high*(33+234*ridge*ridge+34*noise(784,x,z,90)+broken*2.15);
        double edge=Math.max(Math.abs(x),Math.abs(z+450));
        double value=upland;
        if(edge<2700){
            double valley=83+noise(45,x,z,327)*13+noise(193,x,z,113)*6+Math.max(0,-z-308)*.057;
            double i=x+noise(78,x,z,95)*23+noise(93,x,z,27)*6,j=z+noise(82,x,z,102)*22+noise(91,x,z,24)*6;
            double mountains=Math.max(
                Math.max(dome(i+355,j+335,289,391)*207, dome(i+472,j+1082,390,509)*287),
                Math.max(dome(i+93,j+1955,615,379)*302,dome(i-721,j+1370,425,393)*223));
            mountains=Math.max(mountains,Math.max(dome(i+1250,j-187,534,649)*304,dome(i-1376,j+318,467,638)*258));
            mountains=Math.max(mountains,dome(i+240,j-766,292,341)*175);
            // Eastern shoulder of the ridge, framed by the village high street.
            mountains=Math.max(mountains,Math.max(dome(i+76,j+240,136,145)*187,
                    dome(i+186,j+283,146,172)*158));
            mountains=Math.max(mountains,Math.max(dome(i+132,j+239,81,109)*159,
                    dome(i+38,j+274,67,135)*144));
            mountains=Math.max(mountains,dome(i-153,j+460,90,135)*124);
            valley+=mountains*(1+noise(76,x,z,48)*.13)+Math.min(1,mountains/28)*broken*1.9;
            value=mix(valley,upland,fade((edge-1570)/1130.));
        }
        double land=value+broken;
        if(edge>2400) {
            // Tributaries, glacial lakes and low saddles outside the authored valley.
            double basin=noise(50,a,b,1755)+.23*noise(151,a,b,440);
            double stream=Math.abs(noise(311,a,b,1925)+.034*noise(238,x,z,173));
            double erosion=Math.max(fade((-basin-.58)*4.1),fade((.14-stream)*7.4));
            double gravel=55+Math.min(12,stream*127)+broken*.47+Math.min(0,basin*8);
            land=mix(land,gravel,erosion*fade((edge-2400)/1240));
        }
        double bog=marsh(x,z);
        if(bog>0)land=mix(land,63.25+broken*.51,fade(bog*2.6));
        // Downcut a braided river and deep inlets. The valley broadens before the channel.
        // |river(z)-268| <= 156, width <= 28, bank falloff ends at 185.
        if(Math.abs(x-268)<=369){
            double riverDist=Math.abs(x-river(z));
            double width=18+noise(87,x,z,170)*7+noise(13,x,z,52)*3;
            double bank=riverDist-width;
            if (bank<185) {
                double base=57+fade((bank+19)/28)*8+Math.max(0,bank)*.16+broken*.32;
                land=mix(base,land,fade((bank-7)/172));
            }
        }
        if (shore<440) {
            double beach=62+Math.max(-34,shore*.096)+broken*.44;
            land=mix(beach,land,fade(shore/440));
        }
        if(land>122) {
            double crags=11*noise(917,x,z,24)+4.5*noise(815,x,z,11)+1.65*noise(127,x,z,5);
            land+=fade((land-122)/100)*crags;
        }
        return channelBed(x,z,land,lake);
    }
    private static double channelBed(int x,int z,double land,double lake){
        return Math.max(17,Math.min(454,Tidewater.channel(x,z,Inland.bed(x,z,land,lake))));
    }
    static int district(int x,int z,int y){
        double shore=Math.abs(x)>HALF_X-2200||Math.abs(z)>HALF_Z-1800?coast(x,z):Double.POSITIVE_INFINITY;
        return district(x,z,y,shore,y<=66?Inland.distance(x,z):Double.POSITIVE_INFINITY);
    }
    static int district(int x,int z,int y,double shore,double lake){
        if(y>198+noise(534,x,z,227)*25) return 3;
        if(y<=66) {
            double d=lake;
            if(d<0 && y<=63)return 8;
            if(d<54)return 10;
        }
        if(Math.abs(x)>HALF_X-2200||Math.abs(z)>HALF_Z-1800) {
            double d=shore;
            if(d<0)return 8;
            if(d<43)return 10;
        }
        if (y<80&&Math.abs(x-268)<=184&&Math.abs(x-river(z))<28) return 4;
        if(marsh(x,z)>.21 && y<85) return 5;
        if(x>5500+noise(73,x,z,1462)*1470&&z>1970+noise(77,x,z,1513)*1340) return 7;
        if (y>171) return 6;
        double line=noise(87,x,z,294)*188+noise(41,x,z,72)*45;
        if (y>130+line*.041||z<-1240+line || (x<-430+line&&z<95+line))return 2;
        if(z<-240+line && x<620+line) return 1;
        double temp=noise(32,x,z,517);
        return temp>.37?9:temp<-.40?1:0;
    }
}
