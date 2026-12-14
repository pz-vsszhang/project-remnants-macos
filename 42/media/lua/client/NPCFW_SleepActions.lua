require "TimedActions/ISTimedActionQueue"
require "TimedActions/ISBaseTimedAction"
require "TimedActions/ISRestAction"
require "TimedActions/ISUnequipAction"
require "Vehicles/TimedActions/ISPathFindAction"
require "NPCFW_BedPoseResolver"

local sleepStates = setmetatable({}, { __mode = "k" })
local nextToken = 0

local ANIMATION_VARIABLE = "NPCFWSleepAnim"
-- Vanilla's SitOnFurnitureStarted event is emitted at the end of the entry
-- clip. Give Bob_SatChair one settled update before starting Bob_Awake.
local SEAT_SETTLE_MS = 250
local AWAKE_POSE_SETTLE_MS = 100
local WAKE_SEAT_SETTLE_MS = 400
local WAKE_SEAT_TURN_TIMEOUT_MS = 2000
local STAND_TIMEOUT_MS = 3000
local TRANSITION_TIMEOUT_MS = 3000
local PATH_NO_PROGRESS_TIMEOUT_MS = 10000
local PATH_PROGRESS_DIST_SQ = 0.08 * 0.08
local OFFSET_STEP = 0.1

local function nowMs()
    return getTimestampMs and getTimestampMs() or 0
end

local function cancelProbe(character, owner)
    if not character or not npcfwPathfindingCancelProbe then return end
    pcall(npcfwPathfindingCancelProbe, character, owner)
end

local function currentState(character, token)
    local state = sleepStates[character]
    if not state or state.token ~= token then return nil end
    return state
end

local function mark(action, state)
    if not action then return nil end
    action.npcfwSleepPrototype = true
    action.npcfwSleepToken = state.token
    return action
end

local function queueFor(character)
    return character and ISTimedActionQueue and ISTimedActionQueue.queues
        and ISTimedActionQueue.queues[character] or nil
end

local function hasMarkedAction(character)
    local queue = queueFor(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwSleepPrototype then return true end
    end
    return false
end

local function forceGetUp(character)
    if not character then return end
    pcall(function() character:setVariable("forceGetUp", true) end)
end

local function clearController(character)
    if character and npcfwClearSleepAnimationPose then
        pcall(npcfwClearSleepAnimationPose, character)
    elseif character then
        pcall(function() character:clearVariable(ANIMATION_VARIABLE) end)
    end
end

local function normalizeGridPosition(gridPos)
    if not gridPos or gridPos == "" then return nil, nil end
    local east, south = string.match(gridPos, "^([^,]+),([^,]+)$")
    if east then return east, south end

    -- B42 omits the trailing zero for one-row sprite grids ("1" instead
    -- of "1,0"). Restore the omitted coordinate for diagnostic output.
    local only = string.match(gridPos, "^([^,]+)$")
    return only, only and "0" or nil
end

local function bedConfig(bed)
    local props = bed and bed:getProperties() or nil
    local facing = props and props:get("Facing") or nil
    local gridPos = props and props:get("SpriteGridPos") or nil
    local east, south = normalizeGridPosition(gridPos)
    return facing, east, south
end

local function resolvePose(character, bed)
    local pose = NPCFW_BedPoseResolver
        and NPCFW_BedPoseResolver.resolve(character, bed) or nil
    if not pose then return nil, 0, 0 end
    return pose.direction, pose.offsetX or 0, pose.offsetY or 0
end

local function configurePose(character, bed, state)
    local direction, offsetX, offsetY = resolvePose(character, bed)
    state.direction = direction
    state.offsetX = offsetX
    state.offsetY = offsetY
    state.anchorX = character:getX()
    state.anchorY = character:getY()
    state.anchorZ = character:getZ()
    state.seatObject = character:getSitOnFurnitureObject() or bed
    state.seatDirection = character:getSitOnFurnitureDirection()
    state.seatSide = character:getVariableString("SitOnFurnitureDirection")
    if direction then character:faceDirection(direction) end
    if isDebugEnabled and isDebugEnabled() then
        local facing, east, south = bedConfig(bed)
        local sitDirection = character:getSitOnFurnitureDirection()
        print("[NPCFW Sleep] bed=" .. tostring(bed:getTextureName())
            .. " grid=" .. tostring(east) .. "," .. tostring(south)
            .. " facing=" .. tostring(facing)
            .. " sit=" .. tostring(sitDirection and sitDirection:name())
            .. " lie=" .. tostring(direction and direction:name())
            .. " offset=" .. tostring(offsetX) .. "," .. tostring(offsetY)
            .. " anchor=" .. tostring(state.anchorX) .. ","
            .. tostring(state.anchorY) .. "," .. tostring(state.anchorZ))
    end
end

local function applyOffsetStep(action)
    local function applyX()
        local target = action.targetX or 0
        local applied = action.appliedX or 0
        if applied == target then return end
        local step = OFFSET_STEP * target
        applied = applied + step
        action.character:setX(action.character:getX() + step)
        local remaining = target - applied
        if remaining < 0.001 and remaining > -0.001 then
            action.character:setX(action.character:getX() + remaining)
            applied = target
        end
        action.appliedX = applied
    end

    local function applyY()
        local target = action.targetY or 0
        local applied = action.appliedY or 0
        if applied == target then return end
        local step = OFFSET_STEP * target
        applied = applied + step
        action.character:setY(action.character:getY() + step)
        local remaining = target - applied
        if remaining < 0.001 and remaining > -0.001 then
            action.character:setY(action.character:getY() + remaining)
            applied = target
        end
        action.appliedY = applied
    end

    applyX()
    applyY()
end

local function finalizeOffset(action)
    local targetX = action.targetX or 0
    local targetY = action.targetY or 0
    local appliedX = action.appliedX or 0
    local appliedY = action.appliedY or 0
    action.character:setX(action.character:getX() + targetX - appliedX)
    action.character:setY(action.character:getY() + targetY - appliedY)
    action.appliedX = targetX
    action.appliedY = targetY
end

local function setExactPosition(character, x, y, z)
    if not character or x == nil or y == nil or z == nil then return false end
    character:setX(x)
    character:setY(y)
    character:setZ(z)
    pcall(function() character:setCurrentSquareFromPosition() end)
    pcall(function() character:setMovingSquareNow() end)
    return true
end

local function restoreSeatedAnchor(character, state)
    if not character or not state or not state.anchorX or not state.anchorY then
        return false
    end
    setExactPosition(character, state.anchorX, state.anchorY, state.anchorZ)
    pcall(function() character:clearVariable("forceGetUp") end)
    if state.seatObject then
        pcall(function() state.seatObject:setSatChair(true) end)
        pcall(function() character:setSitOnFurnitureObject(state.seatObject) end)
    end
    if state.seatDirection then
        pcall(function()
            character:setSitOnFurnitureDirection(state.seatDirection)
        end)
        -- the sleep clip faces along the furniture. give the anim player a
        -- real turn target so it spins back to the saved sitting direction.
        pcall(function() character:faceDirection(state.seatDirection) end)
    end
    if state.seatSide and state.seatSide ~= "" then
        pcall(function()
            character:setVariable("SitOnFurnitureDirection", state.seatSide)
        end)
    end
    pcall(function() character:setSittingOnFurniture(true) end)
    -- get back to Bob_SatChair first. forceGetUp must start from vanilla's
    -- seated pose/anchor or its deferred stand motion ends inside furniture.
    pcall(function() character:clearVariable(ANIMATION_VARIABLE) end)
    return true
end

local function seatedReturnReady(action)
    local elapsed = nowMs() - action.stageStartedAt
    if elapsed < WAKE_SEAT_SETTLE_MS then return false end
    local ok, turning = pcall(function()
        return action.character:shouldBeTurning()
    end)
    return not ok or turning ~= true or elapsed >= WAKE_SEAT_TURN_TIMEOUT_MS
end

local function restoreStandingTarget(character, state)
    return state and setExactPosition(
        character, state.standX, state.standY, state.standZ) or false
end

local function beginStanding(action, state)
    action.stage = "standing"
    action.stageStartedAt = nowMs()
    if state then state.status = "standing" end
    pcall(function() action.character:clearVariable(ANIMATION_VARIABLE) end)
    forceGetUp(action.character)
end

local function tickStanding(action)
    if not action.character:isSittingOnFurniture()
            and not action.character:isSitOnGround() then
        action:forceComplete()
        return
    end
    forceGetUp(action.character)
    if nowMs() - action.stageStartedAt >= STAND_TIMEOUT_MS then
        action:forceComplete()
    end
end

local function cleanupPoseState(character, state, restoreAnchor, status)
    if not character or state and state.poseCleaned then return end
    if state then
        state.poseCleaned = true
        state.keepPoseOnActionStop = false
        state.poseDetached = false
    end
    if state and restoreAnchor then
        setExactPosition(character, state.anchorX, state.anchorY, state.anchorZ)
    elseif state and status == "complete" then
        -- vanilla deferred movement normally lands here too, but an interrupted
        -- blend can stop short. dont leave anyone inside a bed/couch footprint.
        restoreStandingTarget(character, state)
    end
    pcall(function() character:clearVariable(ANIMATION_VARIABLE) end)
    if state and state.originalHideWeaponModel ~= nil then
        pcall(function()
            character:setHideWeaponModel(state.originalHideWeaponModel)
        end)
    end
    pcall(function() character:setBed(nil) end)
    if status == "complete" then
        pcall(function() character:clearVariable("forceGetUp") end)
    else
        forceGetUp(character)
    end
    if state then state.status = status end
end

-- ISPathFindAction cancels whenever an IsoPlayer reports movement. Keep its
-- native PFB2 flow but only honour that cancellation for a real local player.
-- Failures complete the action
-- (rather than stopping its queue) so failPath can enqueue its sprite-grid
-- retry without the queue being wiped immediately afterwards.
NPCFW_SleepPathAction = ISPathFindAction:derive("NPCFW_SleepPathAction")

local function continueAfterPathFailure(action)
    if action.npcfwFailureQueued then return end
    action.npcfwFailureQueued = true
    if action.onFailFunc then
        local args = action.onFailArgs or {}
        action.onFailFunc(args[1], args[2], args[3], args[4])
    end
    action.runActionsAfterFailing = true
    action:forceComplete()
end

function NPCFW_SleepPathAction:start()
    self.pathProgressAt = nowMs()
    self.pathProgressX = self.character:getX()
    self.pathProgressY = self.character:getY()
    self.pathProgressZ = self.character:getZ()
    ISPathFindAction.start(self)
end

function NPCFW_SleepPathAction:update()
    if self.character:isLocalPlayer()
            and (self.character:pressedMovement(false)
                or self.character:pressedCancelAction()) then
        self:forceStop()
        return
    end

    local now = nowMs()
    local x = self.character:getX()
    local y = self.character:getY()
    local z = self.character:getZ()
    local dx = x - (self.pathProgressX or x)
    local dy = y - (self.pathProgressY or y)
    if z ~= self.pathProgressZ or dx * dx + dy * dy >= PATH_PROGRESS_DIST_SQ then
        self.pathProgressAt = now
        self.pathProgressX = x
        self.pathProgressY = y
        self.pathProgressZ = z
    elseif now - (self.pathProgressAt or now) > PATH_NO_PROGRESS_TIMEOUT_MS then
        continueAfterPathFailure(self)
        return
    end

    local result = self.character:getPathFindBehavior2():update()
    if result == BehaviorResult.Failed then
        if self.goal[1] == "NearestPreferred" and not self.goal[4]
                and #self.goal[3] > 0 then
            self.goal[4] = true
            self.character:getPathFindBehavior2():pathToNearestTable(
                self.goal[3])
            return
        end
        continueAfterPathFailure(self)
        return
    end
    if result == BehaviorResult.Succeeded then
        self:forceComplete()
        return
    end
    if self.character:getPathFindBehavior2():getIsCancelled() then
        if not self.cancelProbed then
            self.cancelProbed = true
            cancelProbe(self.character, "SleepPath:update-cancelled")
        end
        continueAfterPathFailure(self)
    end
end

function NPCFW_SleepPathAction:stop()
    cancelProbe(self.character, "SleepPath:stop")
    ISPathFindAction.stop(self)
end

function NPCFW_SleepPathAction:new(character, bed, allowSpriteGrid)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnAim = false
    action.stopOnWalk = false
    action.stopOnRun = false
    action.maxTime = -1
    action.goal = { "SitOnFurniture", bed, allowSpriteGrid == true }
    return action
end

NPCFW_SleepRestAction = ISRestAction:derive("NPCFW_SleepRestAction")

local function unequipHandItems(character)
    local item = character and character:getPrimaryHandItem() or nil
    if item then
        local action = ISUnequipAction:new(character, item, 1)
        action:complete()
    end
    item = character and character:getSecondaryHandItem() or nil
    if item then
        local action = ISUnequipAction:new(character, item, 1)
        action:complete()
    end
end

function NPCFW_SleepRestAction:start()
    local state = currentState(self.character, self.npcfwSleepToken)
    local sitDirection = self.character:getSitOnFurnitureDirection()
    if state and sitDirection and self.sideStr then
        local position = Vector3f.new()
        local ok, valid = pcall(function()
            return SeatingManager.getInstance():getAdjacentPosition(
                self.character, self.bed, sitDirection:name(), self.sideStr,
                "sitonfurniture", "SitOnFurniture" .. self.sideStr, position)
        end)
        if ok and valid then
            state.standX = position:x()
            state.standY = position:y()
            state.standZ = self.character:getZ()
        end
    end
    -- Preserve the vanilla seating route so its native anchor is established
    -- before the sleeping transition starts.
    ISRestAction.start(self)
    if not isClient() then unequipHandItems(self.character) end
end

function NPCFW_SleepRestAction:serverStart()
    ISRestAction.serverStart(self)
    unequipHandItems(self.character)
end

function NPCFW_SleepRestAction:new(character, bed)
    return ISRestAction.new(self, character, bed, true)
end

-- This action runs after vanilla Rest has settled, refreshes the furniture
-- side from that seated state, then switches into the vanilla sleeping pose.
NPCFW_SleepLieDownAction = ISBaseTimedAction:derive("NPCFW_SleepLieDownAction")

function NPCFW_SleepLieDownAction:isValid()
    return currentState(self.character, self.token) ~= nil
        and self.bed ~= nil and self.bed:getObjectIndex() ~= -1
end

function NPCFW_SleepLieDownAction:furnitureHasSittingData(bed)
    return SeatingManager.getInstance():getTilePositionCount(bed) > 0
end

function NPCFW_SleepLieDownAction:waitToStart()
    if not self.character:isSittingOnFurniture() then
        if nowMs() - self.waitStartedAt <= 5000 then return true end
        local state = currentState(self.character, self.token)
        if state then state.status = "failed" end
        self:forceStop()
        return false
    end
    if not self.restSettledAt then
        self.restSettledAt = nowMs()
        return true
    end
    if nowMs() - self.restSettledAt < SEAT_SETTLE_MS then return true end

    if not self.sideStr then
        local sitDir, sideStr = ISRestAction.calculateSitOnFurnitureDirection(
            self, self.character, self.bed)
        if sideStr then
            self.bed:setSatChair(true)
            self.character:setSitOnFurnitureObject(self.bed)
            self.character:setSitOnFurnitureDirection(sitDir)
            self.sideStr = sideStr
        end
    end
    ISRestAction.setBeforeSitDirection(self)

    if self.character:shouldBeTurning() then
        self.delayStart = 0.2
    else
        if self.delayStart == nil then self.delayStart = 0.2 end
        self.delayStart = self.delayStart
            - getGameTime():getRealworldSecondsSinceLastUpdate()
        if self.delayStart > 0 then return true end
    end
    return self.character:shouldBeTurning()
end

function NPCFW_SleepLieDownAction:start()
    if SeatingManager.getInstance():getTilePositionCount(self.bed) > 0 then
        self.character:reportEvent("EventSitOnFurniture")
        ISRestAction.setWhileSittingDirection(self)
    end
    self.character:setIsResting(true)
    self.character:setBed(self.bed)
    if not isClient() then unequipHandItems(self.character) end
end

function NPCFW_SleepLieDownAction:update()
    local sitting = self.character:isSittingOnFurniture()
    if not sitting and nowMs() - self.startedAt > 3000 then
        local state = currentState(self.character, self.token)
        if state then state.status = "failed" end
        self:forceStop()
        return
    end
    -- AI-only IsoPlayers can remain seated without receiving the local-player
    -- SitOnFurnitureStarted variable.  waitToStart has already waited one
    -- settled seat interval, so do not leave that NPC stuck beside the bed.
    if sitting and (self.character:getVariableBoolean("SitOnFurnitureStarted")
            or (self.restSettledAt
                and nowMs() - self.restSettledAt >= SEAT_SETTLE_MS)) then
        local state = currentState(self.character, self.token)
        if state and not state.poseConfigured then
            configurePose(self.character, self.bed, state)
            state.poseConfigured = true
        end
        self.character:setVariable(ANIMATION_VARIABLE, "Awake")
        self:forceComplete()
    end
end

function NPCFW_SleepLieDownAction:stop()
    self.character:setIsResting(false)
    self.character:setBed(nil)
    ISBaseTimedAction.stop(self)
end

function NPCFW_SleepLieDownAction:complete()
    self.character:setIsResting(false)
    self.character:setBed(nil)
    return true
end

function NPCFW_SleepLieDownAction:new(character, bed, state)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = -1
    action.useProgressBar = false
    -- ISRestAction.setBeforeSitDirection uses this flag to choose the
    -- seat-side animation route.  Without it, it only faces the bed and
    -- never writes SitOnFurnitureDirection, which is the rotation Bob's
    -- lying clips need on one-dimensional bed sprite grids.
    action.useAnimations = true
    action.bed = bed
    action.token = state.token
    action.waitStartedAt = nowMs()
    action.startedAt = nowMs()
    return mark(action, state)
end

NPCFW_SleepPoseAction = ISBaseTimedAction:derive("NPCFW_SleepPoseAction")

function NPCFW_SleepPoseAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and self.bed ~= nil
        and self.bed:getObjectIndex() ~= -1
end

function NPCFW_SleepPoseAction:waitToStart()
    if not self.character:isSittingOnFurniture() then
        if nowMs() - self.waitStartedAt <= 5000 then return true end
        local state = currentState(self.character, self.token)
        if state then state.status = "failed" end
        self:forceStop()
        return false
    end
    return false
end

function NPCFW_SleepPoseAction:start()
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end

    if not state.poseConfigured then
        configurePose(self.character, self.bed, state)
        state.poseConfigured = true
    end
    state.originalHideWeaponModel = self.character:isHideWeaponModel()
    pcall(function() self.character:setHideWeaponModel(true) end)
    pcall(function() self.character:setBed(self.bed) end)

    -- Bob_Awake owns the root transform used by Bob_AwakeToAsleep.
    self.stage = "awake"
    self.stageStartedAt = nowMs()
    self.character:setVariable(ANIMATION_VARIABLE, "Awake")
    state.status = "seating"
end

function NPCFW_SleepPoseAction:beginEntering()
    if self.stage ~= "awake" then return end
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end
    self.stage = "entering"
    self.stageStartedAt = nowMs()
    self.targetX = state.offsetX
    self.targetY = state.offsetY
    self.appliedX = 0
    self.appliedY = 0
    self.character:setVariable(ANIMATION_VARIABLE, "AwakeToAsleep")
    state.status = "entering"
end

function NPCFW_SleepPoseAction:finishEntering()
    if self.stage ~= "entering" then return end
    finalizeOffset(self)
    self.stage = "lying"
    self.stageStartedAt = nowMs()
    self.character:setVariable(ANIMATION_VARIABLE, "Asleep")
    local state = currentState(self.character, self.token)
    if state then state.status = "lying" end
end

function NPCFW_SleepPoseAction:beginExit()
    if self.stage == "exiting" then return end
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end
    if self.stage == "awake" then
        self.stage = "complete"
        self:forceComplete()
        return
    end
    if self.stage == "entering" then self:finishEntering() end
    self.stage = "exiting"
    self.stageStartedAt = nowMs()
    self.targetX = -(state.offsetX or 0)
    self.targetY = -(state.offsetY or 0)
    self.appliedX = 0
    self.appliedY = 0
    self.character:setVariable(ANIMATION_VARIABLE, "AsleepToAwake")
    state.wakeStarted = true
    state.status = "exiting"
end

function NPCFW_SleepPoseAction:finishExiting()
    if self.stage ~= "exiting" then return end
    finalizeOffset(self)
    local state = currentState(self.character, self.token)
    if not state or not restoreSeatedAnchor(self.character, state) then
        self:forceStop()
        return
    end
    self.stage = "wake_seated"
    self.stageStartedAt = nowMs()
    state.status = "wake_seated"
end

function NPCFW_SleepPoseAction:update()
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end

    if self.stage == "awake" then
        if nowMs() - self.stageStartedAt >= AWAKE_POSE_SETTLE_MS then
            self:beginEntering()
        end
    elseif self.stage == "entering" then
        applyOffsetStep(self)
        if nowMs() - self.stageStartedAt > TRANSITION_TIMEOUT_MS then
            self:finishEntering()
        end
    elseif self.stage == "lying" then
        if state.wakeRequested then self:beginExit() end
    elseif self.stage == "exiting" then
        applyOffsetStep(self)
        if nowMs() - self.stageStartedAt > TRANSITION_TIMEOUT_MS then
            self:finishExiting()
        end
    elseif self.stage == "wake_seated" then
        restoreSeatedAnchor(self.character, state)
        if seatedReturnReady(self) then
            beginStanding(self, state)
        end
    elseif self.stage == "standing" then
        tickStanding(self)
    end
end

function NPCFW_SleepPoseAction:animEvent(event, parameter)
    if event == "AsleepEvent" then
        self:finishEntering()
    elseif event == "AwakeEvent" then
        self:finishExiting()
    end
end

local function finishPose(action, cancelled)
    if action.cleaned then return end
    action.cleaned = true
    local state = currentState(action.character, action.token)

    -- Entering vanilla sleep clears an IsoPlayer's timed-action queue. Keep
    -- the already-established lying pose detached from that queue; Java owns
    -- the eight-hour sleep clock and queues the matching wake action later.
    if cancelled and state and state.keepPoseOnActionStop
            and state.status == "lying" then
        state.keepPoseOnActionStop = false
        state.poseDetached = true
        return
    end
    local status = cancelled and state and state.status == "failed"
        and "failed" or cancelled and "cancelled" or "complete"
    cleanupPoseState(action.character, state, cancelled, status)
end

function NPCFW_SleepPoseAction:stop()
    finishPose(self, true)
    ISBaseTimedAction.stop(self)
end

function NPCFW_SleepPoseAction:perform()
    finishPose(self, false)
    ISBaseTimedAction.perform(self)
end

function NPCFW_SleepPoseAction:complete()
    finishPose(self, false)
    return true
end

function NPCFW_SleepPoseAction:new(character, bed, state)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = -1
    action.useProgressBar = false
    action.bed = bed
    action.token = state.token
    action.waitStartedAt = nowMs()
    return mark(action, state)
end

-- When vanilla sleep begins it removes the long-running pose action. This
-- short action is queued only after the vanilla wake clock fires, so the
-- AsleepToAwake clip and positional offset can still be reversed normally.
NPCFW_SleepDetachedWakeAction = ISBaseTimedAction:derive(
    "NPCFW_SleepDetachedWakeAction")

function NPCFW_SleepDetachedWakeAction:isValid()
    local state = currentState(self.character, self.token)
    return state ~= nil and state.poseDetached == true
end

function NPCFW_SleepDetachedWakeAction:start()
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end
    self.startedAt = nowMs()
    self.targetX = -(state.offsetX or 0)
    self.targetY = -(state.offsetY or 0)
    self.appliedX = 0
    self.appliedY = 0
    self.stage = "exiting"
    self.character:setVariable(ANIMATION_VARIABLE, "AsleepToAwake")
    state.status = "exiting"
end

function NPCFW_SleepDetachedWakeAction:finishWakeTransition()
    if self.stage ~= "exiting" then return end
    finalizeOffset(self)
    local state = currentState(self.character, self.token)
    if not state or not restoreSeatedAnchor(self.character, state) then
        self:forceStop()
        return
    end
    self.stage = "wake_seated"
    self.stageStartedAt = nowMs()
    state.status = "wake_seated"
end

function NPCFW_SleepDetachedWakeAction:update()
    local state = currentState(self.character, self.token)
    if not state then
        self:forceStop()
        return
    end
    if self.stage == "exiting" then
        applyOffsetStep(self)
        if nowMs() - (self.startedAt or nowMs()) > TRANSITION_TIMEOUT_MS then
            self:finishWakeTransition()
        end
    elseif self.stage == "wake_seated" then
        restoreSeatedAnchor(self.character, state)
        if seatedReturnReady(self) then
            beginStanding(self, state)
        end
    elseif self.stage == "standing" then
        tickStanding(self)
    end
end

function NPCFW_SleepDetachedWakeAction:animEvent(event, parameter)
    if event == "AwakeEvent" then
        self:finishWakeTransition()
    end
end

function NPCFW_SleepDetachedWakeAction:stop()
    local state = currentState(self.character, self.token)
    cleanupPoseState(self.character, state, true, "cancelled")
    ISBaseTimedAction.stop(self)
end

function NPCFW_SleepDetachedWakeAction:perform()
    local state = currentState(self.character, self.token)
    cleanupPoseState(self.character, state, false, "complete")
    ISBaseTimedAction.perform(self)
end

function NPCFW_SleepDetachedWakeAction:complete()
    local state = currentState(self.character, self.token)
    cleanupPoseState(self.character, state, false, "complete")
    return true
end

function NPCFW_SleepDetachedWakeAction:new(character, state)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = -1
    action.useProgressBar = false
    action.token = state.token
    return mark(action, state)
end

local finishPath

local function failPath(character, bed, token, allowSpriteGrid)
    local state = currentState(character, token)
    if not state then return end
    if allowSpriteGrid then
        state.status = "failed"
        return
    end

    if state.pathRetryQueued then return end
    state.pathRetryQueued = true
    local retry = NPCFW_SleepPathAction:new(character, bed, true)
    if not retry then
        state.status = "failed"
        return
    end
    mark(retry, state)
    retry:setOnComplete(finishPath, character, retry, state.token)
    retry:setOnFail(failPath, character, bed, state.token, true)
    if ISTimedActionQueue.add(retry) == nil then state.status = "failed" end
end

finishPath = function(character, pathAction, token)
    local state = currentState(character, token)
    local bed = state and pathAction
        and pathAction.goalFurnitureObject or state and state.bed or nil
    if not state then return end
    if not bed then
        failPath(character, state.bed, token, false)
        return
    end
    -- PFB2 may report completion twice while it tears down a furniture goal.
    -- Only one Rest/LieDown/Pose chain may own this NPC at a time.
    if state.pathFinished then
        return
    end

    state.pathFinished = true
    state.bed = bed
    state.status = "seating"
    -- fallback for furniture without usable SeatingManager metadata. Rest.start
    -- replaces this with vanilla's exact adjacent animation position when able.
    state.standX = character:getX()
    state.standY = character:getY()
    state.standZ = character:getZ()
    local rest = mark(NPCFW_SleepRestAction:new(character, bed), state)
    local lieDown = NPCFW_SleepLieDownAction:new(character, bed, state)
    local pose = NPCFW_SleepPoseAction:new(character, bed, state)
    if not rest or not lieDown or not pose
            or ISTimedActionQueue.add(rest) == nil
            or ISTimedActionQueue.add(lieDown) == nil
            or ISTimedActionQueue.add(pose) == nil then
        state.status = "failed"
    end
end

function NPCFW_queueSleepPrototype(character, bed, allowSpriteGrid)
    if not character or not bed or not ISTimedActionQueue then return false end
    local previous = sleepStates[character]
    if previous and previous.status ~= "complete"
            and previous.status ~= "cancelled"
            and previous.status ~= "failed" then return false end

    ISTimedActionQueue.clear(character)
    clearController(character)
    nextToken = nextToken + 1
    local state = {
        token = nextToken,
        status = "pathing",
        bed = bed,
        wakeRequested = false,
        wakeStarted = false,
    }
    sleepStates[character] = state

    local path = NPCFW_SleepPathAction:new(
        character, bed, allowSpriteGrid == true)
    if not path then
        state.status = "failed"
        return false
    end
    mark(path, state)
    path:setOnComplete(finishPath, character, path, state.token)
    path:setOnFail(failPath, character, bed, state.token,
        allowSpriteGrid == true)
    if ISTimedActionQueue.add(path) == nil then
        state.status = "failed"
        return false
    end
    return true
end

function NPCFW_sleepPrototypeStatus(character)
    local state = sleepStates[character]
    return state and state.status or "none"
end

function NPCFW_sleepPrototypeDebugSnapshot(character)
    local state = sleepStates[character]
    if not state then return nil end
    return {
        token = state.token,
        status = state.status,
        anchorX = state.anchorX,
        anchorY = state.anchorY,
        anchorZ = state.anchorZ,
        standX = state.standX,
        standY = state.standY,
        standZ = state.standZ,
        offsetX = state.offsetX,
        offsetY = state.offsetY,
    }
end

function NPCFW_commitSleepPrototype(character)
    local state = sleepStates[character]
    if not state or state.status ~= "lying" then return false end
    state.keepPoseOnActionStop = true
    return true
end

function NPCFW_hasSleepPrototypeAction(character)
    return hasMarkedAction(character)
end

function NPCFW_requestSleepPrototypeWake(character)
    local state = sleepStates[character]
    if not state then return false end
    if state.status == "pathing" or state.status == "seating" then
        return NPCFW_cancelSleepPrototype(character)
    end
    if state.status == "complete" or state.status == "failed"
            or state.status == "cancelled" then return false end
    state.wakeRequested = true
    if state.poseDetached and not hasMarkedAction(character) then
        local wake = NPCFW_SleepDetachedWakeAction:new(character, state)
        if not wake or ISTimedActionQueue.add(wake) == nil then return false end
    end
    return true
end

function NPCFW_cancelSleepPrototype(character)
    local state = sleepStates[character]
    if state then
        state.keepPoseOnActionStop = false
        state.status = "cancelled"
    end
    if hasMarkedAction(character) then
        ISTimedActionQueue.clear(character)
    end
    cleanupPoseState(character, state, true, "cancelled")
    clearController(character)
    local stillGettingUp = false
    pcall(function() stillGettingUp = character:isGettingUp() end)
    if character:isSittingOnFurniture() or character:isSitOnGround()
            or stillGettingUp then
        forceGetUp(character)
    else
        pcall(function() character:clearVariable("forceGetUp") end)
    end
    return state ~= nil
end
