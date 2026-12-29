package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Stonework below a surveyed deck. All blocks are confined to one road
 * column, below the cap beam and above the undisturbed riverbed or rock.
 * The boat channel and both of its shoulders are reserved by Surface. */
final class Viaduct {
    private Viaduct(){}

    private enum Span {
        PATH(18,1,3,10),
        BANK(18,2,3,7),
        RIVER(27,2,4,14),
        GORGE(54,4,6,35);
        final int pitch,shaft,spring;
        final int[] depth,ring;
        Span(int pitch,int shaft,int crown,int drop){
            this.pitch=pitch;this.shaft=shaft;
            depth=new int[pitch/2+1];ring=new int[depth.length];
            double half=pitch*.5;
            for(int d=shaft+1;d<depth.length;d++){
                double u=(half-d)/(half-shaft);
                double curve=1-sqrt(max(0,1-u*u));
                if(pitch==54)curve=.72*curve+.28*u;
                depth[d]=crown+(int)round(drop*curve);
                // Wider voussoirs in the steep last courses of the vault.
                ring[d]=pitch==54?2+(int)(u*4):1+(int)(u*2);
            }
            // The last exposed block of the rounded profile fixes
            // the level at which the stone arch meets the pier.
            spring=depth[shaft+1]+1;
        }
        static Span at(int level){
            int aboveWater=level-Relief.SEA;
            return aboveWater>=60?GORGE:aboveWater>=19?RIVER:BANK;
        }
    }

    // All three road pitches divide a 54 m interval and meet at its ends.
    // Use the surveyed grade at the interval centre to pick one layout,
    // even when the left and right edges of the road straddle a cliff.
    private static int level(Atlas.Cell c,int x,int z,int station){
        double best=Double.POSITIVE_INFINITY,nearest=Double.POSITIVE_INFINITY,y=c.y();
        var roads=Atlas.tile(x,z).roads;
        for(int i=0;i<roads.size();i++){
            var line=roads.get(i);
            if(line.type()!=c.route()||line.len()<=0)continue;
            // A last, partial interval by a gate takes its level at the
            // road endpoint. Prefer the exact station wherever it exists.
            double run=station-line.offset(),miss=max(0,max(-run,run-line.len()));
            if(miss>28||miss>nearest)continue;
            double f=max(0,min(1,run/line.len())),dist=line.distanceSq(x,z,f);
            if(dist>35*35)continue;
            double height=line.level(f);
            if((miss<nearest||dist<best)&&abs(height-c.y())<8){
                nearest=miss;
                best=dist;
                y=height;
            }
        }
        return (int)floor(y);
    }

    static void build(Painter p,Atlas.Cell c,int x,int z,double along,double across,boolean narrow){
        int floor=c.bed()+1,deck=c.y(),cap=deck-2;
        if(deck-floor<12)return;
        int station=(int)floor(along+.5);
        int mid=station-floorMod(station,54)+27;
        Span bay=narrow?Span.PATH:Span.at(level(c,x,z,mid));
        int phase=floorMod(station,bay.pitch);
        int d=min(phase,bay.pitch-phase),r=bay.shaft;
        boolean high=bay==Span.GORGE;
        // On sloping bridges keep the pier's capital and string courses
        // horizontal, but follow the grade of the cap beam above them.
        int axis=station+(phase*2<=bay.pitch?-d:d);
        int seat=narrow||d>r+4?deck:max(deck-2,min(deck+2,level(c,x,z,axis)));
        int spring=seat-bay.spring;
        boolean face=across>=(narrow?1:Routes.WIDTH[c.route()]-.99);
        boolean red=c.district()==7, pale=c.district()==10||red;
        Block stone=red?RED_SANDSTONE:pale?SANDSTONE:STONE_BRICKS;
        Block cut=red?CUT_RED_SANDSTONE:pale?CUT_SANDSTONE:POLISHED_ANDESITE;
        Block ring=pale?SMOOTH_SANDSTONE:SMOOTH_STONE;
        Block shadow=pale?BRICKS:ANDESITE;
        Block plinth=pale?POLISHED_ANDESITE:DEEPSLATE_BRICKS;

        if(d<=r){
            // An arched light pierces the spandrel over the central rib of
            // the great piers. Both side legs still bear from bed to cap.
            int top=cap;
            if(high&&d<=2&&seat>=Relief.SEA+68&&seat-floor>=20){
                int opening=seat-7-d*d/2;
                p.solid(x,opening,cap,z,stone);
                if(face){
                    p.set(x,opening,z,ring);
                    p.set(x,opening+1,z,cut);
                }
                top=seat-17;
            }
            Block ashlar=face&&(d==r||high&&d<=1)?cut:stone;
            p.solid(x,floor,top,z,ashlar);
            if(face){
                p.set(x,cap,z,shadow);
                if(top!=cap)p.set(x,top,z,ring);
                if(spring>=floor){
                    p.set(x,spring,z,ring);
                    p.set(x,spring+1,z,cut);
                    if(d==0)p.set(x,spring+2,z,CHISELED_STONE_BRICKS);
                }
            }
            foot(p,c,x,z,floor,min(top,spring-1),d==r,plinth);
        }else{
            // The pointed upper vault keeps most of the gorge open. Stop
            // the lower segmental arches short of the waterline.
            int under=deck-bay.depth[d];
            if(c.water())under=max(under,Relief.SEA+5);
            if(under<=cap){
                p.solid(x,max(floor,under),cap,z,stone);
                if(under>=floor){
                    if(face){
                        int end=under+bay.ring[d];
                        p.solid(x,under,min(cap,end),z,ring);
                        if(end+1<cap)p.set(x,end+1,z,cut);
                        if(d==bay.pitch/2)p.set(x,under,z,CHISELED_STONE_BRICKS);
                    }else p.set(x,under,z,cut);
                }
                if(face)p.set(x,cap,z,shadow);
            }

            // A series of set-backs beginning on rock. The last, broadest
            // one is needed only where the ground falls more than 96 m.
            int excess=d-r;
            if(high&&excess<=4){
                int shoulder=spring-7-(excess-1)*19;
                if(shoulder>=floor){
                    p.solid(x,floor,shoulder,z,face?cut:stone);
                    p.set(x,shoulder,z,ring);
                    foot(p,c,x,z,floor,shoulder-1,true,plinth);
                }
            }else if(!high&&excess<=2&&spring-floor>=6){
                int shoulder=floor+(spring-floor)/3;
                if(c.water())shoulder=min(shoulder,Relief.SEA+4);
                if(excess==2)shoulder-=3;
                if(shoulder>floor){
                    p.solid(x,floor,shoulder,z,plinth);
                    p.set(x,shoulder,z,excess==1?SMOOTH_STONE:POLISHED_ANDESITE);
                }
            }
        }
        if(high&&face&&d<=r+3&&spring-45>floor){
            p.set(x,spring-45,z,shadow);
            p.set(x,spring-44,z,cut);
        }
        // Return the dressed shoulder into the bank at the shallow end.
        // Do not retain a solid bank below the waterline.
        if(!c.water()&&deck-floor<17){
            int h=17-(deck-floor),ledge=min(cap-1,floor+2*h);
            p.solid(x,floor,ledge,z,cut);
            if(face)p.set(x,ledge,z,ring);
        }
        // A short shelf beneath the regular parapet posts, independent
        // of the bay width. Never lower the soffit into an open channel.
        if(face&&!narrow&&((int)along)%9==0&&(!c.water()||cap>=Relief.SEA+6)){
            p.set(x,cap,z,cut);
            p.set(x,cap-1,z,ring);
        }
    }

    /** The plinth rises above the water. A buried dark first course is
     * invisible from the banks, particularly against red sandstone walls. */
    private static void foot(Painter p,Atlas.Cell c,int x,int z,int floor,int top,boolean edge,Block plinth){
        if(top<=floor)return;
        int base=min(top,c.water()?Relief.SEA+4:floor+3);
        p.solid(x,floor,base,z,edge?DEEPSLATE_BRICKS:plinth);
        if(base>floor)p.set(x,base,z,SMOOTH_STONE);
    }
}
