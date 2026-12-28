-- Run from midi-copy with lua tests/retake.lua. No live project or mailbox.
SV = {QUARTER=480}
local file = assert(io.open("synthv/BitwigReceiver.lua"))
local request = assert(load(file:read("*a").."\nreturn noteRequest"))()
file:close()
local project = {undos=0}
function project:newUndoRecord() self.undos=self.undos+1 end
local notes = {}
for i=1,3 do
  local n = {takes=1}
  function n:getOnset() return (i-1)*480 end
  function n:getDuration() return 240 end
  function n:getPitch() return 60+i end
  function n:getLyrics() return "あ" end
  function n:getPhonemes() return "" end
  function n:getRetakes() return self end
  function n:getNumTakes() return self.takes end
  function n:generateTake(t,p,v)
    assert(not self.fail)
    self.flags={t,p,v}
    self.takes=self.takes+1
    return self.takes-1
  end
  function n:setActiveTake(id) self.active=id end
  function n:deleteTake(id) assert(id==self.takes-1); self.takes=self.takes-1 end
  notes[i]=n
end
local track = {groups=1}
function track:getNumGroups() return self.groups end
function track:getGroupReference(i)
  return {getTarget=function() return track end, getTimeOffset=function() return (i-1)*4800 end,
    getPitchOffset=function() return 0 end}
end
function track:getUUID() return "uuid" end
function track:getNumNotes() return #notes end
function track:getNote(i) return notes[i] end
local lines={"header","0","2","all 0 2","uuid\t1\t0\t240\t61\t\tあ","uuid\t2\t480\t240\t62\t\tあ"}
local function run() return request(project,track,lines,"retake") end
assert(request(project,track,lines,"checkretake")=="ready=2")
assert(project.undos==0 and notes[1].takes==1)
track.groups=2
assert(not pcall(run))
track.groups=1
lines[6]=lines[6].."x"
assert(not pcall(run) and project.undos==0)
lines[6]=lines[6]:sub(1,-2)
assert(run()=="generated=1,1" and project.undos==1)
for i=1,2 do
  local n=notes[i]
  assert(n.active==1 and n.flags[1] and n.flags[2] and n.flags[3])
end
for i,mode in ipairs({"timing","pitch","timbre"}) do
  lines[4]=mode.." 1 1"
  assert(run()=="generated="..(i+1))
  for j=1,3 do assert(notes[2].flags[j]==(i==j)) end
end
assert(notes[1].takes==2 and notes[3].takes==1)
notes[2].fail=true
lines[4]="all 0 2"
assert(not pcall(run) and notes[1].takes==2)
print("SV2 retake mock passed")
