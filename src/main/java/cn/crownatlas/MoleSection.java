package cn.crownatlas;

import static java.lang.Math.*;

/**
 * One horizontal slice through a harbour arm. The origin and quay are
 * deliberately shared. Each port has its own bearing changes, return,
 * shore, apron, landings and head. Signed edge distances are negative
 * on deck. Keep this independent of Minecraft for the navigation audit.
 */
record MoleSection(int id,int side,int v,int spine,int corner,int light,int end,int breadth,int wing,int plinth) {
    static final int FOOT=152;
    static MoleSection at(HarbourPlan h,int side,int v){
        int id=h.id,end=h.end(side);
        boolean left=side<0;
        int breadth=switch(id){
            case 0 -> left?3:2;
            case 1 -> left?4+max(0,3-abs(191-v)/8):2;
            case 2 -> left?3:4;
            case 3 -> left?2:3;
            case 4 -> left?(v>216?3:4):3;
            case 5 -> left?3+max(0,4-abs(226-v)/10):2;
            case 6 -> left?4:3;
            case 7 -> v<=178?4:3;
            case 8 -> v%14<=2?5:3;
            default -> throw new IllegalArgumentException("harbour");
        };
        int wing=switch(id){
            case 1 -> left?5:2;
            case 2,6 -> 4;
            case 3 -> left?2:3;
            case 5 -> left?6:2;
            case 8 -> left?4:5;
            default -> 3;
        };
        int cap=switch(id){
            case 0 -> left?6:4;
            case 1 -> left?5:3;
            case 2 -> 4;
            case 3 -> left?4:5;
            case 4 -> left?6:4;
            case 5 -> left?8:3;
            case 6 -> left?5:3;
            case 7 -> 5;
            case 8 -> left?6:7;
            default -> throw new IllegalArgumentException("harbour");
        };
        return new MoleSection(id,side,v,abs(h.stem(side,v)),abs(h.corner(side)),abs(h.tip(side)),end,breadth,wing,cap);
    }
    private static int radius(int x,int z){
        int a=abs(x),b=abs(z);
        return max(max(a,b),(2*(a+b)+2)/3);
    }
    int leg(int x){return radius(x-spine,max(0,v-end));}
    int cross(int x){return radius(max(0,max(light-x,x-corner)),v-end);}
    int cap(int x){
        int dx=x-light,dz=v-end;
        return switch(id){
            case 0 -> dx<0?max(-dx,abs(dz)+(-dx)/2):radius(dx,dz);
            case 3,4,7 -> max(abs(dx),abs(dz));
            case 6 -> max(max(abs(dx),abs(dz)),(abs(dx)+abs(dz)+2)*3/5);
            case 8 -> side<0?max(abs(dx),abs(dz)):(int)ceil(hypot(dx,dz));
            default -> radius(dx,dz);
        };
    }
    int edge(int x){
        int lay=leg(x)-breadth;
        if(id==1&&side<0)lay=min(lay,radius(x-49,v-230)-7);
        if(id==3&&side>0&&v>=155&&v<=205)lay=min(lay,max(60-x,x-68));
        if(id==6&&side<0&&v>=159&&v<=205)
            lay=min(lay,max(59-x,x-(v<=180?73:72)));
        if(id==7&&v>=159&&v<=180)lay=min(lay,max(spine-4-x,x-spine-6));
        return min(min(lay,cross(x)-wing),cap(x)-plinth);
    }
    // Piles below the timber lengths; no rubble skirt in these reaches.
    boolean piles(){return id==3&&side<0||id==7&&v>=181&&v<=end-9&&(v<198||v>=206);}
    int hole(){
        if(id==0&&side<0&&v>=164&&v<=222)return abs(floorMod(v-164,10)-5);
        if(id==3&&side>0&&v>=158&&v<=202)return min(min(abs(v-163),abs(v-180)),abs(v-197));
        return 99;
    }
    int keystone(){return id==0?169+floorDiv(v-164,10)*10:v<172?163:v<189?180:197;}
    boolean batter(int x,int edge){
        if(edge<=0||piles()||hole()<=3)return false;
        int limit=switch(id){case 0,3,7->2;case 2->5;case 5->side<0?5:3;case 6->3;default->4;};
        return edge<=limit&&x>=22&&x<=76;
    }
}
