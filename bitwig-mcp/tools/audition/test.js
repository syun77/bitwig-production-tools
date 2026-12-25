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
