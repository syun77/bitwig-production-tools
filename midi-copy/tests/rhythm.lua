-- Run from midi-copy. Synthetic monophonic notes, no SV installation required.
SV = {QUARTER=480}
local file = assert(io.open("synthv/BitwigReceiver.lua"))
local request = assert(load(file:read("*a").."\nreturn noteRequest"))()
file:close()
local project = {undos=0}
function project:newUndoRecord() self.undos=self.undos+1 end
local track = {groups=1, notes={}}
function track:getNumGroups() return self.groups end
function track:getGroupReference(i)
  return {getTarget=function() return track end, getTimeOffset=function() return i*480 end,
    getPitchOffset=function() return 3 end}
end
function track:getUUID() return "g" end
function track:getNumNotes() return #self.notes end
function track:getNote(i) return self.notes[i] end
function track:removeNote(i) table.remove(self.notes,i) end
function track:addNote(n)
  assert(n.lyric~=self.fail, "injected failure")
  table.insert(self.notes,n)
  table.sort(self.notes,function(a,b) return a.start<b.start end)
end
function SV:create(kind)
  assert(kind=="Note")
  local n={lyric="la"}
  function n:getPitch() return self.pitch end
  function n:setPitch(v) self.pitch=v end
  function n:getOnset() return self.start end
  function n:getDuration() return self.duration end
  function n:setTimeRange(s,d) self.start,self.duration=s,d end
  function n:getLyrics() return self.lyric end
  function n:setLyrics(v) self.lyric=v end
  function n:getPhonemes() return "" end
  return n
end
local function add(s,d,p)
  local n=SV:create("Note")
  n:setTimeRange(s,d)
  n:setPitch(p)
  track:addNote(n)
end
add(0,480,63)
add(480,480,64)
add(960,240,65)
local lines={"header","2","3","1","g\t2\t960\t480\t67\t\tla",
             "1\t960\t240\tか","1\t1200\t120\tき","1\t1320\t120\tく"}
local function run(action) return request(project,track,lines,action or "rhythm") end
local before=run("notes")
assert(run("checkrhythm")=="ready=3" and run("notes")==before and project.undos==0)
track.groups=2
assert(not pcall(run))
track.groups=1
lines[3]="2.9"
assert(not pcall(run))
lines[3]="3"
lines[7]="1\t1199\t120\tき"
assert(not pcall(run))
lines[7]="1\t1200\t120\tき"
track.notes[2].pitch=61
assert(not pcall(run))
track.notes[2].pitch=64
assert(project.undos==0)
track.fail="く"
assert(not pcall(run) and run("notes")==before and #track.notes==3)
track.fail=nil
assert(run()=="verified=3" and project.undos==2 and #track.notes==5)
assert(track.notes[1].lyric=="la" and track.notes[5].lyric=="la")
assert(track.notes[3].pitch==64 and track.notes[3].start==720)
assert(track.notes[4].lyric=="く" and not pcall(run))
lines={"header","2","3","3","g\t2\t960\t240\t67\t\tか","g\t3\t1200\t120\t67\t\tき",
  "g\t4\t1320\t120\t67\t\tく","1\t960\t240\tか","2\t1200\t120\tき","3\t1320\t120\tく"}
assert(run()=="verified=3" and project.undos==2)
lines[8]="1\t960\t200\tか"
lines[9]="2\t1160\t160\tき"
assert(run()=="verified=3" and project.undos==3)
assert(track.notes[3].start==680 and track.notes[3].duration==160)
print("Rhythm OK")
