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
context.currentTransportPos=264.125;
context.isPlaying=true;
context.sendComparePosition();
context.isPlaying=false;
context.currentTransportPos=4;
context.sendComparePosition();
assert.deepEqual(sends.splice(0),["@5,1,253560\n","@5,0,3840\n"]);
for(const key of [35,41,43,44]) midi(144,key,127);
assert.deepEqual(sends.splice(0),["@3,35\n","@3,41\n","@3,43\n","@3,44\n"]);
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
context.sendComparePosition();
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
