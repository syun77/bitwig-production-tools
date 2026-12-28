-- Installed with the private mailbox path filled in by bridge/sv2.py.
local root = "__MAILBOX__"
local panel = "__MODE__" == "panel"
local session, identity, last, owner
local status = "Starting"
local initialized = false
local Q = SV.QUARTER

function getClientInfo()
  if panel then
    return {name="Bitwig Receiver Panel", type="SidePanelSection", author="Bitwig MIDI Copy Tools",
            versionNumber=5, minEditorVersion=0x020102}
  end
  return {name="Bitwig MIDI Receiver", category="Bitwig MIDI Copy",
          author="Bitwig MIDI Copy Tools", versionNumber=5, minEditorVersion=0x020000}
end

local function write(path, data)
  local f = assert(io.open(path, "w"))
  assert(f:write(data, "\n"))
  assert(f:close())
end

local function destination()
  local p = SV:getProject()
  assert(p:getNumTracks() == 1, "Expected one SV track")
  local t = p:getTrack(1)
  local main = t:getGroupReference(1)
  assert(not main:isInstrumental(), "Expected vocal track")
  return p, t, main:getTarget():getUUID()
end

local function ticks(value)
  local n = tonumber(value)
  assert(n and n >= 0 and n < 1000000, "Invalid beat")
  return math.floor(n * Q + 0.5)
end

local function transfer(p, t, lines, probe)
  local offset, name = ticks(lines[2]), lines[3]
  assert(name and #name > 0 and #name <= 255 and #lines >= 4 and #lines <= 2003, "Invalid clip")
  local group = SV:create("NoteGroup")
  local uuid = group:getUUID()
  group:setName(name)
  local notes, finish = {}, 0
  for i=4,#lines do
    local pitch, start, length = lines[i]:match("^(%d+) ([%d%.]+) ([%d%.]+)$")
    pitch, start, length = tonumber(pitch), ticks(start), ticks(length)
    assert(pitch and pitch <= 127 and length > 0 and start >= finish, "Invalid or polyphonic notes")
    finish = start + length
    notes[#notes+1] = {pitch,start,length}
    local n = SV:create("Note")
    n:setPitch(pitch)
    n:setTimeRange(start,length)
    n:setLyrics("la")
    group:addNote(n)
  end
  for i=1,t:getNumGroups() do
    local ref = t:getGroupReference(i)
    local g = ref:getTarget()
    for j=1,g:getNumNotes() do
      local n = g:getNote(j)
      local start = ref:getTimeOffset() + n:getOnset()
      assert(start >= offset + finish or start+n:getDuration() <= offset, "Destination occupied")
    end
  end

  local before, library = t:getNumGroups(), p:getNumNoteGroupsInLibrary()
  p:newUndoRecord()
  p:addNoteGroup(group)
  local ok, result = pcall(function()
    local ref = SV:create("NoteGroupReference", group)
    ref:setTimeOffset(offset)
    t:addGroupReference(ref)
    for i=1,t:getNumGroups() do
      local r = t:getGroupReference(i)
      local g = r:getTarget()
      if g:getUUID() == uuid then
        assert(r:getTimeOffset()==offset and g:getNumNotes()==#notes, "Group mismatch")
        for j,a in ipairs(notes) do
          local n = g:getNote(j)
          assert(n:getPitch()==a[1] and n:getOnset()==a[2] and n:getDuration()==a[3], "Note mismatch")
        end
        return "verified="..#notes.." beat="..(offset/Q)
      end
    end
    error("Missing group")
  end)
  if probe or not ok then
    for i=1,p:getNumNoteGroupsInLibrary() do
      if p:getNoteGroup(i):getUUID()==uuid then
        p:removeNoteGroup(i)
        break
      end
    end
    assert(before==t:getNumGroups() and library==p:getNumNoteGroupsInLibrary(), "Check cleanup")
    result = result.." removed=true"
  end
  assert(ok, result)
  return result
end

local function retake(p, rows, refs, lines, state, preview)
  local mode, offset, count = (lines[4] or ""):match("^(%a+) (%d+) (%d+)$")
  assert(mode=="timing" or mode=="pitch" or mode=="timbre" or mode=="all", "Invalid mode")
  offset, count = tonumber(offset), tonumber(count)
  assert(count>0 and (count==1 or (offset==0 and count==#rows))
    and offset+count<=#rows and #lines==#rows+4, "Invalid retake selection")
  local targets = {}
  for i,a in ipairs(rows) do
    assert(lines[i+4]==a.guard.."\t"..a.old, "Destination changed")
    if i>offset and i<=offset+count then
      assert(refs[a.id]==1, "Shared note group")
      local list = a.note:getRetakes()
      targets[#targets+1] = {row=a, list=list, before=list:getNumTakes()}
    end
  end
  if preview then return "ready="..count end

  p:newUndoRecord()
  local ids = {}
  local ok, err = pcall(function()
    for i,v in ipairs(targets) do
      local id = v.list:generateTake(mode=="all" or mode=="timing",
        mode=="all" or mode=="pitch", mode=="all" or mode=="timbre")
      assert(type(id)=="number" and id>0 and id%1==0, "Invalid take ID")
      ids[i] = id
      assert(v.list:getNumTakes()==v.before+1, "Take count mismatch")
    end
    for i,v in ipairs(targets) do
      v.list:setActiveTake(ids[i])
      assert(state(v.row)==v.row.guard and v.row.note:getLyrics()==v.row.old,
        "Note changed during retake")
    end
  end)
  if not ok then
    -- Never remove a pre-existing take. The API cannot read the old active ID.
    for i=#ids,1,-1 do
      pcall(function() targets[i].list:deleteTake(ids[i]) end)
    end
    error("Retake failed; check active takes and Undo in SV2 before retrying: "..tostring(err))
  end
  return "generated="..table.concat(ids,",")
end

-- Rows carry an optimistic edit guard (group, index, timing, pitch, phonemes, lyrics).
-- The first line of the reply is a count. The final marker detects partial file reads.
local function noteRequest(p, t, lines, action)
  local edit = action=="lyrics"
  local first, limit = ticks(lines[2]), ticks(lines[3])
  assert(first < limit, "Invalid beat range")
  local rows, refs = {}, {}
  for i=1,t:getNumGroups() do
    local ref = t:getGroupReference(i)
    local group = ref:getTarget()
    local id = group:getUUID()
    refs[id] = (refs[id] or 0) + 1
    for j=1,group:getNumNotes() do
      local n = group:getNote(j)
      local start = ref:getTimeOffset() + n:getOnset()
      if start >= first and start < limit then
        rows[#rows+1] = {note=n, id=id, index=j, start=start, ref=ref, old=n:getLyrics()}
      end
    end
  end
  assert(#rows <= 2000, "Too many notes")
  table.sort(rows, function(a,b) return a.start < b.start end)
  local function state(a)
    local n = a.note
    local ph = n:getPhonemes()
    assert(not (ph..n:getLyrics()):find("[%c]"), "Unsupported control character")
    return string.format("%s\t%d\t%d\t%d\t%d\t%s", a.id, a.index,
      a.ref:getTimeOffset()+n:getOnset(), n:getDuration(), n:getPitch()+a.ref:getPitchOffset(), ph)
  end
  local result = {string.format("%d %d", #rows, Q)}
  if edit then assert(#rows > 0 and #lines == #rows+3, "Note count changed") end
  for i,a in ipairs(rows) do
    assert(i==1 or rows[i-1].start < a.start, "Ambiguous simultaneous notes")
    a.guard = state(a)
    local row = a.guard.."\t"..a.old
    if edit then
      assert(refs[a.id]==1, "Shared note group")
      local prefix = row.."\t"
      local line = lines[3+i]
      assert(line:sub(1,#prefix)==prefix, "Destination changed")
      a.new = line:sub(#prefix+1)
      assert(#a.new>0 and not a.new:find("[%c]"), "Invalid lyric")
    else
      result[#result+1] = row
    end
  end
  if action=="retake" or action=="checkretake" then
    return retake(p, rows, refs, lines, state, action=="checkretake")
  end
  if not edit then return table.concat(result,"\n").."\nEND" end
  local changed = 0
  p:newUndoRecord()
  local ok, err = pcall(function()
    for _,a in ipairs(rows) do
      if a.new~=a.old then changed=changed+1 end
      a.note:setLyrics(a.new)
    end
    for _,a in ipairs(rows) do
      assert(a.note:getLyrics()==a.new and state(a)==a.guard, "Verification failed")
    end
  end)
  if not ok then
    for _,a in ipairs(rows) do
      if a.note:getLyrics()~=a.old then a.note:setLyrics(a.old) end
    end
    error(err)
  end
  return "verified="..#rows.." changed="..changed
end

local bindingKey = "io.github.march7.bitwigmcp.channelId"

local function binding(p)
  if not p:hasScriptData(bindingKey) then return "-" end
  local uuid = p:getScriptData(bindingKey)
  assert(type(uuid)=="string" and uuid:match("^[%x%-]+$"), "Invalid stored channel UUID")
  return uuid
end

local function handle(action, lines)
  local p,t,id = destination()
  assert(id==identity, "SV project changed")
  if action=="stop" then return "stopped" end
  if action=="ping" then
    return "groups="..t:getNumGroups().." library="..p:getNumNoteGroupsInLibrary()
      .." channel="..binding(p)
  end
  if action=="bind" then
    local uuid = lines[3]
    assert(#lines==3 and binding(p)==lines[2], "Binding changed")
    assert(#uuid==36 and uuid:match("^[%x%-]+$"), "Invalid channel UUID")
    if uuid~=lines[2] then
      p:newUndoRecord()
      p:setScriptData(bindingKey, uuid)
    end
    assert(binding(p)==uuid, "Binding verification failed")
    return uuid
  end
  if action=="notes" or action=="lyrics" or action=="retake" or action=="checkretake" then
    return noteRequest(p,t,lines,action)
  end
  assert(action=="send" or action=="probe", "Unknown request")
  return transfer(p,t,lines,action=="probe")
end

local function readFirst(path)
  local f = io.open(path, "r")
  if not f then return nil end
  local value = f:read("*l")
  f:close()
  return value
end

local function display(message)
  status = message
  if panel then SV:refreshSidePanel() end
end

local function finish()
  if panel then display("Stopped - use manual start")
  else SV:finish() end
end

local function poll()
  local path = root..session
  local claim = readFirst(owner)
  if claim ~= session then
    if claim and claim:match("^"..session.." %x+$") then
      -- Answer a second start without touching any pending MCP request.
      write(owner, session)
    else
      write(path..".ready", "inactive")
      finish()
      return
    end
  end
  local f = io.open(path..".request", "r")
  if f then
    local data = f:read(131073)
    f:close()
    if data and #data<=131072 then
      local lines = {}
      for line in data:gmatch("([^\n]*)\n") do lines[#lines+1]=line end
      local id, action, expires = (lines[1] or ""):match("^(%x+) (%a+) (%d+)$")
      if id and id~=last and tonumber(expires)>=os.time() then
        last=id
        local ok, result = pcall(handle,action,lines)
        write(path..".reply",id.." "..(ok and "OK " or "ERROR ")..tostring(result))
        if action=="stop" then
          write(path..".ready", "inactive")
          finish()
          return
        end
      end
    end
  end
  SV:setTimeout(250,poll)
end

local function start()
  local _,_,id = destination()
  identity=id
  local key = id:gsub("[^%x]","")
  assert(#key==32, "Invalid group id")
  owner=root..key..".owner"
  local token=SV:create("NoteGroup"):getUUID():gsub("[^%x]","")
  assert(#token==32 and os.time()>0, "Missing session or clock")

  local function claim()
    local _,_,current = destination()
    assert(current==identity, "SV project changed")
    session=token
    write(owner, session)
    write(root..session..".ready",session.." v2")
    display("Connected: "..session:sub(1,12))
    poll()
  end

  -- A previous host may have exited without leaving a final callback. Ask
  -- the old poller to clear a nonce before deciding to replace its session.
  local previous = (readFirst(owner) or ""):match("^(%x+)")
  if not previous or #previous~=32 then claim(); return end
  local challenge=previous.." "..token
  write(owner, challenge)
  SV:setTimeout(1000, function()
    local value = readFirst(owner)
    if value == challenge then
      write(root..previous..".ready","inactive")
      claim()
    else
      display("Active: "..(value or previous):sub(1,12))
      if not panel then SV:finish() end
    end
  end)
end

function main()
  start()
end

function getSidePanelSectionState()
  if not initialized then
    initialized = true
    -- The host restores the project after loading script metadata.
    SV:setTimeout(1000, function()
      local ok, err = pcall(start)
      if not ok then display("Unavailable: "..tostring(err)) end
    end)
  end
  return {title="Bitwig MIDI Receiver", rows={{type="Label",text=status}}}
end
