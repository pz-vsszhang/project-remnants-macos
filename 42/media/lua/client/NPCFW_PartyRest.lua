require "ISUI/ISSleepingUI"
require "ISUI/ISWorldObjectContextMenu"

NPCFW_PartyRest = NPCFW_PartyRest or {}
local PartyRest = NPCFW_PartyRest
local sleepFadeStarted = false
local sleepHookInstalled = false
local sleepUIRebound = false

local function showBadText(playerObj, text)
    if playerObj and text and text ~= "" then
        HaloTextHelper.addBadText(playerObj, text)
    end
end

local function isAsleep(playerObj)
    if not playerObj then return false end
    local ok, asleep = pcall(function() return playerObj:isAsleep() end)
    return ok and asleep == true
end

local function syncPartySleep()
    if npcfwSyncPartySleep then
        pcall(npcfwSyncPartySleep)
    end
end

local function setSleepFastForward()
    if not UIManager or not UIManager.getSpeedControls then return end
    local ok, speedControls = pcall(function() return UIManager.getSpeedControls() end)
    if not ok or not speedControls then return end
    pcall(function() speedControls:SetCurrentGameSpeed(3) end)
end

local function startSleepFade()
    if sleepFadeStarted or not UIManager then return end
    pcall(function() UIManager.setFadeBeforeUI(0, true) end)
    pcall(function() UIManager.FadeOut(0, 1) end)
    sleepFadeStarted = true
end

local function refreshSleepingUI()
    local playerObj = getSpecificPlayer(0)
    if not isAsleep(playerObj) then return false end

    if not sleepUIRebound then
        if NPCFW_RebindUI then
            pcall(function() NPCFW_RebindUI(0) end)
        end
        if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
            pcall(function() NPCFW_PartyUI.RefreshNow() end)
        end
        sleepUIRebound = true
    end

    local hourOfDay = 0
    pcall(function()
        hourOfDay = GameTime.getInstance():getTimeOfDay()
    end)
    if ISSleepingUI and ISSleepingUI.OnSleepingTick then
        pcall(ISSleepingUI.OnSleepingTick, 0, hourOfDay)
    end
    return true
end

local function kickVanillaSleepGate(playerObj)
    local ready = false

    if npcfwKickPartySleepTimeSkip then
        local ok, result = pcall(npcfwKickPartySleepTimeSkip, playerObj)
        ready = ok and result == true
    else
        syncPartySleep()
        if IsoPlayer and IsoPlayer.allPlayersAsleep then
            local ok, result = pcall(function() return IsoPlayer.allPlayersAsleep() end)
            ready = ok and result == true
        end
    end

    if not ready then return false end

    startSleepFade()
    refreshSleepingUI()
    pcall(setSleepFastForward)

    return true
end

local function maintainVanillaSleepGate()
    kickVanillaSleepGate(nil)

    local playerObj = getSpecificPlayer(0)
    if not isAsleep(playerObj) then
        sleepFadeStarted = false
        sleepUIRebound = false
        return
    end

    refreshSleepingUI()

    startSleepFade()

    if IsoPlayer and IsoPlayer.allPlayersAsleep and IsoPlayer.allPlayersAsleep() then
        pcall(setSleepFastForward)
    end
end

local function syncSleepState()
    syncPartySleep()
    maintainVanillaSleepGate()
end

function PartyRest.isActive()
    if sleepFadeStarted then return true end

    if npcfwIsPartyRestActive then
        local ok, active = pcall(npcfwIsPartyRestActive)
        if ok and active == true then return true end
    end

    local playerObj = getSpecificPlayer(0)
    return playerObj ~= nil and playerObj:isAsleep()
end

function PartyRest.blockControlSwitch(playerObj)
    if not PartyRest.isActive() then return false end
    showBadText(playerObj or getSpecificPlayer(0),
        getText("IGUI_NPCFW_PartyRest_CannotSwitchCharactersWhileSleeping"))
    return true
end

function PartyRest.beginFromPartyOrder(playerObj)
    showBadText(playerObj or getSpecificPlayer(0),
        getText("IGUI_NPCFW_PartyRest_SleepNormallyThePartyWillRecoverWithYou"))
    return false
end

local function installSleepCompletionHook()
    if sleepHookInstalled then return end
    if not ISWorldObjectContextMenu or not ISWorldObjectContextMenu.onSleepWalkToComplete then return end

    local vanillaOnSleepWalkToComplete = ISWorldObjectContextMenu.onSleepWalkToComplete
    ISWorldObjectContextMenu.onSleepWalkToComplete = function(player, bed)
        vanillaOnSleepWalkToComplete(player, bed)

        local playerObj = nil
        if player ~= nil then
            pcall(function() playerObj = getSpecificPlayer(player) end)
        end
        if not playerObj then
            pcall(function() playerObj = getSpecificPlayer(0) end)
        end
        if isAsleep(playerObj) then
            kickVanillaSleepGate(playerObj)
        end
    end

    sleepHookInstalled = true
end

installSleepCompletionHook()

local function onSleepingTick(playerIndex, hourOfDay)
    syncSleepState()
end

local function onTick()
    installSleepCompletionHook()
    syncSleepState()
end

Events.OnSleepingTick.Add(onSleepingTick)
Events.OnTick.Add(onTick)

return PartyRest
