'use strict';
// Run against results created by RunSurvey.ps1 and production/Run.ps1.
// No game or launcher state is read outside these isolated profiles.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const read = require('../ReadText.cjs');

const [trek, ports, batch] = process.argv.slice(2);
assert([trek,ports].every(p => p && /^[a-zA-Z0-9]{1,32}$/.test(p)) &&
    trek !== ports && batch && /^\d{1,3}$/.test(batch),
    'Usage: node tools/verification/CheckPassage.cjs <trek-profile> <harbours-profile> <jar-batch>');
const root=path.resolve(__dirname, '../..');
const qa=path.join(root, '.localbuild');
const proof=path.join(qa,'forge-proof-'+batch);
const prod=read(path.join(proof,'production.log'));
const sha=file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const jar='crownatlas-0.6.3.jar';
const hash=sha(path.join(proof,'mods',jar));
assert.equal(hash, sha(path.join(root,'build/libs',jar)), 'The JAR has changed since the production test');
function once(log,re){
    const found = [...log.matchAll(new RegExp(re,'gm'))];
    assert.equal(found.length,1,'Expected a single record matching '+re);
    return found[0];
}
function survey(id){
    const log=read(path.join(qa,id+'.log'));
    assert(!/pass=false|ATLAS_END errors=[1-9]|SKIP row|BUILD FAILED/.test(log),id+' reported a failure');
    once(log,/WEAVE available=true active=true brickSource=crownatlas:wayfarer/);
    once(log,/BEGIN world=AtlasQA-\S+ seed=143748 preset=crownatlas:main distance=12 simulation=6 /);
    once(log,/PRESET confirmed=crownatlas:main class=cn\.crownatlas\.MapGenerator/);
    once(log,/ATLAS_END errors=0 .*skipped=0/);
    once(log,/BUILD SUCCESSFUL/);
    return log;
}
const used=new Set();
function photo(profile,name){
    const file=path.join(qa,'atlas-qa-'+profile,'screenshots','atlas-'+name+'.png');
    const data=fs.readFileSync(file);
    assert(data.length>100 && data.toString('ascii',1,4)==='PNG',name+' missing image');
    assert(data.readUInt32BE(16)===1600 && data.readUInt32BE(20)===900,name+' wrong resolution');
    const signature=crypto.createHash('sha256').update(data).digest('hex');
    assert(!used.has(signature),name+' duplicate frame');
    used.add(signature);
}
assert(!prod.includes('ATLAS_PROOF FAILED'));
once(prod,/ATLAS_PROOF map=0\.6\.3 seed=143748 render=12 simulation=6/);
once(prod,/ATLAS_PROOF PASS preset=cn\.crownatlas\.MapGenerator/);
once(prod,/ATLAS_PROOF crossings=11 air=16 draft=4 netPanels=6/);
once(prod,/ATLAS_PROOF landfall=4 caldera=clear/);
const walk=survey(trek), quay=survey(ports);
assert(!/MARK name=|CAMERA_RETRY|autoJump=true/.test(walk),'A camera relocation or autojump was enabled');
once(walk,/autoJump=false table=1 probe=false/);
once(walk,/TREK_START anchors=\d+ xyz=\(0\.5, [\d.]+, 64\.5\)/);
once(walk,/TREK_DECK gangway=true deck=true bow=true/);
const [,distance,cm,elapsed,client,server]=once(walk,
    /TREK pass=true distance=([\d.]+) walkCm=(\d+) ticks=(\d+) .*wet=0 blocked=0 offFoot=0 clientStep=([\d.]+) serverStep=([\d.]+) jumps=0 pictures=25/);
assert(+distance>2400 && +distance<2600 && +cm>200000 && +client<1);
const pictures=[...walk.matchAll(/TREK_VIEW name=(\w+) xyz=\(([^)]+)\) day=(\d+) frame=(\d+)/g)];
const names='start inn east village lane note bend reedgate reed bridge toll mile timber hill snag valley coast white sail quay fork rig gangway deck bow'.split(' ');
assert.deepEqual(pictures.map(m=>m[1]),names);
pictures.forEach(([,name,xyz,time,n],i)=>{
    assert.equal(+n,i+1);
    assert(!i || +time>+pictures[i-1][3]);
    photo(trek,'trek_'+name);
});
const [x,y,z]=pictures.at(-1)[2].split(',').map(Number);
assert(Math.hypot(x-2372.5,z-77.5)<.47 && Math.abs(y-67)<.06);
let probes=0, samples=0;
for(let id=0;id<9;id++){
    const [,n,step]=once(prod,'ATLAS_PROOF port='+id+' passed lanes=6 channel=2401 signs=3 skiffs=0 samples=(\\d+) step=([\\d.]+)');
    assert(+n>0 && +step<=.6); samples+=+n;
    once(quay,'JETTY id='+id+' pass=true notices=3 boats=0 post=true');
    once(quay,'MOLE id='+id+' pass=true deck=\\d+ arches=\\d+ lights=\\d+ clear=1575 errors=0');
    const [,m,h]=once(quay,'HARBOUR_WALK id='+id+' pass=true routes=16/16 probes=(\\d+) maxStep=([\\d.]+)');
    assert(+m>0 && +h<=.6);probes+=+m;
    once(quay,'HARBOUR_WATER id='+id+' pass=true columns=2401 blocked=0 turn=33/33');
    once(quay,'HARBOUR id='+id+' pass=true routes=16/16 water=true');
    for(const angle of ['harbour','berth','mole']){
        const name=angle+'_'+id;
        once(quay,'SHOT view='+name+' end=false ');
        photo(ports,name);
    }
}
const timings={};
for(const tag of ['TREK_FRAMES to=all','TREK_SERVER']){
    const [,count,p50,p95,p99,peak,long]=once(walk,tag+' (?:frames|samples)=(\\d+).*?p50ms=(\\d+) p95ms=(\\d+) p99ms=(\\d+) maxMs=([\\d.]+) over100ms=(\\d+)');
    assert(+count>0 && +p50<=+p95 && +p95<=+p99);
    timings[tag.split(' ')[0]]={count:+count,p50ms:+p50,p95ms:+p95,p99ms:+p99,maxMs:+peak,over100ms:+long};
}
console.log(JSON.stringify({jar,sha256:hash,route:{distance:+distance,walkCm:+cm,ticks:+elapsed,
    clientStep:+client,serverStep:+server,jumps:0,bow:[x,y,z]},ports:9,lanes:54,columns:9*2401,
    probes,samples,images:used.size,timings},null,2));
