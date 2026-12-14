require "TimedActions/ISEatFoodAction"
require "TimedActions/ISDrinkFluidAction"
require "TimedActions/ISApplyBandage"
require "TimedActions/ISCleanBurn"
require "TimedActions/ISDisinfect"
require "TimedActions/ISInventoryTransferAction"
require "TimedActions/ISRemoveBullet"
require "TimedActions/ISRemoveGlass"
require "TimedActions/ISSplint"
require "TimedActions/ISStitch"
require "TimedActions/ISTakeWaterAction"
require "TimedActions/ISTakePillAction"
require "XpSystem/ISUI/ISHealthPanel"
require "Entity/ISEntityUI"
require "Entity/TimedActions/ISHandcraftAction"

local TEMP_CAN_OPENER_MARKER = "NPCFW_TEMP_CAN_OPENER"
local temporaryCanOpeners = setmetatable({}, { __mode = "k" })
local directedResults = setmetatable({}, { __mode = "k" })

NPCFW_DirectedSelfCareSignal = ISBaseTimedAction:derive("NPCFW_DirectedSelfCareSignal")
function NPCFW_DirectedSelfCareSignal:isValid() return true end
function NPCFW_DirectedSelfCareSignal:complete()
    directedResults[self.character] = "completed"
    return true
end
function NPCFW_DirectedSelfCareSignal:perform()
    self:complete()
    ISBaseTimedAction.perform(self)
end
function NPCFW_DirectedSelfCareSignal:new(character)
    local action = ISBaseTimedAction.new(self, character)
    action.maxTime = 1
    action.stopOnWalk = false
    action.stopOnRun = false
    action.npcfwSelfCare = true
    action.npcfwSelfCareKind = "directed"
    return action
end

local function getQueue(character)
    if not character or not ISTimedActionQueue or not ISTimedActionQueue.queues then
        return nil
    end
    return ISTimedActionQueue.queues[character]
end

local function queueLength(character)
    local queue = getQueue(character)
    if not queue or not queue.queue then return 0 end
    return #queue.queue
end

local function markSelfCare(action, kind)
    if not action then return nil end
    action.npcfwSelfCare = true
    action.npcfwSelfCareKind = kind
    if kind == "combatBandage" and action.stop and not action.npcfwCombatStopWrapped then
        action.npcfwCombatStopWrapped = true
        local nativeStop = action.stop
        action.stop = function(self)
            local queue = getQueue(self.character)
            local keep = {}
            for index = #(queue and queue.queue or {}), 1, -1 do
                local queued = queue.queue[index]
                if queued ~= self and queued.npcfwSelfCareKind ~= "combatBandage" then
                    table.insert(keep, 1, queued)
                    table.remove(queue.queue, index)
                end
            end
            nativeStop(self)
            for _, queued in ipairs(keep) do ISTimedActionQueue.add(queued) end
        end
    end
    return action
end

local function forceVisibleSelfCareTiming(action, kind)
    if not action then return nil end
    if kind == "bandage" then
        action.stopOnWalk = true
        action.stopOnRun = true
        if not action.maxTime or action.maxTime < 90 then
            action.maxTime = 120
        end
    elseif kind == "eat" then
        action.stopOnWalk = false
        action.stopOnRun = true
        action.stopOnAim = false
        if not action.maxTime or action.maxTime < 60 then
            action.maxTime = 160
        end
    elseif kind == "drinkFluid" then
        action.stopOnWalk = false
        action.stopOnRun = true
        action.stopOnAim = false
        if not action.maxTime or action.maxTime < 60 then
            action.maxTime = 120
        end
    end
    return action
end

local function itemIsInMainInventory(character, item)
    if not character or not item then return false end
    local inventory = character:getInventory()
    if not inventory then return false end

    -- Vanilla eat/drink actions only accept a direct child of the character's
    -- root inventory.  ItemContainer:contains() may recurse into bags, so use
    -- the item's actual parent instead of treating a backpack item as ready.
    local ok, container = pcall(function() return item:getContainer() end)
    return ok and container == inventory
end

local function isContainerOnCharacter(character, container)
    if not character or not container then return false end
    local inventory = character:getInventory()
    if not inventory then return false end
    if container == inventory then return true end

    -- A bag can itself live inside another wearable bag.  Vanilla exposes the
    -- root inventory explicitly, which lets us accept every carried container
    -- but never pull self-care items from furniture, a corpse, or the ground.
    local ok, outermost = pcall(function()
        return container:getOutermostContainer()
    end)
    return ok and outermost == inventory
end

local function queueSelfCareTransfer(character, item, kind)
    if itemIsInMainInventory(character, item) then return true, nil end
    if not ISInventoryTransferAction then return false end

    local source = item:getContainer()
    local destination = character:getInventory()
    if not source or not destination or not isContainerOnCharacter(character, source) then
        return false
    end

    local transfer = ISInventoryTransferAction:new(
        character, item, source, destination)
    if not transfer or transfer.ignoreAction then return false end

    -- Mark the unpacking action too.  It keeps the NPC's normal job suspended
    -- while the item is moved out of its worn backpack and is cancelled with
    -- the eat/drink action if a threat appears.
    markSelfCare(transfer, kind)
    transfer.npcfwSelfCareTransfer = true

    if ISTimedActionQueue.add(transfer) == nil then return false end
    return true, source
end

local function queueSelfCareReturn(character, item, destination, kind)
    if not character or not item or not destination or not ISInventoryTransferAction then return false end
    local source = character:getInventory()
    if not source or destination == source or not isContainerOnCharacter(character, destination) then
        return false
    end

    -- If the food is fully consumed, vanilla's transfer action harmlessly
    -- completes without adding it back.  A partially used bottle/food item is
    -- returned to the same worn bag instead of cluttering the root inventory.
    local transfer = ISInventoryTransferAction:new(character, item, source, destination)
    if not transfer or transfer.ignoreAction then return false end
    markSelfCare(transfer, kind)
    transfer.npcfwSelfCareTransfer = true

    return ISTimedActionQueue.add(transfer) ~= nil
end

local function removeTemporaryCanOpener(item)
    if not item then return end
    local container = item:getContainer()
    if container then container:Remove(item) end
end

local function cleanupTemporaryCanOpener(character)
    if not character then return end
    removeTemporaryCanOpener(temporaryCanOpeners[character])
    temporaryCanOpeners[character] = nil

    local inventory = character:getInventory()
    local items = inventory and inventory:getItems()
    if not items then return end
    for index = items:size() - 1, 0, -1 do
        local item = items:get(index)
        local data = item and item:getModData()
        if data and data[TEMP_CAN_OPENER_MARKER] then
            inventory:Remove(item)
        end
    end
end

local function collectCraftContainers(container, result, depth)
    if not container or depth > 4 then return end
    result:add(container)
    local items = container:getItems()
    if not items then return end
    for index = 0, items:size() - 1 do
        local item = items:get(index)
        if item and instanceof(item, "InventoryContainer") then
            collectCraftContainers(item:getInventory(), result, depth + 1)
        end
    end
end

local function markQueuedSelfCare(character, kind)
    local queue = getQueue(character)
    if not queue or not queue.queue then return end
    for _, action in ipairs(queue.queue) do
        if action then
            forceVisibleSelfCareTiming(markSelfCare(action, kind), kind)
        end
    end
end

local function finishOpeningFood(logic)
    local character = logic and logic:getPlayer()
    if logic then logic:stopCraftAction() end
    if not character then return end
    cleanupTemporaryCanOpener(character)
    markQueuedSelfCare(character, "eat")
end

local function queueOpeningFood(character, item)
    local recipeName = item and item:getOpeningRecipe()
    local recipe = recipeName and getScriptManager():getCraftRecipe(recipeName)
    if not recipe or not ISEntityUI or not HandcraftLogic then return false end

    cleanupTemporaryCanOpener(character)
    local containers = ArrayList.new()
    collectCraftContainers(character:getInventory(), containers, 0)
    local logic = HandcraftLogic.new(character, nil, nil)
    logic:setIsoObject(logic:findCraftSurface(character, 2))
    logic:setContainers(containers)
    logic:setRecipeFromContextClick(recipe, item)

    local temporaryOpener = nil
    if not logic:canPerformCurrentRecipe() then
        temporaryOpener = character:getInventory():AddItem("Base.TinOpener")
        if not temporaryOpener then return false end
        temporaryOpener:getModData()[TEMP_CAN_OPENER_MARKER] = true
        temporaryCanOpeners[character] = temporaryOpener
        -- HandcraftLogic snapshots container contents; refresh after adding it.
        logic:setContainers(containers)
        logic:setRecipeFromContextClick(recipe, item)
    end
    if not logic:canPerformCurrentRecipe() then
        cleanupTemporaryCanOpener(character)
        return false
    end

    -- B42's openAndEat callback takes an integer percentage, so use the
    -- vanilla full-can path and let the resulting vanilla eat action finish it.
    local action = ISEntityUI.HandcraftStart(character, logic, false, true, 100)
    action = markSelfCare(action, "eat")
    if not action or action.ignoreAction then
        cleanupTemporaryCanOpener(character)
        return false
    end
    action:setOnComplete(finishOpeningFood, logic)
    logic:startCraftAction(action)
    return NPCFW_hasSelfCareAction(character)
end

function NPCFW_hasSelfCareAction(character)
    local queue = getQueue(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwSelfCare then
            return true
        end
    end
    return false
end

function NPCFW_getSelfCareActionKind(character)
    local queue = getQueue(character)
    if not queue or not queue.queue then return nil end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwSelfCare then
            return action.npcfwSelfCareKind
        end
    end
    return nil
end

function NPCFW_cancelSelfCareAction(character)
    if not NPCFW_hasSelfCareAction(character) then
        cleanupTemporaryCanOpener(character)
        return false
    end
    if ISTimedActionQueue and ISTimedActionQueue.clear then
        if directedResults[character] == "running" then directedResults[character] = "partial" end
        ISTimedActionQueue.clear(character)
        cleanupTemporaryCanOpener(character)
        return true
    end
    return false
end

function NPCFW_cancelCombatBandage(character)
    local queue = getQueue(character)
    if not queue or not queue.queue then return false end
    local current = queue.queue[1]
    local cancelled = false
    for index = #queue.queue, 1, -1 do
        local action = queue.queue[index]
        if action.npcfwSelfCareKind == "combatBandage" and action ~= current then
            if action.forceCancel then action:forceCancel() end
            table.remove(queue.queue, index)
            cancelled = true
        end
    end
    if current and current.npcfwSelfCareKind == "combatBandage" then
        if current.forceStop and current.action then current:forceStop()
        elseif current.stop then current:stop() end
        cancelled = true
    end
    return cancelled
end

function NPCFW_markDirectedSelfCare(character)
    if not character or not NPCFW_hasSelfCareAction(character) then return false end
    directedResults[character] = "running"
    return ISTimedActionQueue.add(NPCFW_DirectedSelfCareSignal:new(character)) ~= nil
end

function NPCFW_getDirectedSelfCareStatus(character)
    return directedResults[character]
end

function NPCFW_queueSelfCareAction(character, kind, item, bodyPart, percentage)
    if not character or not kind or not ISTimedActionQueue then return false end
    if NPCFW_hasSelfCareAction(character) then
        return kind ~= "combatBandage" or NPCFW_getSelfCareActionKind(character) == kind
    end
    if queueLength(character) > 0 then return false end

    percentage = tonumber(percentage) or 1.0
    if percentage <= 0 then return false end
    if percentage > 1 then percentage = 1 end

    local action = nil
    if kind == "bandage" or kind == "combatBandage" then
        if not item or not bodyPart or not ISApplyBandage then return false end
        action = ISApplyBandage:new(character, character, item, bodyPart, true)
        action = forceVisibleSelfCareTiming(markSelfCare(action, kind), kind)
        if not action or action.ignoreAction then return false end
    elseif kind == "drinkFluid" then
        if not item or not ISDrinkFluidAction or not item:getFluidContainer() then return false end
        action = ISDrinkFluidAction:new(character, item, percentage)
    elseif kind == "eat" then
        if not item or not ISEatFoodAction then return false end
        if item:getOpeningRecipe() then
            local transferred = queueSelfCareTransfer(character, item, kind)
            if not transferred then return false end
            if queueOpeningFood(character, item) then return true end
            NPCFW_cancelSelfCareAction(character)
            return false
        end
        action = ISEatFoodAction:new(character, item, percentage)
    elseif kind == "medicine" then
        if not item or not ISTakePillAction then return false end
        action = ISTakePillAction:new(character, item)
    else
        return false
    end

    action = forceVisibleSelfCareTiming(markSelfCare(action, kind), kind)
    if not action or action.ignoreAction then return false end
    local transferred, originalContainer = queueSelfCareTransfer(character, item, kind)
    if not transferred then return false end
    if ISTimedActionQueue.add(action) == nil then
        NPCFW_cancelSelfCareAction(character)
        return false
    end
    if originalContainer then
        queueSelfCareReturn(character, item, originalContainer, kind)
    end
    return NPCFW_hasSelfCareAction(character)
end

-- Safehouse medicine uses the same actions as the health panel. Java only
-- decides who treats whom and fetches supplies; vanilla still owns the wound
-- mutation, animations, pain, item use, infection chance, and First Aid XP.
local function queueMedicalSupplyTransfer(doctor, patient, item, kind)
    local source = item and item:getContainer() or nil
    if source and patient ~= doctor and isContainerOnCharacter(patient, source) then
        local transfer = markSelfCare(ISInventoryTransferAction:new(
            doctor, item, source, doctor:getInventory()), kind)
        if not transfer or transfer.ignoreAction or ISTimedActionQueue.add(transfer) == nil then
            return false
        end
        return true, source, true
    end
    local transferred, original = queueSelfCareTransfer(doctor, item, kind)
    return transferred, original, false
end

local function queueMedicalSupplyReturn(doctor, item, destination, kind, patientOwned)
    if not destination then return false end
    if not patientOwned then return queueSelfCareReturn(doctor, item, destination, kind) end
    local transfer = markSelfCare(ISInventoryTransferAction:new(
        doctor, item, doctor:getInventory(), destination), kind)
    return transfer and not transfer.ignoreAction
        and ISTimedActionQueue.add(transfer) ~= nil
end

function NPCFW_queueMedicalCareAction(doctor, patient, kind, primary, secondary, bodyPart)
    if not doctor or not patient or not kind or not bodyPart
            or not ISTimedActionQueue then return false end
    if NPCFW_hasSelfCareAction(doctor) then return true end
    if queueLength(doctor) > 0 then return false end

    local originalPrimary, originalSecondary = nil, nil
    local patientPrimary, patientSecondary = false, false
    if primary then
        local transferred
        transferred, originalPrimary, patientPrimary = queueMedicalSupplyTransfer(
            doctor, patient, primary, "medical:" .. kind)
        if not transferred then return false end
    end
    if secondary and secondary ~= primary then
        local transferred
        transferred, originalSecondary, patientSecondary = queueMedicalSupplyTransfer(
            doctor, patient, secondary, "medical:" .. kind)
        if not transferred then
            NPCFW_cancelSelfCareAction(doctor)
            return false
        end
    end

    local action = nil
    if kind == "REMOVE_BANDAGE" then
        action = ISApplyBandage:new(doctor, patient, nil, bodyPart, false)
    elseif kind == "REMOVE_BULLET" then
        action = ISRemoveBullet:new(doctor, patient, bodyPart)
    elseif kind == "REMOVE_GLASS" then
        action = ISRemoveGlass:new(doctor, patient, bodyPart, primary == nil)
    elseif kind == "CLEAN_BURN" then
        action = ISCleanBurn:new(doctor, patient, primary, bodyPart)
    elseif kind == "DISINFECT" then
        action = ISDisinfect:new(doctor, patient, primary, bodyPart)
    elseif kind == "STITCH" then
        action = ISStitch:new(doctor, patient, primary, bodyPart, true)
    elseif kind == "REMOVE_STITCH" then
        action = ISStitch:new(doctor, patient, nil, bodyPart, false)
    elseif kind == "SPLINT" then
        action = ISSplint:new(doctor, patient,
            secondary and primary or nil,
            secondary or primary, bodyPart, true)
    elseif kind == "REMOVE_SPLINT" then
        action = ISSplint:new(doctor, patient, nil, nil, bodyPart, false)
    elseif kind == "BANDAGE" then
        action = ISApplyBandage:new(doctor, patient, primary, bodyPart, true)
    end

    action = markSelfCare(action, "medical:" .. kind)
    if not action or action.ignoreAction or ISTimedActionQueue.add(action) == nil then
        NPCFW_cancelSelfCareAction(doctor)
        return false
    end
    if originalPrimary then
        queueMedicalSupplyReturn(doctor, primary, originalPrimary,
            "medical:" .. kind, patientPrimary)
    end
    if originalSecondary then
        queueMedicalSupplyReturn(doctor, secondary, originalSecondary,
            "medical:" .. kind, patientSecondary)
    end
    return NPCFW_hasSelfCareAction(doctor)
end

-- Walk-to-source ownership stays in Java; once adjacent, use the exact vanilla
-- tap action for both direct drinking and filling an empty carried container.
function NPCFW_queueWaterSourceSelfCare(character, waterObject, item)
    if not character or not waterObject or not ISTimedActionQueue
            or not ISTakeWaterAction then return false end
    if NPCFW_hasSelfCareAction(character) then return true end
    if queueLength(character) > 0 then return false end

    local ok, hasFluid = pcall(function() return waterObject:hasFluid() end)
    if not ok or not hasFluid then return false end
    local taintedOk, tainted = pcall(function()
        return waterObject:isTaintedWater()
    end)
    if not taintedOk or tainted then return false end

    local kind = item and "fillWater" or "drinkSource"
    local originalContainer = nil
    if item then
        local transferred
        transferred, originalContainer = queueSelfCareTransfer(
            character, item, kind)
        if not transferred then return false end
    end

    local action = ISTakeWaterAction:new(character, item, waterObject, false)
    action = markSelfCare(action, kind)
    if not action or action.ignoreAction or not action.waterUnit
            or action.waterUnit <= 0 then
        NPCFW_cancelSelfCareAction(character)
        return false
    end
    if ISTimedActionQueue.add(action) == nil then
        NPCFW_cancelSelfCareAction(character)
        return false
    end
    if item and originalContainer then
        queueSelfCareReturn(character, item, originalContainer, kind)
    end
    return NPCFW_hasSelfCareAction(character)
end
