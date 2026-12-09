
local WATCH_START  = 0x8000
local WATCH_END    = 0xFFFF
local TARGET_FRAME = 600
local MAX_LINES    = 20000

local frame = 0
local lines = 0

local base = emu.getScriptDataFolder()
local last = string.sub(base, -1)
if last ~= "\\" and last ~= "/" then base = base .. "/" end
local f = assert(io.open(base .. "writes.txt", "w"))

local function onWrite(address, value)
    if lines >= MAX_LINES then return end
    lines = lines + 1
    f:write(string.format("frame=%d addr=$%04X val=$%02X\n", frame, address, value))
    f:flush()
end

local function onEndFrame()
    frame = frame + 1
    if frame >= TARGET_FRAME then
        f:write(string.format("-- done: %d frames, %d writes logged\n", frame, lines))
        f:close()
        emu.stop(0)
    end
end

emu.addMemoryCallback(onWrite, emu.callbackType.write, WATCH_START, WATCH_END)
emu.addEventCallback(onEndFrame, emu.eventType.endFrame)
