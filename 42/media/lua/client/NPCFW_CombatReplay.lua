local previousState = "IDLE"
local lastPoll = 0
local messages = {
    Failed = "IGUI_NPCFW_Replay_Failed",
    Recording = "IGUI_NPCFW_Replay_Recording",
    Saving = "IGUI_NPCFW_Replay_Saving",
    Saved = "IGUI_NPCFW_Replay_Saved",
    OpenFailed = "IGUI_NPCFW_Replay_OpenFailed",
}

local function state()
    if not npcfwCombatReplayState then return "UNAVAILABLE" end
    local ok, value = pcall(npcfwCombatReplayState)
    return ok and value or "UNAVAILABLE"
end

local function note(player, key)
    if player then player:setHaloNote(getText(messages[key]), 140, 220, 255, 350) end
end

local function start(player, x, y, z, radius)
    local ok, result
    if radius == 0 then ok, result = pcall(npcfwStartPlayerCombatReplay, player)
    else ok, result = pcall(npcfwStartCombatReplay, player, x, y, z, radius) end
    if not ok or result ~= true then
        note(player, "Failed")
        print("[NPCFW] Combat replay: " .. tostring(npcfwCombatReplayError and npcfwCombatReplayError() or result))
        return
    end
    previousState = "RECORDING"
    note(player, "Recording")
end

local function stop(player)
    if npcfwStopCombatReplay then pcall(npcfwStopCombatReplay) end
    note(player, "Saving")
end

local function open(player, folder)
    local ok, result = pcall(npcfwOpenCombatReplay, folder)
    if not ok or not result then note(player, "OpenFailed") end
end

function NPCFW_AddCombatReplayMenu(menu, player, square)
    local option = menu:addOption(getText("IGUI_NPCFW_Replay_Title"))
    local sub = ISContextMenu:getNew(menu)
    menu:addSubMenu(option, sub)
    local current = state()
    if current == "RECORDING" then
        sub:addOption(getText("IGUI_NPCFW_Replay_Stop"), player, stop)
    elseif current ~= "SAVING" and current ~= "UNAVAILABLE" then
        local x = square and square:getX() + 0.5 or player:getX()
        local y = square and square:getY() + 0.5 or player:getY()
        local z = square and square:getZ() or player:getZ()
        sub:addOption(getText("IGUI_NPCFW_Replay_StartSelf"), player, start, x, y, z, 0)
        sub:addOption(getText("IGUI_NPCFW_Replay_Start32"), player, start, x, y, z, 32)
        sub:addOption(getText("IGUI_NPCFW_Replay_Start48"), player, start, x, y, z, 48)
    else
        local unavailable = sub:addOption(getText(current == "SAVING" and "IGUI_NPCFW_Replay_Saving" or "IGUI_NPCFW_Replay_Unavailable"))
        unavailable.notAvailable = true
    end
    sub:addOption(getText("IGUI_NPCFW_Replay_OpenViewer"), player, open, false)
    sub:addOption(getText("IGUI_NPCFW_Replay_OpenFolder"), player, open, true)
end

local function tick()
    local now = getTimestampMs()
    if now - lastPoll < 1000 then return end
    lastPoll = now
    local current = state()
    if npcfwCombatTestState then
        local ok, test = pcall(npcfwCombatTestState)
        if ok and test and (test.state == "COUNTDOWN" or test.state == "RUNNING" or test.state == "SAVING") then
            previousState = current return
        end
    end
    if current ~= previousState then
        if current == "SAVED" then
            note(getPlayer(), "Saved")
            print("[NPCFW] Combat replay saved: " .. tostring(npcfwCombatReplayPath()))
        elseif current == "ERROR" then
            note(getPlayer(), "Failed")
            print("[NPCFW] Combat replay error: " .. tostring(npcfwCombatReplayError()))
        elseif current == "SAVING" then note(getPlayer(), "Saving") end
        previousState = current
    end
end

local function endWorld()
    if npcfwStopCombatReplay then pcall(npcfwStopCombatReplay) end
    previousState = "IDLE"
end

NPCFW_CombatReplayHooks = NPCFW_CombatReplayHooks or {}
if NPCFW_CombatReplayHooks.tick then Events.OnTick.Remove(NPCFW_CombatReplayHooks.tick) end
Events.OnTick.Add(tick)
NPCFW_CombatReplayHooks.tick = tick
if Events.OnMainMenuEnter then
    if NPCFW_CombatReplayHooks.endWorld then Events.OnMainMenuEnter.Remove(NPCFW_CombatReplayHooks.endWorld) end
    Events.OnMainMenuEnter.Add(endWorld)
    NPCFW_CombatReplayHooks.endWorld = endWorld
end
