const fs = require("node:fs"), vm = require("node:vm"), assert = require("node:assert/strict");
const sends = [], leds = [], tasks = [];
let browser = "", commits = 0;
const notices = [], ports = [];
const socket = {
  send(data) { sends.push(String.fromCharCode(...data)); },
  setReceiveCallback(fn) { this.receive = fn; },
  setDisconnectCallback(fn) { this.lost = fn; },
  disconnect() {this.lost();}
};
const context = {
  host: {
    setShouldFailOnDeprecatedUse(){}, defineController(){}, defineMidiPorts(){},
    connectToRemoteHost(host,port,fn) {assert.equal(host,"127.0.0.1");ports.push(port);fn(socket);},
    scheduleTask(fn){tasks.push(fn);}, showPopupNotification(text){notices.push(text);}
  },
  loadAPI(){}, println(){},
  midiOut:{sendMidi(...args){leds.push(args);}},
  popupBrowser:{title:()=>({get:()=>browser}),commit(){commits++;}}
};
vm.runInNewContext(fs.readFileSync(process.argv[2] || "../x-touch-mini/script/XToutchMini.control.js","utf8"),context);
const midi = context.onMidi;
const transportCalls = [];
context.transport = {
  togglePlay() {transportCalls.push("togglePlay");},
  stop() {transportCalls.push("stop");}
};
midi(144,87,127);
midi(144,45,127);
assert.deepEqual(ports,[61178]);
assert.deepEqual(sends.splice(0),["@4\n","@5,0,0\n"]);
socket.receive(Buffer.from("0,0,0,0,0,0,0,0,0,0,0,0,0"));
assert.equal(context.reviewLink.active,true);
assert.equal(context.isPressedShift,false);
for (let knob = 3; knob < 8; knob++) {
  midi(176, 16 + knob, 2);
  midi(176, 16 + knob, 65);
  assert.deepEqual(sends.splice(0), [`@2,${knob},2\n`, `@2,${knob},-1\n`]);
}
for (const pinned of [1,0]) {
  socket.receive(Buffer.from(`0,0,0,0,0,0,0,0,${pinned},0,0,0,0`));
  assert.deepEqual(leds.filter(x=>x[1]===89).at(-1),[144,89,pinned*127]);
}
context.currentTransportPos=264.125;
context.isPlaying=true;
context.sendTransportPosition();
context.isPlaying=false;
context.currentTransportPos=4;
context.sendTransportPosition();
assert.deepEqual(sends.splice(0),["@5,1,253560\n","@5,0,3840\n"]);
for(const key of [89,35,36,41,43,44]) midi(144,key,127);
assert.deepEqual(sends.splice(0),["@3,89\n","@3,35\n","@3,36\n","@3,41\n","@3,43\n","@3,44\n"]);
midi(176,17,1);
midi(144,32,127);
assert.deepEqual(sends.splice(0),["@2,1,1\n","@3,32\n"]);
midi(144,45,127);
assert.equal(context.reviewLink,null);
while(tasks.length) tasks.shift()();
leds.length=0;
midi(144,87,127);
browser = "open";
midi(144,45,127);
assert.equal(commits,1);
assert.equal(context.reviewLink,null);
browser = "";
midi(144,87,0);
midi(144,45,127);
assert.equal(ports.at(-1),61178);
context.sendTransportPosition();
assert.deepEqual(sends,["@1\n"]);
assert.equal(context.reviewLink.active,false);
socket.receive(Buffer.from("0,50,127,0,0,0,127,0,0,0,0,0"));
assert.equal(context.reviewLink.active,false);
const state = Buffer.from("0,127,0,0,50,0,127,0,0,0,0,0,0");
socket.receive(state);
assert.equal(context.reviewLink.active,true);
assert(leds.some(([s,k,v])=>s===176 && k===49 && v===43));
midi(176,16,65);
assert(!leds.some(([s,k,v])=>s===144 && [89,90,40,41,42].includes(k) && v));
midi(144,89,127);
midi(144,89,0);
socket.receive(Buffer.from("0,127,0,0,50,0,127,0,1,0,0,0,0"));
assert(leds.some(([s,k,v])=>s===144 && k===89 && v===127));
midi(224,0,100);
assert.deepEqual(sends.slice(-2),["@2,0,-1\n","@3,89\n"]);
for(const [note,decision] of [[90,3],[40,1],[41,2]]) {
  midi(144,note,127);
  assert.equal(sends.at(-1),"@3,"+note+"\n");
  leds.length=0;
  socket.receive(Buffer.from("0,127,0,0,50,0,127,0,0,"+decision+",0,0,0"));
  assert.deepEqual(leds.filter(([s,k,v])=>s===144 && v && k!==45).map(x=>x[1]),[note]);
}
for(const n of [43,44,87,91]) {
  midi(144,n,127);
  midi(144,n,0);
  assert.equal(sends.at(-1),"@3,"+n+"\n");
}
for(const lit of [1,0,1,1]) {
  socket.receive(Buffer.from("0,127,0,0,50,0,127,0,"+lit+",0,0,0,0"));
  assert.deepEqual(leds.filter(x=>x[1]===89).at(-1),[144,89,lit*127]);
}
for(const active of [87,91]) {
  socket.receive(Buffer.from("0,127,0,0,50,0,127,0,0,0,0,"+(active===87?"1,0":"0,1")));
  for(const note of [87,91,92])
    assert.deepEqual(leds.filter(x=>x[1]===note).at(-1),[144,note,note===active?127:0]);
}
const before=sends.length;
for(const n of [42,92,86,95,94,93]) {
  midi(144,n,127);
  midi(128,n,0);
}
assert.deepEqual(transportCalls,["togglePlay","stop"]);
assert.equal(sends.length,before);
context.isPlaying=true;
context.updatePlayingLED();
assert.deepEqual(leds.at(-1),[144,94,127]);
socket.receive(state);
assert.deepEqual(leds.filter(x=>x[1]===94).at(-1),[144,94,127]);
midi(144,45,127);
assert.equal(context.reviewLink,null);
assert(leds.some(([s,k,v])=>s===176 && k===49 && v===0));
midi(144,45,127);
socket.receive(state);
while(tasks.length) tasks.shift()();
assert.equal(context.reviewLink,null);
console.log("Controller OK");
let bpm = 143;
const writes = [];
context.transport.tempo = () => ({getRaw:()=>bpm,setRaw:value=>writes.push(value)});
const ranges = [], seeks = [];
context.arrangerHorizontalScrollbar = {zoomToContentRegion:(a,b)=>ranges.push([a,b])};
context.transport.setPosition = beat=>seeks.push(beat);
vm.runInNewContext('markerCache.push({id:0,name:"終@曲",position:48,exists:true},{id:1,name:"",position:0,exists:true},{id:2,name:"A",position:12,exists:true},{id:3,name:"deleted",position:11,exists:false})',context);
context.currentTransportPos=8;
midi(144,88,127);
midi(144,45,127);
assert.match(sends.pop(),/^@5,[01],7680/);
const snapshot=()=>JSON.parse(sends.at(-1).slice(3));
assert.equal(snapshot().timeline,true);
socket.receive(state);
midi(144,32,127);
assert.equal(snapshot().timeline,false);
assert.equal(sends.at(-1).slice(0,3),"@6,");
assert.deepEqual(snapshot().markers.map(m=>m.name),["","A","終@曲"]);
assert.equal(snapshot().selected,1);
assert.equal(snapshot().tempo,143000);
socket.receive(state);
context.sendNavigation(context.reviewLink);
assert.equal(sends.at(-1),"@6\n");
midi(176,17,1);
midi(176,16,1);
midi(176,16,1);
midi(176,16,65);
socket.receive(Buffer.from("N,1,1"));
assert.deepEqual(seeks,[12,48,12,0]);
assert.deepEqual(ranges,[[8,40],[44,76],[8,40],[0,32]]);
vm.runInNewContext('markerCache[0].exists=false',context);
socket.receive(Buffer.from("N,1,0"));
assert.equal(seeks.length,4);
context.sendNavigation(context.reviewLink);
assert.equal(snapshot().revision,2);
socket.receive(Buffer.from("N,1,2"));
assert.equal(seeks.length,4);
vm.runInNewContext('markerCache.length=0',context);
context.sendNavigation(context.reviewLink);
assert.deepEqual(snapshot().markers,[]);
for(const bad of ["B,10000","B,999001","B,-80000","B,80.1"]) socket.receive(Buffer.from(bad));
assert.deepEqual(writes,[]);
for(const target of [80,143,122.125]) {
  const old=bpm;
  socket.receive(Buffer.from("B,"+Math.round(target*1000)));
  socket.receive(Buffer.from("B,90000"));
  assert.equal(writes.at(-1),target);
  tasks.pop()();
  assert.equal(context.reviewLink.swap.previous,Math.round(old*1000));
  bpm=target;
  tasks.pop()();
  assert.equal(snapshot().tempo,Math.round(bpm*1000));
  assert.equal(snapshot().previousTempo,Math.round(old*1000));
}
bpm=141;
context.sendNavigation(context.reviewLink);
assert.equal(snapshot().tempo,141000);
assert.equal(snapshot().previousTempo,undefined);
socket.receive(Buffer.from("B,80000"));
for(let i=0;i<10;i++) tasks.pop()();
assert.equal(snapshot().previousTempo,0);
assert.equal(snapshot().tempo,141000);
midi(176,16,1);
assert.equal(seeks.length,4);
context.currentTransportPos=8.25;
socket.receive(Buffer.from("P,3"));
assert.equal(seeks.length,4);
socket.receive(Buffer.from("T"));
assert.equal(context.reviewLink.timeline,true);
assert.match(sends.at(-1),/^@5,[01],7920/);
midi(176,16,1);
midi(176,16,1);
midi(176,16,65);
socket.receive(Buffer.from("P,264"));
midi(176,16,65);
socket.receive(Buffer.from("P,0"));
midi(176,16,65);
for (const bad of ["P,-1","P,3.1","P,1000000000"]) socket.receive(Buffer.from(bad));
assert.deepEqual(seeks.slice(4),[9,10,9,264,263,0,0]);
assert.deepEqual(ranges.at(-1),[0,32]);
midi(144,32,127);
assert.equal(snapshot().timeline,false);
midi(144,45,127);
assert.equal(context.reviewLink,null);
console.log("Navigation OK");
