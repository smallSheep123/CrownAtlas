package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The sailmaker's cog, drying a partly gathered course at the lake berth.
 * x,z are the hull centre. Only the mast heel touches the deck, one frame
 * beyond the three planks kept clear for boarding. */
final class PortSail {
    private PortSail(){}

    private static final int YARD=89;
    // The shoreward clew is hauled in. Two gathers break the hanging edge.
    private static final int[] FALL={4,6,8,9,10,10,9,8,9,9,8,6,5,5,3};

    // Brace the yard a little across the hull, presenting it to the approach.
    private static int brace(int i){
        return Integer.signum(i)*((abs(i)+1)/4);
    }
    private static int fold(int i,int j){
        int n=FALL[i+7],depth=i>=4||i<=-6?1:i==-1?2:3;
        return brace(i)-(int)round(depth*4.0*j*(n-j)/(n*n));
    }

    static void hang(Port b,int x,int z){
        if(b.variant!=0||!b.near(x,z-5,8,5))return;
        int mast=z-4,spar=mast-1;
        b.set(x,67,mast,DARK_OAK_LOG);
        b.post(x,mast,68,YARD-2,STRIPPED_SPRUCE_LOG);
        b.post(x,mast,YARD,YARD+3,STRIPPED_SPRUCE_LOG);
        b.set(x,YARD+4,mast,WAXED_EXPOSED_CUT_COPPER_SLAB);
        b.beam(x-1,YARD-1,mast,x+1,STRIPPED_DARK_OAK_LOG);
        b.set(x,YARD+1,spar,WAXED_EXPOSED_CUT_COPPER);
        for(int i=-8;i<=8;i++){
            int u=x+i,v=spar+brace(i);
            if(i>-8&&brace(i)!=brace(i-1))
                b.set(u,YARD,v-1,b.axis(STRIPPED_SPRUCE_LOG,false));
            b.set(u,YARD,v,b.axis(abs(i)==8?SPRUCE_LOG:STRIPPED_SPRUCE_LOG,true));
            if(abs(i)==8){
                b.set(u,YARD-1,v,CHAIN);
                continue;
            }
            int last=v,n=FALL[i+7];
            for(int j=1;j<=n;j++){
                int k=spar+fold(i,j);
                // Join each pleat both up the cloth and across the oblique
                // spar. A cut through a chunk boundary has the same folds.
                int seam=i>-7&&FALL[i+6]>=j?spar+fold(i-1,j):k;
                var cloth=j==n||abs(i)==7?LIGHT_GRAY_WOOL:
                        (i==-1||i==4)&&j>=3?WHITE_CONCRETE:WHITE_WOOL;
                b.box(u,YARD-j,min(last,min(k,seam)),u,YARD-j,max(last,max(k,seam)),cloth);
                last=k;
            }
        }
    }
}
