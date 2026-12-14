-- Portrait slot for the player or a party companion.

require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/ISToolTip"
require "ISUI/ISTextBox"
require "NPCFW_Gibberish"
require "NPCFW_LLM"
require "NPCFW_UIScale"
require "NPCFW_VehicleActions"
require "NPCFW_DriveOrders"

NPCFW_PartyPortrait = ISPanel:derive("NPCFW_PartyPortrait")

NPCFW_PartyPortrait.BASE_SLOT_WIDTH = 80
NPCFW_PartyPortrait.BASE_SLOT_HEIGHT = 118
NPCFW_PartyPortrait.BASE_PORTRAIT_SIZE = 70
NPCFW_PartyPortrait.BASE_HEALTH_BAR_HEIGHT = 8
NPCFW_PartyPortrait.BASE_PADDING = 4
NPCFW_PartyPortrait.BASE_DRIVER_BUTTON_SIZE = 20
NPCFW_PartyPortrait.BASE_DRAG_LINK_THRESHOLD = 24
NPCFW_PartyPortrait.BASE_MOODLE_BADGE_SIZE = 17
NPCFW_PartyPortrait.BASE_MOODLE_BADGE_GAP = 2
-- Crop the cached atlas image to the classic head-and-torso portrait framing.
NPCFW_PartyPortrait.PORTRAIT_TEXTURE_ZOOM = 5.5
NPCFW_PartyPortrait.PORTRAIT_TEXTURE_Y_OFFSET = -0.70
NPCFW_PartyPortrait.SLOT_WIDTH = NPCFW_PartyPortrait.BASE_SLOT_WIDTH
NPCFW_PartyPortrait.SLOT_HEIGHT = NPCFW_PartyPortrait.BASE_SLOT_HEIGHT
NPCFW_PartyPortrait.PORTRAIT_SIZE = NPCFW_PartyPortrait.BASE_PORTRAIT_SIZE
NPCFW_PartyPortrait.HEALTH_BAR_HEIGHT = NPCFW_PartyPortrait.BASE_HEALTH_BAR_HEIGHT
NPCFW_PartyPortrait.PADDING = NPCFW_PartyPortrait.BASE_PADDING
NPCFW_PartyPortrait.DRIVER_BUTTON_SIZE = NPCFW_PartyPortrait.BASE_DRIVER_BUTTON_SIZE
NPCFW_PartyPortrait.DRAG_LINK_THRESHOLD = NPCFW_PartyPortrait.BASE_DRAG_LINK_THRESHOLD
NPCFW_PartyPortrait.MOODLE_BADGE_SIZE = NPCFW_PartyPortrait.BASE_MOODLE_BADGE_SIZE
NPCFW_PartyPortrait.MOODLE_BADGE_GAP = NPCFW_PartyPortrait.BASE_MOODLE_BADGE_GAP

NPCFW_PartyPortrait.PLAYER_SLOT_ID = "__PLAYER__"

NPCFW_PartyPortrait.COLOR_BG = {r=0.08, g=0.08, b=0.08, a=0.85}
NPCFW_PartyPortrait.COLOR_BG_SELECTED = {r=0.15, g=0.25, b=0.4, a=0.9}
NPCFW_PartyPortrait.COLOR_BG_OFFLINE = {r=0.1, g=0.1, b=0.1, a=0.6}
NPCFW_PartyPortrait.COLOR_BG_PLAYER = {r=0.05, g=0.18, b=0.08, a=0.9}
NPCFW_PartyPortrait.COLOR_BORDER = {r=0.35, g=0.35, b=0.35, a=1.0}
NPCFW_PartyPortrait.COLOR_BORDER_SELECTED = {r=0.4, g=0.7, b=1.0, a=1.0}
NPCFW_PartyPortrait.COLOR_BORDER_HOVER = {r=0.6, g=0.6, b=0.6, a=1.0}
NPCFW_PartyPortrait.COLOR_BORDER_PLAYER = {r=0.4, g=0.9, b=0.4, a=1.0}
NPCFW_PartyPortrait.COLOR_HEALTH_BG = {r=0.15, g=0.0, b=0.0, a=0.9}
NPCFW_PartyPortrait.COLOR_HEALTH_HIGH = {r=0.2, g=0.8, b=0.2, a=1.0}
NPCFW_PartyPortrait.COLOR_HEALTH_MED = {r=0.9, g=0.7, b=0.2, a=1.0}
NPCFW_PartyPortrait.COLOR_HEALTH_LOW = {r=0.9, g=0.2, b=0.1, a=1.0}
NPCFW_PartyPortrait.COLOR_DRAG_LINK = {r=0.2, g=0.55, b=1.0, a=1.0}
NPCFW_PartyPortrait.COLOR_DRAG_UNLINK = {r=1.0, g=0.18, b=0.12, a=1.0}

function NPCFW_PartyPortrait.RefreshScale()
    NPCFW_PartyPortrait.SLOT_WIDTH = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_SLOT_WIDTH)
    NPCFW_PartyPortrait.SLOT_HEIGHT = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_SLOT_HEIGHT)
    NPCFW_PartyPortrait.PORTRAIT_SIZE = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_PORTRAIT_SIZE)
    NPCFW_PartyPortrait.HEALTH_BAR_HEIGHT = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_HEALTH_BAR_HEIGHT)
    NPCFW_PartyPortrait.PADDING = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_PADDING)
    NPCFW_PartyPortrait.DRIVER_BUTTON_SIZE = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_DRIVER_BUTTON_SIZE)
    NPCFW_PartyPortrait.DRAG_LINK_THRESHOLD = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_DRAG_LINK_THRESHOLD)
    NPCFW_PartyPortrait.MOODLE_BADGE_SIZE = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_MOODLE_BADGE_SIZE)
    NPCFW_PartyPortrait.MOODLE_BADGE_GAP = NPCFW_UIScale.partyPx(NPCFW_PartyPortrait.BASE_MOODLE_BADGE_GAP)
end

NPCFW_PartyPortrait.RefreshScale()

-- Chat requires the Project Remnants LLM sandbox option; the chat button itself
-- lives in the party dock, not inside the portrait.
function NPCFW_PartyPortrait.IsChatEnabled()
    local settings = SandboxVars and SandboxVars.ProjectRemnants
    return settings ~= nil and settings.EnableLLMConversations == true
end

-- BodyDamage is the most reliable Kahlua path for health.
local function getHealthPercent(char)
    if not char then return 0 end
    local ok, bd = pcall(function() return char:getBodyDamage() end)
    if not ok or not bd then return 1.0 end
    local ok2, hp = pcall(function() return bd:getOverallBodyHealth() end)
    if not ok2 or not hp then return 1.0 end
    return math.max(0, math.min(1, hp / 100))
end

local function getDisplayName(char)
    if not char then return "???" end
    local ok, n = pcall(function() return char:getUsername() end)
    if ok and n and n ~= "" then return n end
    local ok2, d = pcall(function() return char:getDescriptor() end)
    if ok2 and d then
        local fn, sn = "", ""
        local okF, vF = pcall(function() return d:getForename() end)
        if okF and vF then fn = vF end
        local okS, vS = pcall(function() return d:getSurname() end)
        if okS and vS then sn = vS end
        local full = (fn .. " " .. sn):gsub("^%s+", ""):gsub("%s+$", "")
        if full ~= "" then return full end
    end
    return "???"
end

local function getCharacterVehicle(character)
    if not character then return nil end
    local ok, vehicle = pcall(function() return character:getVehicle() end)
    return ok and vehicle or nil
end

local function getVehicleSeat(vehicle, character)
    if not vehicle or not character then return -1 end
    local ok, seat = pcall(function() return vehicle:getSeat(character) end)
    return ok and tonumber(seat) or -1
end

local function isCharacterDriver(character)
    local vehicle = getCharacterVehicle(character)
    if not vehicle then return false end
    local ok, isDriver = pcall(function() return vehicle:isDriver(character) end)
    if ok then return isDriver == true end
    return getVehicleSeat(vehicle, character) == 0
end

local CALLSIGN_PREFIX = "npcfwCallsign_"

local function getCallsignOwner()
    local player = getSpecificPlayer(0)
    if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
        local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
        if ok and original then return original end
    end
    return player
end

local function trimText(value)
    return tostring(value or ""):gsub("^%s+", ""):gsub("%s+$", "")
end

local function callsignKey(slotId)
    if not slotId then return nil end
    return CALLSIGN_PREFIX .. tostring(slotId)
end

local function getStoredCallsign(slotId)
    local owner = getCallsignOwner()
    local key = callsignKey(slotId)
    if not owner or not key or not owner.getModData then return "" end
    local value = owner:getModData()[key]
    return type(value) == "string" and value or ""
end

local function setStoredCallsign(slotId, value)
    local owner = getCallsignOwner()
    local key = callsignKey(slotId)
    if not owner or not key or not owner.getModData then return end
    local data = owner:getModData()
    value = trimText(value):sub(1, 12)
    data[key] = value ~= "" and value or nil
    if owner.transmitModData then pcall(function() owner:transmitModData() end) end
end

local function addDisabledOption(menu, text)
    local option = menu:addOption(text)
    if option then option.notAvailable = true end
    return option
end

local function isControlSwitchBlocked()
    if NPCFW_PartyRest and NPCFW_PartyRest.blockControlSwitch then
        return NPCFW_PartyRest.blockControlSwitch(getSpecificPlayer(0))
    end
    if npcfwIsPartyRestActive then
        local ok, active = pcall(npcfwIsPartyRestActive)
        if ok and active == true then return true end
    end
    return false
end

local function getDrivingSpeedMode(driver)
    if not driver or not npcfwGetDrivingSpeedMode then return "max" end
    local ok, mode = pcall(function() return npcfwGetDrivingSpeedMode(driver) end)
    if ok and mode == "medium" then return "medium" end
    return "max"
end

local function addDrivingSpeedOptions(context, driver)
    if not context or not driver then return end
    local speedOption = context:addOption(getText("IGUI_NPCFW_PartyPortrait_Speed"))
    local speedMenu = ISContextMenu:getNew(context)
    context:addSubMenu(speedOption, speedMenu)

    local currentMode = getDrivingSpeedMode(driver)
    local mediumText = currentMode == "medium" and getText("IGUI_NPCFW_PartyPortrait_MediumSpeedCurrent") or getText("IGUI_NPCFW_PartyPortrait_MediumSpeed")
    local maxText = currentMode == "max" and getText("IGUI_NPCFW_PartyPortrait_MaxSpeedCurrent") or getText("IGUI_NPCFW_PartyPortrait_MaxSpeed")

    speedMenu:addOption(mediumText, driver, function(character)
        if npcfwSetDrivingSpeedMode then npcfwSetDrivingSpeedMode(character, "medium") end
    end)

    speedMenu:addOption(maxText, driver, function(character)
        if npcfwSetDrivingSpeedMode then npcfwSetDrivingSpeedMode(character, "max") end
    end)
end

local collectPortraitMoodBadges

function NPCFW_PartyPortrait:new(x, y, banditId)
    NPCFW_PartyPortrait.RefreshScale()
    local o = ISPanel:new(x, y, NPCFW_PartyPortrait.SLOT_WIDTH, NPCFW_PartyPortrait.SLOT_HEIGHT)
    setmetatable(o, self)
    self.__index = self

    o.banditId = banditId
    o.isPlayer = (banditId == NPCFW_PartyPortrait.PLAYER_SLOT_ID)
    o.memberData = nil
    o.isLoaded = false
    o.isSelected = false
    o.isControlled = false
    o.portraitTexture = nil
    o.portraitTextureCharacter = nil
    o.portraitRefreshAt = 0
    o.driverButton = nil
    o.lastHealth = 1.0
    o.lastMoodBadges = {}
    o.moodleRefreshTicks = 0
    o.moodleRefreshCharacter = nil
    o.displayName = "..."
    o.fullDisplayName = "..."
    o.callsign = getStoredCallsign(banditId)
    o.mouseOver = false
    o.lastClickTime = 0
    o.lastCharacter = nil
    o.isDriverSeat = false
    o.dragMouseDown = false
    o.draggingLink = false
    o.dragVisualActive = false
    o.dragOriginX = 0
    o.dragOriginY = 0
    o.dragTotalX = 0
    o.dragTotalY = 0
    o.tooltipUI = nil

    o.background = false

    return o
end

function NPCFW_PartyPortrait:applyScale()
    NPCFW_PartyPortrait.RefreshScale()
    self:setWidth(NPCFW_PartyPortrait.SLOT_WIDTH)
    self:setHeight(NPCFW_PartyPortrait.SLOT_HEIGHT)

    if self.driverButton then
        local driverSize = NPCFW_PartyPortrait.DRIVER_BUTTON_SIZE
        self.driverButton:setX(self.width - driverSize - NPCFW_UIScale.partyPx(5))
        self.driverButton:setY(NPCFW_PartyPortrait.PADDING + NPCFW_UIScale.partyPx(4))
        self.driverButton:setWidth(driverSize)
        self.driverButton:setHeight(driverSize)
    end
end

function NPCFW_PartyPortrait:initialise()
    ISPanel.initialise(self)
end

function NPCFW_PartyPortrait:createChildren()
    ISPanel.createChildren(self)
    self:applyScale()

    local driverSize = NPCFW_PartyPortrait.DRIVER_BUTTON_SIZE
    self.driverButton = ISButton:new(self.width - driverSize - NPCFW_UIScale.partyPx(5), NPCFW_PartyPortrait.PADDING + NPCFW_UIScale.partyPx(4),
        driverSize, driverSize, getText("IGUI_NPCFW_PartyPortrait_D"), self, NPCFW_PartyPortrait.onDriverButtonClick)
    self.driverButton:initialise()
    self.driverButton:instantiate()
    self.driverButton.borderColor = {r=0.95, g=0.76, b=0.25, a=1.0}
    self.driverButton.backgroundColor = {r=0.13, g=0.11, b=0.05, a=0.92}
    self.driverButton.backgroundColorMouseOver = {r=0.26, g=0.21, b=0.08, a=0.96}
    self.driverButton:setTooltip(getText("IGUI_NPCFW_PartyPortrait_Driver"))
    self.driverButton:setVisible(false)
    self:addChild(self.driverButton)

    self:applyScale()
end

function NPCFW_PartyPortrait:update()
    ISPanel.update(self)

    local character = nil

    if self.isPlayer then
        local p = nil
        if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
            local ok, op = pcall(function() return npcfwGetOriginalPlayer() end)
            if ok then p = op end
        end
        if not p then p = getSpecificPlayer(0) end

        if p and not p:isDead() then
            character = p
            self.isLoaded = true
            self.fullDisplayName = getDisplayName(p)
            self.displayName = self.fullDisplayName
            self.lastHealth = getHealthPercent(p)
            self.memberData = { name = self.fullDisplayName, isLoaded = true, character = p }
        else
            self.isLoaded = false
            self.displayName = "???"
            self.fullDisplayName = "???"
            self.lastHealth = 0
            self.memberData = nil
        end
    else
        local npc = nil
        if npcfwGetNPC then
            local ok, n = pcall(function() return npcfwGetNPC(self.banditId) end)
            if ok then npc = n end
        end

        if npc then
            character = npc
            self.isLoaded = true
            self.fullDisplayName = getDisplayName(npc)
            self.displayName = self.fullDisplayName
            self.lastHealth = getHealthPercent(npc)
            self.memberData = { name = self.fullDisplayName, isLoaded = true, character = npc }
        else
            self.isLoaded = false
            self.displayName = "???"
            self.fullDisplayName = "???"
            self.lastHealth = 0
            self.memberData = nil
        end
    end

    if character then
        local now = getTimestampMs()
        if self.portraitTextureCharacter ~= character then
            self.portraitTexture = nil
            self.portraitTextureCharacter = character
            self.portraitRefreshAt = 0
        end
        if now >= (self.portraitRefreshAt or 0) and npcfwGetPortraitTexture then
            local ok, texture = pcall(function() return npcfwGetPortraitTexture(character) end)
            if ok and texture then self.portraitTexture = texture end
            self.portraitRefreshAt = now + (self.portraitTexture and 1000 or 100)
        end
    else
        self.portraitTexture = nil
        self.portraitTextureCharacter = nil
        self.portraitRefreshAt = 0
    end
    self.lastCharacter = character

    local controlled = false
    if character and npcfwIsControlledCharacter then
        local ok, result = pcall(function() return npcfwIsControlledCharacter(character) end)
        controlled = ok and result == true
    elseif character then
        local active = getSpecificPlayer(0)
        controlled = active ~= nil and character == active
    end
    self.isControlled = controlled
    self.isDriverSeat = character ~= nil and not self.isControlled and isCharacterDriver(character)
    if self.driverButton then
        self.driverButton:setVisible(self.isDriverSeat)
    end

    -- Moodle access crosses the Lua/Java bridge several times per badge.
    -- Refreshing every portrait every rendered frame caused a measurable UI
    -- cost; half-second polling is still immediate enough for status badges.
    self.moodleRefreshTicks = (self.moodleRefreshTicks or 0) + 1
    if character ~= self.moodleRefreshCharacter or self.moodleRefreshTicks >= 30 then
        self.lastMoodBadges = collectPortraitMoodBadges and collectPortraitMoodBadges(character) or {}
        self.moodleRefreshCharacter = character
        self.moodleRefreshTicks = 0
    end
    self.isSelected = (NPCFW_PartyUI and NPCFW_PartyUI.IsSelected and NPCFW_PartyUI.IsSelected(self.banditId)) or false
    self.callsign = getStoredCallsign(self.banditId)
    self:updateTooltip()
end

local moodleTextureCache = {}

local function getMoodleTexture(iconName)
    if not iconName or iconName == "" then return nil end
    if moodleTextureCache[iconName] ~= nil then return moodleTextureCache[iconName] end
    local texture = getTexture("media/ui/Moodles/Moodle_Icon_" .. iconName .. ".png")
    if not texture then
        texture = getTexture("Moodle_Icon_" .. iconName)
    end
    moodleTextureCache[iconName] = texture or false
    return texture
end

local function getMoodleLevel(character, typeName)
    if not character or not MoodleType then return 0 end
    local moodleType = MoodleType[typeName]
    if not moodleType then return 0 end
    local ok, moodles = pcall(function() return character:getMoodles() end)
    if not ok or not moodles then return 0 end
    local okLevel, level = pcall(function() return moodles:getMoodleLevel(moodleType) end)
    if not okLevel or not level then return 0 end
    return tonumber(level) or 0
end

local function makeBadge(key, label, icon, color, text, level)
    return {
        key = key,
        label = label,
        texture = getMoodleTexture(icon),
        color = color,
        text = text,
        level = tonumber(level) or 1
    }
end

collectPortraitMoodBadges = function(character)
    local badges = {}
    if not character then return badges end

    local function addMoodle(typeName, label, icon, color, minLevel, text)
        local level = getMoodleLevel(character, typeName)
        if level >= (minLevel or 1) then
            table.insert(badges, makeBadge(typeName, label, icon, color, text, level))
        end
    end

    addMoodle("BLEEDING", "B", getText("IGUI_NPCFW_PartyPortrait_Bleeding"), {r=0.75, g=0.02, b=0.02, a=0.95}, 1, getText("IGUI_NPCFW_PartyPortrait_Bleeding"))

    addMoodle("SICK", "S", getText("IGUI_NPCFW_PartyPortrait_Sick"), {r=0.3, g=0.58, b=0.18, a=0.95}, 2, getText("IGUI_NPCFW_PartyPortrait_Sick"))
    addMoodle("PAIN", "P", getText("IGUI_NPCFW_PartyPortrait_Pain"), {r=0.72, g=0.2, b=0.12, a=0.95}, 2, getText("IGUI_NPCFW_PartyPortrait_Pain"))
    addMoodle("ENDURANCE", "E", getText("IGUI_NPCFW_PartyPortrait_Endurance"), {r=0.85, g=0.62, b=0.14, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_Exhausted"))
    addMoodle("PANIC", "!", getText("IGUI_NPCFW_PartyPortrait_Panic"), {r=0.9, g=0.42, b=0.08, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_Panic"))
    addMoodle("HEAVY_LOAD", "L", getText("IGUI_NPCFW_PartyPortrait_Heavyload"), {r=0.58, g=0.43, b=0.18, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_HeavyLoad"))
    addMoodle("TIRED", "T", getText("IGUI_NPCFW_PartyPortrait_Tired"), {r=0.43, g=0.42, b=0.68, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_Tired"))
    addMoodle("HUNGRY", "H", getText("IGUI_NPCFW_PartyPortrait_Hungry"), {r=0.72, g=0.38, b=0.16, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_Hungry"))
    addMoodle("THIRST", "W", getText("IGUI_NPCFW_PartyPortrait_Thirsty"), {r=0.18, g=0.48, b=0.78, a=0.95}, 3, getText("IGUI_NPCFW_PartyPortrait_Thirsty"))

    while #badges > 2 do
        table.remove(badges)
    end
    return badges
end

function NPCFW_PartyPortrait:getTooltipText()
    local lines = { self.fullDisplayName or self.displayName or "???" }
    if not self.isLoaded then
        table.insert(lines, getText("IGUI_NPCFW_PartyPortrait_Offline"))
    else
        if self.isControlled then table.insert(lines, getText("IGUI_NPCFW_PartyPortrait_ActiveCharacter")) end
        if self.isSelected then table.insert(lines, getText("IGUI_NPCFW_PartyPortrait_Selected")) end
        if self.isDriverSeat then table.insert(lines, getText("IGUI_NPCFW_PartyPortrait_Driver")) end
        if self.lastMoodBadges and #self.lastMoodBadges > 0 then
            local status = {}
            for _, badge in ipairs(self.lastMoodBadges) do
                table.insert(status, badge.text or badge.label or badge.key)
            end
            table.insert(lines, getText("IGUI_NPCFW_PartyPortrait_Status") .. table.concat(status, ", "))
        end
    end
    return table.concat(lines, " <LINE> ")
end

function NPCFW_PartyPortrait:updateTooltip()
    if self.mouseOver and not self.dragVisualActive then
        if not self.tooltipUI then
            self.tooltipUI = ISToolTip:new()
            self.tooltipUI:setOwner(self)
            self.tooltipUI:setVisible(false)
            self.tooltipUI:setAlwaysOnTop(true)
            self.tooltipUI.maxLineWidth = 320
        end
        if not self.tooltipUI:getIsVisible() then
            self.tooltipUI:addToUIManager()
            self.tooltipUI:setVisible(true)
        end
        self.tooltipUI.description = self:getTooltipText()
        self.tooltipUI:setDesiredPosition(getMouseX() + 12, getMouseY() + 18)
    elseif self.tooltipUI and self.tooltipUI:getIsVisible() then
        self.tooltipUI:setVisible(false)
        self.tooltipUI:removeFromUIManager()
    end
end

function NPCFW_PartyPortrait:getDragPreviewColor()
    local parent = self.parent
    if not parent or not parent.dragAction then return nil end

    if parent.dragSlot == self and parent.dragAction == NPCFW_PartyUI.DRAG_ACTION_UNLINK then
        return NPCFW_PartyPortrait.COLOR_DRAG_UNLINK
    elseif parent.dragAction == NPCFW_PartyUI.DRAG_ACTION_LINK and parent.getSlotId then
        local slotId = parent:getSlotId(self)
        if parent.dragDropTargetId == slotId then
            if parent.dragSlot and parent.areSlotsLinked and parent:areSlotsLinked(parent.dragSlot, self) then
                return nil
            end
            return NPCFW_PartyPortrait.COLOR_DRAG_LINK
        end
    end
    return nil
end

function NPCFW_PartyPortrait:prerender()
    local dragColor = self:getDragPreviewColor()
    local bgColor
    if dragColor then
        bgColor = {r=dragColor.r * 0.32, g=dragColor.g * 0.32, b=dragColor.b * 0.32, a=0.93}
    elseif not self.isLoaded then
        bgColor = NPCFW_PartyPortrait.COLOR_BG_OFFLINE
    elseif self.isControlled then
        bgColor = NPCFW_PartyPortrait.COLOR_BG_PLAYER
    elseif self.isSelected then
        bgColor = NPCFW_PartyPortrait.COLOR_BG_SELECTED
    else
        bgColor = NPCFW_PartyPortrait.COLOR_BG
    end

    self:drawRect(0, 0, self.width, self.height, bgColor.a, bgColor.r, bgColor.g, bgColor.b)

    local borderColor
    if dragColor then
        borderColor = dragColor
    elseif self.isControlled then
        borderColor = NPCFW_PartyPortrait.COLOR_BORDER_PLAYER
    elseif self.isSelected then
        borderColor = NPCFW_PartyPortrait.COLOR_BORDER_SELECTED
    elseif self.mouseOver then
        borderColor = NPCFW_PartyPortrait.COLOR_BORDER_HOVER
    else
        borderColor = NPCFW_PartyPortrait.COLOR_BORDER
    end

    self:drawRectBorder(0, 0, self.width, self.height, borderColor.a, borderColor.r, borderColor.g, borderColor.b)

    if self.mouseOver and not self.isSelected then
        self:drawRect(0, 0, self.width, self.height, 0.1, 1, 1, 1)
    end
end

function NPCFW_PartyPortrait:renderDragPreviewOutline()
    local color = self:getDragPreviewColor()
    if not color then return end

    local thickness = math.max(2, NPCFW_UIScale.px(3))
    for i = 0, thickness - 1 do
        self:drawRectBorder(i, i, self.width - (i * 2), self.height - (i * 2), color.a, color.r, color.g, color.b)
    end
end

function NPCFW_PartyPortrait:renderMoodBadges()
    if not self.lastMoodBadges or #self.lastMoodBadges == 0 then return end

    local size = NPCFW_PartyPortrait.MOODLE_BADGE_SIZE
    local gap = NPCFW_PartyPortrait.MOODLE_BADGE_GAP
    local x = NPCFW_PartyPortrait.PADDING + NPCFW_UIScale.partyPx(2)
    local y = NPCFW_PartyPortrait.PADDING + NPCFW_UIScale.partyPx(2)

    for i, badge in ipairs(self.lastMoodBadges) do
        local badgeY = y + ((i - 1) * (size + gap))
        local color = badge.color or {r=0.2, g=0.2, b=0.2, a=0.95}
        self:drawRect(x, badgeY, size, size, color.a, color.r, color.g, color.b)
        self:drawRectBorder(x, badgeY, size, size, 0.95, 0.04, 0.04, 0.04)

        if badge.texture then
            self:drawTextureScaled(badge.texture, x + 1, badgeY + 1, size - 2, size - 2, 0.95, 1, 1, 1)
        else
            local label = tostring(badge.label or "?")
            local font = NPCFW_UIScale.fontSmall()
            local textW = getTextManager():MeasureStringX(font, label)
            local textX = x + math.floor((size - textW) / 2)
            local textY = badgeY + math.max(0, math.floor((size - NPCFW_UIScale.partyPx(13)) / 2))
            self:drawText(label, textX, textY, 1, 1, 1, 0.96, font)
        end
    end
end

function NPCFW_PartyPortrait:render()
    ISPanel.render(self)

    local padding = NPCFW_PartyPortrait.PADDING
    local portraitSize = NPCFW_PartyPortrait.PORTRAIT_SIZE

    local portraitX = (self.width - portraitSize) / 2
    local portraitY = padding
    self:drawRect(portraitX, portraitY, portraitSize, portraitSize, 0.7, 0.08, 0.08, 0.08)
    if self.isLoaded and self.portraitTexture then
        local textureSize = portraitSize * NPCFW_PartyPortrait.PORTRAIT_TEXTURE_ZOOM
        local textureX = portraitX + (portraitSize - textureSize) / 2
        local textureY = portraitY
            + portraitSize * NPCFW_PartyPortrait.PORTRAIT_TEXTURE_Y_OFFSET
        self:setStencilRect(portraitX, portraitY, portraitSize, portraitSize)
        self:drawTextureScaledAspect(self.portraitTexture, textureX, textureY,
            textureSize, textureSize, 1, 1, 1, 1)
        self:clearStencilRect()
    else
        local text = "?"
        local textW = getTextManager():MeasureStringX(UIFont.Large, text)
        local textX = (self.width - textW) / 2
        local textY = portraitY + (portraitSize / 2) - NPCFW_UIScale.partyPx(12)
        self:drawText(text, textX, textY, 0.4, 0.4, 0.4, 0.8, UIFont.Large)
    end

    local healthY = padding + portraitSize + NPCFW_UIScale.partyPx(3)
    local healthX = padding
    local healthW = self.width - (padding * 2)
    local healthH = NPCFW_PartyPortrait.HEALTH_BAR_HEIGHT

    local hbg = NPCFW_PartyPortrait.COLOR_HEALTH_BG
    self:drawRect(healthX, healthY, healthW, healthH, hbg.a, hbg.r, hbg.g, hbg.b)

    local healthPct = math.max(0, math.min(1, self.lastHealth))
    local healthColor = self:getHealthColor(healthPct)

    if healthPct > 0 then
        self:drawRect(healthX, healthY, healthW * healthPct, healthH, healthColor.a, healthColor.r, healthColor.g, healthColor.b)
    end

    self:drawRectBorder(healthX, healthY, healthW, healthH, 0.6, 0.3, 0.3, 0.3)

    local callsign = self.callsign or ""
    if callsign ~= "" then
        local font = NPCFW_UIScale.fontSmall()
        local textW = getTextManager():MeasureStringX(font, callsign)
        local textX = math.max(padding, math.floor((self.width - textW) / 2))
        local textY = healthY + healthH + NPCFW_UIScale.partyPx(2)
        self:drawText(callsign, textX, textY, 0.82, 0.9, 1.0, 0.95, font)
    end

    self:renderMoodBadges()
    self:renderDragPreviewOutline()
end

function NPCFW_PartyPortrait:getHealthColor(percent)
    if percent > 0.6 then
        return NPCFW_PartyPortrait.COLOR_HEALTH_HIGH
    elseif percent > 0.3 then
        return NPCFW_PartyPortrait.COLOR_HEALTH_MED
    else
        return NPCFW_PartyPortrait.COLOR_HEALTH_LOW
    end
end

function NPCFW_PartyPortrait:onMouseMove(dx, dy)
    self.mouseOver = true
    self:updateLinkDrag(dx, dy)
end

function NPCFW_PartyPortrait:onMouseMoveOutside(dx, dy)
    if self.dragMouseDown then
        self:updateLinkDrag(dx, dy)
    else
        self.mouseOver = false
        self:updateTooltip()
    end
end

function NPCFW_PartyPortrait.onDriverButtonClick(target, button)
    if not target or not target.memberData or not target.memberData.character then return true end

    local driver = target.memberData.character
    local x = target:getAbsoluteX() + button.x
    local y = target:getAbsoluteY() + button.y + button.height
    local context = ISContextMenu.get(0, x, y)

    local stopOption = context:addOption(getText("IGUI_NPCFW_PartyPortrait_StopDriving"), driver, function(character)
        if npcfwStopDriving then npcfwStopDriving(character) end
    end)
    if stopOption and npcfwIsDriving then
        local ok, driving = pcall(function() return npcfwIsDriving(driver) end)
        if not ok or not driving then
            stopOption.notAvailable = true
        end
    end

    addDrivingSpeedOptions(context, driver)

    return true
end

function NPCFW_PartyPortrait:onMouseDown(x, y)
    if not self:isMouseOver() then return false end
    self.dragMouseDown = true
    self.draggingLink = false
    self.dragVisualActive = false
    self.dragOriginX = self:getX()
    self.dragOriginY = self:getY()
    self.dragTotalX = 0
    self.dragTotalY = 0
    self:setCapture(true)
    return true
end

function NPCFW_PartyPortrait:onMouseUp(x, y)
    self:setCapture(false)
    local dropped = self:tryInventoryDrop()
    return self:finishMouseInteraction(dropped) or dropped
end

function NPCFW_PartyPortrait:onMouseUpOutside(x, y)
    return self:onMouseUp(x, y)
end

function NPCFW_PartyPortrait:tryInventoryDrop()
    if not self:isMouseOver() then return false end
    local character = self.memberData and self.memberData.character or nil
    if not character or not NPCFW_PartyInventoryUI
            or not NPCFW_PartyInventoryUI.handlePortraitDrop then return false end
    return NPCFW_PartyInventoryUI.handlePortraitDrop(character)
end

function NPCFW_PartyPortrait:updateLinkDrag(dx, dy)
    if not self.dragMouseDown then return end
    self.dragTotalX = self.dragTotalX + (dx or 0)
    self.dragTotalY = self.dragTotalY + (dy or 0)

    local absX = math.abs(self.dragTotalX)
    local absY = math.abs(self.dragTotalY)
    if not self.dragVisualActive
            and (absX >= NPCFW_PartyPortrait.DRAG_LINK_THRESHOLD
                or absY >= NPCFW_PartyPortrait.DRAG_LINK_THRESHOLD) then
        self.dragVisualActive = true
        self.draggingLink = true
        if self.parent and self.parent.beginPortraitDrag then
            self.parent:beginPortraitDrag(self)
        end
        self:updateTooltip()
        if self.bringToTop then pcall(function() self:bringToTop() end) end
    end

    if self.dragVisualActive then
        self:setX(self.dragOriginX + self.dragTotalX)
        self:setY(self.dragOriginY + self.dragTotalY)
        if self.parent and self.parent.updatePortraitDrag then
            self.parent:updatePortraitDrag(self, self.dragTotalX, self.dragTotalY)
        end
    end
end

function NPCFW_PartyPortrait:finishMouseInteraction(cancelled)
    if not self.dragMouseDown then return false end
    local wasDrag = self.dragVisualActive
    local totalX = self.dragTotalX
    local totalY = self.dragTotalY
    self.dragMouseDown = false
    self.draggingLink = false
    self.dragVisualActive = false
    self.dragTotalX = 0
    self.dragTotalY = 0

    if wasDrag then
        if self.parent and self.parent.finishPortraitDrag then
            return self.parent:finishPortraitDrag(self, totalX, totalY, cancelled)
        end
        self:setX(self.dragOriginX)
        self:setY(self.dragOriginY)
        return true
    end

    return cancelled or self:performClick()
end

function NPCFW_PartyPortrait:performClick()
    if not self:isMouseOver() then return false end

    if isControlSwitchBlocked() then return true end

    if self.isPlayer then
        if NPCFW_PartyUI and NPCFW_PartyUI.ClearSelection then
            NPCFW_PartyUI.ClearSelection()
        end
        if npcfwIsPossessing and npcfwIsPossessing() and npcfwUnpossess then
            npcfwUnpossess()
            if NPCFW_RebindUI then pcall(function() NPCFW_RebindUI(0) end) end
            if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then pcall(function() NPCFW_PartyUI.RefreshNow() end) end
        end
        return true
    end

    -- Shift-click is explicit group selection. A normal click changes only
    -- the controlled character and must not leave a stale selected highlight.
    if isShiftKeyDown() then
        if NPCFW_PartyUI and NPCFW_PartyUI.SelectMember then
            NPCFW_PartyUI.SelectMember(self.banditId, true)
        end
        return true
    end

    -- Transfer directly by stable NPC id. The live object can be stale or
    -- temporarily unavailable for one UI refresh after a previous switch.
    if self.banditId then
        local switched = false
        local alreadyPossessing = npcfwIsPossessing and npcfwIsPossessing()
        if alreadyPossessing then
            if npcfwTransferControl then
                local ok, result = pcall(function() return npcfwTransferControl(self.banditId) end)
                switched = ok and result == true
            elseif npcfwUnpossess and npcfwPossess then
                npcfwUnpossess()
                local ok, result = pcall(function() return npcfwPossess(self.banditId) end)
                switched = ok and result == true
            end
        elseif npcfwPossess then
            local ok, result = pcall(function() return npcfwPossess(self.banditId) end)
            switched = ok and result == true
        end

        if switched then
            if NPCFW_PartyUI and NPCFW_PartyUI.ClearSelection then
                NPCFW_PartyUI.ClearSelection()
            end
            if NPCFW_RebindUI then pcall(function() NPCFW_RebindUI(0) end) end
            if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then pcall(function() NPCFW_PartyUI.RefreshNow() end) end
        end
    end

    return true
end

function NPCFW_PartyPortrait:openInventory()
    if not self.memberData or not self.memberData.character then return end
    local target = self.memberData.character
    local player = getSpecificPlayer(0)
    if not player then return end

    if target.getSquare and player.getSquare then
        local ts, ps = target:getSquare(), player:getSquare()
        if ts and ps then
            local dist = ts:DistTo(ps)
            if dist > 3 then
                player:Say(getText("IGUI_NPCFW_PartyPortrait_TooFarAway"))
                return
            end
        end
    end

    if ISInventoryTransferAction then
        -- Trade UI is not implemented yet.
        if player.Say then player:Say(getText("IGUI_NPCFW_PartyPortrait_LetMeSeeWhatYouVeGot")) end
    end
end

function NPCFW_PartyPortrait.onCallsignEntered(target, button, slotId)
    if not target or not button or button.internal == "CANCEL" then return end
    local text = button.parent and button.parent.entry and button.parent.entry:getText() or ""
    setStoredCallsign(slotId or target.banditId, text)
    target.callsign = getStoredCallsign(slotId or target.banditId)
    if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then pcall(function() NPCFW_PartyUI.RefreshNow() end) end
end

function NPCFW_PartyPortrait:openCallsignDialog()
    local modal = ISTextBox:new(0, 0, 280, 180, getText("IGUI_NPCFW_PartyPortrait_SetCallsign"), getStoredCallsign(self.banditId), self,
        NPCFW_PartyPortrait.onCallsignEntered, 0, self.banditId)
    modal:initialise()
    modal:addToUIManager()
end

function NPCFW_PartyPortrait:addCallsignOption(context)
    if context then context:addOption(getText("IGUI_NPCFW_PartyPortrait_SetCallsign"), self, NPCFW_PartyPortrait.openCallsignDialog) end
end

function NPCFW_PartyPortrait:addLootOptions(context, issuer, character)
    if not context or not issuer or not character or not NPCFW_PartyCommands then return end
    if NPCFW_PartyCommands.IsLooting(character) then
        local stop = context:addOption(getText("IGUI_NPCFW_PartyPortrait_StopLooting"),
            issuer, NPCFW_PartyCommands.StopLootingOne, character)
        stop.iconTexture = NPCFW_PartyCommands.LootIcon()
        return
    end
    local loot = context:addOption(getText("IGUI_NPCFW_PartyPortrait_LootCurrentBuilding"))
    loot.iconTexture = NPCFW_PartyCommands.LootIcon()
    local lootMenu = ISContextMenu:getNew(context)
    context:addSubMenu(loot, lootMenu)
    for _, filter in ipairs(NPCFW_PartyCommands.LootFilters()) do
        local option = lootMenu:addOption(filter.label,
            issuer, NPCFW_PartyCommands.LootOne, character, filter.id)
        option.iconTexture = filter.icon
    end
end

function NPCFW_PartyPortrait:showPlayerContextMenu(screenX, screenY)
    local context = ISContextMenu.get(0, screenX, screenY)
    self:addCallsignOption(context)
end

function NPCFW_PartyPortrait:onRightMouseUp(x, y)
    if not self:isMouseOver() then return false end

    if self.isPlayer then
        if npcfwIsPossessing and npcfwIsPossessing() then
            self:showOriginalPlayerOrdersMenu(self:getAbsoluteX() + x, self:getAbsoluteY() + y)
            return true
        end
        self:showPlayerContextMenu(self:getAbsoluteX() + x, self:getAbsoluteY() + y)
        return true
    end

    if NPCFW_PartyUI and NPCFW_PartyUI.SelectMember and not (NPCFW_PartyUI.IsSelected and NPCFW_PartyUI.IsSelected(self.banditId)) then
        NPCFW_PartyUI.SelectMember(self.banditId, false)
    end

    self:showContextMenu(self:getAbsoluteX() + x, self:getAbsoluteY() + y)
    return true
end

-- While possessing, the original body can receive companion orders.
function NPCFW_PartyPortrait:showOriginalPlayerOrdersMenu(screenX, screenY)
    local active = getSpecificPlayer(0)
    if not active then return end

    local original = nil
    if npcfwGetOriginalPlayer then
        local ok, op = pcall(function() return npcfwGetOriginalPlayer() end)
        if ok then original = op end
    end

    local context = ISContextMenu.get(0, screenX, screenY)
    self:addCallsignOption(context)

    if original and original ~= active then
        self:addLootOptions(context, active, original)
        self:addVehicleSeatOptions(context, active, original)
        if isCharacterDriver(original) then
            addDrivingSpeedOptions(context, original)
        end
        if NPCFW_DriveOrders and NPCFW_DriveOrders.addVehicleFollowOption then
            NPCFW_DriveOrders.addVehicleFollowOption(context, active, original)
        end
        context:addOption(getText("ContextMenu_Medical_Check"), active, function(p, target)
            if NPCFW_StartMedicalCheck then NPCFW_StartMedicalCheck(p, target) end
        end, original)
        if NPCFW_PartyUI and NPCFW_PartyUI.AddCharacterStanceMenu then
            NPCFW_PartyUI.AddCharacterStanceMenu(context, active, original)
        end
        if NPCFW_PartyUI and NPCFW_PartyUI.AddCharacterROEMenu then
            NPCFW_PartyUI.AddCharacterROEMenu(context, active, original)
        end
    end

end

function NPCFW_PartyPortrait:showContextMenu(screenX, screenY)
    if not self.memberData then return end
    local player = getSpecificPlayer(0)
    if not player then return end

    local npc = self.memberData.character
    if not npc then return end
    if npc == player then return end

    local context = ISContextMenu.get(0, screenX, screenY)
    self:addCallsignOption(context)
    NPCFW_LLM.addOption(context, player, npc, true)
    self:addLootOptions(context, player, npc)

    self:addVehicleSeatOptions(context, player, npc)
    if isCharacterDriver(npc) then
        addDrivingSpeedOptions(context, npc)
    end
    if NPCFW_DriveOrders and NPCFW_DriveOrders.addVehicleFollowOption then
        NPCFW_DriveOrders.addVehicleFollowOption(context, player, npc)
    end

    context:addOption(getText("ContextMenu_Medical_Check"), player, function(p, n)
        if NPCFW_StartMedicalCheck then NPCFW_StartMedicalCheck(p, n) end
    end, npc)

    if NPCFW_PartyUI and NPCFW_PartyUI.AddCharacterStanceMenu then
        NPCFW_PartyUI.AddCharacterStanceMenu(context, player, npc)
    end
    if NPCFW_PartyUI and NPCFW_PartyUI.AddCharacterROEMenu then
        NPCFW_PartyUI.AddCharacterROEMenu(context, player, npc)
    end

    local hasSafehouse = false
    if npcfwGetPartySafehouseSummary then
        local ok, summary = pcall(npcfwGetPartySafehouseSummary)
        hasSafehouse = ok and summary and summary.hasSafehouse == true
    end
    local sendHome = context:addOption(getText("IGUI_NPCFW_PartyPortrait_SendToSafehouse"), player, function(p, n)
        local ok, sent = false, false
        if npcfwSendToSafehouse then
            ok, sent = pcall(function() return npcfwSendToSafehouse(n) end)
        end
        if ok and sent then
            if p.Say then p:Say(getText("IGUI_NPCFW_PartyPortrait_HoldTheSafehouse")) end
            NPCFW_Gibberish.emitSituation(
                n, "Party", "NPC is sent from the party back to the safehouse", {})
            if NPCFW_PartyUI and NPCFW_PartyUI.ClearSelection then NPCFW_PartyUI.ClearSelection() end
            if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then pcall(function() NPCFW_PartyUI.RefreshNow() end) end
        elseif p.Say then
            p:Say(getText("IGUI_NPCFW_PartyPortrait_SwitchAwayFromThemFirst"))
        end
    end, npc)
    if sendHome and (self.isControlled or not hasSafehouse) then
        sendHome.notAvailable = true
    end

    context:addOption(getText("IGUI_NPCFW_PartyPortrait_Dismiss"), player, function(p, n)
        if n.clearOrder then n:clearOrder() elseif npcfwOrderClear then npcfwOrderClear(n) end
        if p.Say then p:Say(getText("IGUI_NPCFW_PartyPortrait_YouReFreeToGo")) end
        NPCFW_Gibberish.emitSituation(
            n, "Party", "NPC is removed from the active party", {})
    end, npc)
end

function NPCFW_PartyPortrait:addVehicleSeatOptions(context, player, target)
    if not NPCFW_VehicleActions then return end

    local vehicle = getCharacterVehicle(target)
    if not vehicle then return end

    local playerVehicle = getCharacterVehicle(player)
    if not playerVehicle or playerVehicle ~= vehicle then return end

    local playerSeat = getVehicleSeat(vehicle, player)
    local targetSeat = getVehicleSeat(vehicle, target)
    if playerSeat < 0 or targetSeat < 0 then return end

    local canSwap = false
    pcall(function()
        canSwap = vehicle:isStopped()
            and vehicle:canSwitchSeat(playerSeat, targetSeat)
            and vehicle:canSwitchSeat(targetSeat, playerSeat)
    end)

    local swapOption = context:addOption(getText("IGUI_NPCFW_PartyPortrait_SwapSeatsWithMe"), player, function(p, n)
        if NPCFW_VehicleActions and NPCFW_VehicleActions.swapSeats then
            NPCFW_VehicleActions.swapSeats(p, n)
        end
    end, target)
    if swapOption and not canSwap then
        swapOption.notAvailable = true
    end

    local moveOption = context:addOption(getText("IGUI_NPCFW_PartyPortrait_MoveToSeat"))
    local moveMenu = ISContextMenu:getNew(context)
    context:addSubMenu(moveOption, moveMenu)

    local okMax, maxPassengers = pcall(function() return vehicle:getMaxPassengers() end)
    maxPassengers = okMax and tonumber(maxPassengers) or 0

    local added = false
    for seat = 0, maxPassengers - 1 do
        if seat ~= targetSeat and NPCFW_VehicleActions.canSwitchSeat
                and NPCFW_VehicleActions.canSwitchSeat(target, vehicle, seat) then
            local seatName = NPCFW_VehicleActions.getSeatName
                and NPCFW_VehicleActions.getSeatName(vehicle, seat)
                or (getText("IGUI_NPCFW_PartyPortrait_Seat") .. tostring(seat + 1))
            moveMenu:addOption(seatName, target, function(character, seatTo)
                if NPCFW_VehicleActions and NPCFW_VehicleActions.switchSeat then
                    NPCFW_VehicleActions.switchSeat(character, vehicle, seatTo)
                end
            end, seat)
            added = true
        end
    end

    if not added then
        addDisabledOption(moveMenu, getText("IGUI_NPCFW_PartyPortrait_NoAvailableSeats"))
    end
end

function NPCFW_PartyPortrait:setBanditId(banditId)
    self.banditId = banditId
    self.isPlayer = (banditId == NPCFW_PartyPortrait.PLAYER_SLOT_ID)
    self.callsign = getStoredCallsign(banditId)
    self.memberData = nil
    self.isLoaded = false
    self.isControlled = false
    self.isDriverSeat = false
    self.dragMouseDown = false
    self.draggingLink = false
    self.dragVisualActive = false
    self.dragOriginX = self:getX()
    self.dragOriginY = self:getY()
    self.dragTotalX = 0
    self.dragTotalY = 0
    self.lastCharacter = nil
    self.portraitTexture = nil
    self.portraitTextureCharacter = nil
    self.portraitRefreshAt = 0
    if self.driverButton then self.driverButton:setVisible(false) end
end

local function invalidatePartyPortrait(character)
    if not character then return end
    if npcfwInvalidatePortraitTexture then
        pcall(function() npcfwInvalidatePortraitTexture(character) end)
    end
    local ui = NPCFW_PartyUI and NPCFW_PartyUI.instance or nil
    for _, slot in pairs(ui and ui.slots or {}) do
        if slot.memberData and slot.memberData.character == character then
            slot.portraitRefreshAt = 0
        end
    end
end

Events.OnClothingUpdated.Add(invalidatePartyPortrait)
Events.OnEquipPrimary.Add(invalidatePartyPortrait)
Events.OnEquipSecondary.Add(invalidatePartyPortrait)

function NPCFW_PartyPortrait:getBanditId()
    return self.banditId
end

function NPCFW_PartyPortrait:isValid()
    return self.memberData ~= nil
end
