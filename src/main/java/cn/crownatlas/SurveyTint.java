package cn.crownatlas;

/** Three light levels per surface. All values are stable save data indices. */
final class SurveyTint {
    private SurveyTint(){}
    static final int MEADOW=0, WOODS=1, STONE=2, SNOW=3, SHORE=4, SEA=5, LANE=6,
            DUNE=7, TILE=8, PLANK=9, MASONRY=10, SOIL=11, MARSH=12, ICE=13, SLATE=14;
    private static final int[] COLOR={0x8e9a62,0x5f7048,0xa08c6c,0xe6e0cc,0x8fa79b,
            0x5e7f80,0x6b4a2f,0xcbb481,0x9d5b40,0xad8052,0xb2a38b,0x93774f,0x73865f,0xb4c6bd,0x655d54};
    static final int MAX=COLOR.length*3;
    static int shade(int id,int slope){
        return id*3+(slope<0?1:slope==0?2:3);
    }
    static int type(int code){return (code-1)/3;}
    static int rgb(int code){
        int rgb=COLOR[type(code)];
        int step=(code-1)%3-1;
        if(step==0)return rgb;
        return rgb+step*0x10100e;
    }
}
