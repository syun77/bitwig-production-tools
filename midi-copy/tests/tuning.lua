-- Run standalone from midi-copy, or as a private simulated receiver from JUnit.
SV={QUARTER=480.0}
local p={undos=0}
function p:hasScriptData() return false end
function p:newUndoRecord() self.undos=self.undos+1 end
function p:getNumTracks() return 1 end
function p:getTrack() return self end
function p:getNumGroups() return self.shared and 2 or 1 end
function p:getGroupReference(i)
  return {getTarget=function() return p end, isInstrumental=function() return false end,
    getTimeOffset=function() return 480.0+(i-1)*4800 end,getPitchOffset=function() return 0 end}
end
function p:getUUID() return string.rep("a",32) end
function p:getNumNotes() return 2 end
function SV:getProject() return p end
function SV:create() return {getUUID=function() return string.rep("b",32) end} end
local pending
function SV:setTimeout(_,f) pending=f end
local notes={}
for i=1,2 do
  local n={detune=0,att={dF0VbrMod=0,expValueX=0,expValueY=0,
    phonemes={{strength=0.5,position=0.2},{strength=0.75}}}}
  function n:getLyrics() return "あ" end
  function n:getPhonemes() return "" end
  function n:getPitch() return 60 end
  function n:getOnset() return (i-1)*480 end
  function n:getDuration() return 480 end
  function n:getDetune() return self.detune end
  function n:setDetune(x) self.detune=x end
  function n:getAttributes() return self.att end
  function n:setAttributes(t)
    for k,v in pairs(t) do
      if k=="expValueY" and v==0.875 then error("simulated failure") end
      self.att[k]=v
    end
  end
  notes[i]=n
end
function p:getNote(i) return notes[i] end
local lanes={}
function p:getParameter(name)
  if lanes[name] then return lanes[name] end
  local lane={points={}}
  if name=="loudness" then lane.points={[0]=-1,[960]=2} end
  function lane:getAllPoints()
    local a={}
    for b,v in pairs(self.points) do a[#a+1]={b,v} end
    table.sort(a,function(x,y) return x[1]<y[1] end)
    return a
  end
  function lane:add(b,v) self.points[b]=v end
  function lane:remove(b) self.points[b]=nil end
  lanes[name]=lane
  return lane
end
local file=assert(io.open("synthv/BitwigReceiver.lua"))
local source=file:read("*a")
file:close()
if arg[1] then
  assert(arg[1]:match("^/") and not arg[1]:find('"'))
  assert(load((source:gsub("__MAILBOX__",function() return arg[1].."/" end))))()
  main()
  print("ready")
  io.flush()
  while io.read() do pending(); print("polled"); io.flush() end
  return
end
local handle=assert(load(source.."\nidentity=SV:getProject():getUUID(); return handle"))()
local function get() return handle("tuning",{"header","1","3","modes\tSoft A"}) end
local function set(snapshot,patch)
  local lines={"header","1","3","modes\tSoft A"}
  for l in (snapshot.."\n"..patch.."\n"):gmatch("([^\n]+)\n") do lines[#lines+1]=l end
  return handle("tune",lines)
end
local wire=get()
local mode="C\t"..p:getUUID().."\tvocalMode_Soft A\t720\t65"
assert(set(wire,mode)=="verified=1")
assert(p:getParameter("vocalMode_Soft A").points[240]==65)
wire=get()
p.undos=0
local lane=p:getParameter("loudness")
local c="C\t"..p:getUUID().."\tloudness\t"
assert(not pcall(set,wire,c.."1440\t-") and p.undos==0)
assert(not pcall(set,wire,"A\t0\tdetune\t7\nA\t1\texpValueY\t0.875"))
assert(get()==wire and p.undos==1)
assert(set(wire,"A\t0\tphoneme.1.strength\t0.25\n"..c.."480\t-\n"..c.."720\t1")=="verified=3")
assert(notes[1].att.phonemes[2].strength==0.25 and notes[1].att.phonemes[1].strength==0.5)
assert(not lane.points[0] and lane.points[240]==1 and lane.points[960]==2)
assert(not pcall(set,wire,"A\t0\tdetune\t7") and p.undos==2)
p.shared=true
assert(not pcall(get))
print("SV2 tuning mock passed")
