require "ISUI/NPCFW_PartyUI"
require "NPCFW_RangedActions"
require "NPCFW_Gibberish"

NPCFW_PartyCommands = NPCFW_PartyCommands or {}

local Commands = NPCFW_PartyCommands
local RESULT_LABELS = {
    queued = "queued",
    accepted = "started",
    already_full = getText("IGUI_NPCFW_PartyCommands_AlreadyFull"),
    no_magazines = getText("IGUI_NPCFW_PartyCommands_NoMagazines"),
    no_weapon = getText("IGUI_NPCFW_PartyCommands_NoWeapon"),
    not_ranged = getText("IGUI_NPCFW_PartyCommands_NotRanged"),
    no_ammo = getText("IGUI_NPCFW_PartyCommands_NoAmmo"),
    busy = "busy",
    jammed = "jammed",
    critical_work = getText("IGUI_NPCFW_PartyCommands_CriticalWork"),
    no_rest_spot = getText("IGUI_NPCFW_PartyCommands_NoRestSpot"),
    no_building = getText("IGUI_NPCFW_PartyCommands_NotInsideABuilding"),
    own_safehouse = getText("IGUI_NPCFW_PartyCommands_RefusedSafehouse"),
    no_loot = getText("IGUI_NPCFW_PartyCommands_NoMatchingLoot"),
    loot_weight_limit = getText("IGUI_NPCFW_Loot_WeightLimit"),
    inventory_full = getText("IGUI_NPCFW_PartyCommands_InventoryFull"),
    dead = "dead",
    invalid = "invalid",
    failed = "failed",
}

local RESULT_ORDER = {
    "queued", "accepted", "already_full", "no_magazines", "no_weapon",
    "not_ranged", "no_ammo", "busy", "jammed", "critical_work",
    "no_rest_spot", "no_building", "own_safehouse", "no_loot",
    "loot_weight_limit", "inventory_full", "dead", "invalid", "failed",
}

local LOOT_ICON = getTexture("media/ui/Search_Icon_On.png")
local LOOT_FILTERS = {
    { id = "food", label = getText("IGUI_NPCFW_PartyCommands_FoodAndWater"), icon = getTexture("Item_Bread") },
    { id = "medical", label = getText("IGUI_NPCFW_PartyCommands_Medical"), icon = getTexture("Item_Bandage") },
    { id = "combat", label = getText("IGUI_NPCFW_PartyCommands_WeaponsAndAmmo"),
        icon = getTexture("Item_AssaultRifle") },
    { id = "crafting", label = getText("IGUI_NPCFW_PartyCommands_ToolsMaterialsFarming"),
        icon = getTexture("Item_Hammer") },
    { id = "clothing", label = getText("IGUI_NPCFW_PartyCommands_ClothingAndBags"),
        icon = getTexture("Item_Trousers") },
    { id = "books", label = getText("IGUI_NPCFW_PartyCommands_BooksAndMedia"), icon = getTexture("Item_Book") },
}
local LOOT_ORDER_EVENTS = {
    food = "loot.order.food",
    medical = "loot.order.medical",
    combat = "loot.order.combat",
    crafting = "loot.order.crafting",
    clothing = "loot.order.clothing",
    books = "loot.order.books",
}

local function halo(text, good)
    local player = getSpecificPlayer(0)
    if player and player.setHaloNote then
        if good then
            player:setHaloNote(text, 220, 235, 255, 220)
        else
            player:setHaloNote(text, 255, 180, 120, 220)
        end
    end
end

local function isLiving(character)
    if not character then return false end
    local okDead, dead = pcall(function() return character:isDead() end)
    if okDead and dead then return false end
    local okAlive, alive = pcall(function() return character:isAlive() end)
    return not okAlive or alive == true
end

local function linked(character, leader)
    if not character or not leader or character == leader
            or not npcfwArePartyMembersLinked then return false end
    local ok, value = pcall(function()
        return npcfwArePartyMembersLinked(character, leader)
    end)
    return ok and value == true
end

function Commands.ResolveTargets()
    local issuer = getSpecificPlayer(0)
    local snapshot = {
        issuer = issuer,
        members = {},
    }
    if not issuer or not NPCFW_PartyUI
            or not NPCFW_PartyUI.GetPartyCharacters then return snapshot end

    local hasSelection = false
    for _, selected in pairs(NPCFW_PartyUI.selected or {}) do
        if selected then
            hasSelection = true
            break
        end
    end

    for _, member in ipairs(NPCFW_PartyUI.GetPartyCharacters()) do
        local character = member.character
        if character and character ~= issuer and isLiving(character)
                and linked(character, issuer)
                and (not hasSelection or NPCFW_PartyUI.IsSelected(member.slotId)) then
            table.insert(snapshot.members, {
                character = character,
                slotId = member.slotId,
            })
        end
    end
    return snapshot
end

function Commands.Revalidate(snapshot)
    local result = {}
    if not snapshot or not snapshot.issuer then return result end
    local issuerStillControlled = false
    if npcfwIsControlledCharacter then
        local ok, controlled = pcall(
            npcfwIsControlledCharacter, snapshot.issuer)
        issuerStillControlled = ok and controlled == true
    else
        issuerStillControlled = getSpecificPlayer(0) == snapshot.issuer
    end
    if not issuerStillControlled then return result end
    for _, member in ipairs(snapshot.members or {}) do
        local character = member.character
        if character ~= snapshot.issuer and isLiving(character)
                and linked(character, snapshot.issuer) then
            table.insert(result, character)
        end
    end
    return result
end

local function validIssuer(snapshot)
    if not snapshot or not snapshot.issuer or not isLiving(snapshot.issuer) then
        return nil
    end
    if npcfwIsControlledCharacter then
        local ok, controlled = pcall(
            npcfwIsControlledCharacter, snapshot.issuer)
        if not ok or controlled ~= true then return nil end
    elseif getSpecificPlayer(0) == snapshot.issuer then
        return snapshot.issuer
    else
        return nil
    end
    return snapshot.issuer
end

function Commands.GetFormation(snapshot)
    local issuer = validIssuer(snapshot)
    if issuer and npcfwGetPartyFormation then return npcfwGetPartyFormation(issuer) end
    return "SINGLE_FILE"
end

function Commands.SetFormation(snapshot, formation)
    local issuer = validIssuer(snapshot)
    if issuer and npcfwSetPartyFormation then npcfwSetPartyFormation(issuer, formation) end
end

local function characterName(character)
    if not character then return getText("IGUI_NPCFW_Common_Unknown") end
    local ok, name = pcall(function() return character:getDisplayName() end)
    if ok and name and name ~= "" then return tostring(name) end
    ok, name = pcall(function() return character:getFullName() end)
    if ok and name and name ~= "" then return tostring(name) end
    return getText("IGUI_NPCFW_PartyCommands_PartyMember")
end

function Commands.TargetLabel(snapshot)
    local count = snapshot and #snapshot.members or 0
    local issuer = snapshot and snapshot.issuer or nil
    return getText("IGUI_NPCFW_PartyCommands_Leader") .. characterName(issuer)
        .. getText("IGUI_NPCFW_PartyCommands_Linked") .. tostring(count)
end

local function addResult(results, status)
    status = RESULT_LABELS[status] and status or "failed"
    results[status] = (results[status] or 0) + 1
end

local function showResults(prefix, results, successKey)
    local pieces = {}
    for _, key in ipairs(RESULT_ORDER) do
        local count = results[key] or 0
        if count > 0 then
            table.insert(pieces,
                tostring(count) .. " " .. tostring(RESULT_LABELS[key]))
        end
    end
    local text = prefix .. ": "
        .. (#pieces > 0 and table.concat(pieces, ", ") or getText("IGUI_NPCFW_PartyCommands_NoValidTarget"))
    halo(text, (results[successKey] or 0) > 0)
end

local function activeCommand(character)
    if not character or not npcfwGetPartyCommand then return "none" end
    local ok, command = pcall(function()
        return npcfwGetPartyCommand(character)
    end)
    return ok and tostring(command or "none") or "none"
end

function Commands.AnyBreakActive(snapshot)
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if activeCommand(character) == "break" then return true end
    end
    return false
end

local function cancelCommand(character)
    if npcfwCancelPartyCommand then
        pcall(npcfwCancelPartyCommand, character)
    end
end

function Commands.LootIcon()
    return LOOT_ICON
end

function Commands.LootFilters()
    return LOOT_FILTERS
end

function Commands.IsLooting(character)
    return activeCommand(character) == "loot"
end

function Commands.AnyLootActive(snapshot)
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if Commands.IsLooting(character) then return true end
    end
    return false
end

local function beginLoot(character, issuer, filterId)
    if not npcfwBeginPartyCommandFromLeader then return "invalid" end
    local ok, value = pcall(
        npcfwBeginPartyCommandFromLeader,
        character, "loot:" .. tostring(filterId or ""), issuer)
    return ok and tostring(value or "invalid") or "failed"
end

local function lootOrderEvent(filterId)
    if ZombRand and ZombRand(3) == 0 then return "loot.order" end
    return LOOT_ORDER_EVENTS[tostring(filterId or "")]
end

function Commands.LootBuilding(snapshot, filterId)
    local results = {}
    local accepted = {}
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        local status = beginLoot(character, snapshot.issuer, filterId)
        addResult(results, status)
        if status == "accepted" then accepted[#accepted + 1] = character end
    end
    showResults(getText("IGUI_NPCFW_PartyCommands_LootBuilding"), results, "accepted")
    local eventKey = lootOrderEvent(filterId)
    if #accepted > 0 and eventKey then
        NPCFW_Gibberish.emitParty(snapshot.issuer, accepted, eventKey)
    end
end

function Commands.StopLooting(snapshot)
    local stopped = 0
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if Commands.IsLooting(character) then
            cancelCommand(character)
            stopped = stopped + 1
        end
    end
    halo(getText("IGUI_NPCFW_PartyCommands_StopLooting") .. tostring(stopped), stopped > 0)
end

function Commands.LootOne(issuer, character, filterId)
    if not validIssuer({ issuer = issuer }) or not isLiving(character) then
        halo(getText("IGUI_NPCFW_PartyCommands_LootBuildingInvalidTarget"), false)
        return
    end
    local results = {}
    local status = beginLoot(character, issuer, filterId)
    addResult(results, status)
    showResults(getText("IGUI_NPCFW_PartyCommands_LootBuilding"), results, "accepted")
    local eventKey = lootOrderEvent(filterId)
    if status == "accepted" and eventKey then
        NPCFW_Gibberish.emit(character, eventKey, { leader = issuer })
    end
end

function Commands.StopLootingOne(issuer, character)
    if not validIssuer({ issuer = issuer }) or not Commands.IsLooting(character) then
        halo(getText("IGUI_NPCFW_PartyCommands_StopLootingNoActiveOrder"), false)
        return
    end
    cancelCommand(character)
    halo(getText("IGUI_NPCFW_PartyCommands_StopLooting1"), true)
end

function Commands.ToggleBreak(snapshot)
    local targets = Commands.Revalidate(snapshot)
    if Commands.AnyBreakActive(snapshot) then
        local canceled = 0
        for _, character in ipairs(targets) do
            if activeCommand(character) == "break" then
                cancelCommand(character)
                canceled = canceled + 1
            end
        end
        halo(getText("IGUI_NPCFW_PartyCommands_GetUp") .. tostring(canceled), canceled > 0)
        return
    end

    local results = {}
    for _, character in ipairs(targets) do
        local status = "invalid"
        if npcfwBeginPartyCommandFromLeader then
            local ok, value = pcall(
                npcfwBeginPartyCommandFromLeader,
                character, "break", snapshot.issuer)
            status = ok and tostring(value or "invalid") or "failed"
        elseif npcfwBeginPartyCommand then
            local ok, value = pcall(
                npcfwBeginPartyCommand, character, "break")
            status = ok and tostring(value or "invalid") or "failed"
        end
        addResult(results, status)
    end
    showResults(getText("IGUI_NPCFW_PartyCommands_TakeABreak"), results, "accepted")
end

function Commands.Reload(snapshot)
    local results = {}
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        local readiness = NPCFW_RangedActions
            and NPCFW_RangedActions.partyReloadStatus
            and NPCFW_RangedActions.partyReloadStatus(character)
            or "failed"
        if readiness ~= "ready" then
            addResult(results, readiness)
        else
            local beginStatus = "invalid"
            if npcfwBeginPartyCommand then
                local ok, value = pcall(
                    npcfwBeginPartyCommand, character, "reload")
                beginStatus = ok and tostring(value or "invalid") or "failed"
            end
            if beginStatus ~= "accepted" then
                addResult(results, beginStatus)
            else
                local ok, status = pcall(
                    NPCFW_RangedActions.requestPartyReload,
                    character)
                status = ok and tostring(status or "failed") or "failed"
                if status ~= "queued" then cancelCommand(character) end
                addResult(results, status)
            end
        end
    end
    showResults("Reload", results, "queued")
end

local function normalizeStance(value)
    value = string.lower(tostring(value or "defensive"))
    if value == "aggressive" or value == "passive" then return value end
    return "defensive"
end

local function getStance(character)
    if npcfwGetStance then
        local ok, value = pcall(npcfwGetStance, character)
        if ok and value then return normalizeStance(value) end
    end
    if character and character.getModData then
        return normalizeStance(character:getModData().npcfwStance)
    end
    return "defensive"
end

local function normalizeROE(value)
    value = string.lower(tostring(value or "mixed"))
    if value == "melee" or value == "ranged" then return value end
    return "mixed"
end

local function getROE(character)
    if npcfwGetROE then
        local ok, value = pcall(npcfwGetROE, character)
        if ok and value then return normalizeROE(value) end
    end
    if character and character.getModData then
        return normalizeROE(character:getModData().npcfwROE)
    end
    return "mixed"
end

local function aggregate(snapshot, getter, fallback)
    local common = nil
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        local value = getter(character)
        if not common then
            common = value
        elseif common ~= value then
            return "mixed"
        end
    end
    return common or fallback
end

function Commands.AggregateStance(snapshot)
    return aggregate(snapshot, getStance, "defensive")
end

function Commands.AggregateROE(snapshot)
    return aggregate(snapshot, getROE, "mixed")
end

local function getCQB(character)
    if npcfwGetCQBMode then
        local ok, value = pcall(npcfwGetCQBMode, character)
        if ok then return value == true end
    end
    return character and character.getModData
        and character:getModData().npcfwCQBMode == true
end

function Commands.AggregateCQB(snapshot)
    local issuer = validIssuer(snapshot)
    if not issuer then return "off" end
    local enabled = getCQB(issuer)
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if getCQB(character) ~= enabled then return "mixed" end
    end
    return enabled and "on" or "off"
end

function Commands.ToggleCQB(snapshot)
    local issuer = validIssuer(snapshot)
    if not issuer then
        halo(getText("IGUI_NPCFW_PartyCommands_CqbNoValidPartyLeader"), false)
        return
    end
    local enabled = Commands.AggregateCQB(snapshot) ~= "on"
    local members = Commands.Revalidate(snapshot)
    local targets = { issuer }
    for _, character in ipairs(members) do
        table.insert(targets, character)
    end
    local changed = 0
    for _, character in ipairs(targets) do
        if npcfwSetCQBMode then
            local ok = pcall(npcfwSetCQBMode, character, enabled)
            if ok then changed = changed + 1 end
        elseif character.getModData then
            character:getModData().npcfwCQBMode = enabled
            changed = changed + 1
        end
    end
    halo("CQB: " .. (enabled and "On" or "Off")
        .. " (" .. tostring(changed) .. ")", changed > 0)
    if changed > 0 then
        NPCFW_Gibberish.emitParty(issuer, members,
            enabled and "cqb.mode.engaged" or "cqb.mode.disengaged")
    end
end

function Commands.SetStance(snapshot, stance)
    stance = normalizeStance(stance)
    local changed = 0
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if npcfwSetStance then
            local ok = pcall(npcfwSetStance, character, stance)
            if ok then changed = changed + 1 end
        elseif character.getModData then
            character:getModData().npcfwStance = stance
            changed = changed + 1
        end
    end
    halo(getText("IGUI_NPCFW_PartyCommands_Stance") .. tostring(stance) .. " (" .. changed .. ")",
        changed > 0)
end

function Commands.SetROE(snapshot, roe)
    local changed = 0
    for _, character in ipairs(Commands.Revalidate(snapshot)) do
        if npcfwSetROE then
            local ok = pcall(npcfwSetROE, character, roe)
            if ok then changed = changed + 1 end
        elseif character.getModData then
            character:getModData().npcfwROE = roe
            changed = changed + 1
        end
    end
    halo("ROE: " .. tostring(roe) .. " (" .. changed .. ")",
        changed > 0)
end

function Commands.ShowNoTargets(snapshot)
    local issuer = snapshot and snapshot.issuer or nil
    halo(getText("IGUI_NPCFW_PartyCommands_NoPartyMembersLinkedTo") .. characterName(issuer), false)
end
