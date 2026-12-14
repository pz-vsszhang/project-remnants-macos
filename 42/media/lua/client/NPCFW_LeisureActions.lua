require "TimedActions/ISTimedActionQueue"
require "TimedActions/ISBaseTimedAction"
require "TimedActions/ISReadABook"
require "TimedActions/ISEatFoodAction"
require "TimedActions/ISRestAction"
require "TimedActions/ISWaitWhileGettingUp"
require "TimedActions/ISFitnessAction"
require "Definitions/FitnessExercises"
require "Vehicles/TimedActions/ISPathFindAction"
require "RadioCom/ISRadioAction"
require "TimedActions/ISDeviceBatteryAction"
require "TimedActions/ISDeviceMediaAction"
require "TimedActions/ISLoadBulletsInMagazine"
require "TimedActions/ISUnloadBulletsFromMagazine"
require "TimedActions/ISEjectMagazine"
require "TimedActions/ISInsertMagazine"
require "TimedActions/ISRackFirearm"
require "TimedActions/ISReloadWeaponAction"
require "TimedActions/ISUnequipAction"
require "TimedActions/ISWearClothing"
require "TimedActions/ISWringClothing"
require "TimedActions/ISOpenCloseDoor"
require "TimedActions/ISOpenCloseWindow"
require "TimedActions/ISWashClothing"
require "TimedActions/ISWashYourself"
require "TimedActions/ISCraftAction"
require "ISUI/ISInventoryPaneContextMenu"
require "ISUI/ISLightSourceRadialMenu"
require "NPCFW_SleepActions"

local leisureStates = setmetatable({}, { __mode = "k" })
local activeWatchers = setmetatable({}, { __mode = "k" })
local nextToken = 0
local SEAT_ENTRY_TIMEOUT_MS = 3000

local function nowMs()
    return getTimestampMs and getTimestampMs() or 0
end

local function queueFor(character)
    if not character or not ISTimedActionQueue or not ISTimedActionQueue.queues then
        return nil
    end
    return ISTimedActionQueue.queues[character]
end

local function beginState(character, kind)
    nextToken = nextToken + 1
    local state = {
        token = nextToken,
        kind = kind,
        status = "running",
    }
    leisureStates[character] = state
    return state
end

local function currentState(character, token)
    local state = leisureStates[character]
    if not state or state.token ~= token then return nil end
    return state
end

local function mark(action, kind, token)
    if not action then return nil end
    action.npcfwLeisure = true
    action.npcfwLeisureKind = kind
    action.npcfwLeisureToken = token
    return action
end

local function markFailed(character, token)
    local state = currentState(character, token)
    if state then
        state.status = "failed"
    end
    activeWatchers[character] = nil
end

local function hasQueuedActions(character)
    local queue = queueFor(character)
    return queue and queue.queue and #queue.queue > 0
end

local ammunitionActionTypes = {
    ISEjectMagazine = true,
    ISInsertMagazine = true,
    ISLoadBulletsInMagazine = true,
    ISUnloadBulletsFromMagazine = true,
    ISReloadWeaponAction = true,
    ISRackFirearm = true,
    ISQueueActionsAction = true,
}

-- Automatic external-magazine reload can enqueue its fill/insert children
-- only after the initial eject finishes. Adopt those vanilla children into
-- the same leisure token so interruption never leaves an orphan reload queue.
local function adoptDeferredAmmunitionActions(character)
    local state = leisureStates[character]
    if not state or state.status ~= "running"
            or state.kind ~= "ammunition" then return end
    local queue = queueFor(character)
    if not queue or not queue.queue then return end
    for _, action in ipairs(queue.queue) do
        local actionType = action and (action.Type or action.type) or nil
        if action and not action.npcfwLeisure
                and ammunitionActionTypes[actionType] then
            mark(action, "ammunition", state.token)
        end
    end
end

function NPCFW_hasLeisureAction(character)
    adoptDeferredAmmunitionActions(character)
    local queue = queueFor(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwLeisure then return true end
    end
    return false
end

function NPCFW_hasNonLeisureTimedAction(character)
    adoptDeferredAmmunitionActions(character)
    local queue = queueFor(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and not action.npcfwLeisure then return true end
    end
    return false
end

function NPCFW_leisureActionStatus(character)
    local state = leisureStates[character]
    return state and state.status or "none"
end

function NPCFW_cancelLeisureActions(character, preserveSeat)
    adoptDeferredAmmunitionActions(character)
    local state = leisureStates[character]
    if state then state.status = "cancelled" end
    activeWatchers[character] = nil
    if character and not preserveSeat then
        -- Do not leave forceGetUp latched on a standing resident. That stale
        -- variable can cancel the very next SitOnFurniture transition.
        pcall(function()
            if character:isSittingOnFurniture() or character:isSitOnGround() then
                character:setVariable("forceGetUp", true)
            else
                character:clearVariable("forceGetUp")
            end
        end)
    end

    local queue = queueFor(character)
    if not queue or not queue.queue then
        return false
    end

    local hasLeisure = false
    local hasOther = false
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwLeisure then
            hasLeisure = true
        elseif action then
            hasOther = true
        end
    end
    if not hasLeisure then return false end

    if not hasOther then
        ISTimedActionQueue.clear(character)
    else
        for index = #queue.queue, 2, -1 do
            local action = queue.queue[index]
            if action and action.npcfwLeisure then
                pcall(function() action:forceCancel() end)
                table.remove(queue.queue, index)
            end
        end
        local current = queue.queue[1]
        if current and current.npcfwLeisure then
            pcall(function() current:forceCancel() end)
        end
    end
    return true
end

NPCFW_LeisureSignalAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureSignalAction")

function NPCFW_LeisureSignalAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.status == "running"
end

function NPCFW_LeisureSignalAction:perform()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "complete" end
    activeWatchers[self.character] = nil
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureSignalAction:complete()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "complete" end
    activeWatchers[self.character] = nil
    return true
end

function NPCFW_LeisureSignalAction:new(character, kind, token)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = 1
    action.kind = kind
    action.token = token
    action.useProgressBar = false
    return mark(action, kind, token)
end

-- Vanilla washing behavior with one deliberate rules change: NPC residents
-- consume only 30% of the normal water while still cleaning every dirty part.
NPCFW_LeisureBathAction = ISWashYourself:derive(
    "NPCFW_LeisureBathAction")

function NPCFW_LeisureBathAction:isValid()
    local state = currentState(self.character, self.token)
    if not state or state.status ~= "running" or not self.sink then return false end
    local required = ISWashYourself.GetRequiredWater(self.character)
        * self.waterScale
    local ok, amount = pcall(function() return self.sink:getFluidAmount() end)
    return ok and required > 0 and amount + 0.001 >= required
end

function NPCFW_LeisureBathAction:stop()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    ISWashYourself.stop(self)
end

function NPCFW_LeisureBathAction:complete()
    local visual = self.character:getHumanVisual()
    local cleanedParts = 0
    for index = 1, BloodBodyPartType.MAX:index() do
        local part = BloodBodyPartType.FromIndex(index - 1)
        if self:washPart(visual, part) then
            cleanedParts = cleanedParts + 1
            if self.soaps then
                self.character:getStats():remove(CharacterStat.UNHAPPINESS, 2)
            end
        end
    end
    self:removeAllMakeup()
    sendHumanVisual(self.character)

    local waterUsed = cleanedParts * self.waterScale
    if instanceof(self.sink, "IsoWorldInventoryObject") then
        self.sink:useFluid(waterUsed)
    elseif self.sink:useFluid(waterUsed) > 0 then
        self.sink:transmitModData()
    end
    return true
end

function NPCFW_LeisureBathAction:new(character, sink, token, waterScale)
    local action = ISWashYourself.new(self, character, sink)
    action.token = token
    action.kind = "bath"
    action.waterScale = math.max(0.01,
        math.min(1.0, tonumber(waterScale) or 0.30))
    return mark(action, action.kind, token)
end

function NPCFW_queueLeisureBath(character, sink, waterScale)
    if not character or not sink or hasQueuedActions(character) then return false end
    local state = beginState(character, "bath")
    local action = NPCFW_LeisureBathAction:new(
        character, sink, state.token, waterScale)
    if not action or not action:isValid()
            or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, state.kind, state.token))
    return true
end

-- Vanilla ISFitnessAction treats movement from any IsoPlayer as player input.
-- IsoNPCs deliberately receive steering from their AI controller, so the stock
-- action cancels itself, clears Fitness.currentExe, and can still receive a
-- delayed ActiveAnimLooped callback.  Keep vanilla's animation/stat handling,
-- but make movement cancellation local-player-only and ignore stale callbacks.
NPCFW_LeisureFitnessAction = ISFitnessAction:derive(
    "NPCFW_LeisureFitnessAction")

local function finishNpcfwExercise(action)
    if action.npcfwExerciseFinished then return end
    action.npcfwExerciseFinished = true
    local character = action.character
    if character then
        character:setVariable("ExerciseStarted", false)
        character:setVariable("ExerciseEnded", true)
    end
    if action.fitness then
        pcall(function() action.fitness:setCurrentExercise(null) end)
    end
end

function NPCFW_LeisureFitnessAction:update()
    local character = self.character
    if not character then
        self.npcfwExerciseCancelled = true
        self:forceStop()
        return
    end

    if character:isClimbing() or character:isAiming()
            or character:isSittingOnFurniture() then
        self.npcfwExerciseCancelled = true
        self:forceStop()
        return
    end
    if character:isSneaking() then character:setSneaking(false) end

    local moodles = character:getMoodles()
    local endurance = moodles
        and moodles:getMoodleLevel(MoodleType.ENDURANCE) or 0
    local enduranceLimit = ISFitnessUI
        and ISFitnessUI.enduranceLevelThreshold or 3
    if (character:isLocalPlayer() and character:pressedMovement(true))
            or endurance > enduranceLimit then
        character:setVariable("ExerciseStarted", false)
        character:setVariable("ExerciseEnded", true)
        self.npcfwExerciseCancelled = true
        self:forceStop()
        return
    end

    if getGameTime():getCalender():getTimeInMillis() > self.endMS
            or (self.npcfwRealtimeDeadline
                and nowMs() >= self.npcfwRealtimeDeadline) then
        finishNpcfwExercise(self)
        self:forceComplete()
        return
    end
    if self.exeData and self.exeData.metabolics then
        character:setMetabolicTarget(self.exeData.metabolics)
    end
end

function NPCFW_LeisureFitnessAction:waitToStart()
    local character = self.character
    if not character then return false end
    if character:isAiming() then character:nullifyAiming() end
    if character:isSneaking() then character:setSneaking(false) end
    if character:isSittingOnFurniture() then
        character:setVariable("forceGetUp", true)
        character:setVariable("pressedRunButton", true)
        character:setVariable("getUpQuick", true)
    end
    if character:isClimbing() or character:isSittingOnFurniture() then
        if not self.npcfwWaitStartedAt then
            self.npcfwWaitStartedAt = nowMs()
            return true
        end
        if nowMs() - self.npcfwWaitStartedAt >= SEAT_ENTRY_TIMEOUT_MS then
            self.npcfwExerciseCancelled = true
            markFailed(character, self.npcfwLeisureToken)
            self:forceStop()
            return false
        end
        return true
    end
    return false
end

function NPCFW_LeisureFitnessAction:forceStop()
    if not self.npcfwExerciseFinished then
        self.npcfwExerciseCancelled = true
    end
    ISFitnessAction.forceStop(self)
end

function NPCFW_LeisureFitnessAction:stop()
    local state = currentState(self.character, self.npcfwLeisureToken)
    if state and state.status == "running" and not self.npcfwExerciseFinished then
        state.status = "failed"
    end
    ISFitnessAction.stop(self)
end

local function ensureNpcfwCurrentExercise(action)
    if not action or not action.fitness or not action.exeDataType then
        return false
    end
    local ok, current = pcall(function()
        return action.fitness:getCurrentExe()
    end)
    if ok and current then return true end

    -- FitnessState can clear currentExe when an AI-driven IsoNPC briefly
    -- transitions through idle even though its timed action is still active.
    -- Vanilla exeLooped() dereferences that field without a nil check.
    pcall(function()
        action.fitness:setCurrentExercise(action.exeDataType)
    end)
    ok, current = pcall(function()
        return action.fitness:getCurrentExe()
    end)
    return ok and current ~= nil
end

function NPCFW_LeisureFitnessAction:animEvent(event, parameter)
    local state = currentState(self.character, self.npcfwLeisureToken)
    if self.npcfwExerciseCancelled or self.npcfwExerciseFinished
            or not state or state.status ~= "running" then
        return
    end
    if event == "ActiveAnimLooped" and not ensureNpcfwCurrentExercise(self) then
        state.status = "failed"
        self.npcfwExerciseCancelled = true
        self:forceStop()
        return
    end
    ISFitnessAction.animEvent(self, event, parameter)
end

function NPCFW_LeisureFitnessAction:perform()
    finishNpcfwExercise(self)
    ISFitnessAction.perform(self)
end

function NPCFW_LeisureFitnessAction:complete()
    finishNpcfwExercise(self)
    return ISFitnessAction.complete(self)
end

function NPCFW_LeisureFitnessAction:new(
        character, exercise, timeToExe, exeData, exeDataType)
    local action = ISFitnessAction.new(
        self, character, exercise, timeToExe, exeData, exeDataType)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.npcfwRealtimeDeadline = nowMs()
        + math.max(60, (tonumber(timeToExe) or 10)) * 60000 * 2
    return action
end

NPCFW_LeisureWatchAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureWatchAction")

function NPCFW_LeisureWatchAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.status == "running"
        and self.character ~= nil and self.character:getVehicle() == nil
end

function NPCFW_LeisureWatchAction:waitToStart()
    if self.character:isSittingOnFurniture() then return false end
    if not self.seatWaitStartedAt then
        self.seatWaitStartedAt = nowMs()
        return true
    end

    if nowMs() - self.seatWaitStartedAt >= SEAT_ENTRY_TIMEOUT_MS then
        self.seatWaitTimedOut = true
        markFailed(self.character, self.token)
        return false
    end
    return true
end

function NPCFW_LeisureWatchAction:start()
    if self.seatWaitTimedOut then
        self:forceStop()
        return
    end
    if self.television then
        activeWatchers[self.character] = self.television
    end
    self.moodTick = 0
end

function NPCFW_LeisureWatchAction:update()
    if not self.character:isSittingOnFurniture() then
        markFailed(self.character, self.token)
        self:forceStop()
        return
    end
    if self.television then
        activeWatchers[self.character] = self.television
        self.moodTick = self.moodTick + 1
        if self.moodTick >= 120 then
            self.moodTick = 0
            local stats = self.character:getStats()
            if stats then
                stats:set(CharacterStat.BOREDOM,
                    math.max(0, stats:get(CharacterStat.BOREDOM) - 0.006))
                stats:set(CharacterStat.UNHAPPINESS,
                    math.max(0, stats:get(CharacterStat.UNHAPPINESS) - 0.002))
                stats:set(CharacterStat.STRESS,
                    math.max(0, stats:get(CharacterStat.STRESS) - 0.001))
            end
        end
    end
end

function NPCFW_LeisureWatchAction:stop()
    activeWatchers[self.character] = nil
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureWatchAction:perform()
    activeWatchers[self.character] = nil
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureWatchAction:complete()
    activeWatchers[self.character] = nil
    return true
end

local function worldMinutesToActionTime(minutes)
    local minutesPerDay = getGameTime():getMinutesPerDay()
    return math.max(300, (tonumber(minutes) or 10) * minutesPerDay * 2)
end

function NPCFW_LeisureWatchAction:new(
        character, kind, token, minutes, television)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = worldMinutesToActionTime(minutes)
    action.kind = kind
    action.token = token
    action.television = television
    action.forceProgressBar = false
    action.useProgressBar = false
    return mark(action, kind, token)
end

NPCFW_LeisureRestAction = ISBaseTimedAction:derive("NPCFW_LeisureRestAction")

function NPCFW_LeisureRestAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.status == "running"
        and self.character ~= nil and self.character:getVehicle() == nil
end

function NPCFW_LeisureRestAction:waitToStart()
    if self.character:isSittingOnFurniture() then return false end
    if not self.seatWaitStartedAt then
        self.seatWaitStartedAt = nowMs()
        return true
    end
    if nowMs() - self.seatWaitStartedAt >= SEAT_ENTRY_TIMEOUT_MS then
        self.seatWaitTimedOut = true
        markFailed(self.character, self.token)
        return false
    end
    return true
end

function NPCFW_LeisureRestAction:start()
    if self.seatWaitTimedOut then
        self:forceStop()
        return
    end
    self.character:setIsResting(true)
end

function NPCFW_LeisureRestAction:stop()
    if self.character then self.character:setIsResting(false) end
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureRestAction:perform()
    if self.character then self.character:setIsResting(false) end
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureRestAction:complete()
    return true
end

function NPCFW_LeisureRestAction:new(character, token, minutes)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = worldMinutesToActionTime(minutes)
    action.kind = "rest"
    action.token = token
    action.forceProgressBar = false
    action.useProgressBar = false
    return mark(action, "rest", token)
end

NPCFW_LeisureAmbientAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureAmbientAction")

function NPCFW_LeisureAmbientAction:isValid()
    local state = currentState(self.character, self.token)
    if not state or state.status ~= "running" or not self.device then return false end
    local data = self.device:getDeviceData()
    if not data or not data:getIsTurnedOn() or data:getPower() <= 0 then return false end
    if self.kind == "music" and not data:isPlayingMedia() then return false end
    return self.device:getSquare() ~= nil and self.device:getObjectIndex() >= 0
end

function NPCFW_LeisureAmbientAction:start()
    self.moodTick = 0
    pcall(function() self.character:faceThisObject(self.device) end)
end

function NPCFW_LeisureAmbientAction:update()
    pcall(function() self.character:faceThisObject(self.device) end)
    self.moodTick = self.moodTick + 1
    if self.moodTick < 120 then return end
    self.moodTick = 0
    local stats = self.character:getStats()
    if not stats then return end
    local boredomRelief = self.kind == "music" and 0.005 or 0.0035
    local unhappinessRelief = self.kind == "music" and 0.0025 or 0.0015
    stats:set(CharacterStat.BOREDOM,
        math.max(0, stats:get(CharacterStat.BOREDOM) - boredomRelief))
    stats:set(CharacterStat.UNHAPPINESS,
        math.max(0, stats:get(CharacterStat.UNHAPPINESS) - unhappinessRelief))
    stats:set(CharacterStat.STRESS,
        math.max(0, stats:get(CharacterStat.STRESS) - 0.001))
end

function NPCFW_LeisureAmbientAction:stop()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureAmbientAction:perform()
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureAmbientAction:complete()
    return true
end

function NPCFW_LeisureAmbientAction:new(character, kind, token, minutes, device)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = worldMinutesToActionTime(minutes)
    action.kind = kind
    action.token = token
    action.device = device
    action.forceProgressBar = false
    action.useProgressBar = false
    return mark(action, kind, token)
end

function NPCFW_queueLeisureAmbient(character, kind, minutes, device)
    if not character or not device or hasQueuedActions(character) then return false end
    if kind ~= "radio" and kind ~= "music" then return false end
    local data = device:getDeviceData()
    if not data or not data:getIsTurnedOn() or data:getPower() <= 0 then return false end
    if kind == "music" and not data:isPlayingMedia() then return false end
    local state = beginState(character, kind)
    local action = NPCFW_LeisureAmbientAction:new(
        character, kind, state.token, tonumber(minutes) or 20, device)
    if not action or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, kind, state.token))
    return true
end

NPCFW_LeisurePersonalAction = ISBaseTimedAction:derive(
    "NPCFW_LeisurePersonalAction")

function NPCFW_LeisurePersonalAction:isValid()
    local state = currentState(self.character, self.token)
    if not state or state.status ~= "running" or not self.item then return false end
    if self.item:getContainer() ~= self.character:getInventory() then return false end
    if self.tool and self.tool:getContainer() ~= self.character:getInventory() then
        return false
    end
    return true
end

function NPCFW_LeisurePersonalAction:waitToStart()
    if not self.seat or self.character:isSittingOnFurniture() then return false end
    if not self.seatWaitStartedAt then
        self.seatWaitStartedAt = nowMs()
        return true
    end
    if nowMs() - self.seatWaitStartedAt >= SEAT_ENTRY_TIMEOUT_MS then
        markFailed(self.character, self.token)
        return false
    end
    return true
end

function NPCFW_LeisurePersonalAction:start()
    self.moodTick = 0
    if self.kind == "map" then
        self:setAnimVariable("ReadType", "newspaper")
        self:setOverrideHandModelsString(nil, "MapInHand")
        self.character:playSoundLocal("MapOpen")
    else
        local readType = self.item:getReadType()
        self:setAnimVariable("ReadType", readType or "book")
        self:setOverrideHandModels(self.tool, self.item)
        self.character:playSound("OpenBook")
    end
    self:setActionAnim(CharacterActionAnims.Read)
    self.character:reportEvent("EventRead")
end

function NPCFW_LeisurePersonalAction:update()
    if self.seat and not self.character:isSittingOnFurniture() then
        markFailed(self.character, self.token)
        self:forceStop()
        return
    end
    self.moodTick = self.moodTick + 1
    if self.moodTick < 120 then return end
    self.moodTick = 0
    local stats = self.character:getStats()
    if not stats then return end
    local boredomRelief = self.kind == "journal" and 0.003 or 0.002
    local stressRelief = self.kind == "journal" and 0.0025 or 0.001
    stats:set(CharacterStat.BOREDOM,
        math.max(0, stats:get(CharacterStat.BOREDOM) - boredomRelief))
    stats:set(CharacterStat.STRESS,
        math.max(0, stats:get(CharacterStat.STRESS) - stressRelief))
end

function NPCFW_LeisurePersonalAction:stop()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    if self.kind == "journal" then
        pcall(function() self.character:playSound("CloseBook") end)
    end
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisurePersonalAction:perform()
    if self.kind == "journal" then
        pcall(function() self.character:playSound("CloseBook") end)
    end
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisurePersonalAction:complete()
    return true
end

function NPCFW_LeisurePersonalAction:new(
        character, kind, token, minutes, item, tool, seat)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = worldMinutesToActionTime(minutes)
    action.kind = kind
    action.token = token
    action.item = item
    action.tool = tool
    action.seat = seat
    action.forceProgressBar = false
    action.useProgressBar = false
    return mark(action, kind, token)
end

local function onPersonalSeatPathFound(character, pathAction, token)
    local state = currentState(character, token)
    if not state then return end
    local seat = pathAction.goalFurnitureObject
    if not seat then
        markFailed(character, token)
        return
    end
    state.seat = seat
    local rest = mark(ISRestAction:new(character, seat, true), state.kind, token)
    if not rest or ISTimedActionQueue.add(rest) == nil then
        markFailed(character, token)
        return
    end
    local action = NPCFW_LeisurePersonalAction:new(
        character, state.kind, token, state.minutes,
        state.item, state.tool, seat)
    if not action or ISTimedActionQueue.add(action) == nil then
        markFailed(character, token)
        return
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, state.kind, token))
end

local function onPersonalSeatPathFailed(character, token)
    markFailed(character, token)
end

function NPCFW_queueLeisurePersonal(
        character, kind, minutes, item, tool, seat)
    if not character or not item or hasQueuedActions(character) then return false end
    if kind ~= "journal" and kind ~= "map" then return false end
    if item:getContainer() ~= character:getInventory() then return false end
    if tool and tool:getContainer() ~= character:getInventory() then return false end
    local state = beginState(character, kind)
    state.minutes = tonumber(minutes) or 30
    state.item = item
    state.tool = tool
    state.seat = seat
    if seat then
        pcall(function() character:clearVariable("forceGetUp") end)
        -- Same native PFB2 route as vanilla Rest, with the NPC-safe timeout
        -- already used by sleep. `true` is vanilla's sprite-grid behavior.
        local path = NPCFW_SleepPathAction:new(character, seat, true)
        if not path then
            state.status = "failed"
            return false
        end
        mark(path, kind, state.token)
        path:setOnComplete(onPersonalSeatPathFound, character, path, state.token)
        path:setOnFail(onPersonalSeatPathFailed, character, state.token)
        return ISTimedActionQueue.add(path) ~= nil
    end
    local action = NPCFW_LeisurePersonalAction:new(
        character, kind, state.token, state.minutes, item, tool, nil)
    if not action or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, kind, state.token))
    return true
end

local function itemBelongsToCharacter(character, item)
    if not character or not item or not item:getContainer() then return false end
    if item:getContainer() == character:getInventory() then return true end
    local ok, owned = pcall(function()
        return item:getContainer():isInCharacterInventory(character)
    end)
    return ok and owned == true
end

NPCFW_LeisureEquipmentInspectionAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureEquipmentInspectionAction")

function NPCFW_LeisureEquipmentInspectionAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.status == "running"
        and itemBelongsToCharacter(self.character, self.item)
end

function NPCFW_LeisureEquipmentInspectionAction:start()
    self:setActionAnim(CharacterActionAnims.Craft)
    self:setOverrideHandModels(self.item, nil)
end

function NPCFW_LeisureEquipmentInspectionAction:stop()
    local state = currentState(self.character, self.token)
    if state and state.status == "running" then state.status = "failed" end
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureEquipmentInspectionAction:perform()
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureEquipmentInspectionAction:complete()
    return true
end

function NPCFW_LeisureEquipmentInspectionAction:new(
        character, kind, token, minutes, item)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = true
    action.stopOnAim = true
    action.maxTime = worldMinutesToActionTime(minutes)
    action.kind = kind
    action.token = token
    action.item = item
    action.forceProgressBar = false
    action.useProgressBar = false
    return mark(action, kind, token)
end

function NPCFW_queueLeisureEquipmentInspection(character, kind, minutes, item)
    if not character or not item or hasQueuedActions(character)
            or not itemBelongsToCharacter(character, item) then return false end
    if kind ~= "weapon" and kind ~= "tool" then return false end
    local state = beginState(character, kind)
    local action = NPCFW_LeisureEquipmentInspectionAction:new(
        character, kind, state.token, tonumber(minutes) or 6, item)
    if not action or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, kind, state.token))
    return true
end

local function markCurrentQueue(character, state)
    local queue = queueFor(character)
    if not queue or not queue.queue then return 0 end
    local marked = 0
    for _, action in ipairs(queue.queue) do
        if action and not action.npcfwLeisure then
            mark(action, "ammunition", state.token)
            marked = marked + 1
        end
    end
    return marked
end

local function markUnmarkedQueue(character, state, kind)
    local queue = queueFor(character)
    if not queue or not queue.queue then return 0 end
    local marked = 0
    for _, action in ipairs(queue.queue) do
        if action and not action.npcfwLeisure then
            mark(action, kind, state.token)
            marked = marked + 1
        end
    end
    return marked
end

function NPCFW_queueLeisureWashClothes(character, source, item)
    if not character or not source or not item or hasQueuedActions(character)
            or not ISWashClothing or (not item:hasBlood() and not item:hasDirt()) then
        return false
    end
    local state = beginState(character, "washClothes")
    ISInventoryPaneContextMenu.transferIfNeeded(character, item)
    markUnmarkedQueue(character, state, state.kind)
    local soaps = character:getInventory():getSoapList(nil, true)
    local noSoap = ISWashClothing.GetSoapRemaining(soaps)
        < ISWashClothing.GetRequiredSoap(item)
    local action = mark(ISWashClothing:new(character, source, item,
        item:getBloodLevel(), item:hasDirt() and 1 or 0, noSoap), state.kind, state.token)
    if not action or action.ignoreAction or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
        character, state.kind, state.token))
    return true
end

function NPCFW_queueLeisureWetClothing(character, wetItem, replacement)
    if not character or not wetItem or hasQueuedActions(character)
            or not instanceof(wetItem, "Clothing")
            or not character:getWornItems():contains(wetItem)
            or wetItem:getWetness() < 70 then return false end
    if replacement and (not instanceof(replacement, "Clothing")
            or replacement:isBroken()
            or replacement:getWetness() > 20
            or replacement:getBodyLocation() ~= wetItem:getBodyLocation()
            or not itemBelongsToCharacter(character, replacement)) then
        return false
    end

    local state = beginState(character, "wetClothing")
    local unequip = mark(
        ISUnequipAction:new(character, wetItem, 50, "leisureWetClothing"),
        state.kind, state.token)
    if not unequip or ISTimedActionQueue.add(unequip) == nil then
        state.status = "failed"
        return false
    end

    if replacement then
        ISInventoryPaneContextMenu.transferIfNeeded(character, replacement)
        markUnmarkedQueue(character, state, state.kind)
        local wear = mark(
            ISWearClothing:new(character, replacement), state.kind, state.token)
        if not wear or ISTimedActionQueue.add(wear) == nil then
            state.status = "failed"
            return false
        end
    end

    local wring = mark(
        ISWringClothing:new(character, wetItem), state.kind, state.token)
    if not wring or ISTimedActionQueue.add(wring) == nil then
        state.status = "failed"
        return false
    end

    if not replacement then
        local rewear = mark(
            ISWearClothing:new(character, wetItem), state.kind, state.token)
        if not rewear or ISTimedActionQueue.add(rewear) == nil then
            state.status = "failed"
            return false
        end
    end
    ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
        character, state.kind, state.token))
    return true
end

local function radioInventoryParameter(character, radio)
    return ISDeviceBatteryAction:getDeviceDataParameter(
        character, radio, "InventoryItem")
end

NPCFW_LeisureRadioPlanAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureRadioPlanAction")

function NPCFW_LeisureRadioPlanAction:isValid()
    return currentState(self.character, self.token) ~= nil
        and itemBelongsToCharacter(self.character, self.radio)
end

function NPCFW_LeisureRadioPlanAction:stop()
    markFailed(self.character, self.token)
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureRadioPlanAction:perform()
    local state = currentState(self.character, self.token)
    local data = self.radio and self.radio:getDeviceData() or nil
    local parameter = self.radio
        and radioInventoryParameter(self.character, self.radio) or nil
    if not state or not data or not parameter then
        markFailed(self.character, self.token)
        ISBaseTimedAction.perform(self)
        return
    end
    local function add(action)
        return action and ISTimedActionQueue.add(
            mark(action, state.kind, state.token)) ~= nil
    end
    if self.turnOff and data:getIsTurnedOn() then
        if not add(ISRadioAction:new(
                "ToggleOnOff", self.character, self.radio)) then
            markFailed(self.character, self.token)
        end
    end
    if self.replaceBattery and state.status == "running" then
        if data:getHasBattery() and not add(ISDeviceBatteryAction:new(
                self.character, true, nil, parameter)) then
            markFailed(self.character, self.token)
        end
        if state.status == "running" and not add(ISDeviceBatteryAction:new(
                self.character, false, self.replacementBattery, parameter)) then
            markFailed(self.character, self.token)
        end
    end
    if state.status == "running" then
        ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
            self.character, state.kind, state.token))
    end
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureRadioPlanAction:complete()
    return true
end

function NPCFW_LeisureRadioPlanAction:new(
        character, radio, replacementBattery, turnOff, replaceBattery, token)
    local action = ISBaseTimedAction.new(self, character)
    action.radio = radio
    action.replacementBattery = replacementBattery
    action.turnOff = turnOff
    action.replaceBattery = replaceBattery
    action.token = token
    action.maxTime = 1
    action.stopOnWalk = false
    action.stopOnRun = true
    action.useProgressBar = false
    return mark(action, "deviceMaintenance", token)
end

function NPCFW_queueLeisureRadioMaintenance(
        character, radio, replacementBattery, turnOff, replaceBattery)
    if not character or not radio or hasQueuedActions(character)
            or not instanceof(radio, "Radio")
            or not itemBelongsToCharacter(character, radio) then return false end
    if replaceBattery == true and (not replacementBattery
            or replacementBattery:getFullType() ~= "Base.Battery"
            or replacementBattery:getCurrentUsesFloat() <= 0.10
            or not itemBelongsToCharacter(character, replacementBattery)) then
        return false
    end
    local data = radio:getDeviceData()
    if not data or not data:isInventoryDevice() then return false end
    local state = beginState(character, "deviceMaintenance")
    ISInventoryPaneContextMenu.transferIfNeeded(character, radio)
    if replacementBattery then
        ISInventoryPaneContextMenu.transferIfNeeded(character, replacementBattery)
    end
    markUnmarkedQueue(character, state, state.kind)
    local plan = NPCFW_LeisureRadioPlanAction:new(
        character, radio, replacementBattery,
        turnOff == true, replaceBattery == true, state.token)
    return plan and ISTimedActionQueue.add(plan) ~= nil
end

NPCFW_LeisureFlashlightStepAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureFlashlightStepAction")

function NPCFW_LeisureFlashlightStepAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.status == "running"
        and itemBelongsToCharacter(self.character, self.item)
end

function NPCFW_LeisureFlashlightStepAction:start()
    self:setActionAnim(CharacterActionAnims.Craft)
    self:setOverrideHandModels(self.item, nil)
end

function NPCFW_LeisureFlashlightStepAction:stop()
    markFailed(self.character, self.token)
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureFlashlightStepAction:perform()
    local state = currentState(self.character, self.token)
    if not state then
        ISBaseTimedAction.perform(self)
        return
    end
    if self.mode == "turnOff" then
        if self.item:canBeActivated() and self.item:isActivated() then
            self.item:setActivated(false)
            syncItemActivated(self.character, self.item)
            self.item:playActivateDeactivateSound()
        end
        ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
            self.character, state.kind, state.token))
    else
        local menu = ISLightSourceRadialMenu:new(self.character)
        -- ISInventoryPaneContextMenu.getContainers() is UI/player-number based
        -- and would inspect the human player's panes for an IsoNPC. Both exact
        -- inputs have already been transferred to the NPC's root inventory,
        -- so build the vanilla recipe container list explicitly.
        local containers = ArrayList.new()
        containers:add(self.character:getInventory())
        local recipe = self.mode == "removeBattery"
            and menu:getRemoveBatteryRecipe(self.item, containers)
            or menu:getInsertBatteryRecipe(self.item, containers)
        if not recipe then
            markFailed(self.character, self.token)
        else
            local craft = ISCraftAction:new(
                self.character, self.item, recipe,
                self.character:getInventory(), containers)
            if craft then ISTimedActionQueue.add(craft) end
            if markUnmarkedQueue(
                    self.character, state, state.kind) <= 0 then
                markFailed(self.character, self.token)
            else
                ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
                    self.character, state.kind, state.token))
            end
        end
    end
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureFlashlightStepAction:complete()
    return true
end

function NPCFW_LeisureFlashlightStepAction:new(character, item, mode, token)
    local action = ISBaseTimedAction.new(self, character)
    action.item = item
    action.mode = mode
    action.token = token
    action.maxTime = 30
    action.stopOnWalk = false
    action.stopOnRun = true
    action.useProgressBar = false
    return mark(action, "deviceMaintenance", token)
end

function NPCFW_queueLeisureFlashlightStep(
        character, flashlight, replacementBattery, mode)
    if not character or not flashlight or hasQueuedActions(character)
            or not itemBelongsToCharacter(character, flashlight)
            or (not flashlight:hasTag(ItemTag.FLASHLIGHT)
                and not flashlight:hasTag(ItemTag.USES_BATTERY)) then
        return false
    end
    if mode ~= "turnOff" and mode ~= "removeBattery"
            and mode ~= "insertBattery" then return false end
    if mode == "insertBattery" and (not replacementBattery
            or replacementBattery:getFullType() ~= "Base.Battery"
            or replacementBattery:getCurrentUsesFloat() <= 0.10
            or not itemBelongsToCharacter(character, replacementBattery)) then
        return false
    end
    ISInventoryPaneContextMenu.transferIfNeeded(character, flashlight)
    if replacementBattery then
        ISInventoryPaneContextMenu.transferIfNeeded(character, replacementBattery)
    end
    local state = beginState(character, "deviceMaintenance")
    markUnmarkedQueue(character, state, state.kind)
    local action = NPCFW_LeisureFlashlightStepAction:new(
        character, flashlight, mode, state.token)
    if not action or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    return true
end

local function validSecurityObject(object)
    if not object then return false end
    local ok, valid = pcall(function()
        return object:getSquare() ~= nil and object:getObjectIndex() >= 0
    end)
    return ok and valid == true
end

local function securityObjectOpen(object)
    if not validSecurityObject(object) then return false end
    if instanceof(object, "IsoWindow") then return object:IsOpen() end
    if instanceof(object, "IsoDoor") then return object:IsOpen() end
    if instanceof(object, "IsoThumpable") and object:isDoor() then
        return object:IsOpen()
    end
    return false
end

NPCFW_LeisureSecurityInspectAction = ISBaseTimedAction:derive(
    "NPCFW_LeisureSecurityInspectAction")

function NPCFW_LeisureSecurityInspectAction:isValid()
    return currentState(self.character, self.token) ~= nil
        and validSecurityObject(self.object)
end

function NPCFW_LeisureSecurityInspectAction:update()
    self.character:faceThisObject(self.object)
end

function NPCFW_LeisureSecurityInspectAction:start()
    self.character:faceThisObject(self.object)
    self:setActionAnim(CharacterActionAnims.Craft)
    self:setOverrideHandModels(nil, nil)
end

function NPCFW_LeisureSecurityInspectAction:stop()
    markFailed(self.character, self.token)
    ISBaseTimedAction.stop(self)
end

function NPCFW_LeisureSecurityInspectAction:perform()
    ISBaseTimedAction.perform(self)
end

function NPCFW_LeisureSecurityInspectAction:complete()
    return true
end

function NPCFW_LeisureSecurityInspectAction:new(character, object, token)
    local action = ISBaseTimedAction.new(self, character)
    action.object = object
    action.token = token
    action.maxTime = 55
    action.stopOnWalk = false
    action.stopOnRun = true
    action.useProgressBar = false
    return mark(action, "security", token)
end

NPCFW_LeisureCloseDoorAction = ISOpenCloseDoor:derive(
    "NPCFW_LeisureCloseDoorAction")

function NPCFW_LeisureCloseDoorAction:complete()
    if securityObjectOpen(self.item) then
        return ISOpenCloseDoor.complete(self)
    end
    return true
end

NPCFW_LeisureCloseWindowAction = ISOpenCloseWindow:derive(
    "NPCFW_LeisureCloseWindowAction")

function NPCFW_LeisureCloseWindowAction:perform()
    if securityObjectOpen(self.object) then
        ISOpenCloseWindow.perform(self)
    else
        ISBaseTimedAction.perform(self)
    end
end

function NPCFW_queueLeisureSecurityInspection(character, object)
    if not character or not validSecurityObject(object)
            or hasQueuedActions(character) then return false end
    local state = beginState(character, "security")
    local inspect = NPCFW_LeisureSecurityInspectAction:new(
        character, object, state.token)
    if not inspect or ISTimedActionQueue.add(inspect) == nil then
        state.status = "failed"
        return false
    end
    -- Always queue a close-only wrapper. It re-checks the object when the
    -- action executes, so a door/window opened during the inspection is
    -- closed, while an already-closed access point is never toggled open.
    local close
    if instanceof(object, "IsoWindow") then
        close = NPCFW_LeisureCloseWindowAction:new(character, object)
    else
        close = NPCFW_LeisureCloseDoorAction:new(character, object)
    end
    if not close or ISTimedActionQueue.add(
            mark(close, state.kind, state.token)) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(NPCFW_LeisureSignalAction:new(
        character, state.kind, state.token))
    return true
end

function NPCFW_queueLeisureAmmoAction(character, mode, item)
    if not character or not item or hasQueuedActions(character) then return false end
    if not itemBelongsToCharacter(character, item) then return false end
    if mode ~= "loadMagazine" and mode ~= "unloadMagazine"
            and mode ~= "topUpWeapon" then return false end

    local state = beginState(character, "ammunition")
    local queued = false
    if mode == "loadMagazine" then
        local ammoType = item:getAmmoType()
        local itemKey = ammoType and ammoType:getItemKey() or nil
        local current = math.max(0, item:getCurrentAmmoCount())
        local maximum = math.max(0, item:getMaxAmmo())
        local available = itemKey
            and character:getInventory():getItemCountRecurse(itemKey) or 0
        if maximum <= current or available <= 0 then
            state.status = "failed"
            return false
        end
        ISInventoryPaneContextMenu.transferIfNeeded(character, item)
        local wanted = current + math.min(maximum - current, available)
        queued = ISTimedActionQueue.add(
            ISLoadBulletsInMagazine:new(character, item, wanted)) ~= nil
    elseif mode == "unloadMagazine" then
        if item:getCurrentAmmoCount() <= 0 or item:getMaxAmmo() <= 0 then
            state.status = "failed"
            return false
        end
        ISInventoryPaneContextMenu.transferIfNeeded(character, item)
        queued = ISTimedActionQueue.add(
            ISUnloadBulletsFromMagazine:new(character, item)) ~= nil
    else
        if character:getPrimaryHandItem() ~= item
                or not instanceof(item, "HandWeapon")
                or not item:isRanged()
                or not ISReloadWeaponAction
                or not ISReloadWeaponAction.BeginAutomaticReload then
            state.status = "failed"
            return false
        end
        local queue = queueFor(character)
        local before = queue and queue.queue and #queue.queue or 0
        ISReloadWeaponAction.BeginAutomaticReload(character, item)
        queue = queueFor(character)
        local after = queue and queue.queue and #queue.queue or 0
        queued = after > before
    end

    if not queued or markCurrentQueue(character, state) <= 0 then
        state.status = "failed"
        return false
    end
    return ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(
            character, "ammunition", state.token)) ~= nil
end

NPCFW_LeisureSmokeAction = ISEatFoodAction:derive(
    "NPCFW_LeisureSmokeAction")

function NPCFW_LeisureSmokeAction:stop()
    local state = currentState(self.character, self.npcfwLeisureToken)
    if state and state.status == "running" then state.status = "failed" end
    ISEatFoodAction.stop(self)
end

function NPCFW_LeisureSmokeAction:new(character, item)
    local action = ISEatFoodAction.new(self, character, item, 1.0)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    return action
end

function NPCFW_queueLeisureSmoke(character, cigarette, lighter)
    if not character or not cigarette or not lighter
            or hasQueuedActions(character) then return false end
    if cigarette:getContainer() ~= character:getInventory()
            or lighter:getContainer() ~= character:getInventory()
            or not cigarette:hasTag(ItemTag.SMOKABLE)
            or lighter:getCurrentUsesFloat() <= 0 then return false end
    local state = beginState(character, "smoke")
    local action = NPCFW_LeisureSmokeAction:new(character, cigarette)
    if not action then
        state.status = "failed"
        return false
    end
    mark(action, "smoke", state.token)
    if ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, "smoke", state.token))
    return true
end

local function makeReadAction(character, item, token)
    local action = ISReadABook:new(character, item)
    if not action then return nil end

    -- NPCs deliberately read at one-fifth player speed.  The vanilla action
    -- still owns page progress, traits, XP, recipes, animation and sounds.
    action.maxTime = action.maxTime * 5.0
    action.displayPrintMedia = function() end
    action.revealPrintMediaLocationsOnMap = function() end
    return mark(action, "read", token)
end

local function onSeatPathFailed(character, token)
    markFailed(character, token)
end

local function onSeatPathFound(character, pathAction, token)
    local state = currentState(character, token)
    if not state then return end
    local seat = pathAction.goalFurnitureObject
    if not seat then
        markFailed(character, token)
        return
    end

    local rest = mark(
        ISRestAction:new(character, seat, true), state.kind, token)
    if not rest or ISTimedActionQueue.add(rest) == nil then
        markFailed(character, token)
        return
    end

    local activity
    if state.kind == "read" then
        activity = makeReadAction(character, state.item, token)
    elseif state.kind == "rest" then
        activity = NPCFW_LeisureRestAction:new(character, token, state.minutes)
    else
        activity = NPCFW_LeisureWatchAction:new(
            character, state.kind, token, state.minutes, state.television)
    end
    if not activity or ISTimedActionQueue.add(activity) == nil then
        markFailed(character, token)
        return
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, state.kind, token))
end

local function queueSeatedActivity(character, state, seat)
    if not seat or not NPCFW_SleepPathAction then return false end
    -- A previous completed/cancelled session may have requested a get-up. A
    -- new reserved seating chain owns the character now, so clear that request
    -- before pathing or the sit animation can immediately unwind itself.
    pcall(function() character:clearVariable("forceGetUp") end)
    local path = NPCFW_SleepPathAction:new(character, seat, true)
    if not path then return false end
    mark(path, state.kind, state.token)
    path:setOnComplete(onSeatPathFound, character, path, state.token)
    path:setOnFail(onSeatPathFailed, character, state.token)
    return ISTimedActionQueue.add(path) ~= nil
end

function NPCFW_canLeisureRead(character, item)
    if not character or not item or not instanceof(item, "Literature") then
        return false
    end
    if character:hasTrait(CharacterTrait.ILLITERATE) then return false end

    local pages = item:getNumberOfPages() or 0
    if pages > 0 then
        local read = character:getAlreadyReadPages(item:getFullType()) or 0
        if read >= pages then return false end

        local skill = item:getSkillTrained()
        local skillBook = skill and SkillBook[skill] or nil
        if skillBook then
            local level = character:getPerkLevel(skillBook.perk)
            if item:getLvlSkillTrained() > level + 1 then return false end
        end
    end

    local recipes = item:getLearnedRecipes()
    if recipes and recipes:size() > 0 then
        local allKnown = true
        for index = 0, recipes:size() - 1 do
            if not character:isRecipeKnown(recipes:get(index)) then
                allKnown = false
                break
            end
        end
        if allKnown then return false end
    end

    if item:hasModData() then
        local data = item:getModData()
        if data.literatureTitle
                and character:isLiteratureRead(data.literatureTitle) then
            return false
        end
        if data.printMedia
                and character:isPrintMediaRead(tostring(data.printMedia)) then
            return false
        end
    end
    return true
end

function NPCFW_queueLeisureRead(character, item, seat)
    if not NPCFW_canLeisureRead(character, item) or hasQueuedActions(character) then
        return false
    end
    if item:getContainer() ~= character:getInventory() then return false end

    local state = beginState(character, "read")
    state.item = item
    if seat then return queueSeatedActivity(character, state, seat) end

    local read = makeReadAction(character, item, state.token)
    if not read or ISTimedActionQueue.add(read) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, "read", state.token))
    return true
end

function NPCFW_queueLeisureWatch(character, seat, minutes, television)
    if not character or not seat or not television or hasQueuedActions(character) then
        return false
    end
    local state = beginState(character, "watch")
    state.minutes = tonumber(minutes) or 15
    state.television = television
    return queueSeatedActivity(character, state, seat)
end

function NPCFW_queueLeisureRest(character, seat, minutes)
    if not character or not seat or hasQueuedActions(character) then return false end
    local state = beginState(character, "rest")
    state.minutes = tonumber(minutes) or 10
    return queueSeatedActivity(character, state, seat)
end

function NPCFW_queueLeisureExercise(character, exercise, minutes)
    if not character or hasQueuedActions(character) then return false end
    local data = FitnessExercises
        and FitnessExercises.exercisesType
        and FitnessExercises.exercisesType[exercise]
    if not data or data.item then return false end

    local state = beginState(character, "exercise")
    local action = NPCFW_LeisureFitnessAction:new(
        character, exercise, tonumber(minutes) or 10, data, data.type)
    if not action then
        state.status = "failed"
        return false
    end
    mark(action, "exercise", state.token)
    if ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, "exercise", state.token))
    return true
end

function NPCFW_queueLeisureGetUp(character)
    if not character or hasQueuedActions(character) then return false end
    local state = beginState(character, "getup")
    local action = mark(
        ISWaitWhileGettingUp:new(character), "getup", state.token)
    if not action or ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, "getup", state.token))
    return true
end

local function addMarked(action, state)
    if not action then return false end
    mark(action, "device", state.token)
    return ISTimedActionQueue.add(action) ~= nil
end

function NPCFW_queueLeisureDeviceAction(
        character, device, mode, mediaItem, turnOff, removeMedia, stopMedia)
    if not character or not device or hasQueuedActions(character) then return false end
    local deviceData = device:getDeviceData()
    if not deviceData then return false end

    local state = beginState(character, "device")
    local parameter = ISDeviceBatteryAction:getDeviceDataParameter(
        character, device, "IsoObject")

    if mode == "prepareVhs" then
        if not mediaItem or mediaItem:getContainer() ~= character:getInventory() then
            state.status = "failed"
            return false
        end
        if not deviceData:hasMedia() then
            if not addMarked(ISDeviceMediaAction:new(
                    character, false, mediaItem, parameter), state) then
                state.status = "failed"
                return false
            end
        end
        if not deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
        if not deviceData:isPlayingMedia() then
            addMarked(ISRadioAction:new(
                "TogglePlayMedia", character, device), state)
        end
    elseif mode == "prepareLive" then
        if not deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
    elseif mode == "prepareMusic" then
        if not deviceData:hasMedia() then
            if not mediaItem or mediaItem:getContainer() ~= character:getInventory() then
                state.status = "failed"
                return false
            end
            if not addMarked(ISDeviceMediaAction:new(
                    character, false, mediaItem, parameter), state) then
                state.status = "failed"
                return false
            end
        end
        if not deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
        if not deviceData:isPlayingMedia() then
            addMarked(ISRadioAction:new(
                "TogglePlayMedia", character, device), state)
        end
    elseif mode == "cleanupVhs" then
        if deviceData:isPlayingMedia() then
            addMarked(ISRadioAction:new(
                "TogglePlayMedia", character, device), state)
        end
        if deviceData:hasMedia() then
            addMarked(ISDeviceMediaAction:new(
                character, true, nil, parameter), state)
        end
        if turnOff == true and deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
    elseif mode == "cleanupLive" then
        if turnOff == true and deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
    elseif mode == "cleanupMusic" then
        if (stopMedia == true or removeMedia == true)
                and deviceData:isPlayingMedia() then
            addMarked(ISRadioAction:new(
                "TogglePlayMedia", character, device), state)
        end
        if removeMedia == true and deviceData:hasMedia() then
            addMarked(ISDeviceMediaAction:new(
                character, true, nil, parameter), state)
        end
        if turnOff == true and deviceData:getIsTurnedOn() then
            addMarked(ISRadioAction:new(
                "ToggleOnOff", character, device), state)
        end
    else
        state.status = "failed"
        return false
    end

    return ISTimedActionQueue.add(
        NPCFW_LeisureSignalAction:new(character, "device", state.token)) ~= nil
end
