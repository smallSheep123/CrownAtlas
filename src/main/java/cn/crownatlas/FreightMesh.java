package cn.crownatlas;

import static cn.crownatlas.WindshipRendererMesh.*;

/** Paired deck and shoulder cargo. Measures below are in 32nds of a block.
 * Use only the cloth and timber swatches on the trader's own sheet. */
final class FreightMesh {
    private static final UV FLAX=new UV(419,171,56,33),WOOD=new UV(66,450,27,27),
            REED=new UV(66,418,27,27),BARK=new UV(98,418,27,27),GOLD=new UV(34,418,27,27);
    private static final int MILK=0xf1fbff, LINEN=0xdaccbb, TWINE=0xf9dfac,
            INK=0x51495a, HONEY=0xffae52, RUSSET=0xbd805a, WHEAT=0xffedce;
    private final WindshipRendererMesh b=new WindshipRendererMesh();
    private final int cord;
    private final boolean far;
    private FreightMesh(Freight.Cord binding,boolean far){
        this.far=far;
        cord=switch(binding){
            case RED->0xd04132;
            case BLUE->0x397fe7;
            case GREEN->0x39ad76;
        };
    }

    private void block(UV uv,int tint,double x,double y,double z,double dx,double dy,double dz){
        b.dye=tint;
        b.box(uv,(x-dx/2)/32,y/32,(z-dz/2)/32,(x+dx/2)/32,(y+dy)/32,(z+dz/2)/32);
    }
    // A bevelled section. Horizontal rings rotate the same profile into a
    // roll, so windward ends can have their own visible cores and bindings.
    private static P[] ring(double x,double y,double z,double u,double v,boolean roll){
        P[] points=new P[8];
        for(int i=0;i<8;i++){
            double a=switch(i){case 0,5->-.52;case 1,4->.52;case 2,3->1;default->-1;};
            double c=switch(i){case 0,1->-1;case 2,7->-.52;case 3,6->.52;default->1;};
            points[i]=p((x+(roll?0:a*u))/32,(y-(roll?a*u:0))/32,(z+c*v)/32);
        }
        return points;
    }
    private void hoop(UV uv,int tint,P[] low,P[] high,boolean bottom,boolean top){
        b.dye=tint;
        for(int i=0;i<8;i++){
            int j=(i+1)&7;
            b.quad(uv,high[i],high[j],low[j],low[i]);
        }
        if(bottom)for(int i=0;i<3;i++)b.quad(uv,low[i],low[i+1],low[6-i],low[7-i]);
        if(top)for(int i=0;i<3;i++)b.quad(uv,high[7-i],high[6-i],high[i+1],high[i]);
    }
    private static P[] rim(double y,double x,double z){return ring(0,y,0,x,z,false);}
    private void band(double y,double h,double x,double z){
        hoop(FLAX,cord,rim(y,x,z),rim(y+h,x,z),true,true);
        if(!far){
            block(FLAX,cord,.4,y-.4,z,2.1,h+.7,.76);
            block(FLAX,cord,1.6,y-1.2,z,1.15,1.65,.55);
        }
    }
    private void salt(){
        var foot=rim(0,7.1,5.3);var waist=rim(6.4,9.45,6.95);
        var neck=ring(.6,12.7,0,3.3,2.6,false);
        hoop(FLAX,LINEN,foot,waist,true,false);
        hoop(FLAX,MILK,waist,neck,false,false);
        if(far)block(FLAX,MILK,.42,12.6,0,8,3.1,6);
        else{
            hoop(FLAX,0xe4e5e9,neck,ring(-.25,15.65,.24,4.55,3.3,false),false,true);
            block(FLAX,cord,.57,12.18,0,7.98,1.4,6.4);
            for(int i=-1;i<=1;i++)block(FLAX,0xd1c6b2,i*2.24,15.48,.19,.66,.42,5.2);
        }
        band(5.45,2.1,9.67,7.09);
    }
    private void basket(int height){
        var foot=rim(0,7.8,5.4);var top=rim(height,9.18,6.9);
        hoop(REED,WHEAT,foot,top,true,true);
        if(!far){
            for(double y=1;y<height-.6;y+=2){
                double k=(y+.54)/height;
                hoop(WOOD,RUSSET,rim(y,7.94+k*1.38,5.52+k*1.5),rim(y+.54,7.94+k*1.38,5.52+k*1.5),false,false);
            }
            for(int s:new int[]{-1,1})for(int i=-1;i<=1;i++){
                double x=i*3.65;
                double z=s*5.78;
                double a=x-.39,d=x+.39;
                b.dye=0xe1cbac;
                b.quad(REED,p(a/32,.4/32,z/32),p(d/32,.4/32,z/32),
                        p(d/32,height/32,s*7.2/32),p(a/32,height/32,s*7.2/32));
            }
        }
        band(height-1.48,1.58,9.51,7.13);
    }
    private void wicks(){
        basket(6);
        for(int k=-1;k<=1;k++){
            double x=k*5.36,z=k==0?-1.05:1,top=k==0?14.1:k<0?11.3:12.65;
            block(FLAX,k==0?MILK:0xdfdfde,x,5.9,z,4.86,top-5.9,6.46);
            if(!far){
                block(REED,WHEAT,x,top-.42,z,5.25,.97,7.29);
                block(BARK,TWINE,x,top+.52,z,2.2,1.3,2.2);
                for(double h=7.3;h<top-1;h+=1.55)
                    block(FLAX,0xc7b998,x,h,z+3.26,4.71,.42,.24);
            }
        }
        if(!far){
            // A loop of cotton hanging over the basket lip.
            block(FLAX,MILK,-5.36,7.6,5.65,1,1,3.5);
            block(FLAX,MILK,-5.36,2,7.26,1,6.31,.68);
        }
    }
    private void amber(){
        block(WOOD,0xe3c4ae,0,0,0,18.6,6.35,13.72);
        block(BARK,0xffffff,0,6.15,0,17.9,.85,12.05);
        block(WOOD,WHEAT,0,6.22,-6.03,18.6,9.48,2.21);
        if(!far){
            block(BARK,0xe9cfbd,0,7.6,-4.83,15.6,6.81,.55);
            block(REED,0xebad69,0,8.31,-4.48,14.3,5.38,.3);
            for(int s:new int[]{-1,1}){
                block(GOLD,0xffffff,s*6.54,.1,0,1.33,6.6,14.15);
                block(GOLD,0xffe1bd,s*6.54,6.2,-6.03,1.33,9.67,2.72);
            }
        }
        block(FLAX,cord,0,2.8,0,19.03,1.8,14.39);
        block(GOLD,WHEAT,0,3.55,7.06,2.96,3.61,.92);
        if(!far)block(BARK,INK,0,4.08,7.47,1,.95,.27);
        for(int i=-1;i<=1;i++){
            double h=i==0?5.6:i<0?3.37:4.19,x=5.36*i,z=i==0?-.97:1.1;
            block(FLAX,i==0?0xf58916:0xffb82d,x,6.93,z,4.72,h,5.53);
            if(!far){
                block(FLAX,HONEY,x-.35,6.76+h,z,3.01,.94,3.75);
                block(FLAX,0xffed8e,x-.9,5.66+h,z+2.74,1.9,1.03,.26);
            }
        }
    }
    private void candles(){
        block(BARK,TWINE,0,0,0,17.8,1.52,12.67);
        block(REED,0xcab298,0,1.36,0,17.29,4.38,12.05);
        for(int i=0;i<(far?3:6);i++){
            double x=5.56*(i%3-1),z=far?0:i<3?-2.87:2.87;
            double h=switch(i){case 1->14.77;case 0,5->12.11;case 2->13.36;case 4->10;default->9.23;};
            block(FLAX,(i&1)==0?0xffdc87:0xffefa7,x,5.5,z,4.81,h-5.5,far?9.5:4.85);
            block(BARK,INK,x,h-.21,z,.83,1.43,.83);
            if(!far){
                block(FLAX,0xfff3cb,x,h-.66,z,5.04,.71,5.07);
                block(FLAX,0xffe9b9,x+.88,h-2.15,z+2.38,1.01,1.91,.54);
            }
        }
        band(3.94,2.36,9.32,6.95);
    }
    private void canvas(){
        for(int i=-1;i<=1;i++){
            double z=i*3.52,y=i==0?10.52:3.48,r=i==0?4.21:3.48;
            hoop(FLAX,i==0?0xacd8f8:i<0?0xcdb887:0xe5d49f,
                    ring(-9.22,y,z,r,r,true),ring(9.22,y,z,r,r,true),true,true);
            if(!far)for(int side:new int[]{-1,1}){
                block(REED,TWINE,side*9.32,y-2.16,z,.39,4.32,4.32);
                block(BARK,0xbaa88a,side*9.56,y-.97,z,.32,1.94,1.94);
            }
        }
        for(double x:new double[]{-5.6,5.6}){
            hoop(FLAX,cord,ring(x-1.06,7.43,0,7.42,7.38,true),ring(x+1.06,7.43,0,7.42,7.38,true),false,false);
            if(!far)block(FLAX,cord,x,13.7,2.96,2.36,1.84,2.09);
        }
    }
    private void fish(){
        basket(9);
        for(int i=-1;i<=1;i++){
            double x=i*5.04,z=i==0?1.37:-1.22,h=i==0?12.37:11.4;
            block(FLAX,i==0?0x92aca9:0x779caa,x,8.58,z,4.17,h-8.58,6.02);
            if(!far){
                block(FLAX,0xbdd9cc,x-.44,9,z+2.91,2.76,h-9.4,.38);
                block(FLAX,0x5e7980,x,h-.6,z,2.62,2.36,3.11);
                for(int side:new int[]{-1,1})
                    block(FLAX,0x6a9ba4,x+side*1.18,h+1.23,z,1.81,2.31,3.96);
            }else block(FLAX,0x6a9ba4,x,h-.25,z,3.63,3.37,3.96);
        }
    }
    private Face[] provisions(Rations.Kind kind){
        boolean apples=kind==Rations.Kind.APPLE;
        basket(7);
        band(4.9,1.5,9.22,6.92);
        if(apples){
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j+=2){
                double x=i*4.52,z=j*2.15,h=i==0?10.93:10.25;
                block(FLAX,i==j?0xb33725:0xd14e31,x,6.9,z,4.19,h-6.9,3.85);
                if(!far){
                    block(BARK,0x77512d,x,h,z,.54,1,.57);
                    block(FLAX,0x86ac49,x+.87,h+.16,z,1.29,.5,1.55);
                }
            }
        }else{
            for(int i=0;i<3;i++){
                double y=6.88+i*1.71;
                hoop(FLAX,i==1?0xcc873a:0xebb45b,rim(y,7.66,5.34),rim(y+1.7,7.36,5.04),true,true);
            }
            block(FLAX,LINEN,-1,11.93,0,2.44,.4,10.25);
            if(!far)for(int i=0;i<3;i++)block(BARK,RUSSET,2+i*.56,11.98,i*1.67-2,1.73,.26,.61);
        }
        return b.freeze();
    }
    private Face[] dispatch(MarchDelivery.Kind kind){
        if(kind==MarchDelivery.Kind.SEED){
            var belly=rim(7,9.34,6.8);var neck=rim(12.8,4.1,3.2);
            hoop(FLAX,0xc19861,rim(0,7.35,5.2),belly,true,false);
            hoop(FLAX,TWINE,belly,neck,false,false);
            hoop(FLAX,WHEAT,neck,rim(15.4,5.65,4.25),false,true);
            band(5.3,3.1,9.53,7.01);
            if(!far){
                hoop(REED,RUSSET,rim(12.3,4.74,3.73),rim(13.4,4.74,3.73),true,true);
                block(FLAX,0x315b39,0,3.1,6.99,6.4,7.5,.94);
                block(FLAX,WHEAT,0,3.5,7.5,.66,6.5,.18);
                for(int s:new int[]{-1,1})for(int i=0;i<2;i++)
                    block(FLAX,HONEY,s*1.31,5.07+i*1.94,7.5,1.57,1.29,.18);
            }
        }else{
            // Rolled felt or sailcloth, two leather straps and a copper buckle on each.
            hoop(FLAX,cord,ring(-9.1,7.2,0,6.91,6.64,true),ring(9.1,7.2,0,6.91,6.64,true),true,true);
            for(int s:new int[]{-1,1}){
                double x=s*5.6;
                hoop(BARK,0xa67454,ring(x-1,7.2,0,7.2,7.06,true),ring(x+1,7.2,0,7.2,7.06,true),false,false);
                if(!far){
                    double end=s*9.3;
                    hoop(FLAX,LINEN,ring(end-.26,7.2,0,5.7,5.4,true),ring(end+.26,7.2,0,5.7,5.4,true),true,true);
                    block(FLAX,cord,s*9.57,5.18,0,.32,4.04,4.04);
                    block(GOLD,WHEAT,x,5.4,7.08,3.12,3.6,.72);
                    block(BARK,RUSSET,x,6.1,7.43,1.55,2.2,.29);
                }
            }
        }
        return b.freeze();
    }
    private Face[] make(Freight.Good good){
        switch(good){
            case SALT->salt();
            case WICK->wicks();
            case AMBER->amber();
            case CANDLES->candles();
            case CANVAS->canvas();
            case FISH->fish();
        }
        return b.freeze();
    }
    private static Face[] harness(){
        var b=new WindshipRendererMesh();
        for(double x:new double[]{-.13,.13}){
            b.box(BARK,x-.032,-.69,-.014,x+.032,-.013,.024);
            b.box(GOLD,x-.041,-.222,.022,x+.041,-.146,.036);
            b.box(BARK,x-.024,-.201,.035,x+.024,-.169,.041);
        }
        return b.freeze();
    }
    static final Face[] HARNESS=harness();
    private static final Face[][][] LOADS=new Face[2][Freight.GOODS.length*Freight.CORDS.length][];
    static{
        for(int lod=0;lod<2;lod++)for(var kind:Freight.GOODS)for(var cord:Freight.CORDS)
            LOADS[lod][kind.ordinal()*Freight.CORDS.length+cord.ordinal()]=new FreightMesh(cord,lod==1).make(kind);
    }
    private static final Face[][][] MEALS=new Face[2][2][];
    static{
        for(int lod=0;lod<2;lod++)for(var kind:Rations.Kind.values())
            MEALS[lod][kind.ordinal()]=new FreightMesh(kind==Rations.Kind.APPLE?Freight.Cord.GREEN:Freight.Cord.RED,lod==1).provisions(kind);
    }
    static Face[] meal(Rations.Kind kind,boolean far){return MEALS[far?1:0][kind.ordinal()];}
    private static final Face[][][] PARCELS=new Face[2][MarchDelivery.Kind.values().length][];
    static{
        for(int lod=0;lod<2;lod++)for(var kind:MarchDelivery.Kind.values())
            PARCELS[lod][kind.ordinal()]=new FreightMesh(switch(kind){
                case SEED->Freight.Cord.GREEN;case PAD->Freight.Cord.RED;case CANVAS->Freight.Cord.BLUE;
            },lod==1).dispatch(kind);
    }
    static Face[] parcel(MarchDelivery.Kind kind,boolean far){return PARCELS[far?1:0][kind.ordinal()];}
    static Face[] lot(int stamp,int slot,boolean far){
        var kind=Freight.kind(stamp,slot);
        return kind==null?null:LOADS[far?1:0][kind.ordinal()*Freight.CORDS.length+Freight.cord(stamp,slot).ordinal()];
    }
}
