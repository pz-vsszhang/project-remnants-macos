require "TimedActions/ISTimedActionQueue"
require "TimedActions/ISGrabCorpseAction"
require "TimedActions/ISDropCorpseAction"
require "TimedActions/ISUnequipAction"

local states = setmetatable({}, { __mode = "k" })

local function queueFor(character)
    return character and ISTimedActionQueue
        and ISTimedActionQueue.getTimedActionQueue(character) or nil
end

local function hasCorpseAction(character)
    local queue = queueFor(character)
    if not queue or not queue.queue then return false end
    for _, action in ipairs(queue.queue) do
        if action and action.npcfwCorpseHaul then return true end
    end
    return false
end

local function tagCorpseAction(action)
    if not action then return end
    action.npcfwCorpseHaul = true
    local vanillaStop = action.stop
    action.stop = function(self)
        local state = states[self.character]
        if state and state.status == "running" then state.status = "failed" end
        if vanillaStop then return vanillaStop(self) end
    end
end

local function queueActions(character, actions, kind)
    if not character or not actions or #actions == 0 or hasCorpseAction(character) then return false end
    states[character] = { kind = kind, status = "running" }
    for _, action in ipairs(actions) do
        tagCorpseAction(action)
        if ISTimedActionQueue.add(action) == nil then
            states[character].status = "failed"
            ISTimedActionQueue.clear(character)
            return false
        end
    end
    return true
end

function NPCFW_queueCorpseGrab(character, corpse)
    if not character or not corpse or character:isDraggingCorpse() then return false end
    ISTimedActionQueue.clear(character)
    if character:isSitOnGround() then
        character:setVariable("forceGetUp", true)
    end
    local actions = {}
    local primary = character:getPrimaryHandItem()
    local secondary = character:getSecondaryHandItem()
    if primary then
        local action = ISUnequipAction:new(character, primary, 1)
        action:complete()
    end
    if secondary and secondary ~= primary then
        local action = ISUnequipAction:new(character, secondary, 1)
        action:complete()
    end
    table.insert(actions, ISGrabCorpseAction:new(character, corpse))
    return queueActions(character, actions, "grab")
end

function NPCFW_queueCorpseDrop(character)
    if not character or not character:isDraggingCorpse() then return false end
    ISTimedActionQueue.clear(character)
    return queueActions(character, {
        ISDropCorpseAction:new(character, character:getSquare())
    }, "drop")
end

function NPCFW_corpseActionStatus(character)
    local state = states[character]
    if not state then return "none" end
    if state.status ~= "running" then return state.status end
    if state.kind == "grab" and character:isDraggingCorpse()
            and not hasCorpseAction(character) then
        state.status = "complete"
    elseif state.kind == "drop" and not character:isDraggingCorpse()
            and not hasCorpseAction(character) then
        state.status = "complete"
    elseif state.kind == "grab" and not hasCorpseAction(character) then
        state.status = "failed"
    end
    return state.status
end

function NPCFW_cancelCorpseActions(character, dropCorpse)
    local state = states[character]
    if state and state.status == "running" then state.status = "cancelled" end
    local queue = queueFor(character)
    if queue and queue.queue then
        for index = #queue.queue, 1, -1 do
            local action = queue.queue[index]
            if action and action.npcfwCorpseHaul then
                pcall(function() action:forceCancel() end)
                if index > 1 then table.remove(queue.queue, index) end
            end
        end
    end
    if dropCorpse and character and character:isDraggingCorpse() then
        pcall(function() character:setDoGrappleLetGo() end)
    end
    return true
end
