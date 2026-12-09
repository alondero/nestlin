
local TARGET_FRAME = 600

local frame = 0

local base = emu.getScriptDataFolder()
local last = string.sub(base, -1)
if last ~= "\\" and last ~= "/" then base = base .. "/" end
local f = assert(io.open(base .. "ppuctrl.txt", "w"))

local lastVal = { [0] = -1, [1] = -1 }

local function onWrite(address, value)
    local reg = address % 8
    if reg > 1 then return end
    if lastVal[reg] == value then return end
    lastVal[reg] = value
    local name = (reg == 0) and "PPUCTRL" or "PPUMASK"
    f:write(string.format("frame=%d %s=$%02X\n", frame, name, value))
    f:flush()
end

local function onEndFrame()
    frame = frame + 1
    if frame >= TARGET_FRAME then
        f:write(string.format("-- done at frame %d. PPUCTRL=$%02X PPUMASK=$%02X\n",
            frame, lastVal[0], lastVal[1]))
        f:close()
        emu.stop(0)
    end
end

emu.addMemoryCallback(onWrite, emu.callbackType.write, 0x2000, 0x3FFF)
emu.addEventCallback(onEndFrame, emu.eventType.endFrame)
