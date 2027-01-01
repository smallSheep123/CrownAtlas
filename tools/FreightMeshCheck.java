package cn.crownatlas;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import static cn.crownatlas.WindshipRendererMesh.*;
import static java.lang.Math.*;

/** Baked geometry only. No game, renderer, OpenGL context or native assets. */
public final class FreightMeshCheck {
    private static void require(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void inspect(Face[] mesh){
        double x=0,z=0,high=0,low=1;
        for(var face:mesh){
            double n=face.nx()*face.nx()+face.ny()*face.ny()+face.nz()*face.nz();
            require(abs(n-1)<.001&&!face.lit()&&(face.argb()>>>24)==255,"invalid lighting");
            for(var v:new Vertex[]{face.a(),face.b(),face.c(),face.d()}){
                require(v.u()>=0&&v.v()>=0&&v.u()<=1&&v.v()<=1,"invalid sheet coordinate");
                x=max(x,abs(v.x()));z=max(z,abs(v.z()));low=min(low,v.y());high=max(high,v.y());
            }
        }
        require(low==0&&high<=ShipFrame.PARCEL_H&&x<=ShipFrame.PARCEL_U&&z<=ShipFrame.PARCEL_V,
                "floating parcel or mesh outside its collision shape");
        require(x>.26&&z>.19&&high>.4,"undersized parcel");
    }
    public static void main(String[] args){
        int near=0,far=0;
        var shapes=new HashSet<List<Face>>();
        for(var good:Freight.GOODS)for(var cord:Freight.CORDS){
            var bale=new Freight.Bale(1,good,cord,good.cost+3);
            int code=bale.stamp();
            var full=FreightMesh.lot(code,0,false);
            var small=FreightMesh.lot(code,0,true);
            require(full!=null&&small!=null&&small.length<full.length,"missing level of detail");
            for(var batch:new Face[][]{full,small}){
                inspect(batch);
                require(shapes.add(Arrays.asList(batch)),"duplicate good, binding or distance mesh");
                require(batch==FreightMesh.lot(code<<5,1,batch==small),"slot changed geometry or cache");
            }
            near=max(near,full.length);far=max(far,small.length);
        }
        for(var kind:MarchDelivery.Kind.values()){
            var full=FreightMesh.parcel(kind,false);
            var small=FreightMesh.parcel(kind,true);
            require(small.length<full.length,"missing local parcel level of detail");
            for(var batch:new Face[][]{full,small}){
                inspect(batch);
                require(shapes.add(Arrays.asList(batch)),"duplicate local parcel");
                require(batch==FreightMesh.parcel(kind,batch==small),"local parcel not cached");
            }
            near=max(near,full.length);far=max(far,small.length);
        }
        for(int bits=0;bits<1024;bits++)for(int i=0;i<2;i++){
            int id=(bits>>(5*i))&7;
            require((FreightMesh.lot(bits,i,false)!=null)==(id>0&&id<=Freight.GOODS.length),"slot decoding");
        }
        require(ShipFrame.parcelZ(1)-ShipFrame.parcelZ(0)>2*ShipFrame.PARCEL_V,"deck overlap");
        require(near<=210&&far<=72&&FreightMesh.HARNESS.length<=42,"mesh budget");
        // Only the six faces of the dyed blanket may tint the near hull.
        // In particular the next face, the brass edge and the deck are neutral.
        int blue=0;
        for(var f:NEAR){
            int tone=f.tone();
            if(f.argb()==(0xff000000|tone*0x10101))continue;
            require(f.argb()==(0xff000000|(0x35*tone/255<<16)|(0x7b*tone/255<<8)|0xb2*tone/255),
                    "unexpected dye on hull");
            for(var v:new Vertex[]{f.a(),f.b(),f.c(),f.d()})
                require(v.x()>=-3.19f&&v.x()<=-2.21f&&v.z()>=-7.13f&&v.z()<=-5.66f&&
                        v.y()>=.015f&&v.y()<=.033f,"bedroll tint outside berth");
            blue++;
        }
        require(blue==6,"blue blanket missing");
        for(var f:FAR)require(f.argb()==(0xff000000|f.tone()*0x10101),"far hull tint changed");
        System.out.println("FREIGHT_MESH_OK variants="+shapes.size()+" slots=2048 nearMax="+near+
                " farMax="+far+" harness="+FreightMesh.HARNESS.length);
    }
}
