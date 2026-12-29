package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Live-world regression. Find paths through public paving and three-file
 * door aprons. No flight, jumping, walking through houses or cutting across
 * grass. Unlike the chart checks, archways and overhangs can block a tile. */
final class AtlasSmokeReach {
    private final ServerLevel level;
    private final CityPlan c;
    private final int r,n;
    private final double[] floor;
    private final int[] rises;
    private final boolean[] seen;
    private int samples;
    static void visit(ServerLevel level,String name){
        if(!name.startsWith("survey_"))return;
        int id=Integer.parseInt(name.substring(7));
        new AtlasSmokeReach(level,CityPlan.of(Atlas.graph.towns.get(id)));
    }
    private int index(int x,int z){return x+r+(z+r)*n;}
    private AtlasSmokeReach(ServerLevel world,CityPlan plan){
        level=world;c=plan;r=c.limit;n=2*r+1;
        var forum=SettlementPlan.get(c.t.id()).forum;
        boolean[] paved=new boolean[n*n];seen=new boolean[n*n];
        floor=new double[n*n];rises=new int[n*n];
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++)
            if(forum.tile(x,z)>0)paved[index(x,z)]=true;
        for(var p:c.plots){
            int d=p.face();
            for(int k=p.b()+1;k<=p.b()+p.approach();k++)for(int side=-1;side<=1;side++)
                paved[index(p.x()-c.t.x()+DX[d]*k-DZ[d]*side,p.z()-c.t.z()+DZ[d]*k+DX[d]*side)]=true;
        }
        int[] yardGrade=new int[n*n];
        for(var yard:c.streets.courts){
            int d=yard.turn();
            int deck=Atlas.at(c.t.x()+yard.x(),c.t.z()+yard.z()).y();
            var apron=landing(yard,deck);
            for(int x=-17;x<=1;x++)for(int z=0;z<=14;z++){
                if(x< -1&&z<10)continue;
                int k=index(yard.x()+x*DX[d]-z*DZ[d],yard.z()+x*DZ[d]+z*DX[d]);
                paved[k]=true;
                yardGrade[k]=z<10?deck:deck+floorDiv(apron.half(x,z),2);
            }
        }
        for(int d=0;d<4;d++)if(c.hasGate(d))
            for(int k=-16;k<=16;k++)for(int w=-4;w<=4;w++)
                paved[index(c.gateX(d,k)-w*DZ[d],c.gateZ(d,k)+w*DX[d])]=true;
        // Load only the chunks with destinations and road surfaces.
        for(int j=0;j<paved.length;j++)if(paved[j]){
            int x=c.t.x()+j%n-r,z=c.t.z()+j/n-r;
            if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
            floor[j]=ground(x,z,j,yardGrade[j]);samples++;
        }
        int[] q=new int[n*n],dir={1,n,-1,-n};
        int start=index(forum.x-4*DX[forum.gate],forum.z-4*DZ[forum.gate]);
        int tail=1;q[0]=start;seen[start]=true;
        for(int i=0;i<tail;i++)for(int step:dir){
            int a=q[i],b=a+step;
            if(seen[b]||floor[b]==0||floor[a]==0)continue;
            if(!passage(a,b))continue;
            seen[b]=true;q[tail++]=b;
        }
        int doors=0,gates=0,exits=0,yards=0,aprons=0,thresholds=0,boards=0,expected=0;
        for(var p:c.plots){
            int d=index(p.doorX()-c.t.x(),p.doorZ()-c.t.z());
            if(seen[d])doors++;
            else log("NO_ACCESS city="+c.t.id()+" x="+p.doorX()+" z="+p.doorZ()+" height="+floor[d]+" use="+p.use());
            int dx=DX[p.face()],dz=DZ[p.face()],step=dx+n*dz;
            if(p.use()!=SettlementPlan.Use.HOME&&p.use()!=SettlementPlan.Use.MILL){
                int x=p.doorX()+dx+2*dz,z=p.doorZ()+dz-2*dx;
                int y=Atlas.at(p.doorX(),p.doorZ()).y()+3;
                if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
                var pos=new BlockPos(x,y,z);
                var sign=level.getBlockState(pos);
                expected++;
                if(ShopBoard.identifies(sign,p.use())&&!level.isEmptyBlock(pos.above()))boards++;
                else log("BAD_SIGN city="+c.t.id()+" "+p.use()+" pos="+pos+" found="+sign+" bracket="+level.getBlockState(pos.above()));
            }
            if(passage(d,d+step)&&passage(d+step,d+2*step))aprons++;
            else log("LOW_EAVE city="+c.t.id()+" x="+p.doorX()+" z="+p.doorZ()+" use="+p.use()+" y="+floor[d]+","+floor[d+step]+","+floor[d+2*step]);
            // The centre of a door stays at least 0.31 from either jamb,
            // including after opening the leaf. Confirm two blocks of headroom.
            double target=floor[d];
            // The inner jamb can lie in a chunk with no paved tile. Minecraft's
            // collision iterator skips that chunk unless explicitly retained.
            int cx=(p.doorX()-dx)>>4,cz=(p.doorZ()-dz)>>4;
            if(!level.hasChunk(cx,cz))level.getChunk(cx,cz);
            var box=new AABB(p.doorX()-dx+.201,target+.001,p.doorZ()-dz+.201,
                            p.doorX()-dx+.799,target+1.799,p.doorZ()-dz+.799);
            if(target!=0&&!level.getBlockCollisions(null,box).iterator().hasNext()&&
                    level.getBlockCollisions(null,box.move(0,-.015,0)).iterator().hasNext())thresholds++;
            else log("DOOR_FRAME city="+c.t.id()+" x="+p.doorX()+" z="+p.doorZ()+" dir="+p.face()+" use="+p.use()+" y="+target+
                    " sill="+level.getBlockState(BlockPos.containing(box.minX,target-.01,box.minZ))+
                    " leaf="+level.getBlockState(BlockPos.containing(box.minX,target+.01,box.minZ)));
        }
        for(int d=0;d<4;d++){
            int dist=c.hasGate(d)?16:-16;
            if(seen[index(c.gateX(d,dist),c.gateZ(d,dist))]){
                gates++;if(c.hasGate(d))exits++;
            }else log("NO_GATE city="+c.t.id()+" d="+d+" target="+dist);
        }
        for(var yard:c.streets.courts){
            if(seen[index(yard.x(),yard.z())])yards++;
            else log("NO_YARD city="+c.t.id()+" kind="+yard.kind()+" x="+yard.x()+" z="+yard.z());
        }
        var a=c.estate.entry;
        boolean office=seen[index(c.rx(72+a.u(),-a.v()),c.rz(72+a.u(),-a.v()))];
        boolean passed=boards==expected&&gates==4&&doors==c.plots.size()&&office&&yards==3&&aprons==doors&&thresholds==doors;
        log("ACCESS city="+c.t.id()+" pass="+passed+" doors="+doors+"/"+c.plots.size()+
            " approaches="+gates+" office="+office+" yards="+yards+" exits="+exits+" samples="+samples+" connected="+tail+
            " aprons="+aprons+" thresholds="+thresholds+" boards="+boards+"/"+expected);
        // Only after the street flood. A new path along a public wall
        // must never disguise a break in the original street network.
        backstreets();
        for(var yard:c.streets.courts){
            edge(yard);
            crossfall(yard);
            for(var f:CourtBoundary.FLIGHTS)if(f.city()==c.t.id()&&f.kind()==yard.kind())
                sideStair(yard,f);
        }
    }
    // The old flood deliberately ignores shortcuts. Test the new paving
    // separately all the way to BOTH original streets or the workshop.
    private void backstreets(){
        int through=0,large=0,small=0,paths=0,probes=0,gaps=0,stock=0,number=0;
        for(var lot:LanePlan.at(c.t.id())){
            String tag=lot.photo(c.t.id(),number++);
            if(lot.through())through++;
            else{
                if(lot.large())large++;else small++;
                // Count a real raised installation at every allocated site.
                int pieces=0;
                for(int i=-lot.radius();i<=lot.radius();i++)for(int j=-1-lot.depth();j<=0;j++){
                    int x=lot.colX(j,i),z=lot.colZ(j,i);
                    if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
                    for(int y=1;y<=7;y++){
                        var state=level.getBlockState(new BlockPos(x,lot.y()+y,z));
                        if(!state.isAir()&&!(state.getBlock() instanceof SlopingStreet)&&
                           !state.is(net.minecraft.world.level.block.Blocks.GRASS)&&
                           !state.is(net.minecraft.world.level.block.Blocks.FERN))pieces++;
                    }
                }
                if(pieces<(lot.large()?10:3)){
                    log("ANNEX_EMPTY name="+tag+" pieces="+pieces);gaps++;
                }else stock++;
            }
            for(int k=0;k<2;k++){
                double before=0;
                paths++;
                int stop=lot.through()?-1:0;
                for(int j=lot.reach();j>=stop;j--){
                    int x=lot.colX(j,k),z=lot.colZ(j,k),i=index(x-c.t.x(),z-c.t.z());
                    if(!level.hasChunk(x>>4,z>>4))level.getChunk(x>>4,z>>4);
                    double y=ground(x,z,i,lot.y());
                    boolean ok=y>=lot.y()+.49&&y<=lot.y()+1.501;
                    if(j==lot.reach()||j==-1)ok&=seen[i];
                    if(j<lot.reach()){
                        double foot=before;
                        for(int m=4;m>=0;m--){
                            double y1=footing(x+.5+m*.2*DX[lot.dir()],foot,z+.5+m*.2*DZ[lot.dir()]);
                            probes++;
                            if(y1==0||abs(y1-foot)>.601){ok=false;break;}
                            foot=y1;
                        }
                        ok&=abs(foot-y)<=.001;
                    }
                    if(!ok){
                        if(gaps++<10)log("LANE_GAP name="+tag+" at="+x+","+z+" j="+j+" k="+k+
                            " from="+before+" to="+y+" connected="+seen[i]+" head="+
                            level.getBlockState(new BlockPos(x,lot.y()+1,z)));
                    }
                    before=y;
                }
            }
        }
        log("BACKSTREETS city="+c.t.id()+" pass="+(gaps==0)+" through="+through+
            " sheds="+large+" bays="+small+" built="+stock+" paths="+paths+" probes="+probes+" gaps="+gaps);
    }
    // Each flight must admit a player on all three files in both directions.
    // Check all the way between the two unmodified landings, including the
    // block boundaries at the inner and outer toes of the stairs.
    private void sideStair(CityStreets.Court yard,CourtBoundary.Flight f){
        int d=yard.turn(),cx=c.t.x()+yard.x(),cz=c.t.z()+yard.z();
        double deck=Atlas.at(cx,cz).y()+1;
        int passed=0,steps=0;
        double maxStep=0;
        for(int v=f.centre()-1;v<=f.centre()+1;v++){
            int x=cx+f.side()*16*DX[d]-v*DZ[d],z=cz+f.side()*16*DZ[d]+v*DX[d];
            double lane=ground(x,z,index(x-c.t.x(),z-c.t.z()),0);
            for(int sign:new int[]{1,-1}){
                double h=sign>0?deck:lane;
                boolean ok=lane>0&&abs(lane-deck-f.rise()*.5)<=.501;
                for(int i=0;i<=20&&ok;i++){
                    double u=f.side()*(sign>0?12+i*.2:16-i*.2);
                    double nx=cx+.5+u*DX[d]-v*DZ[d],nz=cz+.5+u*DZ[d]+v*DX[d];
                    double y=footing(nx,h,nz);
                    steps++;
                    if(y==0||abs(y-h)>.601){
                        log("STAIR_GAP key="+f.key()+" v="+v+" dir="+sign+" probe="+i+
                            " at="+nx+","+h+","+nz+" next="+y);
                        ok=false;
                    }else maxStep=max(maxStep,abs(y-h));
                    h=y;
                }
                if(ok&&abs(h-(sign>0?lane:deck))<=.001)passed++;
                else if(ok)log("STAIR_TIP key="+f.key()+" v="+v+" dir="+sign+
                    " at="+h+" expected="+(sign>0?lane:deck));
            }
        }
        log("SIDE_STAIR key="+f.key()+" pass="+(passed==6)+" paths="+passed+"/6 probes="+steps+
            " maximum="+maxStep+" rise="+(f.rise()*.5));
    }
    private CourtLanding landing(CityStreets.Court yard,int deck){
        int d=yard.turn();
        return new CourtLanding((u,v)->{
            var ground=Atlas.at(c.t.x()+yard.x()+u*DX[d]-v*DZ[d],c.t.z()+yard.z()+u*DZ[d]+v*DX[d]);
            return 2*(ground.y()-deck)+(ground.grade()>=.5?1:0);
        });
    }
    // Flooding from the square alone will miss a shear along the side
    // of the loading lane. Check each transverse route separately using
    // the collision shape under an actual player-width footprint.
    private void crossfall(CityStreets.Court yard){
        int d=yard.turn(),cx=c.t.x()+yard.x(),cz=c.t.z()+yard.z();
        int deck=Atlas.at(cx,cz).y(),tested=0,gaps=0;
        var entry=landing(yard,deck);
        double worst=0,span=0;
        int probes=0;
        for(int u=-5;u<=8;u++){
            double before=0;
            for(int v=11;v<=17;v++){
                int x=cx+u*DX[d]-v*DZ[d],z=cz+u*DZ[d]+v*DX[d];
                int base=v>15?0:deck+floorDiv(entry.half(u,v),2);
                double y=ground(x,z,index(x-c.t.x(),z-c.t.z()),base);
                if(v!=11){
                    span=max(span,abs(y-before));
                    double feet=before;
                    boolean open=y!=0&&before!=0;
                    // A three-quarter metre difference between centres
                    // may be spread across two ramps, or all on one lip.
                    // Sweep the actual collision shapes at 1/5 m intervals.
                    for(int k=4;k>=0;k--){
                        double a=footing(x+.5+DZ[d]*k*.2,feet,z+.5-DX[d]*k*.2);
                        probes++;
                        if(a==0||abs(a-feet)>.601){open=false;break;}
                        worst=max(worst,abs(a-feet));
                        feet=a;
                    }
                    tested++;
                    // Absolute differences hold in both directions. Require
                    // the crossing to land on the measured far support.
                    if((!open||abs(feet-y)>.001)&&gaps++<4)
                        log("APRON_STEP city="+c.t.id()+" kind="+yard.kind()+" u="+u+" v="+v+
                            " x="+x+" z="+z+" from="+before+" to="+y+" stopped="+feet);
                }
                before=y;
            }
        }
        log("CROSSFALL city="+c.t.id()+" kind="+yard.kind()+" pass="+(gaps==0)+
            " edges="+tested+" gaps="+gaps+" probes="+probes+" maximum="+worst+" centres="+span);
    }
    private double footing(double x,double feet,double z){
        var sole=new AABB(x-.299,feet-.602,z-.299,x+.299,feet+.602,z+.299);
        double base=0;
        for(var shape:level.getBlockCollisions(null,sole))for(var box:shape.toAabbs())
            if(box.intersects(sole))base=max(base,box.maxY);
        if(base==0||abs(base-feet)>.601)return 0;
        var body=new AABB(x-.299,base+.001,z-.299,x+.299,base+1.799,z+.299);
        return level.getBlockCollisions(null,body).iterator().hasNext()||level.containsAnyLiquid(body)?0:base;
    }
    private void edge(CityStreets.Court yard){
        int turn=yard.turn(),all=0,lawn=0,walk=0,clear=0,loose=0,stock=0;
        var pos=new BlockPos.MutableBlockPos();
        for(int u=-17;u<=17;u++)for(int v=-17;v<=17;v++){
            if(!CourtEdge.inside(u,v))continue;
            int dx=yard.x()+u*DX[turn]-v*DZ[turn],dz=yard.z()+u*DZ[turn]+v*DX[turn];
            int x=c.t.x()+dx,z=c.t.z()+dz;
            if(c.streets.street(dx,dz)!=0)continue;
            var survey=Atlas.at(x,z);
            if(survey.road()||survey.span()||survey.water()||survey.quay()||survey.spur())continue;
            int y=survey.y();
            all++;
            var bed=level.getBlockState(pos.set(x,y,z));
            if(bed.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK))lawn++;
            if(max(abs(u),abs(v))>=16){
                walk++;
                double h=ground(x,z,index(dx,dz),0);
                if(h>=y+.45&&h<=y+1.55)clear++;
                else if(walk-clear<=3)log("COURT_HAZARD city="+c.t.id()+" kind="+yard.kind()+" at "+x+","+y+","+z+" actual="+h);
            }else{
                var lower=level.getBlockState(pos.set(x,y+1,z));
                if(!lower.isAir()&&!(lower.getBlock() instanceof SlopingStreet)&&!lower.is(net.minecraft.tags.BlockTags.SLABS))stock++;
                if(lower.isAir()&&!level.getBlockState(pos.set(x,y+2,z)).isAir()){
                    if(loose++<3)log("COURT_GAP city="+c.t.id()+" kind="+yard.kind()+" at "+x+","+y+","+z);
                }
            }
        }
        boolean ok=all>300&&walk>175&&clear==walk&&loose==0&&lawn*10<all&&stock>=6;
        log("COURT_EDGE city="+c.t.id()+" kind="+yard.kind()+" pass="+ok+" checked="+all+
            " walk="+clear+"/"+walk+" grass="+lawn+" furniture="+stock+" gaps="+loose);
    }
    private boolean passage(int a,int b){
        if(floor[a]==0||floor[b]==0)return false;
        double diff=floor[b]-floor[a];
        return abs(diff)<=.601||abs(diff)<=1.001&&(diff>0?rises[b]==b-a:rises[a]==a-b);
    }
    private double ground(int x,int z,int i,int yard){
        int base=yard!=0?yard:Atlas.at(x,z).y();
        double height=0;
        // Doorsteps may be one block above or below the original slope.
        for(int k=1;k>=-1&&height==0;k--){
            var pos=new BlockPos(x,base+k,z);
            var state=level.getBlockState(pos);
            if(!state.getFluidState().isEmpty())return 0;
            var shape=state.getCollisionShape(level,pos);
            if(shape.isEmpty())continue;
            for(var box:shape.toAabbs())if(box.intersects(.201,0,.201,.799,2,.799))
                height=max(height,base+k+box.maxY);
            if(state.getBlock() instanceof StairBlock){
                var face=state.getValue(StairBlock.FACING);
                rises[i]=face.getStepX()+n*face.getStepZ();
            }
        }
        if(height==0||height>base+2.001)return 0;
        AABB person=new AABB(x+.201,height+.001,z+.201,x+.799,height+1.799,z+.799);
        return level.getBlockCollisions(null,person).iterator().hasNext()||level.containsAnyLiquid(person)?0:height;
    }
}
