require "TimedActions/ISTimedActionQueue"
require "TimedActions/ISBaseTimedAction"
require "Farming/TimedActions/ISWaterPlantAction"
require "Farming/TimedActions/ISHarvestPlantAction"
require "Farming/TimedActions/ISSeedActionNew"
require "Farming/TimedActions/ISPlowAction"
require "Farming/TimedActions/ISShovelAction"
require "Farming/TimedActions/ISCurePlantAction"
require "Farming/TimedActions/ISFertilizeAction"
require "Farming/ISUI/ISFarmingMenu"
require "TimedActions/ISRemoveGrass"
require "TimedActions/ISRemoveBush"
require "NPCFW_Gibberish"

-- The Java farmer owns navigation, reservations, storage transfers and
-- interruption recovery.  This small bridge deliberately leaves the actual
-- crop interaction to Project Zomboid's vanilla timed action.
local farmingStates = setmetatable({}, { __mode = "k" })
local nextToken = 0

local function queueFor(character)
    if not character or not ISTimedActionQueue or not ISTimedActionQueue.queues then
        return nil
    end
    return ISTimedActionQueue.queues[character]
end

local function currentState(character, token)
    local state = farmingStates[character]
    if not state or state.token ~= token then return nil end
    return state
end

local function mark(action, token)
    if not action then return nil end
    action.npcfwFarming = true
    action.npcfwFarmingToken = token
    return action
end

local function beginState(character, square, kind)
    nextToken = nextToken + 1
    local state = {
        token = nextToken,
        status = "running",
        kind = kind,
        x = square:getX(),
        y = square:getY(),
        z = square:getZ(),
    }
    farmingStates[character] = state
    return state
end

local function addTrackedAction(character, action, state)
    if not action or not state then
        if state then state.status = "failed" end
        return false
    end
    mark(action, state.token)
    local vanillaStop = action.stop
    action.stop = function(self)
        local active = currentState(self.character, self.npcfwFarmingToken)
        if active and active.status == "running" then active.status = "failed" end
        if vanillaStop then return vanillaStop(self) end
    end
    if ISTimedActionQueue.add(action) == nil then
        state.status = "failed"
        return false
    end
    ISTimedActionQueue.add(
        NPCFW_FarmerSignalAction:new(character, state.token))
    return true
end

local function hasQueuedAction(character)
    local queue = queueFor(character)
    return queue and queue.queue and #queue.queue > 0
end

function NPCFW_hasFarmerAction(character)
    local queue = queueFor(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwFarming then return true end
    end
    return false
end

function NPCFW_farmerActionStatus(character)
    local state = farmingStates[character]
    return state and state.status or "none"
end

function NPCFW_cancelFarmerActions(character)
    local state = farmingStates[character]
    if state and state.status == "running" then
        state.status = "cancelled"
    end

    local queue = queueFor(character)
    if not queue or not queue.queue then return false end

    local hasFarming = false
    local hasOther = false
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwFarming then
            hasFarming = true
        elseif action then
            hasOther = true
        end
    end
    if not hasFarming then return false end

    if not hasOther then
        ISTimedActionQueue.clear(character)
    else
        for index = #queue.queue, 2, -1 do
            local action = queue.queue[index]
            if action and action.npcfwFarming then
                pcall(function() action:forceCancel() end)
                table.remove(queue.queue, index)
            end
        end
        local current = queue.queue[1]
        if current and current.npcfwFarming then
            pcall(function() current:forceCancel() end)
        end
    end
    return true
end

-- Return a lightweight snapshot of the live vanilla farming objects inside an
-- assigned area.  CGlobalObjectSystem:getLuaObjectAt() refreshes each object
-- from its IsoObject before returning it; this is important immediately after
-- ISPlowAction completes because the Java global-object cache can still carry
-- the pre-action state for a short time.
function NPCFW_scanFarmerArea(minX, minY, maxX, maxY, z)
    if not CFarmingSystem or not CFarmingSystem.instance then return nil end

    local x1 = math.min(math.floor(tonumber(minX) or 0), math.floor(tonumber(maxX) or 0))
    local y1 = math.min(math.floor(tonumber(minY) or 0), math.floor(tonumber(maxY) or 0))
    local x2 = math.max(math.floor(tonumber(minX) or 0), math.floor(tonumber(maxX) or 0))
    local y2 = math.max(math.floor(tonumber(minY) or 0), math.floor(tonumber(maxY) or 0))
    local level = math.floor(tonumber(z) or 0)
    local result = {}

    for x = x1, x2 do
        for y = y1, y2 do
            local plant = CFarmingSystem.instance:getLuaObjectAt(x, y, level)
            if plant then
                if plant.updateFromIsoObject then plant:updateFromIsoObject() end
                table.insert(result, {
                    x = x,
                    y = y,
                    z = level,
                    state = plant.state,
                    typeOfSeed = plant.typeOfSeed,
                    waterLvl = plant.waterLvl,
                    waterNeeded = plant.waterNeeded,
                    waterNeededMax = plant.waterNeededMax,
                    hasVegetable = plant.hasVegetable,
                    mildewLvl = plant.mildewLvl,
                    aphidLvl = plant.aphidLvl,
                    fliesLvl = plant.fliesLvl,
                    slugsLvl = plant.slugsLvl,
                    hasWeeds = plant.hasWeeds,
                    nbOfGrow = plant.nbOfGrow,
                    fertilizer = plant.fertilizer,
                    compost = plant.compost,
                    cursed = plant.cursed,
                })
            end
        end
    end
    return result
end

-- Mirrors SFarmingSystem:hasWeeds() but returns the vanilla action needed to
-- remove the obstruction. Grass is cleared by hand; bushes require a normal
-- CUT_PLANT tool. Trees are deliberately left alone so crop care never turns
-- into an implicit lumber job.
function NPCFW_farmerWeedActionKind(square)
    if not square or not square:getObjects() then return nil end
    local objects = square:getObjects()
    for i = 0, objects:size() - 1 do
        local object = objects:get(i)
        local properties = object and object:getProperties()
        if properties and properties:has(IsoFlagType.canBeRemoved) then
            return "WEED_GRASS"
        end
    end
    for i = 0, objects:size() - 1 do
        local object = objects:get(i)
        local sprite = object and object:getSprite()
        local properties = sprite and sprite:getProperties()
        if properties and properties:has(IsoFlagType.canBeCut) then
            return "WEED_BUSH"
        end
    end
    return nil
end

local function carePlant(square)
    if not square or not CFarmingSystem or not CFarmingSystem.instance then return nil end
    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if plant and plant.updateFromIsoObject then plant:updateFromIsoObject() end
    return plant
end

function NPCFW_queueFarmerCare(character, item, careKind, square)
    if not character or not careKind or not square or hasQueuedAction(character) then
        return false
    end

    local plant = carePlant(square)
    local action = nil
    if careKind == "WEED_GRASS" then
        if NPCFW_farmerWeedActionKind(square) ~= "WEED_GRASS" then return false end
        action = ISRemoveGrass:new(character, square)
    elseif careKind == "WEED_BUSH" then
        if not item or item:getContainer() ~= character:getInventory()
                or item:isBroken() or not item:hasTag(ItemTag.CUT_PLANT)
                or NPCFW_farmerWeedActionKind(square) ~= "WEED_BUSH" then
            return false
        end
        character:setPrimaryHandItem(item)
        action = ISRemoveBush:new(character, square, false)
    else
        if not plant or plant.state ~= "seeded" or not plant:isAlive()
                or not item or item:getContainer() ~= character:getInventory()
                or item:getCurrentUses() <= 0 then return false end
        if careKind == "MILDEW" and item:getType() == "GardeningSprayMilk"
                and (plant.mildewLvl or 0) > 0 then
            action = ISCurePlantAction:new(character, item, 1, plant, 100, "Mildew")
        elseif careKind == "APHIDS" and item:getType() == "GardeningSprayAphids"
                and (plant.aphidLvl or 0) > 0 then
            action = ISCurePlantAction:new(character, item, 1, plant, 100, "Aphids")
        elseif careKind == "FLIES" and item:getType() == "GardeningSprayCigarettes"
                and (plant.fliesLvl or 0) > 0 then
            action = ISCurePlantAction:new(character, item, 1, plant, 100, "Flies")
        elseif careKind == "SLUGS" and item:getType() == "SlugRepellent"
                and (plant.slugsLvl or 0) > 0 then
            action = ISCurePlantAction:new(character, item, 1, plant, 100, "Slugs")
        elseif careKind == "COMPOST" and item:hasTag(ItemTag.COMPOST)
                and not plant.compost then
            action = ISFertilizeAction:new(character, item, plant, 100)
        elseif careKind == "FERTILIZER" and item:hasTag(ItemTag.FERTILIZER)
                and (plant.fertilizer or 0) < 1 then
            action = ISFertilizeAction:new(character, item, plant, 100)
        end
    end

    if not action then return false end
    local state = beginState(character, square, "care:" .. tostring(careKind))
    return addTrackedAction(character, action, state)
end

function NPCFW_farmerCareApplied(careKind, square, previousValue)
    if not careKind or not square then return false end
    if careKind == "WEED_GRASS" or careKind == "WEED_BUSH" then
        return NPCFW_farmerWeedActionKind(square) ~= careKind
    end
    local plant = carePlant(square)
    if not plant then return false end
    local before = tonumber(previousValue) or 0
    if careKind == "MILDEW" then return (plant.mildewLvl or 0) < before end
    if careKind == "APHIDS" then return (plant.aphidLvl or 0) < before end
    if careKind == "FLIES" then return (plant.fliesLvl or 0) < before end
    if careKind == "SLUGS" then return (plant.slugsLvl or 0) < before end
    if careKind == "COMPOST" then return plant.compost == true end
    if careKind == "FERTILIZER" then return (plant.fertilizer or 0) > before end
    return false
end

NPCFW_FarmerSignalAction = ISBaseTimedAction:derive(
    "NPCFW_FarmerSignalAction")

function NPCFW_FarmerSignalAction:isValid()
    return currentState(self.character, self.token) ~= nil
end

function NPCFW_FarmerSignalAction:perform()
    local state = currentState(self.character, self.token)
    if state then state.status = "complete" end
    ISBaseTimedAction.perform(self)
end

function NPCFW_FarmerSignalAction:complete()
    local state = currentState(self.character, self.token)
    if state then state.status = "complete" end
    return true
end

function NPCFW_FarmerSignalAction:new(character, token)
    local action = ISBaseTimedAction.new(self, character)
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action.maxTime = 1
    action.token = token
    action.useProgressBar = false
    return mark(action, token)
end

function NPCFW_queueFarmerWater(character, item, uses, square)
    if not character or not item or not square or hasQueuedAction(character) then
        return false
    end
    if item:getContainer() ~= character:getInventory() then return false end

    local available = ISFarmingMenu.getWaterUsesInteger(item)
    local requested = math.max(0, math.floor(tonumber(uses) or 0))
    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if not plant or plant.waterLvl >= 100 or available <= 0 or requested <= 0 then
        return false
    end

    local missing = math.ceil((100 - plant.waterLvl) / 10)
    local actualUses = math.min(10, requested, available, missing)
    if actualUses <= 0 then return false end

    local state = beginState(character, square, "water")

    local action = ISWaterPlantAction:new(
        character, item, actualUses, square, 20 + (6 * actualUses))
    return addTrackedAction(character, action, state)
end

function NPCFW_queueFarmerHarvest(character, square)
    if not character or not square or hasQueuedAction(character) then return false end
    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if plant and plant.updateFromIsoObject then plant:updateFromIsoObject() end
    if not plant or not plant.canHarvest or not plant:canHarvest() then return false end

    local state = beginState(character, square, "harvest")
    return addTrackedAction(
        character,
        ISHarvestPlantAction:new(character, plant, 100),
        state)
end

-- Returns the nearest loaded square inside the assigned boundary which the
-- vanilla farming menu considers valid for a new furrow. Java supplies a
-- small exclusion set for reserved, unreachable, or recently failed tiles.
-- Keeping this scan in Lua avoids crossing the Java/Lua boundary once per
-- selected tile.
function NPCFW_findFarmerDigSquare(character, minX, minY, maxX, maxY, z,
        excluded, rowOrientation, rowOffset, layoutMode)
    if not character or not ISFarmingMenu or not ISFarmingMenu.canDigHereSquare then
        return nil
    end

    local x1 = math.min(math.floor(tonumber(minX) or 0), math.floor(tonumber(maxX) or 0))
    local y1 = math.min(math.floor(tonumber(minY) or 0), math.floor(tonumber(maxY) or 0))
    local x2 = math.max(math.floor(tonumber(minX) or 0), math.floor(tonumber(maxX) or 0))
    local y2 = math.max(math.floor(tonumber(minY) or 0), math.floor(tonumber(maxY) or 0))
    local level = math.floor(tonumber(z) or 0)
    local orientation = tostring(rowOrientation or "")
    local mode = string.upper(tostring(layoutMode or "CLASSIC_ROWS"))
    local offset = math.max(0, math.floor(tonumber(rowOffset) or 0)) % 2
    local cell = getCell()
    if not cell then return nil end

    local bestSquare = nil
    local bestDistance = math.huge
    local characterX = character:getX()
    local characterY = character:getY()
    for x = x1, x2 do
        for y = y1, y2 do
            local key = tostring(x) .. ":" .. tostring(y) .. ":" .. tostring(level)
            local inPlantingRow
            if mode == "TEND_EXISTING" then
                inPlantingRow = false
            elseif mode == "DISEASE_SPACING" then
                inPlantingRow = ((x - x1) % 2 == 0)
                    and ((y - y1) % 2 == 0)
            else
                inPlantingRow = orientation == "EAST_WEST"
                    and ((y - y1) % 2 == offset)
                    or orientation == "NORTH_SOUTH"
                    and ((x - x1) % 2 == offset)
                    or orientation ~= "EAST_WEST" and orientation ~= "NORTH_SOUTH"
            end
            if inPlantingRow and (not excluded or excluded[key] ~= true) then
                local square = cell:getGridSquare(x, y, level)
                if square and ISFarmingMenu.canDigHereSquare(square) then
                    local dx = (x + 0.5) - characterX
                    local dy = (y + 0.5) - characterY
                    local distance = dx * dx + dy * dy
                    if distance < bestDistance then
                        bestDistance = distance
                        bestSquare = square
                    end
                end
            end
        end
    end
    return bestSquare
end

-- A vanilla farming action can mutate the crop just before an interruption
-- removes our trailing signal action.  Java uses this check to recognize that
-- completed work instead of retrying a now-invalid action.
function NPCFW_farmerActionApplied(kind, square, cropId)
    if not kind or not square or not CFarmingSystem or not CFarmingSystem.instance then
        return false
    end
    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if plant and plant.updateFromIsoObject then plant:updateFromIsoObject() end
    if kind == "dig" then
        return plant ~= nil and plant.state == "plow"
    elseif kind == "seed" then
        return plant ~= nil and plant.state == "seeded"
            and tostring(plant.typeOfSeed or "") == tostring(cropId or "")
    elseif kind == "harvest" then
        return plant == nil or not plant.canHarvest or not plant:canHarvest()
    elseif kind == "reclaim" then
        return plant == nil
    end
    return false
end

function NPCFW_queueFarmerDig(character, tool, square)
    if not character or not tool or not square or hasQueuedAction(character) then
        return false
    end
    if tool:getContainer() ~= character:getInventory()
            or tool:isBroken()
            or not tool:hasTag(ItemTag.DIG_PLOW)
            or not ISFarmingMenu.canDigHereSquare(square) then
        return false
    end

    local state = beginState(character, square, "dig")
    return addTrackedAction(
        character,
        ISPlowAction:new(character, square, tool),
        state)
end

-- Remove a finished or ruined crop using the same vanilla action exposed by
-- the farming context menu. Java keeps ownership of navigation and the tool,
-- and can reuse that tool to plow the cleared tile without a storage roundtrip.
function NPCFW_queueFarmerReclaim(character, tool, square)
    if not character or not tool or not square or hasQueuedAction(character) then
        return false
    end
    if tool:getContainer() ~= character:getInventory()
            or tool:isBroken() or not tool:hasTag(ItemTag.DIG_PLOW) then
        return false
    end

    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if plant and plant.updateFromIsoObject then plant:updateFromIsoObject() end
    local stateName = plant and tostring(plant.state or "") or ""
    if not plant or (stateName ~= "dead" and stateName ~= "rotten"
            and stateName ~= "destroyed" and stateName ~= "harvested"
            and stateName ~= "removed") then
        return false
    end

    character:setPrimaryHandItem(tool)
    local state = beginState(character, square, "reclaim")
    return addTrackedAction(
        character,
        ISShovelAction:new(character, tool, plant, 40),
        state)
end

local function cropAcceptsSeed(cropId, fullType)
    local registry = farming_vegetableconf and farming_vegetableconf.props
    local props = registry and registry[cropId]
    if not props then return false end
    local seedTypes = props.seedTypes
    if seedTypes then
        for _, seedType in ipairs(seedTypes) do
            if seedType == fullType then return true end
        end
        return false
    end
    return props.seedName == fullType
end

function NPCFW_queueFarmerSeed(character, seed, cropId, square)
    if not character or not seed or not cropId or not square
            or hasQueuedAction(character) then return false end
    if seed:getContainer() ~= character:getInventory() then return false end
    local plant = CFarmingSystem.instance:getLuaObjectOnSquare(square)
    if plant and plant.updateFromIsoObject then plant:updateFromIsoObject() end
    if not plant or plant.state ~= "plow" then return false end
    if not cropAcceptsSeed(cropId, seed:getFullType()) then return false end

    local state = beginState(character, square, "seed")
    local queued = addTrackedAction(
        character,
        ISSeedActionNew:new(character, seed, cropId, plant),
        state)
    if queued then NPCFW_Gibberish.emit(character, "farm.planting") end
    return queued
end
