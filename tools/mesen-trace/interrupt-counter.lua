
local TARGET_FRAME = 600

local frame = 0
local nmiThisFrame, irqThisFrame = 0, 0
local totalNmi, totalIrq = 0, 0

local base = emu.getScriptDataFolder()
local last = string.sub(base, -1)
if last ~= "\\" and last ~= "/" then base = base .. "/" end
local f = assert(io.open(base .. "interrupts.txt", "w"))

local function onNmi() nmiThisFrame = nmiThisFrame + 1 end
local function onIrq() irqThisFrame = irqThisFrame + 1 end

local function onEndFrame()
    frame = frame + 1
    if nmiThisFrame > 0 or irqThisFrame > 0 then
        f:write(string.format("frame=%d nmi=%d irq=%d\n", frame, nmiThisFrame, irqThisFrame))
        f:flush()
    end
    totalNmi = totalNmi + nmiThisFrame
    totalIrq = totalIrq + irqThisFrame
    nmiThisFrame, irqThisFrame = 0, 0
    if frame >= TARGET_FRAME then
        f:write(string.format("-- summary: %d frames, %d NMIs, %d IRQs\n", frame, totalNmi, totalIrq))
        f:close()
        emu.stop(0)
    end
end

emu.addEventCallback(onNmi, emu.eventType.nmi)
emu.addEventCallback(onIrq, emu.eventType.irq)
emu.addEventCallback(onEndFrame, emu.eventType.endFrame)
