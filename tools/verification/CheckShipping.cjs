// Verify the development chart against the routes the player actually sees.
// No Minecraft process, save or network access is needed.
'use strict';
const {readFileSync}=require('node:fs');
const assert=require('node:assert/strict');
const [chartFile,bookFile]=process.argv.slice(2);
if (!chartFile || !bookFile) throw Error('CheckShipping.cjs <shipping.json> <itinerary.html>');
const data=JSON.parse(readFileSync(chartFile,'utf8'));
const match=readFileSync(bookFile,'utf8').match(/<script[^>]*id="records"[^>]*>(.*?)<\/script>/s);
assert(match,'route data missing');
const book=JSON.parse(match[1]);
const ports=new Map(data.ports.map(p=>[p.id,p]));
assert.deepEqual([...ports.keys()],[4,5,6,7,8]);
assert.equal(data.ports.length,5);
assert.equal(data.pilotage.length,5);
assert.equal(data.offshore.length,3);
assert.equal(data.services.length,3);
assert.deepEqual(data.coordinateOrder,['x','z']);
assert.equal(data.surfaceY,64);
assert.equal(book.ports.length,9);

const sections=new Map();
function distance(path) {
    let sum=0;
    for (let i=1;i<path.length;i++) {
        const [x,z]=path[i-1];
        sum+=Math.hypot(x-path[i][0],z-path[i][1]);
    }
    return sum;
}
function add(part,start,end,axis) {
    const p=part.points;
    assert(!sections.has(part.id),part.id);
    assert(p.length>2);
    for(const point of p) assert(point.length===2 && point.every(Number.isSafeInteger));
    assert.deepEqual(p[0],start);
    assert.deepEqual(p.at(-1),end);
    // Both ends of a harbour have independent 12-block sampling grids.
    const sign=Math.sign(end[axis]-start[axis]);
    for(let i=1;i<p.length;i++) {
        const step=sign*(p[i][axis]-p[i-1][axis]);
        assert(step>0 && step<=12 && (step===12 || i===p.length-1),part.id);
    }
    assert(Math.abs(part.lengthBlocks-distance(p))<1e-7,part.id);
    sections.set(part.id,p);
}
for (const lead of data.pilotage) {
    const port=ports.get(lead.port);
    const entry=book.ports[port.id];
    assert.equal(port.townId,entry[0]);
    assert.equal(port.name,book.towns[port.townId][0]);
    assert.deepEqual(port.landing,entry.slice(1,3));
    assert.equal(port.landingTopY,64.5);
    assert.equal(lead.startV,350);
    assert.equal(lead.outbound.id,'out'+port.id);
    assert.equal(lead.inbound.id,'in'+port.id);
    add(lead.outbound,port.berth,port.turn,1);
    add(lead.inbound,port.turn,port.berth,1);
    const paths=book.rowing.filter(([a,,k])=>k===10 && a===9+port.id);
    assert.equal(paths.length,1);
    assert.deepEqual(lead.outbound.points.flat(),paths[0][4]);
}
for (const leg of data.offshore) {
    assert.equal(leg.section.id,'sea'+leg.from+'_'+leg.to);
    add(leg.section,ports.get(leg.from).turn,ports.get(leg.to).turn,0);
    const site=leg.encounterReference;
    assert.equal(site.sideBlocks,193);
    assert(site.minDepthBlocks>=2);
    assert(site.centre.length===2 && site.centre.every(Number.isSafeInteger));
    const [x,z]=site.centre;
    assert(leg.section.points.some(([a,b])=>x===a && z===b+144*Math.sign(b)));
}
assert.equal(sections.size,13);
function expand(itinerary) {
    const result=[];
    for (const id of itinerary.sections) {
        const p=sections.get(id);
        assert(p,id);
        const ordered=itinerary.reverseEach ? p.slice().reverse() : p;
        if(result.length) assert.deepEqual(result.at(-1),ordered[0],id);
        result.push(...ordered);
    }
    assert.deepEqual(result[0],ports.get(itinerary.from).berth);
    assert.deepEqual(result.at(-1),ports.get(itinerary.to).berth);
    return result;
}
function check(service) {
    const {forward:f,reverse:r}=service;
    assert.equal(f.reverseEach,false);
    assert.equal(r.reverseEach,true);
    assert.deepEqual([r.from,r.to],[f.to,f.from]);
    assert.deepEqual(r.sections,f.sections.slice().reverse());
    const path=expand(f);
    assert.deepEqual(path.slice().reverse(),expand(r));
    assert.equal(Math.round(distance(path)),service.distanceBlocks);
    return path;
}
const named=book.water.filter(row=>row[0]>=4);
assert.equal(named.length,3);
const checked=data.services.map((service,i)=>{
    const [a,b,name,length,flat]=named[i];
    assert.deepEqual([service.forward.from,service.forward.to,service.name,service.distanceBlocks],[a,b,name,length]);
    assert.deepEqual(service.forward.sections,['out'+a,'sea'+a+'_'+b,'in'+b]);
    const path=check(service);
    assert.deepEqual(path.flat(),flat);
    return path;
});
const through=data.throughReference;
assert.equal(through.service,false);
assert.equal(through.turnOnlyAt,7);
assert.deepEqual(through.forward.sections,['out6','sea6_7','sea7_8','in8']);
const path=check(through);
const same=p=>([x,z])=>x===p[0] && z===p[1];
const turn=same(ports.get(7).turn);
assert(!path.some(same(ports.get(7).berth)));
assert.equal(path.filter(turn).length,2);
const before=checked[1].findIndex(turn);
const after=checked[2].findLastIndex(turn);
assert(before>0 && after>0);
assert.deepEqual(path,[...checked[1].slice(0,before+1),...checked[2].slice(after)]);
assert.equal(through.distanceBlocks,16533);
console.log('Sea chart: 5 cities, 13 joined sections, '+checked.flat().length+
    ' service points, 3 bidirectional lanes, 1 non-service reference, 3 open water sites.');
