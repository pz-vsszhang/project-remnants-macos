require "NPCFW_GibberishData"

NPCFW_Gibberish = NPCFW_Gibberish or {}
local Gibberish = NPCFW_Gibberish

local EVENTS = {
    ["cook.failed"] = { "Cook", "Food burned or cooking failed" },
    ["cook.missing_ingredients"] = { "Cook", "Missing ingredients" },
    ["cook.started"] = { "Cook", "Meal begins cooking" },
    ["cook.ready"] = { "Cook", "Meal is ready" },
    ["cook.missing_water"] = { "Cook", "Missing cooking water" },
    ["cook.missing_cookware"] = { "Cook", "Missing cookware" },
    ["cook.no_heat"] = { "Cook", "Stove or heat source unavailable" },
    ["cook.returning_output"] = { "Cook", "Returning prepared food to storage" },
    ["combat.ammo_empty"] = { "Danger", "Ammunition empty" },
    ["combat.ammo_low"] = { "Danger", "Ammunition running low" },
    ["combat.horde"] = { "Danger", "Horde or overwhelming threat spotted" },
    ["combat.close_zombie"] = { "Danger", "Single zombie spotted" },
    ["farm.planting"] = { "Farmer", "Planting seeds" },
    ["safehouse.food_low"] = { "Safehouse", "Food supplies are running low" },
    ["safehouse.source_unreachable"] = { "Safehouse", "Item source is unreachable" },
    ["safehouse.no_beds"] = { "Safehouse", "Safehouse has no usable beds" },
    ["safehouse.inspection_started"] = { "Safehouse", "Safehouse security inspection begins" },
    ["safehouse.inspection_finished"] = { "Safehouse", "Safehouse security inspection finishes" },
    ["sleep.floor_fallback"] = { "Sleep", "Falling back to floor sleep" },
    ["sleep.started"] = { "Sleep", "Sleep need begins" },
    ["sleep.rested"] = { "Sleep", "Waking rested" },
    ["loot.order"] = { "Looting", "Loot order accepted" },
    ["loot.order.food"] = { "Looting", "Food and water search accepted" },
    ["loot.order.medical"] = { "Looting", "Medical search accepted" },
    ["loot.order.combat"] = { "Looting", "Weapon search accepted" },
    ["loot.order.crafting"] = { "Looting", "Tool and material search accepted" },
    ["loot.order.clothing"] = { "Looting", "Clothing search accepted" },
    ["loot.order.books"] = { "Looting", "Book search accepted" },
    ["loot.found"] = { "Looting", "Useful loot found" },
    ["loot.blocked"] = { "Looting", "Loot room inaccessible" },
    ["loot.full"] = { "Looting", "Inventory full" },
    ["loot.interrupted"] = { "Looting", "Looting interrupted by threat" },
    ["loot.empty"] = { "Looting", "No useful loot found" },
    ["loot.finished"] = { "Looting", "Building looting finished" },
    ["loot.room.searching"] = { "Looting", "Moving to a new room" },
    ["loot.room.empty"] = { "Looting", "Leaving an empty room" },
    ["loot.callout"] = { "Looting", "Calling out a good find" },
    ["cqb.sector_clear"] = { "CQB", "Assigned side clear" },
    ["cqb.mode.disengaged"] = { "CQB", "CQB mode disengaged" },
    ["cqb.mode.engaged"] = { "CQB", "CQB mode engaged" },
    ["cqb.emergency"] = { "CQB", "Emergency breach" },
    ["cqb.contact_lost"] = { "CQB", "Lost visual contact" },
    ["cqb.multiple"] = { "CQB", "Multiple threats detected" },
    ["cqb.claim"] = { "CQB", "NPC claims a target" },
    ["cqb.assignment.rear"] = { "CQB", "Rear cover assigned" },
    ["cqb.reload"] = { "CQB", "Reloading under pressure" },
    ["cqb.assignment.side"] = { "CQB", "Side cover assigned" },
    ["cqb.single"] = { "CQB", "Single threat detected" },
    ["cqb.portal"] = { "CQB", "Threat at doorway or window" },
    ["cqb.closing"] = { "CQB", "Threat closing fast" },
    ["cqb.ahead"] = { "CQB", "Threat directly ahead" },
    ["cqb.behind"] = { "CQB", "Threat directly behind" },
    ["cqb.weapon_failure"] = { "CQB", "Weapon fails under pressure" },
}

local DISABLED_EVENTS = {
    ["Danger|Gunshot heard nearby"] = true,
}

-- Stable activity IDs already describe every long-running safehouse state.
-- Translate only meaningful state edges; routine movement and transfers stay quiet.
local TASK_EVENTS = {
    COOK_NO_INGREDIENTS = "cook.missing_ingredients",
    COOK_NO_STATION = "cook.no_heat",
    COOK_DIRECT_INTERRUPTED = "Jobs|Work interrupted by danger or needs",
    COOK_RECIPE_INTERRUPTED = "Jobs|Work interrupted by danger or needs",
    COOK_RETURN_BLOCKED = "Safehouse|Cannot return an item to assigned storage",
    COOK_RETURN_MEAL_BLOCKED = "Safehouse|Cannot return an item to assigned storage",

    FARM_NEEDS_WATER_SOURCE = "Farm care|Water source is unavailable",
    FARM_NEEDS_WATER_CONTAINER = "Needs|No water container carried",
    FARM_WATERING_CROP = "Farmer|Crops need water",
    FARM_NO_CROPS_NEED_WATER = "Farmer|Farm plots are healthy",
    FARM_NEEDS_SEEDS = "Farmer|Seeds are missing",
    FARM_SELECTED_CROP_SEEDS_UNAVAILABLE = "Farmer|Seeds are missing",
    FARM_NEEDS_MILDEW_TREATMENT = "Farmer|Treatment supplies are missing",
    FARM_NEEDS_APHID_TREATMENT = "Farmer|Treatment supplies are missing",
    FARM_NEEDS_FLIES_TREATMENT = "Farmer|Treatment supplies are missing",
    FARM_NEEDS_SLUG_TREATMENT = "Farmer|Treatment supplies are missing",
    FARM_NEEDS_CARE_SUPPLIES = "Jobs|Required materials missing",
    FARM_TREATING_MILDEW = "Farmer|Crops are diseased",
    FARM_TREATING_APHIDS = "Farmer|Crops are diseased",
    FARM_TREATING_FLIES = "Farmer|Crops are diseased",
    FARM_TREATING_SLUGS = "Farmer|Crops are diseased",
    FARM_MOVING_TO_TREAT_CROP = "Farmer|Crops are diseased",
    FARM_CURE_INGREDIENTS_MISSING = "Farm production|Raw materials are missing",
    FARM_CURE_RECIPE_UNAVAILABLE = "Farm production|Production station is unavailable",
    FARM_OUTPUT_STORAGE_UNAVAILABLE = "Farm production|Output storage is full",
    FARM_OUTPUT_STORAGE_BLOCKED = "Farm production|Output storage is full",
    FARM_HARVESTING_CROP = "Farmer|Crops are ready to harvest",
    FARM_HARVEST_COMPLETE = "Farmer|Harvest finished",
    FARM_WATERING_COMPLETE = "Farm care|Crop-care round completed",
    FARM_TREATMENT_COMPLETE = "Farm care|Crop-care round completed",
    FARM_WEED_CLEARING_COMPLETE = "Farm care|Crop-care round completed",
    FARM_FERTILIZING_COMPLETE = "Farm care|Crop-care round completed",
    FARM_PLOT_RENEWAL_COMPLETE = "Farm production|Production batch completed",
    FARM_DIGGING_COMPLETE = "Farm production|Production batch completed",
    FARM_SOWING_COMPLETE = "Farm production|Production batch completed",
    FARM_NEEDS_DIG_TOOL = "Jobs|Required tool missing",
    FARM_NEEDS_RECLAIM_TOOL = "Jobs|Required tool missing",
    FARM_NEEDS_WEED_TOOL = "Jobs|Required tool missing",

    NEEDS_AXE_IN_TOOL_STORAGE = "Lumberjack|Required cutting tool is missing",
    NEEDS_USABLE_AXE = "Lumberjack|Required cutting tool is missing",
    NEEDS_SAW_IN_TOOL_STORAGE = "Lumberjack|Required cutting tool is missing",
    NEEDS_USABLE_SAW = "Lumberjack|Required cutting tool is missing",
    NO_REACHABLE_TREE = "Lumberjack|Tree target is invalid or unreachable",
    NO_TREE_IN_LUMBER_AREA = "Lumberjack|Cutting area is cleared",
    CHOPPING_TREE = "Lumberjack|Starting tree cutting",
    MOVING_TO_LOGS = "Lumberjack|Logs are ready to haul",
    WOOD_STORAGE_FULL = "Lumberjack|Log storage is full",
    LUMBER_DROPSITE_FULL = "Lumberjack|Log storage is full",
    LUMBERJACK_SESSION_COMPLETE = "Jobs|Job completed",
    LUMBERJACK_PAUSED_THREAT =
        "Safehouse|Safehouse task cannot be completed safely",
    FARM_PRODUCTION_PAUSED_THREAT =
        "Safehouse|Safehouse task cannot be completed safely",
    FARM_WATERING_PAUSED_THREAT =
        "Safehouse|Safehouse task cannot be completed safely",
    FARM_CARE_PAUSED_THREAT =
        "Safehouse|Safehouse task cannot be completed safely",

    GUARD_POST_UNREACHABLE = "Guard|Cannot reach guard post",
    GUARD_PATROL_UNREACHABLE = "Guard|Cannot reach guard post",
    GUARDING_POST = "Guard|Starting watch",
    GUARD_PATROL_SCANNING = "Guard|Starting watch",
    GUARD_FIREARM_NOT_SELECTED = "Guard|Guard weapon or ammunition unavailable",
    GUARD_SELECTED_FIREARM_UNAVAILABLE = "Guard|Guard weapon or ammunition unavailable",
    GUARD_MAGAZINES_UNAVAILABLE = "Guard|Guard weapon or ammunition unavailable",
    GUARD_AMMO_UNAVAILABLE = "Guard|Guard weapon or ammunition unavailable",
    GUARD_NEEDS_WEAPONS_STORAGE = "Guard|Guard weapon or ammunition unavailable",
    GUARD_NEEDS_AMMO_STORAGE = "Guard|Guard weapon or ammunition unavailable",
    GUARD_FIREARM_STORAGE_BLOCKED = "Guard|Guard weapon or ammunition unavailable",
    GUARD_MAGAZINE_STORAGE_BLOCKED = "Guard|Guard weapon or ammunition unavailable",
    GUARD_AMMO_STORAGE_BLOCKED = "Guard|Guard weapon or ammunition unavailable",
    GUARD_ARMING_PAUSED_THREAT = "Guard|Guard shift interrupted",
    GUARD_MAGAZINES_PAUSED_THREAT = "Guard|Guard shift interrupted",
    GUARD_AMMO_PAUSED_THREAT = "Guard|Guard shift interrupted",
    GUARD_PATROL_PAUSED_THREAT = "Guard|Guard shift interrupted",
    GUARD_POST_PAUSED_THREAT = "Guard|Guard shift interrupted",

    LEISURE_READING = "Leisure|Starting a book-reading session",
    LEISURE_WATCHING_TV = "Leisure|Starting television watching",
    LEISURE_WATCHING_VHS = "Leisure|Starting television watching",
    LEISURE_LISTENING_RADIO = "Leisure|Starting radio listening",
    LEISURE_LISTENING_MUSIC = "Leisure|Starting music listening",
    LEISURE_SMOKING = "Leisure|Starting a smoking break",
    LEISURE_WRITING_JOURNAL = "Leisure|Starting journal writing",
    LEISURE_PLANNING_MAP = "Leisure|Starting map planning",
    LEISURE_OBSERVING_WINDOW = "Leisure|Looking out a window",
    LEISURE_RESTING = "Sleep|Resting instead of sleeping",
    LEISURE_PAUSED_THREAT = "Leisure|Leisure session interrupted by needs or danger",
    LEISURE_PAUSED_INTERRUPTED = "Leisure|Leisure session interrupted by needs or danger",
    LEISURE_PAUSED_WORK = "Leisure|Leisure session interrupted by needs or danger",
}

local npcCooldowns = setmetatable({}, { __mode = "k" })
local partyCooldowns = setmetatable({}, { __mode = "k" })
local targetCooldowns = setmetatable({}, { __mode = "k" })
local activityStates = setmetatable({}, { __mode = "k" })
local safehouseState = { edges = {}, nextScan = 0 }
local nextSoundDialogue = 0

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return os.time() * 1000
end

local function randomIndex(count)
    if count <= 1 then return 1 end
    if ZombRand then return ZombRand(count) + 1 end
    return math.random(count)
end

local function chance(percent)
    if ZombRand then return ZombRand(100) < percent end
    return math.random(100) <= percent
end

local function nearbyPlayer(npc)
    if not npc then return false end
    local player = getSpecificPlayer and getSpecificPlayer(0) or (getPlayer and getPlayer())
    if not player then return false end
    local ok, close = pcall(function()
        if npc:isDead() then return false end
        if math.floor(npc:getZ()) ~= math.floor(player:getZ()) then return false end
        local dx, dy = npc:getX() - player:getX(), npc:getY() - player:getY()
        return dx * dx + dy * dy <= 400
    end)
    return ok and close == true
end

local function atan2(y, x)
    if math.atan2 then return math.atan2(y, x) end
    if x > 0 then return math.atan(y / x) end
    if x < 0 then return math.atan(y / x) + (y >= 0 and math.pi or -math.pi) end
    if y > 0 then return math.pi / 2 end
    if y < 0 then return -math.pi / 2 end
    return 0
end

local function directionText(value)
    if value == "rear" or value == "back" then return getText("IGUI_NPCFW_Gibberish_Back") end
    if value == "front" then return getText("IGUI_NPCFW_Gibberish_Front") end
    if value == "right" then return getText("IGUI_NPCFW_Gibberish_Right") end
    if value == "left" then return getText("IGUI_NPCFW_Gibberish_Left") end
    if value == "side" or not value then return getText("IGUI_NPCFW_Gibberish_Side") end
    return tostring(value)
end

local function headingContext(context)
    local leader, target = context.leader, context.target
    if not leader or not target then
        local direction = context.direction
        return directionText(direction), context.clock or getText("IGUI_NPCFW_Gibberish_Clock", 12),
            direction ~= nil, context.clock ~= nil
    end
    local ok, direction, clock = pcall(function()
        local angle = math.rad(leader:getDirectionAngle())
        local dx, dy = target:getX() - leader:getX(), target:getY() - leader:getY()
        local forward = dx * math.cos(angle) + dy * math.sin(angle)
        local right = dx * -math.sin(angle) + dy * math.cos(angle)
        local relative = atan2(right, forward)
        local hour = math.floor((relative * 6 / math.pi) + 0.5) % 12
        if hour == 0 then hour = 12 end
        local side
        if math.abs(forward) >= math.abs(right) then
            side = forward >= 0 and "front" or "rear"
        else
            side = right >= 0 and "right" or "left"
        end
        return directionText(side), getText("IGUI_NPCFW_Gibberish_Clock", hour), true, true
    end)
    if not ok then
        local fallback = context.direction
        return directionText(fallback), context.clock or getText("IGUI_NPCFW_Gibberish_Clock", 12),
            fallback ~= nil, context.clock ~= nil
    end
    local override = context.direction
    return override and directionText(override) or direction, context.clock or clock, true, true
end

local function eligible(entry, eventKey, context)
    local variant = tonumber(entry.variant) or 0
    local detail, count = context.detail or "", tonumber(context.count) or 0
    if string.find(entry.line, "[CLOCK]", 1, true) and not context.hasClock then return false end
    if string.find(entry.line, "[DIRECTION]", 1, true) and not context.hasDirection then return false end
    if eventKey == "cook.started" then return variant ~= 1 end
    if eventKey == "combat.close_zombie" then
        if context.direction == "left" or context.direction == "right" then return variant == 1 end
        return context.direction == "back" and variant == 2
    end
    if eventKey == "cqb.claim" then return count >= 2 end
    if eventKey == "cqb.assignment.side" then
        if variant == 1 then return detail == "left" end
        if variant == 2 then return detail == "right" end
        if variant == 4 then return detail == "window" end
        return variant == 3
    end
    if eventKey == "cqb.emergency" then
        if variant == 2 then return detail == "onme" end
        if variant == 3 then return detail == "retreat" end
        if variant == 4 then return detail == "rear" end
        if variant == 5 then return detail == "unsafe" end
        return variant == 1
    end
    if eventKey == "cqb.multiple" then
        if variant == 2 then return detail == "additional" end
        if variant == 4 then return count >= 4 end
        if variant == 5 then return detail == "growing" end
        return (variant == 1 or variant == 3) and count >= 2 and count <= 3
    end
    if eventKey == "cqb.single" then
        if variant == 4 then return detail == "unknown" end
        if variant == 5 then return detail == "closing" end
        return detail ~= "unknown" and detail ~= "closing"
    end
    if eventKey == "cqb.portal" then
        if variant == 1 or variant == 4 then return detail == "door" end
        if variant == 2 then return detail == "window" end
        if variant == 3 or variant == 5 then return detail == "entering" end
    end
    if eventKey == "cqb.closing" then
        if variant == 2 or variant == 4 then return detail == "rapid" end
        return detail ~= "rapid"
    end
    if eventKey == "cqb.weapon_failure" then
        if variant == 1 or variant == 3 then return detail == "jam" end
        if variant == 2 then return detail == "jam" or detail == "break" end
        return variant == 4
    end
    return true
end

local function candidatesFor(eventKey, context)
    local mapping = EVENTS[eventKey]
    if not mapping then
        local category, situation = string.match(eventKey, "^([^|]+)|(.+)$")
        if category and situation then mapping = { category, situation } end
    end
    if not mapping then return nil end
    local category = NPCFW_GibberishData and NPCFW_GibberishData[mapping[1]]
    local entries = category and category[mapping[2]]
    if not entries then return nil end

    if eventKey == "cook.started" and chance(15) then
        for _, entry in ipairs(entries) do
            if entry.variant == 1 then return { entry } end
        end
    end

    local result = {}
    for _, entry in ipairs(entries) do
        if eligible(entry, eventKey, context) then result[#result + 1] = entry end
    end
    return result
end

local function rememberPerception(npc, eventKey, context)
    if not npc or not npcfwRememberPerception then return end
    local settings = SandboxVars and SandboxVars.ProjectRemnants
    if not settings or settings.EnableLLMConversations ~= true then return end
    context = context or {}
    local mapping = EVENTS[eventKey]
    local detail = context.memoryDetail or ""
    if detail == "" and mapping then detail = mapping[2] or mapping[1] or "" end
    if detail == "" then detail = context.detail or "" end
    if detail == "" then
        local _, situation = string.match(eventKey or "", "^([^|]+)|(.+)$")
        detail = situation or tostring(eventKey or "event")
    end
    local subject = context.target or context.leader
    local x, y, z = context.x, context.y, context.z
    if subject then
        local okX, subjectX = pcall(function() return subject:getX() end)
        local okY, subjectY = pcall(function() return subject:getY() end)
        local okZ, subjectZ = pcall(function() return subject:getZ() end)
        if okX then x = x or subjectX end
        if okY then y = y or subjectY end
        if okZ then z = z or subjectZ end
    end
    if x == nil then local ok, result = pcall(function() return npc:getX() end); x = ok and result or 0 end
    if y == nil then local ok, result = pcall(function() return npc:getY() end); y = ok and result or 0 end
    if z == nil then local ok, result = pcall(function() return npc:getZ() end); z = ok and result or 0 end
    pcall(npcfwRememberPerception, npc, tostring(eventKey or "event"), subject,
        tonumber(context.count) or 0, tostring(detail), x, y, z)
end

function Gibberish.emit(npc, eventKey, context)
    context = context or {}
    context.npc = npc
    if not context.memoryRecorded then rememberPerception(npc, eventKey, context) end
    if DISABLED_EVENTS[eventKey] then return false end
    if not nearbyPlayer(npc) then return false end
    if eventKey == "cqb.claim" and not chance(8) then return false end

    local now = nowMs()
    if not context.force and now < (npcCooldowns[npc] or 0) then return false end
    local leader = context.leader
    if leader and now < (partyCooldowns[leader] or 0) then return false end
    local target = context.target
    if target then
        local byEvent = targetCooldowns[target]
        if not context.force and byEvent
                and now < (byEvent[eventKey] or 0) then return false end
    end

    local direction, clock, hasDirection, hasClock = headingContext(context)
    context.direction, context.clock = direction, clock
    context.hasDirection, context.hasClock = hasDirection, hasClock
    local candidates = candidatesFor(eventKey, context)
    if not candidates or #candidates == 0 then return false end
    local line = candidates[randomIndex(#candidates)].line
    line = string.gsub(line, "%[DIRECTION%]", direction)
    line = string.gsub(line, "%[CLOCK%]", clock)

    local ok = pcall(function() npc:Say(line) end)
    if not ok then return false end
    npcCooldowns[npc] = now + 10000
    if leader then partyCooldowns[leader] = now + 3000 end
    if target then
        local byEvent = targetCooldowns[target] or {}
        byEvent[eventKey] = now + 8000
        targetCooldowns[target] = byEvent
    end
    return true
end

function Gibberish.emitParty(leader, members, eventKey, context)
    if not members then return false end
    local eligibleMembers = {}
    for _, member in ipairs(members) do
        if member and member ~= leader and nearbyPlayer(member) then
            eligibleMembers[#eligibleMembers + 1] = member
        end
    end
    if #eligibleMembers == 0 then return false end
    context = context or {}
    context.leader = context.leader or leader
    return Gibberish.emit(eligibleMembers[randomIndex(#eligibleMembers)], eventKey, context)
end

function Gibberish.emitResident(eventKey, context)
    if not npcfwGetBaseResidentIds or not npcfwGetNPC then return false end
    local ok, ids = pcall(npcfwGetBaseResidentIds)
    if not ok or not ids then return false end
    local residents = {}
    for _, id in ipairs(ids) do
        local npc = npcfwGetNPC(tostring(id))
        if nearbyPlayer(npc) then residents[#residents + 1] = npc end
    end
    if #residents == 0 then return false end
    return Gibberish.emit(residents[randomIndex(#residents)], eventKey, context or {})
end

function Gibberish.emitSituation(npc, category, situation, context)
    if not category or not situation then return false end
    return Gibberish.emit(npc, tostring(category) .. "|" .. tostring(situation), context)
end

local TASK_CHANCES = {
    CHOPPING_TREE = 20,
    MOVING_TO_LOGS = 35,
    FARM_HARVESTING_CROP = 25,
    GUARDING_POST = 35,
    GUARD_PATROL_SCANNING = 35,
    LEISURE_READING = 35,
    LEISURE_WATCHING_TV = 35,
    LEISURE_WATCHING_VHS = 35,
    LEISURE_LISTENING_RADIO = 35,
    LEISURE_LISTENING_MUSIC = 35,
    LEISURE_SMOKING = 35,
    LEISURE_WRITING_JOURNAL = 35,
    LEISURE_PLANNING_MAP = 35,
    LEISURE_OBSERVING_WINDOW = 35,
}

local function baseTask(task)
    task = tostring(task or "IDLE")
    task = string.gsub(task, " %d+%%$", "")
    task = string.gsub(task, " %d+/%d+$", "")
    task = string.gsub(task, " %d+$", "")
    return task
end

local function isLeisureSession(task)
    return string.find(task, "^LEISURE_") ~= nil
        and task ~= "LEISURE_DECIDING"
        and task ~= "LEISURE_FETCHING"
        and task ~= "LEISURE_TAKING_ITEM"
        and task ~= "LEISURE_MOVING_TO_SEAT"
        and task ~= "LEISURE_GETTING_UP"
        and task ~= "LEISURE_CLEANING_TV"
        and task ~= "LEISURE_CLEANING_DEVICE"
        and task ~= "LEISURE_RETURN_PENDING"
        and task ~= "LEISURE_RETURNING_ITEM"
        and string.find(task, "^LEISURE_PAUSED_") == nil
        and task ~= "LEISURE_WAITING_TO_RESUME"
end

function Gibberish.taskChanged(npc, previousTask, currentTask)
    if not npc then return false end
    local previous, current = baseTask(previousTask), baseTask(currentTask)
    if previous == current then return false end
    local state = activityStates[npc]
    if not state then
        state = {}
        activityStates[npc] = state
    end

    if isLeisureSession(current) then
        state.leisure = current
        state.leisureInterrupted = false
    elseif string.find(current, "^LEISURE_PAUSED_") then
        state.leisureInterrupted = true
    elseif current == "IDLE" and state.leisure then
        local leisure = state.leisure
        local interrupted = state.leisureInterrupted
        state.leisure, state.leisureInterrupted = nil, nil
        if not interrupted and chance(35) then
            local eventKey = leisure == "LEISURE_READING"
                and "Leisure|Finishing a reading session"
                or "Leisure|Leisure session naturally ends"
            return Gibberish.emit(npc, eventKey, {})
        end
    elseif string.find(current, "^LEISURE_") == nil
            and string.find(current, "^SOCIAL_") == nil then
        state.leisure, state.leisureInterrupted = nil, nil
    end

    if string.find(current, "^LEISURE_PAUSED_")
            and state.leisure == "LEISURE_READING" then
        return Gibberish.emit(npc, "Leisure|Reading interrupted", {})
    end

    if string.find(previous, "_PAUSED") and current ~= "IDLE"
            and not string.find(current, "_PAUSED")
            and not string.find(current, "^LEISURE_") then
        return Gibberish.emit(npc, "Jobs|Returning to a paused job", {})
    end

    local eventKey = TASK_EVENTS[current]
    if not eventKey and string.find(current, "_PAUSED") then
        eventKey = "Jobs|Work interrupted by danger or needs"
    elseif not eventKey and (string.find(current, "TARGET_UNAVAILABLE", 1, true)
            or string.find(current, "TARGET_INVALID", 1, true)) then
        eventKey = "Jobs|Work target is invalid or gone"
    elseif not eventKey and string.find(current, "_COMPLETE$") then
        eventKey = "Jobs|Work batch completed"
    end
    if not eventKey then return false end
    local percent = TASK_CHANCES[current]
    if percent and not chance(percent) then return false end
    return Gibberish.emit(npc, eventKey, { detail = current })
end

local function value(fallback, callback)
    local ok, result = pcall(callback)
    if ok and result ~= nil then return result end
    return fallback
end

local function stateFor(npc)
    local state = activityStates[npc]
    if not state then
        state = { edges = {} }
        activityStates[npc] = state
    elseif not state.edges then
        state.edges = {}
    end
    return state
end

local function edge(npc, key, active, eventKey, context)
    local state = stateFor(npc)
    if not active then
        state.edges[key] = false
        return false
    end
    if state.edges[key] then return false end
    if Gibberish.emit(npc, eventKey, context or {}) then
        state.edges[key] = true
        return true
    end
    return false
end

local function stat(npc, statType)
    if not statType then return 0 end
    return value(0, function() return npc:getStats():get(statType) end)
end

local function wornState(npc)
    return value({ wet = false, dirty = false }, function()
        local worn, wet, dirt = npc:getWornItems(), false, 0
        if not worn then return { wet = false, dirty = false } end
        for index = 0, worn:size() - 1 do
            local item = worn:getItemByIndex(index)
            if item then
                wet = wet or (item:getWetness() or 0) >= 50
                local dirtiness = instanceof(item, "Clothing")
                    and (item:getDirtiness() or 0) or 0
                dirt = dirt + dirtiness + (item:getBloodLevel() or 0)
            end
        end
        return { wet = wet, dirty = dirt >= 150 }
    end)
end

local function woundState(npc)
    return value({ injured = false, serious = false }, function()
        local bodyDamage = npc:getBodyDamage()
        local parts = bodyDamage and bodyDamage:getBodyParts()
        if not parts then return { injured = false, serious = false } end
        local injured, serious = false, false
        for index = 0, parts:size() - 1 do
            local part = parts:get(index)
            if part and (part:HasInjury() or part:stitched()
                    or part:getSplintFactor() > 0) then
                injured = true
                serious = serious or part:bleeding() or part:deepWounded()
                    or part:bitten() or part:haveBullet() or part:isBurnt()
                    or part:getFractureTime() > 0
            end
        end
        return { injured = injured, serious = serious }
    end)
end

local function itemReadiness(npc)
    local item = value(nil, function() return npc:getPrimaryHandItem() end)
    if not item then return false, false, false end
    local damaged = value(false, function()
        return item:getConditionMax() > 1
            and item:getCondition() / item:getConditionMax() <= 0.25
    end)
    local ranged = value(false, function()
        return instanceof(item, "HandWeapon") and item:isRanged()
    end)
    local tool = not ranged and value(false, function()
        local category = string.lower(tostring(item:getDisplayCategory() or ""))
        return string.find(category, "tool", 1, true) ~= nil
    end)
    return damaged and ranged, damaged and tool, damaged
end

local function batteryState(npc)
    local flashlightLow, radioLow = false, false
    local inventory = value(nil, function() return npc:getInventory():getItems() end)
    if not inventory then return false, false end
    for index = 0, inventory:size() - 1 do
        local item = inventory:get(index)
        if item then
            local name = string.lower(value("", function()
                return tostring(item:getFullType() or item:getType() or "")
            end))
            if (string.find(name, "flashlight", 1, true)
                    or string.find(name, "torch", 1, true))
                    and instanceof(item, "DrainableComboItem") then
                flashlightLow = flashlightLow
                    or item:getCurrentUsesFloat() <= 0.10
            end
            if instanceof(item, "Radio") then
                local device = item:getDeviceData()
                radioLow = radioLow or device and device:getIsBatteryPowered()
                    and device:getPower() <= 0.10
            end
        end
    end
    return flashlightLow, radioLow
end

local function observeSafehouse()
    local now = nowMs()
    if now < safehouseState.nextScan then return end
    safehouseState.nextScan = now + 30000
    if not npcfwGetPartySafehouseSummary then return end
    local ok, summary = pcall(npcfwGetPartySafehouseSummary)
    if not ok or not summary or summary.hasSafehouse ~= true then return end

    local anyEmpty, anyFoodEmpty, anyFull, anyInvalid = false, false, false, false
    for _, storage in ipairs(summary.storages or {}) do
        anyInvalid = anyInvalid or storage.valid == false
        local empty = storage.valid == true
            and (tonumber(storage.itemCount) or 0) == 0
        anyEmpty = anyEmpty or empty
        anyFoodEmpty = anyFoodEmpty or empty
            and string.find(string.upper(tostring(storage.role or "")),
                "FOOD", 1, true) ~= nil
        local capacity = tonumber(storage.capacity) or 0
        anyFull = anyFull or storage.valid == true and capacity > 0
            and (tonumber(storage.usedCapacity) or 0) >= capacity * 0.95
    end

    local water, drinking, cooking, bathing = 0, false, false, false
    for _, source in ipairs(summary.waterSources or {}) do
        anyInvalid = anyInvalid or source.valid == false
        if source.valid == true then
            local amount = math.max(0, tonumber(source.waterAmount) or 0)
            water = water + amount
            drinking = drinking or source.allowDrinking == true
            cooking = cooking or source.allowCooking == true
            bathing = bathing or source.allowBathing == true
        end
    end

    local function baseEdge(key, active, eventKey)
        if not active then
            safehouseState.edges[key] = false
        elseif not safehouseState.edges[key]
                and Gibberish.emitResident(eventKey, {}) then
            safehouseState.edges[key] = true
        end
    end
    local hasWaterSources = (tonumber(summary.waterSourceCount) or 0) > 0
    baseEdge("storageEmpty", anyEmpty, "Safehouse|Assigned storage is empty")
    baseEdge("foodSourceEmpty", anyFoodEmpty,
        "Needs|Assigned food source is empty")
    baseEdge("storageFull", anyFull, "Safehouse|Assigned storage is full")
    baseEdge("sourceInvalid", anyInvalid, "Safehouse|Item source is unreachable")
    baseEdge("waterLow", not drinking or water <= 10,
        "Safehouse|Water supplies are running low")
    baseEdge("waterSourceEmpty", hasWaterSources and water <= 0,
        "Needs|Assigned water source is empty")
    baseEdge("noDrinkWater", hasWaterSources and not drinking,
        "Needs|Assigned water is not permitted for drinking")
    baseEdge("noCookWater", hasWaterSources and not cooking,
        "Needs|Assigned water is not permitted for cooking")
    baseEdge("noBathWater", hasWaterSources and not bathing,
        "Needs|Assigned water is not permitted for bathing")
    safehouseState.hasBathWater = bathing and water > 0

    local powered = value(true, function() return getWorld():isHydroPowerOn() end)
    if safehouseState.powered ~= nil and safehouseState.powered and not powered then
        Gibberish.emitResident("Safehouse|Power loss affects the safehouse", {})
    end
    safehouseState.powered = powered

    local waterOn = value(true, function()
        local shutDay = getSandboxOptions():getWaterShutModifier()
        if shutDay < 0 then return false end
        local day = getGameTime():getWorldAgeHours() / 24
            + (getSandboxOptions():getTimeSinceApo() - 1) * 30
        return day < shutDay
    end)
    if safehouseState.waterOn ~= nil and safehouseState.waterOn and not waterOn then
        Gibberish.emitResident("Safehouse|Water shutoff affects the safehouse", {})
    end
    safehouseState.waterOn = waterOn
end

function Gibberish.observe(npc, observedTask, inCombat, leader)
    if not nearbyPlayer(npc) then return false end
    observeSafehouse()
    local task = baseTask(observedTask or "IDLE")
    local hunger = stat(npc, CharacterStat and CharacterStat.HUNGER)
    local thirst = stat(npc, CharacterStat and CharacterStat.THIRST)
    local fatigue = stat(npc, CharacterStat and CharacterStat.FATIGUE)
    local panic = stat(npc, CharacterStat and CharacterStat.PANIC)
    local pain = stat(npc, CharacterStat and CharacterStat.PAIN)
    if edge(npc, "urgentSleep", fatigue >= 0.88,
            "Sleep|Sleep need becomes urgent") then return true end
    if edge(npc, "sleepNeed", fatigue >= 0.60 and fatigue < 0.88,
            "Sleep|Sleep need begins") then return true end
    if edge(npc, "urgentHunger", hunger >= 0.45,
            "Needs|Very hungry or urgent food need") then return true end
    if edge(npc, "urgentThirst", thirst >= 0.45,
            "Needs|Very thirsty or urgent water need") then return true end
    if edge(npc, "urgentFatigue", fatigue >= 0.80,
            "Needs|Fatigue becomes urgent") then return true end
    if edge(npc, "workFatigue", fatigue >= 0.55 and task ~= "IDLE",
            "Needs|Fatigue begins to affect work") then return true end
    if edge(npc, "panic", panic >= 0.55,
            "Health|Panic becomes severe") then return true end
    local wounds = woundState(npc)
    if edge(npc, "pain", pain >= 0.35 and wounds.injured,
            "Health|Pain becomes severe") then return true end
    local health = value(1, function() return npc:getHealth() end)
    if edge(npc, "seriousWound",
            wounds.serious or wounds.injured and health <= 0.50,
            "Health|Serious wound needs treatment") then return true end

    local inventory = value(nil, function() return npc:getInventory() end)
    local overloaded = inventory and value(false, function()
        return inventory:getCapacityWeight() > inventory:getEffectiveCapacity(npc)
    end)
    if edge(npc, "overloaded", overloaded,
            "Needs|Inventory is overloaded") then return true end

    local worn = wornState(npc)
    if edge(npc, "soaked", worn.wet,
            "Needs|Clothes are soaked or uncomfortably wet") then return true end
    if edge(npc, "dirty", worn.dirty,
            "Needs|Dirty enough to need washing") then return true end
    if edge(npc, "cannotBathe", worn.dirty
            and safehouseState.hasBathWater == false,
            "Needs|Cannot bathe because water is unavailable") then return true end

    local coreTemperature = value(37, function()
        return npc:getBodyDamage():getThermoregulator():getCoreTemperature()
    end)
    if edge(npc, "cold", coreTemperature <= 36.2,
            "Needs|Too cold") then return true end
    if edge(npc, "hot", coreTemperature >= 38.0,
            "Needs|Too hot") then return true end

    local weaponDamaged, toolDamaged, itemDamaged = itemReadiness(npc)
    if edge(npc, "weaponDamaged", weaponDamaged,
            "Gear|Weapon is damaged") then return true end
    if edge(npc, "toolDamaged", toolDamaged or itemDamaged and not weaponDamaged,
            "Gear|Work tool is damaged") then return true end
    local flashlightLow, radioLow = batteryState(npc)
    if edge(npc, "flashlightBattery", flashlightLow,
            "Gear|Flashlight battery depleted") then return true end
    if edge(npc, "radioBattery", radioLow,
            "Gear|Radio battery depleted") then return true end

    local ammoBlocker = value("", function()
        return npcfwGetAmmoBlocker and tostring(npcfwGetAmmoBlocker(npc) or "")
            or ""
    end)
    if edge(npc, "ammoEmpty", not inCombat and ammoBlocker == "empty",
            "Gear|Weapon has no ammunition") then return true end
    if edge(npc, "ammoIncompatible",
            not inCombat and ammoBlocker == "incompatible",
            "Gear|Ammunition is incompatible") then return true end

    local square = value(nil, function() return npc:getCurrentSquare() end)
    local outside = square and value(false, function() return square:isOutside() end)
    local climate = value(nil, function() return getClimateManager() end)
    local rain = climate and value(0, function()
        return climate:getPrecipitationIntensity()
    end) or 0
    local wind = climate and value(0, function() return climate:getWindPower() end) or 0
    local storm = outside and rain >= 0.35 and wind >= 0.55
    local state = stateFor(npc)
    local unsafeEnvironment = coreTemperature <= 36.2
        or coreTemperature >= 38.0 or storm
    if state.unsafeEnvironment and not unsafeEnvironment then
        state.unsafeEnvironment = false
        if Gibberish.emit(npc,
                "Health|Safe temperature or shelter found", {}) then return true end
    elseif unsafeEnvironment then
        state.unsafeEnvironment = true
    end
    if edge(npc, "rain", outside and rain >= 0.30,
            "Health|Rain begins or NPC is getting wet") then return true end
    if edge(npc, "storm", storm,
            "Health|Heavy storm begins") then return true end
    local outdoorWork = string.find(task, "^FARM_")
        or string.find(task, "^LUMBER") or string.find(task, "^GUARD_")
    if edge(npc, "unsafeWeather", storm and outdoorWork ~= nil,
            "Health|Weather makes outside work impractical") then return true end
    local dark = square and value(false, function()
        return square:getLightLevel(npc:getPlayerNum()) < 0.20
    end)
    if edge(npc, "dark", dark,
            "Health|Darkness makes work unsafe") then return true end

    if leader then
        local dx, dy = npc:getX() - leader:getX(), npc:getY() - leader:getY()
        local distanceSq = dx * dx + dy * dy
        local floorSplit = math.floor(npc:getZ()) ~= math.floor(leader:getZ())
        local seesLeader = value(true, function() return npc:CanSee(leader) end)
        if edge(npc, "floorSplit", floorSplit,
                "Party|Party is split across different floors",
                { leader = leader }) then return true end
        if edge(npc, "behind", not floorSplit and distanceSq >= 100,
                "Party|NPC is falling too far behind the party",
                { leader = leader }) then return true end
        if not seesLeader and distanceSq >= 36 then state.lostLeader = true end
        if edge(npc, "lostLeader", not seesLeader and distanceSq >= 36,
                "Party|NPC loses sight of the party leader",
                { leader = leader }) then return true end
        if state.lostLeader and seesLeader and distanceSq < 36 then
            state.lostLeader = false
            return Gibberish.emit(npc,
                "Party|NPC finds the party leader again", { leader = leader })
        end
    end
    return false
end

local function nearbyFactionMembers(x, y, z, radius)
    local result = {}
    if not npcfwGetPlayerFactionMemberIds or not npcfwGetNPC then return result end
    local ok, ids = pcall(npcfwGetPlayerFactionMemberIds)
    if not ok or not ids then return result end
    local limit = math.min(tonumber(radius) or 20, 25)
    for _, id in ipairs(ids) do
        local npc = npcfwGetNPC(tostring(id))
        if nearbyPlayer(npc) and math.floor(npc:getZ()) == math.floor(z) then
            local dx, dy = npc:getX() - x, npc:getY() - y
            if dx * dx + dy * dy <= limit * limit then result[#result + 1] = npc end
        end
    end
    return result
end

function Gibberish.onWorldSound(x, y, z, radius, volume, source)
    local now = nowMs()
    if now < nextSoundDialogue or (tonumber(volume) or 0) < 15 then return end
    local sourceName = string.lower(tostring(source or ""))
    local eventKey, guardsOnly, memoryOnly, cooldownMs
    if string.find(sourceName, "alarm", 1, true) then
        eventKey = "Danger|Alarm heard"
        cooldownMs = 30000
    elseif string.find(sourceName, "isofire", 1, true) then
        eventKey = "Danger|Fire spotted"
        cooldownMs = 30000
    elseif source == nil and tonumber(radius) == 10 and tonumber(volume) == 20 then
        if not chance(10) then return end
        eventKey = "Danger|Broken glass or dangerous noise warning"
        cooldownMs = 120000
    elseif source and (instanceof(source, "IsoDoor")
            or instanceof(source, "IsoThumpable")) then
        eventKey = "Guard|Suspicious noise heard"
        guardsOnly = true
        cooldownMs = 60000
    else
        eventKey = "Danger|Loud noise heard"
        memoryOnly = true
        cooldownMs = 60000
    end

    local members = nearbyFactionMembers(x, y, z, radius)
    if #members == 0 then return end
    if guardsOnly then
        local guards = {}
        for _, npc in ipairs(members) do
            local job = npcfwGetSafehouseJobOf and value("", function()
                return npcfwGetSafehouseJobOf(npc)
            end) or ""
            if tostring(job) == "GUARD" then guards[#guards + 1] = npc end
        end
        if #guards == 0 then return end
        members = guards
    end
    for _, npc in ipairs(members) do
        rememberPerception(npc, eventKey, {
            x = x, y = y, z = z,
        })
    end
    if memoryOnly then
        nextSoundDialogue = now + cooldownMs
        return
    end
    if Gibberish.emit(members[randomIndex(#members)], eventKey,
            { memoryRecorded = true }) then
        nextSoundDialogue = now + cooldownMs
    end
end

function NPCFW_Gibberish_emit(npc, eventKey, leader, target, count, detail)
    return Gibberish.emit(npc, eventKey, {
        leader = leader,
        target = target,
        count = count,
        detail = detail and tostring(detail) or "",
        direction = (eventKey == "cqb.assignment.side" or eventKey == "cqb.reload") and detail or nil,
    })
end

function NPCFW_Gibberish_taskChanged(npc, previousTask, currentTask)
    return Gibberish.taskChanged(npc, previousTask, currentTask)
end

function NPCFW_Gibberish_observe(npc, task, inCombat, leader)
    return Gibberish.observe(npc, task, inCombat, leader)
end

NPCFW_GibberishHooks = NPCFW_GibberishHooks or {}
if NPCFW_GibberishHooks.worldSound and Events and Events.OnWorldSound then
    Events.OnWorldSound.Remove(NPCFW_GibberishHooks.worldSound)
end
NPCFW_GibberishHooks.worldSound = Gibberish.onWorldSound
if Events and Events.OnWorldSound then
    Events.OnWorldSound.Add(NPCFW_GibberishHooks.worldSound)
end
