-- Party portrait bar and group-control menu.

require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/NPCFW_PartyPortrait"
require "ISUI/NPCFW_PartyInventoryUI"
require "NPCFW_UIScale"

NPCFW_PartyUI = ISPanel:derive("NPCFW_PartyUI")

NPCFW_PartyUI.BASE_BAR_PADDING = 6
NPCFW_PartyUI.BASE_SLOT_SPACING = 14
NPCFW_PartyUI.BASE_LINKED_SLOT_SPACING = 10
NPCFW_PartyUI.BASE_HANDLE_HEIGHT = 18
NPCFW_PartyUI.BASE_MOODLE_OFFSET = 70
NPCFW_PartyUI.BASE_BAR_Y = 100
NPCFW_PartyUI.BASE_BUTTON_SIZE = 28
NPCFW_PartyUI.BASE_BUTTON_GAP = 4
NPCFW_PartyUI.BASE_UNLINK_DRAG_THRESHOLD = 144
NPCFW_PartyUI.BASE_CHAIN_PULL_EXTRA = 34
NPCFW_PartyUI.BAR_PADDING = NPCFW_PartyUI.BASE_BAR_PADDING
NPCFW_PartyUI.SLOT_SPACING = NPCFW_PartyUI.BASE_SLOT_SPACING
NPCFW_PartyUI.LINKED_SLOT_SPACING = NPCFW_PartyUI.BASE_LINKED_SLOT_SPACING
NPCFW_PartyUI.HANDLE_HEIGHT = NPCFW_PartyUI.BASE_HANDLE_HEIGHT
NPCFW_PartyUI.MOODLE_OFFSET = NPCFW_PartyUI.BASE_MOODLE_OFFSET
NPCFW_PartyUI.BAR_Y = NPCFW_PartyUI.BASE_BAR_Y
NPCFW_PartyUI.ROWS_PER_COLUMN = 6
NPCFW_PartyUI.BUTTON_SIZE = NPCFW_PartyUI.BASE_BUTTON_SIZE
NPCFW_PartyUI.BUTTON_GAP = NPCFW_PartyUI.BASE_BUTTON_GAP
NPCFW_PartyUI.UNLINK_DRAG_THRESHOLD = NPCFW_PartyUI.BASE_UNLINK_DRAG_THRESHOLD
NPCFW_PartyUI.CHAIN_PULL_EXTRA = NPCFW_PartyUI.BASE_CHAIN_PULL_EXTRA

NPCFW_PartyUI.instance = nil
NPCFW_PartyUI.button = nil
NPCFW_PartyUI.inventoryButton = nil
-- One standalone chat button per companion slot, keyed by slot id.
NPCFW_PartyUI.chatButtons = {}
NPCFW_PartyUI.selected = {}
NPCFW_PartyUI.ORDER_KEY = "npcfwPartySlotOrder"
NPCFW_PartyUI.POSITION_KEY = "npcfwPartyDockPosition"
NPCFW_PartyUI.DRAG_ACTION_REORDER = "reorder"
NPCFW_PartyUI.DRAG_ACTION_LINK = "link"
NPCFW_PartyUI.DRAG_ACTION_UNLINK = "unlink"
local CHAIN_COLOR = {r=0.96, g=0.84, b=0.48, a=0.6}

function NPCFW_PartyUI.RefreshScale()
    if NPCFW_PartyPortrait and NPCFW_PartyPortrait.RefreshScale then
        NPCFW_PartyPortrait.RefreshScale()
    end
    local buttonMultiplier = 1.0
    if NPCFW_ModOptions and NPCFW_ModOptions.GetPartyButtonSizeMultiplier then
        local ok, value = pcall(function() return NPCFW_ModOptions.GetPartyButtonSizeMultiplier() end)
        if ok and value then buttonMultiplier = tonumber(value) or 1.0 end
    end
    NPCFW_PartyUI.BAR_PADDING = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_BAR_PADDING)
    NPCFW_PartyUI.SLOT_SPACING = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_SLOT_SPACING)
    NPCFW_PartyUI.LINKED_SLOT_SPACING = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_LINKED_SLOT_SPACING)
    NPCFW_PartyUI.HANDLE_HEIGHT = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_HANDLE_HEIGHT)
    NPCFW_PartyUI.MOODLE_OFFSET = NPCFW_UIScale.px(NPCFW_PartyUI.BASE_MOODLE_OFFSET)
    NPCFW_PartyUI.BAR_Y = NPCFW_UIScale.px(NPCFW_PartyUI.BASE_BAR_Y)
    NPCFW_PartyUI.BUTTON_SIZE = math.max(1, math.floor((NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_BUTTON_SIZE) * buttonMultiplier) + 0.5))
    NPCFW_PartyUI.BUTTON_GAP = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_BUTTON_GAP)
    NPCFW_PartyUI.UNLINK_DRAG_THRESHOLD = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_UNLINK_DRAG_THRESHOLD)
    NPCFW_PartyUI.CHAIN_PULL_EXTRA = NPCFW_UIScale.partyPx(NPCFW_PartyUI.BASE_CHAIN_PULL_EXTRA)
end

NPCFW_PartyUI.RefreshScale()

function NPCFW_PartyUI.SelectMember(banditId, additive)
    if not banditId or banditId == NPCFW_PartyPortrait.PLAYER_SLOT_ID then return end
    if not additive then NPCFW_PartyUI.selected = {} end
    if additive and NPCFW_PartyUI.selected[banditId] then
        NPCFW_PartyUI.selected[banditId] = nil
    else
        NPCFW_PartyUI.selected[banditId] = true
    end
end

function NPCFW_PartyUI.IsSelected(banditId)
    return NPCFW_PartyUI.selected[banditId] == true
end

function NPCFW_PartyUI.ClearSelection()
    NPCFW_PartyUI.selected = {}
end

-- Assigned later after the Java bridge helpers are available.
local getPartyIds

local function getCharacterNpcId(character)
    if not character or not character.getNPCId then return nil end
    local ok, id = pcall(function() return character:getNPCId() end)
    if ok and id and id ~= "" then return id end
    return nil
end

local function isLivingCharacter(character)
    if not character then return false end
    local okDead, dead = pcall(function() return character:isDead() end)
    if okDead and dead then return false end
    local okAlive, alive = pcall(function() return character:isAlive() end)
    if okAlive and alive == false then return false end
    return true
end

local function copyArray(source)
    local copy = {}
    for i, value in ipairs(source or {}) do
        copy[i] = value
    end
    return copy
end

local function normalizeSlotId(slotId)
    if not slotId then return nil end
    if slotId == NPCFW_PartyPortrait.PLAYER_SLOT_ID then return NPCFW_PartyPortrait.PLAYER_SLOT_ID end
    if slotId == 1 or tostring(slotId) == "1" then return NPCFW_PartyPortrait.PLAYER_SLOT_ID end
    return tostring(slotId)
end

local function getOrderOwner()
    local player = getSpecificPlayer(0)
    if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
        local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
        if ok and original then return original end
    end
    return player
end

local function readSavedSlotOrder()
    local owner = getOrderOwner()
    if not owner or not owner.getModData then return {} end

    local raw = owner:getModData()[NPCFW_PartyUI.ORDER_KEY]
    if type(raw) ~= "string" or raw == "" then return {} end

    local order = {}
    for id in string.gmatch(raw, "([^|]+)") do
        table.insert(order, id)
    end
    return order
end

local function saveSlotOrder(order)
    local owner = getOrderOwner()
    if not owner or not owner.getModData then return end
    owner:getModData()[NPCFW_PartyUI.ORDER_KEY] = table.concat(order or {}, "|")
end

local function clampDockPosition(width, height, x, y)
    local core = getCore()
    local screenW = core and core:getScreenWidth() or 1920
    local screenH = core and core:getScreenHeight() or 1080
    local maxX = math.max(0, screenW - (width or 0))
    local minX = math.min(maxX, NPCFW_PartyUI.BUTTON_SIZE + NPCFW_PartyUI.BUTTON_GAP)
    local maxY = math.max(0, screenH - (height or 0))
    x = math.floor(tonumber(x) or 0)
    y = math.floor(tonumber(y) or 0)
    if x < minX then x = minX elseif x > maxX then x = maxX end
    if y < 0 then y = 0 elseif y > maxY then y = maxY end
    return x, y
end

local function readSavedDockPosition()
    local owner = getOrderOwner()
    if not owner or not owner.getModData then return nil, nil end

    local raw = owner:getModData()[NPCFW_PartyUI.POSITION_KEY]
    if type(raw) ~= "string" or raw == "" then return nil, nil end

    local nx, ny = string.match(raw, "^(-?%d+%.?%d*)|(-?%d+%.?%d*)$")
    if not nx or not ny then return nil, nil end

    local core = getCore()
    local screenW = core and core:getScreenWidth() or 1920
    local screenH = core and core:getScreenHeight() or 1080
    local fx = tonumber(nx)
    local fy = tonumber(ny)
    if not fx or not fy then return nil, nil end

    if fx > 1 or fy > 1 then return math.floor(fx + 0.5), math.floor(fy + 0.5) end
    return math.floor((fx * screenW) + 0.5), math.floor((fy * screenH) + 0.5)
end

local function saveDockPosition(x, y)
    local owner = getOrderOwner()
    if not owner or not owner.getModData then return end
    local core = getCore()
    local screenW = core and core:getScreenWidth() or 0
    local screenH = core and core:getScreenHeight() or 0
    if screenW <= 0 or screenH <= 0 then return end
    local nx = (tonumber(x) or 0) / screenW
    local ny = (tonumber(y) or 0) / screenH
    owner:getModData()[NPCFW_PartyUI.POSITION_KEY] =
        string.format("%.5f|%.5f", nx, ny)
end

local function mergeSavedSlotOrder(rosterOrder)
    local rosterSet = {}
    for _, id in ipairs(rosterOrder or {}) do
        rosterSet[id] = true
    end

    local merged = {}
    local seen = {}
    for _, id in ipairs(readSavedSlotOrder()) do
        if rosterSet[id] and not seen[id] then
            seen[id] = true
            table.insert(merged, id)
        end
    end

    for _, id in ipairs(rosterOrder or {}) do
        if not seen[id] then
            seen[id] = true
            table.insert(merged, id)
        end
    end

    return merged
end

local function getSlotCharacterById(slotId)
    if slotId == NPCFW_PartyPortrait.PLAYER_SLOT_ID then
        if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
            local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
            if ok and original then return original end
        end
        return getSpecificPlayer(0)
    end

    if slotId and npcfwGetNPC then
        local ok, npc = pcall(function() return npcfwGetNPC(slotId) end)
        if ok then return npc end
    end
    return nil
end

local function getPartyLinkGroupIdForSlot(slotId)
    if not npcfwGetPartyLinkGroup then return nil end
    local character = getSlotCharacterById(slotId)
    if not character then return nil end
    local ok, groupId = pcall(function() return npcfwGetPartyLinkGroup(character) end)
    if ok and groupId and groupId ~= "" then return tostring(groupId) end
    return nil
end

local function normalizeLinkedSlotOrder(order)
    if not npcfwGetPartyLinkGroup then return order end

    local groups = {}
    local groupOrder = {}
    for _, id in ipairs(order or {}) do
        local groupId = getPartyLinkGroupIdForSlot(id) or ("SLOT:" .. tostring(id))
        if not groups[groupId] then
            groups[groupId] = {}
            table.insert(groupOrder, groupId)
        end
        table.insert(groups[groupId], id)
    end

    local normalized = {}
    for _, groupId in ipairs(groupOrder) do
        for _, id in ipairs(groups[groupId]) do
            table.insert(normalized, id)
        end
    end
    return normalized
end

local function makeSlotLayoutKey(order, slots)
    local parts = {}
    for _, id in ipairs(order or {}) do
        local slot = slots and slots[id]
        table.insert(parts, tostring(id) .. ":" .. tostring(slot and slot.linkGroupId or ""))
    end
    return table.concat(parts, "|")
end

NPCFW_PartyUI.ROE_MIXED  = "mixed"
NPCFW_PartyUI.ROE_MELEE  = "melee"
NPCFW_PartyUI.ROE_RANGED = "ranged"

NPCFW_PartyUI.STANCE_AGGRESSIVE = "aggressive"
NPCFW_PartyUI.STANCE_DEFENSIVE  = "defensive"
NPCFW_PartyUI.STANCE_PASSIVE    = "passive"
NPCFW_PartyUI.STANCE_CUSTOM     = "custom"

local function normalizeStance(stance)
    if stance == NPCFW_PartyUI.STANCE_AGGRESSIVE
            or stance == NPCFW_PartyUI.STANCE_DEFENSIVE
            or stance == NPCFW_PartyUI.STANCE_PASSIVE then
        return stance
    end
    return nil
end

local function normalizeROE(roe)
    if roe == NPCFW_PartyUI.ROE_RANGED then return NPCFW_PartyUI.ROE_RANGED end
    if roe == NPCFW_PartyUI.ROE_MELEE then return NPCFW_PartyUI.ROE_MELEE end
    return NPCFW_PartyUI.ROE_MIXED
end

local function applyCharacterStance(character, stance)
    stance = normalizeStance(stance) or NPCFW_PartyUI.STANCE_DEFENSIVE
    if npcfwSetStance then
        local ok = pcall(function() npcfwSetStance(character, stance) end)
        if ok then return stance end
    end
    if character and character.getModData then
        character:getModData().npcfwStance = stance
    end
    return stance
end

local function applyCharacterROE(character, roe)
    roe = normalizeROE(roe)
    if npcfwSetROE then
        local ok = pcall(function() npcfwSetROE(character, roe) end)
        if ok then return roe end
    end
    if character and character.getModData then
        character:getModData().npcfwROE = roe
    end
    return roe
end

local function getCharacterROE(character)
    if not character then return NPCFW_PartyUI.ROE_MIXED end
    if npcfwGetROE then
        local ok, roe = pcall(function() return npcfwGetROE(character) end)
        if ok and roe then return normalizeROE(roe) end
    end
    if character.getModData then
        return normalizeROE(character:getModData().npcfwROE)
    end
    return NPCFW_PartyUI.ROE_MIXED
end

local function areCharactersLinked(left, right)
    if not left or not right then return false end
    if left == right then return true end
    if not npcfwArePartyMembersLinked then return false end
    local ok, linked = pcall(function() return npcfwArePartyMembersLinked(left, right) end)
    return ok and linked == true
end

function NPCFW_PartyUI.GetActiveLinkedCharacters(player)
    local active = getSpecificPlayer(0) or player
    local members = {}
    if not active then return members end

    for _, member in ipairs(NPCFW_PartyUI.GetPartyCharacters()) do
        local character = member.character
        if character and areCharactersLinked(character, active) then
            table.insert(members, member)
        end
    end

    if #members == 0 then
        table.insert(members, { character = active, slotId = NPCFW_PartyPortrait.PLAYER_SLOT_ID })
    end
    return members
end

function NPCFW_PartyUI.GetGroupStance(player)
    local common = nil
    local count = 0

    for _, member in ipairs(NPCFW_PartyUI.GetActiveLinkedCharacters(player)) do
        local stance = NPCFW_PartyUI.GetCharacterStance(member.character)

        count = count + 1
        if not common then
            common = stance
        elseif common ~= stance then
            return NPCFW_PartyUI.STANCE_CUSTOM
        end
    end

    return count > 0 and common or NPCFW_PartyUI.STANCE_DEFENSIVE
end
function NPCFW_PartyUI.GetGroupROE(player)
    local common = nil
    local count = 0

    for _, member in ipairs(NPCFW_PartyUI.GetActiveLinkedCharacters(player)) do
        local roe = getCharacterROE(member.character)
        count = count + 1
        if not common then
            common = roe
        elseif common ~= roe then
            return NPCFW_PartyUI.ROE_MIXED
        end
    end

    return count > 0 and common or NPCFW_PartyUI.ROE_MIXED
end

function NPCFW_PartyUI.SetGroupStance(player, stance)
    stance = normalizeStance(stance)
    if not stance then return end
    for _, member in ipairs(NPCFW_PartyUI.GetActiveLinkedCharacters(player)) do
        applyCharacterStance(member.character, stance)
    end
    if player.Say then
        if stance == NPCFW_PartyUI.STANCE_AGGRESSIVE then
            player:Say(getText("IGUI_NPCFW_PartyUI_WeaponsFree"))
        elseif stance == NPCFW_PartyUI.STANCE_PASSIVE then
            player:Say(getText("IGUI_NPCFW_PartyUI_DoNotEngage"))
        else
            player:Say(getText("IGUI_NPCFW_PartyUI_OnlyEngageThreats"))
        end
    end
end

function NPCFW_PartyUI.GetCharacterStance(character)
    if not character then return NPCFW_PartyUI.STANCE_DEFENSIVE end
    if character.getModData then
        local stance = normalizeStance(character:getModData().npcfwStance)
        if stance then return stance end
    end
    if npcfwGetStance then
        local ok, stance = pcall(function() return npcfwGetStance(character) end)
        if ok then
            stance = normalizeStance(stance)
            if stance then return stance end
        end
    end
    return NPCFW_PartyUI.STANCE_DEFENSIVE
end

function NPCFW_PartyUI.SetCharacterStance(player, character, stance)
    if not character then return end
    applyCharacterStance(character, stance)
    NPCFW_PartyUI.GetGroupStance(player)
end

function NPCFW_PartyUI.AddCharacterStanceMenu(context, player, character)
    if not context or not player or not character then return end
    local stance = NPCFW_PartyUI.GetCharacterStance(character)
    local function mark(active) return active and "> " or "" end
    local option = context:addOption(getText("IGUI_NPCFW_PartyUI_Stance"))
    local menu = ISContextMenu:getNew(context)
    context:addSubMenu(option, menu)
    menu:addOption(mark(stance == NPCFW_PartyUI.STANCE_AGGRESSIVE) .. getText("IGUI_NPCFW_Common_Aggressive"),
        player, NPCFW_PartyUI.SetCharacterStance, character, NPCFW_PartyUI.STANCE_AGGRESSIVE)
    menu:addOption(mark(stance == NPCFW_PartyUI.STANCE_DEFENSIVE) .. getText("IGUI_NPCFW_Common_Defensive"),
        player, NPCFW_PartyUI.SetCharacterStance, character, NPCFW_PartyUI.STANCE_DEFENSIVE)
    menu:addOption(mark(stance == NPCFW_PartyUI.STANCE_PASSIVE) .. getText("IGUI_NPCFW_Common_Passive"),
        player, NPCFW_PartyUI.SetCharacterStance, character, NPCFW_PartyUI.STANCE_PASSIVE)
end

function NPCFW_PartyUI.SetGroupROE(player, roe)
    roe = normalizeROE(roe)
    for _, member in ipairs(NPCFW_PartyUI.GetActiveLinkedCharacters(player)) do
        applyCharacterROE(member.character, roe)
    end
    if player.Say then
        if roe == NPCFW_PartyUI.ROE_RANGED then
            player:Say(getText("IGUI_NPCFW_PartyUI_UseYourFirearms"))
        elseif roe == NPCFW_PartyUI.ROE_MELEE then
            player:Say(getText("IGUI_NPCFW_PartyUI_MeleeConserveAmmo"))
        else
            player:Say(getText("IGUI_NPCFW_PartyUI_UseWhatYouHaveEquipped"))
        end
    end
end

function NPCFW_PartyUI.GetCharacterROE(character)
    return getCharacterROE(character)
end

function NPCFW_PartyUI.SetCharacterROE(player, character, roe)
    if not character then return end
    roe = normalizeROE(roe)
    if roe == NPCFW_PartyUI.ROE_MIXED then return end
    applyCharacterROE(character, roe)
end

function NPCFW_PartyUI.AddCharacterROEMenu(context, player, character)
    if not context or not player or not character then return end
    local roe = getCharacterROE(character)
    local function mark(active) return active and "> " or "" end
    local option = context:addOption(getText("IGUI_NPCFW_PartyUI_Roe"))
    local menu = ISContextMenu:getNew(context)
    context:addSubMenu(option, menu)
    menu:addOption(mark(roe == NPCFW_PartyUI.ROE_MELEE) .. getText("IGUI_NPCFW_Common_Melee"),
        player, NPCFW_PartyUI.SetCharacterROE, character, NPCFW_PartyUI.ROE_MELEE)
    menu:addOption(mark(roe == NPCFW_PartyUI.ROE_RANGED) .. getText("IGUI_NPCFW_Common_Ranged"),
        player, NPCFW_PartyUI.SetCharacterROE, character, NPCFW_PartyUI.ROE_RANGED)
end

-- Use the Java bridge; Kahlua is flaky with IsoNPC methods here.
function getPartyIds()
    local ids = {}
    local seenIds = {}
    local activeChar = getSpecificPlayer(0)
    local isPossessing = npcfwIsPossessing and npcfwIsPossessing()
    local topChar = activeChar
    local activeNpcId = getCharacterNpcId(activeChar)

    if isPossessing and npcfwGetOriginalPlayer then
        local okO, original = pcall(function() return npcfwGetOriginalPlayer() end)
        if okO and original then topChar = original end
    end
    local topNpcId = getCharacterNpcId(topChar)

    local function addId(id)
        if not id or id == "" then return end
        if seenIds[id] then return end
        if id == topNpcId then return end
        if (not isPossessing) and id == activeNpcId then return end
        if npcfwGetNPC then
            local okNpc, npc = pcall(function() return npcfwGetNPC(id) end)
            if okNpc and npc and npc == topChar then return end
        end
        seenIds[id] = true
        table.insert(ids, id)
    end

    if npcfwGetPartyMemberIds then
        local ok, roster = pcall(function() return npcfwGetPartyMemberIds() end)
        if ok and roster then
            local i = 1
            while true do
                local id = roster[i]
                if not id then break end
                addId(id)
                i = i + 1
            end
            table.sort(ids)
            return ids
        end
    end

    if not npcfwGetNPCMapMarkers or not npcfwGetClassification then return ids end

    local ok, markers = pcall(function() return npcfwGetNPCMapMarkers() end)
    if not ok or not markers then return ids end

    local i = 1
    while true do
        local entry = markers[i]
        if not entry then break end
        local id = entry.npcId
        if id then
            local active = false
            if npcfwGetAssignment then
                local okA, assignment = pcall(function() return npcfwGetAssignment(id) end)
                active = okA and assignment == "ACTIVE_PARTY"
            else
                local okC, cls = pcall(function() return npcfwGetClassification(id) end)
                active = okC and cls == "COMPANION"
            end
            if active then
                addId(id)
            end
        end
        i = i + 1
    end

    table.sort(ids)
    return ids
end

function NPCFW_PartyUI.GetPartyCharacters()
    local members = {}
    local seen = {}

    local function addCharacter(char, slotId)
        if not char or seen[char] then return end
        local okDead, dead = pcall(function() return char:isDead() end)
        if okDead and dead then return end
        seen[char] = true
        table.insert(members, { character = char, slotId = slotId })
    end

    local topChar = getSpecificPlayer(0)
    if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
        local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
        if ok and original then topChar = original end
    end
    addCharacter(topChar, NPCFW_PartyPortrait.PLAYER_SLOT_ID)

    for _, id in ipairs(getPartyIds()) do
        if npcfwGetNPC then
            local ok, npc = pcall(function() return npcfwGetNPC(id) end)
            if ok then addCharacter(npc, id) end
        end
    end

    return members
end

function NPCFW_PartyUI:new()
    NPCFW_PartyUI.RefreshScale()
    local screenW = getCore():getScreenWidth()

    local slotW = NPCFW_PartyPortrait.SLOT_WIDTH
    local slotH = NPCFW_PartyPortrait.SLOT_HEIGHT
    local barW = slotW + (NPCFW_PartyUI.BAR_PADDING * 2)
    local barX = screenW - barW - NPCFW_PartyUI.MOODLE_OFFSET
    local barY = NPCFW_PartyUI.BAR_Y

    local barH = NPCFW_PartyUI.HANDLE_HEIGHT
        + slotH
        + (NPCFW_PartyUI.BAR_PADDING * 2)
    local savedX, savedY = readSavedDockPosition()
    if savedX and savedY then
        barX, barY = clampDockPosition(barW, barH, savedX, savedY)
    end

    local o = ISPanel:new(barX, barY, barW, barH)
    setmetatable(o, self)
    self.__index = self

    o.slots = {}
    o.slotOrder = {}
    o.lastSlotCount = 0
    o.lastSlotKey = ""
    o.updateTickCounter = 0
    o.dragSlot = nil
    o.dragOriginOrder = nil
    o.dragAction = nil
    o.dragDropTargetId = nil
    o.dragPreviewIndex = nil
    o.dockDragActive = false
    o.dragVisualBasePositions = nil
    o.background = false
    o.moveWithMouse = false

    return o
end

function NPCFW_PartyUI:initialise()
    ISPanel.initialise(self)
end

function NPCFW_PartyUI:createChildren()
    ISPanel.createChildren(self)
end

function NPCFW_PartyUI:update()
    ISPanel.update(self)

    self:updatePartyButton()

    self.updateTickCounter = self.updateTickCounter + 1
    if self.updateTickCounter < 10 then return end
    self.updateTickCounter = 0

    self:refreshSlots()
    self:cleanupSelection()
end

function NPCFW_PartyUI:updatePartyButton()
    local btn = NPCFW_PartyUI.button
    local invBtn = NPCFW_PartyUI.inventoryButton
    if not btn and not invBtn then return end

    local visible = self:isVisible() and #self.slotOrder > 0
    if btn then btn:setVisible(visible) end
    if invBtn then invBtn:setVisible(visible) end
    if not visible then
        self:updateChatButtons(false)
        return
    end

    -- Buttons are standalone so clicks work outside the bar bounds.
    local size = NPCFW_PartyUI.BUTTON_SIZE
    local slotTopAbs = self:getY() + NPCFW_PartyUI.HANDLE_HEIGHT + NPCFW_PartyUI.BAR_PADDING
    local buttonX = self:getX() - size - NPCFW_PartyUI.BUTTON_GAP
    local stackH = (size * 2) + NPCFW_PartyUI.BUTTON_GAP
    local invY = slotTopAbs + (NPCFW_PartyPortrait.PORTRAIT_SIZE / 2) - (stackH / 2)
    local ctrlY = invY + size + NPCFW_PartyUI.BUTTON_GAP
    local sizeChanged = self.lastPartyButtonSize ~= size
    if invBtn then
        if sizeChanged then
            invBtn:setWidth(size)
            invBtn:setHeight(size)
            if invBtn.forceImageSize then invBtn:forceImageSize(size - NPCFW_UIScale.partyPx(6), size - NPCFW_UIScale.partyPx(6)) end
        end
        invBtn:setX(buttonX)
        invBtn:setY(invY)
    end
    if btn then
        if sizeChanged then
            btn:setWidth(size)
            btn:setHeight(size)
            NPCFW_PartyUI.RefreshPartyControlIcon(btn)
        end
        btn:setX(buttonX)
        btn:setY(ctrlY)
    end
    self.lastPartyButtonSize = size

    self:updateChatButtons(true)
end

local function createChatButton(slotId)
    local size = NPCFW_PartyUI.BUTTON_SIZE
    local chatBtn = ISButton:new(0, 0, size, size, "", nil, NPCFW_PartyUI.onChatButtonClick)
    chatBtn:initialise()
    chatBtn:instantiate()
    chatBtn.slotId = slotId
    chatBtn.borderColor = {r=0.55, g=0.65, b=0.95, a=1.0}
    chatBtn.backgroundColor = {r=0.09, g=0.10, b=0.16, a=0.92}
    chatBtn.backgroundColorMouseOver = {r=0.18, g=0.22, b=0.36, a=0.96}
    local chatTexture = getTexture("media/ui/NPCFW_ChatBubble.png")
    if chatTexture then
        chatBtn:setImage(chatTexture)
        chatBtn:forceImageSize(size - NPCFW_UIScale.partyPx(6), size - NPCFW_UIScale.partyPx(6))
    else
        chatBtn.title = getText("IGUI_NPCFW_PartyUI_T")
    end
    chatBtn:setTooltip(getText("IGUI_NPCFW_PartyUI_Talk"))
    chatBtn:addToUIManager()
    chatBtn:setVisible(false)
    return chatBtn
end

-- Chat buttons live in the same outboard column as the inventory and control
-- buttons, but anchored to the bottom-left of their own portrait. A portrait
-- moved to the top therefore keeps its chat button clear of those two buttons.
function NPCFW_PartyUI:updateChatButtons(visible)
    local wanted = {}
    if visible and not self.dragSlot
            and NPCFW_PartyPortrait.IsChatEnabled() then
        for _, id in ipairs(self.slotOrder) do
            local slot = self.slots[id]
            if slot and slot:isVisible() and id ~= NPCFW_PartyPortrait.PLAYER_SLOT_ID
                    and slot.isLoaded and slot.memberData and slot.memberData.character then
                wanted[id] = slot
            end
        end
    end

    for id, chatBtn in pairs(NPCFW_PartyUI.chatButtons) do
        if not wanted[id] then
            chatBtn:removeFromUIManager()
            NPCFW_PartyUI.chatButtons[id] = nil
        end
    end

    local size = NPCFW_PartyUI.BUTTON_SIZE
    for id, slot in pairs(wanted) do
        local chatBtn = NPCFW_PartyUI.chatButtons[id]
        if not chatBtn then
            chatBtn = createChatButton(id)
            NPCFW_PartyUI.chatButtons[id] = chatBtn
        end
        if chatBtn.__npcfwSize ~= size then
            chatBtn.__npcfwSize = size
            chatBtn:setWidth(size)
            chatBtn:setHeight(size)
            if chatBtn.forceImageSize then
                chatBtn:forceImageSize(size - NPCFW_UIScale.partyPx(6), size - NPCFW_UIScale.partyPx(6))
            end
        end
        chatBtn:setX(self:getX() + slot:getX() - NPCFW_PartyUI.BAR_PADDING - size - NPCFW_PartyUI.BUTTON_GAP)
        chatBtn:setY(self:getY() + slot:getY() + NPCFW_PartyPortrait.SLOT_HEIGHT - size)
        chatBtn:setEnable(true)
        chatBtn:setVisible(true)
    end
end

function NPCFW_PartyUI.DestroyChatButtons()
    for id, chatBtn in pairs(NPCFW_PartyUI.chatButtons) do
        chatBtn:removeFromUIManager()
        NPCFW_PartyUI.chatButtons[id] = nil
    end
end

function NPCFW_PartyUI.onChatButtonClick(target, button)
    if not button or not button.slotId then return true end
    if not NPCFW_PartyPortrait.IsChatEnabled() then return true end

    local npc = nil
    local ui = NPCFW_PartyUI.instance
    local slot = ui and ui.slots and ui.slots[button.slotId]
    if slot and slot.memberData then npc = slot.memberData.character end
    if not npc and npcfwGetNPC then
        local ok, resolved = pcall(function() return npcfwGetNPC(button.slotId) end)
        if ok then npc = resolved end
    end

    local player = getSpecificPlayer(0)
    if not npc or not player or npc == player then return true end
    if NPCFW_LLM and NPCFW_LLM.openChat then
        NPCFW_LLM.openChat(player, npc)
    end
    return true
end

function NPCFW_PartyUI:cleanupSelection()
    for id, _ in pairs(NPCFW_PartyUI.selected) do
        if not self.slots[id] then
            NPCFW_PartyUI.selected[id] = nil
        end
    end
end

function NPCFW_PartyUI:refreshSlots()
    NPCFW_PartyUI.RefreshScale()
    local player = getSpecificPlayer(0)
    if not player then return end
    if self.dragSlot then
        self:setVisible(not player:isDead())
        return
    end

    local rosterOrder = { NPCFW_PartyPortrait.PLAYER_SLOT_ID }
    for _, id in ipairs(getPartyIds()) do
        table.insert(rosterOrder, id)
    end

    local desiredOrder = normalizeLinkedSlotOrder(mergeSavedSlotOrder(rosterOrder))

    local desiredSet = {}
    for _, id in ipairs(desiredOrder) do desiredSet[id] = true end

    for id, slot in pairs(self.slots) do
        if not desiredSet[id] then
            self:removeChild(slot)
            self.slots[id] = nil
        end
    end

    for _, id in ipairs(desiredOrder) do
        if not self.slots[id] then
            local slot = NPCFW_PartyPortrait:new(0, 0, id)
            slot:initialise()
            slot:instantiate()
            self:addChild(slot)
            self.slots[id] = slot
        end
        self.slots[id].linkGroupId = getPartyLinkGroupIdForSlot(id)
    end

    self.slotOrder = desiredOrder
    local slotKey = makeSlotLayoutKey(desiredOrder, self.slots)

    if #self.slotOrder ~= self.lastSlotCount or slotKey ~= self.lastSlotKey then
        self:calculateLayout()
        self.lastSlotCount = #self.slotOrder
        self.lastSlotKey = slotKey
    end

    self:setVisible(not player:isDead())
end

function NPCFW_PartyUI:calculateLayout()
    self:clearDragVisualOffsets()
    NPCFW_PartyUI.RefreshScale()
    local padding = NPCFW_PartyUI.BAR_PADDING
    local spacing = NPCFW_PartyUI.SLOT_SPACING
    local slotW = NPCFW_PartyPortrait.SLOT_WIDTH
    local slotH = NPCFW_PartyPortrait.SLOT_HEIGHT

    local count = #self.slotOrder
    local top = NPCFW_PartyUI.HANDLE_HEIGHT + padding
    local slotY, bottom = top, top + slotH
    local columnWidth = slotW + spacing + NPCFW_PartyUI.BUTTON_SIZE + NPCFW_PartyUI.BUTTON_GAP
    local columns = math.max(1, math.ceil(count / NPCFW_PartyUI.ROWS_PER_COLUMN))
    local available = getCore():getScreenWidth() - padding * 2 - NPCFW_PartyUI.BUTTON_SIZE - NPCFW_PartyUI.BUTTON_GAP
    self.visibleColumns = math.min(columns, math.max(1, math.floor((available - slotW - padding * 2) / columnWidth) + 1))
    self.firstColumn = math.max(0, math.min(self.firstColumn or 0, columns - self.visibleColumns))
    self.columnCount = columns
    local prevSlot = nil

    for i, id in ipairs(self.slotOrder) do
        local slot = self.slots[id]
        if slot then
            local column = math.floor((i - 1) / NPCFW_PartyUI.ROWS_PER_COLUMN)
            if (i - 1) % NPCFW_PartyUI.ROWS_PER_COLUMN == 0 then
                slotY, prevSlot = top, nil
            end
            slot.column = column
            slot:setVisible(column >= self.firstColumn and column < self.firstColumn + self.visibleColumns)
            if slot.applyScale then
                slot:applyScale()
            end
            if prevSlot then
                if self:areSlotsLinkedForLayout(prevSlot, slot) then
                    slotY = slotY + NPCFW_PartyUI.LINKED_SLOT_SPACING
                else
                    slotY = slotY + spacing
                end
            end
            if slot ~= self.dragSlot then
                local slotX = padding + (column - self.firstColumn) * columnWidth
                slot:setX(slotX)
                slot:setY(slotY)
            end
            slotY = slotY + slotH
            bottom = math.max(bottom, slotY)
            prevSlot = slot
        end
    end

    if count > 0 then
        self:setHeight(bottom + padding)
    else
        self:setHeight(NPCFW_PartyUI.HANDLE_HEIGHT + slotH + (padding * 2))
    end

    local barW = slotW + (padding * 2) + (self.visibleColumns - 1) * columnWidth
    self:setWidth(barW)
    local clampedX, clampedY = clampDockPosition(self:getWidth(), self:getHeight(), self:getX(), self:getY())
    self:setX(clampedX)
    self:setY(clampedY)
end

function NPCFW_PartyUI:onMouseWheel(delta)
    if self.dragSlot or (self.columnCount or 1) <= (self.visibleColumns or 1) then return false end
    self.firstColumn = math.max(0, math.min((self.firstColumn or 0) + delta, self.columnCount - self.visibleColumns))
    self:calculateLayout()
    self:updatePartyButton()
    return true
end

function NPCFW_PartyUI:isInDockHandle(x, y)
    if #self.slotOrder <= 0 then return false end
    return x >= 0 and y >= 0 and x <= self:getWidth() and y <= NPCFW_PartyUI.HANDLE_HEIGHT
end

function NPCFW_PartyUI:moveDockBy(dx, dy, persist)
    local nextX = self:getX() + (dx or 0)
    local nextY = self:getY() + (dy or 0)
    local clampedX, clampedY = clampDockPosition(self:getWidth(), self:getHeight(), nextX, nextY)
    self:setX(clampedX)
    self:setY(clampedY)
    self:updatePartyButton()
    if persist then
        saveDockPosition(clampedX, clampedY)
    end
end

function NPCFW_PartyUI:onMouseDown(x, y)
    if self:isInDockHandle(x, y) then
        self.dockDragActive = true
        self:setCapture(true)
        return true
    end
    return false
end

function NPCFW_PartyUI:onMouseMove(dx, dy)
    if self.dockDragActive then
        self:moveDockBy(dx, dy, false)
        return true
    end
    return false
end

function NPCFW_PartyUI:onMouseMoveOutside(dx, dy)
    if self.dockDragActive then
        self:moveDockBy(dx, dy, false)
        return true
    end
    return false
end

function NPCFW_PartyUI:finishDockDrag()
    if not self.dockDragActive then return false end
    self.dockDragActive = false
    self:setCapture(false)
    local clampedX, clampedY = clampDockPosition(self:getWidth(), self:getHeight(), self:getX(), self:getY())
    self:setX(clampedX)
    self:setY(clampedY)
    self:updatePartyButton()
    saveDockPosition(clampedX, clampedY)
    return true
end

function NPCFW_PartyUI:onMouseUp(x, y)
    return self:finishDockDrag()
end

function NPCFW_PartyUI:onMouseUpOutside(x, y)
    return self:finishDockDrag()
end

function NPCFW_PartyUI:getSlotId(slot)
    if not slot then return nil end
    for id, current in pairs(self.slots) do
        if current == slot then return normalizeSlotId(id) end
    end
    if slot.isPlayer then return NPCFW_PartyPortrait.PLAYER_SLOT_ID end
    return normalizeSlotId(slot.banditId)
end

function NPCFW_PartyUI:orderWithoutSlot(slotId)
    slotId = normalizeSlotId(slotId)
    local order = {}
    for _, id in ipairs(self.slotOrder) do
        if normalizeSlotId(id) ~= slotId then
            table.insert(order, id)
        end
    end
    return order
end

function NPCFW_PartyUI:moveSlotToIndex(slotId, index)
    if not slotId then return false end
    local order = self:orderWithoutSlot(slotId)
    index = tonumber(index) or (#order + 1)
    if index < 1 then index = 1 end
    if index > #order + 1 then index = #order + 1 end
    table.insert(order, index, slotId)

    local oldKey = table.concat(self.slotOrder, "|")
    local newKey = table.concat(order, "|")
    self.slotOrder = order
    return oldKey ~= newKey
end

local function getIndexInOrder(order, slotId)
    slotId = normalizeSlotId(slotId)
    if not slotId then return nil end
    for i, id in ipairs(order or {}) do
        if normalizeSlotId(id) == slotId then return i end
    end
    return nil
end

function NPCFW_PartyUI:getInsertionIndexForY(slot, centerY)
    local slotId = self:getSlotId(slot)
    local order = self:orderWithoutSlot(slotId)
    local index = #order + 1
    local centerX = slot:getX() + slot:getWidth() / 2
    local columnWidth = NPCFW_PartyPortrait.SLOT_WIDTH + NPCFW_PartyUI.SLOT_SPACING + NPCFW_PartyUI.BUTTON_SIZE + NPCFW_PartyUI.BUTTON_GAP
    local column = (self.firstColumn or 0) + math.max(0, math.floor((centerX - NPCFW_PartyUI.BAR_PADDING) / columnWidth))

    for i, id in ipairs(order) do
        local target = self.slots[id]
        if target then
            local targetCenterY = target:getY() + (target:getHeight() / 2)
            if (target.column or 0) > column or (target.column or 0) == column and centerY < targetCenterY then
                index = i
                break
            end
        end
    end

    return index
end

function NPCFW_PartyUI:getLinkInsertionIndexForTarget(slotId, targetId)
    local order = self:orderWithoutSlot(slotId)
    local targetIndex = getIndexInOrder(order, targetId)
    if not targetIndex then return #order + 1 end
    return targetIndex + 1
end

function NPCFW_PartyUI:isFirstSlotInLinkedRun(order, index)
    local id = order and order[index] or nil
    local slot = id and self.slots[id] or nil
    if not slot then return false end

    local prevSlot = order[index - 1] and self.slots[order[index - 1]] or nil
    if prevSlot and self:areSlotsLinked(prevSlot, slot) then
        return false
    end

    local nextSlot = order[index + 1] and self.slots[order[index + 1]] or nil
    return nextSlot ~= nil and self:areSlotsLinked(slot, nextSlot)
end

function NPCFW_PartyUI:getBisectionLinkTargetId(slot, insertionIndex)
    local slotId = self:getSlotId(slot)
    local order = self:orderWithoutSlot(slotId)
    local beforeId = order[insertionIndex - 1]
    local afterId = order[insertionIndex]
    if not beforeId or not afterId then return nil end

    local beforeSlot = self.slots[beforeId]
    local afterSlot = self.slots[afterId]
    if beforeSlot and afterSlot and self:areSlotsLinked(beforeSlot, afterSlot) then
        return beforeId
    end
    return nil
end

function NPCFW_PartyUI:getNearestDropTargetId(slot, centerY, insertionIndex)
    local slotId = self:getSlotId(slot)
    local order = self:orderWithoutSlot(slotId)
    if #order == 0 then return nil end

    local candidates = { order[insertionIndex - 1], order[insertionIndex] }
    local bestId = nil
    local bestDistance = nil

    for _, id in ipairs(candidates) do
        local target = id and self.slots[id] or nil
        if target then
            local targetCenterY = target:getY() + (target:getHeight() / 2)
            local distance = math.abs(centerY - targetCenterY) + math.abs(slot:getX() - target:getX())
            if not bestDistance or distance < bestDistance then
                bestDistance = distance
                bestId = id
            end
        end
    end

    if bestId then return bestId end

    for _, id in ipairs(order) do
        local target = self.slots[id]
        if target then
            local targetCenterY = target:getY() + (target:getHeight() / 2)
            local distance = math.abs(centerY - targetCenterY) + math.abs(slot:getX() - target:getX())
            if not bestDistance or distance < bestDistance then
                bestDistance = distance
                bestId = id
            end
        end
    end

    return bestId
end

function NPCFW_PartyUI:getSlotRect(slot)
    if not slot then return nil end
    local x = slot:getX()
    local y = slot:getY()
    return {
        x1 = x,
        y1 = y,
        x2 = x + slot:getWidth(),
        y2 = y + slot:getHeight(),
        w = slot:getWidth(),
        h = slot:getHeight()
    }
end

function NPCFW_PartyUI:getCenterZoneLinkDrop(slot)
    local slotId = self:getSlotId(slot)
    local dragged = self:getSlotRect(slot)
    if not dragged then return nil end

    local centerY = dragged.y1 + (dragged.h / 2)
    local bestDrop = nil
    local bestDistance = nil
    local minOverlapW = dragged.w * 0.32
    local topRunMinOverlapW = dragged.w * 0.18
    local order = self:orderWithoutSlot(slotId)

    for index, id in ipairs(order) do
        local target = self.slots[id]
        local rect = self:getSlotRect(target)
        if rect and target:isVisible() then
            local overlapW = math.max(0, math.min(dragged.x2, rect.x2) - math.max(dragged.x1, rect.x1))
            local zoneY = (centerY - rect.y1) / rect.h
            local insertionIndex = nil
            if self:isFirstSlotInLinkedRun(order, index)
                    and overlapW >= topRunMinOverlapW
                    and zoneY >= -0.2
                    and zoneY <= 0.85 then
                insertionIndex = index
            elseif overlapW >= minOverlapW and zoneY >= 0.15 and zoneY <= 0.85 then
                insertionIndex = index + 1
            end

            if insertionIndex then
                local distance = math.abs(centerY - (rect.y1 + (rect.h / 2)))
                if not bestDistance or distance < bestDistance then
                    bestDistance = distance
                    bestDrop = {
                        targetId = id,
                        insertionIndex = insertionIndex
                    }
                end
            end
        end
    end

    return bestDrop
end

function NPCFW_PartyUI:getCenterZoneLinkTargetId(slot)
    local drop = self:getCenterZoneLinkDrop(slot)
    return drop and drop.targetId or nil
end

function NPCFW_PartyUI:evaluatePortraitDrop(slot, totalX, totalY)
    local centerX = slot:getX() + (slot:getWidth() / 2)
    local centerY = slot:getY() + (slot:getHeight() / 2)
    local slotId = self:getSlotId(slot)
    local insertionIndex = self:getInsertionIndexForY(slot, centerY)
    local targetId = self:getNearestDropTargetId(slot, centerY, insertionIndex)
    local bisectionTargetId = self:getBisectionLinkTargetId(slot, insertionIndex)
    local linkDrop = self:getCenterZoneLinkDrop(slot)

    local dockLeft = NPCFW_PartyUI.BAR_PADDING
    local dockRight = self:getWidth() - NPCFW_PartyUI.BAR_PADDING
    local margin = NPCFW_PartyUI.UNLINK_DRAG_THRESHOLD

    local action = NPCFW_PartyUI.DRAG_ACTION_REORDER
    if centerX < (dockLeft - margin) or centerX > (dockRight + margin) then
        action = NPCFW_PartyUI.DRAG_ACTION_UNLINK
    elseif linkDrop and linkDrop.targetId then
        action = NPCFW_PartyUI.DRAG_ACTION_LINK
        targetId = linkDrop.targetId
        insertionIndex = linkDrop.insertionIndex
    elseif bisectionTargetId then
        action = NPCFW_PartyUI.DRAG_ACTION_LINK
        targetId = bisectionTargetId
    end

    if action == NPCFW_PartyUI.DRAG_ACTION_LINK and targetId then
        local normalizedTargetId = normalizeSlotId(targetId)
        local targetSlot = self.slots[normalizedTargetId] or self.slots[targetId]
        if targetSlot and self:areSlotsLinked(slot, targetSlot) then
            action = NPCFW_PartyUI.DRAG_ACTION_REORDER
        end
    end

    return {
        action = action,
        insertionIndex = insertionIndex,
        targetId = targetId
    }
end

function NPCFW_PartyUI:beginPortraitDrag(slot)
    self.dragSlot = slot
    self.dragOriginOrder = copyArray(self.slotOrder)
    self.dragAction = nil
    self.dragDropTargetId = nil
    self.dragPreviewIndex = nil
end

function NPCFW_PartyUI:updatePortraitDrag(slot, totalX, totalY)
    self:clearDragVisualOffsets()
    if self.dragSlot ~= slot then
        self:beginPortraitDrag(slot)
    end

    local drop = self:evaluatePortraitDrop(slot, totalX, totalY)
    self.dragAction = drop.action
    self.dragDropTargetId = drop.targetId
    self.dragPreviewIndex = drop.insertionIndex

    if drop.action == NPCFW_PartyUI.DRAG_ACTION_UNLINK then
        self.slotOrder = copyArray(self.dragOriginOrder or self.slotOrder)
    else
        self:moveSlotToIndex(self:getSlotId(slot), drop.insertionIndex)
    end
    self:calculateLayout()
end

function NPCFW_PartyUI:linkPortraitSlotTo(slot, targetSlot)
    if not slot or not targetSlot or slot == targetSlot then return false end
    if not slot.memberData or not targetSlot.memberData then return false end
    local character = slot.memberData.character
    local target = targetSlot.memberData.character
    if not character or not target or character == target then return false end

    if npcfwLinkPartyMemberToTarget then
        local ok, result = pcall(function() return npcfwLinkPartyMemberToTarget(character, target) end)
        return ok and result == true
    end

    if npcfwTogglePartyLinkBetween then
        if self:areSlotsLinked(slot, targetSlot) then return true end
        local ok, result = pcall(function() return npcfwTogglePartyLinkBetween(character, target) end)
        return ok and result == true
    end

    return false
end

function NPCFW_PartyUI:unlinkPortraitSlot(slot)
    if not slot or not slot.memberData or not slot.memberData.character then return false end
    local character = slot.memberData.character

    if npcfwUnlinkPartyMemberFromGroup then
        local ok, result = pcall(function() return npcfwUnlinkPartyMemberFromGroup(character) end)
        return ok and result == true
    end

    if not slot.isPlayer and npcfwUnlinkPartyMember then
        local ok, result = pcall(function() return npcfwUnlinkPartyMember(slot.banditId or character) end)
        return ok and result == true
    end

    return false
end

function NPCFW_PartyUI:finishPortraitDrag(slot, totalX, totalY, cancelled)
    self:clearDragVisualOffsets()
    local drop = not cancelled and self:evaluatePortraitDrop(slot, totalX, totalY)
    local slotId = self:getSlotId(slot)
    local linkChanged = false

    if cancelled then
        self.slotOrder = copyArray(self.dragOriginOrder or self.slotOrder)
    elseif drop.action == NPCFW_PartyUI.DRAG_ACTION_UNLINK then
        self.slotOrder = copyArray(self.dragOriginOrder or self.slotOrder)
        linkChanged = self:unlinkPortraitSlot(slot)
    else
        self:moveSlotToIndex(slotId, drop.insertionIndex)
        if drop.action == NPCFW_PartyUI.DRAG_ACTION_LINK and drop.targetId then
            linkChanged = self:linkPortraitSlotTo(slot, self.slots[drop.targetId])
            self.slotOrder = normalizeLinkedSlotOrder(self.slotOrder)
        end
    end

    if linkChanged then
        for _, id in ipairs(self.slotOrder) do
            local current = self.slots[id]
            if current then current.linkGroupId = getPartyLinkGroupIdForSlot(id) end
        end
    end

    self.dragSlot = nil
    self.dragOriginOrder = nil
    self.dragAction = nil
    self.dragDropTargetId = nil
    self.dragPreviewIndex = nil

    saveSlotOrder(self.slotOrder)
    self.lastSlotCount = #self.slotOrder
    self.lastSlotKey = makeSlotLayoutKey(self.slotOrder, self.slots)
    self:calculateLayout()
    self:updatePartyButton()

    if linkChanged then
        NPCFW_PartyUI.ClearSelection()
        if npcfwSyncPartyLinksToActiveLeader then
            pcall(function() npcfwSyncPartyLinksToActiveLeader() end)
        end
        if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.RefreshOpen then
            pcall(function() NPCFW_PartyInventoryUI.RefreshOpen() end)
        end
    end

    return true
end

function NPCFW_PartyUI:clearDragVisualOffsets()
    if not self.dragVisualBasePositions then return end
    for id, position in pairs(self.dragVisualBasePositions) do
        local slot = position and position.slot or self.slots[id]
        if slot and position then
            slot:setX(position.x)
            slot:setY(position.y)
        end
    end
    self.dragVisualBasePositions = nil
end

function NPCFW_PartyUI:rememberDragVisualBase(slotId, slot)
    if not slotId or not slot then return end
    self.dragVisualBasePositions = self.dragVisualBasePositions or {}
    if not self.dragVisualBasePositions[slotId] then
        self.dragVisualBasePositions[slotId] = {slot = slot, x = slot:getX(), y = slot:getY()}
    end
end

function NPCFW_PartyUI:getSlotCenter(slot)
    if not slot then return nil end
    return {
        x = slot:getX() + (slot:getWidth() / 2),
        y = slot:getY() + (slot:getHeight() / 2)
    }
end

function NPCFW_PartyUI:applyDragVisualOffsets()
    self:clearDragVisualOffsets()
    local slot = self.dragSlot
    if not slot or self.dragAction == NPCFW_PartyUI.DRAG_ACTION_UNLINK then return end

    local slotId = self:getSlotId(slot)
    local order = self.dragOriginOrder or self.slotOrder
    local index = getIndexInOrder(order, slotId)
    if not index then return end

    local maxDistance = slot:getHeight() + NPCFW_PartyUI.CHAIN_PULL_EXTRA

    local function pullDirection(direction)
        local pullerSlot = slot
        local pullerCenter = self:getSlotCenter(pullerSlot)
        local i = index + direction
        while pullerSlot and pullerCenter and order[i] do
            local partnerId = normalizeSlotId(order[i])
            local partner = self.slots[partnerId] or self.slots[order[i]]
            if not partner or partner.column ~= pullerSlot.column or not self:areSlotsLinked(pullerSlot, partner) then break end

            local center = self:getSlotCenter(partner)
            if not center then break end

            local dx = center.x - pullerCenter.x
            local dy = center.y - pullerCenter.y
            local distance = math.sqrt((dx * dx) + (dy * dy))
            if distance <= maxDistance or distance <= 1 then break end

            local ux = dx / distance
            local uy = dy / distance
            local targetCenterX = pullerCenter.x + (ux * maxDistance)
            local targetCenterY = pullerCenter.y + (uy * maxDistance)
            local offsetX = targetCenterX - center.x
            local offsetY = targetCenterY - center.y

            self:rememberDragVisualBase(partnerId, partner)
            partner:setX(math.floor(partner:getX() + offsetX + 0.5))
            partner:setY(math.floor(partner:getY() + offsetY + 0.5))

            pullerSlot = partner
            pullerCenter = self:getSlotCenter(partner)
            i = i + direction
        end
    end

    pullDirection(-1)
    pullDirection(1)
end

function NPCFW_PartyUI:prerender()
    if #self.slotOrder > 0 then
        self:drawRect(0, 0, self.width, self.height, 0.4, 0.05, 0.05, 0.08)
        self:drawRectBorder(0, 0, self.width, self.height, 0.6, 0.25, 0.25, 0.3)

        local handleH = NPCFW_PartyUI.HANDLE_HEIGHT
        local handleAlpha = self.dockDragActive and 0.82 or 0.62
        self:drawRect(0, 0, self.width, handleH, handleAlpha, 0.08, 0.08, 0.09)
        self:drawRectBorder(0, 0, self.width, handleH, 0.65, 0.42, 0.42, 0.42)

        local gripW = math.max(NPCFW_UIScale.px(26), math.floor(self.width * 0.34))
        local gripX = math.floor((self.width - gripW) / 2)
        local gripGap = math.max(3, NPCFW_UIScale.px(4))
        local gripY = math.floor((handleH - (gripGap * 2)) / 2)
        for i = 0, 2 do
            self:drawRect(gripX, gripY + (i * gripGap), gripW, 1, 0.7, 0.75, 0.75, 0.75)
        end
        if (self.columnCount or 1) > (self.visibleColumns or 1) then
            self:drawText(getText("IGUI_NPCFW_PartyUI_ScrollColumns"), NPCFW_PartyUI.BAR_PADDING, 1, 1, 1, 1, 1, UIFont.Small)
        end

        self:applyDragVisualOffsets()
        if not self.dragSlot then self:drawLinkedConnectors() end
        self:renderDragChain()
    end
end

function NPCFW_PartyUI:areSlotsLinked(leftSlot, rightSlot)
    if not leftSlot or not rightSlot then return false end
    local leftGroup = leftSlot.linkGroupId
    local rightGroup = rightSlot.linkGroupId
    return leftGroup ~= nil and rightGroup ~= nil and leftGroup == rightGroup
end

function NPCFW_PartyUI:drawLinkedConnectors()
    for index = 2, #self.slotOrder do
        local upper = self.slots[self.slotOrder[index - 1]]
        local lower = self.slots[self.slotOrder[index]]
        if upper and lower and upper:isVisible() and lower:isVisible()
                and upper.column == lower.column and self:areSlotsLinked(upper, lower) then
            self:drawChainBetweenSlots(upper, lower, CHAIN_COLOR)
        end
    end
end

function NPCFW_PartyUI:areSlotsLinkedForLayout(leftSlot, rightSlot)
    if self:areSlotsLinked(leftSlot, rightSlot) then return true end
    if self.dragAction ~= NPCFW_PartyUI.DRAG_ACTION_LINK or not self.dragSlot or not self.dragDropTargetId then
        return false
    end

    local target = self.slots[self.dragDropTargetId]
    if not target then return false end

    if leftSlot == self.dragSlot then
        return rightSlot == target or self:areSlotsLinked(rightSlot, target)
    elseif rightSlot == self.dragSlot then
        return leftSlot == target or self:areSlotsLinked(leftSlot, target)
    end

    return false
end

local function drawChainLine(ui, x1, y1, x2, y2, color, width)
    width = math.max(1, width or 1)
    if ui.javaObject and ui.javaObject.DrawLine then
        ui.javaObject:DrawLine(nil, x1, y1, x2, y2, width, color.r, color.g, color.b, color.a)
    elseif ui.DrawLine then
        ui:DrawLine(nil, x1, y1, x2, y2, width, color.r, color.g, color.b, color.a)
    elseif ui.drawLine2 then
        ui:drawLine2(x1, y1, x2, y2, color.a, color.r, color.g, color.b)
    end
end

local function slotEdgeDistance(slot, ux, uy)
    local xDistance = math.abs(ux) > 0.0001 and slot:getWidth() / (2 * math.abs(ux)) or math.huge
    local yDistance = math.abs(uy) > 0.0001 and slot:getHeight() / (2 * math.abs(uy)) or math.huge
    return math.min(xDistance, yDistance)
end

function NPCFW_PartyUI:drawRoundedLinkedConnector(x, y, ux, uy, color)
    local axialRadius = math.max(2, NPCFW_PartyUI.LINKED_SLOT_SPACING * 0.4)
    local lateralRadius = math.max(2, NPCFW_UIScale.partyPx(3))
    local width = math.max(1, NPCFW_UIScale.partyPx(1.5))
    local previousX, previousY
    for segment = 0, 12 do
        local angle = segment * math.pi / 6
        local axial = math.cos(angle) * axialRadius
        local lateral = math.sin(angle) * lateralRadius
        local pointX = x + ux * axial - uy * lateral
        local pointY = y + uy * axial + ux * lateral
        if previousX then
            drawChainLine(self, previousX, previousY, pointX, pointY, color, width)
        end
        previousX, previousY = pointX, pointY
    end
end

function NPCFW_PartyUI:drawChainBetweenSlots(first, second, color)
    local x1 = first:getX() + first:getWidth() / 2
    local y1 = first:getY() + first:getHeight() / 2
    local x2 = second:getX() + second:getWidth() / 2
    local y2 = second:getY() + second:getHeight() / 2
    local dx = x2 - x1
    local dy = y2 - y1
    local len = math.sqrt((dx * dx) + (dy * dy))
    if len < 2 then return end

    local ux = dx / len
    local uy = dy / len
    local firstEdge = slotEdgeDistance(first, ux, uy)
    local secondEdge = slotEdgeDistance(second, ux, uy)
    if len <= firstEdge + secondEdge then return end

    local halfHeight = math.max(12, NPCFW_UIScale.partyPx(17)) * 0.7
    local inset = math.max(0, halfHeight - NPCFW_PartyUI.LINKED_SLOT_SPACING / 2)
    local startDistance = firstEdge - inset
    local endDistance = len - secondEdge + inset
    local startX = x1 + ux * startDistance
    local startY = y1 + uy * startDistance
    local endX = x1 + ux * endDistance
    local endY = y1 + uy * endDistance
    local centerDistance = (startDistance + endDistance) / 2
    local centerX = x1 + ux * centerDistance
    local centerY = y1 + uy * centerDistance

    drawChainLine(self, startX, startY, endX, endY, color,
        math.max(1, NPCFW_UIScale.partyPx(2)))
    self:drawRoundedLinkedConnector(centerX, centerY, ux, uy, color)
end

function NPCFW_PartyUI:renderDragChain()
    if not self.dragSlot then return end
    if self.dragAction == NPCFW_PartyUI.DRAG_ACTION_UNLINK then return end

    local centerX = self.dragSlot:getX() + self.dragSlot:getWidth() / 2
    local dockLeft = NPCFW_PartyUI.BAR_PADDING
    local dockRight = self:getWidth() - NPCFW_PartyUI.BAR_PADDING
    local outside = math.max(dockLeft - centerX, centerX - dockRight, 0)
    local fadeLength = math.max(1, NPCFW_UIScale.partyPx(36))
    local fade = math.min(1, (NPCFW_PartyUI.UNLINK_DRAG_THRESHOLD - outside) / fadeLength)
    if fade <= 0 then return end
    local color = {r=CHAIN_COLOR.r, g=CHAIN_COLOR.g, b=CHAIN_COLOR.b, a=CHAIN_COLOR.a * fade}
    local order = self.dragOriginOrder or self.slotOrder
    for i = 2, #order do
        local leftId = normalizeSlotId(order[i - 1])
        local rightId = normalizeSlotId(order[i])
        local left = self.slots[leftId] or self.slots[order[i - 1]]
        local right = self.slots[rightId] or self.slots[order[i]]
        if left and right and left:isVisible() and right:isVisible()
                and left.column == right.column and self:areSlotsLinked(left, right) then
            self:drawChainBetweenSlots(left, right, color)
        end
    end
end

function NPCFW_PartyUI:render()
    ISPanel.render(self)
    self:clearDragVisualOffsets()
end

local function loadFirstTexture(paths)
    for _, path in ipairs(paths or {}) do
        local texture = getTexture(path)
        if texture then return texture end
    end
    return nil
end

function NPCFW_PartyUI.GetPartyControlIconTexture()
    return loadFirstTexture({
        "media/inventory/Item_RadioBlack.png",
        "Item_RadioBlack"
    })
end

function NPCFW_PartyUI.RefreshPartyControlIcon(button)
    button = button or NPCFW_PartyUI.button
    if not button then return end

    local radioTexture = NPCFW_PartyUI.GetPartyControlIconTexture()
    if radioTexture then
        button.title = ""
        button:setImage(radioTexture)
        button:forceImageSize(NPCFW_PartyUI.BUTTON_SIZE - NPCFW_UIScale.partyPx(7), NPCFW_PartyUI.BUTTON_SIZE - NPCFW_UIScale.partyPx(7))
    else
        pcall(function() button:setImage(nil) end)
        button.title = getText("IGUI_NPCFW_PartyUI_R")
    end
end

function NPCFW_PartyUI.Create()
    NPCFW_PartyUI.RefreshScale()
    NPCFW_PartyUI.DestroyChatButtons()
    if NPCFW_PartyUI.instance then
        NPCFW_PartyUI.instance:removeFromUIManager()
        NPCFW_PartyUI.instance = nil
    end
    if NPCFW_PartyUI.button then
        NPCFW_PartyUI.button:removeFromUIManager()
        NPCFW_PartyUI.button = nil
    end
    if NPCFW_PartyUI.inventoryButton then
        NPCFW_PartyUI.inventoryButton:removeFromUIManager()
        NPCFW_PartyUI.inventoryButton = nil
    end

    local bar = NPCFW_PartyUI:new()
    bar:initialise()
    bar:instantiate()
    bar:addToUIManager()
    bar:setVisible(false)

    NPCFW_PartyUI.instance = bar

    -- Standalone button: children outside the bar do not receive clicks.
    local btn = ISButton:new(0, 0, NPCFW_PartyUI.BUTTON_SIZE, NPCFW_PartyUI.BUTTON_SIZE,
        "", NPCFW_PartyUI, NPCFW_PartyUI.onPartyButtonClick)
    btn:initialise()
    btn:instantiate()
    btn.borderColor = {r=0.4, g=0.7, b=1.0, a=1.0}
    btn.backgroundColor = {r=0.08, g=0.10, b=0.16, a=0.9}
    btn.backgroundColorMouseOver = {r=0.15, g=0.25, b=0.4, a=0.95}
    NPCFW_PartyUI.RefreshPartyControlIcon(btn)
    btn:setTooltip(getText("IGUI_NPCFW_PartyUI_PartyControl"))
    btn:addToUIManager()
    btn:setVisible(false)
    NPCFW_PartyUI.button = btn

    local invBtn = ISButton:new(0, 0, NPCFW_PartyUI.BUTTON_SIZE, NPCFW_PartyUI.BUTTON_SIZE,
        "", nil, NPCFW_PartyUI.onInventoryButtonClick)
    invBtn:initialise()
    invBtn:instantiate()
    invBtn.borderColor = {r=0.45, g=0.85, b=0.55, a=1.0}
    invBtn.backgroundColor = {r=0.08, g=0.13, b=0.09, a=0.9}
    invBtn.backgroundColorMouseOver = {r=0.16, g=0.30, b=0.18, a=0.95}
    invBtn:setImage(getTexture("media/ui/Icon_InventoryBasic.png"))
    invBtn:forceImageSize(NPCFW_PartyUI.BUTTON_SIZE - NPCFW_UIScale.partyPx(6), NPCFW_PartyUI.BUTTON_SIZE - NPCFW_UIScale.partyPx(6))
    invBtn:setTooltip(getText("IGUI_NPCFW_PartyUI_PartyInventory"))
    invBtn:addToUIManager()
    invBtn:setVisible(false)
    NPCFW_PartyUI.inventoryButton = invBtn

    return bar
end

function NPCFW_PartyUI.onPartyButtonClick(target, button)
    if not NPCFW_PartyRadial then
        pcall(function() require "NPCFW_PartyRadial" end)
    end
    if NPCFW_PartyRadial and NPCFW_PartyRadial.ShowFromButton then
        NPCFW_PartyRadial.ShowFromButton()
    elseif NPCFW_PartyRadial and NPCFW_PartyRadial.Show then
        NPCFW_PartyRadial.Show()
    end
end

function NPCFW_PartyUI.onInventoryButtonClick(target, button)
    if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.Toggle then
        NPCFW_PartyInventoryUI.Toggle()
    end
end

function NPCFW_PartyUI.RefreshNow(forceLayout)
    if not NPCFW_PartyUI.instance then return end
    NPCFW_PartyUI.RefreshScale()
    if forceLayout then
        NPCFW_PartyUI.instance.lastSlotCount = -1
        NPCFW_PartyUI.instance.lastSlotKey = ""
    end
    NPCFW_PartyUI.instance.updateTickCounter = 0
    NPCFW_PartyUI.instance:refreshSlots()
    if forceLayout then
        NPCFW_PartyUI.instance:calculateLayout()
    end
    NPCFW_PartyUI.instance:cleanupSelection()
    NPCFW_PartyUI.instance:updatePartyButton()
    if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.RefreshOpen then
        pcall(function() NPCFW_PartyInventoryUI.RefreshOpen() end)
    end
end

-- Vanilla stores one death panel per player slot, without a character ID.
local pendingDeath

local function clearTransferredDeath()
    if not pendingDeath then return end
    local current = getSpecificPlayer(0)
    if current ~= pendingDeath.successor or not isLivingCharacter(current)
            or isLivingCharacter(pendingDeath.deceased) then
        pendingDeath = nil
        return
    end
    local panels = ISPostDeathUI and ISPostDeathUI.instance
    local panel = panels and panels[0]
    if panel then
        pendingDeath = nil
        pcall(function()
            panel:setVisible(false)
            panel:removeFromUIManager()
            panels[0] = nil
        end)
    end
end

local function transferredDeath(deceased, successor)
    pendingDeath = { deceased = deceased, successor = successor, ticks = 120 }
    clearTransferredDeath()
end

function NPCFW_PartyUI.OnGameStart()
    pendingDeath = nil
    if isServer() then return end

    local ticksToWait = 100
    local tickCount = 0

    local function delayedCreate()
        tickCount = tickCount + 1
        if tickCount >= ticksToWait then
            NPCFW_PartyUI.Create()
        Events.OnTick.Remove(delayedCreate)
        end
    end

    Events.OnTick.Add(delayedCreate)
end

local function tryReturnToOriginalAfterDeath(player)
    if not (npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer and npcfwUnpossess) then
        return false
    end

    local okOriginal, original = pcall(function() return npcfwGetOriginalPlayer() end)
    if not okOriginal or not original or original == player or not isLivingCharacter(original) then
        return false
    end

    local okUnpossess = pcall(function() npcfwUnpossess() end)
    if not okUnpossess or getSpecificPlayer(0) ~= original then return false end

    NPCFW_PartyUI.ClearSelection()
    if NPCFW_RebindUI then pcall(function() NPCFW_RebindUI(0) end) end
    NPCFW_PartyUI.RefreshNow()
    transferredDeath(player, original)
    return true
end

function NPCFW_PartyUI.OnPlayerDeath(player)
    if player ~= getSpecificPlayer(0) then return end
    pendingDeath = nil
    -- Transfer control before vanilla opens the death screen.
    if tryReturnToOriginalAfterDeath(player) then
        return
    end

    local successor = nil
    local ids = getPartyIds()
    for _, id in ipairs(ids) do
        local ok, npc = pcall(function() return npcfwGetNPC(id) end)
        if ok and npc and npc ~= player and isLivingCharacter(npc)
                and npcfwIsActivePartyMember and npcfwIsActivePartyMember(npc) then
            successor = npc
            break
        end
    end

    if successor and npcfwTransferControl then
        local ok, transferred = pcall(function() return npcfwTransferControl(successor) end)
        if ok and transferred == true then
            NPCFW_PartyUI.ClearSelection()

            if NPCFW_RebindUI then
                pcall(function() NPCFW_RebindUI(0) end)
            end
            NPCFW_PartyUI.RefreshNow()

            -- The death panel may appear a few ticks late.
            transferredDeath(player, successor)

            return
        end
    end

    if NPCFW_PartyUI.instance then
        NPCFW_PartyUI.instance:setVisible(false)
    end
    for _, chatBtn in pairs(NPCFW_PartyUI.chatButtons) do
        chatBtn:setVisible(false)
    end
end

function NPCFW_PartyUI.OnTickSuppressDeath()
    local controlled = getSpecificPlayer(0)
    local playerData = getPlayerData and getPlayerData(0)
    local info = playerData and playerData.characterInfo
    local displayed = info and info.charScreen and info.charScreen.char
    if controlled and (not playerData or displayed and controlled ~= displayed)
            and isLivingCharacter(controlled) and NPCFW_RebindUI then
        local displayedWasDead = displayed and not isLivingCharacter(displayed)
        local ok = pcall(NPCFW_RebindUI, 0)
        playerData = getPlayerData(0)
        info = playerData and playerData.characterInfo
        if ok and info and info.charScreen and info.charScreen.char == controlled then
            NPCFW_PartyUI.ClearSelection()
            NPCFW_PartyUI.RefreshNow()
            if displayedWasDead then transferredDeath(displayed, controlled) end
        end
    end
    if pendingDeath then
        pendingDeath.ticks = pendingDeath.ticks - 1
        clearTransferredDeath()
        if pendingDeath and pendingDeath.ticks <= 0 then pendingDeath = nil end
    end
end

function NPCFW_PartyUI.OnResolutionChange(oldW, oldH, newW, newH)
    NPCFW_PartyUI.RefreshScale()
    if NPCFW_PartyUI.instance then
        NPCFW_PartyUI.Create()
    end
    if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.RefreshOpen then
        pcall(function() NPCFW_PartyInventoryUI.RefreshOpen() end)
    end
end

Events.OnGameStart.Add(NPCFW_PartyUI.OnGameStart)
Events.OnPlayerDeath.Add(NPCFW_PartyUI.OnPlayerDeath)
Events.OnResolutionChange.Add(NPCFW_PartyUI.OnResolutionChange)
Events.OnTick.Add(NPCFW_PartyUI.OnTickSuppressDeath)
