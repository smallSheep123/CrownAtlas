package cn.crownatlas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.WetRoad.*;
import static cn.crownatlas.Routes.*;

/** Offline; uses the real surveyed road field and the shipped OBJ meshes.
 * No game bootstrap, world, temporary save or graphics context is needed. */
public final class WetRoadCheck {
    private WetRoadCheck(){}
    private static void require(boolean ok,String label){if(!ok)throw new AssertionError(label);}

    private static void masks(){
        require(wet(0,0)==0&&wet(0,.2f)==0,"dry and drizzle threshold");
        float w=0;
        for(int t=0;t<64;t++){
            float next=wet(w,1);
            require(next>w&&next<=1&&poolStrength(next)>=poolStrength(w),"wetting");
            w=next;
        }
        require(w==1&&poolStrength(w)==1,"saturation");
        int gone=0,dry=0;
        for(int t=1;t<=640;t++){
            float next=wet(w,0);
            require(next<=w&&next>=0,"drying");
            if(poolStrength(next)==0&&gone==0)gone=t;
            if(next==0&&dry==0)dry=t;
            w=next;
        }
        require(gone>=330&&gone<=340&&dry>=599&&dry<=601,"water drains before stone");
        require(wet(.4f,.87f)>.4f,"new shower");
        for(int i=0;i<=180;i++)require(attenuation(i,169)>=attenuation(i+1,169),"distance");
        require(attenuation(169,169)==0&&attenuation(0,169)==1,"visibility bounds");
        for(boolean half:new boolean[]{true,false}){
            Road r=new Road(0,0,85,half,RoadWear.PACKED_MUD,65,null);
            require(height(r,85,false,true)&&height(r,85,false,false)!=half,"base and low cut");
            require(height(r,86,true,false)==half&&!height(r,86,false,false),"raised course requires floor");
            require(!height(r,86,true,true)&&!height(r,84,true,false)&&!height(r,87,true,false),"cover rejection");
        }
        require(!new Top(-.25f,.5f,0,.5f).valid()&&!new Top(1,0,2,1).valid(),"invalid cut");
        require(SLAB.y(4)==.5f&&BLOCK.y(4)==1&&SLAB.flat()&&BLOCK.flat(),"slab and block top");
        System.out.printf("weather pool_disappears=%dt dry=%dt%n",gone,dry);
    }

    private static BufferedReader obj(int code) throws IOException{
        String path="assets/crownatlas/models/block/street/"+code+".obj";
        InputStream in=WetRoadCheck.class.getResourceAsStream("/"+path);
        if(in==null)in=Files.newInputStream(Path.of("src/main/resources",path));
        return new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
    }
    private static void meshes() throws IOException{
        int n=28,triangles=0;
        for(int band=0;band<=1;band++)for(int trits=1;trits<80;trits++){
            int mask=0;
            boolean soft=false;
            float[] y=new float[4];
            for(int i=0,f=1;i<4;i++,f*=3){
                int drop=trits/f%3;
                if(drop==1)soft=true;
                if(drop==2)mask|=1<<i;
                y[i]=(band+1)*.5f-drop*.25f;
            }
            int code=soft?++n:14*band+mask;
            Top top=new Top(y[0],y[1],y[2],y[3]);
            require(top.valid()&&top.flat()==(trits==40),"mesh bounds "+code);
            int found=0;
            try(var reader=obj(code)){
                String line;
                List<float[]> vertices=new ArrayList<>();
                while((line=reader.readLine())!=null){
                    if(line.startsWith("v ")){
                        String[] v=line.split(" ");
                        vertices.add(new float[]{Float.parseFloat(v[1]),Float.parseFloat(v[2]),Float.parseFloat(v[3])});
                    }else if(line.startsWith("f ")){
                        int end=vertices.size();
                        if(end<3)continue;
                        var centre=vertices.get(end-2);
                        if(centre[0]!=.5f||centre[2]!=.5f)continue;
                        int j=(found+1)&3;
                        var first=vertices.get(end-3);
                        var last=vertices.get(end-1);
                        require(first[1]==top.y(found)&&centre[1]==top.y(4)&&last[1]==top.y(j),"height "+code);
                        require(first[0]==((found==1||found==2)?1:0)&&first[2]==(found>=2?1:0)
                                &&last[0]==((j==1||j==2)?1:0)&&last[2]==(j>=2?1:0),"corner order "+code);
                        found++;triangles++;
                    }
                }
            }
            require(found==4,"complete fan "+code);
        }
        require(n==158&&triangles==632,"street catalogue");
        System.out.println("shapes=158 top_triangles="+triangles);
    }

    private static int half(Atlas.Cell c){return c.y()*2+(c.grade()>=.5?1:0);}
    // Independent terrain prediction, for selecting QA frame positions only.
    // The production renderer always uses the actual block state and cut.
    private static boolean levelCourse(int x,int z){
        var c=Atlas.at(x,z);
        int h=half(c),first=-1;
        for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1}){
            int drop=1;
            double low=c.grade(),high=low;
            for(var p:new Atlas.Cell[]{Atlas.at(x+dx,z),Atlas.at(x,z+dz),Atlas.at(x+dx,z+dz)}){
                if(p.span()||p.quay()||p.water()){drop=0;continue;}
                if(half(p)==h-1){drop=2;break;}
                if(half(p)!=h)drop=0;
                low=min(low,p.grade());high=max(high,p.grade());
            }
            if(drop==1&&!(high-low>.001&&low-(h&1)*.5<.216))drop=0;
            if(first!=-1&&first!=drop)return false;
            first=drop;
        }
        return true;
    }

    private static void pool(Pool p){
        require(p!=null,"puddle silhouette");
        require(abs(p.ux()*p.ux()+p.uz()*p.uz()-1)<.0001,"wheel axis");
        require(p.rows().size()<=MAX_RUNS,"puddle run cap");
        var mask=new BitSet(256);
        double u=0,v=0,uu=0,vv=0;
        for(var row:p.rows()){
            require(row.x()>=1&&row.end()<=15&&row.z()>=1&&row.z()<15,"water stays within block");
            require(row.end()>row.x()&&row.shade()>=0&&row.shade()<4,"water winding and palette");
            for(int x=row.x();x<row.end();x++){
                int pixel=row.z()*16+x;
                require(!mask.get(pixel),"no painted overlap");
                mask.set(pixel);
                double a=x*p.ux()+row.z()*p.uz(),b=row.z()*p.ux()-x*p.uz();
                u+=a;v+=b;uu+=a*a;vv+=b*b;
            }
        }
        double n=mask.cardinality();
        require(n>=33&&n/256<=.17,"small puddle footprint");
        require(uu-u*u/n>vv-v*v/n,"long axis follows the rut");
        for(int at:new int[]{p.first(),p.second()}){
            require(at>=0,"drop anchor");
            for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)
                require(mask.get(at+dz*16+dx),"ring remains on water");
        }
    }
    private static void angles(){
        int max=0;
        for(int i=0;i<4096;i++){
            double a=i*Math.PI/360;
            var p=pixels(cos(a),sin(a),(i%15-7)*.02,Relief.hash(815,i,65));
            pool(p);
            max=max(max,p.rows().size());
        }
        require(pulse(0,1.25f,1.25f)==0&&pulse(5.75f,5.75f,3)==1&&pulse(9,5.75f,3)==0,"drop envelope");
        System.out.println("angles=4096 maximum_runs="+max);
    }
    private static int scene(int cx,int cz,double yaw,int expected){
        var used=new BitSet(CACHE*CACHE);
        int total=0,candidates=0,flat=0,seen=0,old=0;
        double u=-sin(toRadians(yaw)),v=cos(toRadians(yaw));
        for(var off:NEAR){
            int x=cx+off.x(),z=cz+off.z(),key=slot(x,z);
            require(!used.get(key)&&off.d2()>=old,"ring cache bounds");
            used.set(key);old=off.d2();
            var plan=survey(x,z,near(x,z));
            var c=Atlas.at(x,z);
            require((RoadWear.surface(c,x,z)==null)==(plan==null),"plan coverage at "+x+","+z);
            if(plan==null||off.d2()>=RADIUS*RADIUS)continue;
            require(plan.face()==RoadWear.surface(c,x,z)&&plan.y()==c.y(),"actual road");
            require(plan.equals(survey(x,z,near(x,z))),"stable marks");
            int alpha=shade(x,z,plan.tone());
            require(alpha>=10&&alpha<90,"tonal range");
            if(expected>=0&&c.route()==expected)total++;
            if(plan.pool()==null)continue;
            candidates++;
            require(c.route()==CART||c.route()==KING,"only wheel traffic");
            pool(plan.pool());
            if(!levelCourse(x,z))continue;
            flat++;
            double forward=u*off.x()+v*off.z(),side=v*off.x()-u*off.z();
            if(forward>=1&&forward<=8.4&&abs(side)<forward*.86)seen++;
        }
        var here=Atlas.at(cx,cz);
        System.out.printf(Locale.ROOT,"camera %d %d y=%d district=%d yaw=%.2f road=%d pool_candidates=%d flat=%d near_front=%d%n",
                cx,cz,here.y(),Relief.district(cx,cz,here.y()),yaw,total,candidates,flat,seen);
        if(expected>=0)require(total>15,"road sample too small");
        if(expected==PASS||expected==HUNT||expected==BOARD)require(candidates==0,"no wagon ruts");
        return seen;
    }

    private static void budget(){
        int vertices=MAX_FACES*12+MAX_POOLS*MAX_RUNS*6+MAX_DROPS*13*6;
        require(vertices*16<=98304&&MAX_FACES<=192&&MAX_POOLS<=16&&NEAR.length<640,"batch budget");
        int hits=0;long start=System.nanoTime();
        for(int r=0;r<50;r++)for(var offset:NEAR){
            int x=-5853+offset.x(),z=10518+offset.z();
            var leg=near(x,z);
            if(leg!=null&&survey(x,z,leg)!=null)hits++;
        }
        long ns=System.nanoTime()-start;
        require(hits>0,"budget sample");
        System.out.printf(Locale.ROOT,"ring=%d vertices<=%d bytes<=%d sample=%d warm_survey_plus_screen_us=%.2f%n",
                NEAR.length,vertices,vertices*16,hits,ns/(1000.*hits));
    }
    public static void main(String[] args) throws Exception{
        masks();meshes();angles();
        int seen=scene(-5853,10518,35.56,CART)+scene(58,-264,-152.18,KING)
                +scene(-9455,-11358,-140.19,CART);
        scene(1097,-2459,51.23,PASS);scene(-529,-827,-91.71,HUNT);
        scene(7494,9144,-136.35,KING);scene(230,0,0,-1);scene(2315,59,0,-1);
        require(seen>0,"need a visible pool at a QA camera");
        budget();
        System.out.println("WET_ROAD_OK");
    }
}
