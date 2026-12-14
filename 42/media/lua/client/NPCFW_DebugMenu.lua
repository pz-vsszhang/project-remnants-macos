-- Debug-only spawn and visual toggle menu.

require "NPCFW_SleepActions"
require "NPCFW_ModOptions"
require "OptionScreens/CoopCharacterCreation"

local lastSpawnedNpcId = nil
local spawnSettings = setmetatable({}, { __mode = "k" })

local function combatText(key)
    local textKey = "IGUI_NPCFW_Combat_" .. key
    return getText(textKey)
end
local function settingsFor(player)
    if not spawnSettings[player] then spawnSettings[player] = {} end
    return spawnSettings[player]
end

local function addSpawnSettings(menu, player)
    local settings = settingsFor(player)
    local option = menu:addOption(combatText("SpawnSettings"))
    local sub = ISContextMenu:getNew(menu)
    menu:addSubMenu(option, sub)
    local function choices(key, label, values)
        local selected = settings[key]
        local shown = selected == nil and combatText("PresetDefault")
            or type(selected) == "number" and tostring(selected) or combatText(selected)
        local parent = sub:addOption(combatText(label) .. ": " .. shown)
        local options = ISContextMenu:getNew(sub)
        sub:addSubMenu(parent, options)
        options:addOption(combatText("PresetDefault"), nil, function() settings[key] = nil end)
        for _, value in ipairs(values) do
            local chosen = value
            options:addOption(type(chosen) == "number" and tostring(chosen) or combatText(chosen),
                nil, function() settings[key] = chosen end)
        end
    end
    choices("combatCourage", "Courage", { "CAUTIOUS", "BALANCED", "BOLD" })
    choices("combatDiscipline", "Discipline", { "IMPROVISED", "TRAINED", "VETERAN" })
    local levels = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 }
    choices("aiming", "Aiming", levels)
    choices("reloading", "Reloading", levels)
    sub:addOption(combatText("ResetSpawnSettings"), nil, function() spawnSettings[player] = {} end)
end
local customNpcCreation = nil
local sleepDebugRuns = setmetatable({}, { __mode = "k" })
local SLEEP_DEBUG_LYING_TICKS = 30
local SLEEP_DEBUG_LYING_MS = 750
local SLEEP_DEBUG_POSITION_EPSILON = 0.01

local spawnVariants = {
    { "Survivor",     "Survivor",   "SURVIVOR" },
    { "Civilian",     "Civilian",   "CIVILIAN" },
    { "Police",       "Officer",    "POLICE" },
    { "Military",     "Soldier",    "MILITARY" },
    { "Bandit",       "Bandit",     "BANDIT" },
    { getText("IGUI_NPCFW_DebugMenu_GunExpert"),   "Gunner",     "GUN_EXPERT" },
    { getText("IGUI_NPCFW_DebugMenu_MeleeExpert"), "Brawler",    "MELEE_EXPERT" },
    { getText("IGUI_NPCFW_DebugMenu_GunMelee"),  "Mercenary",  "GUN_AND_MELEE" },
    { getText("IGUI_NPCFW_DebugMenu_HeavyArmor"),  "Juggernaut", "HEAVY_ARMOR" },
}

local function isNPCFWDebugMode()
    if isDebugEnabled then
        local ok, enabled = pcall(isDebugEnabled)
        if ok and enabled == true then return true end
    end
    if getDebug then
        local ok, enabled = pcall(getDebug)
        if ok and enabled == true then return true end
    end
    if getCore then
        local core = getCore()
        if core and core.getDebug then
            local ok, enabled = pcall(function() return core:getDebug() end)
            return ok and enabled == true
        end
    end
    return false
end

local function canIndexValue(value)
    local valueType = type(value)
    return valueType == "table" or valueType == "userdata"
end

local function runStorageAssignmentAudit(player)
    if not npcfwAuditStorageAssignments then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_StorageAuditUnavailableJavaAgentNotLoaded"), 255, 100, 100, 300)
        return
    end
    local ok, result = pcall(npcfwAuditStorageAssignments)
    if not ok then
        print(getText("IGUI_NPCFW_DebugMenu_NpcfwStorageAuditFailed") .. tostring(result))
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_StorageAuditFailedCheckConsoleTxt"), 255, 100, 100, 300)
        return
    end
    print("[NPCFW] " .. tostring(result))
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_StorageAuditFinishedReportPathIsInConsoleTxt"), 100, 255, 100, 300)
end

local function isSleepDebugTarget(obj)
    if not canIndexValue(obj) then return false end
    local ok, isTarget = pcall(function()
        local properties = obj:getProperties()
        if not properties or not properties:has(IsoFlagType.bed) then
            return false
        end
        return SeatingManager.getInstance():getTilePositionCount(obj) > 0
    end)
    return ok and isTarget == true
end

local function findSleepDebugTarget(worldObjects)
    if type(worldObjects) ~= "table" then return nil end
    for _, obj in ipairs(worldObjects) do
        if isSleepDebugTarget(obj) then return obj end
    end
    return nil
end

local function sleepDebugSnapshot(player)
    if not NPCFW_sleepPrototypeDebugSnapshot then return nil end
    local ok, snapshot = pcall(NPCFW_sleepPrototypeDebugSnapshot, player)
    if ok and type(snapshot) == "table" then return snapshot end
    return nil
end

local function captureSleepDebugAnchor(run, snapshot)
    if not run or not snapshot or run.anchorX ~= nil
            or snapshot.anchorX == nil or snapshot.anchorY == nil
            or snapshot.anchorZ == nil then return end
    run.anchorX = snapshot.anchorX
    run.anchorY = snapshot.anchorY
    run.anchorZ = snapshot.anchorZ
    run.standX = snapshot.standX
    run.standY = snapshot.standY
    run.standZ = snapshot.standZ
end

local function reportSleepDebugResult(player, run)
    local snapshot = sleepDebugSnapshot(player)
    captureSleepDebugAnchor(run, snapshot)
    if run.anchorX == nil then
        print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugFailSleepFinishedWithoutABedAnchor"))
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepExitTestFailedNoAnchor"), 255, 100, 100, 300)
        return
    end

    if run.standX == nil or run.standY == nil or run.standZ == nil then
        print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugFailSleepFinishedWithoutAStandingTarget"))
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepExitTestFailedNoStandTarget"), 255, 100, 100, 300)
        return
    end

    local finalX, finalY, finalZ = player:getX(), player:getY(), player:getZ()
    local dx = finalX - run.standX
    local dy = finalY - run.standY
    local dz = finalZ - run.standZ
    local drift = math.sqrt(dx * dx + dy * dy + dz * dz)
    local seatDrift = run.seatDrift or math.huge
    local passed = seatDrift <= SLEEP_DEBUG_POSITION_EPSILON
        and drift <= SLEEP_DEBUG_POSITION_EPSILON
    local result = passed and getText("IGUI_NPCFW_DebugMenu_Pass")
        or getText("IGUI_NPCFW_DebugMenu_Drift")
    print(string.format(
        "[NPCFW Sleep Debug] %s stand-target=(%.4f, %.4f, %.4f) final=(%.4f, %.4f, %.4f) delta=(%.4f, %.4f, %.4f) drift=%.4f seat-drift=%.4f",
        result, run.standX, run.standY, run.standZ,
        finalX, finalY, finalZ, dx, dy, dz, drift, seatDrift))
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepExitResult",
            result, string.format("%.4f", seatDrift), string.format("%.4f", drift)),
        passed and 100 or 255, passed and 255 or 100, 100, 300)
end

local function checkSleepDebugSeatReturn(player, run)
    if run.seatReturnChecked or run.anchorX == nil then return end
    local x, y, z = player:getX(), player:getY(), player:getZ()
    local dx = x - run.anchorX
    local dy = y - run.anchorY
    local dz = z - run.anchorZ
    run.seatDrift = math.sqrt(dx * dx + dy * dy + dz * dz)
    run.seatReturnChecked = true
    local result = run.seatDrift <= SLEEP_DEBUG_POSITION_EPSILON
        and "PASS" or "DRIFT"
    print(string.format(
        "[NPCFW Sleep Debug] seat-return %s anchor=(%.4f, %.4f, %.4f) position=(%.4f, %.4f, %.4f) drift=%.4f",
        result, run.anchorX, run.anchorY, run.anchorZ, x, y, z, run.seatDrift))
end

local function requestSleepDebugWake(player)
    if not NPCFW_requestSleepPrototypeWake then return false end
    local ok, requested = pcall(NPCFW_requestSleepPrototypeWake, player)
    if ok and requested == true then
        local run = sleepDebugRuns[player]
        if run then run.wakeRequested = true end
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepTestExitAnimationStarted"), 100, 220, 255, 300)
        return true
    end
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepExitCouldNotStart"), 255, 100, 100, 300)
    return false
end

local function cancelSleepDebugRun(player)
    sleepDebugRuns[player] = nil
    if NPCFW_cancelSleepPrototype then
        pcall(NPCFW_cancelSleepPrototype, player)
    end
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepTestCancelledAnchorRestored"), 255, 200, 100, 300)
end

local function startSleepDebugCycle(player, bed)
    if not NPCFW_queueSleepPrototype then return end
    local ok, queued = pcall(NPCFW_queueSleepPrototype, player, bed, false)
    if not ok or queued ~= true then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepTestCouldNotReachThisBedCouch"), 255, 100, 100, 300)
        return
    end
    sleepDebugRuns[player] = {
        bed = bed,
        lyingTicks = 0,
        wakeRequested = false,
    }
    print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugEnterExitCycleStarted"))
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_SleepTestEnteringBed"), 100, 220, 255, 300)
end

local function tickSleepAnimationDebug()
    for player, run in pairs(sleepDebugRuns) do
        local ok, status = pcall(NPCFW_sleepPrototypeStatus, player)
        if not ok then
            print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugFailSleepStatusUnavailable"))
            sleepDebugRuns[player] = nil
        else
            local snapshot = sleepDebugSnapshot(player)
            captureSleepDebugAnchor(run, snapshot)
            if run.lastStatus ~= status then
                run.lastStatus = status
                print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugState") .. tostring(status))
            end

            if status == "lying" and not run.wakeRequested then
                run.lyingTicks = run.lyingTicks + 1
                if not run.lyingAt and getTimestampMs then
                    run.lyingAt = getTimestampMs()
                end
                local elapsed = run.lyingAt and getTimestampMs
                    and getTimestampMs() - run.lyingAt or 0
                if run.lyingTicks >= SLEEP_DEBUG_LYING_TICKS
                        or elapsed >= SLEEP_DEBUG_LYING_MS then
                    requestSleepDebugWake(player)
                end
            elseif status == "wake_seated" then
                checkSleepDebugSeatReturn(player, run)
            elseif status == "complete" then
                reportSleepDebugResult(player, run)
                sleepDebugRuns[player] = nil
            elseif status == "failed" or status == "cancelled" or status == "none" then
                print(getText("IGUI_NPCFW_DebugMenu_NpcfwSleepDebugFailCycleEndedWithState") .. tostring(status))
                player:setHaloNote(
                    getText("IGUI_NPCFW_DebugMenu_SleepTestEnded") .. tostring(status), 255, 100, 100, 300)
                sleepDebugRuns[player] = nil
            end
        end
    end
end

function NPCFW_AddSleepDebugContextMenu(context, player, worldObjects)
    if not context or not player or not isNPCFWDebugMode() then return false end
    if not NPCFW_sleepPrototypeStatus or not NPCFW_queueSleepPrototype then
        return false
    end

    local status = NPCFW_sleepPrototypeStatus(player)
    local target = findSleepDebugTarget(worldObjects)
    if status == "pathing" or status == "seating" then
        context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugCancelTest"), player, cancelSleepDebugRun)
    elseif status == "entering" or status == "lying" then
        context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugWakeNowTestExit"), player, requestSleepDebugWake)
        context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugCancelRestoreSeat"), player, cancelSleepDebugRun)
    elseif status == "exiting" or status == "wake_seated" or status == "standing" then
        local progress = context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugExitInProgress"))
        progress.notAvailable = true
        context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugCancelRestoreSeat"), player, cancelSleepDebugRun)
    elseif target then
        context:addOption(getText("IGUI_NPCFW_DebugMenu_SleepDebugRunEnterExitCycle"),
            player, startSleepDebugCycle, target)
    else
        return false
    end
    return true
end

local function spawnNPC(player, label, isFemale, profile, hostile, x, y, z)
    if not NPCFW or not NPCFW.ready then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_ProjectRemnantsNotReady"), 255, 100, 100, 300)
        return
    end

    local result = npcfwSpawnConfigured(label, isFemale, x, y, z or player:getZ(), profile,
        hostile and "HOSTILE_TEST" or nil, settingsFor(player))
    local npcId = result and result.ok and result.npcId

    if npcId then
        lastSpawnedNpcId = npcId
        local factionLabel = hostile and getText("IGUI_NPCFW_DebugMenu_Hostile") or ""
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_Spawned") .. factionLabel .. label .. " [" .. profile .. "]",
            hostile and 255 or 100, hostile and 120 or 255, 100, 300)
    else
        player:setHaloNote(combatText(result and result.error or "SpawnFailed"), 255, 100, 100, 300)
    end
end

local function closeCustomNpcCreation(message, succeeded)
    local state = customNpcCreation
    if not state then return end
    customNpcCreation = nil

    if state.creator then
        pcall(function() state.creator:removeFromUIManager() end)
    end
    if state.uiHidden then
        pcall(function() CoopCharacterCreation.setVisibleAllUI(true) end)
    end

    CoopCharacterCreation.instance = state.previousCoopCreation
    if CoopMapSpawnSelect then
        CoopMapSpawnSelect.instance = state.previousCoopMapSpawn
    end
    if MapSpawnSelect then
        MapSpawnSelect.instance = state.previousMapSpawn
    end
    if CoopUserName then
        CoopUserName.instance = state.previousCoopUserName
    end
    CharacterCreationMain.instance = state.previousCharacterMain
    CharacterCreationProfession.instance = state.previousCharacterProfession
    MainScreen.instance.desc = state.previousDesc
    MainScreen.instance.avatar = state.previousAvatar
    MainScreen.instance.charCreationMain = state.previousMainScreenCharacterMain
    MainScreen.instance.charCreationProfession = state.previousMainScreenCharacterProfession

    if state.speedControls and state.previousSpeed ~= nil then
        pcall(function()
            state.speedControls:SetCurrentGameSpeed(state.previousSpeed)
            local sound = getSoundManager()
            if state.previousSpeed > 0 then
                sound:setMusicState("InGame")
                sound:resumeSoundAndMusic()
            else
                sound:setMusicState("PauseMenu")
                sound:pauseSoundAndMusic(true)
            end
        end)
    end
    if setShowPausedMessage then setShowPausedMessage(true) end
    if npcfwLogAudioState then pcall(npcfwLogAudioState) end

    if state.player and message then
        state.player:setHaloNote(message,
            succeeded and 100 or 255, succeeded and 255 or 120, 100, 300)
    end
    if state.onClosed then state.onClosed(succeeded) end
end

local function acceptCustomNpcCreation(creator)
    local state = customNpcCreation
    if not state or state.creator ~= creator then return end

    local ok, result = pcall(function()
        creator.charCreationMain:initPlayer()
        if not NPCFW_Party or not NPCFW_Party.captureTraitDefinitions
                or not NPCFW_Party.traitDefinitionsToNames then
            error(getText("IGUI_NPCFW_DebugMenu_PartyCreationTraitHelpersAreUnavailable"))
        end

        local traits = NPCFW_Party.captureTraitDefinitions(creator.charCreationProfession)
        local traitNames = NPCFW_Party.traitDefinitionsToNames(traits)
        if state.onAccept then return state.onAccept(MainScreen.instance.desc, traitNames) end
        local npcId = npcfwSpawnFromDesc(
            MainScreen.instance.desc, state.x, state.y, state.z)
        if not npcId then error(getText("IGUI_NPCFW_DebugMenu_SpawnApiReturnedNoNpc")) end
        if npcfwApplyTraits then
            npcfwApplyTraits(npcId, traitNames)
        end
        lastSpawnedNpcId = npcId
        return npcId
    end)

    if ok and result then
        closeCustomNpcCreation(getText(state.onAccept and "IGUI_NPCFW_Creator_DraftSaved"
            or "IGUI_NPCFW_DebugMenu_SpawnedDesignedNpc"), true)
    else
        print(getText("IGUI_NPCFW_DebugMenu_NpcfwCustomNpcCreationFailed") .. tostring(result))
        closeCustomNpcCreation(getText("IGUI_NPCFW_DebugMenu_CustomNpcSpawnFailed"), false)
    end
end

local function cancelCustomNpcCreation(creator)
    local state = customNpcCreation
    if not state or state.creator ~= creator then return end
    closeCustomNpcCreation(getText("IGUI_NPCFW_DebugMenu_CustomNpcCreationCancelled"), false)
end

local function startCustomNpcCreation(player, x, y, z, onAccept, onClosed)
    if isClient and isClient() then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_CustomNpcCreationIsSinglePlayerOnly"), 255, 160, 100, 300)
        return
    end
    if customNpcCreation or CoopCharacterCreation.instance then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_CharacterCreationIsAlreadyOpen"), 255, 160, 100, 300)
        return
    end
    if not NPCFW or not NPCFW.ready or not npcfwSpawnFromDesc then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_ProjectRemnantsNotReady"), 255, 100, 100, 300)
        return
    end
    if not MainScreen or not MainScreen.instance then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_CharacterCreatorUnavailable"), 255, 100, 100, 300)
        return
    end

    local speedControls = UIManager.getSpeedControls and UIManager.getSpeedControls() or nil
    customNpcCreation = {
        onAccept = onAccept,
        onClosed = onClosed,
        player = player,
        x = x,
        y = y,
        z = z,
        speedControls = speedControls,
        previousSpeed = speedControls and speedControls:getCurrentGameSpeed() or nil,
        previousDesc = MainScreen.instance.desc,
        previousAvatar = MainScreen.instance.avatar,
        previousMainScreenCharacterMain = MainScreen.instance.charCreationMain,
        previousMainScreenCharacterProfession = MainScreen.instance.charCreationProfession,
        previousCharacterMain = CharacterCreationMain.instance,
        previousCharacterProfession = CharacterCreationProfession.instance,
        previousCoopCreation = CoopCharacterCreation.instance,
        previousCoopMapSpawn = CoopMapSpawnSelect and CoopMapSpawnSelect.instance or nil,
        previousMapSpawn = MapSpawnSelect and MapSpawnSelect.instance or nil,
        previousCoopUserName = CoopUserName and CoopUserName.instance or nil,
    }

    local ok, err = pcall(function()
        BaseGameCharacterDetails.DoProfessions()
        if speedControls then speedControls:SetCurrentGameSpeed(0) end
        if setShowPausedMessage then setShowPausedMessage(false) end
        CoopCharacterCreation.setVisibleAllUI(false)
        customNpcCreation.uiHidden = true

        local creator = CoopCharacterCreation:new(nil, nil, 0)
        customNpcCreation.creator = creator
        creator:initialise()
        creator:addToUIManager()
        creator.accept = acceptCustomNpcCreation
        creator.cancel = cancelCustomNpcCreation

        local originalProfessionClick = creator.charCreationProfession.onOptionMouseDown
        creator.charCreationProfession.onOptionMouseDown = function(screen, button, mx, my)
            if button and button.internal == "BACK" then
                cancelCustomNpcCreation(creator)
                return
            end
            return originalProfessionClick(screen, button, mx, my)
        end
        creator.charCreationProfession.backButton.onclick =
            creator.charCreationProfession.onOptionMouseDown
        creator.charCreationProfession:setVisible(true)
    end)

    if not ok then
        print(getText("IGUI_NPCFW_DebugMenu_NpcfwCouldNotOpenCustomNpcCreator") .. tostring(err))
        closeCustomNpcCreation(getText("IGUI_NPCFW_DebugMenu_CharacterCreatorCouldNotOpen"), false)
    end
end

function NPCFW_OpenCharacterDraft(player, onAccept, onClosed)
    startCustomNpcCreation(player, player:getX(), player:getY(), player:getZ(), onAccept, onClosed)
end

local function addSpawnVariants(menu, player, hostile, x, y, z)
    for _, variant in ipairs(spawnVariants) do
        local npcLabel, profile = variant[2], variant[3]
        local menuLabel = combatText("Preset_" .. profile)
        menu:addOption(menuLabel .. getText("IGUI_NPCFW_DebugMenu_Male"), player, spawnNPC,
            npcLabel, false, profile, hostile, x, y, z)
        menu:addOption(menuLabel .. getText("IGUI_NPCFW_DebugMenu_Female"), player, spawnNPC,
            npcLabel, true, profile, hostile, x, y, z)
    end
end

local function doWalkHere(player, x, y)
    if not NPCFW or not NPCFW.ready then return end
    if not lastSpawnedNpcId then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_NoNpcSpawnedYet"), 255, 200, 100, 300)
        return
    end

    local success = npcfwMoveTo(lastSpawnedNpcId, x, y)
    if success then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_NpcMoving"), 100, 255, 100, 300)
    else
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_MoveCommandFailed"), 255, 100, 100, 300)
    end
end

local function doDespawn(player)
    if not NPCFW or not NPCFW.ready then return end
    if not lastSpawnedNpcId then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_NoNpcToDespawn"), 255, 200, 100, 300)
        return
    end

    npcfwDespawn(lastSpawnedNpcId)
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_DespawnedNpc"), 255, 200, 100, 300)
    lastSpawnedNpcId = nil
end

local function doShowCount(player)
    if not NPCFW or not NPCFW.ready then return end
    local count = npcfwGetCount()
    player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_ActiveNpcs") .. tostring(count), 200, 200, 255, 300)
end

local function isPathfindingDebugEnabled()
    if not npcfwIsPathfindingDebug then return false end
    local ok, enabled = pcall(function() return npcfwIsPathfindingDebug() end)
    return ok and enabled == true
end

local function pathfindingDebugLabel()
    return isPathfindingDebugEnabled() and getText("IGUI_NPCFW_DebugMenu_NpcPathfindingDebugOn") or getText("IGUI_NPCFW_DebugMenu_NpcPathfindingDebugOff")
end

local function doTogglePathfindingDebug(player)
    if not npcfwTogglePathfindingDebug then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_PathfindingDebugUnavailable"), 255, 100, 100, 300)
        return
    end

    local ok, enabled = pcall(function() return npcfwTogglePathfindingDebug() end)
    if not ok then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_PathfindingDebugToggleFailed"), 255, 100, 100, 300)
        return
    end

    player:setHaloNote(enabled and getText("IGUI_NPCFW_DebugMenu_NpcPathfindingDebugOn_2") or getText("IGUI_NPCFW_DebugMenu_NpcPathfindingDebugOff_2"), 100, 220, 255, 300)
end

local function characterDebugName(npc)
    local name = "NPC"
    pcall(function()
        local descriptor = npc:getDescriptor()
        local first = descriptor and descriptor:getForename() or ""
        local last = descriptor and descriptor:getSurname() or ""
        local full = tostring(first) .. " " .. tostring(last)
        full = string.gsub(full, "^%s*(.-)%s*$", "%1")
        if full ~= "" then name = full end
    end)
    return name
end

local function isCharacterDebugEnabled(npc)
    if not npcfwIsCharacterDebug then return false end
    local ok, enabled = pcall(function()
        return npcfwIsCharacterDebug(npc)
    end)
    return ok and enabled == true
end

local function doToggleCharacterDebug(player, npc)
    if not npcfwToggleCharacterDebug then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_CharacterDebugUnavailable"), 255, 100, 100, 300)
        return
    end
    local ok, enabled = pcall(function()
        return npcfwToggleCharacterDebug(npc)
    end)
    if not ok then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_CharacterDebugToggleFailed"), 255, 100, 100, 300)
        return
    end
    local path = npcfwGetCharacterDebugPath
        and npcfwGetCharacterDebugPath(npc) or ""
    player:setHaloNote(enabled and getText("IGUI_NPCFW_DebugMenu_CharacterDebugOn")
        or getText("IGUI_NPCFW_DebugMenu_CharacterDebugOff"), 100, 220, 255, 300)
    print(getText("IGUI_NPCFW_DebugMenu_NpcfwCharacterDebug")
        .. (enabled and "ON: " or "OFF: ") .. tostring(path))
end

function NPCFW_AddCharacterDebugContextOption(context, player, npc)
    if not context or not player or not npc or not isNPCFWDebugMode() then
        return false
    end
    local enabled = isCharacterDebugEnabled(npc)
    local label = (enabled and getText("IGUI_NPCFW_DebugMenu_StopCharacterDebug")
        or getText("IGUI_NPCFW_DebugMenu_StartCharacterDebug")) .. characterDebugName(npc)
    context:addOption(label, player, doToggleCharacterDebug, npc)
    return true
end

local function fieldOfViewDebugLabel()
    local enabled = npcfwIsFieldOfViewDebug and npcfwIsFieldOfViewDebug()
    return getText(enabled and "IGUI_NPCFW_DebugMenu_FieldOfViewOn" or "IGUI_NPCFW_DebugMenu_FieldOfViewOff")
end

local function doToggleFieldOfViewDebug(player)
    local ok = npcfwToggleFieldOfViewDebug and pcall(npcfwToggleFieldOfViewDebug)
    player:setHaloNote(ok and fieldOfViewDebugLabel()
        or getText("IGUI_NPCFW_DebugMenu_FieldOfViewUnavailable"), 100, 220, 255, 300)
end

-- dumps the live render flags of the closest npc. run it while the npc is
-- invisible and the flag that reads wrong is the thing hiding it.
local function doProbeRenderState(player)
    if not npcfwProbeRenderState then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_RenderProbeUnavailable"), 255, 100, 100, 300)
        return
    end
    local ok, result = pcall(function() return npcfwProbeRenderState() end)
    if not ok or not result then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_RenderProbeFailed"), 255, 100, 100, 300)
        return
    end
    print(getText("IGUI_NPCFW_DebugMenu_NpcfwRenderprobe") .. tostring(result))
    player:setHaloNote(tostring(result), 100, 220, 255, 400)
end

-- runs the movement gates against the closest npc and prints which one is
-- pinning it. use while an npc refuses to move; the wrong-reading flag is it.
local function doProbeMovement(player)
    if not npcfwProbeMovement then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_MovementProbeUnavailable"), 255, 100, 100, 300)
        return
    end
    local ok, result = pcall(function() return npcfwProbeMovement() end)
    if not ok or not result then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_MovementProbeFailed"), 255, 100, 100, 300)
        return
    end
    print(getText("IGUI_NPCFW_DebugMenu_NpcfwMoveprobe") .. tostring(result))
    player:setHaloNote(tostring(result), 100, 220, 255, 400)
end

local function isVehicleNavigationDebugEnabled()
    if not npcfwIsVehicleDebug then return false end
    local ok, enabled = pcall(function() return npcfwIsVehicleDebug() end)
    return ok and enabled == true
end

local function vehicleNavigationDebugLabel()
    return isVehicleNavigationDebugEnabled() and getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugOn") or getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugOff")
end

local function doToggleVehicleNavigationDebug(player)
    if not npcfwToggleVehicleDebug then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugUnavailable"), 255, 100, 100, 300)
        return
    end

    local ok, enabled = pcall(function() return npcfwToggleVehicleDebug() end)
    if not ok then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugToggleFailed"), 255, 100, 100, 300)
        return
    end

    player:setHaloNote(enabled and getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugOn_2") or getText("IGUI_NPCFW_DebugMenu_VehicleNavigationDebugOff_2"), 100, 220, 255, 300)
end

local function isVehicleRoadDebugEnabled()
    if not npcfwIsVehicleRoadDebug then return false end
    local ok, enabled = pcall(function() return npcfwIsVehicleRoadDebug() end)
    return ok and enabled == true
end

local function vehicleRoadDebugLabel()
    return isVehicleRoadDebugEnabled() and getText("IGUI_NPCFW_DebugMenu_VehicleRoadTilesDebugOn") or getText("IGUI_NPCFW_DebugMenu_VehicleRoadTilesDebugOff")
end

local function doToggleVehicleRoadDebug(player)
    if not npcfwToggleVehicleRoadDebug then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleRoadDebugUnavailable"), 255, 100, 100, 300)
        return
    end

    local ok, enabled = pcall(function() return npcfwToggleVehicleRoadDebug() end)
    if not ok then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleRoadDebugToggleFailed"), 255, 100, 100, 300)
        return
    end

    player:setHaloNote(enabled and getText("IGUI_NPCFW_DebugMenu_VehicleRoadTilesDebugOn_2") or getText("IGUI_NPCFW_DebugMenu_VehicleRoadTilesDebugOff_2"), 100, 220, 255, 300)
end

local function isVehicleDriveRecording()
    if not npcfwIsVehicleDriveRecording then return false end
    local ok, enabled = pcall(function() return npcfwIsVehicleDriveRecording() end)
    return ok and enabled == true
end

local function vehicleDriveRecordingLabel()
    return isVehicleDriveRecording() and getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecordingOn") or getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecordingOff")
end

local function getVehicleDriveRecordingPath()
    if not npcfwGetVehicleDriveRecordingPath then return "" end
    local ok, path = pcall(function() return npcfwGetVehicleDriveRecordingPath() end)
    return ok and path or ""
end

local function getVehicleDriveRecordingError()
    if not npcfwGetVehicleDriveRecordingError then return "" end
    local ok, err = pcall(function() return npcfwGetVehicleDriveRecordingError() end)
    return ok and err or ""
end

local function doToggleVehicleDriveRecording(player)
    if not npcfwToggleVehicleDriveRecording then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecorderUnavailable"), 255, 100, 100, 300)
        return
    end

    local wasRecording = isVehicleDriveRecording()
    local ok, nowRecording = pcall(function()
        return npcfwToggleVehicleDriveRecording(player)
    end)
    if not ok then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecorderToggleFailed"), 255, 100, 100, 300)
        return
    end

    if nowRecording == true then
        player:setHaloNote(getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecordingOn_2"), 100, 220, 255, 300)
        return
    end

    if wasRecording then
        local path = getVehicleDriveRecordingPath()
        player:setHaloNote(path ~= "" and getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecordingSaved") or getText("IGUI_NPCFW_DebugMenu_VehicleDriveRecordingOff_2"),
            100, 220, 255, 300)
        return
    end

    local err = getVehicleDriveRecordingError()
    player:setHaloNote(err ~= "" and err or getText("IGUI_NPCFW_DebugMenu_EnterAVehicleBeforeRecording"), 255, 160, 100, 300)
end

function NPCFW_AddDebugContextMenu(projectMenu, player, worldObjects)
    if not projectMenu or not player or not isNPCFWDebugMode() then return false end

    local x, y, z = player:getX(), player:getY(), player:getZ()
    if worldObjects and #worldObjects > 0 then
        local obj = worldObjects[1]
        if obj and obj.getX then
            x = obj:getX() + 0.5
            y = obj:getY() + 0.5
            if obj.getZ then z = obj:getZ() end
        end
    end

    local debugOpt = projectMenu:addOption(getText("IGUI_NPCFW_DebugMenu_DebugTools"))
    local rootSub = ISContextMenu:getNew(projectMenu)
    projectMenu:addSubMenu(debugOpt, rootSub)

    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_DesignCustomPresetNpc"),
        player, startCustomNpcCreation, x, y, z)
    addSpawnSettings(rootSub, player)

    local spawnOpt = rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_SpawnNeutralNpc"))
    local spawnSub = ISContextMenu:getNew(rootSub)
    rootSub:addSubMenu(spawnOpt, spawnSub)
    addSpawnVariants(spawnSub, player, false, x, y, z)

    local hostileSpawnOpt = rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_SpawnHostileFactionNpc"))
    local hostileSpawnSub = ISContextMenu:getNew(rootSub)
    rootSub:addSubMenu(hostileSpawnOpt, hostileSpawnSub)
    addSpawnVariants(hostileSpawnSub, player, true, x, y, z)

    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_OrderLastNpcWalkHere"),  player, doWalkHere, x, y)
    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_DespawnLastNpc"), player, doDespawn)

    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_ShowActiveNpcCount"), player, doShowCount)
    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_AuditAllItemStorageAssignments"), player, runStorageAssignmentAudit)
    rootSub:addOption(pathfindingDebugLabel(), player, doTogglePathfindingDebug)
    local visionOption = rootSub:addOption(fieldOfViewDebugLabel(), player, doToggleFieldOfViewDebug)
    local visionTooltip = ISWorldObjectContextMenu.addToolTip()
    visionTooltip.description = getText("IGUI_NPCFW_DebugMenu_FieldOfViewTooltip")
    visionOption.toolTip = visionTooltip
    rootSub:addOption(vehicleNavigationDebugLabel(), player, doToggleVehicleNavigationDebug)
    rootSub:addOption(vehicleRoadDebugLabel(), player, doToggleVehicleRoadDebug)
    rootSub:addOption(vehicleDriveRecordingLabel(), player, doToggleVehicleDriveRecording)
    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_ProbeNearestNpcRenderState"), player, doProbeRenderState)
    rootSub:addOption(getText("IGUI_NPCFW_DebugMenu_ProbeNearestNpcMovement"), player, doProbeMovement)
    return true
end

NPCFW_DebugMenuHooks = NPCFW_DebugMenuHooks or {}
if NPCFW_DebugMenuHooks.sleepAnimationTick then
    Events.OnTick.Remove(NPCFW_DebugMenuHooks.sleepAnimationTick)
end
Events.OnTick.Add(tickSleepAnimationDebug)
NPCFW_DebugMenuHooks.sleepAnimationTick = tickSleepAnimationDebug
