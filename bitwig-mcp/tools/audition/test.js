const assert = require('node:assert/strict');
const {rank} = require('./similarity.js');
const ref = {id:'a', plugin:'A', revision:'cat140-pad-g38-1234abcd-v1', noteOffSeconds:1,
  measurements:{peakDbfs:-6, rmsDbfs:-13, attackSeconds:.2, releaseSeconds:.4,
    sideMidDb:-6, bandEnergyRatios:[.9,.1,0,0], releaseReachesEnd:false}};
const close = {...ref, id:'b', plugin:'B', revision:ref.revision+'-xp1000-tail30',
  measurements:{...ref.measurements,peakDbfs:-46,rmsDbfs:-53}};
const far = {...close, id:'c', measurements:{...close.measurements,bandEnergyRatios:[.1,.9,0,0]}};
const rows = [ref,far,close,{...ref,id:'d'},{...close,id:'e',noteOffSeconds:.8},
  {...close,id:'f',measurements:{...close.measurements,releaseReachesEnd:true}}];
const hits = rank(rows,ref);
assert.deepEqual(hits.map(h=>h.row.id),['b','c']);
assert.equal(hits[0].score,1);
assert.ok(Math.abs(hits[1].score-(1-.5*Math.sqrt(.4)))<1e-12);
assert.equal(rank(rows,ref,false,false).length,4);
assert.equal(rank(rows,ref,true,false).find(h=>h.row.id==='e').same,false);
assert.equal(rank(rows,rows.at(-1)).length,0);

const {createFavorites}=require('./favorites.js');
const data=new Map();
const storage=()=>({getItem:k=>data.get(k), setItem:(k,v)=>data.set(k,v)});
const first=createFavorites(storage,assert.fail);
first.toggle(ref);
first.toggle(close);
const reopened=createFavorites(storage,assert.fail);
assert.deepEqual(rows.filter(reopened.has),[ref,close]);
assert.deepEqual(rank(rows.filter(reopened.has),ref).map(h=>h.row.id),['b']);
const backup=reopened.exportText();
reopened.toggle(close);
assert.equal(reopened.has(close),false);
assert.equal(reopened.merge(backup,rows),1);
assert.equal(reopened.merge('["not-in-library","a"]',rows),0);
assert.throws(()=>reopened.merge('["c",42]',rows));
assert.equal(reopened.has(far),false);
first.toggle(far);
reopened.read();
assert.equal(reopened.has(far),true);
let warned=false;
const memory=createFavorites(()=>{throw Error('disabled');},()=>warned=true);
memory.toggle(ref);
assert.ok(warned && memory.has(ref));

const initial=reopened.snapshot();
assert.deepEqual(initial.base,[]);
reopened.commit(initial,{scope:['a','b','d'],merged:['a','d']});
assert.deepEqual(first.snapshot(),{local:['a','c','d'],base:['a','d']});
assert.throws(()=>first.commit(initial,{scope:['a'],merged:[]}));
const state=first.snapshot();
first.toggle(ref);
assert.throws(()=>first.check(state));
first.commit(first.snapshot(),{scope:['a','b'],merged:['b']});
assert.deepEqual(reopened.snapshot(),{local:['b','c','d'],base:['b','d']});
assert.throws(()=>memory.snapshot());

const {createCollections}=require('./collections.js');
const groups=createCollections(storage,assert.fail);
groups.create('Pad');
groups.create('夜');
groups.set('Pad','a',true);
groups.set('夜','a',true);
groups.set('夜','b',true);
assert.throws(()=>groups.create('pad'));
assert.throws(()=>groups.create('FavORites'));
const again=createCollections(storage,assert.fail);
assert.deepEqual(again.snapshot('夜').local,['a','b']);
const expected=again.snapshot('Pad');
groups.set('Pad','c',true);
assert.throws(()=>again.commit(expected,{scope:['a'],merged:[]}));
again.commit(again.snapshot('Pad'),{scope:['a','b'],merged:['b']});
assert.deepEqual(again.snapshot('Pad').local,['b','c']);
assert.deepEqual(again.snapshot('Pad').base,['b']);
assert.deepEqual(again.snapshot('夜').local,['a','b']);
again.commit(again.snapshot('Remote'),{scope:['a','b'],merged:['a']});
assert.equal(again.has('Remote','a'),true);
const copy=createCollections(()=>({getItem:()=>null,setItem:()=>{}}),assert.fail);
copy.merge(again.exportText(),rows);
assert.ok(copy.has('夜','b') && copy.has('Pad','c'));

// Renames preserve the shared baseline, even after reload. Keep pending deletes out of exports.
again.rename(again.snapshot('Pad'),'Cloud');
const changed=createCollections(storage,assert.fail);
assert.equal(changed.snapshot('Cloud').remote,'Pad');
assert.deepEqual(changed.snapshot('Cloud').base,['b']);
assert.throws(()=>changed.create('Pad'));
assert.throws(()=>changed.rename(changed.snapshot('Cloud'),'夜'));
const renamed=changed.snapshot('Cloud');
changed.reconcile(renamed,{change:{action:'rename',from:'Pad',to:'Cloud'},identity:'id'});
assert.equal(changed.snapshot('Cloud').remote,'Cloud');
changed.reconcile(changed.snapshot('Cloud'),{change:{action:'accept',from:'Sky'},identity:'id'});
assert.deepEqual(changed.snapshot('Sky').local,['b','c']);
changed.remove(changed.snapshot('Sky'));
assert.ok(!changed.names().includes('Sky') && !changed.exportText().includes('Sky'));
assert.throws(()=>changed.create('Sky'));
changed.restore(changed.snapshot('Sky'));
assert.ok(changed.has('Sky','b'));
changed.remove(changed.snapshot('Sky'));
changed.reconcile(changed.snapshot('Sky'),{change:{action:'delete',from:'Sky'}});
assert.equal(changed.snapshot('Sky').exists,false);
changed.reconcile(changed.snapshot('Remote'),{change:{action:'forget',from:'Remote'}});
assert.deepEqual(changed.names(),['夜']);
changed.remove(changed.snapshot('夜'));
assert.deepEqual(changed.links(),[]);

const beforeBatch=groups.all();
changed.create('Offline');
assert.throws(()=>groups.checkAll(beforeBatch));
groups.checkAll(groups.all());
const syncPage=require('node:fs').readFileSync(require('node:path').join(__dirname,'../../src/main/resources/favorite-sync.html'),'utf8');
const jobsFor=require('node:vm').runInNewContext(syncPage.slice(syncPage.indexOf('function batchJobs'),syncPage.indexOf('async function syncAll'))+';batchJobs');
const group=(name,remote=null,identity='',removed=false)=>({name,remote,identity,removed,local:[],base:[]});
const remoteState=identity=>({identity,revision:'rev-'+identity});
const mixed=jobsFor([group('New'),group('Local','Old','a'),group('Both'),group('Moved','Moved','b'),
  group('Gone','Gone','c',true)],{Both:remoteState('d'),Old:remoteState('a'),Remote:remoteState('e'),NewName:remoteState('b'),Gone:remoteState('c')});
assert.deepEqual(Array.from(mixed,j=>j.target),['New','Local','Both','NewName','Gone','Remote']);
assert.deepEqual(Array.from(mixed,j=>j.change?.action),[undefined,'rename',undefined,'accept','delete',undefined]);
assert.deepEqual(Array.from(mixed,j=>j.create),[true,false,false,false,false,false]);
const previous=group('Old','Old','p');
assert.equal(jobsFor([previous],{})[0].change.action,'forget');
assert.ok(jobsFor([previous],{Unknown:remoteState('q')}).every(j=>j.ambiguous));
assert.ok(jobsFor([previous],{Old:remoteState('q')})[0].reason);
assert.ok(jobsFor([group('Local','Old','p')],{Other:remoteState('p')})[0].reason);
assert.ok(jobsFor([group('Local','Old','p')],{Old:remoteState('p'),Local:remoteState('q')})[0].reason);
assert.ok(jobsFor([group('Pad')],{pad:remoteState('q')}).every(j=>j.reason));
assert.equal(jobsFor([],{}).length,0);

// Stars are a separate destination even when a regular collection has the same display label.
const stars={local:['a','c'],base:['b','c']};
const combined=jobsFor([group('★ お気に入り')],{Remote:remoteState('r')},stars);
assert.equal(combined.length,3);
assert.equal(combined[0].favorite,true);
assert.equal(combined[0].entry,stars);
assert.deepEqual(Array.from(combined.slice(1),j=>j.target),['★ お気に入り','Remote']);
assert.ok(combined.slice(1).every(j=>!j.favorite));
assert.equal(jobsFor([],{}, {local:[],base:[]})[0].favorite,true);
assert.equal(jobsFor([previous],{Old:remoteState('q')},stars)[1].reason!==undefined,true);
assert.equal(jobsFor([previous],{Old:remoteState('p')}).some(j=>j.favorite),false);

const {autoHold,requiresSave}=require('node:vm').runInNewContext(
  syncPage.slice(syncPage.indexOf('function autoHold'),syncPage.indexOf('function automatic('))+';({autoHold,requiresSave})');
assert.ok(autoHold(mixed[4]));
assert.ok(autoHold(jobsFor([previous],{})[0]));
assert.ok(autoHold({ambiguous:true}));
assert.ok(autoHold({change:{action:'rename'},entry:{identity:''}}));
assert.equal(autoHold(mixed[1]),'');
const aligned={matched:['b','c'],merged:['b','c'],changes:[]};
assert.equal(requiresSave(combined[0],aligned),false);
assert.equal(requiresSave(combined[0],{...aligned,changes:[{}]}),true);
assert.equal(requiresSave(combined[0],{...aligned,merged:['b']}),true);
assert.equal(requiresSave(mixed[0],aligned),true);

const interpret=require('./language').createLanguage(require('../../src/main/resources/preset-language.json'));
const bright={category:'Plucks',search:'spire',measurements:{bandEnergyRatios:[0,0,0,1],sideMidDb:-3,attackSeconds:.1,releaseSeconds:.05}};
const dark={...bright,measurements:{...bright.measurements,bandEnergyRatios:[1,0,0,0],releaseReachesEnd:true}};
assert.equal(interpret('明るくて余韻が短いプラックを探してください').score(bright),9500);
assert.equal(interpret('明るくて余韻が短いプラック').score(dark),0);
assert.equal(interpret('明るいパッド').score(bright),-1);
assert.equal(interpret('低音が強すぎないベース').score({...bright,category:'Bass'}),10000);
assert.equal(interpret('明るいプラック','keyword').score(bright),-1);
assert.equal(interpret('ピアノ').score({category:'Electric Piano'}),0);
assert.equal(interpret('エレピ').score({category:'Piano'}),-1);
assert.deepEqual(interpret('Kawaii Future Bass向けの柔らかく明るいPluck').terms,[]);
assert.deepEqual(interpret('Spireの明るいプラック').plugins,['Spire']);
assert.equal(interpret('Spireの明るいプラック').score({...bright,plugin:'Hive',search:'inspire'}),-1);
assert.deepEqual(interpret('キラキラした可愛いプラック').terms,[]);
assert.equal(interpret('動きのあるプラック').score({...bright,tone:{movement:85,brightness:60}}),8500);
assert.equal(interpret('ノイズの少ないプラック').score({...bright,tone:{noise:5,brightness:60}}),9500);
