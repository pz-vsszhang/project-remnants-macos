require "Vehicles/ISUI/ISVehicleMenu"
require "Vehicles/TimedActions/ISPathFindAction"
require "Vehicles/TimedActions/ISEnterVehicle"
require "Vehicles/TimedActions/ISExitVehicle"
require "Vehicles/TimedActions/ISOpenVehicleDoor"
require "Vehicles/TimedActions/ISCloseVehicleDoor"
require "Vehicles/TimedActions/ISUnlockVehicleDoor"
require "Vehicles/TimedActions/ISSwitchVehicleSeat"
require "Vehicles/TimedActions/ISOpenMechanicsUIAction"
require "Vehicles/ISUI/ISVehicleMechanics"
require "NPCFW_PapaChadCompatibility"
require "NPCFW_Gibberish"

NPCFW_VehicleActions = NPCFW_VehicleActions or {}

local registeredVehicleEnterRequestEvent = false
local registeredVehicleExitRequestEvent = false
local registeredVehicleCancelEvent = false
local registeredLeaderVehicleEnterEvent = false
local registeredLeaderVehicleExitEvent = false
NPCFW_VehicleMenuHooks = NPCFW_VehicleMenuHooks or {}
NPCFW_VehicleEntryState = NPCFW_VehicleEntryState or {
    active = {},
    finalSeats = {},
    doorOwners = {},
    leaderVehicles = {}
}
NPCFW_VehicleEntryState.active = NPCFW_VehicleEntryState.active or {}
NPCFW_VehicleEntryState.finalSeats = NPCFW_VehicleEntryState.finalSeats or {}
NPCFW_VehicleEntryState.doorOwners = NPCFW_VehicleEntryState.doorOwners or {}
NPCFW_VehicleEntryState.nextSequence = NPCFW_VehicleEntryState.nextSequence or 0
NPCFW_VehicleEntryState.leaderVehicles = NPCFW_VehicleEntryState.leaderVehicles or {}
NPCFW_VehicleEntryState.leaderVehicle = nil
pcall(setmetatable, NPCFW_VehicleEntryState.finalSeats, { __mode = "k" })
pcall(setmetatable, NPCFW_VehicleEntryState.doorOwners, { __mode = "k" })

local VEHICLE_ENTRY_TIMEOUT_MS = 30000
local VEHICLE_LOCKED_ENTRY_TIMEOUT_MS = 120000
local VEHICLE_ENTRY_STALL_MS = 4000
local VEHICLE_ENTRY_HANDOFF_DIST_SQ = 2.0 * 2.0
local VEHICLE_ENTRY_START_SPEED_KMH = 0.8
local VEHICLE_ENTRY_CANCEL_SPEED_KMH = 1.2
-- Temporary trace for the multi-subparty vehicle-entry failure.
local VEHICLE_ENTRY_DEBUG = false

local function debugLog(message)
    if not VEHICLE_ENTRY_DEBUG then return end
    local text = tostring(message)
    if npcfwVehicleEntryDebug then
        pcall(npcfwVehicleEntryDebug, text)
    else
        pcall(function() print("[NPCFW-VEHICLE] [Lua] " .. text) end)
    end
end

local function safeValue(fn, fallback)
    local ok, value = pcall(fn)
    if ok then return value end
    return fallback
end

local function fmtNum(value)
    value = tonumber(value)
    if not value then return "nil" end
    return string.format("%.2f", value)
end

local function charLabel(character)
    if not character then return "character=nil" end
    local parts = { tostring(character) }
    local npcId = safeValue(function()
        if character.getNPCId then return character:getNPCId() end
        return nil
    end, nil)
    if npcId then table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Npcid") .. tostring(npcId)) end
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Pnum") .. tostring(safeValue(function() return character:getPlayerNum() end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Dead") .. tostring(safeValue(function() return character:isDead() end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Pos") .. fmtNum(safeValue(function() return character:getX() end, nil))
        .. "," .. fmtNum(safeValue(function() return character:getY() end, nil))
        .. "," .. fmtNum(safeValue(function() return character:getZ() end, nil)))
    local vehicle = safeValue(function() return character:getVehicle() end, nil)
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Vehicle") .. tostring(vehicle))
    if vehicle then
        table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Seat") .. tostring(safeValue(function()
            return vehicle:getSeat(character)
        end, "nil")))
    end
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Controlled") .. tostring(safeValue(function()
        return getSpecificPlayer and getSpecificPlayer(0) == character
    end, false)))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Group") .. tostring(safeValue(function()
        return npcfwGetPartyLinkGroup and npcfwGetPartyLinkGroup(character)
    end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Vehiclevars") .. tostring(safeValue(function()
        return character:getVariableBoolean("bEnteringVehicle")
    end, false)) .. "," .. tostring(safeValue(function()
        return character:getVariableBoolean("bExitingVehicle")
    end, false)) .. "," .. tostring(safeValue(function()
        return character:getVariableBoolean("bSwitchingSeat")
    end, false)))
    return table.concat(parts, " ")
end

local function vehicleLabel(vehicle)
    if not vehicle then return "vehicle=nil" end
    local parts = { tostring(vehicle) }
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Id") .. tostring(safeValue(function() return vehicle:getId() end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Script") .. tostring(safeValue(function()
        local script = vehicle:getScript()
        return script and script:getName() or nil
    end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Pos") .. fmtNum(safeValue(function() return vehicle:getX() end, nil))
        .. "," .. fmtNum(safeValue(function() return vehicle:getY() end, nil))
        .. "," .. fmtNum(safeValue(function() return vehicle:getZ() end, nil)))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Maxseats") .. tostring(safeValue(function() return vehicle:getMaxPassengers() end, "nil")))
    return table.concat(parts, " ")
end

local function outsideDoorInfo(character, vehicle, seat)
    if not character or not vehicle or not seat then return "outside=nil" end
    return safeValue(function()
        local outside = vehicle:getPassengerPosition(seat, "outside")
        if not outside then return "outside=nil" end
        local worldPos = Vector3f.new()
        vehicle:getWorldPos(outside:getOffset(), worldPos)
        local dx = character:getX() - worldPos:x()
        local dy = character:getY() - worldPos:y()
        return "outside=" .. fmtNum(worldPos:x()) .. "," .. fmtNum(worldPos:y()) .. "," .. fmtNum(worldPos:z())
            .. " distSq=" .. fmtNum(dx * dx + dy * dy)
    end, "outside=error")
end

local function seatInfo(character, vehicle, seat, useDoor2)
    seat = tonumber(seat) or -1
    if not vehicle or seat < 0 then return "seat=invalid" end
    local parts = { "seat=" .. tostring(seat) }
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Installed") .. tostring(safeValue(function() return vehicle:isSeatInstalled(seat) end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Occupied") .. tostring(safeValue(function() return vehicle:isSeatOccupied(seat) end, "nil")))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Occupant") .. tostring(safeValue(function() return vehicle:getCharacter(seat) end, nil)))
    table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Blocked") .. tostring(safeValue(function()
        if useDoor2 then return vehicle:isEnterBlocked2(character, seat) end
        return vehicle:isEnterBlocked(character, seat)
    end, "nil")))
    table.insert(parts, outsideDoorInfo(character, vehicle, seat))
    local doorPart = safeValue(function()
        if useDoor2 then return vehicle:getPassengerDoor2(seat) end
        return vehicle:getPassengerDoor(seat)
    end, nil)
    local door = safeValue(function()
        return doorPart and doorPart:getDoor() or nil
    end, nil)
    if door then
        table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Doorlocked") .. tostring(safeValue(function() return door:isLocked() end, "nil")))
        table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Dooropen") .. tostring(safeValue(function() return door:isOpen() end, "nil")))
        table.insert(parts, getText("IGUI_NPCFW_VehicleActions_Doorpart") .. tostring(doorPart))
    else
        table.insert(parts, getText("IGUI_NPCFW_VehicleActions_DoorpartNil"))
    end
    return table.concat(parts, " ")
end

local dummyRadialMenu = {
    isReallyVisible = function() return false end,
    undisplay = function() end
}

local function callWithSafeRadialMenu(character, fn, ...)
    if not character or not fn then return nil end

    local playerNum = 0
    pcall(function() playerNum = character:getPlayerNum() end)

    local hasRadial = false
    if getPlayerRadialMenu then
        local ok, radial = pcall(function() return getPlayerRadialMenu(playerNum) end)
        hasRadial = ok and radial ~= nil
    end
    if hasRadial then
        return fn(...)
    end

    local originalGetPlayerRadialMenu = getPlayerRadialMenu
    getPlayerRadialMenu = function(index)
        if index == playerNum then return dummyRadialMenu end
        if originalGetPlayerRadialMenu then
            local ok, radial = pcall(function() return originalGetPlayerRadialMenu(index) end)
            if ok and radial then return radial end
        end
        return dummyRadialMenu
    end

    local result = { pcall(fn, ...) }
    getPlayerRadialMenu = originalGetPlayerRadialMenu
    if not result[1] then error(result[2]) end
    return result[2], result[3], result[4], result[5]
end

-- Vanilla keeps one mechanics window per local player slot. Possession swaps
-- the active body into slot zero, while the retained window can still point
-- at the body that used to occupy that slot. Bind it to the invoking body
-- before vanilla builds availability or starts a mechanics action.
local function mechanicsPlayerNum(character)
    local playerNum = 0
    pcall(function() playerNum = character:getPlayerNum() end)
    return playerNum
end

local function mechanicsUIFor(character)
    if not character or not getPlayerMechanicsUI then return nil end
    local ui = nil
    pcall(function()
        ui = getPlayerMechanicsUI(mechanicsPlayerNum(character))
    end)
    return ui
end

local function closeStaleMechanicsUI(ui)
    if not ui then return end
    pcall(function()
        if ui.context then
            ui.context:setVisible(false)
            ui.context = nil
        end
    end)
    -- A retained hood belongs to the old character. Do not queue a close
    -- action for it after control has moved to another body.
    pcall(function() ui.usedHood = nil end)
    pcall(function()
        if ui:isReallyVisible() then ui:close() end
    end)
end

local function bindMechanicsUI(ui, character)
    if not ui or not character then return false end
    if ui.chr ~= character then
        closeStaleMechanicsUI(ui)
        ui.chr = character
    end
    ui.playerNum = mechanicsPlayerNum(character)
    return true
end

local function isCurrentMechanicsCharacter(character)
    if not character or not getSpecificPlayer then return false end
    local current = nil
    pcall(function()
        current = getSpecificPlayer(mechanicsPlayerNum(character))
    end)
    return current == character
end

local function hasWorkingWrench(character)
    if not character or not ItemTag then return false end
    local wrench = nil
    pcall(function()
        wrench = character:getInventory():getFirstTagEvalRecurse(
            ItemTag.WRENCH,
            function(item) return item and not item:isBroken() end)
    end)
    return wrench ~= nil
end

local function canUseEngineMechanics(character, part, needParts)
    if not isCurrentMechanicsCharacter(character) or not part then return false end
    if not hasWorkingWrench(character) then return false end

    local requiredLevel = 0
    pcall(function()
        requiredLevel = part:getVehicle():getScript():getEngineRepairLevel()
    end)
    local level = -1
    pcall(function() level = character:getPerkLevel(Perks.Mechanics) end)
    if level < requiredLevel then return false end

    if needParts then
        local parts = nil
        pcall(function()
            parts = character:getInventory():getFirstTypeRecurse("EngineParts")
        end)
        if not parts then return false end
    end
    return true
end

local function flashMechanicsFailure(character)
    local ui = mechanicsUIFor(character)
    if ui and ui.startFlashRed then
        pcall(function() ui:startFlashRed() end)
    end
end

local function installMechanicsCharacterHooks()
    if NPCFW_VehicleMenuHooks.mechanicsCharacterInstalled then return end

    if ISVehicleMenu and ISVehicleMenu.onMechanic then
        local originalOnMechanic = ISVehicleMenu.onMechanic
        ISVehicleMenu.onMechanic = function(playerObj, vehicle)
            bindMechanicsUI(mechanicsUIFor(playerObj), playerObj)
            return originalOnMechanic(playerObj, vehicle)
        end
    end

    if ISOpenMechanicsUIAction and ISOpenMechanicsUIAction.perform then
        local originalPerform = ISOpenMechanicsUIAction.perform
        ISOpenMechanicsUIAction.perform = function(self, ...)
            if self and self.character then
                bindMechanicsUI(mechanicsUIFor(self.character), self.character)
            end
            return originalPerform(self, ...)
        end
    end

    -- A context menu can survive the split-second around a control swap.
    -- Do not let an option built for the old character start a vanilla action
    -- with the new character's inventory/skill state.
    if ISVehicleMechanics and ISVehicleMechanics.onTakeEngineParts then
        local originalTakeEngineParts = ISVehicleMechanics.onTakeEngineParts
        ISVehicleMechanics.onTakeEngineParts = function(playerObj, part)
            if not canUseEngineMechanics(playerObj, part, false) then
                flashMechanicsFailure(playerObj)
                return
            end
            return originalTakeEngineParts(playerObj, part)
        end
    end

    if ISVehicleMechanics and ISVehicleMechanics.onRepairEngine then
        local originalRepairEngine = ISVehicleMechanics.onRepairEngine
        ISVehicleMechanics.onRepairEngine = function(playerObj, part)
            if not canUseEngineMechanics(playerObj, part, true) then
                flashMechanicsFailure(playerObj)
                return
            end
            return originalRepairEngine(playerObj, part)
        end
    end

    NPCFW_VehicleMenuHooks.mechanicsCharacterInstalled = true
end

local function installSafeVehicleMenuHooks()
    if NPCFW_VehicleMenuHooks.installed or not ISVehicleMenu then return end

    if ISVehicleMenu.onEnter then
        local originalOnEnter = ISVehicleMenu.onEnter
        ISVehicleMenu.onEnter = function(playerObj, vehicle, seat)
            debugLog("ISVehicleMenu.onEnter player=" .. charLabel(playerObj)
                .. " vehicle=" .. vehicleLabel(vehicle)
                .. " " .. seatInfo(playerObj, vehicle, seat, false))
            return callWithSafeRadialMenu(playerObj, originalOnEnter, playerObj, vehicle, seat)
        end
    end

    if ISVehicleMenu.onExit then
        local originalOnExit = ISVehicleMenu.onExit
        ISVehicleMenu.onExit = function(playerObj, seatFrom)
            if not isCurrentMechanicsCharacter(playerObj) then
                debugLog("ISVehicleMenu.onExit blocked stale player=" .. charLabel(playerObj))
                return
            end
            debugLog("ISVehicleMenu.onExit player=" .. charLabel(playerObj)
                .. " seatFrom=" .. tostring(seatFrom))
            return callWithSafeRadialMenu(playerObj, originalOnExit, playerObj, seatFrom)
        end
    end

    if ISOpenVehicleDoor and ISOpenVehicleDoor.selectContainerInLootWindow then
        local originalSelectContainerInLootWindow = ISOpenVehicleDoor.selectContainerInLootWindow
        ISOpenVehicleDoor.selectContainerInLootWindow = function(self)
            if not self or not self.character then return end
            local playerNum = 0
            pcall(function() playerNum = self.character:getPlayerNum() end)
            local loot = nil
            if getPlayerLoot then
                local ok, value = pcall(function() return getPlayerLoot(playerNum) end)
                if ok then loot = value end
            end
            if not loot or not loot.setForceSelectedContainer then
                debugLog("ISOpenVehicleDoor.selectContainer skipped missingLoot playerNum=" .. tostring(playerNum)
                    .. " character=" .. charLabel(self.character))
                return
            end
            return originalSelectContainerInLootWindow(self)
        end
    end

    NPCFW_VehicleMenuHooks.installed = true
    installMechanicsCharacterHooks()
    debugLog("installSafeVehicleMenuHooks installed")
end

local function actionCharacter(action)
    return action and action.character or nil
end

local function actionVehicle(action)
    if not action then return nil end
    if action.vehicle then return action.vehicle end
    if action.goal and action.goal[1] == "VehicleSeat" then return action.goal[2] end
    if action.part then
        return safeValue(function() return action.part:getVehicle() end, nil)
    end
    return nil
end

local function actionSeat(action)
    if not action then return -1 end
    if action.seat then return tonumber(action.seat) or -1 end
    if action.seatTo then return tonumber(action.seatTo) or -1 end
    if action.goal and action.goal[1] == "VehicleSeat" then return tonumber(action.goal[3]) or -1 end
    return -1
end

local function actionInfo(action)
    local character = actionCharacter(action)
    local vehicle = actionVehicle(action)
    local seat = actionSeat(action)
    return "character=" .. charLabel(character)
        .. " action=" .. tostring(action and action.Type or "nil")
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " " .. seatInfo(character, vehicle, seat, false)
        .. " started=" .. tostring(action and action.started)
        .. " progress=" .. fmtNum(safeValue(function()
            return action and action.getJobDelta and action:getJobDelta() or nil
        end, nil))
        .. " maxTime=" .. tostring(action and action.maxTime)
end

local function queueInfo(character)
    local queue = character and ISTimedActionQueue and ISTimedActionQueue.queues
        and ISTimedActionQueue.queues[character] or nil
    if not queue or not queue.queue then return "luaQueue=nil" end
    local names = {}
    for index = 1, math.min(#queue.queue, 6) do
        local action = queue.queue[index]
        table.insert(names, tostring(action and action.Type or action))
    end
    if #queue.queue > 6 then table.insert(names, "...") end
    local current = queue.queue[1]
    return "luaQueue=" .. tostring(#queue.queue) .. "[" .. table.concat(names, ",") .. "]"
        .. " currentProgress=" .. fmtNum(safeValue(function()
            return current and current.getJobDelta and current:getJobDelta() or nil
        end, nil))
end

local function actionCall(original, self, ...)
    local result = { pcall(original, self, ...) }
    if not result[1] then
        debugLog("ACTION ERROR " .. tostring(result[2]) .. " " .. actionInfo(self))
        error(result[2])
    end
    return result[2], result[3], result[4], result[5]
end

local function isVehicleSeatPathAction(action)
    return action and action.goal and action.goal[1] == "VehicleSeat"
end

local function wrapActionMethod(actionTable, actionName, methodName, shouldLog, throttleUpdate)
    if not actionTable or not actionTable[methodName] then return end
    local original = actionTable[methodName]
    actionTable[methodName] = function(self, ...)
        local should = not shouldLog or shouldLog(self)
        if should and methodName == "update" and throttleUpdate then
            self.npcfwDebugUpdateTicks = (self.npcfwDebugUpdateTicks or 0) + 1
            should = self.npcfwDebugUpdateTicks == 1 or self.npcfwDebugUpdateTicks % throttleUpdate == 0
        end
        if should and methodName ~= "isValid" then
            debugLog(actionName .. "." .. methodName .. " BEFORE " .. actionInfo(self))
        end
        local result = { pcall(original, self, ...) }
        if not result[1] then
            debugLog(actionName .. "." .. methodName .. " ERROR " .. tostring(result[2])
                .. " " .. actionInfo(self))
            error(result[2])
        end
        if should then
            if methodName == "isValid" then
                local valid = result[2] == true
                if self.npcfwDebugLastValid ~= valid then
                    self.npcfwDebugLastValid = valid
                    debugLog(actionName .. ".isValid -> " .. tostring(valid)
                        .. " " .. actionInfo(self))
                end
            else
                debugLog(actionName .. "." .. methodName .. " AFTER " .. actionInfo(self))
            end
        end
        return result[2], result[3], result[4], result[5]
    end
end

local function installVehicleTimedActionDebugHooks()
    if NPCFW_VehicleMenuHooks.timedActionDebugInstalled then return end
    if not VEHICLE_ENTRY_DEBUG then return end

    wrapActionMethod(ISPathFindAction, "ISPathFindAction", "start", isVehicleSeatPathAction, nil)
    wrapActionMethod(ISPathFindAction, "ISPathFindAction", "update", isVehicleSeatPathAction, 60)
    wrapActionMethod(ISPathFindAction, "ISPathFindAction", "stop", isVehicleSeatPathAction, nil)
    wrapActionMethod(ISPathFindAction, "ISPathFindAction", "perform", isVehicleSeatPathAction, nil)

    wrapActionMethod(ISEnterVehicle, "ISEnterVehicle", "isValid", nil, nil)
    wrapActionMethod(ISEnterVehicle, "ISEnterVehicle", "start", nil, nil)
    wrapActionMethod(ISEnterVehicle, "ISEnterVehicle", "update", nil, 30)
    wrapActionMethod(ISEnterVehicle, "ISEnterVehicle", "stop", nil, nil)
    wrapActionMethod(ISEnterVehicle, "ISEnterVehicle", "perform", nil, nil)

    wrapActionMethod(ISOpenVehicleDoor, "ISOpenVehicleDoor", "isValid", nil, nil)
    wrapActionMethod(ISOpenVehicleDoor, "ISOpenVehicleDoor", "start", nil, nil)
    wrapActionMethod(ISOpenVehicleDoor, "ISOpenVehicleDoor", "stop", nil, nil)
    wrapActionMethod(ISOpenVehicleDoor, "ISOpenVehicleDoor", "perform", nil, nil)
    wrapActionMethod(ISOpenVehicleDoor, "ISOpenVehicleDoor", "complete", nil, nil)

    wrapActionMethod(ISUnlockVehicleDoor, "ISUnlockVehicleDoor", "isValid", nil, nil)
    wrapActionMethod(ISUnlockVehicleDoor, "ISUnlockVehicleDoor", "start", nil, nil)
    wrapActionMethod(ISUnlockVehicleDoor, "ISUnlockVehicleDoor", "stop", nil, nil)
    wrapActionMethod(ISUnlockVehicleDoor, "ISUnlockVehicleDoor", "perform", nil, nil)
    wrapActionMethod(ISUnlockVehicleDoor, "ISUnlockVehicleDoor", "complete", nil, nil)

    wrapActionMethod(ISCloseVehicleDoor, "ISCloseVehicleDoor", "isValid", nil, nil)
    wrapActionMethod(ISCloseVehicleDoor, "ISCloseVehicleDoor", "start", nil, nil)
    wrapActionMethod(ISCloseVehicleDoor, "ISCloseVehicleDoor", "stop", nil, nil)
    wrapActionMethod(ISCloseVehicleDoor, "ISCloseVehicleDoor", "perform", nil, nil)
    wrapActionMethod(ISCloseVehicleDoor, "ISCloseVehicleDoor", "complete", nil, nil)

    NPCFW_VehicleMenuHooks.timedActionDebugInstalled = true
    debugLog("installVehicleTimedActionDebugHooks installed")
end

local function stopNPCMovement(npc)
    if not npc then return end
    pcall(function()
        if npc.stopMovement then
            npc:stopMovement()
        end
    end)
    pcall(function()
        local pathfinder = npc:getPathFindBehavior2()
        if pathfinder then pathfinder:cancel() end
        npc:setPath2(nil)
    end)
end

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return os.time() * 1000
end

local function finalSeatReservations(vehicle)
    local reservations = NPCFW_VehicleEntryState.finalSeats[vehicle]
    if not reservations then
        reservations = {}
        NPCFW_VehicleEntryState.finalSeats[vehicle] = reservations
    end
    return reservations
end

local function vehicleDoorOwners(vehicle)
    local owners = NPCFW_VehicleEntryState.doorOwners[vehicle]
    if not owners then
        owners = {}
        NPCFW_VehicleEntryState.doorOwners[vehicle] = owners
    end
    return owners
end

local function releaseEntryReservation(character)
    local entry = NPCFW_VehicleEntryState.active[character]
    if not entry then return end
    debugLog("releaseEntryReservation character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(entry.vehicle)
        .. " finalSeat=" .. tostring(entry.finalSeat)
        .. " entrySeat=" .. tostring(entry.entrySeat))
    local reservations = NPCFW_VehicleEntryState.finalSeats[entry.vehicle]
    if reservations then
        if reservations[entry.finalSeat] == character then
            reservations[entry.finalSeat] = nil
        end
    end
    local owners = NPCFW_VehicleEntryState.doorOwners[entry.vehicle]
    if owners and owners[entry.doorKey] == character then
        owners[entry.doorKey] = nil
    end
    NPCFW_VehicleEntryState.active[character] = nil
end

local function endVehicleEntryAction(character)
    if character and npcfwFinishVehicleEntryAction then
        pcall(npcfwFinishVehicleEntryAction, character)
    end
end

local function cancelVehicleEntry(character)
    debugLog("cancelVehicleEntry character=" .. charLabel(character))
    releaseEntryReservation(character)
    endVehicleEntryAction(character)
    if character then
        pcall(function() ISTimedActionQueue.clear(character) end)
        stopNPCMovement(character)
    end
end

local function finishAttachedVehicleEntry(character)
    local queue = character and ISTimedActionQueue and ISTimedActionQueue.queues
        and ISTimedActionQueue.queues[character] or nil
    local current = queue and queue.queue and queue.queue[1] or nil
    if current and current.Type == "ISEnterVehicle" then
        debugLog("forcing attached ISEnterVehicle completion character=" .. charLabel(character))
        local ok = pcall(function() current:forceComplete() end)
        local entry = NPCFW_VehicleEntryState.active[character]
        if ok and entry then
            entry.startedAt = nowMs()
            return
        end
    end

    -- The passenger is already owned by BaseVehicle. Releasing our wrapper is
    -- safe here; clearing the queue would call ISEnterVehicle.stop() and eject it.
    releaseEntryReservation(character)
    endVehicleEntryAction(character)
end

local function cancelEntriesForVehicle(vehicle)
    if not vehicle then return end
    local toCancel = {}
    for character, entry in pairs(NPCFW_VehicleEntryState.active) do
        if entry and entry.vehicle == vehicle then
            table.insert(toCancel, character)
        end
    end
    for _, character in ipairs(toCancel) do
        cancelVehicleEntry(character)
    end
end

local function isSeatFree(vehicle, seat)
    seat = tonumber(seat) or -1
    if not vehicle or seat < 0 then
        debugLog("isSeatFree false invalid vehicle=" .. vehicleLabel(vehicle) .. " seat=" .. tostring(seat))
        return false
    end
    local okInstalled, installed = pcall(function() return vehicle:isSeatInstalled(seat) end)
    if okInstalled and installed == false then
        debugLog("isSeatFree false notInstalled vehicle=" .. vehicleLabel(vehicle) .. " seat=" .. tostring(seat))
        return false
    end
    local okChar, occupant = pcall(function() return vehicle:getCharacter(seat) end)
    if okChar and occupant then
        debugLog("isSeatFree false occupant=" .. tostring(occupant)
            .. " vehicle=" .. vehicleLabel(vehicle)
            .. " seat=" .. tostring(seat))
        return false
    end
    local okOccupied, occupied = pcall(function() return vehicle:isSeatOccupied(seat) end)
    local free = not (okOccupied and occupied)
    if not free then
        debugLog("isSeatFree false occupied vehicle=" .. vehicleLabel(vehicle)
            .. " seat=" .. tostring(seat))
    end
    return free
end

local function distanceToPassengerDoor(character, vehicle, seat)
    local ok, value = pcall(function()
        local outside = vehicle:getPassengerPosition(seat, "outside")
        if not outside then return nil end
        local pos = Vector3f.new()
        vehicle:getWorldPos(outside:getOffset(), pos)
        local dx = character:getX() - pos:x()
        local dy = character:getY() - pos:y()
        return dx * dx + dy * dy
    end)
    return ok and value or nil
end

local function vehicleSpeedKmh(vehicle)
    return math.abs(tonumber(safeValue(function()
        return vehicle:getCurrentSpeedKmHour()
    end, 0)) or 0)
end

local function stoppedForEntry(vehicle)
    return vehicleSpeedKmh(vehicle) <= VEHICLE_ENTRY_START_SPEED_KMH
end

local function passengerUsesDoor2(character, vehicle, seat)
    local ok, useDoor2 = pcall(function()
        return vehicle:isPassengerUseDoor2(character, seat)
    end)
    return ok and useDoor2 == true
end

local function passengerDoorPart(vehicle, seat, useDoor2)
    local ok, part = pcall(function()
        if useDoor2 then return vehicle:getPassengerDoor2(seat) end
        return vehicle:getPassengerDoor(seat)
    end)
    return ok and part or nil
end

local function isEntryBlocked(character, vehicle, seat, useDoor2)
    local ok, blocked = pcall(function()
        if useDoor2 then
            return vehicle:isEnterBlocked2(character, seat)
        end
        return vehicle:isEnterBlocked(character, seat)
    end)
    return ok and blocked == true
end

local function isLockedEntryDoor(vehicle, seat, useDoor2)
    local part = passengerDoorPart(vehicle, seat, useDoor2)
    local ok, locked = pcall(function()
        return part and part:getDoor() and part:getInventoryItem()
            and part:getDoor():isLocked()
    end)
    return ok and locked == true
end

local function findEntrySeat(character, vehicle, finalSeat, excludedSeat)
    finalSeat = tonumber(finalSeat) or -1
    if finalSeat < 0 then
        debugLog("findEntrySeat invalid finalSeat character=" .. charLabel(character)
            .. " vehicle=" .. vehicleLabel(vehicle)
            .. " finalSeat=" .. tostring(finalSeat))
        return -1
    end

    local finalUseDoor2 = passengerUsesDoor2(character, vehicle, finalSeat)
    debugLog("findEntrySeat start character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " finalSeat=" .. tostring(finalSeat)
        .. " useDoor2=" .. tostring(finalUseDoor2)
        .. " " .. seatInfo(character, vehicle, finalSeat, finalUseDoor2))
    if finalSeat ~= excludedSeat
            and (not isEntryBlocked(character, vehicle, finalSeat, finalUseDoor2)
                or isLockedEntryDoor(vehicle, finalSeat, finalUseDoor2)) then
        debugLog("findEntrySeat usingFinal finalSeat=" .. tostring(finalSeat)
            .. " character=" .. charLabel(character))
        return finalSeat, finalUseDoor2
    end

    local bestSeat = -1
    local bestScore = 999999
    local bestUseDoor2 = false
    local max = 0
    pcall(function() max = vehicle:getMaxPassengers() end)
    for seat = 0, max - 1 do
        if seat ~= finalSeat and seat ~= excludedSeat
                and isSeatFree(vehicle, seat) then
            local okSwitch, canSwitch = pcall(function() return vehicle:canSwitchSeat(seat, finalSeat) end)
            local candidateUseDoor2 = passengerUsesDoor2(character, vehicle, seat)
            if okSwitch and canSwitch
                    and (not isEntryBlocked(character, vehicle, seat, candidateUseDoor2)
                        or isLockedEntryDoor(vehicle, seat, candidateUseDoor2)) then
                local score = distanceToPassengerDoor(character, vehicle, seat) or 999999
                debugLog("findEntrySeat candidate entrySeat=" .. tostring(seat)
                    .. " score=" .. tostring(score)
                    .. " " .. seatInfo(character, vehicle, seat, candidateUseDoor2))
                if score < bestScore then
                    bestScore = score
                    bestSeat = seat
                    bestUseDoor2 = candidateUseDoor2
                end
            end
        end
    end
    debugLog("findEntrySeat result entrySeat=" .. tostring(bestSeat)
        .. " finalSeat=" .. tostring(finalSeat)
        .. " character=" .. charLabel(character))
    return bestSeat, bestUseDoor2
end

local function canUnlockDoor(character, vehicle, doorPart)
    if not character or not vehicle or not doorPart then return false end
    local ok, canUnlock = pcall(function()
        return vehicle:canUnlockDoor(doorPart, character)
    end)
    if ok and canUnlock == true then return true end
    return false
end

local function addUnlockIfNeeded(character, vehicle, doorPart)
    if not doorPart or not doorPart:getDoor() or not doorPart:getInventoryItem() then return true end
    local door = doorPart:getDoor()
    if not door:isLocked() then return true end
    debugLog("addUnlockIfNeeded locked character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " doorPart=" .. tostring(doorPart))
    if vehicle:isKeyIsOnDoor() then
        local key = vehicle:getCurrentKey()
        vehicle:setKeyIsOnDoor(false)
        vehicle:setCurrentKey(nil)
        if key then character:getInventory():AddItem(key) end
        if isClient() then
            sendClientCommand(character, "vehicle", "removeKeyFromDoor", { vehicle = vehicle:getId() })
        end
    elseif canUnlockDoor(character, vehicle, doorPart) then
        debugLog("addUnlockIfNeeded queueUnlock character=" .. charLabel(character)
            .. " doorPart=" .. tostring(doorPart))
        ISTimedActionQueue.add(ISUnlockVehicleDoor:new(character, doorPart))
    else
        debugLog("addUnlockIfNeeded cannotUnlock character=" .. charLabel(character)
            .. " doorPart=" .. tostring(doorPart))
        NPCFW_Gibberish.emitSituation(character, "Party",
            "NPC cannot unlock the vehicle door",
            { target = vehicle, force = true })
        return false
    end
    return true
end

local function setJavaApproachSeat(character, vehicle, entrySeat)
    if npcfwSetVehicleEntryApproachSeat then
        pcall(npcfwSetVehicleEntryApproachSeat,
            character, vehicle, tonumber(entrySeat) or -1)
    end
end

local function entryPrecedes(first, second)
    local firstNeedsGateway = first.entrySeat ~= first.finalSeat
    local secondNeedsGateway = second.entrySeat ~= second.finalSeat
    if firstNeedsGateway ~= secondNeedsGateway then return firstNeedsGateway end
    return (first.sequence or 0) < (second.sequence or 0)
end

local function tryClaimEntryDoor(character, entry)
    local owners = vehicleDoorOwners(entry.vehicle)
    local owner = owners[entry.doorKey]
    if owner == character then
        entry.waitingForDoor = false
        return true
    end
    if owner and NPCFW_VehicleEntryState.active[owner] then return false end
    owners[entry.doorKey] = nil

    local firstCharacter, firstEntry = nil, nil
    for queuedCharacter, queuedEntry in pairs(NPCFW_VehicleEntryState.active) do
        if queuedEntry.vehicle == entry.vehicle
                and queuedEntry.doorKey == entry.doorKey
                and not queuedEntry.attached
                and (not firstEntry or entryPrecedes(queuedEntry, firstEntry)) then
            firstCharacter, firstEntry = queuedCharacter, queuedEntry
        end
    end
    if firstCharacter ~= character then return false end

    owners[entry.doorKey] = character
    entry.waitingForDoor = false
    entry.startedAt = nowMs()
    entry.stationarySince = nil
    setJavaApproachSeat(character, entry.vehicle, entry.entrySeat)
    debugLog("entry door claimed character=" .. charLabel(character)
        .. " entrySeat=" .. tostring(entry.entrySeat)
        .. " finalSeat=" .. tostring(entry.finalSeat))
    return true
end

local function onVehicleEntryPathFailed(character, vehicle, entrySeat, finalSeat)
    local entry = NPCFW_VehicleEntryState.active[character]
    if entry and entry.vehicle == vehicle
            and entry.entrySeat == tonumber(entrySeat)
            and entry.finalSeat == tonumber(finalSeat) then
        entry.pathFailed = true
    end
end

local function queueReservedSeatEntry(character, vehicle, finalSeat, entrySeat, useDoor2)
    debugLog("queueReservedSeatEntry start character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " finalSeat=" .. tostring(finalSeat)
        .. " entrySeat=" .. tostring(entrySeat)
        .. " useDoor2=" .. tostring(useDoor2)
        .. " final=" .. seatInfo(character, vehicle, finalSeat, useDoor2)
        .. " entry=" .. seatInfo(character, vehicle, entrySeat, useDoor2))
    local pathAction = ISPathFindAction:pathToVehicleSeat(character, vehicle, entrySeat)
    pathAction:setOnFail(onVehicleEntryPathFailed,
        character, vehicle, entrySeat, finalSeat)
    ISTimedActionQueue.add(pathAction)
    debugLog("queueReservedSeatEntry added ISPathFindAction character=" .. charLabel(character)
        .. " entrySeat=" .. tostring(entrySeat))

    local doorPart = passengerDoorPart(vehicle, entrySeat, useDoor2)

    if doorPart and doorPart:getDoor() and doorPart:getInventoryItem() then
        local door = doorPart:getDoor()
        if not addUnlockIfNeeded(character, vehicle, doorPart) then
            local entry = NPCFW_VehicleEntryState.active[character]
            if entry then
                entry.waitingForUnlock = true
                entry.doorPart = doorPart
                entry.useDoor2 = useDoor2 == true
                entry.startedAt = nowMs()
            end
            return true
        end
        if not door:isOpen() then
            debugLog("queueReservedSeatEntry added ISOpenVehicleDoor character=" .. charLabel(character)
                .. " entrySeat=" .. tostring(entrySeat)
                .. " doorPart=" .. tostring(doorPart))
            ISTimedActionQueue.add(ISOpenVehicleDoor:new(character, vehicle, doorPart))
        end
        debugLog("queueReservedSeatEntry added ISEnterVehicle character=" .. charLabel(character)
            .. " entrySeat=" .. tostring(entrySeat))
        ISTimedActionQueue.add(ISEnterVehicle:new(character, vehicle, entrySeat))
        if entrySeat ~= finalSeat then
            debugLog("queueReservedSeatEntry added ISSwitchVehicleSeat character=" .. charLabel(character)
                .. " from=" .. tostring(entrySeat)
                .. " to=" .. tostring(finalSeat))
            ISTimedActionQueue.add(ISSwitchVehicleSeat:new(character, finalSeat, entrySeat))
        end
        debugLog("queueReservedSeatEntry added ISCloseVehicleDoor character=" .. charLabel(character)
            .. " entrySeat=" .. tostring(entrySeat)
            .. " doorPart=" .. tostring(doorPart))
        ISTimedActionQueue.add(ISCloseVehicleDoor:new(character, vehicle, doorPart))
    else
        debugLog("queueReservedSeatEntry noDoorPart add ISEnterVehicle character=" .. charLabel(character)
            .. " entrySeat=" .. tostring(entrySeat))
        ISTimedActionQueue.add(ISEnterVehicle:new(character, vehicle, entrySeat))
        if entrySeat ~= finalSeat then
            debugLog("queueReservedSeatEntry noDoorPart add ISSwitchVehicleSeat character=" .. charLabel(character)
                .. " from=" .. tostring(entrySeat)
                .. " to=" .. tostring(finalSeat))
            ISTimedActionQueue.add(ISSwitchVehicleSeat:new(character, finalSeat, entrySeat))
        end
    end
    debugLog("queueReservedSeatEntry complete character=" .. charLabel(character))
    return true
end

function NPCFW_VehicleActions.enterReservedSeat(character, vehicle, finalSeat)
    debugLog("enterReservedSeat requested character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " finalSeat=" .. tostring(finalSeat))
    if not character or not vehicle then
        debugLog("enterReservedSeat failed invalid character=" .. charLabel(character)
            .. " vehicle=" .. vehicleLabel(vehicle))
        return false
    end
    finalSeat = tonumber(finalSeat) or -1
    if finalSeat < 0 then
        debugLog("enterReservedSeat failed badSeat character=" .. charLabel(character)
            .. " finalSeat=" .. tostring(finalSeat))
        return false
    end
    if character:getVehicle() == vehicle then
        debugLog("enterReservedSeat alreadyInVehicle character=" .. charLabel(character)
            .. " vehicle=" .. vehicleLabel(vehicle))
        return true
    end
    if not isSeatFree(vehicle, finalSeat) then
        debugLog("enterReservedSeat failed finalSeatNotFree character=" .. charLabel(character)
            .. " " .. seatInfo(character, vehicle, finalSeat, false))
        return false
    end

    releaseEntryReservation(character)
    local reservations = finalSeatReservations(vehicle)
    if reservations[finalSeat] and reservations[finalSeat] ~= character then
        debugLog("enterReservedSeat failed finalSeatReserved character=" .. charLabel(character)
            .. " finalSeat=" .. tostring(finalSeat))
        return false
    end
    reservations[finalSeat] = character

    local entrySeat, useDoor2 = findEntrySeat(character, vehicle, finalSeat)
    if entrySeat < 0 then
        if reservations[finalSeat] == character then reservations[finalSeat] = nil end
        debugLog("enterReservedSeat failed noEntrySeat character=" .. charLabel(character)
            .. " finalSeat=" .. tostring(finalSeat))
        return false
    end

    local now = nowMs()
    NPCFW_VehicleEntryState.nextSequence = NPCFW_VehicleEntryState.nextSequence + 1
    local doorPart = passengerDoorPart(vehicle, entrySeat, useDoor2)
    NPCFW_VehicleEntryState.active[character] = {
        vehicle = vehicle,
        finalSeat = finalSeat,
        entrySeat = entrySeat,
        useDoor2 = useDoor2 == true,
        doorKey = doorPart or entrySeat,
        sequence = NPCFW_VehicleEntryState.nextSequence,
        createdAt = now,
        startedAt = now,
        retries = 0,
        queued = false,
        waitingForDoor = true
    }

    ISTimedActionQueue.clear(character)
    debugLog("enterReservedSeat clearedQueue character=" .. charLabel(character))
    stopNPCMovement(character)
    -- Defer only the timed action chain. Everyone may approach the shared
    -- door staging point now, while gateway/rear seats still board first.
    setJavaApproachSeat(character, vehicle, entrySeat)
    debugLog("enterReservedSeat staged=true queued=false"
        .. " character=" .. charLabel(character)
        .. " finalSeat=" .. tostring(finalSeat)
        .. " entrySeat=" .. tostring(entrySeat))
    return true
end

local function getVehicleSeat(character, vehicle)
    if not character then return -1 end
    vehicle = vehicle or character:getVehicle()
    if not vehicle then return -1 end
    local ok, seat = pcall(function() return vehicle:getSeat(character) end)
    return ok and tonumber(seat) or -1
end

function NPCFW_VehicleActions.getSeat(character, vehicle)
    return getVehicleSeat(character, vehicle)
end

function NPCFW_VehicleActions.getSeatName(vehicle, seat)
    seat = tonumber(seat) or -1
    if seat < 0 then return getText("IGUI_NPCFW_Common_Seat") end
    if seat == 0 then return getText("IGUI_NPCFW_Common_DriverSeat") end

    local ok, script = pcall(function() return vehicle:getScript() end)
    if ok and script then
        local okPassenger, passenger = pcall(function() return script:getPassenger(seat) end)
        if okPassenger and passenger then
            local okId, id = pcall(function() return passenger:getId() end)
            if okId and id then
                local key = "IGUI_Seat" .. tostring(id)
                if getTextOrNull and getTextOrNull(key) ~= nil then
                    return getText(key)
                end
            end
        end
    end

    return getText("IGUI_NPCFW_Common_SeatNumber", seat + 1)
end

function NPCFW_VehicleActions.canSwitchSeat(character, vehicle, seatTo)
    if not character or not vehicle then return false end
    seatTo = tonumber(seatTo) or -1
    if seatTo < 0 then return false end
    if character:getVehicle() ~= vehicle then return false end

    local seatFrom = getVehicleSeat(character, vehicle)
    if seatFrom < 0 or seatFrom == seatTo then return false end
    if not vehicle:isSeatInstalled(seatTo) then return false end
    if not vehicle:canSwitchSeat(seatFrom, seatTo) then return false end

    if vehicle:isSeatOccupied(seatTo) then
        if vehicle:getCharacter(seatTo) then return false end
        return ISVehicleMenu.moveItemsFromSeat(character, vehicle, seatTo, false, false) == true
    end

    return true
end

function NPCFW_VehicleActions.switchSeat(character, vehicle, seatTo)
    if not NPCFW_VehicleActions.canSwitchSeat(character, vehicle, seatTo) then return false end

    ISTimedActionQueue.clear(character)
    if vehicle:isSeatOccupied(seatTo) and not vehicle:getCharacter(seatTo) then
        if not ISVehicleMenu.moveItemsFromSeat(character, vehicle, seatTo, true, false) then
            return false
        end
    end
    ISTimedActionQueue.add(ISSwitchVehicleSeat:new(character, seatTo))
    return true
end

function NPCFW_VehicleActions.swapSeats(first, second)
    if not first or not second or first == second then return false end
    local vehicle = first:getVehicle()
    if not vehicle or second:getVehicle() ~= vehicle then return false end
    if npcfwSwapVehicleSeats then
        ISTimedActionQueue.clear(first)
        ISTimedActionQueue.clear(second)
        local ok, swapped = pcall(function() return npcfwSwapVehicleSeats(first, second) end)
        return ok and swapped == true
    end
    return false
end

function NPCFW_VehicleActions.cancel(npc)
    if not npc then return end
    debugLog("NPCFW_VehicleActions.cancel npc=" .. charLabel(npc))
    releaseEntryReservation(npc)
    endVehicleEntryAction(npc)
    pcall(function() ISTimedActionQueue.clear(npc) end)
    stopNPCMovement(npc)
end

-- Use the vanilla door/switch-seat/exit/close-door action chain. Directly
-- detaching a passenger skips ISBaseTimedAction's movement-lock cleanup and can
-- leave the NPC inert until another character physically updates its square.
function NPCFW_VehicleActions.exitUsingVanilla(npc)
    if not npc then return false end
    local vehicle = npc:getVehicle()
    if not vehicle or not vehicle:isStopped() then return false end

    local seatFrom = vehicle:getSeat(npc)
    if seatFrom == nil or seatFrom < 0 then return false end
    debugLog("exitUsingVanilla begin npc=" .. charLabel(npc)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " seatFrom=" .. tostring(seatFrom))
    vehicle:updateHasExtendOffsetForExit(npc)

    if vehicle:isExitBlocked(npc, seatFrom) then
        local seatTo = ISVehicleMenu.getBestSwitchSeatExit(npc, vehicle, seatFrom)
        debugLog("exitUsingVanilla blocked seatFrom=" .. tostring(seatFrom)
            .. " seatTo=" .. tostring(seatTo)
            .. " npc=" .. charLabel(npc))
        if seatTo == nil then
            vehicle:updateHasExtendOffsetForExitEnd(npc)
            return false
        end

        ISTimedActionQueue.add(ISSwitchVehicleSeat:new(npc, seatTo))
        local doorPart = vehicle:getPassengerDoor(seatTo)
        local door = doorPart and doorPart:getDoor() or nil
        if door and door:isOpen() then
            ISTimedActionQueue.add(ISCloseVehicleDoor:new(npc, vehicle, doorPart))
        end
        ISVehicleMenu.onExitAux(npc, seatTo)
        debugLog("exitUsingVanilla queued switch-seat exit seatTo=" .. tostring(seatTo)
            .. " npc=" .. charLabel(npc))
        return true
    end

    ISVehicleMenu.onExitAux(npc, seatFrom)
    debugLog("exitUsingVanilla queued direct-seat exit seatFrom=" .. tostring(seatFrom)
        .. " npc=" .. charLabel(npc))
    return true
end

local function startReservedSeatEntry(character, entry)
    if not character or not entry or entry.queued then return entry ~= nil end
    entry.startedAt = nowMs()
    entry.progressAt = entry.startedAt
    entry.lastDistance = nil
    entry.lastX = character:getX()
    entry.lastY = character:getY()
    entry.pathFailed = false
    entry.waitingForUnlock = false
    entry.doorPart = nil
    ISTimedActionQueue.clear(character)
    stopNPCMovement(character)
    entry.queued = queueReservedSeatEntry(character, entry.vehicle,
        entry.finalSeat, entry.entrySeat, entry.useDoor2 == true) == true
    return entry.queued
end

local function onVehicleEnterRequested(npc, vehicle, seat)
    debugLog("event OnNPCFWVehicleEnterRequested npc=" .. charLabel(npc)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " seat=" .. tostring(seat))
    local ok, queued = pcall(NPCFW_VehicleActions.enterReservedSeat, npc, vehicle, seat)
    debugLog("event OnNPCFWVehicleEnterRequested result ok=" .. tostring(ok)
        .. " queued=" .. tostring(queued)
        .. " npc=" .. charLabel(npc))
    if not ok or not queued then
        cancelVehicleEntry(npc)
    end
end

local function onVehicleExitRequested(npc)
    debugLog("event OnNPCFWVehicleExitRequested npc=" .. charLabel(npc))
    local ok, queued = pcall(NPCFW_VehicleActions.exitUsingVanilla, npc)
    debugLog("event OnNPCFWVehicleExitRequested result ok=" .. tostring(ok)
        .. " queued=" .. tostring(queued)
        .. " npc=" .. charLabel(npc))
end

local function onVehicleActionCancelRequested(npc)
    debugLog("event OnNPCFWVehicleActionCancelRequested npc=" .. charLabel(npc))
    pcall(NPCFW_VehicleActions.cancel, npc)
end

local function onAnyEnterVehicle(character)
    local entry = NPCFW_VehicleEntryState.active[character]
    local hadActiveEntry = entry ~= nil
    local vehicle = character and character:getVehicle() or nil
    debugLog("event OnEnterVehicle character=" .. charLabel(character)
        .. " hadActiveEntry=" .. tostring(hadActiveEntry)
        .. " vehicle=" .. vehicleLabel(vehicle)
        .. " seat=" .. tostring(getVehicleSeat(character)))
    if character and vehicle then
        NPCFW_VehicleEntryState.leaderVehicles[character] = vehicle
    end
    if hadActiveEntry then
        entry.enterEventSeen = true
        entry.attached = true
        entry.startedAt = nowMs()
    end

    local controlled = getSpecificPlayer and getSpecificPlayer(0) or nil
    if character == controlled and not hadActiveEntry and npcfwOrderPartyEnterLeaderVehicle then
        if vehicle then
            local ok, ordered = pcall(npcfwOrderPartyEnterLeaderVehicle, character)
            debugLog("event OnEnterVehicle orderedParty ok=" .. tostring(ok)
                .. " ordered=" .. tostring(ordered)
                .. " leader=" .. charLabel(character)
                .. " vehicle=" .. vehicleLabel(vehicle))
        end
    end
end

local function onAnyExitVehicle(character)
    local enteredVehicle = character
        and NPCFW_VehicleEntryState.leaderVehicles[character] or nil
    debugLog("event OnExitVehicle character=" .. charLabel(character)
        .. " vehicle=" .. vehicleLabel(enteredVehicle))
    if character and npcfwFinishVehicleExitAction then
        local ok, completed = pcall(npcfwFinishVehicleExitAction, character)
        debugLog("event OnExitVehicle finishExit ok=" .. tostring(ok)
            .. " completed=" .. tostring(completed)
            .. " character=" .. charLabel(character))
    end
    local controlled = getSpecificPlayer and getSpecificPlayer(0) or nil
    if character == controlled then
        cancelEntriesForVehicle(enteredVehicle)
    end
    if character then NPCFW_VehicleEntryState.leaderVehicles[character] = nil end
end

local function currentQueuedAction(character)
    local queue = character and ISTimedActionQueue and ISTimedActionQueue.queues
        and ISTimedActionQueue.queues[character] or nil
    return queue and queue.queue and queue.queue[1] or nil
end

local function pauseReservedSeatEntry(character, entry)
    pcall(function() ISTimedActionQueue.clear(character) end)
    stopNPCMovement(character)
    entry.queued = false
    entry.pathFailed = false
    entry.waitingForUnlock = false
    entry.doorPart = nil
    entry.lastDistance = nil
    entry.stageLastDistance = nil
    entry.lastX = nil
    entry.lastY = nil
    entry.progressAt = nil
    entry.startedAt = nowMs()
end

local function retryReservedSeatEntry(character, entry)
    if not character or not entry or (entry.retries or 0) >= 1 then return false end
    local failedSeat = entry.entrySeat
    local owners = vehicleDoorOwners(entry.vehicle)
    if owners[entry.doorKey] == character then owners[entry.doorKey] = nil end
    pauseReservedSeatEntry(character, entry)
    local nextSeat, useDoor2 = findEntrySeat(character, entry.vehicle,
        entry.finalSeat, failedSeat)
    if nextSeat < 0 then return false end
    entry.entrySeat = nextSeat
    entry.useDoor2 = useDoor2 == true
    entry.doorKey = passengerDoorPart(entry.vehicle, nextSeat, useDoor2) or nextSeat
    entry.waitingForDoor = true
    entry.retries = (entry.retries or 0) + 1
    entry.stationarySince = nowMs()
    setJavaApproachSeat(character, entry.vehicle, entry.entrySeat)
    debugLog("retryReservedSeatEntry character=" .. charLabel(character)
        .. " failedSeat=" .. tostring(failedSeat)
        .. " nextSeat=" .. tostring(nextSeat)
        .. " finalSeat=" .. tostring(entry.finalSeat))
    return true
end

local function finishNearbyFailedEntry(character, entry)
    local distance = distanceToPassengerDoor(character, entry.vehicle, entry.entrySeat)
    if distance and distance > VEHICLE_ENTRY_HANDOFF_DIST_SQ
            or not isSeatFree(entry.vehicle, entry.finalSeat) then return false end
    local ok = pcall(function()
        entry.vehicle:enter(entry.finalSeat, character)
        if character:getVehicle() ~= entry.vehicle then return end
        entry.vehicle:setCharacterPosition(character, entry.finalSeat, "inside")
        entry.vehicle:transmitCharacterPosition(entry.finalSeat, "inside")
        entry.vehicle:playPassengerAnim(entry.finalSeat, "idle")
        triggerEvent("OnEnterVehicle", character)
    end)
    local attached = ok and character:getVehicle() == entry.vehicle
    debugLog("finishNearbyFailedEntry attached=" .. tostring(attached)
        .. " character=" .. charLabel(character)
        .. " finalSeat=" .. tostring(entry.finalSeat))
    return attached
end

local function monitorVehicleEntries()
    local expired = {}
    local attachedExpired = {}
    local completed = {}
    local now = nowMs()
    for character, entry in pairs(NPCFW_VehicleEntryState.active) do
        local done = false
        if VEHICLE_ENTRY_DEBUG and character and entry and entry.vehicle
                and now - (entry.debugLastHeartbeat or 0) >= 2000 then
            entry.debugLastHeartbeat = now
            debugLog("monitor heartbeat character=" .. charLabel(character)
                .. " vehicle=" .. vehicleLabel(entry.vehicle)
                .. " finalSeat=" .. tostring(entry.finalSeat)
                .. " entrySeat=" .. tostring(entry.entrySeat)
                .. " attached=" .. tostring(entry.attached)
                .. " waitingForUnlock=" .. tostring(entry.waitingForUnlock)
                .. " elapsed=" .. tostring(now - (entry.startedAt or now))
                .. " " .. queueInfo(character))
        end
        if not character or not entry or not entry.vehicle then
            done = true
        elseif character:isDead() then
            done = true
        elseif character:getVehicle() == entry.vehicle then
            local currentSeat = getVehicleSeat(character, entry.vehicle)
            if entry.enterEventSeen and currentSeat == entry.finalSeat
                    and not currentQueuedAction(character) then
                table.insert(completed, character)
            else
                -- ISEnterVehicle.start() attaches before the animation completes.
                -- Keep the doorway until OnEnterVehicle and any internal switch.
                if not entry.attached then
                    entry.attached = true
                    debugLog("monitor attached character=" .. charLabel(character)
                        .. " vehicle=" .. vehicleLabel(entry.vehicle)
                        .. " currentSeat=" .. tostring(currentSeat)
                        .. " finalSeat=" .. tostring(entry.finalSeat))
                end
                if now - entry.startedAt > VEHICLE_ENTRY_TIMEOUT_MS then
                    debugLog("monitor timeout attached entry character=" .. charLabel(character)
                        .. " vehicle=" .. vehicleLabel(entry.vehicle)
                        .. " finalSeat=" .. tostring(entry.finalSeat)
                        .. " entrySeat=" .. tostring(entry.entrySeat)
                        .. " elapsed=" .. tostring(now - entry.startedAt))
                    table.insert(attachedExpired, character)
                end
            end
        else
            if not tryClaimEntryDoor(character, entry) then
                entry.waitingForDoor = true
            else
            local speed = vehicleSpeedKmh(entry.vehicle)
            if entry.queued and speed > VEHICLE_ENTRY_CANCEL_SPEED_KMH then
                debugLog("monitor pausing moving vehicle character=" .. charLabel(character)
                    .. " speed=" .. tostring(speed))
                pauseReservedSeatEntry(character, entry)
            end

            if entry.pathFailed then
                if not retryReservedSeatEntry(character, entry) then
                    done = true
                end
            end

            if not done and entry.waitingForUnlock then
                local unlocked = false
                pcall(function()
                    unlocked = entry.doorPart
                        and entry.doorPart:getDoor()
                        and not entry.doorPart:getDoor():isLocked()
                end)
                if unlocked then
                    debugLog("monitor lockedEntry nowUnlocked character=" .. charLabel(character)
                        .. " vehicle=" .. vehicleLabel(entry.vehicle)
                        .. " finalSeat=" .. tostring(entry.finalSeat)
                        .. " entrySeat=" .. tostring(entry.entrySeat))
                    pauseReservedSeatEntry(character, entry)
                elseif now - entry.startedAt > VEHICLE_LOCKED_ENTRY_TIMEOUT_MS then
                    done = true
                end
            end

            if not done and not entry.queued then
                if speed <= VEHICLE_ENTRY_START_SPEED_KMH then
                    local distance = distanceToPassengerDoor(
                        character, entry.vehicle, entry.entrySeat)
                    if not entry.stationarySince
                            or not entry.stageLastDistance
                            or distance and distance < entry.stageLastDistance - 0.01 then
                        entry.stationarySince = now
                    end
                    entry.stageLastDistance = distance
                    if not distance or distance <= VEHICLE_ENTRY_HANDOFF_DIST_SQ then
                        if not startReservedSeatEntry(character, entry) then
                            done = true
                        end
                    elseif now - entry.stationarySince > VEHICLE_ENTRY_TIMEOUT_MS then
                        debugLog("monitor staging stalled character=" .. charLabel(character)
                            .. " entrySeat=" .. tostring(entry.entrySeat)
                            .. " distanceSq=" .. tostring(distance))
                        done = true
                    end
                else
                    entry.stationarySince = nil
                    entry.stageLastDistance = nil
                end
            elseif not done and entry.queued and not entry.waitingForUnlock then
                local current = currentQueuedAction(character)
                if current and current.Type == "ISPathFindAction" then
                    local x, y = character:getX(), character:getY()
                    local distance = distanceToPassengerDoor(
                        character, entry.vehicle, entry.entrySeat)
                    local moved = entry.lastX and entry.lastY
                        and ((x - entry.lastX) * (x - entry.lastX)
                            + (y - entry.lastY) * (y - entry.lastY)) >= 0.0025
                    local closer = distance and (not entry.lastDistance
                        or distance < entry.lastDistance - 0.01)
                    if moved or closer or distance and distance <= 0.09 then
                        entry.progressAt = now
                    end
                    entry.lastX, entry.lastY = x, y
                    entry.lastDistance = distance
                    if now - (entry.progressAt or entry.startedAt)
                            > VEHICLE_ENTRY_STALL_MS then
                        debugLog("monitor path stalled character=" .. charLabel(character)
                            .. " entrySeat=" .. tostring(entry.entrySeat)
                            .. " distanceSq=" .. tostring(distance))
                        if not retryReservedSeatEntry(character, entry) then
                            done = true
                        end
                    end
                elseif not current then
                    if not finishNearbyFailedEntry(character, entry)
                            and not retryReservedSeatEntry(character, entry) then
                        done = true
                    end
                else
                    entry.progressAt = now
                end
                if not done and entry.queued
                        and now - entry.startedAt > VEHICLE_ENTRY_TIMEOUT_MS then
                    if not retryReservedSeatEntry(character, entry) then
                        done = true
                    end
                end
            end
            end
        end
        if done then
            table.insert(expired, character)
        end
    end
    for _, character in ipairs(expired) do
        cancelVehicleEntry(character)
    end
    for _, character in ipairs(attachedExpired) do
        finishAttachedVehicleEntry(character)
    end
    for _, character in ipairs(completed) do
        releaseEntryReservation(character)
        endVehicleEntryAction(character)
    end
end

local function registerVehicleEvents()
    if not registeredVehicleEnterRequestEvent and Events.OnNPCFWVehicleEnterRequested then
        Events.OnNPCFWVehicleEnterRequested.Add(onVehicleEnterRequested)
        registeredVehicleEnterRequestEvent = true
        debugLog("registerVehicleEvents registered OnNPCFWVehicleEnterRequested")
    end
    if not registeredVehicleExitRequestEvent and Events.OnNPCFWVehicleExitRequested then
        Events.OnNPCFWVehicleExitRequested.Add(onVehicleExitRequested)
        registeredVehicleExitRequestEvent = true
        debugLog("registerVehicleEvents registered OnNPCFWVehicleExitRequested")
    end
    if not registeredVehicleCancelEvent and Events.OnNPCFWVehicleActionCancelRequested then
        Events.OnNPCFWVehicleActionCancelRequested.Add(onVehicleActionCancelRequested)
        registeredVehicleCancelEvent = true
        debugLog("registerVehicleEvents registered OnNPCFWVehicleActionCancelRequested")
    end
    if not registeredLeaderVehicleEnterEvent and Events.OnEnterVehicle then
        Events.OnEnterVehicle.Add(onAnyEnterVehicle)
        registeredLeaderVehicleEnterEvent = true
        debugLog("registerVehicleEvents registered OnEnterVehicle")
    end
    if not registeredLeaderVehicleExitEvent and Events.OnExitVehicle then
        Events.OnExitVehicle.Add(onAnyExitVehicle)
        registeredLeaderVehicleExitEvent = true
        debugLog("registerVehicleEvents registered OnExitVehicle")
    end
    if registeredVehicleEnterRequestEvent and registeredVehicleExitRequestEvent
            and registeredVehicleCancelEvent
            and registeredLeaderVehicleEnterEvent and registeredLeaderVehicleExitEvent then
        Events.OnTick.Remove(registerVehicleEvents)
    end
end

installSafeVehicleMenuHooks()
installVehicleTimedActionDebugHooks()
registerVehicleEvents()
Events.OnGameStart.Add(registerVehicleEvents)
Events.OnGameStart.Add(installSafeVehicleMenuHooks)
Events.OnGameStart.Add(installVehicleTimedActionDebugHooks)
Events.OnTick.Add(monitorVehicleEntries)
Events.OnTick.Add(registerVehicleEvents)
