package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Masonry and roof sections used by the fifteen provincial main gates.
 * Ordinates are relative to the patrol deck. Positive x is the higher
 * shoulder of the approach, positive z faces the country. */
abstract class FortGateWorks {
    static final int[] SIDES={-1,1};
    final Fortifications f;
    final PalacePlan place;
    final FortMasonry m;
    final int sign,x1,x2;
    FortGateWorks(Fortifications f){
        this.f=f;
        place=PalacePlan.of(f.city);
        m=f.m;
        int tilt=f.datum(24)-f.datum(-24);
        sign=tilt==0?(f.shift>0?-1:1):Integer.signum(tilt);
        x1=sign>0?f.left:-f.right;
        x2=sign>0?f.right:-f.left;
    }

    void b(int x,int y,int z,Block block){f.b(x*sign,y+f.h,z,block);}
    void post(int x,int z,int bottom,int top,Block block){f.post(x*sign,z,bottom+f.h,top+f.h,block);}
    void box(int x,int y,int z,int i,int j,int k,Block block){f.box(sign*x,y+f.h,z,sign*i,j+f.h,k,block);}
    void light(int x,int z,int height,int anchor){f.light(x*sign,z,f.h+height,f.h+anchor);}
    void flag(int x,int z,int level,int dir){f.standard(x*sign,z,f.h+level,sign*dir);}
    void beam(int x,int y,int z,int end){
        for(int i=max(x1,min(x,end));i<=min(x2,max(x,end));i++)f.b(sign*i,f.h+y,z,f.beam);
    }
    void timber(int x,int y,int z,int end){
        for(int i=max(f.lo,min(z,end));i<=min(f.hi,max(z,end));i++)f.b(sign*x,f.h+y,i,f.rafter);
    }
    // The pedestal of a tower reaches farther out than a gate arch. These
    // returns make a stepped or chamfered footprint, without adding a pad.
    private int projection(int x){
        int a=abs(x);
        return switch(place){
            case SALT -> x>10?11:x< -11?5:8;
            case SHIP -> 6+max(0,6-abs(a-14));
            case AMBER -> max(5,11-max(0,a-5));
            case REFUGE -> x>=11?min(12,16-abs(x-17)):6;
            case ASSAY -> a<=10?10:a>18?8:12-a%5;
            case ABBEY -> max(5,11-max(0,a-8));
            case CLOTH -> x>9?10:x< -10?7:5;
            case SHEAF -> a<=7?10:a<17?8:6;
            case LIBRARY -> a>19?11:a>13?9:7;
            case GARRISON -> (x<=8?9:13)-max(0,a-21);
            case CARAVAN -> x>9?11:x< -12?7:9;
            case APIARY -> max(5,11-max(0,min(a,abs(a-14))-2));
            case EXCHANGE -> a<=9?10:8;
            case STARS -> x< -9?min(12,16-abs(x+16)):8;
            case SIGNAL -> x>9?12-max(0,abs(x-16)-4):6;
        };
    }
    private int drop(int a){
        return switch(place){
            case SALT -> 6+a*a/12;
            case SHIP -> 5+a;
            case AMBER -> 7+max(0,a-3);
            case REFUGE -> 4+(a*5)/4;
            case ASSAY -> 7+max(0,2*a-11);
            case ABBEY -> 3+a+(a>3?1:0);
            case CLOTH -> 7+max(0,a-5);
            case SHEAF -> 6+a/3+max(0,a-4);
            case LIBRARY -> 4+a*a/8;
            case GARRISON -> 8+max(0,a-3);
            case CARAVAN -> 4+max(0,a-2)+(a>=6?2:0);
            case APIARY -> 5+max(0,a-2);
            case EXCHANGE -> 5+a*a/10;
            case STARS -> 3+(a*4)/3;
            case SIGNAL -> 6+a*a/7;
        };
    }
    private Block dress(int a){
        return switch(m){
            case GRAIN,FROST,RIVER -> a%3==0?m.trim:m.post;
            case FIR -> a%3==0?m.tile:m.trim;
            case SAND -> (a&1)==0?m.trim:SMOOTH_SANDSTONE;
            case IRON -> (a&3)==0?WAXED_CUT_COPPER:m.tile;
            default -> a%3==0?BRICKS:m.trim;
        };
    }
    /** Each pier and opening is drawn by the worker that owns its column.
     * Width is the distance from the centre to one jamb. */
    void foundation(int left,int right,int width,int back){
        for(int x=x1;x<=x2;x++){
            int u=x*sign,a=abs(x),deck=f.deck(u);
            if(x<left||x>right){
                for(int z=f.lo;z<=f.hi;z++)FortRampart.curtain(f,u,z,deck);
                continue;
            }
            int front=projection(x);
            boolean lane=place==PalacePlan.EXCHANGE&&abs(x+17)<=2;
            boolean open=a<width||lane;
            int member=lane?abs(x+17):a;
            for(int z=max(f.lo,back-1);z<=min(f.hi,front+1);z++){
                int g=f.ground(u,z)-f.h;
                boolean rim=z==back-1||z==front+1,face=z==back||z==front;
                if(open){
                    int depth=lane?14+2*member:drop(a);
                    int minGap=lane?8:a<=3?14:11;
                    int arch=min(-3,max(g+minGap,-depth));
                    if(rim){
                        post(x,z,arch,arch+1,dress(member));
                        b(x,arch+2,z,member==0?m.carving:m.trim);
                        continue;
                    }
                    boolean rib=face||z==0||z==front-3;
                    post(x,z,arch+(rib?0:1),-1,m.gallery()?m.boards:m.stone);
                    if(rib){
                        b(x,arch,z,member==0?m.carving:dress(member));
                        b(x,arch+1,z,m.trim);
                    }
                    if(!lane&&a==4&&(z==back+2||z==front-2))light(x,z,max(g+11,arch-3),arch);
                    if((place==PalacePlan.ASSAY||place==PalacePlan.GARRISON)&&z==front-1){
                        int end=max(g+minGap,arch-3+(a&1));
                        post(x,z,end,arch,IRON_BARS);
                    }
                }else{
                    boolean jamb=a==width||place==PalacePlan.EXCHANGE&&abs(x+17)==3;
                    boolean frame=jamb||a==width+1||x==left||x==right;
                    if(rim){
                        if(frame){
                            post(x,z,g,-2,m.field);
                            post(x,z,g+3,-4,m.gallery()||m==FortMasonry.GRAIN?m.post:m.trim);
                            b(x,g+4,z,m.carving);
                            b(x,-5,z,m.carving);
                        }
                        continue;
                    }
                    boolean wall=face||jamb||x==left||x==right;
                    if(wall)f.facing(u,z,g+f.h,f.h-1);
                    else post(x,z,g+1,-1,m.stone);
                    if(face||jamb){
                        b(x,g+2,z,m.field);
                        b(x,-3,z,m.trim);
                        if(jamb&&z==0)post(x,z,g+4,g+5,SHROOMLIGHT);
                        if(face&&a%5==2&&!jamb){
                            post(x,z,-13,-8,IRON_BARS);
                            b(x,-7,z,m.carving);
                            b(x,-14,z,m.trim);
                        }
                    }
                }
                b(x,0,z,m.trim);
                if(face)b(x,1,z,m.stone);
            }
        }
    }
    /** A hanging field sign. The rail and the cloth share one depth. */
    void arms(int x,int z,int top){
        beam(x-2,top,z,x+2);
        for(int i=-2;i<=2;i++)for(int j=0;j<10-abs(i);j++)b(x+i,top-1-j,z,f.device(i,j));
    }

    // Hall walls admit the cross-wall patrol at the ends. An upper floor
    // can start above a completely open gallery.
    void hall(int x,int half,int back,int front,int floor,int top,Block wall,Block pier,Block pane){
        box(x-half,floor,back,x+half,floor,front,m.boards);
        box(x-half,top,back,x+half,top,front,m.boards);
        for(int i=max(x1,x-half);i<=min(x2,x+half);i++)
            for(int z=max(f.lo,back);z<=min(f.hi,front);z++){
                boolean ends=abs(i-x)==half,face=z==back||z==front;
                if(!ends&&!face)continue;
                int low=floor==0&&abs(z)<=3?6:floor+1;
                int t=face?i-x+half:z-back;
                boolean stud=ends&&face||t%4==0;
                post(i,z,low,top-1,stud?pier:wall);
                if(!stud&&t%4!=3){
                    for(int y=floor+3;y+2<top;y+=7)post(i,z,max(y,low),min(top-2,y+3),pane);
                }
                b(i,top,z,pier);
            }
    }

    /** Gable with an exposed front truss and one-block eaves. */
    int gable(int x,int half,int back,int front,int floor,int rise,Block cover){
        for(int i=max(x1,x-half-1);i<=min(x2,x+half+1);i++){
            int a=abs(i-x),y=floor+1+(half+1-a)*rise/(half+1);
            if(a<=half){
                for(int z:new int[]{back,front}){
                    post(i,z,floor+1,y-1,a==0||a==half?m.post:m.boards);
                    if(a<=half/2&&a%3==1)post(i,z,floor+2,y-3,IRON_BARS);
                    post(i,z+Integer.signum(z),y-2,y-1,m.post);
                }
            }
            int depth=max(2,1+rise/half);
            box(i,y-depth+1,back-1,i,y,front+1,cover);
        }
        return floor+1+rise;
    }

    /** Corbelled octagonal lantern, bell chamber or projecting guard box. */
    void lantern(int x,int z,int radius,int floor,int top,Block frame,Block panel){
        for(int i=max(x1,x-radius);i<=min(x2,x+radius);i++)
            for(int j=max(f.lo,z-radius);j<=min(f.hi,z+radius);j++){
                int a=abs(i-x),b=abs(j-z);
                int ring=max(max(a,b),a+b-radius/2);
                if(ring>radius)continue;
                b(i,floor,j,m.trim);b(i,top,j,m.trim);
                if(ring==radius){
                    boolean pier=a==0||b==0||a==radius&&b==radius/2||b==radius&&a==radius/2;
                    int start=floor==0&&abs(j)<=3?6:floor+1;
                    post(i,j,start,top-1,pier?frame:panel);
                    if(!pier&&start<top)b(i,start,j,frame);
                }
            }
    }

    int spire(int x,int z,int r,int base,int rise,Block tile){
        for(int i=max(x1,x-r);i<=min(x2,x+r);i++)
            for(int j=max(f.lo,z-r);j<=min(f.hi,z+r);j++){
                int a=abs(i-x),d=abs(j-z);
                int k=max(max(a,d),a+d-r/2);
                if(k>r)continue;
                int h=base+2+(r-k)*rise/r;
                post(i,j,max(base+1,h-1-(rise+r-1)/r),h,k==r?m.trim:tile);
            }
        return base+2+rise;
    }

    /** A row of real openings, with a rib on the outer face of the wall. */
    void arcade(int left,int z,int floor,int bays,int pitch,int crown,Block stone){
        for(int i=0;i<=bays*pitch;i++){
            int x=left+i,u=i%pitch;
            int rise=min(u,pitch-u);
            if(u==0){
                post(x,z,floor+1,crown,stone);
                b(x,crown-pitch/2,z,m.carving);
                b(x,floor+2,z,m.trim);
            }else{
                int neck=crown-pitch/2+rise-1;
                post(x,z,neck,crown,m.trim);
                b(x,neck,z+Integer.signum(z),rise==pitch/2?m.carving:stone);
            }
        }
    }
    void merlons(int left,int right,int z,int deck){
        for(int x=left;x<=right;x++){
            post(x,z,deck+1,deck+(floorMod(x,4)<2?3:1),m.stone);
            if(floorMod(x,4)<2)b(x,deck+4,z,m.trim);
        }
    }
}
