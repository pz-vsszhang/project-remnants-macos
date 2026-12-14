require "NPCFW_PartyCommands"
require "NPCFW_ModOptions"
require "NPCFW_UIScale"
require "ISUI/ISLabel"
require "Vehicles/ISUI/ISVehicleMenu"
require "ISUI/Animal/ISAnimalContextMenu"

NPCFW_PartyRadial = NPCFW_PartyRadial or {}

local STATES = {}
local PLAYER_NUM = 0

local ICON_BREAK = getTexture("media/ui/emotes/sit_on.png")
local ICON_GET_UP = getTexture("media/ui/emotes/sit_off.png")
local ICON_RELOAD = getTexture("media/ui/FirearmRadial_BulletsIntoFirearm.png")
local ICON_AGGRESSIVE = getTexture("media/ui/emotes/fire.png")
local ICON_DEFENSIVE = getTexture("media/ui/emotes/stop.png")
local ICON_PASSIVE = getTexture("media/ui/emotes/ceasefire.png")
local ICON_MIXED = getTexture("media/ui/emotes/undecided.png")
local ICON_MELEE = getTexture("Item_BaseballBat")
    or getTexture("media/ui/emotes/thumbsdown.png")
local ICON_RANGED = getTexture("Item_HandGun3")
    or getTexture("media/ui/FirearmRadial_InsertMagazine.png")
local ICON_LOOT = NPCFW_PartyCommands.LootIcon()
    or getTexture("media/ui/Search_Icon_On.png")
local ICON_CQB_ON = getTexture("media/ui/emotes/crouch_on.png")
local ICON_CQB_OFF = getTexture("media/ui/emotes/crouch_off.png")
local ICON_BACK = getTexture("media/ui/emotes/back.png")
local VALUE_LABELS = {
    SINGLE_FILE = getText("IGUI_NPCFW_PartyRadial_Formation_SINGLE_FILE"),
    STAGGERED = getText("IGUI_NPCFW_PartyRadial_Formation_STAGGERED"),
    WEDGE = getText("IGUI_NPCFW_PartyRadial_Formation_WEDGE"),
    TWO_COLUMNS = getText("IGUI_NPCFW_PartyRadial_Formation_TWO_COLUMNS"),
    aggressive = getText("IGUI_NPCFW_PartyRadial_Aggressive"),
    defensive = getText("IGUI_NPCFW_PartyRadial_Defensive"),
    passive = getText("IGUI_NPCFW_PartyRadial_Passive"),
    melee = getText("IGUI_NPCFW_PartyRadial_Melee"),
    ranged = getText("IGUI_NPCFW_PartyRadial_Ranged"),
    on = getText("IGUI_NPCFW_PartyRadial_On"),
    off = getText("IGUI_NPCFW_PartyRadial_Off"),
    mixed = getText("IGUI_NPCFW_PartyRadial_Mixed"),
}

local function stateFor(playerNum)
    local state = STATES[playerNum]
    if not state then
        state = {
            playerNum = playerNum,
            owned = false,
            openedByKey = false,
            pendingOpen = nil,
            snapshot = nil,
            statusLabel = nil,
            view = "root",
        }
        STATES[playerNum] = state
    end
    return state
end

local function player(playerNum)
    return getSpecificPlayer(playerNum or PLAYER_NUM)
end

local function halo(text, r, g, b)
    local character = player(PLAYER_NUM)
    if character and character.setHaloNote then
        character:setHaloNote(text, r or 255, g or 180, b or 120, 220)
    end
end

local function isPaused()
    local controls = UIManager.getSpeedControls()
    return controls and controls:getCurrentGameSpeed() == 0
end

local function radialMode()
    if NPCFW_ModOptions and NPCFW_ModOptions.GetPartyRadialModeKey then
        return NPCFW_ModOptions.GetPartyRadialModeKey()
    end
    return "hold"
end

local function radialKey()
    if NPCFW_ModOptions and NPCFW_ModOptions.GetPartyRadialKey then
        return NPCFW_ModOptions.GetPartyRadialKey()
    end
    return Keyboard.KEY_PERIOD
end

local function matchesKey(inputKey)
    local bound = tonumber(radialKey()) or Keyboard.KEY_NONE
    return bound ~= Keyboard.KEY_NONE and inputKey == bound
end

local function removeStatus(state)
    if state and state.statusLabel then
        state.statusLabel:removeFromUIManager()
        state.statusLabel = nil
    end
end

local function commandBelongsTo(state, command)
    return command and command[1] and command[2] == state
end

local function ownsVisibleMenu(state)
    if not state or not state.owned then return false end
    local menu = getPlayerRadialMenu(state.playerNum)
    if not menu or not menu:isReallyVisible() then return false end
    for index = 1, #menu.slices do
        if commandBelongsTo(state, menu:getSliceCommand(index)) then
            return true
        end
    end
    return false
end

local function closeOwned(state, closeVisible)
    if not state or not state.owned then return false end
    local menu = getPlayerRadialMenu(state.playerNum)
    if closeVisible ~= false and ownsVisibleMenu(state) then
        menu:undisplay()
    end
    removeStatus(state)
    state.owned = false
    state.openedByKey = false
    state.pendingOpen = nil
    state.snapshot = nil
    state.view = "root"
    return true
end

local function addStatus(state)
    removeStatus(state)
    if not state or not state.snapshot then return end
    local text = NPCFW_PartyCommands.TargetLabel(state.snapshot)
    local height = getTextManager():getFontHeight(NPCFW_UIScale.fontSmall()) + NPCFW_UIScale.px(4)
    local label = ISLabel:new(0, 0, height, text,
        0.86, 0.92, 1.0, 1.0, UIFont.Small, true)
    label:initialise()
    label:instantiate()
    local screenX = getPlayerScreenLeft(state.playerNum)
        + getPlayerScreenWidth(state.playerNum) / 2
    local screenY = getPlayerScreenTop(state.playerNum)
        + getPlayerScreenHeight(state.playerNum) / 2
    local menu = getPlayerRadialMenu(state.playerNum)
    local innerRadius = menu and menu.innerRadius or NPCFW_UIScale.px(100)
    label:setX(screenX - label:getWidth() / 2)
    label:setY(screenY - innerRadius * 0.58 - height / 2)
    label:addToUIManager()
    state.statusLabel = label
end

local function display(state)
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:center()
    menu:addToUIManager()
    state.owned = true
    addStatus(state)
end

local function titleCase(value)
    value = tostring(value or "")
    if value == "" then return value end
    if VALUE_LABELS[value] then return VALUE_LABELS[value] end
    return string.upper(string.sub(value, 1, 1)) .. string.sub(value, 2)
end

local function stanceIcon(stance)
    if stance == "aggressive" then return ICON_AGGRESSIVE end
    if stance == "passive" then return ICON_PASSIVE end
    if stance == "defensive" then return ICON_DEFENSIVE end
    return ICON_MIXED
end

local function roeIcon(roe)
    if roe == "melee" then return ICON_MELEE end
    if roe == "ranged" then return ICON_RANGED end
    return ICON_MIXED
end

local fillRoot

local FORMATIONS = { "SINGLE_FILE", "STAGGERED", "WEDGE", "TWO_COLUMNS" }
local function formationLabel(value)
    return VALUE_LABELS[value] or VALUE_LABELS.SINGLE_FILE
end
local function formationIcon(value)
    return getTexture("media/ui/NPCFW_Formation_" .. value .. ".png")
end
local function applyFormation(state, snapshot, value)
    closeOwned(state, false)
    NPCFW_PartyCommands.SetFormation(snapshot, value)
end
local function fillFormation(state)
    if not state or not state.owned then return end
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:clear()
    state.view = "formation"
    local current = NPCFW_PartyCommands.GetFormation(state.snapshot)
    for _, value in ipairs(FORMATIONS) do
        menu:addSlice((current == value and "> " or "") .. formationLabel(value)
                .. "\n" .. getText("IGUI_NPCFW_PartyRadial_Formation_Group"),
            formationIcon(value), applyFormation, state, state.snapshot, value)
    end
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Back"), ICON_BACK, fillRoot, state)
    display(state)
end

local function runBreak(state, snapshot)
    closeOwned(state, false)
    NPCFW_PartyCommands.ToggleBreak(snapshot)
end

local function runReload(state, snapshot)
    closeOwned(state, false)
    NPCFW_PartyCommands.Reload(snapshot)
end

local function runCQB(state, snapshot)
    closeOwned(state, false)
    NPCFW_PartyCommands.ToggleCQB(snapshot)
end

local function runLoot(state, snapshot, filterId)
    closeOwned(state, false)
    NPCFW_PartyCommands.LootBuilding(snapshot, filterId)
end

local function stopLoot(state, snapshot)
    closeOwned(state, false)
    NPCFW_PartyCommands.StopLooting(snapshot)
end

local function applyStance(state, snapshot, stance)
    closeOwned(state, false)
    NPCFW_PartyCommands.SetStance(snapshot, stance)
end

local function applyROE(state, snapshot, roe)
    closeOwned(state, false)
    NPCFW_PartyCommands.SetROE(snapshot, roe)
end

local function fillStance(state)
    if not state or not state.owned then return end
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:clear()
    state.view = "stance"
    local current = NPCFW_PartyCommands.AggregateStance(state.snapshot)
    local function label(value)
        return (current == value and "> " or "") .. titleCase(value)
    end
    menu:addSlice(label("aggressive"), ICON_AGGRESSIVE,
        applyStance, state, state.snapshot, "aggressive")
    menu:addSlice(label("defensive"), ICON_DEFENSIVE,
        applyStance, state, state.snapshot, "defensive")
    menu:addSlice(label("passive"), ICON_PASSIVE,
        applyStance, state, state.snapshot, "passive")
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Back"), ICON_BACK, fillRoot, state)
    display(state)
end

local function fillROE(state)
    if not state or not state.owned then return end
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:clear()
    state.view = "roe"
    local current = NPCFW_PartyCommands.AggregateROE(state.snapshot)
    local function label(value)
        return (current == value and "> " or "") .. titleCase(value)
    end
    menu:addSlice(label("melee"), ICON_MELEE,
        applyROE, state, state.snapshot, "melee")
    menu:addSlice(label("ranged"), ICON_RANGED,
        applyROE, state, state.snapshot, "ranged")
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Back"), ICON_BACK, fillRoot, state)
    display(state)
end

local function fillLoot(state)
    if not state or not state.owned then return end
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:clear()
    state.view = "loot"
    for _, filter in ipairs(NPCFW_PartyCommands.LootFilters()) do
        menu:addSlice(filter.label, filter.icon, runLoot, state, state.snapshot, filter.id)
    end
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Back"), ICON_BACK, fillRoot, state)
    display(state)
end

fillRoot = function(state)
    if not state or not state.owned then return end
    local menu = getPlayerRadialMenu(state.playerNum)
    menu:clear()
    state.view = "root"
    local breaking = NPCFW_PartyCommands.AnyBreakActive(state.snapshot)
    local stance = NPCFW_PartyCommands.AggregateStance(state.snapshot)
    local roe = NPCFW_PartyCommands.AggregateROE(state.snapshot)
    local cqb = NPCFW_PartyCommands.AggregateCQB(state.snapshot)
    local looting = NPCFW_PartyCommands.AnyLootActive(state.snapshot)
    local formation = NPCFW_PartyCommands.GetFormation(state.snapshot)
    menu:addSlice(breaking and getText("IGUI_NPCFW_PartyRadial_GetUp") or getText("IGUI_NPCFW_PartyRadial_TakeABreak"),
        breaking and ICON_GET_UP or ICON_BREAK, runBreak, state, state.snapshot)
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Reload"), ICON_RELOAD, runReload, state, state.snapshot)
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Stance") .. "\n" .. titleCase(stance),
        stanceIcon(stance), fillStance, state)
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Roe") .. "\n" .. titleCase(roe),
        roeIcon(roe), fillROE, state)
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Cqb") .. "\n" .. titleCase(cqb),
        cqb == "on" and ICON_CQB_ON
            or cqb == "mixed" and ICON_MIXED or ICON_CQB_OFF,
        runCQB, state, state.snapshot)
    menu:addSlice(looting and getText("IGUI_NPCFW_PartyRadial_StopLooting") or getText("IGUI_NPCFW_PartyRadial_LootBuilding"),
        ICON_LOOT, looting and stopLoot or fillLoot, state, state.snapshot)
    menu:addSlice(getText("IGUI_NPCFW_PartyRadial_Formation") .. "\n" .. formationLabel(formation),
        formationIcon(formation), fillFormation, state)
    display(state)
end

local function openMenu(openedByKey)
    local character = player(PLAYER_NUM)
    if not character or isPaused() then return false end

    local state = stateFor(PLAYER_NUM)
    local menu = getPlayerRadialMenu(PLAYER_NUM)
    if menu:isReallyVisible() and not ownsVisibleMenu(state) then
        halo(getText("IGUI_NPCFW_PartyRadial_AnotherRadialMenuIsOpen"))
        return false
    end
    if ownsVisibleMenu(state) then return true end

    local snapshot = NPCFW_PartyCommands.ResolveTargets()
    if #snapshot.members == 0 then
        NPCFW_PartyCommands.ShowNoTargets(snapshot)
        return false
    end

    state.owned = true
    state.openedByKey = openedByKey == true
    state.snapshot = snapshot
    state.view = "root"
    fillRoot(state)
    return true
end

function NPCFW_PartyRadial.Show()
    local state = stateFor(PLAYER_NUM)
    if ownsVisibleMenu(state) then return closeOwned(state, true) end
    local menu = getPlayerRadialMenu(PLAYER_NUM)
    if menu and menu:isReallyVisible() then
        halo(getText("IGUI_NPCFW_PartyRadial_AnotherRadialMenuIsOpen"))
        return false
    end
    return openMenu(false)
end

function NPCFW_PartyRadial.ShowFromButton()
    local state = stateFor(PLAYER_NUM)
    if ownsVisibleMenu(state) then return closeOwned(state, true) end
    if state.pendingOpen == "button" then
        state.pendingOpen = nil
        return true
    end
    local menu = getPlayerRadialMenu(PLAYER_NUM)
    if menu and menu:isReallyVisible() then
        halo(getText("IGUI_NPCFW_PartyRadial_AnotherRadialMenuIsOpen"))
        return false
    end
    state.pendingOpen = "button"
    return true
end

local function yieldsToVanillaContext()
    local character = player(PLAYER_NUM)
    if not character or radialKey() ~= Keyboard.KEY_V then return false end
    if character:getVehicle() then return true end
    if ISVehicleMenu and ISVehicleMenu.getVehicleToInteractWith then
        local ok, vehicle = pcall(function()
            return ISVehicleMenu.getVehicleToInteractWith(character)
        end)
        if ok and vehicle ~= nil then return true end
    end
    if AnimalContextMenu and AnimalContextMenu.getAnimalToInteractWith then
        local ok, animal = pcall(function()
            return AnimalContextMenu.getAnimalToInteractWith(character)
        end)
        if ok and animal ~= nil then return true end
    end
    return false
end

local function onKeyStartPressed(key)
    if key == Keyboard.KEY_G then
        halo(getText("IGUI_NPCFW_PartyRadial_WarningGTogglesMultiplayerSafety"), 255, 80, 80)
    end
    if not matchesKey(key) or yieldsToVanillaContext() then return end
    local state = stateFor(PLAYER_NUM)
    local handled
    if ownsVisibleMenu(state) then
        if radialMode() == "toggle" then
            handled = closeOwned(state, true)
        end
    else
        local menu = getPlayerRadialMenu(PLAYER_NUM)
        if menu and menu:isReallyVisible() then
            halo(getText("IGUI_NPCFW_PartyRadial_AnotherRadialMenuIsOpen"))
        elseif radialMode() == "toggle" and state.pendingOpen == "key" then
            state.pendingOpen = nil
            handled = true
        else
            state.pendingOpen = "key"
            handled = true
        end
    end
    if handled and GameKeyboard then GameKeyboard.eatKeyPress(key) end
end

local function onKeyPressed(key)
    if not matchesKey(key) or radialMode() ~= "hold" then return end
    local state = stateFor(PLAYER_NUM)
    if state.pendingOpen == "key" then
        state.pendingOpen = nil
        if GameKeyboard then GameKeyboard.eatKeyPress(key) end
        return
    end
    if not state.openedByKey then return end
    closeOwned(state, true)
    if GameKeyboard then GameKeyboard.eatKeyPress(key) end
end

local function onTick()
    local state = STATES[PLAYER_NUM]
    local openedNow = false
    if state and state.pendingOpen then
        local openedByKey = state.pendingOpen == "key"
        state.pendingOpen = nil
        openedNow = openMenu(openedByKey)
    end
    if state and state.owned then
        local menu = getPlayerRadialMenu(PLAYER_NUM)
        if not openedNow and (not menu or not menu:isReallyVisible()) then
            closeOwned(state, false)
        elseif not openedNow and not ownsVisibleMenu(state) then
            closeOwned(state, false)
        end
    end
end

Events.OnKeyStartPressed.Add(onKeyStartPressed)
Events.OnKeyPressed.Add(onKeyPressed)
Events.OnTick.Add(onTick)
