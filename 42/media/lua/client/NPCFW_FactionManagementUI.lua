require "NPCFW_FactionTarget"
local npcfwClearGuardPatrolRoute = NPCFW_FactionTarget.bind("npcfwClearGuardPatrolRoute")
local npcfwClearGuardPost = NPCFW_FactionTarget.bind("npcfwClearGuardPost")
local npcfwClearPartyCorpseZone = NPCFW_FactionTarget.bind("npcfwClearPartyCorpseZone")
local npcfwClearPartyLumberDropSite = NPCFW_FactionTarget.bind("npcfwClearPartyLumberDropSite")
local npcfwGetGuardArmoryOptions = NPCFW_FactionTarget.bind("npcfwGetGuardArmoryOptions")
local npcfwGetGuardJobConfig = NPCFW_FactionTarget.bind("npcfwGetGuardJobConfig")
local npcfwGetNPC = NPCFW_FactionTarget.bind("npcfwGetNPC")
local npcfwGetPartySafehouseSummary = NPCFW_FactionTarget.bind("npcfwGetPartySafehouseSummary")
local npcfwGetPlayerFactionRoster = NPCFW_FactionTarget.bind("npcfwGetPlayerFactionRoster")
local npcfwRemoveLastPartySafehouseArea = NPCFW_FactionTarget.bind("npcfwRemoveLastPartySafehouseArea")
local npcfwRemovePartyFarmingArea = NPCFW_FactionTarget.bind("npcfwRemovePartyFarmingArea")
local npcfwRemovePartySafehouseWaterSource = NPCFW_FactionTarget.bind("npcfwRemovePartySafehouseWaterSource")
local npcfwSetGuardFirearmSelection = NPCFW_FactionTarget.bind("npcfwSetGuardFirearmSelection")
local npcfwSetGuardFocus = NPCFW_FactionTarget.bind("npcfwSetGuardFocus")
local npcfwSetGuardPatrolRoute = NPCFW_FactionTarget.bind("npcfwSetGuardPatrolRoute")
local npcfwSetGuardPostBounds = NPCFW_FactionTarget.bind("npcfwSetGuardPostBounds")
local npcfwSetHaulerLootGround = NPCFW_FactionTarget.bind("npcfwSetHaulerLootGround")
local npcfwSetPartyCorpseZone = NPCFW_FactionTarget.bind("npcfwSetPartyCorpseZone")
local npcfwSetPartyFarmingAreaEnabledById = NPCFW_FactionTarget.bind("npcfwSetPartyFarmingAreaEnabledById")
local npcfwSetPartyFarmingCropPolicyById = NPCFW_FactionTarget.bind("npcfwSetPartyFarmingCropPolicyById")
local npcfwSetPartyFarmingWaitUntilSeedBearingById = NPCFW_FactionTarget.bind("npcfwSetPartyFarmingWaitUntilSeedBearingById")
local npcfwSetPartyLumberAreaEnabled = NPCFW_FactionTarget.bind("npcfwSetPartyLumberAreaEnabled")
local npcfwSetPartyLumberDropSite = NPCFW_FactionTarget.bind("npcfwSetPartyLumberDropSite")
local npcfwSetPartyLumberDropSiteBounds = NPCFW_FactionTarget.bind("npcfwSetPartyLumberDropSiteBounds")
local npcfwSetPartyLumberSawLogs = NPCFW_FactionTarget.bind("npcfwSetPartyLumberSawLogs")
local npcfwSetPartyLumberSettings = NPCFW_FactionTarget.bind("npcfwSetPartyLumberSettings")
local npcfwSetPartyLumberStockTargets = NPCFW_FactionTarget.bind("npcfwSetPartyLumberStockTargets")
local npcfwSetPartySafehouseName = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseName")
local npcfwSetPartySafehouseStorageTakingAllowed = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseStorageTakingAllowed")
local npcfwSetPartySafehouseWaterPermissions = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseWaterPermissions")
local npcfwSetSafehouseJob = NPCFW_FactionTarget.bind("npcfwSetSafehouseJob")

require "ISUI/ISCollapsableWindow"
require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/ISScrollingListBox"
require "ISUI/ISComboBox"
require "ISUI/ISTextEntryBox"
require "NPCFW_SafehouseSelection"
require "NPCFW_SafehouseStorage"
require "NPCFW_SafehouseStorageOverlay"
require "NPCFW_CookRequestUI"
require "NPCFW_GuardSelection"
require "NPCFW_ActivityLabels"
require "NPCFW_UIScale"
require "NPCFW_Gibberish"

local NATIVE_UIFONT = UIFont
local UIFont = setmetatable({}, {
    __index = function(_, key)
        if key == "Small" then return NPCFW_UIScale.factionFontSmall() end
        if key == "Medium" then return NPCFW_UIScale.factionFontMedium() end
        return NATIVE_UIFONT[key]
    end,
})

NPCFW_FactionManagementUI = ISCollapsableWindow:derive("NPCFW_FactionManagementUI")
NPCFW_SafehouseClaimUI = ISCollapsableWindow:derive("NPCFW_SafehouseClaimUI")
NPCFW_FarmingClaimUI = ISCollapsableWindow:derive("NPCFW_FarmingClaimUI")
NPCFW_LumberClaimUI = ISCollapsableWindow:derive("NPCFW_LumberClaimUI")
NPCFW_GuardClaimUI = ISCollapsableWindow:derive("NPCFW_GuardClaimUI")

local function factionPx(value)
    return NPCFW_UIScale.factionPx(value)
end

local function factionFontSmall()
    return NPCFW_UIScale.factionFontSmall()
end

local function factionFontMedium()
    return NPCFW_UIScale.factionFontMedium()
end

local function fitFactionText(value, font, maxWidth)
    local text = tostring(value or "")
    maxWidth = math.max(0, tonumber(maxWidth) or 0)
    if maxWidth <= 0 then return "" end
    if getTextManager():MeasureStringX(font, text) <= maxWidth then return text end
    while #text > 1 do
        text = string.sub(text, 1, #text - 1)
        if getTextManager():MeasureStringX(font, text .. "...") <= maxWidth then
            return text .. "..."
        end
    end
    return "..."
end
NPCFW_FactionManagementUI.fitText = fitFactionText

local function setButtonTitle(button, title)
    if not button then return end
    local width = button.getWidth and button:getWidth() or button.width or 0
    local inset = math.max(12, math.floor(width * 0.04))
    button:setTitle(fitFactionText(title, button.font or UIFont.Small, width - inset))
end

local FONT_HGT_SMALL
local FONT_HGT_MEDIUM
local BUTTON_HGT
local PAD
local MEMBER_JOB_TOP
local UI_SCHEMA_VERSION = 48
local DATA_REFRESH_INTERVAL_MS = 1000
local SELECTION_REFRESH_INTERVAL_MS = 100
local STORAGE_ROW_HEIGHT
local STORAGE_CARD_HEIGHT
local STORAGE_DRAWER_HEIGHT
local STORAGE_PREVIEW_INTERVAL_MS = 2000
local FARMING_ROW_HEIGHT
local FARMING_CARD_HEIGHT
local FARMING_DRAWER_HEIGHT
local FARMING_CLAIM_COMPACT_WIDTH
local FARMING_CLAIM_COMPACT_HEIGHT
local SAFEHOUSE_CLAIM_COMPACT_WIDTH
local SAFEHOUSE_CLAIM_COMPACT_HEIGHT
local LUMBER_CLAIM_COMPACT_WIDTH
local LUMBER_CLAIM_COMPACT_HEIGHT
local GUARD_CLAIM_COMPACT_WIDTH
local GUARD_CLAIM_COMPACT_HEIGHT

local function refreshFactionMetrics()
    FONT_HGT_SMALL = NPCFW_UIScale.fontHeight(factionFontSmall())
    FONT_HGT_MEDIUM = NPCFW_UIScale.fontHeight(factionFontMedium())
    BUTTON_HGT = math.max(
        FONT_HGT_SMALL + factionPx(8), factionPx(27))
    PAD = factionPx(10)
    MEMBER_JOB_TOP = PAD + FONT_HGT_MEDIUM + factionPx(8)
        + (FONT_HGT_SMALL + factionPx(5)) * 2
        + FONT_HGT_SMALL + factionPx(16)
    local cardLine = math.max(FONT_HGT_SMALL + factionPx(4), factionPx(19))
    STORAGE_CARD_HEIGHT = math.max(factionPx(92),
        factionPx(9) + cardLine * 4 + factionPx(10))
    STORAGE_ROW_HEIGHT = STORAGE_CARD_HEIGHT + factionPx(6)
    STORAGE_DRAWER_HEIGHT = factionPx(316)
    FARMING_ROW_HEIGHT = factionPx(116)
    FARMING_CARD_HEIGHT = factionPx(110)
    FARMING_DRAWER_HEIGHT = factionPx(118)
    FARMING_CLAIM_COMPACT_WIDTH = factionPx(460)
    FARMING_CLAIM_COMPACT_HEIGHT = factionPx(200)
    SAFEHOUSE_CLAIM_COMPACT_WIDTH = factionPx(460)
    SAFEHOUSE_CLAIM_COMPACT_HEIGHT = factionPx(154)
    LUMBER_CLAIM_COMPACT_WIDTH = factionPx(460)
    LUMBER_CLAIM_COMPACT_HEIGHT = factionPx(154)
    GUARD_CLAIM_COMPACT_WIDTH = factionPx(460)
    GUARD_CLAIM_COMPACT_HEIGHT = factionPx(180)
end

local function memberJobY(offset)
    return MEMBER_JOB_TOP + factionPx(offset or 0)
end

local function lumberJobRows()
    local line = FONT_HGT_SMALL + factionPx(5)
    local body = MEMBER_JOB_TOP + FONT_HGT_MEDIUM + factionPx(10)
    local outputButtons = body + line * 4
    local targets = outputButtons + BUTTON_HGT + factionPx(9)
    local targetLabels = targets + FONT_HGT_MEDIUM + factionPx(6)
    local targetInputs = targetLabels + FONT_HGT_SMALL + factionPx(4)
    local stock = targetInputs + BUTTON_HGT + factionPx(6)
    return {
        body = body,
        line = line,
        outputButtons = outputButtons,
        targets = targets,
        targetLabels = targetLabels,
        targetInputs = targetInputs,
        stock = stock,
        resume = stock + line,
    }
end

local function guardJobRows()
    local line = FONT_HGT_SMALL + factionPx(5)
    local focus = MEMBER_JOB_TOP + FONT_HGT_MEDIUM + factionPx(10)
    local focusButtons = focus + FONT_HGT_SMALL + factionPx(7)
    local areaButtons = focusButtons + BUTTON_HGT + factionPx(11)
    local status = areaButtons + BUTTON_HGT + factionPx(13)
    local firearm = status + line * 2 + factionPx(6)
    local magazines = firearm + BUTTON_HGT + factionPx(7)
    local detail = magazines + BUTTON_HGT + factionPx(7)
    local labelInset = math.max(0, math.floor((BUTTON_HGT - FONT_HGT_SMALL) / 2))
    return {
        focus = focus,
        focusButtons = focusButtons,
        areaButtons = areaButtons,
        status = status,
        route = status + line,
        firearm = firearm,
        firearmLabel = firearm + labelInset,
        magazines = magazines,
        magazinesLabel = magazines + labelInset,
        detail = detail,
        ammo = detail + line,
    }
end

refreshFactionMetrics()

local function factionTitleBarHeight(self)
    return math.max(factionPx(16), self.titleFontHgt + factionPx(1))
end

NPCFW_FactionManagementUI.titleBarHeight = factionTitleBarHeight
NPCFW_SafehouseClaimUI.titleBarHeight = factionTitleBarHeight
NPCFW_FarmingClaimUI.titleBarHeight = factionTitleBarHeight
NPCFW_LumberClaimUI.titleBarHeight = factionTitleBarHeight
NPCFW_GuardClaimUI.titleBarHeight = factionTitleBarHeight
local FARMING_LAYOUT_OPTIONS = {
    { id = "CLASSIC_ROWS", label = getText("IGUI_NPCFW_FactionManagementUI_ClassicRows") },
    { id = "DISEASE_SPACING", label = getText("IGUI_NPCFW_FactionManagementUI_DiseasePreventionSpacing") },
    { id = "TEND_EXISTING", label = getText("IGUI_NPCFW_FactionManagementUI_TendExistingPlots") },
}
local STORAGE_CONTENTS_PAGE_SIZE = 6
local STORAGE_ROLE_CATEGORIES = {
    { id = "FOOD", label = getText("IGUI_NPCFW_FactionManagementUI_Food"), roles = {
        "FOOD_GENERAL", "FOOD_READY", "FOOD_COOKED", "FOOD_FRESH", "FOOD_PANTRY",
        "FOOD_DRINKS", "FOOD_ALCOHOL",
    } },
    { id = "TOOLS", label = getText("IGUI_NPCFW_FactionManagementUI_Tools"), roles = {
        "TOOLS_GENERAL", "TOOLS_BUILDING", "TOOLS_MECHANICS",
        "TOOLS_METALWORK", "TOOLS_COOKING", "TOOLS_TAILORING",
    } },
    { id = "MATERIALS", label = getText("IGUI_NPCFW_FactionManagementUI_Mats"), roles = {
        "MATERIALS_GENERAL", "MATERIALS_WOOD", "MATERIALS_FASTENERS",
        "MATERIALS_METAL", "MATERIALS_ELECTRICAL", "MATERIALS_TEXTILE",
        "MATERIALS_ADHESIVE", "MATERIALS_MASONRY", "MATERIALS_PAINT",
        "MATERIALS_FUEL",
    } },
    { id = "FARMING", label = getText("IGUI_NPCFW_FactionManagementUI_Farm"), roles = {
        "TOOLS_FARMING", "FARMING_SEEDS", "FARMING_SUPPLIES", "FARMING_FEED", "FARMING_COMPOST",
    } },
    { id = "ARMORY", label = getText("IGUI_NPCFW_FactionManagementUI_Armory"), roles = {
        "WEAPONS", "WEAPONS_MELEE", "WEAPONS_FIREARMS", "AMMO", "AMMO_MAGAZINES", "WEAPONS_PARTS",
    } },
    { id = "EQUIPMENT", label = getText("IGUI_NPCFW_FactionManagementUI_Gear"), roles = {
        "CLOTHING", "CLOTHING_PROTECTIVE", "GEAR_BAGS", "GEAR_CONTAINERS", "CONTAINERS_EMPTY", "FURNITURE",
    } },
    { id = "HOUSEHOLD", label = getText("IGUI_NPCFW_FactionManagementUI_Home"), roles = {
        "HOUSEHOLD", "ELECTRONICS_DEVICES", "LIGHTING", "VEHICLE_PARTS", "SECURITY", "LIQUIDS_UNSAFE",
    } },
    { id = "OUTDOORS", label = getText("IGUI_NPCFW_FactionManagementUI_Outdoors"), roles = {
        "OUTDOORS_FISHING", "OUTDOORS_TRAPPING", "OUTDOORS_CAMPING",
    } },
    { id = "READING", label = getText("IGUI_NPCFW_FactionManagementUI_Leisure"), roles = {
        "BOOKS", "BOOKS_TRAINING", "BOOKS_RECIPES", "DOCUMENTS", "RECREATION", "KEEPSAKES", "TOBACCO",
    } },
    { id = "OTHER", label = getText("IGUI_NPCFW_FactionManagementUI_Other"), roles = {
        "GENERAL", "MEDICAL", "COOKING", "TRASH",
    } },
}
local JOB_FALLBACK = {
    { id = "NONE", label = getText("IGUI_NPCFW_FactionManagementUI_Idle") },
    { id = "COOK", label = getText("IGUI_NPCFW_FactionManagementUI_Cook") },
    { id = "HAULER", label = getText("IGUI_NPCFW_FactionManagementUI_Hauler") },
    { id = "LUMBERJACK", label = getText("IGUI_NPCFW_FactionManagementUI_Lumberjack") },
    { id = "FARMER", label = getText("IGUI_NPCFW_FactionManagementUI_Farmer") },
    { id = "GUARD", label = getText("IGUI_NPCFW_FactionManagementUI_Guard") },
}

local function humanizeTask(value)
    return NPCFW_DescribeActivity(value)
end

local function assignmentLabel(value)
    if value == "ACTIVE_PARTY" then return getText("IGUI_NPCFW_Common_Party") end
    if value == "BASE_RESIDENT" then return getText("IGUI_NPCFW_Common_Safehouse") end
    return getText("IGUI_NPCFW_Common_World")
end

local function memberColumns(width)
    return math.floor(width * 0.29), math.floor(width * 0.49),
        math.floor(width * 0.72)
end

local function getSummary()
    if not npcfwGetPartySafehouseSummary then return nil end
    local ok, summary = pcall(npcfwGetPartySafehouseSummary)
    if ok then return summary end
    return nil
end

local function addButton(self, internal, title, x, y, w, parent)
    parent = parent or self
    local button = ISButton:new(x, y, w, BUTTON_HGT, title, self, NPCFW_FactionManagementUI.onButton)
    button.internal = internal
    button:setFont(factionFontSmall())
    button:initialise()
    button:instantiate()
    setButtonTitle(button, title)
    parent:addChild(button)
    self.buttons[internal] = button
    return button
end

local function setButtonEnabled(button, enabled)
    if button then button:setEnable(enabled == true) end
end

local function setButtonVisible(button, visible)
    if button then button:setVisible(visible == true) end
end

local function styleLumberOutputButton(button, active)
    if not button then return end
    button.backgroundColor = active
        and { r = 0.10, g = 0.26, b = 0.11, a = 0.96 }
        or { r = 0.055, g = 0.062, b = 0.057, a = 0.90 }
    button.backgroundColorMouseOver = active
        and { r = 0.14, g = 0.34, b = 0.15, a = 0.98 }
        or { r = 0.11, g = 0.14, b = 0.11, a = 0.96 }
    button.borderColor = active
        and { r = 0.39, g = 0.76, b = 0.39, a = 0.96 }
        or { r = 0.24, g = 0.28, b = 0.25, a = 0.86 }
    button.textColor = active
        and { r = 0.90, g = 1.00, b = 0.88, a = 1.0 }
        or { r = 0.70, g = 0.73, b = 0.70, a = 1.0 }
end

local function setMainTabsAttached(self, attached)
    if not self or not self.buttons then return end
    for _, key in ipairs({ "TAB_SAFEHOUSE", "TAB_STORAGE", "TAB_MEMBERS" }) do
        local button = self.buttons[key]
        if button then
            if attached == true then
                if button:getParent() ~= self then self:addChild(button) end
                button:setVisible(true)
            else
                button:setVisible(false)
                if button:getParent() == self then self:removeChild(button) end
                button.parent = nil
            end
        end
    end
end

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return os.time() * 1000
end

local function toInt(value)
    return math.floor(tonumber(value) or 0)
end

function NPCFW_SafehouseClaimUI:new(player, owner, mode)
    local width = SAFEHOUSE_CLAIM_COMPACT_WIDTH
    local height = SAFEHOUSE_CLAIM_COMPACT_HEIGHT
    local x = math.max(factionPx(10),
        getCore():getScreenWidth() - width - factionPx(18))
    local o = ISCollapsableWindow.new(self, x, factionPx(36), width, height)
    o.player = player
    o.ownerUI = owner
    o.claimMode = mode == "expand" and "expand" or "claim"
    o.title = o.claimMode == "expand"
        and getText("IGUI_NPCFW_FactionManagementUI_ExpandSafehouseArea") or getText("IGUI_NPCFW_FactionManagementUI_SafehouseAreaClaim")
    o.titleFont = factionFontMedium()
    o.titleBarFont = o.titleFont
    o.title = NPCFW_FactionTarget.title(o.title)
    o.titleFontHgt = getTextManager():getFontHeight(o.titleFont)
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.backgroundColor = { r = 0.025, g = 0.032, b = 0.026, a = 1.0 }
    return o
end

function NPCFW_SafehouseClaimUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    if self.pinButton then self.pinButton:setVisible(false) end
    if self.collapseButton then self.collapseButton:setVisible(false) end

    local actionY = self.height - BUTTON_HGT - PAD
    local halfW = math.floor((self.width - PAD * 3) / 2)
    self.confirmButton = ISButton:new(
        PAD, actionY, halfW, BUTTON_HGT,
        self.claimMode == "expand" and getText("IGUI_NPCFW_FactionManagementUI_AddArea") or getText("IGUI_NPCFW_FactionManagementUI_SaveSafehouseArea"),
        self, NPCFW_SafehouseClaimUI.onButton)
    self.confirmButton:setFont(factionFontSmall())
    self.confirmButton.internal = "CONFIRM"
    self.confirmButton:initialise()
    self.confirmButton:instantiate()
    self:addChild(self.confirmButton)

    self.cancelButton = ISButton:new(
        PAD * 2 + halfW, actionY,
        self.width - PAD * 3 - halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_Cancel"), self, NPCFW_SafehouseClaimUI.onButton)
    self.cancelButton:setFont(factionFontSmall())
    self.cancelButton.internal = "CANCEL"
    self.cancelButton:initialise()
    self.cancelButton:instantiate()
    self:addChild(self.cancelButton)
end

function NPCFW_SafehouseClaimUI:finish(saved)
    local owner = self.ownerUI
    self.ownerUI = nil
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_SafehouseClaimUI.instance == self then
        NPCFW_SafehouseClaimUI.instance = nil
    end
    if owner then
        owner.safehouseClaimWindow = nil
        owner:setVisible(true)
        owner:refresh()
        owner:bringToTop()
    end
end

function NPCFW_SafehouseClaimUI:onButton(button)
    if not button then return end
    if button.internal == "CONFIRM" then
        local saved = NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.Confirm(self.player) or nil
        if saved then self:finish(saved) end
    elseif button.internal == "CANCEL" then
        if NPCFW_SafehouseSelection then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        self:finish(nil)
    end
end

function NPCFW_SafehouseClaimUI:close()
    if NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.IsActive
            and NPCFW_SafehouseSelection.IsActive()
            and NPCFW_SafehouseSelection.GetActiveMode
            and NPCFW_SafehouseSelection.GetActiveMode() == self.claimMode then
        NPCFW_SafehouseSelection.Cancel(self.player)
    end
    self:finish(nil)
end

function NPCFW_SafehouseClaimUI:prerender()
    ISCollapsableWindow.prerender(self)
    local activeMode = NPCFW_SafehouseSelection
        and NPCFW_SafehouseSelection.GetActiveMode
        and NPCFW_SafehouseSelection.GetActiveMode() or nil
    if activeMode ~= self.claimMode then
        self:finish(nil)
        return
    end

    local status = NPCFW_SafehouseSelection.GetPendingStatusLabel
        and NPCFW_SafehouseSelection.GetPendingStatusLabel()
        or getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToDefineTheSafehouseBoundary")
    local th = self:titleBarHeight()
    self:drawRect(1, th, self:getWidth() - 2, self:getHeight() - th - 1,
        1.0, 0.025, 0.032, 0.026)
    self:drawText(fitFactionText(status, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(12),
        0.78, 0.88, 0.72, 1, UIFont.Small)
    self.confirmButton:setEnable(
        NPCFW_SafehouseSelection.CanConfirm
            and NPCFW_SafehouseSelection.CanConfirm() == true)
    setButtonTitle(self.confirmButton,
        NPCFW_SafehouseSelection.GetPendingActionLabel
            and NPCFW_SafehouseSelection.GetPendingActionLabel()
            or self.claimMode == "expand" and getText("IGUI_NPCFW_FactionManagementUI_AddArea") or getText("IGUI_NPCFW_FactionManagementUI_SaveSafehouseArea"))
end

function NPCFW_SafehouseClaimUI.Open(player, owner, mode)
    refreshFactionMetrics()
    if NPCFW_SafehouseClaimUI.instance then
        NPCFW_SafehouseClaimUI.instance:close()
    end
    if NPCFW_FarmingClaimUI.instance then
        NPCFW_FarmingClaimUI.instance:close()
    end
    if NPCFW_LumberClaimUI.instance then
        NPCFW_LumberClaimUI.instance:close()
    end
    if owner then owner:setVisible(false) end
    local ui = NPCFW_SafehouseClaimUI:new(player, owner, mode)
    ui:initialise()
    ui:createChildren()
    ui:addToUIManager()
    ui:bringToTop()
    NPCFW_SafehouseClaimUI.instance = ui
    if owner then owner.safehouseClaimWindow = ui end
    return ui
end

function NPCFW_FarmingClaimUI:new(player, owner)
    local width = FARMING_CLAIM_COMPACT_WIDTH
    local height = FARMING_CLAIM_COMPACT_HEIGHT
    local x = math.max(factionPx(10),
        getCore():getScreenWidth() - width - factionPx(18))
    local o = ISCollapsableWindow.new(self, x, factionPx(36), width, height)
    o.player = player
    o.ownerUI = owner
    o.title = getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaClaim")
    o.titleFont = factionFontMedium()
    o.titleBarFont = o.titleFont
    o.title = NPCFW_FactionTarget.title(o.title)
    o.titleFontHgt = getTextManager():getFontHeight(o.titleFont)
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.backgroundColor = { r = 0.025, g = 0.032, b = 0.026, a = 1.0 }
    return o
end

function NPCFW_FarmingClaimUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    if self.pinButton then self.pinButton:setVisible(false) end
    if self.collapseButton then self.collapseButton:setVisible(false) end

    local th = self:titleBarHeight()
    self.layoutCombo = ISComboBox:new(
        PAD, th + factionPx(39), self.width - PAD * 2, BUTTON_HGT, self,
        NPCFW_FarmingClaimUI.onLayoutChanged)
    self.layoutCombo.font = factionFontSmall()
    self.layoutCombo:initialise()
    self.layoutCombo:instantiate()
    for _, option in ipairs(FARMING_LAYOUT_OPTIONS) do
        self.layoutCombo:addOptionWithData(option.label, option.id)
    end
    self:addChild(self.layoutCombo)

    local actionY = self.height - BUTTON_HGT - PAD
    local halfW = math.floor((self.width - PAD * 3) / 2)
    self.confirmButton = ISButton:new(
        PAD, actionY, halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_CreateFarmingArea"), self, NPCFW_FarmingClaimUI.onButton)
    self.confirmButton:setFont(factionFontSmall())
    self.confirmButton.internal = "CONFIRM"
    self.confirmButton:initialise()
    self.confirmButton:instantiate()
    self:addChild(self.confirmButton)

    self.cancelButton = ISButton:new(
        PAD * 2 + halfW, actionY,
        self.width - PAD * 3 - halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_Cancel"), self, NPCFW_FarmingClaimUI.onButton)
    self.cancelButton:setFont(factionFontSmall())
    self.cancelButton.internal = "CANCEL"
    self.cancelButton:initialise()
    self.cancelButton:instantiate()
    self:addChild(self.cancelButton)
end

function NPCFW_FarmingClaimUI:onLayoutChanged(combo)
    if self.suppressLayoutChange or not combo or combo:isEmpty()
            or not NPCFW_SafehouseSelection
            or not NPCFW_SafehouseSelection.SetPendingFarmingLayoutMode then return end
    NPCFW_SafehouseSelection.SetPendingFarmingLayoutMode(
        tostring(combo:getSelectedData() or "CLASSIC_ROWS"))
end

function NPCFW_FarmingClaimUI:finish(saved)
    local owner = self.ownerUI
    self.ownerUI = nil
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_FarmingClaimUI.instance == self then
        NPCFW_FarmingClaimUI.instance = nil
    end
    if owner then
        owner.farmingClaimWindow = nil
        if saved and type(saved) == "string" then
            owner.selectedFarmingAreaId = saved
            owner.farmingExpandedId = saved
        end
        owner:setVisible(true)
        owner:refresh()
        owner:bringToTop()
    end
end

function NPCFW_FarmingClaimUI:onButton(button)
    if not button then return end
    if button.internal == "CONFIRM" then
        local saved = NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.Confirm(self.player) or nil
        if saved then self:finish(saved) end
    elseif button.internal == "CANCEL" then
        if NPCFW_SafehouseSelection then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        self:finish(nil)
    end
end

function NPCFW_FarmingClaimUI:close()
    if NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.IsActive
            and NPCFW_SafehouseSelection.IsActive()
            and NPCFW_SafehouseSelection.GetActiveMode
            and NPCFW_SafehouseSelection.GetActiveMode() == "farming" then
        NPCFW_SafehouseSelection.Cancel(self.player)
    end
    self:finish(nil)
end

function NPCFW_FarmingClaimUI:prerender()
    ISCollapsableWindow.prerender(self)
    local active = NPCFW_SafehouseSelection
        and NPCFW_SafehouseSelection.IsActive
        and NPCFW_SafehouseSelection.IsActive() == true
        and NPCFW_SafehouseSelection.GetActiveMode
        and NPCFW_SafehouseSelection.GetActiveMode() == "farming"
    if not active then
        self:finish(nil)
        return
    end

    local mode = NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode
        and NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode()
        or "CLASSIC_ROWS"
    self.suppressLayoutChange = true
    self.layoutCombo:setSelectedData(mode)
    self.suppressLayoutChange = false

    local status = NPCFW_SafehouseSelection.GetPendingStatusLabel
        and NPCFW_SafehouseSelection.GetPendingStatusLabel()
        or getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToDefineTheFarmingBoundary")
    local description = mode == "DISEASE_SPACING"
        and getText("IGUI_NPCFW_FactionManagementUI_OneEmptyTileSurroundsEveryPlotIncludingDiagonals")
        or mode == "TEND_EXISTING"
        and getText("IGUI_NPCFW_FactionManagementUI_UsesExistingFurrowsAndPlantsOnlyCreatesNoNewPlots")
        or getText("IGUI_NPCFW_FactionManagementUI_OneTilePlantingRowsSeparatedByOneTileWalkingRows")
    local th = self:titleBarHeight()
    -- b42 can keep stale text pixels when a combo changes without a full invalidate.
    -- repaint the claim body before the new status and mode text, because native children
    -- draw after prerender.
    self:drawRect(1, th, self:getWidth() - 2, self:getHeight() - th - 1,
        1.0, 0.025, 0.032, 0.026)
    self:drawText(fitFactionText(status, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(10),
        0.78, 0.88, 0.72, 1, UIFont.Small)
    self:drawText(fitFactionText(description, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(69),
        0.64, 0.72, 0.66, 1, UIFont.Small)
    self.confirmButton:setEnable(
        NPCFW_SafehouseSelection.CanConfirm
            and NPCFW_SafehouseSelection.CanConfirm() == true)
    setButtonTitle(self.confirmButton,
        NPCFW_SafehouseSelection.GetPendingActionLabel
            and NPCFW_SafehouseSelection.GetPendingActionLabel()
            or getText("IGUI_NPCFW_FactionManagementUI_CreateFarmingArea"))
end

function NPCFW_FarmingClaimUI.Open(player, owner)
    refreshFactionMetrics()
    if NPCFW_FarmingClaimUI.instance then
        NPCFW_FarmingClaimUI.instance:close()
    end
    if NPCFW_SafehouseClaimUI.instance then
        NPCFW_SafehouseClaimUI.instance:close()
    end
    if NPCFW_LumberClaimUI.instance then
        NPCFW_LumberClaimUI.instance:close()
    end
    if owner then owner:setVisible(false) end
    local ui = NPCFW_FarmingClaimUI:new(player, owner)
    ui:initialise()
    ui:createChildren()
    ui:addToUIManager()
    ui:bringToTop()
    NPCFW_FarmingClaimUI.instance = ui
    if owner then owner.farmingClaimWindow = ui end
    return ui
end

function NPCFW_LumberClaimUI:new(player, owner, mode)
    local width = LUMBER_CLAIM_COMPACT_WIDTH
    local height = LUMBER_CLAIM_COMPACT_HEIGHT
    local x = math.max(factionPx(10),
        getCore():getScreenWidth() - width - factionPx(18))
    local o = ISCollapsableWindow.new(self, x, factionPx(36), width, height)
    o.player = player
    o.ownerUI = owner
    if mode == "corpse" then
        o.claimMode = "corpse"
        o.title = getText("IGUI_NPCFW_FactionManagementUI_CorpseDropsiteClaim")
    elseif mode == "lumber_drop" then
        o.claimMode = "lumber_drop"
        o.title = getText("IGUI_NPCFW_FactionManagementUI_LumberDropsiteClaim")
    else
        o.claimMode = "lumber"
        o.title = getText("IGUI_NPCFW_FactionManagementUI_LumberAreaClaim")
    end
    o.titleFont = factionFontMedium()
    o.titleBarFont = o.titleFont
    o.title = NPCFW_FactionTarget.title(o.title)
    o.titleFontHgt = getTextManager():getFontHeight(o.titleFont)
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.backgroundColor = { r = 0.032, g = 0.029, b = 0.024, a = 1.0 }
    return o
end

function NPCFW_LumberClaimUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    if self.pinButton then self.pinButton:setVisible(false) end
    if self.collapseButton then self.collapseButton:setVisible(false) end

    local actionY = self.height - BUTTON_HGT - PAD
    local halfW = math.floor((self.width - PAD * 3) / 2)
    self.confirmButton = ISButton:new(
        PAD, actionY, halfW, BUTTON_HGT,
        self.claimMode == "corpse" and getText("IGUI_NPCFW_FactionManagementUI_SaveCorpseZone")
            or self.claimMode == "lumber_drop" and getText("IGUI_NPCFW_FactionManagementUI_SaveDropsite")
            or getText("IGUI_NPCFW_FactionManagementUI_SaveLumberArea"),
        self, NPCFW_LumberClaimUI.onButton)
    self.confirmButton:setFont(factionFontSmall())
    self.confirmButton.internal = "CONFIRM"
    self.confirmButton:initialise()
    self.confirmButton:instantiate()
    self:addChild(self.confirmButton)

    self.cancelButton = ISButton:new(
        PAD * 2 + halfW, actionY,
        self.width - PAD * 3 - halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_Cancel"), self, NPCFW_LumberClaimUI.onButton)
    self.cancelButton:setFont(factionFontSmall())
    self.cancelButton.internal = "CANCEL"
    self.cancelButton:initialise()
    self.cancelButton:instantiate()
    self:addChild(self.cancelButton)
end

function NPCFW_LumberClaimUI:finish(saved)
    local owner = self.ownerUI
    self.ownerUI = nil
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_LumberClaimUI.instance == self then
        NPCFW_LumberClaimUI.instance = nil
    end
    if owner then
        owner.lumberClaimWindow = nil
        owner:setVisible(true)
        owner:refresh()
        owner:bringToTop()
    end
end

function NPCFW_LumberClaimUI:onButton(button)
    if not button then return end
    if button.internal == "CONFIRM" then
        local saved = NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.Confirm(self.player) or nil
        if saved then self:finish(saved) end
    elseif button.internal == "CANCEL" then
        if NPCFW_SafehouseSelection then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        self:finish(nil)
    end
end

function NPCFW_LumberClaimUI:close()
    if NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.IsActive
            and NPCFW_SafehouseSelection.IsActive()
            and NPCFW_SafehouseSelection.GetActiveMode
            and NPCFW_SafehouseSelection.GetActiveMode() == self.claimMode then
        NPCFW_SafehouseSelection.Cancel(self.player)
    end
    self:finish(nil)
end

function NPCFW_LumberClaimUI:prerender()
    ISCollapsableWindow.prerender(self)
    local activeMode = NPCFW_SafehouseSelection
        and NPCFW_SafehouseSelection.GetActiveMode
        and NPCFW_SafehouseSelection.GetActiveMode() or nil
    if activeMode ~= self.claimMode then
        self:finish(nil)
        return
    end

    local status = NPCFW_SafehouseSelection.GetPendingStatusLabel
        and NPCFW_SafehouseSelection.GetPendingStatusLabel()
        or self.claimMode == "corpse"
        and getText("IGUI_NPCFW_FactionManagementUI_ClickOneFloorTileOutsideTheSafehouse")
        or self.claimMode == "lumber_drop"
        and getText("IGUI_NPCFW_FactionManagementUI_DragAcrossFloorTilesToDefineTheLumberDropsite")
        or getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToDefineTheLumberArea")
    local help = self.claimMode == "corpse"
        and getText("IGUI_NPCFW_FactionManagementUI_TheSelectedTileBecomesTheSafehouseCorpseDropsite")
        or self.claimMode == "lumber_drop"
        and getText("IGUI_NPCFW_FactionManagementUI_LogsAndPlanksFillThisAreaFirstThenNearbyUsableFloorSpace")
        or getText("IGUI_NPCFW_FactionManagementUI_TheSelectedRectangleBecomesTheSingleLumberWorkArea")
    local th = self:titleBarHeight()
    self:drawRect(1, th, self:getWidth() - 2, self:getHeight() - th - 1,
        1.0, 0.032, 0.029, 0.024)
    self:drawText(fitFactionText(status, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(12),
        0.88, 0.79, 0.62, 1, UIFont.Small)
    self:drawText(fitFactionText(help, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(42),
        0.68, 0.66, 0.60, 1, UIFont.Small)
    self.confirmButton:setEnable(
        NPCFW_SafehouseSelection.CanConfirm
            and NPCFW_SafehouseSelection.CanConfirm() == true)
    setButtonTitle(self.confirmButton,
        NPCFW_SafehouseSelection.GetPendingActionLabel
            and NPCFW_SafehouseSelection.GetPendingActionLabel()
            or self.claimMode == "corpse" and getText("IGUI_NPCFW_FactionManagementUI_SaveCorpseZone")
            or self.claimMode == "lumber_drop" and getText("IGUI_NPCFW_FactionManagementUI_SaveDropsite")
            or getText("IGUI_NPCFW_FactionManagementUI_SaveLumberArea"))
end

function NPCFW_LumberClaimUI.Open(player, owner, mode)
    refreshFactionMetrics()
    if NPCFW_LumberClaimUI.instance then
        NPCFW_LumberClaimUI.instance:close()
    end
    if NPCFW_SafehouseClaimUI.instance then
        NPCFW_SafehouseClaimUI.instance:close()
    end
    if NPCFW_FarmingClaimUI.instance then
        NPCFW_FarmingClaimUI.instance:close()
    end
    if owner then owner:setVisible(false) end
    local ui = NPCFW_LumberClaimUI:new(player, owner, mode)
    ui:initialise()
    ui:createChildren()
    ui:addToUIManager()
    ui:bringToTop()
    NPCFW_LumberClaimUI.instance = ui
    if owner then owner.lumberClaimWindow = ui end
    return ui
end

function NPCFW_GuardClaimUI:new(player, owner, mode)
    local width = GUARD_CLAIM_COMPACT_WIDTH
    local height = GUARD_CLAIM_COMPACT_HEIGHT
    local x = math.max(factionPx(10),
        getCore():getScreenWidth() - width - factionPx(18))
    local o = ISCollapsableWindow.new(self, x, factionPx(36), width, height)
    o.player = player
    o.ownerUI = owner
    o.claimMode = mode == "PATROL" and "PATROL" or "GUARD_POST"
    o.title = o.claimMode == "PATROL"
        and getText("IGUI_NPCFW_FactionManagementUI_PatrolRouteClaim")
        or getText("IGUI_NPCFW_FactionManagementUI_GuardPostClaim")
    o.titleFont = factionFontMedium()
    o.titleBarFont = o.titleFont
    o.title = NPCFW_FactionTarget.title(o.title)
    o.titleFontHgt = getTextManager():getFontHeight(o.titleFont)
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.backgroundColor = { r = 0.026, g = 0.030, b = 0.032, a = 1.0 }
    return o
end

function NPCFW_GuardClaimUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    if self.pinButton then self.pinButton:setVisible(false) end
    if self.collapseButton then self.collapseButton:setVisible(false) end

    local actionY = self.height - BUTTON_HGT - PAD
    local halfW = math.floor((self.width - PAD * 3) / 2)
    self.confirmButton = ISButton:new(
        PAD, actionY, halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_SaveAssignment"),
        self, NPCFW_GuardClaimUI.onButton)
    self.confirmButton:setFont(factionFontSmall())
    self.confirmButton.internal = "CONFIRM"
    self.confirmButton:initialise()
    self.confirmButton:instantiate()
    self:addChild(self.confirmButton)

    self.cancelButton = ISButton:new(
        PAD * 2 + halfW, actionY,
        self.width - PAD * 3 - halfW, BUTTON_HGT,
        getText("IGUI_NPCFW_FactionManagementUI_Cancel"), self, NPCFW_GuardClaimUI.onButton)
    self.cancelButton:setFont(factionFontSmall())
    self.cancelButton.internal = "CANCEL"
    self.cancelButton:initialise()
    self.cancelButton:instantiate()
    self:addChild(self.cancelButton)
end

function NPCFW_GuardClaimUI:finish(saved)
    local owner = self.ownerUI
    self.ownerUI = nil
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_GuardClaimUI.instance == self then
        NPCFW_GuardClaimUI.instance = nil
    end
    if owner then
        owner.guardClaimWindow = nil
        owner:setVisible(true)
        owner:refresh()
        owner:bringToTop()
    end
end

function NPCFW_GuardClaimUI:onButton(button)
    if not button then return end
    if button.internal == "CONFIRM" then
        local saved = NPCFW_GuardSelection
            and NPCFW_GuardSelection.Confirm(self.player) or nil
        if saved then self:finish(saved) end
    elseif button.internal == "CANCEL" then
        if NPCFW_GuardSelection then
            NPCFW_GuardSelection.Cancel(self.player)
        end
        self:finish(nil)
    end
end

function NPCFW_GuardClaimUI:close()
    if NPCFW_GuardSelection
            and NPCFW_GuardSelection.IsActive
            and NPCFW_GuardSelection.IsActive(self.npcId) then
        NPCFW_GuardSelection.Cancel(self.player)
    end
    self:finish(nil)
end

function NPCFW_GuardClaimUI:prerender()
    ISCollapsableWindow.prerender(self)
    if not NPCFW_GuardSelection
            or not NPCFW_GuardSelection.IsActive
            or not NPCFW_GuardSelection.IsActive(self.npcId) then
        self:finish(nil)
        return
    end

    local status = NPCFW_GuardSelection.GetPendingStatusLabel
        and NPCFW_GuardSelection.GetPendingStatusLabel()
        or self.claimMode == "PATROL"
        and getText("IGUI_NPCFW_GuardSelection_DragAcrossTheFirstRouteTile")
        or getText("IGUI_NPCFW_GuardSelection_DragAcrossTheGuardPostTiles")
    local th = self:titleBarHeight()
    self:drawRect(1, th, self:getWidth() - 2, self:getHeight() - th - 1,
        1.0, 0.026, 0.030, 0.032)
    self:drawText(fitFactionText(status, UIFont.Small, self:getWidth() - PAD * 2),
        PAD, th + factionPx(12),
        0.92, 0.82, 0.62, 1, UIFont.Small)
    self.confirmButton:setEnable(
        NPCFW_GuardSelection.CanConfirm
            and NPCFW_GuardSelection.CanConfirm() == true)
end

function NPCFW_GuardClaimUI.Open(player, owner, mode, npcId)
    refreshFactionMetrics()
    if NPCFW_GuardClaimUI.instance then
        NPCFW_GuardClaimUI.instance:close()
    end
    if NPCFW_SafehouseClaimUI.instance then
        NPCFW_SafehouseClaimUI.instance:close()
    end
    if NPCFW_FarmingClaimUI.instance then
        NPCFW_FarmingClaimUI.instance:close()
    end
    if NPCFW_LumberClaimUI.instance then
        NPCFW_LumberClaimUI.instance:close()
    end
    if owner then owner:setVisible(false) end
    local ui = NPCFW_GuardClaimUI:new(player, owner, mode)
    ui.npcId = tostring(npcId)
    ui:initialise()
    ui:createChildren()
    ui:addToUIManager()
    ui:bringToTop()
    NPCFW_GuardClaimUI.instance = ui
    if owner then owner.guardClaimWindow = ui end
    return ui
end

local function stockTargetText(current, target)
    local count = math.max(0, toInt(current))
    local limit = math.max(0, toInt(target))
    return tostring(count) .. " / " .. (limit > 0 and tostring(limit) or "unlimited")
end

local function summarySignature(summary)
    if not summary then return "none" end
    local parts = {
        tostring(summary.hasSafehouse == true),
        tostring(summary.minX or ""), tostring(summary.minY or ""),
        tostring(summary.maxX or ""), tostring(summary.maxY or ""),
        tostring(summary.areaCount or ""), tostring(summary.squareCount or ""),
        tostring(summary.floorLevelCount or ""),
        tostring(summary.storageCount or summary.containerCount or ""),
        tostring(summary.waterSourceCount or ""),
        tostring(summary.hasCorpseZone == true),
        tostring(summary.corpseZone and summary.corpseZone.x or ""),
        tostring(summary.corpseZone and summary.corpseZone.y or ""),
        tostring(summary.corpseZone and summary.corpseZone.z or ""),
        tostring(summary.hasLumberArea == true),
        tostring(summary.lumberAreaEnabled == true),
        tostring(summary.lumberSawLogs == true),
        tostring(summary.lumberArea and summary.lumberArea.x1 or ""),
        tostring(summary.lumberArea and summary.lumberArea.y1 or ""),
        tostring(summary.lumberArea and summary.lumberArea.x2 or ""),
        tostring(summary.lumberArea and summary.lumberArea.y2 or ""),
        tostring(summary.lumberArea and summary.lumberArea.z or ""),
        tostring(summary.hasLumberDropSite == true),
        tostring(summary.lumberDropSiteX or ""),
        tostring(summary.lumberDropSiteY or ""),
        tostring(summary.lumberDropSiteZ or ""),
        tostring(summary.lumberTargetLogs or ""),
        tostring(summary.lumberTargetPlanks or ""),
        tostring(summary.lumberStockLogs or ""),
        tostring(summary.lumberStockPlanks or ""),
        tostring(summary.lumberStockScanComplete),
        tostring(summary.lumberTreeCount or ""),
        tostring(summary.lumberScanComplete),
        tostring(summary.lumberLoadedTileCount or ""),
        tostring(summary.hasFarmingArea == true),
        tostring(summary.farmingAreaEnabled == true),
        tostring(summary.farmingArea and summary.farmingArea.x1 or ""),
        tostring(summary.farmingArea and summary.farmingArea.y1 or ""),
        tostring(summary.farmingArea and summary.farmingArea.x2 or ""),
        tostring(summary.farmingArea and summary.farmingArea.y2 or ""),
        tostring(summary.farmingArea and summary.farmingArea.z or ""),
        tostring(summary.farmingAreaTileCount or ""),
    }
    local i = 1
    while summary.farmingAreas and summary.farmingAreas[i] do
        local area = summary.farmingAreas[i]
        parts[#parts + 1] = table.concat({
            "F", tostring(area.id or ""), tostring(area.enabled == true),
            tostring(area.cropPolicy or "AUTO"),
            tostring(area.layoutMode or "CLASSIC_ROWS"),
            tostring(area.waitUntilSeedBearing == true), tostring(area.x1 or ""),
            tostring(area.y1 or ""), tostring(area.x2 or ""),
            tostring(area.y2 or ""), tostring(area.z or ""),
        }, ":")
        i = i + 1
    end
    i = 1
    while summary.storages and summary.storages[i] do
        local entry = summary.storages[i]
        parts[#parts + 1] = table.concat({
            "S", tostring(entry.key or ""), tostring(entry.role or ""),
            tostring(entry.label or entry.containerType or ""),
            tostring(entry.x or ""), tostring(entry.y or ""), tostring(entry.z or ""),
            tostring(entry.objectIndex or ""), tostring(entry.containerIndex or ""),
            tostring(entry.valid), tostring(entry.itemCount or ""),
            tostring(entry.usedCapacity or ""), tostring(entry.capacity or ""),
            tostring(entry.allowTakingItems ~= false),
            tostring(entry.itemTypes or ""), tostring(entry.filterMode or ""),
        }, ":")
        i = i + 1
    end
    i = 1
    while summary.waterSources and summary.waterSources[i] do
        local entry = summary.waterSources[i]
        parts[#parts + 1] = table.concat({
            "W", tostring(entry.key or ""), tostring(entry.label or entry.objectName or ""),
            tostring(entry.x or ""), tostring(entry.y or ""), tostring(entry.z or ""),
            tostring(entry.objectIndex or ""),
            tostring(entry.valid), tostring(entry.waterAmount or ""),
            tostring(entry.allowCooking ~= false),
            tostring(entry.allowDrinking ~= false),
            tostring(entry.allowBathing ~= false),
        }, ":")
        i = i + 1
    end
    return table.concat(parts, "|")
end

local function rosterSignature(entries)
    local parts = {}
    for _, entry in ipairs(entries or {}) do
        parts[#parts + 1] = table.concat({
            tostring(entry.npcId or ""), tostring(entry.displayName or ""),
            tostring(entry.assignment or ""), tostring(entry.safehouseJob or ""),
            tostring(entry.safehouseJobLabel or ""), tostring(entry.currentSafehouseTask or ""),
            tostring(entry.isPartyMember == true), tostring(entry.isBaseResident == true),
            tostring(entry.isLive == true),
        }, ":")
    end
    return table.concat(parts, "|")
end

local function tableRows(luaTable)
    local rows = {}
    local i = 1
    while luaTable and luaTable[i] do
        table.insert(rows, luaTable[i])
        i = i + 1
    end
    return rows
end

local function getJobOptions()
    if npcfwGetSafehouseJobDefs then
        local ok, jobs = pcall(npcfwGetSafehouseJobDefs)
        if ok then
            local result = {}
            for _, job in ipairs(tableRows(jobs)) do
                table.insert(result, {
                    id = tostring(job.id or "NONE"),
            label = tostring(job.label or job.id or getText("IGUI_NPCFW_Common_Idle")),
                })
            end
            if #result > 0 then return result end
        end
    end
    return JOB_FALLBACK
end

local function getNpcObject(npcId)
    if not npcId or not npcfwGetNPC then return nil end
    local ok, npc = pcall(npcfwGetNPC, npcId)
    if ok then return npc end
    return nil
end

local function rosterEntries()
    local result = {}
    if not npcfwGetPlayerFactionRoster then return result end

    local ok, roster = pcall(npcfwGetPlayerFactionRoster)
    if not ok or not roster then return result end

    for _, entry in ipairs(tableRows(roster)) do
        local assignment = tostring(entry.assignment or "WORLD")
        local job = tostring(entry.safehouseJob or "NONE")
        table.insert(result, {
            npcId = tostring(entry.npcId or ""),
            displayName = tostring(entry.displayName or getText("IGUI_NPCFW_Common_NPC")),
            assignment = assignment,
            isPartyMember = entry.isPartyMember == true,
            isBaseResident = entry.isBaseResident == true,
            isLive = entry.isLive == true,
            safehouseJob = job,
            safehouseJobLabel = tostring(entry.safehouseJobLabel or job),
            currentSafehouseTask = tostring(entry.currentSafehouseTask or "IDLE"),
            -- must copy this field or the hauler toggle can never see the saved flag
            haulerLootGround = entry.haulerLootGround == true,
        })
    end

    local order = { ACTIVE_PARTY = 1, BASE_RESIDENT = 2, WORLD = 3 }
    table.sort(result, function(a, b)
        local ao = order[a.assignment] or 9
        local bo = order[b.assignment] or 9
        if ao == bo then return a.displayName < b.displayName end
        return ao < bo
    end)

    return result
end

local function storageEntryRank(entry)
    if entry.kind == "WATER_SOURCE" then return 4 end
    local role = tostring(entry.role or "")
    if string.find(role, "FOOD", 1, true) then return 1 end
    if string.find(role, "TOOLS", 1, true) then return 2 end
    if string.find(role, "COOKING", 1, true) then return 3 end
    return 5
end

local function storageEntries(summary)
    local result = {}
    if not summary then return result end

    local storages = summary.storages
    local i = 1
    while storages and storages[i] do
        local entry = storages[i]
        local roleLabel = NPCFW_SafehouseStorage.GetEntryLabel(entry)
        local roleIcons = NPCFW_SafehouseStorage.GetEntryIcons(entry)
        local label = entry.label or entry.containerType or getText("IGUI_NPCFW_Common_Container")
        local coords = tostring(math.floor(tonumber(entry.x or 0)))
            .. "," .. tostring(math.floor(tonumber(entry.y or 0)))
            .. "," .. tostring(math.floor(tonumber(entry.z or 0)))
        table.insert(result, {
            kind = "STORAGE",
            key = entry.key,
            listKey = "STORAGE:" .. tostring(entry.key or ""),
            role = entry.role,
            roleLabel = roleLabel,
            roleIcons = roleIcons,
            itemTypes = entry.itemTypes,
            filterMode = entry.filterMode,
            hasItemFilter = entry.hasItemFilter,
            title = label,
            subtitle = coords .. "  #" .. tostring(entry.objectIndex or "?") .. ":" .. tostring(entry.containerIndex or "?"),
            valid = entry.valid ~= false,
            itemCount = math.max(0, math.floor(tonumber(entry.itemCount or 0) or 0)),
            usedCapacity = math.max(0, tonumber(entry.usedCapacity or 0) or 0),
            capacity = math.max(0, tonumber(entry.capacity or 0) or 0),
            allowTakingItems = entry.allowTakingItems ~= false,
            objectIndex = tonumber(entry.objectIndex),
            containerIndex = tonumber(entry.containerIndex),
            containerType = entry.containerType,
            spriteName = entry.spriteName,
            x = tonumber(entry.x), y = tonumber(entry.y), z = tonumber(entry.z),
        })
        i = i + 1
    end

    local waterSources = summary.waterSources
    i = 1
    while waterSources and waterSources[i] do
        local entry = waterSources[i]
        local label = entry.label or entry.objectName or getText("IGUI_NPCFW_FactionManagementUI_WaterSource_2")
        local coords = tostring(math.floor(tonumber(entry.x or 0)))
            .. "," .. tostring(math.floor(tonumber(entry.y or 0)))
            .. "," .. tostring(math.floor(tonumber(entry.z or 0)))
        table.insert(result, {
            kind = "WATER_SOURCE",
            key = entry.key,
            listKey = "WATER_SOURCE:" .. tostring(entry.key or ""),
            role = "WATER_SOURCE",
            roleLabel = getText("IGUI_NPCFW_FactionManagementUI_WaterSource_2"),
            roleIcons = NPCFW_SafehouseStorage.GetWaterSourceIcons(entry),
            title = label,
            subtitle = coords .. "  #" .. tostring(entry.objectIndex or "?"),
            valid = entry.valid ~= false,
            waterAmount = math.max(0, tonumber(entry.waterAmount or 0) or 0),
            allowCooking = entry.allowCooking ~= false,
            allowDrinking = entry.allowDrinking ~= false,
            allowBathing = entry.allowBathing ~= false,
            x = tonumber(entry.x), y = tonumber(entry.y), z = tonumber(entry.z),
        })
        i = i + 1
    end

    table.sort(result, function(a, b)
        local ar, br = storageEntryRank(a), storageEntryRank(b)
        if ar ~= br then return ar < br end
        if a.roleLabel == b.roleLabel then
            return a.title < b.title
        end
        return a.roleLabel < b.roleLabel
    end)

    return result
end

function NPCFW_FactionManagementUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    if self.pinButton then self.pinButton:setVisible(false) end
    if self.collapseButton then self.collapseButton:setVisible(false) end

    self.buttons = {}
    self.activeTab = self.activeTab or "SAFEHOUSE"

    local th = self:titleBarHeight()
    local tabGap = factionPx(4)
    local tabW = math.floor((self.width - PAD * 2 - tabGap * 2) / 3)
    local tabY = th + PAD
    self.contentX = PAD
    self.contentW = self.width - PAD * 2
    self.contentY = tabY + BUTTON_HGT + PAD
    self.halfContentW = math.floor((self.contentW - PAD) / 2)

    addButton(self, "TAB_SAFEHOUSE", getText("IGUI_NPCFW_FactionManagementUI_Safehouse"), PAD, tabY, tabW)
    addButton(self, "TAB_STORAGE", getText("IGUI_NPCFW_FactionManagementUI_Storage"), PAD + tabW + tabGap, tabY, tabW)
    addButton(self, "TAB_MEMBERS", getText("IGUI_NPCFW_FactionManagementUI_MembersJobs"), PAD + (tabW + tabGap) * 2, tabY,
        self.width - PAD - (PAD + (tabW + tabGap) * 2))

    self:rebuildContent()
end

local function storageCardRows(summary)
    local cards = storageEntries(summary)
    local rows = {}
    local index = 1
    while index <= #cards do
        local left = cards[index]
        local right = cards[index + 1]
        table.insert(rows, {
            cards = { left, right },
            listKey = tostring(left and left.listKey or "") .. "|" .. tostring(right and right.listKey or ""),
        })
        index = index + 2
    end
    return rows
end

local function storageCardStatus(card)
    if not card then return "" end
    if card.valid == false then return getText("IGUI_NPCFW_FactionManagementUI_InvalidAssignment") end
    if card.kind == "WATER_SOURCE" then
        return getText("IGUI_NPCFW_FactionManagementUI_WaterAvailable1FL",
            string.format("%.1f", tonumber(card.waterAmount or 0) or 0))
    end
    local used = tonumber(card.usedCapacity or 0) or 0
    local capacity = tonumber(card.capacity or 0) or 0
    return tostring(card.itemCount or 0) .. getText("IGUI_NPCFW_FactionManagementUI_Items")
        .. getText("IGUI_NPCFW_FactionManagementUI_1F1FCapacity",
            string.format("%.1f", used), string.format("%.1f", capacity))
end

local function selectedStorageCard(list)
    if not list or not list.items or list.selected == -1 then return nil end
    local row = list.items[list.selected]
    local cards = row and row.item and row.item.cards
    if not cards then return nil end
    local column = list.selectedCardColumn or 1
    return cards[column] or cards[1]
end

local function storageRoleCategory(categoryId)
    local requested = tostring(categoryId or "FOOD")
    for _, category in ipairs(STORAGE_ROLE_CATEGORIES) do
        if category.id == requested then return category end
    end
    return STORAGE_ROLE_CATEGORIES[1]
end

local function storageRoleCategoryRect(index)
    local column = (index - 1) % 5
    local row = math.floor((index - 1) / 5)
    return factionPx(14) + column * factionPx(53),
        factionPx(48) + row * factionPx(27), factionPx(50), factionPx(23)
end

local function storageRoleRect(index)
    local column = (index - 1) % 2
    local row = math.floor((index - 1) / 2)
    return factionPx(14) + column * factionPx(134),
        factionPx(99) + row * factionPx(27), factionPx(128), factionPx(25)
end

local function waterPermissionRect(index)
    return factionPx(14), factionPx(48) + (index - 1) * factionPx(36),
        factionPx(262), factionPx(30)
end

local function storageRemoveRect()
    return factionPx(14), factionPx(274), factionPx(262), factionPx(28)
end

local function storageTakingRect()
    return factionPx(14), factionPx(274), factionPx(168), factionPx(28)
end

local function storageCustomItemsRect()
    return factionPx(14), factionPx(240), factionPx(262), factionPx(28)
end

local function storageContainerRemoveRect()
    return factionPx(188), factionPx(274), factionPx(88), factionPx(28)
end

local function storageContentsPreviousRect()
    return factionPx(306), factionPx(274), factionPx(92), factionPx(28)
end

local function storageContentsNextRect(width)
    return width - factionPx(106), factionPx(274),
        factionPx(92), factionPx(28)
end

local function pointInRect(x, y, rx, ry, rw, rh)
    return x >= rx and x <= rx + rw and y >= ry and y <= ry + rh
end

local function removeStorageAssignment(owner, card)
    if not owner or not card then return false end
    if card.kind == "WATER_SOURCE" and npcfwRemovePartySafehouseWaterSource then
        local ok, removed = pcall(npcfwRemovePartySafehouseWaterSource, card.key)
        if owner.player and owner.player.Say then
            owner.player:Say(ok and removed
                and getText("IGUI_NPCFW_FactionManagementUI_WaterSourceRemoved") or getText("IGUI_NPCFW_FactionManagementUI_CouldNotRemoveWaterSource"))
        end
        if ok and removed then owner:refresh() end
        return ok and removed == true
    end
    return NPCFW_SafehouseStorage.Remove(card.key, owner.player)
end

local function toggleWaterPermission(owner, card, field)
    if not owner or not card or card.kind ~= "WATER_SOURCE"
            or not npcfwSetPartySafehouseWaterPermissions then return false end
    local cooking = card.allowCooking ~= false
    local drinking = card.allowDrinking ~= false
    local bathing = card.allowBathing ~= false
    if field == "allowCooking" then cooking = not cooking end
    if field == "allowDrinking" then drinking = not drinking end
    if field == "allowBathing" then bathing = not bathing end
    local ok, changed = pcall(npcfwSetPartySafehouseWaterPermissions,
        card.key, cooking, drinking, bathing)
    if ok and changed then
        card.allowCooking = cooking
        card.allowDrinking = drinking
        card.allowBathing = bathing
        owner:refresh()
        return true
    end
    if owner.player and owner.player.Say then
        owner.player:Say(getText("IGUI_NPCFW_FactionManagementUI_CouldNotUpdateWaterSourcePermissions"))
    end
    return false
end

local function toggleStorageTaking(owner, card)
    if not owner or not card or card.kind ~= "STORAGE"
            or not npcfwSetPartySafehouseStorageTakingAllowed then return false end
    local allowed = not (card.allowTakingItems ~= false)
    local ok, changed = pcall(npcfwSetPartySafehouseStorageTakingAllowed,
        card.key, allowed)
    if ok and changed then
        card.allowTakingItems = allowed
        owner:refresh()
        return true
    end
    if owner.player and owner.player.Say then
        owner.player:Say(getText("IGUI_NPCFW_FactionManagementUI_CouldNotUpdateStoragePermissions"))
    end
    return false
end

local function storageGridMouseDown(list, x, y)
    local row = list:rowAt(x, y)
    if row == -1 or not list.items or not list.items[row] then return false end
    list.selected = row
    local owner = list.ownerUI
    local rowTop = list:topOfItem(row)
    if rowTop >= 0 and y - rowTop >= STORAGE_ROW_HEIGHT - factionPx(4) then
        local expandedCards = list.items[row].item and list.items[row].item.cards
        for expandedColumn = 1, 2 do
            local expanded = expandedCards and expandedCards[expandedColumn] or nil
            if expanded and owner and expanded.listKey == owner.storageExpandedKey then
                list.selectedCardColumn = expandedColumn
                local drawerLocalY = y - rowTop
                    - (STORAGE_ROW_HEIGHT - factionPx(4))
                if expanded.kind == "WATER_SOURCE" then
                    local permissionFields = {
                        "allowCooking", "allowDrinking", "allowBathing"
                    }
                    for index, field in ipairs(permissionFields) do
                        local rx, ry, rw, rh = waterPermissionRect(index)
                        if pointInRect(x, drawerLocalY, rx, ry, rw, rh) then
                            toggleWaterPermission(owner, expanded, field)
                            return true
                        end
                    end
                end
                if expanded.kind == "STORAGE" then
                    local crx, cry, crw, crh = storageCustomItemsRect()
                    if pointInRect(x, drawerLocalY, crx, cry, crw, crh) then
                        local container = NPCFW_SafehouseStorage.ResolveAssignmentContainer(expanded)
                        if container then
                            local filterKey = tostring(expanded.key or "")
                            if filterKey == "" then
                                filterKey = NPCFW_SafehouseStorage.GetContainerKey(container) or ""
                            end
                            if not NPCFW_SafehouseStorage.OpenItemFilterPanel(filterKey, owner.player)
                                    and owner.player and owner.player.Say then
                                owner.player:Say(getText("IGUI_NPCFW_FactionManagementUI_ContainerIsNotCurrentlyLoadedOrNoLongerExists"))
                            end
                        elseif owner.player and owner.player.Say then
                            owner.player:Say(getText("IGUI_NPCFW_FactionManagementUI_ContainerIsNotCurrentlyLoadedOrNoLongerExists"))
                        end
                        return true
                    end
                    local rx, ry, rw, rh = storageTakingRect()
                    if pointInRect(x, drawerLocalY, rx, ry, rw, rh) then
                        toggleStorageTaking(owner, expanded)
                        return true
                    end
                end
                if expanded.kind == "STORAGE" and expanded.valid ~= false then
                    for index, category in ipairs(STORAGE_ROLE_CATEGORIES) do
                        local rx, ry, rw, rh = storageRoleCategoryRect(index)
                        if pointInRect(x, drawerLocalY, rx, ry, rw, rh) then
                            owner.storageRoleCategory = category.id
                            return true
                        end
                    end
                    local category = storageRoleCategory(owner.storageRoleCategory)
                    for index, roleId in ipairs(category.roles) do
                        local rx, ry, rw, rh = storageRoleRect(index)
                        if pointInRect(x, drawerLocalY, rx, ry, rw, rh) then
                            NPCFW_SafehouseStorage.ToggleAssignmentRole(
                                expanded.key, roleId, owner.player)
                            return true
                        end
                    end
                    local previousX, previousY, previousW, previousH =
                        storageContentsPreviousRect()
                    if pointInRect(x, drawerLocalY,
                            previousX, previousY, previousW, previousH) then
                        owner.storageItemPage = math.max(1,
                            math.floor(tonumber(owner.storageItemPage or 1) or 1) - 1)
                        return true
                    end
                    local nextX, nextY, nextW, nextH =
                        storageContentsNextRect(list:getWidth())
                    if pointInRect(x, drawerLocalY, nextX, nextY, nextW, nextH) then
                        local entries = owner.storagePreview and owner.storagePreview.entries or {}
                        local pages = math.max(1,
                            math.ceil(#entries / STORAGE_CONTENTS_PAGE_SIZE))
                        owner.storageItemPage = math.min(pages,
                            math.floor(tonumber(owner.storageItemPage or 1) or 1) + 1)
                        return true
                    end
                end
                local rx, ry, rw, rh
                if expanded.kind == "STORAGE" then
                    rx, ry, rw, rh = storageContainerRemoveRect()
                else
                    rx, ry, rw, rh = storageRemoveRect()
                end
                if pointInRect(x, drawerLocalY, rx, ry, rw, rh) then
                    removeStorageAssignment(owner, expanded)
                    return true
                end
                return true
            end
        end
    end
    local gap = factionPx(8)
    local cardW = math.floor((list:getWidth() - gap) / 2)
    local column = x >= cardW + gap and 2 or 1
    local cards = list.items[row].item and list.items[row].item.cards
    if not cards or not cards[column] then column = 1 end
    list.selectedCardColumn = column
    local card = cards and cards[column] or nil
    if owner then
        owner.storageExpandedKey = card and card.listKey or nil
        owner.storageItemPage = 1
        owner:updateStorageRowHeights()
        list:ensureVisible(row)
        owner:refreshSelectedStoragePreview(true)
    end
    if card and NPCFW_SafehouseStorageOverlay and NPCFW_SafehouseStorageOverlay.SetSelected then
        NPCFW_SafehouseStorageOverlay.SetSelected(card.listKey)
    end
    if owner then owner:updateSelectedMemberControls() end
    return true
end

local function farmingAreaCards(summary)
    local result = {}
    local source = summary and summary.farmingAreas or nil
    local count = math.max(0, toInt(source and source.count or 0))
    if count == 0 then
        local index = 1
        while source and source[index] do
            count = index
            index = index + 1
        end
    end
    for index = 1, count do
        local area = source and source[index] or nil
        if area then
            table.insert(result, {
                id = tostring(area.id or ""),
                label = tostring(area.label or (getText("IGUI_NPCFW_FactionManagementUI_Farm_2") .. tostring(index))),
            cropLabel = tostring(area.cropLabel or getText("IGUI_NPCFW_Common_Automatic")),
                cropPolicy = tostring(area.cropPolicy or "AUTO"),
                layoutMode = tostring(area.layoutMode or "CLASSIC_ROWS"),
                cropIconType = tostring(area.cropIconType or ""),
                x1 = toInt(area.x1),
                y1 = toInt(area.y1),
                x2 = toInt(area.x2),
                y2 = toInt(area.y2),
                z = toInt(area.z),
                tileCount = math.max(0, toInt(area.tileCount)),
                enabled = area.enabled == true,
                waitUntilSeedBearing = area.waitUntilSeedBearing == true,
            })
        end
    end
    table.insert(result, { isAdd = true, id = "__add_farm__" })
    return result
end

local function farmingCropOptions()
    local result = {
        {
            id = "AUTO",
            label = getText("IGUI_NPCFW_FactionManagementUI_AutomaticUseAvailableSeeds"),
            iconType = "Base.HandShovel",
            iconTypes = { "Base.HandShovel" },
        },
    }
    if not npcfwGetFarmingCropDefinitions then return result end
    local ok, definitions = pcall(npcfwGetFarmingCropDefinitions)
    if not ok or not definitions or definitions.available ~= true then return result end
    local count = math.max(0, toInt(definitions.count or 0))
    if count == 0 then
        local index = 1
        while definitions[index] do
            count = index
            index = index + 1
        end
    end
    for index = 1, count do
        local crop = definitions[index]
        if crop and crop.id then
            local iconTypes = {}
            local seenIcons = {}
            local function addIconType(value)
                local iconType = tostring(value or "")
                if iconType ~= "" and not seenIcons[iconType] then
                    table.insert(iconTypes, iconType)
                    seenIcons[iconType] = true
                end
            end
            addIconType(crop.vegetableType)
            addIconType(crop.seedOutputType)
            local seedIndex = 1
            while crop.seedTypes and crop.seedTypes[seedIndex] do
                addIconType(crop.seedTypes[seedIndex])
                seedIndex = seedIndex + 1
            end
            table.insert(result, {
                id = tostring(crop.id),
                label = tostring(crop.label or crop.id),
                iconType = iconTypes[1] or "Base.HandShovel",
                iconTypes = iconTypes,
            })
        end
    end
    return result
end

local function farmingCropOptionById(options, cropId)
    local requested = tostring(cropId or "AUTO")
    for _, option in ipairs(options or {}) do
        if tostring(option.id):lower() == requested:lower() then return option end
    end
    return options and options[1] or nil
end

local function farmingCropIcon(owner, card)
    local candidates = {}
    local seen = {}
    local function addCandidate(value)
        local itemType = tostring(value or "")
        if itemType ~= "" and not seen[itemType] then
            table.insert(candidates, itemType)
            seen[itemType] = true
        end
    end
    addCandidate(card and card.cropIconType)
    local option = farmingCropOptionById(
        owner and owner.farmingCropOptions, card and card.cropPolicy)
    for _, itemType in ipairs(option and option.iconTypes or {}) do
        addCandidate(itemType)
    end
    addCandidate("Base.HandShovel")
    for _, itemType in ipairs(candidates) do
        local resolvedType = itemType
        local cropTexture = NPCFW_SafehouseStorage.GetItemTexture(resolvedType)
        if not cropTexture and not string.find(itemType, ".", 1, true) then
            resolvedType = "Base." .. itemType
            cropTexture = NPCFW_SafehouseStorage.GetItemTexture(resolvedType)
        end
        if cropTexture then return resolvedType, cropTexture end
    end
    return "Base.HandShovel",
        NPCFW_SafehouseStorage.GetItemTexture("Base.HandShovel")
end

local function farmingAreaCardRows(summary)
    local cards = farmingAreaCards(summary)
    local rows = {}
    local index = 1
    while index <= #cards do
        table.insert(rows, { cards = { cards[index], cards[index + 1] } })
        index = index + 2
    end
    return rows
end

local function selectedFarmingAreaCard(list)
    if not list or not list.items or list.selected == -1 then return nil end
    local row = list.items[list.selected]
    local cards = row and row.item and row.item.cards
    if not cards then return nil end
    local column = list.selectedCardColumn or 1
    return cards[column] or cards[1]
end

local function farmingToggleRect(width)
    return width - factionPx(206), factionPx(18),
        factionPx(192), factionPx(30)
end

local function farmingDeleteRect(width)
    return width - factionPx(206), factionPx(65),
        factionPx(192), factionPx(30)
end

local function farmingSeedBearingRect(width)
    return factionPx(14), factionPx(66),
        width - factionPx(248), factionPx(34)
end

local function toggleFarmingArea(owner, card)
    if not owner or not card or card.isAdd
            or not npcfwSetPartyFarmingAreaEnabledById then return false end
    local enable = card.enabled ~= true
    local ok, changed = pcall(
        npcfwSetPartyFarmingAreaEnabledById, card.id, enable)
    if owner.player and owner.player.setHaloNote then
        owner.player:setHaloNote(
            ok and changed
                and (enable and getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaEnabled") or getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaDisabled"))
                or getText("IGUI_NPCFW_FactionManagementUI_CouldNotUpdateThisFarmingArea"),
            ok and changed and 170 or 255,
            ok and changed and 220 or 130,
            ok and changed and 170 or 110, 200)
    end
    if ok and changed then
        owner.selectedFarmingAreaId = card.id
        owner.farmingExpandedId = card.id
        owner:refresh()
    end
    return ok and changed == true
end

local function deleteFarmingArea(owner, card)
    if not owner or not card or card.isAdd
            or not npcfwRemovePartyFarmingArea then return false end
    local now = nowMs()
    if owner.clearFarmingAreaArmedId ~= card.id
            or not owner.clearFarmingAreaArmedUntil
            or now >= owner.clearFarmingAreaArmedUntil then
        owner.clearFarmingAreaArmedId = card.id
        owner.clearFarmingAreaArmedUntil = now + 3000
        return false
    end
    owner.clearFarmingAreaArmedId = nil
    owner.clearFarmingAreaArmedUntil = nil
    local ok, removed = pcall(npcfwRemovePartyFarmingArea, card.id)
    if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
        NPCFW_SafehouseSelection.SetPreviewActive(owner.player, false)
    end
    if owner.player and owner.player.setHaloNote then
        owner.player:setHaloNote(
            ok and removed and getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaDeleted")
                or getText("IGUI_NPCFW_FactionManagementUI_CouldNotDeleteThisFarmingArea"),
            ok and removed and 170 or 255,
            ok and removed and 220 or 130,
            ok and removed and 170 or 110, 200)
    end
    if ok and removed then
        owner.selectedFarmingAreaId = nil
        owner.farmingExpandedId = nil
        owner:refresh()
    end
    return ok and removed == true
end

local function farmingAreaGridMouseDown(list, x, y)
    local row = list:rowAt(x, y)
    if row == -1 or not list.items or not list.items[row] then return false end
    list.selected = row
    local owner = list.ownerUI
    local rowTop = list:topOfItem(row)
    if rowTop >= 0 and y - rowTop >= FARMING_ROW_HEIGHT - factionPx(4) then
        local expandedCards = list.items[row].item and list.items[row].item.cards
        for expandedColumn = 1, 2 do
            local expanded = expandedCards and expandedCards[expandedColumn] or nil
            if expanded and owner and expanded.id == owner.farmingExpandedId then
                list.selectedCardColumn = expandedColumn
                local drawerLocalY = y - rowTop
                    - (FARMING_ROW_HEIGHT - factionPx(4))
                local toggleX, toggleY, toggleW, toggleH =
                    farmingToggleRect(list:getWidth())
                if pointInRect(x, drawerLocalY,
                        toggleX, toggleY, toggleW, toggleH) then
                    toggleFarmingArea(owner, expanded)
                    return true
                end
                local deleteX, deleteY, deleteW, deleteH =
                    farmingDeleteRect(list:getWidth())
                if pointInRect(x, drawerLocalY,
                        deleteX, deleteY, deleteW, deleteH) then
                    deleteFarmingArea(owner, expanded)
                    return true
                end
                local seedX, seedY, seedW, seedH =
                    farmingSeedBearingRect(list:getWidth())
                if pointInRect(x, drawerLocalY,
                        seedX, seedY, seedW, seedH) then
                    owner:onFarmingSeedBearingChanged(
                        1, expanded.waitUntilSeedBearing ~= true)
                    return true
                end
                return true
            end
        end
    end
    local gap = factionPx(8)
    local cardW = math.floor((list:getWidth() - gap) / 2)
    local column = x >= cardW + gap and 2 or 1
    local cards = list.items[row].item and list.items[row].item.cards
    if not cards or not cards[column] then column = 1 end
    list.selectedCardColumn = column
    local card = cards and cards[column] or nil
    if owner then
        owner.selectedFarmingAreaId = card and not card.isAdd and card.id or nil
        if card and card.isAdd then
            owner.farmingExpandedId = nil
            owner:beginFarmingAreaSelection()
        elseif card and NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.SetPreviewActive then
            owner.farmingExpandedId = card.id
            owner:updateFarmingRowHeights()
            list:ensureVisible(row)
            local resolvedIconType = farmingCropIcon(owner, card)
            NPCFW_SafehouseSelection.SetPreviewActive(
                owner.player, true, "farming", card.id,
                resolvedIconType, card.cropLabel)
        elseif NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(owner.player, false)
        end
        owner:updateFarmingAreaControls()
    end
    return true
end

function NPCFW_FactionManagementUI:clearContent()
    for _, key in ipairs({
        "SHOW_AREA",
        "AREA_NAV_MAIN",
        "AREA_NAV_LUMBER",
        "SAVE_SAFEHOUSE_NAME",
        "SELECT_NEW",
        "EXPAND",
        "CONFIRM",
        "CANCEL",
        "REMOVE_LAST",
        "DELETE",
        "SHOW_LUMBER_AREA",
        "DRAW_LUMBER_AREA",
        "SET_LUMBER_DROPSITE",
        "CLEAR_LUMBER_DROPSITE",
        "TOGGLE_LUMBER_AREA",
        "CLEAR_LUMBER_AREA",
        "OPEN_FARMING_AREAS",
        "FARMING_BACK",
        "FARMING_CONFIRM_SELECTION",
        "FARMING_CANCEL_SELECTION",
        "ADD_PARTY",
        "SEND_SAFEHOUSE",
        "OPEN_COOK_REQUESTS",
        "MANAGE_COOK_STORAGE",
        "LUMBER_OUTPUT_LOGS",
        "LUMBER_OUTPUT_PLANKS",
        "APPLY_LUMBER_TARGETS",
        "GUARD_FOCUS_POST",
        "GUARD_FOCUS_PATROL",
        "SHOW_GUARD_AREA",
        "DRAW_GUARD_AREA",
        "CLEAR_GUARD_AREA",
        "CONFIRM_GUARD_AREA",
        "CANCEL_GUARD_AREA",
        "APPLY_GUARD_FIREARM",
    }) do
        self.buttons[key] = nil
    end

    if self.contentPanel then
        if self.contentPanel:getParent() == self then
            self:removeChild(self.contentPanel)
        end
        self.contentPanel:setVisible(false)
        self.contentPanel.parent = nil
    end

    self.contentPanel = nil
    self.storageList = nil
    self.farmingAreaList = nil
    self.farmingDrawerPanel = nil
    self.farmingCropCombo = nil
    self.farmingLayoutCombo = nil
    self.safehouseNameEntry = nil
    self.memberList = nil
    self.memberJobCombos = nil
    self.lumberLogTargetEntry = nil
    self.lumberPlankTargetEntry = nil
    self.guardGunCombo = nil
    self.guardMagazineCombo = nil
    self.guardArmory = nil
    self.guardArmoryNpcId = nil
    self.guardFirearmOptionsByType = nil
    self.pendingGuardFirearmType = nil
    self.pendingGuardMagazineCount = nil
    self.guardFirearmDirty = false
    self.memberPanelY = nil
    self.memberPanelH = nil
    self.memberLeftW = nil
    self.memberRightLocalX = nil
    self.memberRightW = nil
    self.safehousePanelH = nil
    self.safehouseNavW = nil
    self.safehouseDetailX = nil
    self.safehouseDetailW = nil
    self.safehouseCorpseSectionY = nil
    self.renderedTab = nil
end

function NPCFW_FactionManagementUI:buildSafehouseContent()
    local panelY = self.contentY
    local panelH = self.height - panelY - PAD
    local panel = ISPanel:new(self.contentX, panelY, self.contentW, panelH)
    panel:initialise()
    panel:instantiate()
    panel:noBackground()
    self:addChild(panel)
    self.contentPanel = panel

    local navW = math.min(factionPx(232), math.floor(self.contentW * 0.28))
    local detailX = navW
    local detailW = self.contentW - detailX
    local detailPad = factionPx(18)
    local detailInnerX = detailX + detailPad
    local detailInnerW = detailW - detailPad * 2
    local actionGap = factionPx(7)
    local actionW = math.floor((detailInnerW - actionGap) / 2)
    local actionRightX = detailInnerX + actionW + actionGap
    local areaView = self.safehouseAreaView or "MAIN"
    local mainView = areaView == "MAIN"

    self.safehousePanelH = panelH
    self.safehouseNavW = navW
    self.safehouseDetailX = detailX
    self.safehouseDetailW = detailW

    local ly = factionPx(12)
    local layout = {}
    layout.titleY = ly
    ly = ly + math.max(FONT_HGT_SMALL, factionPx(22)) + factionPx(8)
    layout.nameY = ly
    ly = ly + BUTTON_HGT + factionPx(14)
    layout.factY = ly
    local factStep = FONT_HGT_SMALL + factionPx(14)
    ly = ly + factStep * 3 + factionPx(12)
    layout.actionY = ly
    ly = ly + (BUTTON_HGT + actionGap) * 3 + factionPx(16)
    layout.corpseSectionY = ly
    ly = ly + FONT_HGT_SMALL + factionPx(12)
    layout.corpseActionY = ly
    self.safehouseMainLayout = layout

    local function styleNavigationButton(button, selected)
        button:setHeight(factionPx(46))
        button.titleLeft = true
        button.textColor = selected
            and { r = 0.94, g = 0.96, b = 0.91, a = 1.0 }
            or { r = 0.76, g = 0.79, b = 0.76, a = 1.0 }
        button.backgroundColor = selected
            and { r = 0.105, g = 0.145, b = 0.105, a = 0.96 }
            or { r = 0.045, g = 0.052, b = 0.047, a = 0.90 }
        button.backgroundColorMouseOver = { r = 0.14, g = 0.19, b = 0.14, a = 0.98 }
        button.borderColor = selected
            and { r = 0.35, g = 0.62, b = 0.34, a = 0.92 }
            or { r = 0.22, g = 0.26, b = 0.23, a = 0.82 }
    end

    local navX = factionPx(9)
    local navButtonW = navW - navX * 2
    local navY = factionPx(36)
    styleNavigationButton(addButton(self, "AREA_NAV_MAIN", getText("IGUI_NPCFW_FactionManagementUI_MainSafehouse"),
        navX, navY, navButtonW, panel), mainView)
    styleNavigationButton(addButton(self, "AREA_NAV_LUMBER", getText("IGUI_NPCFW_FactionManagementUI_LumberArea_2"),
        navX, navY + factionPx(53), navButtonW, panel), areaView == "LUMBER")
    styleNavigationButton(addButton(self, "OPEN_FARMING_AREAS", getText("IGUI_NPCFW_FactionManagementUI_FarmingAreas_2"),
        navX, navY + factionPx(106), navButtonW, panel), false)

    local initialName = self.hasSafehouse == true
        and tostring((self.summary or {}).name or getText("IGUI_NPCFW_FactionManagementUI_FactionSafehouse")) or ""
    local saveNameW = factionPx(92)
    self.safehouseNameEntry = ISTextEntryBox:new(initialName,
        detailInnerX, layout.nameY,
        detailInnerW - saveNameW - actionGap, BUTTON_HGT)
    self.safehouseNameEntry:setFont(factionFontSmall())
    self.safehouseNameEntry:initialise()
    self.safehouseNameEntry:instantiate()
    self.safehouseNameEntry:setMaxTextLength(40)
    panel:addChild(self.safehouseNameEntry)
    addButton(self, "SAVE_SAFEHOUSE_NAME", getText("IGUI_NPCFW_FactionManagementUI_SaveName"),
        detailInnerX + detailInnerW - saveNameW, layout.nameY, saveNameW, panel)

    local mainActionY = layout.actionY
    addButton(self, "SHOW_AREA", getText("IGUI_NPCFW_FactionManagementUI_ShowArea"),
        detailInnerX, mainActionY, actionW, panel)
    addButton(self, "SELECT_NEW", getText("IGUI_NPCFW_FactionManagementUI_ClaimArea"),
        actionRightX, mainActionY, actionW, panel)
    addButton(self, "EXPAND", getText("IGUI_NPCFW_FactionManagementUI_Expand"),
        detailInnerX, mainActionY + BUTTON_HGT + actionGap, actionW, panel)
    addButton(self, "REMOVE_LAST", getText("IGUI_NPCFW_FactionManagementUI_UndoExpand"),
        actionRightX, mainActionY + BUTTON_HGT + actionGap, actionW, panel)
    addButton(self, "DELETE", getText("IGUI_NPCFW_FactionManagementUI_ClearClaim"),
        detailInnerX, mainActionY + (BUTTON_HGT + actionGap) * 2,
        detailInnerW, panel)
    self.buttons.DELETE.backgroundColor = { r = 0.34, g = 0.08, b = 0.07, a = 0.82 }
    self.buttons.DELETE.backgroundColorMouseOver = { r = 0.52, g = 0.12, b = 0.10, a = 0.92 }
    self.buttons.DELETE.borderColor = { r = 0.72, g = 0.28, b = 0.24, a = 0.85 }

    addButton(self, "CONFIRM", getText("IGUI_NPCFW_FactionManagementUI_ConfirmSelection"),
        detailInnerX, mainActionY, actionW, panel)
    addButton(self, "CANCEL", getText("IGUI_NPCFW_FactionManagementUI_CancelSelection"),
        actionRightX, mainActionY, actionW, panel)
    setButtonVisible(self.buttons.CONFIRM, false)
    setButtonVisible(self.buttons.CANCEL, false)

    local lumberActionY = factionPx(204)
    addButton(self, "SHOW_LUMBER_AREA", getText("IGUI_NPCFW_FactionManagementUI_ShowTrees"),
        detailInnerX, lumberActionY, actionW, panel)
    addButton(self, "DRAW_LUMBER_AREA", getText("IGUI_NPCFW_FactionManagementUI_DrawArea"),
        actionRightX, lumberActionY, actionW, panel)
    addButton(self, "SET_LUMBER_DROPSITE", getText("IGUI_NPCFW_FactionManagementUI_SetDropsite"),
        detailInnerX, lumberActionY + BUTTON_HGT + actionGap, actionW, panel)
    addButton(self, "CLEAR_LUMBER_DROPSITE", getText("IGUI_NPCFW_FactionManagementUI_ClearDrop"),
        actionRightX, lumberActionY + BUTTON_HGT + actionGap, actionW, panel)
    addButton(self, "TOGGLE_LUMBER_AREA", getText("IGUI_NPCFW_FactionManagementUI_Disable"),
        detailInnerX, lumberActionY + (BUTTON_HGT + actionGap) * 2, actionW, panel)
    addButton(self, "CLEAR_LUMBER_AREA", getText("IGUI_NPCFW_FactionManagementUI_ClearArea"),
        actionRightX, lumberActionY + (BUTTON_HGT + actionGap) * 2,
        actionW, panel)
    local lumberOutputW = math.floor((detailInnerW - actionGap) / 2)
    addButton(self, "LUMBER_OUTPUT_LOGS", getText("IGUI_NPCFW_FactionManagementUI_StoreLogs"),
        detailInnerX, factionPx(320), lumberOutputW, panel)
    addButton(self, "LUMBER_OUTPUT_PLANKS", getText("IGUI_NPCFW_FactionManagementUI_SawIntoPlanks"),
        detailInnerX + lumberOutputW + actionGap, factionPx(320),
        detailInnerW - lumberOutputW - actionGap, panel)
    local lumberTargetW = math.floor((detailInnerW - actionGap) / 2)
    self.lumberLogTargetEntry = ISTextEntryBox:new(
        tostring(self.lumberTargetLogs or 0),
        detailInnerX, factionPx(384), lumberTargetW, BUTTON_HGT)
    self.lumberLogTargetEntry:setFont(factionFontSmall())
    self.lumberLogTargetEntry:initialise()
    self.lumberLogTargetEntry:instantiate()
    self.lumberLogTargetEntry:setOnlyNumbers(true)
    self.lumberLogTargetEntry:setMaxTextLength(5)
    panel:addChild(self.lumberLogTargetEntry)
    self.lumberPlankTargetEntry = ISTextEntryBox:new(
        tostring(self.lumberTargetPlanks or 0),
        detailInnerX + lumberTargetW + actionGap, factionPx(384),
        lumberTargetW, BUTTON_HGT)
    self.lumberPlankTargetEntry:setFont(factionFontSmall())
    self.lumberPlankTargetEntry:initialise()
    self.lumberPlankTargetEntry:instantiate()
    self.lumberPlankTargetEntry:setOnlyNumbers(true)
    self.lumberPlankTargetEntry:setMaxTextLength(5)
    panel:addChild(self.lumberPlankTargetEntry)
    addButton(self, "APPLY_LUMBER_TARGETS", getText("IGUI_NPCFW_FactionManagementUI_ApplyChanges"),
        detailInnerX, factionPx(420), detailInnerW, panel)
    local corpseSectionY = layout.corpseSectionY
    self.safehouseCorpseSectionY = corpseSectionY
    local corpseActionY = layout.corpseActionY
    addButton(self, "SHOW_CORPSE_ZONE", getText("IGUI_NPCFW_FactionManagementUI_ShowZone"),
        detailInnerX, corpseActionY, actionW, panel)
    addButton(self, "SET_CORPSE_ZONE", getText("IGUI_NPCFW_FactionManagementUI_SetZone"),
        actionRightX, corpseActionY, actionW, panel)
    addButton(self, "CLEAR_CORPSE_ZONE", getText("IGUI_NPCFW_FactionManagementUI_ClearZone"),
        detailInnerX, corpseActionY + BUTTON_HGT + actionGap, detailInnerW, panel)
    self.buttons.CLEAR_CORPSE_ZONE.backgroundColor =
        { r = 0.27, g = 0.08, b = 0.07, a = 0.78 }
    self.buttons.CLEAR_LUMBER_DROPSITE.backgroundColor = { r = 0.18, g = 0.10, b = 0.07, a = 0.76 }
    self.buttons.CLEAR_LUMBER_DROPSITE.backgroundColorMouseOver = { r = 0.34, g = 0.16, b = 0.10, a = 0.90 }
    self.buttons.CLEAR_LUMBER_AREA.backgroundColor = { r = 0.27, g = 0.08, b = 0.07, a = 0.78 }
    self.buttons.CLEAR_LUMBER_AREA.backgroundColorMouseOver = { r = 0.44, g = 0.12, b = 0.10, a = 0.90 }
    self.buttons.OPEN_FARMING_AREAS.backgroundColor =
        { r = 0.045, g = 0.052, b = 0.047, a = 0.90 }
    self.buttons.OPEN_FARMING_AREAS.backgroundColorMouseOver =
        { r = 0.12, g = 0.18, b = 0.12, a = 0.96 }
end

function NPCFW_FactionManagementUI:buildFarmingContent()
    if self.farmingClaimCompact == true then
        local panelY = self.contentY + factionPx(50)
        local panelH = self.height - panelY - PAD
        local panel = ISPanel:new(self.contentX, panelY, self.contentW, panelH)
        panel:initialise()
        panel:instantiate()
        panel:noBackground()
        self:addChild(panel)
        self.contentPanel = panel

        self.farmingLayoutCombo = ISComboBox:new(
            0, 0, self.contentW, BUTTON_HGT, self,
            NPCFW_FactionManagementUI.onFarmingLayoutComboChanged)
        self.farmingLayoutCombo.font = factionFontSmall()
        self.farmingLayoutCombo:initialise()
        self.farmingLayoutCombo:instantiate()
        for _, option in ipairs(FARMING_LAYOUT_OPTIONS) do
            self.farmingLayoutCombo:addOptionWithData(option.label, option.id)
        end
        panel:addChild(self.farmingLayoutCombo)

        local actionY = panelH - BUTTON_HGT
        addButton(self, "FARMING_CONFIRM_SELECTION", getText("IGUI_NPCFW_FactionManagementUI_CreateFarmingArea"),
            0, actionY, self.halfContentW, panel)
        addButton(self, "FARMING_CANCEL_SELECTION", getText("IGUI_NPCFW_FactionManagementUI_Cancel"),
            self.halfContentW + PAD, actionY, self.halfContentW, panel)
        return
    end

    local panelY = self.contentY + factionPx(36)
    local panelH = self.height - panelY - PAD
    local panel = ISPanel:new(self.contentX, panelY, self.contentW, panelH)
    panel:initialise()
    panel:instantiate()
    panel:noBackground()
    self:addChild(panel)
    self.contentPanel = panel

    local listH = panelH - BUTTON_HGT - PAD
    self.farmingAreaList = ISScrollingListBox:new(
        0, 0, self.contentW, listH)
    self.farmingAreaList:initialise()
    self.farmingAreaList:instantiate()
    self.farmingAreaList.itemheight = FARMING_ROW_HEIGHT
    self.farmingAreaList.font = UIFont.Small
    self.farmingAreaList.doDrawItem = NPCFW_FactionManagementUI.drawFarmingAreaItem
    self.farmingAreaList.onMouseDown = farmingAreaGridMouseDown
    self.farmingAreaList.ownerUI = self
    panel:addChild(self.farmingAreaList)

    -- only the crop picker needs a real widget. the drawer and its action controls are drawn
    -- and clicked by the scrolling row like the storage drawer, so b42 cannot clip them.
    self.farmingDrawerPanel = ISPanel:new(
        0, 0, self.contentW - factionPx(220), factionPx(62))
    self.farmingDrawerPanel:initialise()
    self.farmingDrawerPanel:instantiate()
    self.farmingDrawerPanel:noBackground()
    self.farmingDrawerPanel:setVisible(false)
    panel:addChild(self.farmingDrawerPanel)
    local drawer = self.farmingDrawerPanel

    self.farmingCropCombo = ISComboBox:new(
        factionPx(14), 0, self.contentW - factionPx(248), BUTTON_HGT, self,
        NPCFW_FactionManagementUI.onFarmingCropComboChanged)
    self.farmingCropCombo.font = factionFontSmall()
    self.farmingCropCombo:initialise()
    self.farmingCropCombo:instantiate()
    drawer:addChild(self.farmingCropCombo)
    self.farmingCropOptions = farmingCropOptions()
    for _, option in ipairs(self.farmingCropOptions) do
        self.farmingCropCombo:addOptionWithData(option.label, option.id)
    end

    local actionY = panelH - BUTTON_HGT
    addButton(self, "FARMING_BACK", getText("IGUI_NPCFW_FactionManagementUI_Back"), 0, actionY, self.contentW, panel)

    addButton(self, "FARMING_CONFIRM_SELECTION", getText("IGUI_NPCFW_FactionManagementUI_CreateFarmingArea"),
        0, actionY, self.halfContentW, panel)
    addButton(self, "FARMING_CANCEL_SELECTION", getText("IGUI_NPCFW_FactionManagementUI_CancelDrawing"),
        self.halfContentW + PAD, actionY, self.halfContentW, panel)
end

function NPCFW_FactionManagementUI:buildStorageContent()
    local storagePanelY = self.contentY + FONT_HGT_MEDIUM + PAD
        + FONT_HGT_SMALL + factionPx(8)
    local storagePanelH = self.height - storagePanelY - PAD
    local panel = ISPanel:new(self.contentX, storagePanelY, self.contentW, storagePanelH)
    panel:initialise()
    panel:instantiate()
    panel:noBackground()
    self:addChild(panel)
    self.contentPanel = panel

    self.storageList = ISScrollingListBox:new(
        0, 0, self.contentW, storagePanelH)
    self.storageList:initialise()
    self.storageList:instantiate()
    self.storageList.itemheight = STORAGE_ROW_HEIGHT
    self.storageList.font = UIFont.Small
    self.storageList.doDrawItem = NPCFW_FactionManagementUI.drawStorageItem
    self.storageList.onMouseDown = storageGridMouseDown
    self.storageList.ownerUI = self
    panel:addChild(self.storageList)
end

function NPCFW_FactionManagementUI:buildMembersContent()
    local panelY = self.contentY + factionPx(48)
    local panelH = self.height - panelY - PAD
    local panel = ISPanel:new(self.contentX, panelY, self.contentW, panelH)
    panel:initialise()
    panel:instantiate()
    panel:noBackground()
    self:addChild(panel)
    self.contentPanel = panel

    local headerH = factionPx(26)
    local leftW = math.floor(self.contentW * 0.56)
    local rightX = leftW + PAD
    local rightW = self.contentW - rightX
    self.memberPanelY = panelY
    self.memberPanelH = panelH
    self.memberLeftW = leftW
    self.memberRightLocalX = rightX
    self.memberRightW = rightW
    self.memberList = ISScrollingListBox:new(0, headerH, leftW, panelH - headerH)
    self.memberList:initialise()
    self.memberList:instantiate()
    self.memberList.itemheight = factionPx(31)
    self.memberList.font = UIFont.Small
    self.memberList.doDrawItem = NPCFW_FactionManagementUI.drawMemberItem
    self.memberList:setOnMouseDownFunction(self, NPCFW_FactionManagementUI.onMemberSelected)
    self.memberList:setScrollChildren(true)
    self.memberList.useStencilForChildren = true
    panel:addChild(self.memberList)

    local innerX = rightX + PAD
    local innerW = rightW - PAD * 2
    local halfW = math.floor((innerW - PAD) / 2)
    addButton(self, "OPEN_COOK_REQUESTS", getText("IGUI_NPCFW_FactionManagementUI_OpenCookingRequests"),
        innerX, memberJobY(102), innerW, panel)
    addButton(self, "MANAGE_COOK_STORAGE", getText("IGUI_NPCFW_FactionManagementUI_ManageStorageAssignments"),
        innerX, memberJobY(102) + BUTTON_HGT + factionPx(6),
        innerW, panel)
    -- hauler-only toggle, off by default. it reuses the cook row's slot and stays hidden
    -- unless a hauler is selected.
    addButton(self, "HAULER_LOOT_GROUND", getText("IGUI_NPCFW_FactionManagementUI_PickUpLooseItemsOff"),
        innerX, memberJobY(102), innerW, panel)
    local lumberOutputGap = factionPx(6)
    local lumberOutputW = math.floor((innerW - lumberOutputGap) / 2)
    local lumberRows = lumberJobRows()
    addButton(self, "LUMBER_OUTPUT_LOGS", getText("IGUI_NPCFW_FactionManagementUI_StoreLogs"),
        innerX, lumberRows.outputButtons, lumberOutputW, panel)
    addButton(self, "LUMBER_OUTPUT_PLANKS", getText("IGUI_NPCFW_FactionManagementUI_SawIntoPlanks"),
        innerX + lumberOutputW + lumberOutputGap, lumberRows.outputButtons,
        innerW - lumberOutputW - lumberOutputGap, panel)
    local lumberTargetGap = factionPx(6)
    local lumberTargetW = math.floor((innerW - lumberTargetGap * 2) / 3)
    self.lumberLogTargetEntry = ISTextEntryBox:new(
        tostring(self.lumberTargetLogs or 0),
        innerX, lumberRows.targetInputs, lumberTargetW, BUTTON_HGT)
    self.lumberLogTargetEntry:setFont(factionFontSmall())
    self.lumberLogTargetEntry:initialise()
    self.lumberLogTargetEntry:instantiate()
    self.lumberLogTargetEntry:setOnlyNumbers(true)
    self.lumberLogTargetEntry:setMaxTextLength(5)
    self.lumberLogTargetEntry:setVisible(false)
    panel:addChild(self.lumberLogTargetEntry)
    self.lumberPlankTargetEntry = ISTextEntryBox:new(
        tostring(self.lumberTargetPlanks or 0),
        innerX + lumberTargetW + lumberTargetGap, lumberRows.targetInputs,
        lumberTargetW, BUTTON_HGT)
    self.lumberPlankTargetEntry:setFont(factionFontSmall())
    self.lumberPlankTargetEntry:initialise()
    self.lumberPlankTargetEntry:instantiate()
    self.lumberPlankTargetEntry:setOnlyNumbers(true)
    self.lumberPlankTargetEntry:setMaxTextLength(5)
    self.lumberPlankTargetEntry:setVisible(false)
    panel:addChild(self.lumberPlankTargetEntry)
    addButton(self, "APPLY_LUMBER_TARGETS", getText("IGUI_NPCFW_FactionManagementUI_ApplyTargets"),
        innerX + (lumberTargetW + lumberTargetGap) * 2, lumberRows.targetInputs,
        innerW - (lumberTargetW + lumberTargetGap) * 2, panel)

    local guardRows = guardJobRows()
    local guardHalfW = math.floor((innerW - PAD) / 2)
    addButton(self, "GUARD_FOCUS_POST", getText("IGUI_NPCFW_FactionManagementUI_GuardPost"),
        innerX, guardRows.focusButtons, guardHalfW, panel)
    addButton(self, "GUARD_FOCUS_PATROL", getText("IGUI_NPCFW_FactionManagementUI_PatrolRoute"),
        innerX + guardHalfW + PAD, guardRows.focusButtons, guardHalfW, panel)

    local guardGap = factionPx(5)
    local guardActionW = math.floor((innerW - guardGap * 2) / 3)
    addButton(self, "SHOW_GUARD_AREA", getText("IGUI_NPCFW_FactionManagementUI_Show"),
        innerX, guardRows.areaButtons, guardActionW, panel)
    addButton(self, "DRAW_GUARD_AREA", getText("IGUI_NPCFW_FactionManagementUI_Draw"),
        innerX + guardActionW + guardGap, guardRows.areaButtons, guardActionW, panel)
    addButton(self, "CLEAR_GUARD_AREA", getText("IGUI_NPCFW_FactionManagementUI_Clear"),
        innerX + (guardActionW + guardGap) * 2, guardRows.areaButtons,
        innerW - (guardActionW + guardGap) * 2, panel)
    addButton(self, "CONFIRM_GUARD_AREA", getText("IGUI_NPCFW_FactionManagementUI_SaveAssignment"),
        innerX, guardRows.areaButtons, guardHalfW, panel)
    addButton(self, "CANCEL_GUARD_AREA", getText("IGUI_NPCFW_FactionManagementUI_Cancel"),
        innerX + guardHalfW + PAD, guardRows.areaButtons, guardHalfW, panel)

    local gunLabelW = factionPx(66)
    local gunComboW = math.max(factionPx(100), innerW - gunLabelW)
    self.guardGunCombo = ISComboBox:new(
        innerX + gunLabelW, guardRows.firearm, gunComboW, BUTTON_HGT, self,
        NPCFW_FactionManagementUI.onGuardGunComboChanged)
    self.guardGunCombo.font = factionFontSmall()
    self.guardGunCombo:initialise()
    self.guardGunCombo:instantiate()
    self.guardGunCombo:setEnabled(false)
    self.guardGunCombo:setVisible(false)
    panel:addChild(self.guardGunCombo)

    local magazineComboW = factionPx(74)
    local gunApplyW = factionPx(58)
    self.guardMagazineCombo = ISComboBox:new(
        innerX + gunLabelW, guardRows.magazines, magazineComboW, BUTTON_HGT, self,
        NPCFW_FactionManagementUI.onGuardMagazineComboChanged)
    self.guardMagazineCombo.font = factionFontSmall()
    self.guardMagazineCombo:initialise()
    self.guardMagazineCombo:instantiate()
    self.guardMagazineCombo:setEnabled(false)
    self.guardMagazineCombo:setVisible(false)
    panel:addChild(self.guardMagazineCombo)
    addButton(self, "APPLY_GUARD_FIREARM", getText("IGUI_NPCFW_FactionManagementUI_Apply"),
        innerX + innerW - gunApplyW, guardRows.magazines, gunApplyW, panel)

    local bottomY = panelH - BUTTON_HGT - PAD
    addButton(self, "ADD_PARTY", getText("IGUI_NPCFW_FactionManagementUI_AddToParty"), innerX, bottomY, halfW, panel)
    addButton(self, "SEND_SAFEHOUSE", getText("IGUI_NPCFW_FactionManagementUI_SendToSafehouse"), innerX + halfW + PAD, bottomY, halfW, panel)
    setButtonVisible(self.buttons.OPEN_COOK_REQUESTS, false)
    setButtonVisible(self.buttons.MANAGE_COOK_STORAGE, false)
    setButtonVisible(self.buttons.HAULER_LOOT_GROUND, false)
    setButtonVisible(self.buttons.LUMBER_OUTPUT_LOGS, false)
    setButtonVisible(self.buttons.LUMBER_OUTPUT_PLANKS, false)
    setButtonVisible(self.buttons.APPLY_LUMBER_TARGETS, false)
    setButtonVisible(self.buttons.GUARD_FOCUS_POST, false)
    setButtonVisible(self.buttons.GUARD_FOCUS_PATROL, false)
    setButtonVisible(self.buttons.SHOW_GUARD_AREA, false)
    setButtonVisible(self.buttons.DRAW_GUARD_AREA, false)
    setButtonVisible(self.buttons.CLEAR_GUARD_AREA, false)
    setButtonVisible(self.buttons.CONFIRM_GUARD_AREA, false)
    setButtonVisible(self.buttons.CANCEL_GUARD_AREA, false)
    setButtonVisible(self.buttons.APPLY_GUARD_FIREARM, false)
end

function NPCFW_FactionManagementUI:rebuildContent()
    self:clearContent()
    if self.activeTab == "STORAGE" then
        self:buildStorageContent()
    elseif self.activeTab == "MEMBERS" then
        self:buildMembersContent()
    elseif self.activeTab == "FARMING" then
        self:buildFarmingContent()
    else
        self:buildSafehouseContent()
    end
    self.renderedTab = self.activeTab
end

function NPCFW_FactionManagementUI:applyTabVisibility()
    -- main nav is not part of the compact claim window. re-enforce on every refresh, because
    -- those buttons live outside the replaceable content panel.
    setMainTabsAttached(self, self.farmingClaimCompact ~= true)

    local safehouseVisible = self.activeTab == "SAFEHOUSE"
        or self.activeTab == "FARMING"
    local storageVisible = self.activeTab == "STORAGE"
    local membersVisible = self.activeTab == "MEMBERS"

    if self.renderedTab ~= self.activeTab then
        self:rebuildContent()
    end

    if self.buttons.TAB_SAFEHOUSE then
        self.buttons.TAB_SAFEHOUSE.backgroundColor.a = safehouseVisible and 0.9 or 0.55
    end
    if self.buttons.TAB_STORAGE then
        self.buttons.TAB_STORAGE.backgroundColor.a = storageVisible and 0.9 or 0.55
    end
    if self.buttons.TAB_MEMBERS then
        self.buttons.TAB_MEMBERS.backgroundColor.a = membersVisible and 0.9 or 0.55
    end

    if NPCFW_SafehouseStorageOverlay then
        if storageVisible then
            if NPCFW_SafehouseStorageOverlay.SetSafehouseFilter then
                NPCFW_SafehouseStorageOverlay.SetSafehouseFilter(nil)
            end
            self.safehouseObjectFilter = nil
            NPCFW_SafehouseStorageOverlay.SetActive(self:isVisible())
        elseif self.activeTab == "SAFEHOUSE" and self.safehouseObjectFilter then
            NPCFW_SafehouseStorageOverlay.SetActive(self:isVisible())
        else
            if NPCFW_SafehouseStorageOverlay.SetSafehouseFilter then
                NPCFW_SafehouseStorageOverlay.SetSafehouseFilter(nil)
            end
            self.safehouseObjectFilter = nil
            NPCFW_SafehouseStorageOverlay.SetActive(false)
        end
    end
end

function NPCFW_FactionManagementUI:getSelectedMember()
    if not self.memberList then return nil end
    local selected = self.memberList.items and self.memberList.items[self.memberList.selected]
    return selected and selected.item or nil
end

function NPCFW_FactionManagementUI:clearMemberJobCombos()
    for _, combo in ipairs(self.memberJobCombos or {}) do
        combo:setVisible(false)
        local parent = combo:getParent()
        if parent then parent:removeChild(combo) end
        combo.parent = nil
    end
    self.memberJobCombos = {}
end

function NPCFW_FactionManagementUI:rebuildMemberJobCombos()
    self:clearMemberJobCombos()
    if not self.memberList then return end

    local _, _, activityX = memberColumns(self.memberList:getWidth())
    local comboX = activityX + factionPx(2)
    local scrollbarW = self.memberList.vscroll
        and self.memberList.vscroll:getWidth() or factionPx(13)
    local comboW = self.memberList:getWidth() - comboX
        - scrollbarW - factionPx(5)
    local jobs = getJobOptions()
    local rowTop = 0
    for index, entry in ipairs(self.rosterEntries or {}) do
        local item = self.memberList.items[index]
        local rowHeight = item and item.height or self.memberList.itemheight
        local combo = ISComboBox:new(
            comboX, rowTop + math.floor((rowHeight - BUTTON_HGT) / 2),
            comboW, BUTTON_HGT, self,
            NPCFW_FactionManagementUI.onMemberJobChanged, entry.npcId)
        combo.font = factionFontSmall()
        combo:initialise()
        combo:instantiate()
        for _, job in ipairs(jobs) do
            combo:addOptionWithData(job.label, job.id)
        end
        combo:setSelectedData(tostring(entry.safehouseJob or "NONE"))
        combo:setEnabled(npcfwSetSafehouseJob ~= nil)
        combo:setScrollWithParent(true)
        combo.memberIndex = index
        self.memberList:addChild(combo)
        self.memberJobCombos[index] = combo
        rowTop = rowTop + rowHeight
    end
end

function NPCFW_FactionManagementUI:updateStorageRowHeights()
    if not self.storageList or not self.storageList.items then return end
    local totalHeight = 0
    for _, item in ipairs(self.storageList.items) do
        local expanded = false
        local cards = item.item and item.item.cards or nil
        for column = 1, 2 do
            local card = cards and cards[column] or nil
            if card and card.listKey == self.storageExpandedKey then
                expanded = true
                break
            end
        end
        item.height = STORAGE_ROW_HEIGHT + (expanded and STORAGE_DRAWER_HEIGHT or 0)
        totalHeight = totalHeight + item.height
    end
    self.storageList:setScrollHeight(totalHeight)
end

function NPCFW_FactionManagementUI:refreshSelectedStoragePreview(force)
    local selected = selectedStorageCard(self.storageList)
    local key = selected and selected.listKey or nil
    if not selected or selected.kind ~= "STORAGE" then
        self.storagePreviewKey = key
        self.storagePreview = nil
        self.storagePreviewRefreshedAt = nowMs()
        return
    end

    local now = nowMs()
    if force ~= true
            and self.storagePreviewKey == key
            and self.storagePreviewRefreshedAt
            and now - self.storagePreviewRefreshedAt < STORAGE_PREVIEW_INTERVAL_MS then
        return
    end

    local assignment = NPCFW_SafehouseStorage.GetAssignmentByKey(
        self.summary, selected.key) or selected
    self.storagePreviewKey = key
    self.storagePreviewRefreshedAt = now
    self.storagePreview = NPCFW_SafehouseStorage.GetContentsPreview(assignment)
end

function NPCFW_FactionManagementUI:refreshStorageList()
    if not self.storageList then return end
    local previousScroll = self.storageList:getYScroll()
    local previousKey = self.storageExpandedKey
    local previousCard = selectedStorageCard(self.storageList)
    if not previousKey and previousCard then previousKey = previousCard.listKey end

    self.storageList:clear()
    self.storageList:setScrollHeight(0)

    local selectedIndex = 1
    local selectedColumn = 1
    for index, row in ipairs(storageCardRows(self.summary)) do
        self.storageList:addItem(getText("IGUI_NPCFW_FactionManagementUI_StorageCards"), row)
        for column = 1, 2 do
            local card = row.cards[column]
            if previousKey and card and card.listKey == previousKey then
                selectedIndex = index
                selectedColumn = column
            end
        end
    end

    if #self.storageList.items == 0 then
        self.storageList.selected = -1
        self.storageExpandedKey = nil
    else
        self.storageList.selected = selectedIndex
        self.storageList.selectedCardColumn = selectedColumn
        local selected = selectedStorageCard(self.storageList)
        self.storageExpandedKey = selected and selected.listKey or nil
    end
    self:updateStorageRowHeights()
    self.storageList:setYScroll(previousScroll)
    local selected = selectedStorageCard(self.storageList)
    self:refreshSelectedStoragePreview(
        selected ~= nil and selected.listKey ~= self.storagePreviewKey)
    if NPCFW_SafehouseStorageOverlay and NPCFW_SafehouseStorageOverlay.SetSelected then
        NPCFW_SafehouseStorageOverlay.SetSelected(selected and selected.listKey or nil)
    end
end

function NPCFW_FactionManagementUI:refreshMemberList()
    if not self.memberList then return end
    local previousScroll = self.memberList:getYScroll()

    local previousId = nil
    if self.memberList.items and self.memberList.items[self.memberList.selected] then
        previousId = self.memberList.items[self.memberList.selected].item.npcId
    end

    self.memberList:clear()
    self.memberList:setScrollHeight(0)

    local selectedIndex = 1
    for index, entry in ipairs(self.rosterEntries or {}) do
        self.memberList:addItem(entry.displayName, entry)
        if previousId and entry.npcId == previousId then
            selectedIndex = index
        end
    end

    if #self.memberList.items == 0 then
        self.memberList.selected = -1
    else
        self.memberList.selected = selectedIndex
    end
    self.memberList:setYScroll(previousScroll)
    self:rebuildMemberJobCombos()
end

function NPCFW_FactionManagementUI:refreshSelectedCookStatus()
    if NPCFW_FactionTarget.id then return end
    self.cookQueueStatus = nil
    local selected = self:getSelectedMember()
    if not selected or selected.safehouseJob ~= "COOK" or not npcfwGetCookQueueStatus then return end
    local npc = getNpcObject(selected.npcId)
    if not npc then return end
    local ok, status = pcall(npcfwGetCookQueueStatus, npc)
    if ok then self.cookQueueStatus = status end
end

function NPCFW_FactionManagementUI:refreshGuardConfig()
    self.guardConfig = nil
    self.guardConfigNpcId = nil
    local selected = self:getSelectedMember()
    if not selected or not selected.npcId or not npcfwGetGuardJobConfig then return end
    local ok, config = pcall(npcfwGetGuardJobConfig, selected.npcId)
    if ok and config and config.valid == true then
        self.guardConfig = config
        self.guardConfigNpcId = selected.npcId
        if NPCFW_GuardSelection and NPCFW_GuardSelection.RefreshPreview then
            NPCFW_GuardSelection.RefreshPreview(selected.npcId, config)
        end
    end
end

function NPCFW_FactionManagementUI:refreshGuardArmory()
    local previousNpcId = self.guardArmoryNpcId
    local previousPendingType = self.pendingGuardFirearmType
    local previousPendingMagazineCount = self.pendingGuardMagazineCount
    local preservePending = self.guardFirearmDirty == true
    self.guardArmory = nil
    self.guardArmoryNpcId = nil
    self.guardFirearmOptionsByType = {}
    self.pendingGuardFirearmType = nil
    self.pendingGuardMagazineCount = nil
    self.guardFirearmDirty = false

    local combo = self.guardGunCombo
    if combo then
        self.suppressGuardFirearmChange = true
        combo:clear()
        combo:setSelected(0)
        combo:setEnabled(false)
        self.suppressGuardFirearmChange = false
    end
    local magazineCombo = self.guardMagazineCombo
    if magazineCombo then
        self.suppressGuardMagazineChange = true
        magazineCombo:clear()
        magazineCombo:setSelected(0)
        magazineCombo:setEnabled(false)
        self.suppressGuardMagazineChange = false
    end

    local selected = self:getSelectedMember()
    if not selected
            or not selected.npcId
            or selected.safehouseJob ~= "GUARD"
            or not npcfwGetGuardArmoryOptions then
        return
    end

    local ok, armory = pcall(npcfwGetGuardArmoryOptions, selected.npcId)
    if not ok or not armory then return end
    self.guardArmory = armory
    self.guardArmoryNpcId = selected.npcId

    if not combo or not magazineCombo then return end
    self.suppressGuardFirearmChange = true
    for _, option in ipairs(armory.firearms or {}) do
        local fullType = tostring(option.fullType or "")
        if fullType ~= "" then
            self.guardFirearmOptionsByType[fullType] = option
            local stored = math.max(0, toInt(option.storageGunCount or 0))
            local suffix = stored == 1 and getText("IGUI_NPCFW_FactionManagementUI_1Stored") or (tostring(stored) .. getText("IGUI_NPCFW_FactionManagementUI_Stored"))
            if option.includesIssuedWeapon == true then suffix = suffix .. getText("IGUI_NPCFW_FactionManagementUI_Issued") end
            combo:addOptionWithData(
                tostring(option.displayName or fullType) .. " (" .. suffix .. ")",
                fullType)
        end
    end

    local configured = self.guardConfigNpcId == selected.npcId
        and tostring((self.guardConfig or {}).selectedFirearmType or "")
        or ""
    local wanted = configured
    if preservePending
            and previousNpcId == selected.npcId
            and previousPendingType
            and self.guardFirearmOptionsByType[previousPendingType] then
        wanted = previousPendingType
    end
    if wanted ~= "" then combo:setSelectedData(wanted) end
    if not combo:isEmpty() then
        self.pendingGuardFirearmType = tostring(combo:getSelectedData() or "")
    end
    self.suppressGuardFirearmChange = false

    local configuredMagazineCount = math.max(1,
        toInt((self.guardConfig or {}).requestedMagazineCount or 1))
    local maxIssuedMagazines = math.max(configuredMagazineCount,
        toInt((self.guardConfig or {}).maxIssuedMagazines or 20))
    self.suppressGuardMagazineChange = true
    for count = 1, maxIssuedMagazines do
        magazineCombo:addOptionWithData(tostring(count), count)
    end
    local wantedMagazineCount = configuredMagazineCount
    if preservePending
            and previousNpcId == selected.npcId
            and previousPendingMagazineCount then
        wantedMagazineCount = math.max(1,
            math.min(maxIssuedMagazines, toInt(previousPendingMagazineCount)))
    end
    magazineCombo:setSelectedData(wantedMagazineCount)
    self.pendingGuardMagazineCount = math.max(1,
        toInt(magazineCombo:getSelectedData() or configuredMagazineCount))
    self.suppressGuardMagazineChange = false
    self:updateGuardFirearmDirty()
end

function NPCFW_FactionManagementUI:getSelectedGuardFirearmOption()
    local selected = self:getSelectedMember()
    if not selected or self.guardArmoryNpcId ~= selected.npcId then return nil end
    local fullType = self.pendingGuardFirearmType
    if (not fullType or fullType == "")
            and self.guardGunCombo
            and not self.guardGunCombo:isEmpty() then
        fullType = tostring(self.guardGunCombo:getSelectedData() or "")
    end
    return self.guardFirearmOptionsByType
        and self.guardFirearmOptionsByType[fullType]
        or nil
end

function NPCFW_FactionManagementUI:updateGuardFirearmDirty()
    local selected = self:getSelectedMember()
    if not selected or not selected.npcId then
        self.guardFirearmDirty = false
        return
    end
    local configuredType = self.guardConfigNpcId == selected.npcId
        and tostring((self.guardConfig or {}).selectedFirearmType or "")
        or ""
    local configuredMagazineCount = math.max(1,
        toInt((self.guardConfig or {}).requestedMagazineCount or 1))
    local pendingType = tostring(self.pendingGuardFirearmType or "")
    local pendingMagazineCount = math.max(1,
        toInt(self.pendingGuardMagazineCount or configuredMagazineCount))
    local option = self:getSelectedGuardFirearmOption()
    local magazineChanged = option
        and option.externalMagazine == true
        and pendingMagazineCount ~= configuredMagazineCount
    self.guardFirearmDirty = pendingType ~= ""
        and (pendingType ~= configuredType or magazineChanged == true)
end

function NPCFW_FactionManagementUI:onMemberSelected()
    local selected = self:getSelectedMember()
    local selectedId = selected and selected.npcId or nil
    if NPCFW_GuardSelection then
        if NPCFW_GuardSelection.IsActive
                and NPCFW_GuardSelection.IsActive()
                and not NPCFW_GuardSelection.IsActive(selectedId) then
            NPCFW_GuardSelection.Cancel(self.player, true)
        end
        if NPCFW_GuardSelection.SetPreviewActive then
            NPCFW_GuardSelection.SetPreviewActive(self.player, false)
        end
    end
    self:refreshGuardConfig()
    self:refreshGuardArmory()
    self:updateSelectedMemberControls()
end

function NPCFW_FactionManagementUI:setFarmingClaimCompact(compact)
    compact = compact == true
    if (self.farmingClaimCompact == true) == compact then return end

    if compact then
        self.normalClaimGeometry = {
            x = self:getX(), y = self:getY(),
            width = self:getWidth(), height = self:getHeight(),
            minimumWidth = self.minimumWidth,
            minimumHeight = self.minimumHeight,
            backgroundColor = {
                r = self.backgroundColor.r,
                g = self.backgroundColor.g,
                b = self.backgroundColor.b,
                a = self.backgroundColor.a,
            },
        }
        self.farmingClaimCompact = true
        self.title = getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaClaim")
        self.minimumWidth = FARMING_CLAIM_COMPACT_WIDTH
        self.minimumHeight = FARMING_CLAIM_COMPACT_HEIGHT
        self:setWidth(FARMING_CLAIM_COMPACT_WIDTH)
        self:setHeight(FARMING_CLAIM_COMPACT_HEIGHT)
        self:setX(math.max(factionPx(10),
            getCore():getScreenWidth() - FARMING_CLAIM_COMPACT_WIDTH
                - factionPx(18)))
        self:setY(factionPx(36))
        self.contentX = PAD
        self.contentW = FARMING_CLAIM_COMPACT_WIDTH - PAD * 2
        self.contentY = self:titleBarHeight() + PAD
        self.halfContentW = math.floor((self.contentW - PAD) / 2)
        -- opaque so world highlights and the old full-size window do not show
        -- through the claim controls.
        self.backgroundColor = { r = 0.025, g = 0.032, b = 0.026, a = 1.0 }
    else
        local geometry = self.normalClaimGeometry
        self.farmingClaimCompact = false
        self.title = NPCFW_FactionTarget.title(getText("IGUI_NPCFW_FactionManagementUI_FactionManagement"))
        if geometry then
            self.minimumWidth = geometry.minimumWidth or geometry.width
            self.minimumHeight = geometry.minimumHeight or geometry.height
            self:setWidth(geometry.width)
            self:setHeight(geometry.height)
            self:setX(geometry.x)
            self:setY(geometry.y)
            if geometry.backgroundColor then
                self.backgroundColor = geometry.backgroundColor
            end
        end
        local th = self:titleBarHeight()
        self.contentX = PAD
        self.contentW = self:getWidth() - PAD * 2
        self.contentY = th + PAD + BUTTON_HGT + PAD
        self.halfContentW = math.floor((self.contentW - PAD) / 2)
        self.normalClaimGeometry = nil
    end

    setMainTabsAttached(self, not compact)
    self:rebuildContent()
    self:bringToTop()
end

function NPCFW_FactionManagementUI:updateSafehouseSelectionState(force)
    local now = nowMs()
    if not force and now < (self.nextSelectionRefreshMs or 0) then return end
    self.nextSelectionRefreshMs = now + SELECTION_REFRESH_INTERVAL_MS

    local selection = NPCFW_SafehouseSelection
    local active = selection and selection.IsActive and selection.IsActive() == true
    local pending = selection and selection.HasPending and selection.HasPending() == true
    local canConfirm = selection and selection.CanConfirm and selection.CanConfirm() == true
    self.selectionActive = active
    self.selectionMode = active and selection.GetActiveMode and selection.GetActiveMode() or nil
    self.hasPending = pending
    self.canConfirm = canConfirm
    self.selectionStatusLabel = nil
    if active then
        if selection.GetPendingStatusLabel then
            self.selectionStatusLabel = selection.GetPendingStatusLabel()
        end
        self.selectionStatusLabel = self.selectionStatusLabel
            or (self.selectionMode == "lumber"
                and getText("IGUI_NPCFW_FactionManagementUI_PaintOneContinuousLumberAreaInTheWorld")
                or self.selectionMode == "lumber_drop"
                and getText("IGUI_NPCFW_FactionManagementUI_PaintAMultiTileFloorAreaForTheLumberDropsite")
            or self.selectionMode == "corpse"
                and getText("IGUI_NPCFW_FactionManagementUI_ClickOneFloorTileOutsideTheSafehouseForTheCorpseZone")
                or getText("IGUI_NPCFW_FactionManagementUI_PaintASafehouseAreaInTheWorld"))
    end

    local areaView = self.safehouseAreaView or "MAIN"
    local mainView = areaView == "MAIN"
    local lumberView = areaView == "LUMBER"
    local mainControlsVisible = not active and mainView
    local lumberControlsVisible = not active and lumberView

    setButtonVisible(self.buttons.AREA_NAV_MAIN, not active)
    setButtonVisible(self.buttons.AREA_NAV_LUMBER, not active)
    setButtonVisible(self.buttons.OPEN_FARMING_AREAS, not active)
    setButtonVisible(self.buttons.SAVE_SAFEHOUSE_NAME,
        mainControlsVisible and self.hasSafehouse == true)
    if self.safehouseNameEntry then
        self.safehouseNameEntry:setVisible(
            mainControlsVisible and self.hasSafehouse == true)
        self.safehouseNameEntry:setEditable(
            mainControlsVisible and self.hasSafehouse == true)
    end

    setButtonVisible(self.buttons.SELECT_NEW, mainControlsVisible)
    setButtonVisible(self.buttons.EXPAND, mainControlsVisible)
    setButtonVisible(self.buttons.REMOVE_LAST, mainControlsVisible)
    setButtonVisible(self.buttons.DELETE, mainControlsVisible)
    setButtonVisible(self.buttons.SHOW_AREA, mainControlsVisible)
    setButtonVisible(self.buttons.SHOW_LUMBER_AREA, lumberControlsVisible)
    setButtonVisible(self.buttons.DRAW_LUMBER_AREA, lumberControlsVisible)
    setButtonVisible(self.buttons.SET_LUMBER_DROPSITE, lumberControlsVisible)
    setButtonVisible(self.buttons.CLEAR_LUMBER_DROPSITE, lumberControlsVisible)
    setButtonVisible(self.buttons.TOGGLE_LUMBER_AREA, lumberControlsVisible)
    setButtonVisible(self.buttons.CLEAR_LUMBER_AREA, lumberControlsVisible)
    setButtonVisible(self.buttons.LUMBER_OUTPUT_LOGS, lumberControlsVisible)
    setButtonVisible(self.buttons.LUMBER_OUTPUT_PLANKS, lumberControlsVisible)
    setButtonVisible(self.buttons.APPLY_LUMBER_TARGETS, lumberControlsVisible)
    setButtonVisible(self.buttons.SHOW_CORPSE_ZONE, mainControlsVisible)
    setButtonVisible(self.buttons.SET_CORPSE_ZONE, mainControlsVisible)
    setButtonVisible(self.buttons.CLEAR_CORPSE_ZONE, mainControlsVisible)
    if self.lumberLogTargetEntry then
        self.lumberLogTargetEntry:setVisible(lumberControlsVisible)
    end
    if self.lumberPlankTargetEntry then
        self.lumberPlankTargetEntry:setVisible(lumberControlsVisible)
    end
    setButtonVisible(self.buttons.CONFIRM, active)
    setButtonVisible(self.buttons.CANCEL, active)
    setButtonEnabled(self.buttons.CONFIRM, canConfirm)
    setButtonEnabled(self.buttons.CANCEL, active)
    if self.buttons.CONFIRM then
        local label = selection and selection.GetPendingActionLabel and selection.GetPendingActionLabel()
        setButtonTitle(self.buttons.CONFIRM, label or getText("IGUI_NPCFW_FactionManagementUI_ConfirmSelection"))
    end
    local previewActive = selection and selection.IsPreviewActive
        and selection.IsPreviewActive("safehouse") == true
    if self.buttons.SHOW_AREA then
        setButtonTitle(self.buttons.SHOW_AREA,
            previewActive and getText("IGUI_NPCFW_FactionManagementUI_HideArea") or getText("IGUI_NPCFW_FactionManagementUI_ShowArea"))
    end
    if self.buttons.SELECT_NEW then
        setButtonTitle(self.buttons.SELECT_NEW,
            self.hasSafehouse and getText("IGUI_NPCFW_FactionManagementUI_Redraw") or getText("IGUI_NPCFW_FactionManagementUI_ClaimArea"))
    end
    local lumberPreviewActive = selection and selection.IsPreviewActive
        and selection.IsPreviewActive("lumber") == true
    if self.buttons.SHOW_LUMBER_AREA then
        setButtonTitle(self.buttons.SHOW_LUMBER_AREA,
            lumberPreviewActive and getText("IGUI_NPCFW_FactionManagementUI_HideTrees") or getText("IGUI_NPCFW_FactionManagementUI_ShowTrees"))
    end
    if self.buttons.DRAW_LUMBER_AREA then
        setButtonTitle(self.buttons.DRAW_LUMBER_AREA,
            self.hasLumberArea and getText("IGUI_NPCFW_FactionManagementUI_RedrawArea") or getText("IGUI_NPCFW_FactionManagementUI_DrawArea"))
    end
    if self.buttons.SET_LUMBER_DROPSITE then
        setButtonTitle(self.buttons.SET_LUMBER_DROPSITE,
            self.hasLumberDropSite and getText("IGUI_NPCFW_FactionManagementUI_MoveDropsite") or getText("IGUI_NPCFW_FactionManagementUI_SetDropsite"))
    end
    if self.buttons.SHOW_CORPSE_ZONE then
        local showing = selection and selection.IsPreviewActive
            and selection.IsPreviewActive("corpse") == true
        setButtonTitle(self.buttons.SHOW_CORPSE_ZONE,
            showing and getText("IGUI_NPCFW_FactionManagementUI_HideZone") or getText("IGUI_NPCFW_FactionManagementUI_ShowZone"))
    end
    if self.buttons.SET_CORPSE_ZONE then
        setButtonTitle(self.buttons.SET_CORPSE_ZONE,
            self.hasCorpseZone and getText("IGUI_NPCFW_FactionManagementUI_MoveZone") or getText("IGUI_NPCFW_FactionManagementUI_SetZone"))
    end
    if self.buttons.TOGGLE_LUMBER_AREA then
        setButtonTitle(self.buttons.TOGGLE_LUMBER_AREA,
            self.lumberAreaEnabled and getText("IGUI_NPCFW_FactionManagementUI_Disable") or getText("IGUI_NPCFW_FactionManagementUI_Enable"))
    end
    if self.buttons.DELETE then
        local armed = self.clearClaimArmedUntil
            and nowMs() < self.clearClaimArmedUntil
            and self.hasSafehouse == true
        setButtonTitle(self.buttons.DELETE,
            armed and getText("IGUI_NPCFW_FactionManagementUI_ConfirmClear") or getText("IGUI_NPCFW_FactionManagementUI_ClearClaim"))
        if not armed then self.clearClaimArmedUntil = nil end
    end
    if self.buttons.CLEAR_LUMBER_AREA then
        local armed = self.clearLumberAreaArmedUntil
            and nowMs() < self.clearLumberAreaArmedUntil
            and self.hasLumberArea == true
        setButtonTitle(self.buttons.CLEAR_LUMBER_AREA,
            armed and getText("IGUI_NPCFW_FactionManagementUI_ConfirmClear") or getText("IGUI_NPCFW_FactionManagementUI_ClearArea"))
        if not armed then self.clearLumberAreaArmedUntil = nil end
    end
end

function NPCFW_FactionManagementUI:updateSelectedMemberControls()
    local selectedMember = self:getSelectedMember()
    local selectedId = selectedMember and selectedMember.npcId or nil
    local selectedJob = selectedMember and (selectedMember.safehouseJob or "NONE") or "NONE"
    local selectionChanged = self.controlledMemberId ~= selectedId
    local savedJobChanged = self.controlledMemberJob ~= selectedJob
    if selectionChanged or savedJobChanged then
        self.controlledMemberId = selectedId
        self.controlledMemberJob = selectedJob
        self:refreshSelectedCookStatus()
        self:refreshGuardConfig()
        self:refreshGuardArmory()
    end

    local effectiveJob = selectedJob
    local isCook = selectedMember ~= nil and effectiveJob == "COOK"
    local isHauler = selectedMember ~= nil and effectiveJob == "HAULER"
    local isLumberjack = selectedMember ~= nil and effectiveJob == "LUMBERJACK"
    local safehouseLumberView = self.activeTab == "SAFEHOUSE"
        and (self.safehouseAreaView or "MAIN") == "LUMBER"
        and self.selectionActive ~= true
    local lumberSettingsVisible = safehouseLumberView or isLumberjack
    local lumberSettingsEditable = self.hasLumberArea == true
        and (safehouseLumberView or isLumberjack)
    local isGuard = selectedMember ~= nil and effectiveJob == "GUARD"
    local guardConfig = self.guardConfigNpcId == selectedId and self.guardConfig or nil
    local guardFocus = tostring(guardConfig and guardConfig.focus or "GUARD_POST")
    local guardHasArea = false
    if guardConfig then
        if guardFocus == "PATROL" then
            guardHasArea = tonumber(guardConfig.routeCount or 0) > 0
        else
            guardHasArea = guardConfig.hasGuardPost == true
        end
    end
    local guardSelectionActive = isGuard
        and NPCFW_GuardSelection
        and NPCFW_GuardSelection.IsActive
        and NPCFW_GuardSelection.IsActive(selectedId) == true
    if self.buttons.AREA_NAV_MAIN then
        setButtonTitle(self.buttons.AREA_NAV_MAIN, self.hasSafehouse
            and getText("IGUI_NPCFW_FactionManagementUI_MainSafehouseClaimed") or getText("IGUI_NPCFW_FactionManagementUI_MainSafehouse"))
        self.buttons.AREA_NAV_MAIN:setEnable(true)
    end
    if self.buttons.AREA_NAV_LUMBER then
    local lumberState = not self.hasLumberArea and getText("IGUI_NPCFW_Common_NotSet")
        or self.lumberAreaEnabled and getText("IGUI_NPCFW_Common_Enabled")
        or getText("IGUI_NPCFW_Common_Disabled")
        setButtonTitle(self.buttons.AREA_NAV_LUMBER,
            getText("IGUI_NPCFW_FactionManagementUI_LumberArea_3") .. lumberState)
        self.buttons.AREA_NAV_LUMBER:setEnable(self.hasSafehouse == true)
    end
    setButtonEnabled(self.buttons.SAVE_SAFEHOUSE_NAME,
        self.hasSafehouse == true and npcfwSetPartySafehouseName ~= nil)
    setButtonEnabled(self.buttons.REMOVE_LAST, self.areaCount > 1)
    setButtonEnabled(self.buttons.DELETE, self.hasSafehouse == true)
    setButtonEnabled(self.buttons.SHOW_AREA, self.hasSafehouse == true)
    setButtonEnabled(self.buttons.EXPAND, self.hasSafehouse == true)
    setButtonEnabled(self.buttons.DRAW_LUMBER_AREA, self.hasSafehouse == true)
    setButtonEnabled(self.buttons.SHOW_LUMBER_AREA, self.hasLumberArea == true)
    setButtonEnabled(self.buttons.SET_LUMBER_DROPSITE,
        self.hasLumberArea == true
            and (npcfwSetPartyLumberDropSiteBounds ~= nil
                or npcfwSetPartyLumberDropSite ~= nil))
    setButtonEnabled(self.buttons.CLEAR_LUMBER_DROPSITE,
        self.hasLumberDropSite == true and npcfwClearPartyLumberDropSite ~= nil)
    setButtonEnabled(self.buttons.TOGGLE_LUMBER_AREA, self.hasLumberArea == true)
    setButtonEnabled(self.buttons.CLEAR_LUMBER_AREA, self.hasLumberArea == true)
    setButtonEnabled(self.buttons.SHOW_CORPSE_ZONE, self.hasCorpseZone == true)
    setButtonEnabled(self.buttons.SET_CORPSE_ZONE,
        self.hasSafehouse == true and npcfwSetPartyCorpseZone ~= nil)
    setButtonEnabled(self.buttons.CLEAR_CORPSE_ZONE,
        self.hasCorpseZone == true and npcfwClearPartyCorpseZone ~= nil)
    setButtonEnabled(self.buttons.ADD_PARTY,
        selectedMember and not selectedMember.isPartyMember and selectedMember.isLive and self.hasPartySlot)
    setButtonEnabled(self.buttons.SEND_SAFEHOUSE,
        self.hasSafehouse == true and selectedMember
            and selectedMember.isPartyMember and selectedMember.isLive)
    setButtonVisible(self.buttons.ADD_PARTY, not NPCFW_FactionTarget.id)
    setButtonVisible(self.buttons.SEND_SAFEHOUSE, not NPCFW_FactionTarget.id)
    setButtonVisible(self.buttons.OPEN_COOK_REQUESTS, isCook and not NPCFW_FactionTarget.id)
    setButtonVisible(self.buttons.MANAGE_COOK_STORAGE, isCook)
    -- hauler toggle only shows for haulers, its label mirrors the saved flag
    setButtonVisible(self.buttons.HAULER_LOOT_GROUND, isHauler)
    setButtonEnabled(self.buttons.HAULER_LOOT_GROUND,
        isHauler and npcfwSetHaulerLootGround ~= nil)
    if isHauler then
        local lootOn = selectedMember.haulerLootGround == true
        setButtonTitle(self.buttons.HAULER_LOOT_GROUND,
            lootOn and getText("IGUI_NPCFW_FactionManagementUI_PickUpLooseItemsOn") or getText("IGUI_NPCFW_FactionManagementUI_PickUpLooseItemsOff"))
    end
    setButtonVisible(self.buttons.LUMBER_OUTPUT_LOGS, lumberSettingsVisible)
    setButtonVisible(self.buttons.LUMBER_OUTPUT_PLANKS, lumberSettingsVisible)
    setButtonVisible(self.buttons.APPLY_LUMBER_TARGETS, lumberSettingsVisible)
    if self.lumberLogTargetEntry then
        self.lumberLogTargetEntry:setVisible(lumberSettingsVisible)
        self.lumberLogTargetEntry:setEditable(
            lumberSettingsEditable
                and self.pendingLumberSawLogs ~= true
                and (npcfwSetPartyLumberSettings ~= nil
                    or npcfwSetPartyLumberStockTargets ~= nil))
    end
    if self.lumberPlankTargetEntry then
        self.lumberPlankTargetEntry:setVisible(lumberSettingsVisible)
        self.lumberPlankTargetEntry:setEditable(
            lumberSettingsEditable
                and self.pendingLumberSawLogs == true
                and (npcfwSetPartyLumberSettings ~= nil
                    or npcfwSetPartyLumberStockTargets ~= nil))
    end
    setButtonEnabled(self.buttons.OPEN_COOK_REQUESTS,
        isCook and selectedMember.isLive and NPCFW_OpenCookRequest ~= nil)
    setButtonEnabled(self.buttons.MANAGE_COOK_STORAGE, isCook)
    setButtonEnabled(self.buttons.LUMBER_OUTPUT_LOGS,
        lumberSettingsEditable
            and (npcfwSetPartyLumberSettings ~= nil
                or npcfwSetPartyLumberSawLogs ~= nil))
    setButtonEnabled(self.buttons.LUMBER_OUTPUT_PLANKS,
        lumberSettingsEditable
            and (npcfwSetPartyLumberSettings ~= nil
                or npcfwSetPartyLumberSawLogs ~= nil))
    setButtonEnabled(self.buttons.APPLY_LUMBER_TARGETS,
        lumberSettingsEditable
            and (npcfwSetPartyLumberSettings ~= nil
                or (npcfwSetPartyLumberSawLogs ~= nil
                    and npcfwSetPartyLumberStockTargets ~= nil)))
    styleLumberOutputButton(
        self.buttons.LUMBER_OUTPUT_LOGS,
        self.pendingLumberSawLogs ~= true)
    styleLumberOutputButton(
        self.buttons.LUMBER_OUTPUT_PLANKS,
        self.pendingLumberSawLogs == true)
    if self.buttons.OPEN_FARMING_AREAS then
        local count = math.max(0, toInt((self.summary or {}).farmingAreaCount or 0))
        setButtonTitle(self.buttons.OPEN_FARMING_AREAS,
            getText("IGUI_NPCFW_FactionManagementUI_FarmingAreas_3") .. tostring(count) .. ")  >")
        self.buttons.OPEN_FARMING_AREAS:setEnable(self.hasSafehouse == true)
    end

    setButtonVisible(self.buttons.GUARD_FOCUS_POST, isGuard and not guardSelectionActive)
    setButtonVisible(self.buttons.GUARD_FOCUS_PATROL, isGuard and not guardSelectionActive)
    setButtonVisible(self.buttons.SHOW_GUARD_AREA, isGuard and not guardSelectionActive)
    setButtonVisible(self.buttons.DRAW_GUARD_AREA, isGuard and not guardSelectionActive)
    setButtonVisible(self.buttons.CLEAR_GUARD_AREA, isGuard and not guardSelectionActive)
    setButtonVisible(self.buttons.CONFIRM_GUARD_AREA, guardSelectionActive)
    setButtonVisible(self.buttons.CANCEL_GUARD_AREA, guardSelectionActive)
    setButtonVisible(self.buttons.APPLY_GUARD_FIREARM, isGuard)
    if self.guardGunCombo then
        self.guardGunCombo:setVisible(isGuard)
        self.guardGunCombo:setEnabled(
            isGuard
                and self.guardArmoryNpcId == selectedId
                and not self.guardGunCombo:isEmpty()
                and npcfwSetGuardFirearmSelection ~= nil)
    end
    if self.guardMagazineCombo then
        local firearmOption = self:getSelectedGuardFirearmOption()
        self.guardMagazineCombo:setVisible(isGuard)
        self.guardMagazineCombo:setEnabled(
            isGuard
                and firearmOption ~= nil
                and firearmOption.externalMagazine == true
                and not self.guardMagazineCombo:isEmpty()
                and npcfwSetGuardFirearmSelection ~= nil)
    end

    setButtonEnabled(self.buttons.GUARD_FOCUS_POST,
        isGuard and guardFocus ~= "GUARD_POST" and npcfwSetGuardFocus ~= nil)
    setButtonEnabled(self.buttons.GUARD_FOCUS_PATROL,
        isGuard and guardFocus ~= "PATROL" and npcfwSetGuardFocus ~= nil)
    setButtonEnabled(self.buttons.SHOW_GUARD_AREA, isGuard and guardHasArea)
    setButtonEnabled(self.buttons.DRAW_GUARD_AREA,
        isGuard and npcfwSetGuardPostBounds ~= nil and npcfwSetGuardPatrolRoute ~= nil)
    setButtonEnabled(self.buttons.CLEAR_GUARD_AREA, isGuard and guardHasArea)
    setButtonEnabled(self.buttons.CONFIRM_GUARD_AREA,
        guardSelectionActive and NPCFW_GuardSelection.CanConfirm())
    setButtonEnabled(self.buttons.CANCEL_GUARD_AREA, guardSelectionActive)
    setButtonEnabled(self.buttons.APPLY_GUARD_FIREARM,
        isGuard
            and self.guardFirearmDirty == true
            and npcfwSetGuardFirearmSelection ~= nil)

    if self.buttons.GUARD_FOCUS_POST then
        setButtonTitle(self.buttons.GUARD_FOCUS_POST,
            (guardFocus == "GUARD_POST" and getText("IGUI_NPCFW_FactionManagementUI_X") or "[ ] ") .. getText("IGUI_NPCFW_FactionManagementUI_GuardPost"))
    end
    if self.buttons.GUARD_FOCUS_PATROL then
        setButtonTitle(self.buttons.GUARD_FOCUS_PATROL,
            (guardFocus == "PATROL" and getText("IGUI_NPCFW_FactionManagementUI_X") or "[ ] ") .. getText("IGUI_NPCFW_FactionManagementUI_PatrolRoute"))
    end
    if self.buttons.DRAW_GUARD_AREA then
        setButtonTitle(self.buttons.DRAW_GUARD_AREA,
            (guardHasArea and getText("IGUI_NPCFW_FactionManagementUI_Redraw_2") or getText("IGUI_NPCFW_FactionManagementUI_Draw_2"))
                .. (guardFocus == "PATROL" and getText("IGUI_NPCFW_FactionManagementUI_Route") or getText("IGUI_NPCFW_FactionManagementUI_Post")))
    end
    if self.buttons.CLEAR_GUARD_AREA then
        setButtonTitle(self.buttons.CLEAR_GUARD_AREA,
            guardFocus == "PATROL" and getText("IGUI_NPCFW_FactionManagementUI_ClearRoute") or getText("IGUI_NPCFW_FactionManagementUI_ClearPost"))
    end
    if self.buttons.SHOW_GUARD_AREA then
        local showing = NPCFW_GuardSelection
            and NPCFW_GuardSelection.IsPreviewActive
            and NPCFW_GuardSelection.IsPreviewActive(selectedId)
        setButtonTitle(self.buttons.SHOW_GUARD_AREA,
            showing and getText("IGUI_NPCFW_FactionManagementUI_Hide") or getText("IGUI_NPCFW_FactionManagementUI_Show"))
    end
    self.guardSelectionStatusLabel = guardSelectionActive
        and NPCFW_GuardSelection.GetPendingStatusLabel()
        or nil
end

function NPCFW_FactionManagementUI:applySnapshot(summary, roster, force)
    local previousSawLogs = self.lumberSawLogs
    local previousTargetLogs = self.lumberTargetLogs
    local previousTargetPlanks = self.lumberTargetPlanks
    local nextSummarySignature = summarySignature(summary)
    local nextRosterSignature = rosterSignature(roster)
    local summaryChanged = nextSummarySignature ~= self.lastSummarySignature
    local rosterChanged = nextRosterSignature ~= self.lastRosterSignature
    self.lastSummarySignature = nextSummarySignature
    self.lastRosterSignature = nextRosterSignature
    self.summary = summary
    self.rosterEntries = roster
    self.hasSafehouse = self.summary and self.summary.hasSafehouse == true
    if self.safehouseNameEntry and not self.safehouseNameEntry:isFocused() then
        local safehouseName = self.hasSafehouse
            and tostring(self.summary.name or getText("IGUI_NPCFW_FactionManagementUI_FactionSafehouse")) or ""
        if self.safehouseNameEntry:getText() ~= safehouseName then
            self.safehouseNameEntry:setText(safehouseName)
        end
    end
    self.areaCount = self.summary and tonumber(self.summary.areaCount or 0) or 0
    self.storageCount = self.summary and tonumber(self.summary.storageCount or self.summary.containerCount or 0) or 0
    self.waterSourceCount = self.summary and tonumber(self.summary.waterSourceCount or 0) or 0
    self.hasCorpseZone = self.summary and self.summary.hasCorpseZone == true
    self.hasLumberArea = self.summary and self.summary.hasLumberArea == true
    self.lumberAreaEnabled = self.hasLumberArea
        and self.summary.lumberAreaEnabled == true
    self.lumberSawLogs = self.hasLumberArea
        and self.summary.lumberSawLogs == true
    if self.pendingLumberSawLogs == nil
            or self.lumberSettingsDirty ~= true
            or previousSawLogs ~= self.lumberSawLogs then
        self.pendingLumberSawLogs = self.lumberSawLogs
        self.lumberSettingsDirty = false
    end
    self.hasLumberDropSite = self.hasLumberArea
        and self.summary.hasLumberDropSite == true
    self.lumberTargetLogs = self.hasLumberArea
        and math.max(0, toInt(self.summary.lumberTargetLogs or 0))
        or 0
    self.lumberTargetPlanks = self.hasLumberArea
        and math.max(0, toInt(self.summary.lumberTargetPlanks or 0))
        or 0
    self.lumberStockLogs = self.hasLumberArea
        and math.max(0, toInt(self.summary.lumberStockLogs or 0))
        or 0
    self.lumberStockPlanks = self.hasLumberArea
        and math.max(0, toInt(self.summary.lumberStockPlanks or 0))
        or 0
    self.hasFarmingArea = self.summary and self.summary.hasFarmingArea == true
    self.farmingAreaEnabled = self.hasFarmingArea
        and self.summary.farmingAreaEnabled == true
    local targetsChanged = previousTargetLogs == nil
        or previousTargetPlanks == nil
        or previousTargetLogs ~= self.lumberTargetLogs
        or previousTargetPlanks ~= self.lumberTargetPlanks
    local targetEntryFocused = (self.lumberLogTargetEntry
            and self.lumberLogTargetEntry:isFocused())
        or (self.lumberPlankTargetEntry
            and self.lumberPlankTargetEntry:isFocused())
    if targetsChanged then self.lumberTargetEntrySyncPending = true end
    local syncTargetEntries = self.lumberTargetEntrySyncPending == true
        and not targetEntryFocused
    if syncTargetEntries and self.lumberLogTargetEntry then
        self.lumberLogTargetEntry:setText(tostring(self.lumberTargetLogs))
    end
    if syncTargetEntries and self.lumberPlankTargetEntry then
        self.lumberPlankTargetEntry:setText(tostring(self.lumberTargetPlanks))
    end
    if syncTargetEntries then self.lumberTargetEntrySyncPending = nil end
    self.hasPartySlot = false
    if npcfwHasActivePartySlot then
        local ok, hasSlot = pcall(npcfwHasActivePartySlot)
        self.hasPartySlot = ok and hasSlot == true
    end

    self:applyTabVisibility()
    if NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.RefreshPreview then
        NPCFW_SafehouseSelection.RefreshPreview(self.summary)
    end
    if force or summaryChanged then self:refreshStorageList() end
    if force or summaryChanged then self:refreshFarmingAreaList() end
    if force or rosterChanged then self:refreshMemberList() end
    if self.activeTab == "MEMBERS" then
        self:refreshGuardConfig()
        self:refreshGuardArmory()
    end
    self:updateSafehouseSelectionState(true)
    self:updateSelectedMemberControls()
    if self.activeTab == "MEMBERS" then self:refreshSelectedCookStatus() end
end

function NPCFW_FactionManagementUI:refresh()
    self.nextDataRefreshMs = nowMs() + DATA_REFRESH_INTERVAL_MS
    self:applySnapshot(getSummary(), rosterEntries(), true)
end

function NPCFW_FactionManagementUI:pollRefresh()
    local now = nowMs()
    if now < (self.nextDataRefreshMs or 0) then return end
    self.nextDataRefreshMs = now + DATA_REFRESH_INTERVAL_MS
    self:applySnapshot(getSummary(), rosterEntries(), false)
end

function NPCFW_FactionManagementUI:setSafehouseObjectFilter(filter)
    if self.safehouseObjectFilter == filter then filter = nil end
    self.safehouseObjectFilter = filter
    if NPCFW_SafehouseStorageOverlay then
        if NPCFW_SafehouseStorageOverlay.SetSafehouseFilter then
            NPCFW_SafehouseStorageOverlay.SetSafehouseFilter(filter)
        end
        NPCFW_SafehouseStorageOverlay.SetActive(filter ~= nil and self:isVisible())
    end
    self:updateSafehouseSelectionState(true)
end

function NPCFW_FactionManagementUI:onButton(button)
    if not button or not self.player then return end
    if NPCFW_FactionTarget.id and (button.internal == "ADD_PARTY"
            or button.internal == "SEND_SAFEHOUSE" or button.internal == "OPEN_COOK_REQUESTS") then return end

    if button.internal == "TAB_SAFEHOUSE" then
        if self.activeTab == "FARMING"
                and NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive() then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        if NPCFW_GuardSelection then
            NPCFW_GuardSelection.Cancel(self.player, true)
            NPCFW_GuardSelection.SetPreviewActive(self.player, false)
        end
        self.activeTab = "SAFEHOUSE"
        self:refresh()
        return
    elseif button.internal == "TAB_STORAGE" then
        if NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive() then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        if NPCFW_GuardSelection then
            NPCFW_GuardSelection.Cancel(self.player, true)
            NPCFW_GuardSelection.SetPreviewActive(self.player, false)
        end
        self.activeTab = "STORAGE"
        self:refresh()
        return
    elseif button.internal == "TAB_MEMBERS" then
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        if NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive() then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        self.activeTab = "MEMBERS"
        self:refresh()
        return
    elseif button.internal == "AREA_NAV_MAIN" then
        self.safehouseAreaView = "MAIN"
        self:setSafehouseObjectFilter(nil)
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        self:rebuildContent()
        self:refresh()
        return
    elseif button.internal == "AREA_NAV_LUMBER" then
        self.safehouseAreaView = "LUMBER"
        self:setSafehouseObjectFilter(nil)
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        self:rebuildContent()
        self:refresh()
        return
    elseif button.internal == "SAVE_SAFEHOUSE_NAME" then
        local requestedName = self.safehouseNameEntry
            and self.safehouseNameEntry:getText() or nil
        local ok, saved = false, false
        if npcfwSetPartySafehouseName and requestedName then
            ok, saved = pcall(npcfwSetPartySafehouseName, requestedName)
        end
        if self.player.setHaloNote then
            self.player:setHaloNote(ok and saved
                    and getText("IGUI_NPCFW_FactionManagementUI_SafehouseNameSaved")
                    or getText("IGUI_NPCFW_FactionManagementUI_EnterAValidSafehouseName"),
                ok and saved and 165 or 255,
                ok and saved and 220 or 130,
                ok and saved and 165 or 110,
                220)
        end
        if ok and saved and self.safehouseNameEntry then
            self.safehouseNameEntry:unfocus()
            self:refresh()
        end
        return
    elseif button.internal == "OPEN_FARMING_AREAS" then
        self:setSafehouseObjectFilter(nil)
        if NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive() then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        self.activeTab = "FARMING"
        self:refresh()
        return
    elseif button.internal == "FARMING_BACK" then
        if NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive() then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
        end
        self.activeTab = "SAFEHOUSE"
        self:refresh()
        return
    elseif button.internal == "FARMING_CONFIRM_SELECTION" then
        if NPCFW_SafehouseSelection then
            local saved = NPCFW_SafehouseSelection.Confirm(self.player)
            if saved then
                self.selectedFarmingAreaId = type(saved) == "string" and saved or nil
                self.farmingExpandedId = self.selectedFarmingAreaId
            end
        end
    elseif button.internal == "FARMING_CANCEL_SELECTION" then
        if NPCFW_SafehouseSelection then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
    elseif button.internal == "SHOW_AREA" then
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            local showing = NPCFW_SafehouseSelection.IsPreviewActive
                and NPCFW_SafehouseSelection.IsPreviewActive("safehouse") == true
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, not showing, "safehouse")
        end
    elseif button.internal == "SELECT_NEW" then
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Start(self.player, "claim")
        NPCFW_SafehouseClaimUI.Open(self.player, self, "claim")
    elseif button.internal == "EXPAND" then
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Start(self.player, "expand")
        NPCFW_SafehouseClaimUI.Open(self.player, self, "expand")
    elseif button.internal == "CONFIRM" then
        NPCFW_SafehouseSelection.Confirm(self.player)
    elseif button.internal == "CANCEL" then
        NPCFW_SafehouseSelection.Cancel(self.player)
    elseif button.internal == "REMOVE_LAST" then
        if npcfwRemoveLastPartySafehouseArea then
            local ok, removed = pcall(npcfwRemoveLastPartySafehouseArea)
            if self.player.Say then
                self.player:Say(ok and removed and getText("IGUI_NPCFW_FactionManagementUI_SafehouseChunkRemoved") or getText("IGUI_NPCFW_FactionManagementUI_NoSafehouseChunkToRemove"))
            end
        end
    elseif button.internal == "DELETE" then
        local now = nowMs()
        if not self.clearClaimArmedUntil or now >= self.clearClaimArmedUntil then
            self.clearClaimArmedUntil = now + 3000
            setButtonTitle(button, getText("IGUI_NPCFW_FactionManagementUI_ConfirmClear"))
            if self.player.setHaloNote then
                self.player:setHaloNote(getText("IGUI_NPCFW_FactionManagementUI_ClickConfirmClearWithin3SecondsToRemoveTheClaim"),
                    255, 170, 110, 220)
            end
            return
        end
        self.clearClaimArmedUntil = nil
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Delete(self.player)
    elseif button.internal == "SHOW_LUMBER_AREA" then
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            local showing = NPCFW_SafehouseSelection.IsPreviewActive
                and NPCFW_SafehouseSelection.IsPreviewActive("lumber") == true
            NPCFW_SafehouseSelection.SetPreviewActive(self.player, not showing, "lumber")
        end
    elseif button.internal == "SHOW_CORPSE_ZONE" then
        if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
            local showing = NPCFW_SafehouseSelection.IsPreviewActive
                and NPCFW_SafehouseSelection.IsPreviewActive("corpse") == true
            NPCFW_SafehouseSelection.SetPreviewActive(
                self.player, not showing, "corpse")
        end
    elseif button.internal == "SET_CORPSE_ZONE" then
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Start(self.player, "corpse")
        NPCFW_LumberClaimUI.Open(self.player, self, "corpse")
    elseif button.internal == "CLEAR_CORPSE_ZONE" then
        if npcfwClearPartyCorpseZone then
            local ok, cleared = pcall(npcfwClearPartyCorpseZone)
            if self.player.setHaloNote then
                self.player:setHaloNote(ok and cleared
                        and getText("IGUI_NPCFW_FactionManagementUI_CorpseZoneCleared") or getText("IGUI_NPCFW_FactionManagementUI_CouldNotClearCorpseZone"),
                    ok and cleared and 170 or 255,
                    ok and cleared and 220 or 130,
                    ok and cleared and 170 or 110, 200)
            end
            if ok and cleared then self:refresh() end
        end
    elseif button.internal == "DRAW_LUMBER_AREA" then
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Start(self.player, "lumber")
        NPCFW_LumberClaimUI.Open(self.player, self, "lumber")
    elseif button.internal == "SET_LUMBER_DROPSITE" then
        self:setSafehouseObjectFilter(nil)
        NPCFW_SafehouseSelection.Start(self.player, "lumber_drop")
        NPCFW_LumberClaimUI.Open(self.player, self, "lumber_drop")
    elseif button.internal == "CLEAR_LUMBER_DROPSITE" then
        if npcfwClearPartyLumberDropSite then
            local ok, cleared = pcall(npcfwClearPartyLumberDropSite)
            if self.player.setHaloNote then
                self.player:setHaloNote(
                    ok and cleared
                        and getText("IGUI_NPCFW_FactionManagementUI_LumberDropsiteCleared")
                        or getText("IGUI_NPCFW_FactionManagementUI_CouldNotClearTheLumberDropsite"),
                    ok and cleared and 170 or 255,
                    ok and cleared and 220 or 130,
                    ok and cleared and 170 or 110,
                    200)
            end
            if ok and cleared then self:refresh() end
        end
    elseif button.internal == "TOGGLE_LUMBER_AREA" then
        if npcfwSetPartyLumberAreaEnabled then
            local enable = not self.lumberAreaEnabled
            local ok, changed = pcall(npcfwSetPartyLumberAreaEnabled, enable)
            if self.player.setHaloNote then
                self.player:setHaloNote(ok and changed
                    and (enable and getText("IGUI_NPCFW_FactionManagementUI_LumberAreaEnabled") or getText("IGUI_NPCFW_FactionManagementUI_LumberAreaDisabled"))
                    or getText("IGUI_NPCFW_FactionManagementUI_CouldNotUpdateLumberArea"),
                    ok and changed and 170 or 255,
                    ok and changed and 220 or 130,
                    ok and changed and 170 or 110,
                    200)
            end
        end
    elseif button.internal == "CLEAR_LUMBER_AREA" then
        local now = nowMs()
        if not self.clearLumberAreaArmedUntil or now >= self.clearLumberAreaArmedUntil then
            self.clearLumberAreaArmedUntil = now + 3000
            if self.player.setHaloNote then
                self.player:setHaloNote(
                    getText("IGUI_NPCFW_FactionManagementUI_ClickConfirmClearWithin3SecondsToRemoveTheLumberArea"),
                    255, 170, 110, 220)
            end
            self:updateSafehouseSelectionState(true)
            return
        end
        self.clearLumberAreaArmedUntil = nil
        NPCFW_SafehouseSelection.DeleteLumberArea(self.player)
    elseif button.internal == "LUMBER_OUTPUT_LOGS"
            or button.internal == "LUMBER_OUTPUT_PLANKS" then
        local sawLogs = button.internal == "LUMBER_OUTPUT_PLANKS"
        if self.pendingLumberSawLogs ~= sawLogs then
            self.pendingLumberSawLogs = sawLogs
            self.lumberSettingsDirty = true
        end
        self:updateSelectedMemberControls()
    elseif button.internal == "APPLY_LUMBER_TARGETS" then
        if self.lumberLogTargetEntry
                and self.lumberPlankTargetEntry then
            local targetLogs = math.min(10000,
                math.max(0, toInt(self.lumberLogTargetEntry:getText())))
            local targetPlanks = math.min(10000,
                math.max(0, toInt(self.lumberPlankTargetEntry:getText())))
            self.lumberLogTargetEntry:setText(tostring(targetLogs))
            self.lumberPlankTargetEntry:setText(tostring(targetPlanks))
            local ok, saved = false, false
            if npcfwSetPartyLumberSettings then
                ok, saved = pcall(
                    npcfwSetPartyLumberSettings,
                    self.pendingLumberSawLogs == true,
                    targetLogs, targetPlanks)
            elseif npcfwSetPartyLumberSawLogs
                    and npcfwSetPartyLumberStockTargets then
                local outputOk, outputSaved = pcall(
                    npcfwSetPartyLumberSawLogs,
                    self.pendingLumberSawLogs == true)
                local targetOk, targetsSaved = pcall(
                    npcfwSetPartyLumberStockTargets, targetLogs, targetPlanks)
                ok = outputOk and targetOk
                saved = outputSaved and targetsSaved
            end
            if self.player.setHaloNote then
                self.player:setHaloNote(
                    ok and saved
                        and getText("IGUI_NPCFW_FactionManagementUI_LumberOutputAndStockTargetSaved")
                        or getText("IGUI_NPCFW_FactionManagementUI_CouldNotSaveLumberSettings"),
                    ok and saved and 170 or 255,
                    ok and saved and 220 or 130,
                    ok and saved and 170 or 110,
                    200)
            end
            if ok and saved then
                self.lumberSettingsDirty = false
                self:refresh()
            end
        end
    elseif button.internal == "ADD_PARTY" then
        local selected = self:getSelectedMember()
        local npc = selected and getNpcObject(selected.npcId)
        if npc and npcfwAddToActiveParty then
            local ok, added = pcall(npcfwAddToActiveParty, npc, self.player)
            if ok and added then
                NPCFW_Gibberish.emitSituation(
                    npc, "Party", "NPC is called from the safehouse into the party", {})
            end
            if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
                pcall(function() NPCFW_PartyUI.RefreshNow() end)
            end
        end
    elseif button.internal == "SEND_SAFEHOUSE" then
        local selected = self:getSelectedMember()
        local npc = selected and getNpcObject(selected.npcId)
        if npc and npcfwSendToSafehouse then
            local ok, sent = pcall(npcfwSendToSafehouse, npc)
            if ok and sent then
                NPCFW_Gibberish.emitSituation(
                    npc, "Party", "NPC is sent from the party back to the safehouse", {})
            end
            if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
                pcall(function() NPCFW_PartyUI.RefreshNow() end)
            end
        end
    elseif button.internal == "GUARD_FOCUS_POST"
            or button.internal == "GUARD_FOCUS_PATROL" then
        local selected = self:getSelectedMember()
        local focus = button.internal == "GUARD_FOCUS_PATROL" and "PATROL" or "GUARD_POST"
        if selected and selected.npcId and npcfwSetGuardFocus then
            local ok, changed = pcall(npcfwSetGuardFocus, selected.npcId, focus)
            if ok and changed then
                if NPCFW_GuardSelection then
                    NPCFW_GuardSelection.SetPreviewActive(self.player, false)
                end
                self:refreshGuardConfig()
            end
        end
    elseif button.internal == "SHOW_GUARD_AREA" then
        local selected = self:getSelectedMember()
        if selected and self.guardConfig and NPCFW_GuardSelection then
            local showing = NPCFW_GuardSelection.IsPreviewActive(selected.npcId)
            NPCFW_GuardSelection.SetPreviewActive(
                self.player,
                not showing,
                selected.npcId,
                self.guardConfig)
        end
    elseif button.internal == "DRAW_GUARD_AREA" then
        local selected = self:getSelectedMember()
        if selected and selected.npcId and self.guardConfig and NPCFW_GuardSelection then
            local focus = tostring(self.guardConfig.focus or "GUARD_POST")
            if NPCFW_GuardSelection.Start(
                    self.player,
                    focus,
                    selected.npcId,
                    self.guardConfig) then
                NPCFW_GuardClaimUI.Open(self.player, self, focus, selected.npcId)
            end
        end
    elseif button.internal == "CONFIRM_GUARD_AREA" then
        if NPCFW_GuardSelection then
            NPCFW_GuardSelection.Confirm(self.player)
            self:refreshGuardConfig()
        end
    elseif button.internal == "CANCEL_GUARD_AREA" then
        if NPCFW_GuardSelection then NPCFW_GuardSelection.Cancel(self.player) end
    elseif button.internal == "CLEAR_GUARD_AREA" then
        local selected = self:getSelectedMember()
        local config = self.guardConfig
        if selected and selected.npcId and config then
            local clearFunction = tostring(config.focus or "GUARD_POST") == "PATROL"
                and npcfwClearGuardPatrolRoute
                or npcfwClearGuardPost
            if clearFunction then
                local ok, cleared = pcall(clearFunction, selected.npcId)
                if ok and cleared then
                    if NPCFW_GuardSelection then
                        NPCFW_GuardSelection.SetPreviewActive(self.player, false)
                    end
                    self:refreshGuardConfig()
                end
            end
        end
    elseif button.internal == "APPLY_GUARD_FIREARM" then
        local selected = self:getSelectedMember()
        local fullType = tostring(self.pendingGuardFirearmType or "")
        local magazineCount = math.max(1,
            toInt(self.pendingGuardMagazineCount
                or (self.guardConfig or {}).requestedMagazineCount
                or 1))
        if selected
                and selected.npcId
                and fullType ~= ""
                and npcfwSetGuardFirearmSelection then
            local ok, changed = pcall(
                npcfwSetGuardFirearmSelection,
                selected.npcId,
                fullType,
                magazineCount)
            if self.player.setHaloNote then
                self.player:setHaloNote(
                    ok and changed and getText("IGUI_NPCFW_FactionManagementUI_GuardFirearmLoadoutSaved")
                        or getText("IGUI_NPCFW_FactionManagementUI_ThatFirearmIsNoLongerAvailableInTheArmory"),
                    ok and changed and 170 or 255,
                    ok and changed and 220 or 130,
                    ok and changed and 170 or 110,
                    200)
            end
            self:refreshGuardConfig()
            self:refreshGuardArmory()
        end
    elseif button.internal == "OPEN_COOK_REQUESTS" then
        local selected = self:getSelectedMember()
        local npc = selected and getNpcObject(selected.npcId)
        if npc and NPCFW_OpenCookRequest then
            NPCFW_OpenCookRequest(self.player, npc)
        end
    elseif button.internal == "MANAGE_COOK_STORAGE" then
        self.activeTab = "STORAGE"
    elseif button.internal == "HAULER_LOOT_GROUND" then
        -- flip the per-hauler loose item flag. the roster value is the source of truth,
        -- since the npc may not be loaded right now
        local selected = self:getSelectedMember()
        if selected and selected.npcId and npcfwSetHaulerLootGround then
            local current = selected.haulerLootGround == true
            local ok, changed = pcall(npcfwSetHaulerLootGround, selected.npcId, not current)
            if ok and changed then
                selected.haulerLootGround = not current
                if self.player.setHaloNote then
                    self.player:setHaloNote(
                        (not current) and getText("IGUI_NPCFW_FactionManagementUI_HaulerWillPickUpLooseItems")
                            or getText("IGUI_NPCFW_FactionManagementUI_HaulerWillLeaveLooseItemsAlone"),
                        170, 220, 170, 200)
                end
            end
        end
    end

    self:refresh()
end

function NPCFW_FactionManagementUI:onMemberJobChanged(combo, npcId)
    local jobId = combo and combo:getSelectedData()
    if not npcId or not jobId or not npcfwSetSafehouseJob then return end
    local previousJob = "NONE"
    if self.memberList and self.memberList.items then
        for index, item in ipairs(self.memberList.items) do
            if item.item and item.item.npcId == npcId then
                self.memberList.selected = index
                previousJob = tostring(item.item.safehouseJob or "NONE")
                break
            end
        end
    end
    local nextJob = tostring(jobId)
    local ok, changed = pcall(npcfwSetSafehouseJob, npcId, nextJob)
    if ok and changed and previousJob ~= nextJob then
        local npc = getNpcObject(npcId)
        if npc then
            if nextJob == "NONE" then
                NPCFW_Gibberish.emitSituation(
                    npc, "Orders", "Job removed", {})
            elseif previousJob == "NONE" then
                NPCFW_Gibberish.emitSituation(
                    npc, "Orders", "Assigned a job", {})
            else
                NPCFW_Gibberish.emitSituation(
                    npc, "Orders", "Job changed", {})
            end
        end
    end
    self:refresh()
end

function NPCFW_FactionManagementUI:updateFarmingRowHeights()
    if not self.farmingAreaList or not self.farmingAreaList.items then return end
    local totalHeight = 0
    for _, item in ipairs(self.farmingAreaList.items) do
        local expanded = false
        local cards = item.item and item.item.cards or nil
        for column = 1, 2 do
            local card = cards and cards[column] or nil
            if card and not card.isAdd and card.id == self.farmingExpandedId then
                expanded = true
                break
            end
        end
        item.height = FARMING_ROW_HEIGHT + (expanded and FARMING_DRAWER_HEIGHT or 0)
        totalHeight = totalHeight + item.height
    end
    self.farmingAreaList:setScrollHeight(totalHeight)
end

function NPCFW_FactionManagementUI:refreshFarmingAreaList()
    if not self.farmingAreaList then return end
    local previousScroll = self.farmingAreaList:getYScroll()
    local previous = selectedFarmingAreaCard(self.farmingAreaList)
    local previousId = self.farmingExpandedId
        or self.selectedFarmingAreaId or (previous and previous.id)

    self.farmingAreaList:clear()
    self.farmingAreaList:setScrollHeight(0)
    local selectedIndex = 1
    local selectedColumn = 1
    for index, row in ipairs(farmingAreaCardRows(self.summary)) do
        self.farmingAreaList:addItem(getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaCards"), row)
        for column = 1, 2 do
            local card = row.cards[column]
            if previousId and card and card.id == previousId then
                selectedIndex = index
                selectedColumn = column
            end
        end
    end
    if #self.farmingAreaList.items == 0 then
        self.farmingAreaList.selected = -1
    else
        self.farmingAreaList.selected = selectedIndex
        self.farmingAreaList.selectedCardColumn = selectedColumn
    end
    local selected = selectedFarmingAreaCard(self.farmingAreaList)
    self.selectedFarmingAreaId = selected and not selected.isAdd and selected.id or nil
    self.farmingExpandedId = self.selectedFarmingAreaId
    self:updateFarmingRowHeights()
    self.farmingAreaList:setYScroll(previousScroll)
    if self.selectedFarmingAreaId then
        self.farmingAreaList:ensureVisible(selectedIndex)
    end
    self:updateFarmingAreaControls()
end

function NPCFW_FactionManagementUI:beginFarmingAreaSelection()
    if not self.player or not NPCFW_SafehouseSelection then return end
    if NPCFW_SafehouseSelection.SetPreviewActive then
        NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
    end
    self.clearFarmingAreaArmedId = nil
    self.clearFarmingAreaArmedUntil = nil
    NPCFW_SafehouseSelection.Start(
        self.player, "farming", nil, "AUTO", "Base.HandShovel", getText("IGUI_NPCFW_Common_Automatic"),
        "CLASSIC_ROWS")
    NPCFW_FarmingClaimUI.Open(self.player, self)
end

function NPCFW_FactionManagementUI:onFarmingLayoutComboChanged(combo)
    if self.suppressFarmingLayoutChange or not combo or combo:isEmpty()
            or not NPCFW_SafehouseSelection
            or not NPCFW_SafehouseSelection.SetPendingFarmingLayoutMode then return end
    NPCFW_SafehouseSelection.SetPendingFarmingLayoutMode(
        tostring(combo:getSelectedData() or "CLASSIC_ROWS"))
    self:updateFarmingAreaControls()
end

function NPCFW_FactionManagementUI:onFarmingCropComboChanged(combo)
    if self.suppressFarmingCropChange or not combo or combo:isEmpty() then return end
    local cropId = tostring(combo:getSelectedData() or "AUTO")
    local option = farmingCropOptionById(self.farmingCropOptions, cropId)
    if not option then return end
    local card = selectedFarmingAreaCard(self.farmingAreaList)
    if not card or card.isAdd or not card.id
            or card.cropPolicy == option.id
            or not npcfwSetPartyFarmingCropPolicyById then return end
    local ok, changed = pcall(
        npcfwSetPartyFarmingCropPolicyById, card.id, option.id)
    if self.player and self.player.setHaloNote then
        self.player:setHaloNote(
            ok and changed and (getText("IGUI_NPCFW_FactionManagementUI_FarmCropSetTo") .. option.label .. ".")
                or getText("IGUI_NPCFW_FactionManagementUI_CouldNotChangeThisFarmingAreaSCrop"),
            ok and changed and 170 or 255,
            ok and changed and 220 or 130,
            ok and changed and 170 or 110,
            200)
    end
    if ok and changed then
        self.selectedFarmingAreaId = card.id
        self:refresh()
    end
end

function NPCFW_FactionManagementUI:onFarmingSeedBearingChanged(
        index, selected, arg1, arg2, tickBox)
    if self.suppressFarmingSeedBearingChange then return end
    local card = selectedFarmingAreaCard(self.farmingAreaList)
    if not card or card.isAdd or not card.id
            or not npcfwSetPartyFarmingWaitUntilSeedBearingById then
        self:updateFarmingAreaControls()
        return
    end
    local enabled = selected == true
    if card.waitUntilSeedBearing == enabled then return end
    local ok, changed = pcall(
        npcfwSetPartyFarmingWaitUntilSeedBearingById, card.id, enabled)
    if self.player and self.player.setHaloNote then
        self.player:setHaloNote(
            ok and changed
                and (enabled
                    and getText("IGUI_NPCFW_FactionManagementUI_ThisFarmWillWaitForSeedBearingCrops")
                    or getText("IGUI_NPCFW_FactionManagementUI_ThisFarmWillHarvestCropsWhenRipe"))
                or getText("IGUI_NPCFW_FactionManagementUI_CouldNotChangeThisFarmingAreaSHarvestPolicy"),
            ok and changed and 170 or 255,
            ok and changed and 220 or 130,
            ok and changed and 170 or 110,
            200)
    end
    if ok and changed then
        self.selectedFarmingAreaId = card.id
        self:refresh()
    else
        self:updateFarmingAreaControls()
    end
end

function NPCFW_FactionManagementUI:updateFarmingAreaControls()
    local card = selectedFarmingAreaCard(self.farmingAreaList)
    local drawing = NPCFW_SafehouseSelection
        and NPCFW_SafehouseSelection.IsActive
        and NPCFW_SafehouseSelection.IsActive() == true
        and NPCFW_SafehouseSelection.GetActiveMode
        and NPCFW_SafehouseSelection.GetActiveMode() == "farming"
    local hasCard = card ~= nil and card.isAdd ~= true and card.id ~= nil
        and card.id == self.farmingExpandedId
    setButtonVisible(self.buttons.FARMING_BACK, not drawing)
    setButtonVisible(self.buttons.FARMING_CONFIRM_SELECTION, drawing)
    setButtonVisible(self.buttons.FARMING_CANCEL_SELECTION, drawing)
    setButtonEnabled(self.buttons.FARMING_CONFIRM_SELECTION,
        drawing and NPCFW_SafehouseSelection.CanConfirm())
    setButtonEnabled(self.buttons.FARMING_CANCEL_SELECTION, drawing)
    if self.farmingAreaList then self.farmingAreaList:setVisible(not drawing) end
    if self.farmingLayoutCombo then
        self.farmingLayoutCombo:setVisible(drawing)
        self.farmingLayoutCombo:setEnabled(drawing)
        if drawing and NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode then
            self.suppressFarmingLayoutChange = true
            self.farmingLayoutCombo:setSelectedData(
                NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode()
                    or "CLASSIC_ROWS")
            self.suppressFarmingLayoutChange = false
        end
    end
    local drawerTop = nil
    if hasCard and self.farmingAreaList and self.farmingAreaList.selected ~= -1 then
        drawerTop = self.farmingAreaList:topOfItem(self.farmingAreaList.selected)
            + FARMING_ROW_HEIGHT - factionPx(4)
    end
    local cropVisible = hasCard and not drawing and drawerTop ~= nil
        and drawerTop >= 0
        and drawerTop + FARMING_DRAWER_HEIGHT <= self.farmingAreaList:getHeight()
    if self.farmingDrawerPanel then
        self.farmingDrawerPanel:setVisible(cropVisible)
        if cropVisible then
            self.farmingDrawerPanel:setX(0)
            self.farmingDrawerPanel:setY(drawerTop)
            if self.farmingDrawerPanel.bringToTop then
                self.farmingDrawerPanel:bringToTop()
            end
        end
    end
    if self.farmingCropCombo then
        self.farmingCropCombo:setVisible(cropVisible)
        self.farmingCropCombo:setEnabled(cropVisible)
        if cropVisible then
            self.farmingCropCombo:setX(factionPx(14))
            self.farmingCropCombo:setY(factionPx(33))
            self.farmingCropCombo:setWidth(self.contentW - factionPx(248))
        end
    end
    local cropPolicy = hasCard and card.cropPolicy or "AUTO"
    if self.farmingCropCombo and cropVisible then
        self.suppressFarmingCropChange = true
        self.farmingCropCombo:setSelectedData(cropPolicy or "AUTO")
        self.suppressFarmingCropChange = false
    end
    local armed = hasCard
        and self.clearFarmingAreaArmedId == card.id
        and self.clearFarmingAreaArmedUntil
        and nowMs() < self.clearFarmingAreaArmedUntil
    if not armed then
        self.clearFarmingAreaArmedId = nil
        self.clearFarmingAreaArmedUntil = nil
    end
    if self.buttons.FARMING_CONFIRM_SELECTION and drawing then
        setButtonTitle(self.buttons.FARMING_CONFIRM_SELECTION,
            NPCFW_SafehouseSelection.GetPendingActionLabel()
                or getText("IGUI_NPCFW_FactionManagementUI_SelectAnArea"))
    end
end

function NPCFW_FactionManagementUI:onGuardGunComboChanged(combo)
    if self.suppressGuardFirearmChange or not combo or combo:isEmpty() then return end
    local selected = self:getSelectedMember()
    if not selected or not selected.npcId then return end
    self.pendingGuardFirearmType = tostring(combo:getSelectedData() or "")
    self:updateGuardFirearmDirty()
    self:updateSelectedMemberControls()
end

function NPCFW_FactionManagementUI:onGuardMagazineComboChanged(combo)
    if self.suppressGuardMagazineChange or not combo or combo:isEmpty() then return end
    local selected = self:getSelectedMember()
    if not selected or not selected.npcId then return end
    self.pendingGuardMagazineCount = math.max(1,
        toInt(combo:getSelectedData() or 1))
    self:updateGuardFirearmDirty()
    self:updateSelectedMemberControls()
end

local function drawFarmingDrawerButton(list, x, y, w, h, label, destructive)
    local bgR, bgG, bgB = 0.075, 0.095, 0.075
    local borderR, borderG, borderB = 0.34, 0.46, 0.34
    local accentR, accentG, accentB = 0.30, 0.72, 0.34
    local textR, textG, textB = 0.82, 0.90, 0.82
    if destructive then
        bgR, bgG, bgB = 0.27, 0.065, 0.055
        borderR, borderG, borderB = 0.66, 0.20, 0.16
        accentR, accentG, accentB = 0.72, 0.20, 0.16
        textR, textG, textB = 0.96, 0.56, 0.50
    end
    list:drawRect(x, y, w, h, 0.94, bgR, bgG, bgB)
    list:drawRectBorder(x, y, w, h, 0.88, borderR, borderG, borderB)
    list:drawRect(x, y, factionPx(3), h, 0.95, accentR, accentG, accentB)
    local fitted = fitFactionText(label, UIFont.Small, w - factionPx(16))
    local textW = getTextManager():MeasureStringX(UIFont.Small, fitted)
    list:drawText(fitted, x + math.floor((w - textW) / 2),
        y + math.floor((h - FONT_HGT_SMALL) / 2),
        textR, textG, textB, 1, UIFont.Small)
end

local function drawFarmingDrawer(list, y, card, selectedX, cardW)
    local owner = list.ownerUI
    local width = list:getWidth()
    local drawerY = y + FARMING_ROW_HEIGHT - factionPx(4)
    local drawerH = FARMING_DRAWER_HEIGHT - factionPx(4)
    local bgA, bgR, bgG, bgB = 0.92, 0.045, 0.052, 0.060
    list:drawRect(0, drawerY, width, drawerH, bgA, bgR, bgG, bgB)
    list:drawRectBorder(0, drawerY, width, drawerH, 0.86, 0.42, 0.62, 0.36)
    list:drawRect(selectedX + factionPx(1), drawerY,
        cardW - factionPx(2), factionPx(2), bgA, bgR, bgG, bgB)
    list:drawText(getText("IGUI_NPCFW_FactionManagementUI_Crop"), factionPx(14), drawerY + factionPx(11),
        0.58, 0.68, 0.60, 1, UIFont.Small)

    -- b42 combo boxes can drop their border over a scrolling list, so paint the field under
    -- it to read as a selector while keeping the real dropdown.
    local cropX, cropY, cropW, cropH = factionPx(14),
        drawerY + factionPx(30), width - factionPx(248), factionPx(30)
    list:drawRect(cropX, cropY, cropW, cropH,
        0.94, 0.065, 0.074, 0.068)
    list:drawRectBorder(cropX, cropY, cropW, cropH,
        0.72, 0.31, 0.42, 0.32)
    list:drawText(getText("IGUI_NPCFW_FactionManagementUI_V"), cropX + cropW - factionPx(18), cropY + factionPx(6),
        0.66, 0.74, 0.67, 1, UIFont.Small)

    list:drawRect(width - factionPx(220), drawerY + factionPx(12),
        factionPx(1), drawerH - factionPx(24),
        0.46, 0.28, 0.36, 0.30)

    local seedX, seedY, seedW, seedH = farmingSeedBearingRect(width)
    local selected = card.waitUntilSeedBearing == true
    list:drawRect(seedX, drawerY + seedY, seedW, seedH,
        selected and 0.88 or 0.58,
        selected and 0.10 or 0.055,
        selected and 0.13 or 0.068,
        selected and 0.085 or 0.062)
    list:drawRectBorder(seedX, drawerY + seedY, seedW, seedH,
        selected and 0.70 or 0.34,
        selected and 0.46 or 0.28,
        selected and 0.62 or 0.34,
        selected and 0.28 or 0.30)
    local boxY = drawerY + seedY + math.floor((seedH - factionPx(14)) / 2)
    list:drawRectBorder(seedX + factionPx(9), boxY,
        factionPx(14), factionPx(14), 0.78,
        selected and 0.72 or 0.42,
        selected and 0.82 or 0.48,
        selected and 0.42 or 0.46)
    if selected then
        list:drawRect(seedX + factionPx(12), boxY + factionPx(3),
            factionPx(8), factionPx(8),
            1, 0.46, 0.82, 0.42)
    end
    list:drawText(fitFactionText(getText("IGUI_NPCFW_FactionManagementUI_WaitUntilSeedBearingBeforeHarvest"),
            UIFont.Small, seedW - factionPx(40)), seedX + factionPx(32),
        drawerY + seedY + math.floor((seedH - FONT_HGT_SMALL) / 2),
        0.82, 0.87, 0.83, 1, UIFont.Small)

    local toggleX, toggleY, toggleW, toggleH = farmingToggleRect(width)
    drawFarmingDrawerButton(list, toggleX, drawerY + toggleY,
        toggleW, toggleH, card.enabled and getText("IGUI_NPCFW_FactionManagementUI_DisableFarm") or getText("IGUI_NPCFW_FactionManagementUI_EnableFarm"), false)
    local armed = owner
        and owner.clearFarmingAreaArmedId == card.id
        and owner.clearFarmingAreaArmedUntil
        and nowMs() < owner.clearFarmingAreaArmedUntil
    local deleteX, deleteY, deleteW, deleteH = farmingDeleteRect(width)
    drawFarmingDrawerButton(list, deleteX, drawerY + deleteY,
        deleteW, deleteH, armed and getText("IGUI_NPCFW_FactionManagementUI_ConfirmDelete") or getText("IGUI_NPCFW_FactionManagementUI_DeleteFarm"), true)
end

function NPCFW_FactionManagementUI:drawFarmingAreaItem(y, item, alt)
    if not item.height then item.height = self.itemheight end
    local row = item.item or {}
    local cards = row.cards or {}
    local gap = factionPx(8)
    local cardW = math.floor((self:getWidth() - gap) / 2)
    local expandedCard = nil
    local expandedX = 0
    for column = 1, 2 do
        local card = cards[column]
        if card then
            local x = (column - 1) * (cardW + gap)
            local selected = self.selected == item.index
                and (self.selectedCardColumn or 1) == column
            if card.isAdd then
                self:drawRect(x, y + factionPx(3), cardW, FARMING_CARD_HEIGHT,
                    selected and 0.38 or 0.24, 0.055, 0.075, 0.055)
                self:drawRectBorder(x, y + factionPx(3), cardW, FARMING_CARD_HEIGHT,
                    selected and 0.90 or 0.42, 0.42, 0.66, 0.42)
                local plus = "+"
                local plusW = getTextManager():MeasureStringX(UIFont.Large, plus)
                self:drawText(plus, x + math.floor((cardW - plusW) / 2),
                    y + factionPx(17),
                    0.60, 0.82, 0.60, 1, UIFont.Large)
                self:drawTextCentre(getText("IGUI_NPCFW_FactionManagementUI_NewFarmingArea"), x + math.floor(cardW / 2),
                    y + factionPx(57),
                    0.88, 0.92, 0.88, 1, UIFont.Small)
                self:drawTextCentre(getText("IGUI_NPCFW_FactionManagementUI_DrawANewField"), x + math.floor(cardW / 2),
                    y + factionPx(79),
                    0.52, 0.62, 0.54, 1, UIFont.Small)
            else
                self:drawRect(x, y + factionPx(3), cardW, FARMING_CARD_HEIGHT,
                    selected and 0.48 or 0.34,
                    selected and 0.13 or 0.055,
                    selected and 0.18 or 0.075,
                    selected and 0.13 or 0.055)
                self:drawRectBorder(x, y + factionPx(3), cardW, FARMING_CARD_HEIGHT,
                    selected and 0.95 or 0.45,
                    selected and 0.72 or 0.38,
                    selected and 0.88 or 0.52,
                    selected and 0.70 or 0.38)
                local _, cropTexture = farmingCropIcon(self.ownerUI, card)
                self:drawRect(x + factionPx(12), y + factionPx(17),
                    factionPx(46), factionPx(46),
                    0.42, 0.025, 0.045, 0.025)
                self:drawRectBorder(x + factionPx(12), y + factionPx(17),
                    factionPx(46), factionPx(46),
                    0.52, 0.30, 0.52, 0.30)
                if cropTexture then
                    self:drawTextureScaledAspect(cropTexture,
                        x + factionPx(17), y + factionPx(22),
                        factionPx(36), factionPx(36),
                        card.enabled and 1 or 0.50, 1, 1, 1)
                end
                self:drawText(fitFactionText(card.label or getText("IGUI_NPCFW_FactionManagementUI_Farm"), UIFont.Medium,
                        math.floor(cardW * 0.54)),
                    x + factionPx(70), y + factionPx(13),
                    0.95, 0.96, 0.95, 1, UIFont.Medium)
                self:drawText(fitFactionText(card.cropLabel or getText("IGUI_NPCFW_FactionManagementUI_Automatic"), UIFont.Small,
                        cardW - factionPx(84)),
                    x + factionPx(70), y + factionPx(40),
                    0.78, 0.86, 0.78, 1, UIFont.Small)
                self:drawText(tostring(card.tileCount or 0) .. getText("IGUI_NPCFW_FactionManagementUI_Tiles"),
                    x + factionPx(70), y + factionPx(63),
                    0.55, 0.64, 0.57, 1, UIFont.Small)
                local state = card.enabled and getText("IGUI_NPCFW_Common_Enabled") or getText("IGUI_NPCFW_Common_Disabled")
                local stateW = getTextManager():MeasureStringX(UIFont.Small, state)
                self:drawText(state,
                    x + cardW - stateW - factionPx(12), y + factionPx(15),
                    card.enabled and 0.42 or 0.72,
                    card.enabled and 0.84 or 0.62,
                    card.enabled and 0.46 or 0.40, 1, UIFont.Small)
                local details = selected and getText("IGUI_NPCFW_FactionManagementUI_DetailsV") or getText("IGUI_NPCFW_FactionManagementUI_Details")
                local detailsW = getTextManager():MeasureStringX(UIFont.Small, details)
                self:drawText(details, x + cardW - detailsW - factionPx(12),
                    y + factionPx(84),
                    selected and 0.84 or 0.58,
                    selected and 0.78 or 0.64,
                    selected and 0.48 or 0.70, 1, UIFont.Small)
                if self.ownerUI and card.id == self.ownerUI.farmingExpandedId then
                    expandedCard = card
                    expandedX = x
                end
            end
        end
    end
    if expandedCard then
        drawFarmingDrawer(self, y, expandedCard, expandedX, cardW)
    end
    return y + item.height
end

local function storagePreviewName(entry)
    return tostring(entry and entry.displayName or getText("IGUI_NPCFW_Common_Item"))
end

local function fitStorageText(text, maxWidth)
    return fitFactionText(text, UIFont.Small, maxWidth)
end

local function drawStorageDrawerButton(list, x, y, w, h, label, destructive, icons, chevron)
    local bgR, bgG, bgB = 0.085, 0.095, 0.105
    local borderR, borderG, borderB = 0.34, 0.39, 0.43
    if destructive then
        bgR, bgG, bgB = 0.27, 0.065, 0.055
        borderR, borderG, borderB = 0.66, 0.20, 0.16
    end
    list:drawRect(x, y, w, h, 0.94, bgR, bgG, bgB)
    list:drawRectBorder(x, y, w, h, 0.88, borderR, borderG, borderB)
    list:drawRect(x, y, factionPx(3), h, 0.95,
        destructive and 0.72 or 0.78,
        destructive and 0.20 or 0.54,
        destructive and 0.16 or 0.20)
    local textX = x + factionPx(12)
    if icons then
        NPCFW_SafehouseStorage.DrawRoleIcons(
            list, icons, x + factionPx(12), y + factionPx(7),
            factionPx(22), factionPx(22), 1, false)
        textX = x + factionPx(44)
    end
    list:drawText(fitFactionText(label, UIFont.Small,
            x + w - textX - factionPx(chevron and 24 or 10)),
        textX, y + math.floor((h - FONT_HGT_SMALL) / 2),
        destructive and 0.96 or 0.84,
        destructive and 0.56 or 0.87,
        destructive and 0.50 or 0.89, 1, UIFont.Small)
    if chevron then
        list:drawText(">", x + w - factionPx(18),
            y + math.floor((h - FONT_HGT_SMALL) / 2),
            0.72, 0.76, 0.78, 1, UIFont.Small)
    end
end

local function drawStorageCategory(list, x, y, w, h, label, icon, selected)
    list:drawRect(x, y, w, h, selected and 0.96 or 0.72,
        selected and 0.18 or 0.07,
        selected and 0.14 or 0.08,
        selected and 0.07 or 0.09)
    list:drawRectBorder(x, y, w, h, selected and 0.94 or 0.42,
        selected and 0.82 or 0.30,
        selected and 0.58 or 0.34,
        selected and 0.20 or 0.38)
    if icon then
        local iconSize = factionPx(15)
        local iconX = x + math.floor((w - iconSize) / 2)
        NPCFW_SafehouseStorage.DrawRoleIcons(list, icon,
            iconX, y + math.floor((h - iconSize) / 2),
            iconSize, iconSize, 1, false)
    end
end

local function drawStorageRoleToggle(list, x, y, w, h, label, selected, icon)
    list:drawRect(x, y, w, h, selected and 0.90 or 0.60,
        selected and 0.13 or 0.06,
        selected and 0.14 or 0.07,
        selected and 0.10 or 0.08)
    list:drawRectBorder(x, y, w, h, selected and 0.78 or 0.32,
        selected and 0.64 or 0.27,
        selected and 0.52 or 0.30,
        selected and 0.25 or 0.33)
    if icon then
        NPCFW_SafehouseStorage.DrawRoleIcons(list, icon,
            x + factionPx(7), y + factionPx(4),
            factionPx(17), factionPx(17), 1, false)
    else
        local boxY = y + math.floor((h - factionPx(13)) / 2)
        list:drawRectBorder(x + factionPx(8), boxY,
            factionPx(13), factionPx(13), 0.76,
            selected and 0.86 or 0.44,
            selected and 0.65 or 0.48,
            selected and 0.28 or 0.52)
        if selected then
            list:drawRect(x + factionPx(11), boxY + factionPx(3),
                factionPx(7), factionPx(7), 1, 0.86, 0.61, 0.22)
        end
    end
    list:drawText(fitStorageText(label, w - factionPx(36)),
        x + factionPx(29),
        y + math.floor((h - FONT_HGT_SMALL) / 2),
        0.82, 0.86, 0.88, 1, UIFont.Small)
end

local function drawStoragePagerButton(list, x, y, w, h, label, enabled)
    list:drawRect(x, y, w, h, enabled and 0.82 or 0.42,
        enabled and 0.09 or 0.06,
        enabled and 0.10 or 0.07,
        enabled and 0.11 or 0.08)
    list:drawRectBorder(x, y, w, h, enabled and 0.62 or 0.24,
        0.36, 0.40, 0.43)
    local textW = getTextManager():MeasureStringX(UIFont.Small, label)
    list:drawText(label, x + math.floor((w - textW) / 2),
        y + math.floor((h - FONT_HGT_SMALL) / 2),
        enabled and 0.82 or 0.42,
        enabled and 0.86 or 0.45,
        enabled and 0.88 or 0.48, 1, UIFont.Small)
end

local function drawStorageDrawer(list, y, card, selectedX, cardW)
    local owner = list.ownerUI
    local width = list:getWidth()
    local drawerY = y + STORAGE_ROW_HEIGHT - factionPx(4)
    local drawerH = STORAGE_DRAWER_HEIGHT - factionPx(4)
    local bgA, bgR, bgG, bgB = 0.92, 0.045, 0.052, 0.060

    list:drawRect(0, drawerY, width, drawerH, bgA, bgR, bgG, bgB)
    list:drawRectBorder(0, drawerY, width, drawerH, 0.88, 0.72, 0.48, 0.22)
    -- erase the drawer top edge under the selected card so both borders read as one piece
    -- without moving its neighbour.
    list:drawRect(selectedX + factionPx(1), drawerY,
        cardW - factionPx(2), factionPx(2), bgA, bgR, bgG, bgB)

    local left = factionPx(14)
    local right = width - factionPx(14)
    local previewX = factionPx(306)
    local previewW = right - previewX
    list:drawRect(previewX - factionPx(15), drawerY + factionPx(12),
        factionPx(1), drawerH - factionPx(24),
        0.58, 0.28, 0.31, 0.34)

    if card.kind == "WATER_SOURCE" then
        list:drawText(getText("IGUI_NPCFW_FactionManagementUI_WaterSource"), left, drawerY + factionPx(12),
            0.58, 0.66, 0.72, 1, UIFont.Small)
        local permissionFields = {
            { label = getText("IGUI_NPCFW_FactionManagementUI_AllowNpcCooking"), value = card.allowCooking ~= false },
            { label = getText("IGUI_NPCFW_FactionManagementUI_AllowNpcDrinking"), value = card.allowDrinking ~= false },
            { label = getText("IGUI_NPCFW_FactionManagementUI_AllowNpcBathing"), value = card.allowBathing ~= false },
        }
        for index, permission in ipairs(permissionFields) do
            local px, py, pw, ph = waterPermissionRect(index)
            drawStorageRoleToggle(list, px, drawerY + py, pw, ph,
                permission.label, permission.value)
        end
        local rx, ry, rw, rh = storageRemoveRect()
        drawStorageDrawerButton(list, rx, drawerY + ry, rw, rh,
            getText("IGUI_NPCFW_FactionManagementUI_RemoveAssignment"), true, nil, false)
        list:drawText(getText("IGUI_NPCFW_FactionManagementUI_1FLAvailable",
                string.format("%.1f", tonumber(card.waterAmount or 0) or 0)),
            previewX, drawerY + factionPx(30),
            0.48, 0.84, 0.96, 1, UIFont.Small)
        list:drawText(fitStorageText(
                getText("IGUI_NPCFW_FactionManagementUI_WaterSourcesHaveNoInventoryPreview"), previewW),
            previewX, drawerY + factionPx(68),
            0.58, 0.66, 0.72, 1, UIFont.Small)
        return
    end

    local preview = owner and owner.storagePreviewKey == card.listKey
        and owner.storagePreview or nil
    local totalItems = preview and math.max(0,
        math.floor(tonumber(preview.totalItems or 0) or 0)) or 0
    list:drawText(getText("IGUI_NPCFW_FactionManagementUI_StorageAssignment"), left, drawerY + factionPx(12),
        0.58, 0.66, 0.72, 1, UIFont.Small)
    local selectedCategory = storageRoleCategory(owner and owner.storageRoleCategory)
    for index, category in ipairs(STORAGE_ROLE_CATEGORIES) do
        local categoryX, categoryY, categoryW, categoryH = storageRoleCategoryRect(index)
        local categoryRole = NPCFW_SafehouseStorage.GetRole(category.roles[1])
        drawStorageCategory(list, categoryX, drawerY + categoryY,
            categoryW, categoryH, category.label, categoryRole.icon,
            category.id == selectedCategory.id)
    end
    local categoryLabelX = left + getTextManager():MeasureStringX(UIFont.Small,
        getText("IGUI_NPCFW_FactionManagementUI_StorageAssignment")) + factionPx(12)
    list:drawText(tostring(selectedCategory.label or selectedCategory.id),
        categoryLabelX, drawerY + factionPx(12), 0.86, 0.82, 0.55, 1, UIFont.Small)
    for index, roleId in ipairs(selectedCategory.roles) do
        local roleX, roleY, roleW, roleH = storageRoleRect(index)
        local role = NPCFW_SafehouseStorage.GetRole(roleId)
        local roleLabel = roleId == "TOOLS_FARMING"
            and getText("IGUI_NPCFW_FactionManagementUI_FarmingTools") or tostring(role.label or roleId)
        drawStorageRoleToggle(list, roleX, drawerY + roleY,
            roleW, roleH, roleLabel,
            NPCFW_SafehouseStorage.RoleStringHas(card.role, roleId), role.icon)
    end
    local customX, customY, customW, customH = storageCustomItemsRect()
    drawStorageRoleToggle(list, customX, drawerY + customY,
        customW, customH, getText("IGUI_NPCFW_FactionManagementUI_CustomItems"),
        NPCFW_SafehouseStorage.RoleHasItemFilter(card))
    local takingX, takingY, takingW, takingH = storageTakingRect()
    drawStorageRoleToggle(list, takingX, drawerY + takingY,
        takingW, takingH, getText("IGUI_NPCFW_FactionManagementUI_AllowNpcTakingItems"),
        card.allowTakingItems ~= false)
    local removeX, removeY, removeW, removeH = storageContainerRemoveRect()
    drawStorageDrawerButton(list, removeX, drawerY + removeY,
            removeW, removeH, getText("IGUI_NPCFW_Common_Remove"), true, nil, false)

    list:drawText(getText("IGUI_NPCFW_FactionManagementUI_Contents"), previewX, drawerY + factionPx(12),
        0.58, 0.66, 0.72, 1, UIFont.Small)

    if card.valid == false then
        list:drawText(fitStorageText(
                getText("IGUI_NPCFW_FactionManagementUI_ContainerIsNotCurrentlyLoadedOrNoLongerExists"), previewW),
            previewX, drawerY + factionPx(70),
            0.96, 0.46, 0.38, 1, UIFont.Small)
        return
    end
    if not preview then
        list:drawText(fitStorageText(getText("IGUI_NPCFW_FactionManagementUI_ReadingSelectedContainer"), previewW),
            previewX, drawerY + factionPx(70),
            0.66, 0.72, 0.76, 1, UIFont.Small)
        return
    end
    if preview.available ~= true then
        list:drawText(fitStorageText(
                getText("IGUI_NPCFW_FactionManagementUI_ItemsAreUnavailableUntilThisWorldSquareIsLoaded"), previewW),
            previewX, drawerY + factionPx(70),
            0.90, 0.64, 0.38, 1, UIFont.Small)
        return
    end
    if totalItems == 0 then
        list:drawText(fitStorageText(getText("IGUI_NPCFW_FactionManagementUI_ThisContainerIsEmpty"), previewW),
            previewX, drawerY + factionPx(70),
            0.66, 0.72, 0.76, 1, UIFont.Small)
        return
    end

    local entries = preview.entries or {}
    local pages = math.max(1, math.ceil(#entries / STORAGE_CONTENTS_PAGE_SIZE))
    local page = math.min(pages, math.max(1,
        math.floor(tonumber(owner and owner.storageItemPage or 1) or 1)))
    if owner then owner.storageItemPage = page end
    local firstIndex = (page - 1) * STORAGE_CONTENTS_PAGE_SIZE + 1
    local itemW = right - previewX
    for visibleIndex = 1, STORAGE_CONTENTS_PAGE_SIZE do
        local entry = entries[firstIndex + visibleIndex - 1]
        if not entry then break end
        local itemY = drawerY + factionPx(36)
            + (visibleIndex - 1) * factionPx(31)
        list:drawRect(previewX, itemY, itemW, factionPx(27),
            visibleIndex % 2 == 0 and 0.72 or 0.58,
            0.065, 0.074, 0.082)
        list:drawRectBorder(previewX, itemY, itemW, factionPx(27),
            0.34, 0.25, 0.29, 0.32)
        if entry.icon then
            list:drawTextureScaledAspect(entry.icon, previewX + factionPx(5),
                itemY + factionPx(3), factionPx(21), factionPx(21), 1, 1, 1, 1)
        else
            list:drawRectBorder(previewX + factionPx(5), itemY + factionPx(3),
                factionPx(21), factionPx(21), 0.48, 0.38, 0.42, 0.46)
        end
        local count = math.max(1,
            math.floor(tonumber(entry.count or 1) or 1))
        local countText = "x" .. tostring(count)
        local countW = getTextManager():MeasureStringX(UIFont.Small, countText)
        list:drawText(fitStorageText(storagePreviewName(entry),
                itemW - countW - factionPx(48)),
            previewX + factionPx(34), itemY + factionPx(5),
            0.82, 0.86, 0.88, 1, UIFont.Small)
        list:drawText(countText, right - countW - factionPx(7),
            itemY + factionPx(5),
            0.66, 0.76, 0.82, 1, UIFont.Small)
    end
    if pages > 1 then
        local previousX, previousY, previousW, previousH = storageContentsPreviousRect()
        drawStoragePagerButton(list, previousX, drawerY + previousY,
            previousW, previousH, getText("IGUI_NPCFW_FactionManagementUI_Previous"), page > 1)
        local nextX, nextY, nextW, nextH = storageContentsNextRect(width)
        drawStoragePagerButton(list, nextX, drawerY + nextY,
            nextW, nextH, getText("IGUI_NPCFW_FactionManagementUI_Next"), page < pages)
        local pageText = getText("IGUI_NPCFW_FactionManagementUI_Page") .. tostring(page) .. " / " .. tostring(pages)
        local pageTextW = getTextManager():MeasureStringX(UIFont.Small, pageText)
        list:drawText(pageText, previewX + math.floor((itemW - pageTextW) / 2),
            drawerY + previousY + factionPx(6),
            0.62, 0.68, 0.72, 1, UIFont.Small)
    end
end

function NPCFW_FactionManagementUI:drawStorageItem(y, item, alt)
    if not item.height then item.height = self.itemheight end
    local row = item.item or {}
    local cards = row.cards or {}
    local gap = factionPx(8)
    local cardW = math.floor((self:getWidth() - gap) / 2)
    local expandedCard = nil
    local expandedX = 0
    for column = 1, 2 do
        local card = cards[column]
        if card then
            local x = (column - 1) * (cardW + gap)
            local selected = self.selected == item.index and (self.selectedCardColumn or 1) == column
            self:drawRect(x, y + factionPx(3), cardW, STORAGE_CARD_HEIGHT,
                selected and 0.48 or 0.34,
                selected and 0.16 or 0.07, selected and 0.18 or 0.07, selected and 0.20 or 0.07)
            self:drawRectBorder(x, y + factionPx(3), cardW, STORAGE_CARD_HEIGHT,
                selected and 0.95 or 0.45,
                selected and 0.90 or 0.48, selected and 0.78 or 0.48, selected and 0.34 or 0.48)

            local cardLine = math.max(FONT_HGT_SMALL + factionPx(4), factionPx(19))
            local cardTop = y + factionPx(9)
            NPCFW_SafehouseStorage.DrawRoleIcons(self, card.roleIcons,
                x + factionPx(10), y + factionPx(12),
                factionPx(34), factionPx(34), 1, false)
            self:drawText(fitStorageText(card.roleLabel or getText("IGUI_NPCFW_FactionManagementUI_Storage"),
                    cardW - factionPx(172)),
                x + factionPx(54), cardTop,
                0.95, 0.95, 0.95, 1, UIFont.Small)
            self:drawText(fitStorageText(card.title or getText("IGUI_NPCFW_FactionManagementUI_Container"),
                    cardW - factionPx(66)),
                x + factionPx(54), cardTop + cardLine,
                0.76, 0.84, 0.90, 1, UIFont.Small)
            self:drawText(fitStorageText(
                    getText("IGUI_NPCFW_FactionManagementUI_Location") .. tostring(card.subtitle or ""),
                    cardW - factionPx(20)),
                x + factionPx(10), cardTop + cardLine * 2 + factionPx(5),
                0.58, 0.68, 0.76, 1, UIFont.Small)
            local valid = card.valid ~= false
            self:drawText(fitStorageText(storageCardStatus(card),
                    cardW - factionPx(20)),
                x + factionPx(10), cardTop + cardLine * 3 + factionPx(5),
                valid and 0.68 or 0.96, valid and 0.82 or 0.42, valid and 0.68 or 0.36,
                1, UIFont.Small)
            local details = selected and getText("IGUI_NPCFW_FactionManagementUI_DetailsV") or getText("IGUI_NPCFW_FactionManagementUI_Details")
            local detailsW = getTextManager():MeasureStringX(UIFont.Small, details)
            self:drawText(details, x + cardW - detailsW - factionPx(10),
                y + factionPx(9),
                selected and 0.94 or 0.58, selected and 0.76 or 0.64,
                selected and 0.42 or 0.70, 1, UIFont.Small)
            if self.ownerUI and card.listKey == self.ownerUI.storageExpandedKey then
                expandedCard = card
                expandedX = x
            end
        end
    end
    if expandedCard then
        drawStorageDrawer(self, y, expandedCard, expandedX, cardW)
    end
    return y + item.height
end

function NPCFW_FactionManagementUI:drawMemberItem(y, item, alt)
    if not item.height then item.height = self.itemheight end
    if self.selected == item.index then
        self:drawSelection(0, y, self:getWidth(), item.height - 1)
    elseif self.mouseoverselected == item.index and self:isMouseOver() and not self:isMouseOverScrollBar() then
        self:drawMouseOverHighlight(0, y, self:getWidth(), item.height - 1)
    elseif alt then
        self:drawRect(0, y, self:getWidth(), item.height - 1, 0.12, 1, 1, 1)
    end

    local data = item.item or {}
    local width = self:getWidth()
    local assignmentX, jobX, activityX = memberColumns(width)
    self:drawText(fitFactionText(data.displayName or getText("IGUI_NPCFW_Common_NPC"), UIFont.Small,
            assignmentX - factionPx(16)),
        factionPx(8), y + factionPx(8), 0.95, 0.95, 0.95, 1, UIFont.Small)
    self:drawText(fitFactionText(assignmentLabel(data.assignment), UIFont.Small,
            jobX - assignmentX - factionPx(8)), assignmentX,
        y + factionPx(8), 0.74, 0.90, 1.0, 1, UIFont.Small)
    self:drawText(fitFactionText(data.safehouseJobLabel or getText("IGUI_NPCFW_FactionManagementUI_Idle"), UIFont.Small,
            activityX - jobX - factionPx(8)), jobX,
        y + factionPx(8), 0.92, 0.82, 0.62, 1, UIFont.Small)
    return y + item.height
end

function NPCFW_FactionManagementUI:prerender()
    ISCollapsableWindow.prerender(self)
    if not self._dbgDumped then
        self._dbgDumped = true
        local L = self.safehouseMainLayout or {}
        local lines = {
            "FACTIONDBG screen=" .. tostring(getCore():getScreenWidth()) .. "x" .. tostring(getCore():getScreenHeight()),
            "FACTIONDBG scale=" .. tostring(NPCFW_UIScale.get()) .. " fontReal=" .. tostring(getCore():getOptionFontSizeReal()),
            "FACTIONDBG win=" .. tostring(self.width) .. "x" .. tostring(self.height) .. " contentY=" .. tostring(self.contentY) .. " contentW=" .. tostring(self.contentW),
            "FACTIONDBG FONT_HGT_SMALL=" .. tostring(FONT_HGT_SMALL) .. " MEDIUM=" .. tostring(FONT_HGT_MEDIUM) .. " BUTTON_HGT=" .. tostring(BUTTON_HGT) .. " PAD=" .. tostring(PAD),
            "FACTIONDBG layout titleY=" .. tostring(L.titleY) .. " nameY=" .. tostring(L.nameY) .. " factY=" .. tostring(L.factY) .. " actionY=" .. tostring(L.actionY) .. " corpseY=" .. tostring(L.corpseSectionY) .. " corpseActionY=" .. tostring(L.corpseActionY),
            "FACTIONDBG panelH=" .. tostring(self.safehousePanelH) .. " memberPanelH=" .. tostring(self.memberPanelH),
        }
        for _, ln in ipairs(lines) do print(ln) end
    end
    self:pollRefresh()
    self:updateSafehouseSelectionState(false)
    self:updateSelectedMemberControls()
    if self.activeTab == "STORAGE" then
        self:refreshSelectedStoragePreview(false)
    end
    if self.activeTab == "FARMING" then self:updateFarmingAreaControls() end

    local contentX = self.contentX or PAD
    local y = self.contentY or (self:titleBarHeight() + PAD + BUTTON_HGT + PAD)

    if self.activeTab == "SAFEHOUSE" then
        self:drawSafehouseTab(contentX, y)
    elseif self.activeTab == "STORAGE" then
        self:drawStorageTab(contentX, y)
    elseif self.activeTab == "FARMING" then
        self:drawFarmingAreasTab(contentX, y)
    else
        self:drawMembersTab(contentX, y)
    end
end

function NPCFW_FactionManagementUI:drawFarmingAreasTab(x, y)
    local drawing = NPCFW_SafehouseSelection
        and NPCFW_SafehouseSelection.IsActive
        and NPCFW_SafehouseSelection.IsActive() == true
        and NPCFW_SafehouseSelection.GetActiveMode
        and NPCFW_SafehouseSelection.GetActiveMode() == "farming"
    if drawing then
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_NewFarmingArea"), x, y, 1, 1, 1, 1, UIFont.Medium)
        self:drawText(fitFactionText(
                NPCFW_SafehouseSelection.GetPendingStatusLabel()
                    or getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToDefineTheFarmingBoundary"),
                UIFont.Small, self.contentW),
            x, y + factionPx(23), 0.78, 0.88, 0.72, 1, UIFont.Small)
        if self.farmingClaimCompact == true then
            local mode = NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode
                and NPCFW_SafehouseSelection.GetPendingFarmingLayoutMode()
                or "CLASSIC_ROWS"
            local description = mode == "DISEASE_SPACING"
                and getText("IGUI_NPCFW_FactionManagementUI_OneEmptyTileSurroundsEveryPlotIncludingDiagonals")
                or mode == "TEND_EXISTING"
                and getText("IGUI_NPCFW_FactionManagementUI_UsesExistingFurrowsAndPlantsOnlyCreatesNoNewPlots")
                or getText("IGUI_NPCFW_FactionManagementUI_OneTilePlantingRowsSeparatedByOneTileWalkingRows")
            self:drawText(fitFactionText(description, UIFont.Small, self.contentW),
                x, y + factionPx(78),
                0.64, 0.72, 0.66, 1, UIFont.Small)
        else
            self:drawText(fitFactionText(
                getText("IGUI_NPCFW_FactionManagementUI_BrightGreenManagedPlotsDarkGreenReservedGapsRedBlocked"),
                UIFont.Small, self.contentW),
                x, y + factionPx(41), 0.56, 0.66, 0.57, 1, UIFont.Small)
        end
        return
    end
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_FarmingAreas"), x, y, 1, 1, 1, 1, UIFont.Medium)
end

function NPCFW_FactionManagementUI:drawSafehouseTab(x, y)
    local width = self.contentW or (self.width - PAD * 2)
    local height = self.safehousePanelH or (self.height - y - PAD)
    local navW = self.safehouseNavW
        or math.min(factionPx(232), math.floor(width * 0.28))
    local detailX = x + (self.safehouseDetailX or navW)
    local detailW = self.safehouseDetailW or (width - navW)
    local summary = self.summary or {}
    local claimed = self.hasSafehouse == true
    local areaView = self.safehouseAreaView or "MAIN"
    local mainView = areaView == "MAIN"

    self:drawRect(x, y, navW, height, 0.98, 0.036, 0.043, 0.038)
    self:drawRectBorder(x, y, navW, height, 0.80, 0.20, 0.24, 0.21)
    self:drawRect(detailX, y, detailW, height, 0.97, 0.026, 0.031, 0.029)
    self:drawRectBorder(detailX, y, detailW, height, 0.80, 0.20, 0.24, 0.21)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Areas"), x + factionPx(10), y + factionPx(12),
        0.47, 0.57, 0.49, 1, UIFont.Small)

    local selectedNavY = mainView and (y + factionPx(36))
        or (y + factionPx(89))
    if not self.selectionActive then
        self:drawRect(x + factionPx(5), selectedNavY,
            factionPx(3), factionPx(46), 0.96, 0.38, 0.72, 0.36)
    else
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_EditingInWorld"),
            x + factionPx(12), y + factionPx(42),
            0.92, 0.76, 0.37, 1, UIFont.Small)
    end

    local innerX = detailX + factionPx(18)
    local innerW = detailW - factionPx(36)
    local stateAnchorY = (self.safehouseMainLayout and self.safehouseMainLayout.titleY) or factionPx(12)
    local function drawState(text, good)
        local stateW = getTextManager():MeasureStringX(UIFont.Small, text)
            + factionPx(18)
        local stateX = detailX + detailW - stateW - factionPx(16)
        local r, g, b = good and 0.38 or 0.74,
            good and 0.80 or 0.60, good and 0.42 or 0.36
        self:drawRect(stateX, y + stateAnchorY, stateW, factionPx(22),
            0.62, r * 0.16, g * 0.16, b * 0.16)
        self:drawRectBorder(stateX, y + stateAnchorY, stateW,
            factionPx(22), 0.82, r, g, b)
        self:drawText(text, stateX + factionPx(9), y + stateAnchorY + factionPx(3),
            r, g, b, 1, UIFont.Small)
    end
    local function drawFact(rowY, label, value)
        self:drawRect(innerX, rowY + factionPx(22), innerW, factionPx(1),
            0.34, 0.20, 0.24, 0.21)
        self:drawText(label, innerX, rowY,
            0.49, 0.58, 0.52, 1, UIFont.Small)
        local labelW = getTextManager():MeasureStringX(UIFont.Small, label)
        local factValueX = innerX + math.max(factionPx(150), labelW + factionPx(12))
        self:drawText(fitFactionText(value, UIFont.Small,
                innerX + innerW - factValueX),
            factValueX, rowY,
            0.88, 0.91, 0.88, 1, UIFont.Small)
    end

    if self.selectionActive then
        local editingLumber = self.selectionMode == "lumber"
        local editingDropSite = self.selectionMode == "lumber_drop"
        local editingCorpse = self.selectionMode == "corpse"
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_WorldSelection"), innerX, y + factionPx(14),
            0.48, 0.62, 0.49, 1, UIFont.Small)
        self:drawText(editingCorpse
                and getText("IGUI_NPCFW_FactionManagementUI_SetCorpseZone")
                or editingDropSite
                and getText("IGUI_NPCFW_FactionManagementUI_SetLumberDropsite")
                or editingLumber and getText("IGUI_NPCFW_FactionManagementUI_EditLumberArea") or getText("IGUI_NPCFW_FactionManagementUI_EditMainBoundary"),
            innerX, y + factionPx(38), 0.97, 0.98, 0.97, 1, UIFont.Medium)
        self:drawText(fitFactionText(editingCorpse
                and getText("IGUI_NPCFW_FactionManagementUI_ClickOneUsableFloorTileOutsideTheSafehouse")
                or editingDropSite
                and getText("IGUI_NPCFW_FactionManagementUI_DragAcrossLoadedFloorTilesToDefineTheLumberDropsite")
                or editingLumber
                    and getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToReplaceTheLumberBoundary")
                    or getText("IGUI_NPCFW_FactionManagementUI_DragAcrossWorldTilesToPaintTheSafehouseBoundary"),
                UIFont.Small, innerW),
            innerX, y + factionPx(72), 0.68, 0.75, 0.70, 1, UIFont.Small)
        self:drawRect(innerX, y + factionPx(105), innerW, factionPx(46),
            0.66, 0.09, 0.085, 0.045)
        self:drawRectBorder(innerX, y + factionPx(105), innerW, factionPx(46),
            0.76, 0.62, 0.49, 0.20)
        self:drawText(fitFactionText(
                self.selectionStatusLabel or getText("IGUI_NPCFW_FactionManagementUI_WaitingForAWorldSelection"),
                UIFont.Small, innerW - factionPx(24)),
            innerX + factionPx(12), y + factionPx(119),
            0.96, 0.83, 0.42, 1, UIFont.Small)
        return
    end

    if mainView then
        local layout = self.safehouseMainLayout or {
            titleY = factionPx(12), nameY = factionPx(30), factY = factionPx(72),
            corpseSectionY = factionPx(320),
        }
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_MainBoundary"), innerX, y + layout.titleY,
            0.48, 0.62, 0.49, 1, UIFont.Small)
        if not claimed then
            self:drawText(getText("IGUI_NPCFW_FactionManagementUI_ClaimASafehouseBoundary"), innerX, y + layout.nameY,
                0.95, 0.96, 0.94, 1, UIFont.Medium)
        end
        drawState(claimed and getText("IGUI_NPCFW_Common_Claimed")
            or getText("IGUI_NPCFW_Common_NotClaimed"), claimed)

        local minX = tonumber(summary.minX or 0) or 0
        local minY = tonumber(summary.minY or 0) or 0
        local maxX = tonumber(summary.maxX or minX) or minX
        local maxY = tonumber(summary.maxY or minY) or minY
        local tiles = math.max(0, math.floor(tonumber(summary.squareCount or 0) or 0))
        local floorLevels = math.max(0,
            math.floor(tonumber(summary.floorLevelCount or 0) or 0))
        local bounds = claimed
            and (tostring(math.floor(minX)) .. ", " .. tostring(math.floor(minY))
                .. getText("IGUI_NPCFW_FactionManagementUI_To") .. tostring(math.floor(maxX)) .. ", "
                .. tostring(math.floor(maxY)))
            or getText("IGUI_NPCFW_FactionManagementUI_UseClaimAreaToDefineIt")
        local factStep = FONT_HGT_SMALL + factionPx(14)
        drawFact(y + layout.factY, getText("IGUI_NPCFW_FactionManagementUI_Boundary"), bounds)
        drawFact(y + layout.factY + factStep, getText("IGUI_NPCFW_FactionManagementUI_ExistingFloorTiles"),
            claimed and tostring(tiles) or "-")
        drawFact(y + layout.factY + factStep * 2, getText("IGUI_NPCFW_FactionManagementUI_LevelsWithFloors"),
            claimed and tostring(floorLevels) or "-")

        local corpseSectionY = self.safehouseCorpseSectionY or layout.corpseSectionY or factionPx(320)
        local zone = summary.corpseZone
        local hasZone = summary.hasCorpseZone == true and zone ~= nil
        local location = hasZone
            and (tostring(toInt(zone.x)) .. ", " .. tostring(toInt(zone.y))
                .. ", " .. tostring(toInt(zone.z)))
            or getText("IGUI_NPCFW_FactionManagementUI_NotSet")
        local corpseLabel = getText("IGUI_NPCFW_FactionManagementUI_CorpseZone")
        local corpseState = hasZone and getText("IGUI_NPCFW_Common_Set")
            or getText("IGUI_NPCFW_Common_NotSet")
        self:drawText(corpseLabel, innerX, y + corpseSectionY,
            0.48, 0.62, 0.49, 1, UIFont.Small)
        local corpseStateX = innerX + math.max(factionPx(112),
            getTextManager():MeasureStringX(UIFont.Small, corpseLabel) + factionPx(12))
        self:drawText(corpseState, corpseStateX, y + corpseSectionY,
            hasZone and 0.38 or 0.74, hasZone and 0.80 or 0.60,
            hasZone and 0.42 or 0.36, 1, UIFont.Small)
        local corpseDetailX = corpseStateX + math.max(factionPx(78),
            getTextManager():MeasureStringX(UIFont.Small, corpseState) + factionPx(12))
        self:drawText(fitFactionText(getText("IGUI_NPCFW_FactionManagementUI_1TileHauler") .. location,
                UIFont.Small, innerX + innerW - corpseDetailX),
            corpseDetailX, y + corpseSectionY,
            0.67, 0.72, 0.68, 1, UIFont.Small)
        return
    end

    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_WorkArea"), innerX, y + factionPx(14),
        0.48, 0.62, 0.49, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_LumberArea"), innerX, y + factionPx(38),
        0.96, 0.97, 0.95, 1, UIFont.Medium)
    local lumber = summary.lumberArea
    local hasLumber = summary.hasLumberArea == true and lumber ~= nil
        drawState(not hasLumber and getText("IGUI_NPCFW_Common_NotSet")
                or summary.lumberAreaEnabled == true and getText("IGUI_NPCFW_Common_Enabled")
                or getText("IGUI_NPCFW_Common_Disabled"),
        hasLumber and summary.lumberAreaEnabled == true)

    local boundary = getText("IGUI_NPCFW_FactionManagementUI_NotDefined")
    if hasLumber then
        boundary = tostring(toInt(lumber.x1)) .. ", " .. tostring(toInt(lumber.y1))
            .. getText("IGUI_NPCFW_FactionManagementUI_To") .. tostring(toInt(lumber.x2)) .. ", " .. tostring(toInt(lumber.y2))
    end
    local treeText = claimed and getText("IGUI_NPCFW_FactionManagementUI_DrawAnAreaToScanTrees") or getText("IGUI_NPCFW_FactionManagementUI_ClaimASafehouseFirst")
    if hasLumber then
        local loadedTiles = math.max(0, toInt(summary.lumberLoadedTileCount))
        if loadedTiles <= 0 and summary.lumberScanComplete ~= true then
            treeText = getText("IGUI_NPCFW_FactionManagementUI_AreaIsNotCurrentlyLoaded")
        else
            local treeCount = math.max(0, toInt(summary.lumberTreeCount))
            treeText = tostring(treeCount)
                .. (treeCount == 1 and getText("IGUI_NPCFW_FactionManagementUI_Tree") or getText("IGUI_NPCFW_FactionManagementUI_Trees_2"))
            if summary.lumberScanComplete ~= true then
                treeText = treeText .. getText("IGUI_NPCFW_FactionManagementUI_LoadedTilesOnly")
            end
        end
    end
    local dropText = getText("IGUI_NPCFW_FactionManagementUI_NotSetWoodStorageIsTheFallback")
    if hasLumber and summary.hasLumberDropSite == true then
        local dropX1 = toInt(summary.lumberDropSiteX1 or summary.lumberDropSiteX)
        local dropY1 = toInt(summary.lumberDropSiteY1 or summary.lumberDropSiteY)
        local dropX2 = toInt(summary.lumberDropSiteX2 or summary.lumberDropSiteX)
        local dropY2 = toInt(summary.lumberDropSiteY2 or summary.lumberDropSiteY)
        local dropTiles = math.max(1, toInt(summary.lumberDropSiteTileCount or 1))
        dropText = tostring(dropX1) .. ", " .. tostring(dropY1)
            .. getText("IGUI_NPCFW_FactionManagementUI_To") .. tostring(dropX2) .. ", " .. tostring(dropY2)
            .. ", " .. tostring(toInt(summary.lumberDropSiteZ))
            .. "  (" .. tostring(dropTiles) .. getText("IGUI_NPCFW_FactionManagementUI_Tiles_2")
    end
    local stockText = getText("IGUI_NPCFW_FactionManagementUI_Logs_2") .. stockTargetText(
            summary.lumberStockLogs, summary.lumberTargetLogs)
        .. getText("IGUI_NPCFW_FactionManagementUI_Planks_3") .. stockTargetText(
            summary.lumberStockPlanks, summary.lumberTargetPlanks)
    if summary.lumberStockScanComplete ~= true then
        stockText = stockText .. getText("IGUI_NPCFW_FactionManagementUI_LoadedAreas")
    end
    drawFact(y + factionPx(77), getText("IGUI_NPCFW_FactionManagementUI_Boundary"), boundary)
    drawFact(y + factionPx(106), getText("IGUI_NPCFW_FactionManagementUI_Trees"), treeText)
    drawFact(y + factionPx(135), getText("IGUI_NPCFW_FactionManagementUI_Dropsite"), dropText)
    drawFact(y + factionPx(164), getText("IGUI_NPCFW_FactionManagementUI_Stock"), stockText)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Output"), innerX, y + factionPx(299),
        0.48, 0.62, 0.49, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_StockTargets"), innerX, y + factionPx(358),
        0.48, 0.62, 0.49, 1, UIFont.Small)
    local targetGap = factionPx(7)
    local targetW = math.floor((innerW - targetGap) / 2)
    local logActive = self.pendingLumberSawLogs ~= true
    local plankActive = self.pendingLumberSawLogs == true
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_LogsCurrently") .. tostring(self.lumberStockLogs or 0),
        innerX, y + factionPx(368),
        logActive and 0.82 or 0.48, logActive and 0.86 or 0.50,
        logActive and 0.82 or 0.48, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_PlanksCurrently") .. tostring(self.lumberStockPlanks or 0),
        innerX + targetW + targetGap, y + factionPx(368),
        plankActive and 0.82 or 0.48, plankActive and 0.86 or 0.50,
        plankActive and 0.82 or 0.48, 1, UIFont.Small)
    self:drawText(fitFactionText(
            getText("IGUI_NPCFW_FactionManagementUI_0MeansUnlimitedWorkResumesAfterActiveStockFallsBelowHalfTheTarget"),
            UIFont.Small, innerW),
        innerX, y + factionPx(454),
        0.56, 0.62, 0.57, 1, UIFont.Small)
end

function NPCFW_FactionManagementUI:drawStorageTab(x, y)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_StorageAssignment_2"), x, y, 1, 1, 1, 1, UIFont.Medium)
    y = y + FONT_HGT_MEDIUM + PAD
    if not self.hasSafehouse then
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_ClaimASafehouseBeforeAssigningStorage"),
            x, y, 0.95, 0.74, 0.45, 1, UIFont.Small)
    elseif self.storageCount <= 0 and self.waterSourceCount <= 0 then
        self:drawText(fitFactionText(
                getText("IGUI_NPCFW_FactionManagementUI_RightClickALootPanelContainerForStorageOrAWorldWaterSourceForWater"),
                UIFont.Small, self.contentW),
            x, y, 0.74, 0.90, 1.0, 1, UIFont.Small)
    else
        self:drawText(fitFactionText(
                getText("IGUI_NPCFW_FactionManagementUI_RightClickLootPanelContainersOrSafehouseWaterObjectsToChangeAssignments"),
                UIFont.Small, self.contentW),
            x, y, 0.74, 0.90, 1.0, 1, UIFont.Small)
    end
end

function NPCFW_FactionManagementUI:close()
    if self.creatorFactionId then
        for _, class in ipairs({ NPCFW_SafehouseClaimUI, NPCFW_FarmingClaimUI,
                NPCFW_LumberClaimUI, NPCFW_GuardClaimUI }) do
            if class.instance and class.instance.ownerUI == self then class.instance:close() end
        end
    end
    if self.farmingClaimCompact == true then
        if NPCFW_SafehouseSelection
                and NPCFW_SafehouseSelection.IsActive
                and NPCFW_SafehouseSelection.IsActive()
                and NPCFW_SafehouseSelection.GetActiveMode
                and NPCFW_SafehouseSelection.GetActiveMode() == "farming" then
            NPCFW_SafehouseSelection.Cancel(self.player)
        end
        self:setFarmingClaimCompact(false)
    end
    if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.SetPreviewActive then
        NPCFW_SafehouseSelection.SetPreviewActive(self.player, false)
    end
    if NPCFW_SafehouseStorageOverlay then
        if NPCFW_SafehouseStorageOverlay.SetSafehouseFilter then
            NPCFW_SafehouseStorageOverlay.SetSafehouseFilter(nil)
        end
        NPCFW_SafehouseStorageOverlay.SetActive(false)
    end
    if NPCFW_GuardSelection then
        NPCFW_GuardSelection.Cancel(self.player, true)
        NPCFW_GuardSelection.SetPreviewActive(self.player, false)
    end
    self.safehouseObjectFilter = nil
    self:setVisible(false)
    if self.creatorFactionId then
        if NPCFW_SafehouseSelection then NPCFW_SafehouseSelection.Cancel(self.player) end
        self.creatorFactionId = nil
        NPCFW_FactionTarget.finish()
        self:removeFromUIManager()
        NPCFW_FactionManagementUI.instance = nil
    end
end

function NPCFW_FactionManagementUI:drawMembersTab(x, y)
    local membersTitle = getText("IGUI_NPCFW_FactionManagementUI_MembersJobs")
    self:drawText(membersTitle, x, y, 1, 1, 1, 1, UIFont.Medium)
    local safehouseCount = 0
    local partyCount = 0
    for _, entry in ipairs(self.rosterEntries or {}) do
        if entry.isBaseResident then safehouseCount = safehouseCount + 1 end
        if entry.isPartyMember then partyCount = partyCount + 1 end
    end
    local membersTitleW = getTextManager():MeasureStringX(UIFont.Medium, membersTitle)
    local membersSubX = x + math.max(factionPx(158), membersTitleW + factionPx(14))
    self:drawText(fitFactionText(
        getText("IGUI_NPCFW_FactionManagementUI_FactionMembers") .. tostring(#(self.rosterEntries or {}))
            .. getText("IGUI_NPCFW_FactionManagementUI_AtSafehouse") .. tostring(safehouseCount)
            .. getText("IGUI_NPCFW_FactionManagementUI_Party") .. tostring(partyCount),
        UIFont.Small, x + self.contentW - membersSubX),
        membersSubX, y + factionPx(3),
        0.72, 0.72, 0.72, 1, UIFont.Small)

    if not self.memberPanelY or not self.memberLeftW or not self.memberRightLocalX then return end
    local panelY = self.memberPanelY
    local leftW = self.memberLeftW
    local rightX = x + self.memberRightLocalX
    local rightW = self.memberRightW
    self:drawRectBorder(x, panelY, leftW, self.memberPanelH, 0.55, 0.55, 0.55, 0.55)
    self:drawRectBorder(rightX, panelY, rightW, self.memberPanelH, 0.55, 0.55, 0.55, 0.55)

    local assignmentLocalX, jobLocalX, activityLocalX = memberColumns(leftW)
    local assignmentX = x + assignmentLocalX
    local jobX = x + jobLocalX
    local activityX = x + activityLocalX
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Name"), x + factionPx(8), panelY + factionPx(6),
        0.72, 0.72, 0.72, 1, UIFont.Small)
    self:drawText(fitFactionText(getText("IGUI_NPCFW_FactionManagementUI_Assignment"), UIFont.Small,
            jobX - assignmentX - factionPx(8)),
        assignmentX, panelY + factionPx(6),
        0.72, 0.72, 0.72, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Job"), jobX, panelY + factionPx(6),
        0.72, 0.72, 0.72, 1, UIFont.Small)
    self:drawText(fitFactionText(getText("IGUI_NPCFW_FactionManagementUI_AssignJob"), UIFont.Small,
            x + leftW - activityX - factionPx(8)),
        activityX, panelY + factionPx(6),
        0.72, 0.72, 0.72, 1, UIFont.Small)

    local selected = self:getSelectedMember()
    if not selected then
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_SelectAMemberToEditTheirAssignment"),
            rightX + PAD, panelY + PAD, 0.74, 0.90, 1.0, 1, UIFont.Small)
        return
    end

    local labelX = rightX + PAD
    local labelColW = math.max(
        getTextManager():MeasureStringX(UIFont.Small, getText("IGUI_NPCFW_FactionManagementUI_Name")),
        getTextManager():MeasureStringX(UIFont.Small, getText("IGUI_NPCFW_FactionManagementUI_Assignment")),
        getTextManager():MeasureStringX(UIFont.Small, getText("IGUI_NPCFW_FactionManagementUI_Activity")))
    local valueX = labelX + math.max(factionPx(92), labelColW + factionPx(12))
    local detailRight = rightX + rightW - PAD
    local function fitDetail(text, startX, font)
        return fitFactionText(text, font or UIFont.Small, detailRight - startX)
    end
    local lineY = panelY + PAD
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_SelectedMember"), labelX, lineY, 1, 1, 1, 1, UIFont.Medium)
    lineY = lineY + FONT_HGT_MEDIUM + factionPx(8)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Name"), labelX, lineY, 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(fitDetail(selected.displayName or getText("IGUI_NPCFW_Common_NPC"), valueX),
        valueX, lineY, 0.95, 0.95, 0.95, 1, UIFont.Small)
    lineY = lineY + FONT_HGT_SMALL + factionPx(5)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Assignment"), labelX, lineY, 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(fitDetail(assignmentLabel(selected.assignment), valueX),
        valueX, lineY, 0.82, 0.82, 0.82, 1, UIFont.Small)
    lineY = lineY + FONT_HGT_SMALL + factionPx(5)
    self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Activity"), labelX, lineY, 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(fitDetail(
            selected.isLive and humanizeTask(selected.currentSafehouseTask) or getText("IGUI_NPCFW_FactionManagementUI_NotLoaded"),
            valueX),
        valueX, lineY, 0.82, 0.82, 0.82, 1, UIFont.Small)

    local effectiveJob = selected.safehouseJob or "NONE"
    if effectiveJob == "COOK" then
        local cookY = panelY + memberJobY(0)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_CookControls"), labelX, cookY, 1, 1, 1, 1, UIFont.Medium)
        cookY = cookY + FONT_HGT_SMALL + factionPx(12)
        self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Current")
                .. (selected.isLive and humanizeTask(selected.currentSafehouseTask)
                    or getText("IGUI_NPCFW_FactionManagementUI_NotLoaded")), labelX),
            labelX, cookY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        cookY = cookY + FONT_HGT_SMALL + factionPx(5)
        local status = self.cookQueueStatus
        local queued = status and tonumber(status.queuedUnits or 0) or 0
        local queueText = tostring(queued) .. getText("IGUI_NPCFW_FactionManagementUI_Waiting")
        if status and status.active == true then
            queueText = queueText .. getText("IGUI_NPCFW_FactionManagementUI_Active") .. humanizeTask(status.activeState)
        end
        self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Queue") .. queueText, labelX),
            labelX, cookY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        local first = status and status.queue and status.queue[1] or nil
        local blocked = first and tostring(first.blockedReason or "") or ""
        if blocked ~= "" then
            cookY = cookY + FONT_HGT_SMALL + factionPx(5)
            self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Blocked") .. blocked, labelX),
                labelX, cookY, 0.95, 0.66, 0.42, 1, UIFont.Small)
        end
    elseif effectiveJob == "LUMBERJACK" then
        local rows = lumberJobRows()
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Lumberjack"), labelX, panelY + memberJobY(0),
            1, 1, 1, 1, UIFont.Medium)
        local lumberY = panelY + rows.body
        self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Current")
                .. (selected.isLive and humanizeTask(selected.currentSafehouseTask)
                    or getText("IGUI_NPCFW_FactionManagementUI_NotLoaded")), labelX),
            labelX, lumberY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        lumberY = lumberY + rows.line
        local treeCount = math.max(0,
            math.floor(tonumber((self.summary or {}).lumberTreeCount or 0) or 0))
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_TreesInArea") .. tostring(treeCount),
            labelX, lumberY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        lumberY = lumberY + rows.line
        self:drawText(fitDetail(self.lumberSawLogs == true
                and getText("IGUI_NPCFW_FactionManagementUI_ToolsAxeAndSawFromInventoryOrAssignedToolStorage")
                or getText("IGUI_NPCFW_FactionManagementUI_ToolAxeFromInventoryOrAssignedToolStorage"), labelX),
            labelX, lumberY, 0.68, 0.72, 0.76, 1, UIFont.Small)
        lumberY = lumberY + rows.line
        self:drawText(fitDetail(self.hasLumberDropSite == true
                and getText("IGUI_NPCFW_FactionManagementUI_OutputDropsiteFirstAssignedWoodStorageIsTheFallback")
                or getText("IGUI_NPCFW_FactionManagementUI_OutputAssignedWoodStorageThenNearbyUsableFloor"), labelX),
            labelX, lumberY, 0.68, 0.72, 0.76, 1, UIFont.Small)

        local targetInnerW = rightW - PAD * 2
        local targetGap = factionPx(6)
        local targetColumnW = math.floor((targetInnerW - targetGap * 2) / 3)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_StockTargets0IsUnlimitedSharedByAllLumberjacks"),
            labelX, panelY + rows.targets,
            0.76, 0.80, 0.83, 1, UIFont.Small)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Logs"), labelX, panelY + rows.targetLabels,
            0.58, 0.63, 0.67, 1, UIFont.Small)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Planks"), labelX + targetColumnW + targetGap,
            panelY + rows.targetLabels,
            0.58, 0.63, 0.67, 1, UIFont.Small)
        self:drawText(fitDetail(
                getText("IGUI_NPCFW_FactionManagementUI_StockNowLogs") .. tostring(self.lumberStockLogs or 0)
                    .. getText("IGUI_NPCFW_FactionManagementUI_Planks_2") .. tostring(self.lumberStockPlanks or 0), labelX),
            labelX, panelY + rows.stock,
            0.78, 0.82, 0.84, 1, UIFont.Small)
        self:drawText(fitDetail(
                getText("IGUI_NPCFW_FactionManagementUI_WorkResumesOnlyAfterTheSelectedStockFallsBelowHalfItsTarget"),
                labelX),
            labelX, panelY + rows.resume,
            0.60, 0.66, 0.71, 1, UIFont.Small)
    elseif effectiveJob == "FARMER" then
        local farmingY = panelY + memberJobY(0)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Farmer"), labelX, farmingY, 1, 1, 1, 1, UIFont.Medium)
        farmingY = farmingY + FONT_HGT_SMALL + factionPx(12)
        self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Current")
                    .. (selected.isLive
                        and humanizeTask(selected.currentSafehouseTask)
                        or getText("IGUI_NPCFW_FactionManagementUI_NotLoaded")), labelX),
            labelX, farmingY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        local areaCount = math.max(0,
            toInt((self.summary or {}).farmingAreaCount or 0))
        self:drawText(tostring(areaCount)
                .. (areaCount == 1 and getText("IGUI_NPCFW_FactionManagementUI_FarmingAreaAssigned") or getText("IGUI_NPCFW_FactionManagementUI_FarmingAreasAssigned")),
            labelX, panelY + memberJobY(86),
            0.78, 0.84, 0.78, 1, UIFont.Small)
        self:drawText(fitDetail(
                getText("IGUI_NPCFW_FactionManagementUI_ManageFieldsFromSafehouseFarmingAreas"), labelX),
            labelX, panelY + memberJobY(106),
            0.72, 0.80, 0.72, 1, UIFont.Small)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_AutomaticFieldWork"),
            labelX, panelY + memberJobY(138),
            0.82, 0.86, 0.80, 1, UIFont.Small)
        self:drawText(fitDetail(
            getText("IGUI_NPCFW_FactionManagementUI_UsesLooseSeedsFromAssignedSeedsStorageAndDiggingToolsFromFarmingStorage"),
            labelX),
            labelX, panelY + memberJobY(158),
            0.66, 0.72, 0.68, 1, UIFont.Small)
    elseif effectiveJob == "HAULER" then
        local hint = selected.haulerLootGround == true
            and getText("IGUI_NPCFW_FactionManagementUI_HaulerWillPickUpLooseItems")
            or getText("IGUI_NPCFW_FactionManagementUI_HaulerWillLeaveLooseItemsAlone")
        self:drawText(fitDetail(hint, labelX), labelX, panelY + memberJobY(0),
            0.78, 0.82, 0.84, 1, UIFont.Small)
    elseif effectiveJob == "GUARD" then
        local rows = guardJobRows()
        local config = self.guardConfigNpcId == selected.npcId and self.guardConfig or nil
        local focus = tostring(config and config.focus or "GUARD_POST")
        local editing = NPCFW_GuardSelection
            and NPCFW_GuardSelection.IsActive
            and NPCFW_GuardSelection.IsActive(selected.npcId)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_GuardAssignment"), labelX, panelY + memberJobY(0),
            1, 1, 1, 1, UIFont.Medium)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Focus"), labelX, panelY + rows.focus,
            0.62, 0.62, 0.62, 1, UIFont.Small)

        local guardY = panelY + rows.status
        if editing then
            self:drawText(focus == "PATROL" and getText("IGUI_NPCFW_FactionManagementUI_EditingPatrolRoute") or getText("IGUI_NPCFW_FactionManagementUI_EditingGuardPost"),
                labelX, guardY, 0.92, 0.82, 0.62, 1, UIFont.Small)
            guardY = panelY + rows.route
            self:drawText(fitDetail(
                    self.guardSelectionStatusLabel or getText("IGUI_NPCFW_FactionManagementUI_PaintTilesInTheWorld"), labelX),
                labelX, guardY, 0.72, 0.80, 0.86, 1, UIFont.Small)
        elseif not config then
            self:drawText(getText("IGUI_NPCFW_FactionManagementUI_GuardConfigurationIsUnavailable"),
                labelX, guardY, 0.95, 0.58, 0.44, 1, UIFont.Small)
        else
            local postText = getText("IGUI_NPCFW_FactionManagementUI_NotSet")
            local post = config.guardPost
            if post then
                postText = tostring(toInt(post.width)) .. "x" .. tostring(toInt(post.height))
                    .. getText("IGUI_NPCFW_FactionManagementUI_At") .. tostring(toInt(post.x1)) .. ","
                    .. tostring(toInt(post.y1)) .. "," .. tostring(toInt(post.z))
            end
            self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Post"), labelX, guardY, 0.58, 0.62, 0.66, 1, UIFont.Small)
            self:drawText(fitDetail(postText, valueX),
                valueX, guardY, 0.82, 0.82, 0.82, 1, UIFont.Small)

            guardY = panelY + rows.route
            local routeCount = math.max(0, toInt(config.routeCount or 0))
            local routeText = routeCount > 0
                and (tostring(routeCount) .. getText("IGUI_NPCFW_FactionManagementUI_Tiles_3")
                    .. (config.routeClosed == true and "loop" or "open"))
                or getText("IGUI_NPCFW_FactionManagementUI_NotSet")
            self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Route"), labelX, guardY, 0.58, 0.62, 0.66, 1, UIFont.Small)
            self:drawText(fitDetail(routeText, valueX),
                valueX, guardY, 0.82, 0.82, 0.82, 1, UIFont.Small)
        end

        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Firearm"), labelX, panelY + rows.firearmLabel,
            0.62, 0.62, 0.62, 1, UIFont.Small)
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_Magazines"), labelX, panelY + rows.magazinesLabel,
            0.62, 0.62, 0.62, 1, UIFont.Small)
        local armory = self.guardArmoryNpcId == selected.npcId
            and self.guardArmory
            or nil
        local firearm = self:getSelectedGuardFirearmOption()
        if firearm then
            local stored = math.max(0, toInt(firearm.storageGunCount or 0))
            local storedText = tostring(stored) .. (stored == 1 and getText("IGUI_NPCFW_FactionManagementUI_Gun") or getText("IGUI_NPCFW_FactionManagementUI_Guns"))
            if firearm.includesIssuedWeapon == true then storedText = storedText .. getText("IGUI_NPCFW_FactionManagementUI_Issued_2") end
            if firearm.externalMagazine == true then
                local requested = math.max(1,
                    toInt(self.pendingGuardMagazineCount
                        or (config or {}).requestedMagazineCount
                        or 1))
                self:drawText(fitDetail(storedText
                        .. getText("IGUI_NPCFW_FactionManagementUI_Loadout")
                        .. tostring(math.max(0, toInt(firearm.guardMagazineCount or 0)))
                        .. "/" .. tostring(requested)
                        .. getText("IGUI_NPCFW_FactionManagementUI_MagsArmory")
                        .. tostring(math.max(0, toInt(firearm.magazineCount or 0)))
                        .. getText("IGUI_NPCFW_FactionManagementUI_Mags"), labelX),
                    labelX, panelY + rows.detail,
                    0.78, 0.82, 0.84, 1, UIFont.Small)
            else
                self:drawText(fitDetail(
                        storedText .. getText("IGUI_NPCFW_FactionManagementUI_InternalMagazine"), labelX),
                    labelX, panelY + rows.detail,
                    0.78, 0.82, 0.84, 1, UIFont.Small)
            end
            self:drawText(fitDetail(getText("IGUI_NPCFW_FactionManagementUI_Ammo")
                    .. tostring(math.max(0, toInt(firearm.totalRounds or 0)))
                    .. getText("IGUI_NPCFW_FactionManagementUI_RoundsTotal")
                    .. tostring(math.max(0, toInt(firearm.looseRounds or 0)))
                    .. getText("IGUI_NPCFW_FactionManagementUI_Loose")
                    .. tostring(math.max(0, toInt(firearm.boxedRounds or 0)))
                    .. getText("IGUI_NPCFW_FactionManagementUI_Boxed"), labelX),
                labelX, panelY + rows.ammo,
                0.68, 0.76, 0.82, 1, UIFont.Small)
        else
            self:drawText(fitDetail(tostring(armory and armory.message
                    or getText("IGUI_NPCFW_FactionManagementUI_ArmoryInspectionIsUnavailable")), labelX),
                labelX, panelY + rows.detail,
                0.80, 0.66, 0.46, 1, UIFont.Small)
        end
    else
        self:drawText(getText("IGUI_NPCFW_FactionManagementUI_NoSettingsForThisJob"),
            labelX, panelY + memberJobY(0),
            0.62, 0.62, 0.62, 1, UIFont.Small)
    end
end

function NPCFW_FactionManagementUI:new(x, y, width, height, player)
    local o = ISCollapsableWindow.new(self, x, y, width, height)
    o.player = player
    o.title = getText("IGUI_NPCFW_FactionManagementUI_FactionManagement")
    o.titleFont = factionFontMedium()
    o.titleBarFont = o.titleFont
    o.title = NPCFW_FactionTarget.title(o.title)
    o.titleFontHgt = getTextManager():getFontHeight(o.titleFont)
    o.schemaVersion = UI_SCHEMA_VERSION
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.nextDataRefreshMs = 0
    o.nextSelectionRefreshMs = 0
    o.safehouseAreaView = "MAIN"
    o.storageExpandedKey = nil
    o.storagePreviewKey = nil
    o.storagePreview = nil
    o.storagePreviewRefreshedAt = 0
    o.storageRoleCategory = "FOOD"
    o.storageItemPage = 1
    o.farmingExpandedId = nil
    o.pendingLumberSawLogs = nil
    o.lumberSettingsDirty = false
    return o
end

function NPCFW_OpenFactionManagement(player)
    refreshFactionMetrics()
    player = player or getSpecificPlayer(0)
    if not player then return end
    if NPCFW_SafehouseClaimUI.instance
            and NPCFW_SafehouseClaimUI.instance:isVisible() then
        NPCFW_SafehouseClaimUI.instance:bringToTop()
        return
    end
    if NPCFW_FarmingClaimUI.instance
            and NPCFW_FarmingClaimUI.instance:isVisible() then
        NPCFW_FarmingClaimUI.instance:bringToTop()
        return
    end
    if NPCFW_LumberClaimUI.instance
            and NPCFW_LumberClaimUI.instance:isVisible() then
        NPCFW_LumberClaimUI.instance:bringToTop()
        return
    end
    if NPCFW_GuardClaimUI.instance
            and NPCFW_GuardClaimUI.instance:isVisible() then
        NPCFW_GuardClaimUI.instance:bringToTop()
        return
    end

    local ui = NPCFW_FactionManagementUI.instance
    if ui and ui.schemaVersion ~= UI_SCHEMA_VERSION then
        ui:setVisible(false)
        ui:removeFromUIManager()
        NPCFW_FactionManagementUI.instance = nil
        ui = nil
    end
    if not ui then
        local width = math.min(
            NPCFW_UIScale.factionPx(920), getCore():getScreenWidth() - 20)
        local minContentH = MEMBER_JOB_TOP + FONT_HGT_MEDIUM
            + (FONT_HGT_SMALL + NPCFW_UIScale.factionPx(5)) * 6
            + (BUTTON_HGT + NPCFW_UIScale.factionPx(7)) * 4
            + NPCFW_UIScale.factionPx(160)
        local height = math.min(
            math.max(NPCFW_UIScale.factionPx(590), minContentH),
            getCore():getScreenHeight() - 20)
        local x = math.floor((getCore():getScreenWidth() - width) / 2)
        local y = math.floor((getCore():getScreenHeight() - height) / 2)
        ui = NPCFW_FactionManagementUI:new(x, y, width, height, player)
        ui:initialise()
        ui:createChildren()
        ui:addToUIManager()
        NPCFW_FactionManagementUI.instance = ui
    elseif not UIManager.getUI():contains(ui:getJavaObject()) then
        ui:addToUIManager()
        print("[NPCFW] Restored detached faction management window.")
    end

    ui.player = player
    ui.creatorFactionId = NPCFW_FactionTarget.id
    ui.title = NPCFW_FactionTarget.title(getText("IGUI_NPCFW_FactionManagementUI_FactionManagement"))
    ui:refresh()
    ui:setVisible(true)
    if NPCFW_SafehouseStorageOverlay then
        NPCFW_SafehouseStorageOverlay.SetActive(ui.activeTab == "STORAGE"
            or (ui.activeTab == "SAFEHOUSE" and ui.safehouseObjectFilter ~= nil))
    end
    ui:bringToTop()
end

function NPCFW_OpenCreatorFaction(player, faction, owner)
    if not player or not faction or not owner then return end
    for _, class in ipairs({ NPCFW_SafehouseClaimUI, NPCFW_FarmingClaimUI,
            NPCFW_LumberClaimUI, NPCFW_GuardClaimUI }) do
        if class.instance then class.instance:close() end
    end
    local previous = NPCFW_FactionManagementUI.instance
    if previous then
        previous:close()
        previous:removeFromUIManager()
        NPCFW_FactionManagementUI.instance = nil
    end
    NPCFW_FactionTarget.closePopups()
    NPCFW_FactionTarget.id = faction.id
    NPCFW_FactionTarget.name = faction.name
    NPCFW_FactionTarget.owner = owner
    owner:setVisible(false)
    NPCFW_OpenFactionManagement(player)
end
