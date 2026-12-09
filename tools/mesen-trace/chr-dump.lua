
local TARGET_FRAME = 120

local frame = 0

local function dump()
    local base = emu.getScriptDataFolder()
    local last = string.sub(base, -1)
    if last ~= "\\" and last ~= "/" then base = base .. "/" end
    local f = assert(io.open(base .. "chr.txt", "w"))
    for i = 0, 0x1FFF do
        f:write(string.format("%04X:%02X\n", i, emu.read(i, emu.memType.nesPpuMemory)))
    end
    f:close()
end

local function onEndFrame()
    frame = frame + 1
    if frame >= TARGET_FRAME then
        local ok, err = pcall(dump)
        if not ok then
            print("chr-dump failed: " .. tostring(err))
            emu.stop(2)
        else
            emu.stop(0)
        end
    end
end

emu.addEventCallback(onEndFrame, emu.eventType.endFrame)
