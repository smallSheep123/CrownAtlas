package cn.crownatlas;

/** Built heritage is permanent. No ownership, war or campaign state enters
 * this file. Coordinates are reference points, not political boundaries. */
enum Tradition {
    RED("赤岭侯国","赤瓦阶墙",0xb14234,-41,-1568,180,435),
    RIVER("河誓同盟","木廊河街",0x348778,4454,-4665,4578,8016,147,1400,2630,2090),
    FIR("银杉王廷","铜绿尖塔",0x226551,-805,-6056,-6805,-8430,3552,-6813,14173,-7455),
    IRON("暮砧公国","黑岩砖堡",0x60506e,-3948,-5265,-2060,-2385,13013,-3139),
    FROST("霜隘公国","北岭长屋",0x6384b2,-8872,-13915,3644,-11378,14000,-11900),
    BAY("碧湾商邦","拱廊海楼",0x1578a2,2170,38,9480,-2810,16260,-928,17196,1895),
    SAND("琥砂王庭","砂岩穹庭",0xca8736,8990,2320,12019,10811,14269,3552),
    MAPLE("枫原诸部","重檐木寨",0x934736,-11540,8195,-15500,-2027,-5788,1820,-904,-948),
    GRAIN("金穗王国","麦色梁宅",0xb09a3a,-16369,11613,-12305,11616,-9681,12983,7567,8822,-770,765);
    final String realm,style;
    final int colour;
    private final int[] anchors;
    Tradition(String realm,String style,int colour,int... anchors){
        this.realm=realm;this.style=style;this.colour=colour;this.anchors=anchors;
    }
    private static final Tradition[] all=values();
    static Tradition region(int x,int z){
        long best=Long.MAX_VALUE;
        Tradition choice=RED;
        for(var t:all) for(int n=0;n<t.anchors.length;n+=2){
            long a=x-t.anchors[n],b=z-t.anchors[n+1],d=a*a+b*b;
            if(d<best){best=d;choice=t;}
        }
        return choice;
    }
    static Tradition at(int x,int z){
        // Anchor whole plots and outworks to one place, even on a watershed.
        for(var t:Atlas.tile(x,z).towns){
            if(Math.abs(t.x()-x)<=232&&Math.abs(t.z()-z)<=232)
                return region(t.x(),t.z());
        }
        for(var h:Tidewater.cities)if(Math.abs(h.x()-x)<90&&h.distance(z)>135&&h.distance(z)<414)
            return region(h.x(),h.z());
        return region(x,z);
    }
}
