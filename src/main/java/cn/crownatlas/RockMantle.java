package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Mineral colours on the real, exposed surface. No additional terrain field,
 * no decoration above the surface. Work in world space at each exposed Y so
 * the top of a tilted seam meets the side visible from the next column.
 */
final class RockMantle {
    private RockMantle(){}
    private static boolean sheltered(Atlas.Cell c){
        return c.reserved()||c.span()||c.quay()||c.spur()||c.road()||c.water();
    }
    private static double level(Atlas.Cell c){return c.y()+c.grade();}

    // Called only between stone fill and water/road construction. A false
    // result keeps the original cover AND the original three layers below it.
    static boolean paint(Painter p,Atlas.Cell c,int x,int z,Block top){
        int y=c.bed();
        if(y<86||c.dist()<9||sheltered(c))return false;
        boolean dry=c.district()==7,cold=c.district()==3;
        if(!dry&&!cold&&top!=STONE&&top!=TUFF&&top!=ANDESITE)return false;
        var n=p.cell(x,z-1);var s=p.cell(x,z+1);
        var w=p.cell(x-1,z);var e=p.cell(x+1,z);
        if(sheltered(n)||sheltered(s)||sheltered(w)||sheltered(e))return false;

        // Unrounded differences distinguish a sheltered hollow from a convex
        // shoulder without using the visible, one-metre voxel courses.
        double a=level(n),b=level(s),u=level(w),v=level(e);
        double h=y+c.grade(),dx=(v-u)*.5,dz=(b-a)*.5;
        double dip=sqrt(dx*dx+dz*dz);
        double hollow=(a+b+u+v)*.25-h;
        double toe=min(min(a,b),min(u,v));
        double drop=h-toe;
        if(!cold&&!(dry&&y>=150)&&dip<.20&&drop<.35&&abs(hollow)<.09)return false;

        double warp=warp(x,y,z);
        Block cap=null;
        if(cold){
            // Keep the surveyed snow district. Pare back existing snow on
            // exposed ledges, leaving a short limestone fringe in the lee.
            double lee=(.27*dz-.13*dx)/(1+dip);
            double depth=.54+.14*clamp((y-220)/100.)+lee+.013*warp-dip;
            if(top==SNOW_BLOCK||top==CALCITE){
                // A single flat voxel midway down a chute has no shelf to
                // hold a drift. Test the four corners of the same halo.
                double nw=level(p.cell(x-1,z-1)),ne=level(p.cell(x+1,z-1));
                double sw=level(p.cell(x-1,z+1)),se=level(p.cell(x+1,z+1));
                double bend=max(abs(a+b-2*h),abs(u+v-2*h));
                bend=max(bend,.5*max(abs(nw+se-2*h),abs(ne+sw-2*h)));
                depth-=1.45*max(0,bend-.10)-.65*hollow+.24*max(0,drop-dip);
                if(depth>.04)return false;
                if(depth>-.03)cap=CALCITE;
                else if(depth>-.18)cap=CLAY;
            }else if(depth>.015&&warp>0&&dip<.80)cap=CLAY;
        }else if(dip<.94&&drop<1.15&&hollow>-.11){
            // The inside of the bend at a cliff foot collects broken rock.
            // Damp pockets below the tree line support the normal Woodland
            // understorey. Grass and ferns are left to its existing pass.
            double pocket=noise(1787,x+.52*z,z-.34*y,7)+.31*noise(1791,x,z,3);
            double debris=pocket+.62*min(.45,hollow)-.45*dip;
            if(dry){
                if(debris>.43)cap=TERRACOTTA;
            }else if(debris>.39)cap=GRAVEL;
            else if(y<187&&pocket<-.42&&dip<.76){
                cap=y>180||pocket>-.64||dip>.59?MOSS_BLOCK:
                    c.district()==2||c.district()==6?PODZOL:GRASS_BLOCK;
            }
        }

        // High red beds interlock with grey rock across the climatic line.
        // Probe the existing district below the snow only for mineral colour.
        // Snow cover, biome assignment and woodland keep their original mask.
        if(dry&&y>=150||cold&&y<=252&&district(x,z,150)==7){
            double contact=198+25*noise(534,x,z,227)+1.12*warp
                +17*noise(1801,x+.48*z,z-.21*x,22)+6*noise(1807,x,z,7);
            dry=h<contact;
            if(!dry&&cap==TERRACOTTA)cap=null;
            if(cap==null&&abs(h-contact)<6){
                double seam=(h-contact)+2.7*noise(1813,x+.58*y,z-.36*x,5);
                if(abs(seam)<4)cap=seam<0?TERRACOTTA:TUFF;
            }
        }

        // A damp hollow and its two flanks keep different colours even
        // under a high sun. Base the stain on actual concavity, not a
        // height band. Deep fissures occupy only the narrowest joints.
        if(cap==null&&!dry&&dip>.65&&hollow>.022){
            double wet=hollow+.024*noise(1857,x+.22*y,z-.31*y,9)-.009*dip;
            if(wet>.139)cap=COBBLED_DEEPSLATE;
            else if(wet>.034)cap=TUFF;
        }

        // Down to and including the neighbouring top course. A bank cut
        // can reveal a fraction of this course. Leave buried stone alone.
        int exposed=max(0,min(9,y-(int)floor(toe)));
        if(exposed<3)p.solid(x,y-3,y-exposed-1,z,dry?RED_SANDSTONE:STONE);
        for(int i=1;i<=exposed;i++)p.solid(x,y-i,y-i,z,stratum(x,y-i,z,warp,dry));
        p.solid(x,y,y,z,cap==null?stratum(x,y,z,warp,dry):cap);
        return true;
    }

    // A lofty bridge is two surfaces. Read only the riverbed from either
    // bank, even if the neighbouring column carries a road high overhead.
    // Preserve the throat of the arch, the survey and every deck component.
    static boolean cut(Painter p,Atlas.Cell c,int x,int z){
        int y=c.bed();
        if(y<=SEA+1||c.quay()||c.reserved()&&!c.span())return false;
        if(c.span()){
            if(c.y()-y<6)return false;
        }else if(c.road()||c.spur()||c.dist()>12)return false;
        int n=p.cell(x,z-1).bed(),s=p.cell(x,z+1).bed();
        int w=p.cell(x-1,z).bed(),e=p.cell(x+1,z).bed();
        int toe=min(min(n,s),min(w,e));
        int drop=y-toe, rise=max(max(n,s),max(w,e))-y;
        if(drop<3&&rise<3&&max(abs(n-s),abs(w-e))<4)return false;
        double warp=warp(x,y,z);
        boolean dry=c.district()==7;
        // Keep a thin cap on ledges. Repaint the vertical face right down
        // to its foot so that a deep cleft does not turn into a grey panel.
        int depth=max(3,min(72,drop));
        for(int k=y-depth;k<=y;k++)
            p.solid(x,k,k,z,stratum(x,k,z,warp,dry));
        return true;
    }

    private static double warp(int x,int y,int z){
        return 8*noise(1751,x-.31*z,z+.16*y,42)
             +2.4*noise(1753,x+.43*y,z+.31*x,9);
    }

    // Bedding runs obliquely through the hill. Narrower cross-cutting joints
    // are neither periodic nor parallel to the contours. Colour variation
    // is geological rather than a random substitution on every block.
    private static Block stratum(int x,int y,int z,double warp,boolean dry){
        double bed=noise(1759,.34*x+.62*z+.82*y+warp,.32*z-.18*x+.15*y,10);
        double joint=noise(1763,.61*x-.76*z-.42*y+.83*warp,.18*x+.15*z+.09*y,6);
        double grain=noise(1769,x+.28*y,z-.45*y,3);
        bed+=.22*grain;
        joint+=.15*grain;
        if(dry){
            if(joint<-.68&&abs(bed)<.19)return ORANGE_TERRACOTTA;
            if(joint<-.45||bed<-.27)return TERRACOTTA;
            return bed>.34?ORANGE_TERRACOTTA:RED_SANDSTONE;
        }
        if(joint<-.65&&abs(bed)<.27)return COBBLED_DEEPSLATE;
        if(joint<-.43||bed<-.29)return TUFF;
        if(bed>.27||joint>.47)return ANDESITE;
        return STONE;
    }
}
