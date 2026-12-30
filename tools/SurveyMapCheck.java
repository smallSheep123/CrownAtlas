package cn.crownatlas;

import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.SurveySheet.*;

/** Forge classpath only. Exercise the real index, translations and compressed SavedData,
 * without opening a world, starting a client, or touching an existing save. */
public final class SurveyMapCheck {
    private SurveyMapCheck(){}
    private static final UUID OWNER=new UUID(1,5),OTHER=new UUID(3,9);
    private static final String WORLD="minecraft:overworld",ELSEWHERE="crownatlas:other";
    private static final int FIRST=0x2d130602,LATER=0x01020304;
    private static int checks,roundTrips,locked,passages,positions;

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        ++checks;
    }
    private static CompoundTag binary(CompoundTag tag)throws IOException{
        var data=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,data);
        var decoded=NbtIo.readCompressed(new ByteArrayInputStream(data.toByteArray()));
        check(decoded.equals(tag),"binary NBT changed fields");
        ++roundTrips;
        return decoded;
    }
    private static SurveyMap reload(SurveyMap map)throws IOException{
        var next=SurveyMap.read(binary(map.save(new CompoundTag())),OWNER,WORLD);
        check(!next.locked()&&!next.isDirty(),"valid chart refused or dirty on read");
        return next;
    }
    private static void sight(){
        check(!ChartSight.loaded((x,z)->x!=0,-20.5,1,34,1),"unknown intermediate chunk");
        check(!ChartSight.loaded((x,z)->x!=1,1,1,16,1),"unknown endpoint");
        check(!ChartSight.loaded((x,z)->x!=1||z!=0,1,1,30,30),"missing corner flank");
        check(!ChartSight.loaded((x,z)->true,0,0,65,0),"off chart");
        check(!ChartSight.loaded((x,z)->true,0,0,Double.NaN,0),"invalid ray");
        // Independent dense samples, in both directions across +/- coordinates.
        var rng=new java.util.Random(7022);
        int peak=0,accepted=0;
        for(int i=0;i<2048;i++){
            double x=(rng.nextInt(513)-256)/4.,z=(rng.nextInt(513)-256)/4.;
            double d=rng.nextInt(65),a=rng.nextDouble()*Math.PI*2;
            double dx=i%4==0?0:Math.rint(d*Math.sin(a)*8)/8;
            double dz=i%4==1?0:Math.rint(d*Math.cos(a)*8)/8;
            if(dx*dx+dz*dz>4096)continue;
            accepted++;
            var path=new HashSet<Integer>();
            check(ChartSight.loaded((cx,cz)->path.add(key(cx,cz)),x,z,x+dx,z+dz),"duplicate chunk");
            var back=new HashSet<Integer>();
            check(ChartSight.loaded((cx,cz)->back.add(key(cx,cz)),x+dx,z+dz,x,z)&&path.equals(back),"asymmetric");
            for(int j=0;j<=256;j++){
                int cx=(int)Math.floor((x+dx*j/256)/16),cz=(int)Math.floor((z+dz*j/256)/16);
                if(!path.contains(key(cx,cz)))throw new AssertionError("ray skipped terrain");
            }
            peak=Math.max(peak,path.size());
        }
        check(peak<=13,"unexpected ray fanout");
        System.out.println("ChartSight samples="+accepted+" peakChunks="+peak);
    }
    private static void swatches(){
        check(SurveyTint.MAX==45&&valid(FIRST)&&!valid(0),"save palette or unseen sentinel changed");
        var sheet=new SurveySheet();
        for(int i=0;i<4;i++)for(int code=0;code<256;code++){
            int word=(FIRST&~(255<<(i*8)))|(code<<(i*8));
            boolean ok=code>0&&code<=SurveyTint.MAX;
            check(valid(word)==ok,"invalid packed shade accepted or valid shade lost");
            if(!ok)check(!sheet.record(0,0,word),"invalid shade written");
        }
        check(sheet.pages.isEmpty()&&sheet.revision==0,"invalid shade allocated page");
        for(int code=1;code<=SurveyTint.MAX;code++){
            int material=(code-1)/3,slope=(code-1)%3-1;
            check(SurveyTint.type(code)==material&&SurveyTint.shade(material,slope)==code,"shade round trip");
            int color=SurveyTint.rgb(code);
            check(color>0&&color<=0xffffff,"bad RGB");
            if(slope!=-1)check(color>SurveyTint.rgb(code-1),"non-increasing lighting");
        }
    }
    private static void extent(){
        check(HALF_X>=Relief.HALF_X&&HALF_Z>=Relief.HALF_Z&&HALF_X%128==0&&HALF_Z%128==0,
                "map must cover the mainland in complete 128 m pages");
        check(PAGE==32&&COUNT==1024,"page layout changed");
        int px=HALF_X/128,pz=HALF_Z/128;
        for(int a=-px-1;a<=px;a++)for(int b=-pz-1;b<=pz;b++){
            int k=key(a,b),x0=a*128,z0=b*128;
            boolean playable=a>=-px&&a<px&&b>=-pz&&b<pz;
            check(x(k)==a&&z(k)==b&&pageKey(k)==playable,"signed page key");
            check(inside(x0,z0)==playable&&inside(x0+127,z0+127)==playable,"outer page boundary");
            check(pageOf(x0,z0)==k&&pageOf(x0+127,z0+127)==k,"page seam");
            check(offset(x0,z0)==0&&offset(x0+127,z0+127)==COUNT-1,"row-major page corners");
        }
        var sheet=new SurveySheet();
        for(int[] pair:new int[][]{{HALF_X,0},{-HALF_X-1,0},{0,HALF_Z},{0,-HALF_Z-1},
                {Integer.MIN_VALUE,0},{0,Integer.MAX_VALUE}}){
            check(!sheet.record(pair[0],pair[1],FIRST)&&!sheet.known(pair[0],pair[1]),"outside world");
        }
        check(sheet.pages.isEmpty()&&sheet.revision==0,"outside write allocated page");
    }
    private static void squares()throws IOException{
        var map=new SurveyMap(OWNER,WORLD);
        var s=map.sheet;
        var cells=new HashSet<Integer>();
        for(int a:new int[]{-HALF_X,-129,-128,-125,-124,-5,-4,-1,0,3,4,127,128,HALF_X-1})
            for(int b:new int[]{-HALF_Z,-129,-128,-127,-5,-3,-1,0,2,4,127,128,HALF_Z-1}){
                int dx=Math.floorDiv(a,4),dz=Math.floorDiv(b,4),k=key(dx,dz);
                check(x(k)==dx&&z(k)==dz,"signed cell key");
                check(offset(a,b)==Math.floorMod(dz,32)*32+Math.floorMod(dx,32),"negative offset");
                boolean first=cells.add(k);
                check(s.record(a,b,first?FIRST:LATER)==first,"4 m cell first-write rule");
                for(int i=0;i<4;i++)for(int j=0;j<4;j++){
                    check(s.value(dx*4+i,dz*4+j)==FIRST&&s.known(dx*4+i,dz*4+j),"4 m coverage");
                }
            }
        check(s.revision==cells.size()&&!s.known(8,0),"duplicate revision or neighbour revealed");
        check(s.pages.values().stream().mapToInt(p->p.revised).sum()==cells.size(),"page revisions");
        var saved=map.save(new CompoundTag());
        var restored=SurveyMap.read(binary(saved),OWNER,WORLD);
        check(!restored.locked()&&s.pages.keySet().equals(restored.sheet.pages.keySet()),"page set changed");
        for(var e:s.pages.entrySet()){
            check(Arrays.equals(e.getValue().cells,restored.sheet.page(e.getKey()).cells),"page changed");
        }
        var scratch=new SurveySheet();
        int k=pageOf(-1,-1);
        check(!scratch.known(-1,-1),"new page already known");
        int[] input=s.page(k).cells.clone();
        scratch.restore(k,input);
        input[COUNT-1]=0;
        check(scratch.value(-1,-1)==FIRST,"cached miss or aliased restored page");
        check(!scratch.record(-1,-1,LATER)&&scratch.value(-1,-1)==FIRST,"restore lost first survey");
        check(s.record(8,0,LATER),"independent edit");
        check(!SurveyMap.read(saved,OWNER,WORLD).sheet.known(8,0),"save references mutable page");
    }
    private static void names(String language)throws IOException{
        String prefix="chart.crownatlas.site.";
        var stream=SurveyMapCheck.class.getResourceAsStream("/assets/crownatlas/lang/"+language+".json");
        check(stream!=null,"missing language resource "+language);
        try(var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            var labels=JsonParser.parseReader(reader).getAsJsonObject();
            check(labels.keySet().stream().filter(k->k.startsWith(prefix)).count()==168,"site label count "+language);
            var seen=new HashSet<String>();
            for(var town:Atlas.graph.towns){
                String k=prefix+town.id();
                check(labels.has(k)&&labels.get(k).isJsonPrimitive()&&labels.getAsJsonPrimitive(k).isString(),"missing "+k);
                String value=labels.get(k).getAsString();
                check(!value.isBlank()&&seen.add(value),"empty or duplicate "+language+" "+k);
                if(language.equals("zh_cn"))check(value.equals(town.name()),"mislabelled "+k+" "+town.name());
            }
        }
    }
    private static SurveySites.Site site(int town,int x,int z,int type){
        var expected=new SurveySites.Site(town,x,z,type);
        String id=(type==5?"quay/":"place/")+town+"/"+x+"/"+z;
        check(inside(x,z)&&expected.equals(SurveySites.ALL.get(id))&&expected.id().equals(id),"missing site "+id);
        return expected;
    }
    private static void sites()throws IOException{
        check(Atlas.graph.towns.size()==168&&SurveySites.ALL.size()==177,"expected 168 settlements and 9 quays");
        names("zh_cn");names("en_us");
        int inland=0,ocean=0;
        var m=new SurveyMap(OWNER,WORLD);
        for(var t:Atlas.graph.towns){
            var place=site(t.id(),t.x(),t.z(),t.kind());
            check(!m.visit(place,0),"visit without explored ground");
            for(var p:Inland.ports)if(p.x()==t.x()&&p.z()==t.z()){
                site(t.id(),p.east(0,133),p.south(0,133),5);inland++;
            }
            for(var h:Tidewater.cities)if(h.x()==t.x()&&h.z()==t.z()){
                var gate=SeaBerth.gate(h.style());
                site(t.id(),gate.getX(),gate.getZ(),5);ocean++;
            }
        }
        check(inland==4&&ocean==5,"inland and sea ports");
        for(var s:SurveySites.ALL.values())check(m.sheet.record(s.x(),s.z(),FIRST),"sites share a survey square");
        var visible=new ArrayList<SurveySites.Site>();
        m.knownSites(visible::add);
        check(visible.isEmpty(),"seeing terrain should not award a visit");
        for(var s:SurveySites.ALL.values()){
            check(m.visit(s,firstTick(s))&&m.isDirty(),"first arrival "+s.id());
            m.setDirty(false);
            check(!m.visit(s,1)&&!m.isDirty(),"replayed visit rewrote "+s.id());
        }
        var after=reload(m);
        after.knownSites(visible::add);
        check(visible.size()==177&&new HashSet<>(visible).equals(new HashSet<>(SurveySites.ALL.values())),
                "town and harbour discoveries merged or lost");
        for(var s:visible)check(!after.visit(s,Long.MAX_VALUE),"revisit after reload "+s.id());
        check(!after.isDirty(),"reading the ledger changed history");
        var visits=list(after.save(new CompoundTag()),"visits");
        check(visits.size()==177,"unexpected ledger size");
        for(int i=0;i<visits.size();i++){
            var entry=visits.getCompound(i);
            var s=SurveySites.ALL.get(entry.getString("place"));
            check(s!=null&&entry.getLong("first")==firstTick(s),"first arrival time changed");
        }
    }
    private static long firstTick(SurveySites.Site s){return (1L<<34)+2L*s.town()+(s.type()==5?1:0);}
    private static void sea(){
        for(var a:Tidewater.cities)for(var b:Tidewater.cities){
            var lane=SailingLane.between(a.style(),b.style());
            if(lane==null)continue;
            ++passages;
            var camera=new ChartCamera();
            for(int i=0;i<=Math.ceil(lane.length());i++){
                var p=lane.at(i);
                int x=(int)Math.floor(p.x()),z=(int)Math.floor(p.z());
                // Leave room for the full 112 m spyglass radius on either side.
                if(!inside(x-112,z-112)||!inside(x+112,z+112)||!pageKey(pageOf(x,z)))
                    throw new AssertionError("chart cuts off sailing lane "+lane.from()+" to "+lane.to()+" at "+x+","+z);
                if(i%128==0){
                    camera.layout(20,20,320,200,true,p.x(),p.z());
                    camera.recenter(p.x(),p.z());
                    camera.press(180,120,0);
                    camera.drag(176,124,0);
                    check(camera.release(176,124,0)==null,"drag dropped a pin");
                    var v=camera.view();
                    check(v.scale()==2&&Math.abs(v.centerX()-p.x()-8)<1e-6
                            &&Math.abs(v.centerZ()-p.z()+8)<1e-6,"sea drag snapped to mainland");
                }
                positions++;
            }
        }
        check(passages==6,"expected three scheduled return routes");
    }
    private static ListTag list(CompoundTag t,String name){return t.getList(name,Tag.TAG_COMPOUND);}
    private static void reject(CompoundTag tag,UUID owner,String world,String reason)throws IOException{
        var expected=binary(tag);
        var quarantined=SurveyMap.read(tag,owner,world);
        tag.putInt("format",99);
        check(quarantined.locked()&&quarantined.sheet.pages.isEmpty()&&quarantined.pin()==null,"partial import "+reason);
        var shown=new ArrayList<SurveySites.Site>();
        quarantined.knownSites(shown::add);
        check(shown.isEmpty()&&!quarantined.mark(null)&&!quarantined.isDirty(),"editing locked chart "+reason);
        var copy=quarantined.save(new CompoundTag());
        check(copy.equals(expected),"discarded original data "+reason);
        copy.remove("pages");
        check(quarantined.save(new CompoundTag()).equals(expected),"alias to locked data "+reason);
        ++locked;
    }
    private static void damaged(CompoundTag clean,String why,Consumer<CompoundTag> edit)throws IOException{
        var bad=clean.copy();edit.accept(bad);reject(bad,OWNER,WORLD,why);
    }
    private static CompoundTag page(CompoundTag t){return list(t,"pages").getCompound(0);}
    private static CompoundTag visit(CompoundTag t){return list(t,"visits").getCompound(0);}
    private static void pinsAndRecovery()throws IOException{
        var map=new SurveyMap(OWNER,WORLD);
        var known=new BlockPos(-1,0,-1);
        check(!map.mark(known)&&!map.isDirty(),"unknown pin");
        map.sheet.record(-4,-4,FIRST);
        var at=new BlockPos.MutableBlockPos(-1,0,-1);
        check(map.mark(at)&&map.isDirty(),"valid pin");
        at.set(0,0,0);
        map.setDirty(false);
        check(map.mark(known)&&known.equals(map.pin())&&!map.isDirty(),"mutable or repeated pin");
        for(var pos:new BlockPos[]{known.above(),BlockPos.ZERO,new BlockPos(-5,0,-1),new BlockPos(HALF_X,0,0)})
            check(!map.mark(pos)&&known.equals(map.pin())&&!map.isDirty(),"bad pin changed existing mark");
        var s=SurveySites.ALL.values().stream().filter(q->q.type()==5).findFirst().orElseThrow();
        check(map.sheet.record(s.x(),s.z(),FIRST)&&map.visit(s,0),"visit at tick zero");
        var clean=binary(map.save(new CompoundTag()));
        var again=reload(map);
        check(known.equals(again.pin())&&!again.visit(s,13),"pin or first tick lost");
        check(again.mark(null)&&again.isDirty()&&reload(again).pin()==null,"clear pin after reload");
        reject(clean.copy(),OTHER,WORLD,"different player");
        reject(clean.copy(),OWNER,ELSEWHERE,"different dimension");
        damaged(clean,"version",t->t.putInt("format",SurveyMap.FORMAT+1));
        damaged(clean,"corrupt UUID",t->t.putIntArray("owner",new int[]{7}));
        damaged(clean,"missing pages",t->t.remove("pages"));
        damaged(clean,"wrong list",t->{var wrong=new ListTag();wrong.add(StringTag.valueOf("bad"));t.put("pages",wrong);});
        damaged(clean,"duplicate page",t->list(t,"pages").add(page(t).copy()));
        damaged(clean,"invalid page",t->page(t).putInt("page",pageOf(0,HALF_Z)));
        damaged(clean,"short page",t->page(t).putIntArray("swatches",new int[COUNT-1]));
        damaged(clean,"bad shade",t->page(t).getIntArray("swatches")[1]=0x010101ff);
        damaged(clean,"missing swatch",t->page(t).getIntArray("swatches")[1]=0x01010001);
        damaged(clean,"unknown pin",t->t.putLong("pin",BlockPos.ZERO.asLong()));
        damaged(clean,"pin height",t->t.putLong("pin",known.below().asLong()));
        damaged(clean,"pin NBT type",t->t.putInt("pin",1));
        damaged(clean,"ledger version",t->t.putInt("ledger",-1));
        damaged(clean,"missing history",t->t.remove("visits"));
        damaged(clean,"duplicate visit",t->list(t,"visits").add(visit(t).copy()));
        damaged(clean,"empty site",t->visit(t).putString("place",""));
        damaged(clean,"negative tick",t->visit(t).putLong("first",-1));
        damaged(clean,"truncated tick",t->visit(t).putInt("first",10));
        check(!SurveyMap.read(clean,OWNER,WORLD).locked(),"valid original damaged by refusal");
    }
    private static void streaming(){
        check(!ChartPaper.affected(-12,-16,-8,-16,4,4,2),"left neighbour");
        check(!ChartPaper.affected(0,-16,-8,-16,4,4,2),"right neighbour");
        check(!ChartPaper.affected(-4,-8,-8,-16,4,4,2),"bottom neighbour");
        check(ChartPaper.affected(-1,-9,-8,-16,4,4,2),"last visible cell");
        check(ChartPaper.affected(-128,0,-96,0,4,4,96),"partial mip on left");
        check(ChartPaper.affected(120,64,0,0,1,1,96),"partial mip on right");
        check(!ChartPaper.affected(128,0,0,0,1,1,96),"next mip on right");
        check(!SurveyWalk.extraPage(false,false,false,0,0),"server budget exhausted");
        check(!SurveyWalk.extraPage(true,true,false,0,0),"first packet");
        check(!SurveyWalk.extraPage(true,false,true,0,0),"pin or range");
        check(!SurveyWalk.extraPage(true,false,false,1,0),"survey in progress");
        check(!SurveyWalk.extraPage(true,false,false,0,1),"wake in progress");
        int left=276,ticks=0,uploads=0;
        while(left>0){
            int pages=SurveyWalk.extraPage(true,ticks==0,false,0,0)?2:1;
            boolean redraw=false;
            while(pages-->0&&left>0){
                int page=276-left--;
                redraw|=ChartPaper.affected(page<<7,0,-434,-220,434,220,2);
            }
            if(redraw)uploads++;
            ticks++;
        }
        check(ticks==139&&uploads==3,"unbounded stream or stale view");
        System.out.println("Chart stream fixture pages=276 ticks="+ticks+" viewportUploads="+uploads);
    }
    private static void wake()throws IOException{
        streaming();
        var map=new SurveyMap(OWNER,WORLD);
        for(int i=0;i<1250;i++){
            int x=-16384+24*i;
            map.sheet.record(x,-16500,FIRST);
            check(map.wake.note(x,-16500),"lost sea fix");
            check(!map.wake.note(x+19,-16500),"dense coasting");
        }
        var expected=map.wake.snapshot();
        check(expected.length==SurveyWake.CAP&&x(expected[0])==-16384+24*(1250-SurveyWake.CAP),
                "unbounded voyage history");
        check(Arrays.equals(expected,reload(map).wake.snapshot()),"lost sailing history");
        var clean=new SurveyMap(OWNER,WORLD);
        clean.sheet.record(0,0,FIRST);clean.wake.note(0,0);
        var t=clean.save(new CompoundTag());
        damaged(t,"hidden sea point",v->v.putIntArray("wake",new int[]{key(-200,0)}));
        damaged(t,"bad wake",v->v.putString("wake","lost"));
        damaged(t,"oversize wake",v->v.putIntArray("wake",new int[SurveyWake.CAP+1]));
        damaged(t,"duplicate wake",v->v.putIntArray("wake",new int[]{0,0}));
    }
    public static void main(String... args)throws IOException{
        sight();swatches();extent();squares();sites();pinsAndRecovery();sea();wake();
        System.out.printf("SurveyMapCheck PASS checks=%d extent=%dx%d cells=4m sites=168 ports=9 locales=2 "+
                "routes=%d positions=%d NBT=%d locked=%d%n",checks,HALF_X*2,HALF_Z*2,passages,positions,roundTrips,locked);
    }
}
