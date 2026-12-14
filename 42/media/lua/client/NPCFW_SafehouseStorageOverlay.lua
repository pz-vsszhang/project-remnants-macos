require "ISUI/ISPanel"
require "NPCFW_SafehouseStorage"

NPCFW_SafehouseStorageOverlay = ISPanel:derive("NPCFW_SafehouseStorageOverlay")

NPCFW_SafehouseStorageOverlay.active = false
NPCFW_SafehouseStorageOverlay.instance = NPCFW_SafehouseStorageOverlay.instance
NPCFW_SafehouseStorageOverlay.selectedKey = nil
NPCFW_SafehouseStorageOverlay.safehouseFilter = nil

local ICON_SIZE = 28
local ICON_PAD = 4
local MAX_DISTANCE_SQ = 90 * 90

local function numberOrNil(value)
    local number = tonumber(value)
    if number == nil then return nil end
    return number
end

local function getPlayerNum(player)
    if not player or not player.getPlayerNum then return 0 end
    local ok, playerNum = pcall(function()
        return player:getPlayerNum()
    end)
    if ok and playerNum ~= nil then return playerNum end
    return 0
end

local function getOpenStorageUI()
    if NPCFW_SafehouseStorageOverlay.active ~= true then return nil end
    local ui = NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance
    if ui and ui:isVisible() then
        if ui.activeTab == "STORAGE" then return ui end
        if ui.activeTab == "SAFEHOUSE" and NPCFW_SafehouseStorageOverlay.safehouseFilter then
            return ui
        end
    end
    return nil
end

local function isCookingStation(entry)
    return NPCFW_SafehouseStorage.RoleStringHas(entry and entry.role or nil, "COOKING")
end

local function isNearbyOnSameLevel(player, x, y, z)
    if not player or not x or not y or not z then return false end
    if math.floor(z) ~= math.floor(player:getZ()) then return false end

    local dx = (x + 0.5) - player:getX()
    local dy = (y + 0.5) - player:getY()
    return (dx * dx + dy * dy) <= MAX_DISTANCE_SQ
end

local function worldToScreen(playerNum, x, y, z)
    local dx = -getPlayerScreenLeft(playerNum)
    local dy = -getPlayerScreenTop(playerNum)
    return isoToScreenX(playerNum, x, y, z) + dx,
        isoToScreenY(playerNum, x, y, z) + dy
end

local function drawAssignedIcon(ui, player, playerNum, entry, icons, selected)
    local x = numberOrNil(entry and entry.x)
    local y = numberOrNil(entry and entry.y)
    local z = numberOrNil(entry and entry.z)
    if not isNearbyOnSameLevel(player, x, y, z) then return end

    if not icons or #icons == 0 then return end

    local zoom = getCore():getZoom(playerNum)
    if not zoom or zoom <= 0 then zoom = 1 end

    local sx, sy = worldToScreen(playerNum, x + 0.5, y + 0.5, z)
    local size = (selected and (ICON_SIZE + 10) or ICON_SIZE) / zoom
    local pad = ICON_PAD / zoom
    local left = sx - (size * 0.5)
    local top = sy - (64 / zoom) - size

    local count = math.min(#icons, 4)
    local totalW = size * count + pad * math.max(0, count - 1)
    left = sx - (totalW * 0.5)
    ui:drawRectStatic(left - pad, top - pad, totalW + pad * 2, size + pad * 2,
        selected and 0.80 or 0.62, selected and 0.18 or 0.02, selected and 0.14 or 0.02, 0.02)
    ui:drawRectBorderStatic(left - pad, top - pad, totalW + pad * 2, size + pad * 2,
        selected and 1 or 0.82, selected and 1 or 0.95, selected and 0.82 or 0.95,
        selected and 0.24 or 0.75)
    NPCFW_SafehouseStorage.DrawRoleIcons(ui, icons, left, top, totalW, size, 1, true)
end

local function drawStorageIcon(ui, player, playerNum, entry)
    local key = "STORAGE:" .. tostring(entry and entry.key or "")
    drawAssignedIcon(ui, player, playerNum, entry, NPCFW_SafehouseStorage.GetEntryIcons(entry),
        NPCFW_SafehouseStorageOverlay.selectedKey == key)
end

local function drawWaterSourceIcon(ui, player, playerNum, entry)
    local key = "WATER_SOURCE:" .. tostring(entry and entry.key or "")
    drawAssignedIcon(ui, player, playerNum, entry, NPCFW_SafehouseStorage.GetWaterSourceIcons(entry),
        NPCFW_SafehouseStorageOverlay.selectedKey == key)
end

function NPCFW_SafehouseStorageOverlay:instantiate()
    ISPanel.instantiate(self)
    pcall(function() self.javaObject:setConsumeMouseEvents(false) end)
    pcall(function() self.javaObject:setWantExtraMouseEvents(false) end)
    pcall(function() self.javaObject:setCapture(false) end)
end

function NPCFW_SafehouseStorageOverlay:new()
    local o = ISPanel.new(self, 0, 0, 1, 1)
    o.backgroundColor.a = 0
    o.borderColor.a = 0
    o.moveWithMouse = false
    o.wantMouseEvents = false
    o.wantExtraMouseEvents = false
    return o
end

function NPCFW_SafehouseStorageOverlay:initialise()
    ISPanel.initialise(self)
    pcall(function() self:noBackground() end)
end

function NPCFW_SafehouseStorageOverlay:prerender()
    self:setX(0)
    self:setY(0)
    self:setWidth(1)
    self:setHeight(1)
end

function NPCFW_SafehouseStorageOverlay:render()
    local factionUI = getOpenStorageUI()
    if not factionUI then return end

    local player = getSpecificPlayer(0)
    if not player then return end

    local summary = factionUI.summary
    if not summary then return end

    local playerNum = getPlayerNum(player)
    local filter = factionUI.activeTab == "SAFEHOUSE"
        and NPCFW_SafehouseStorageOverlay.safehouseFilter or nil
    local i = 1
    while summary.storages and summary.storages[i] do
        local entry = summary.storages[i]
        local station = isCookingStation(entry)
        if filter == nil
                or (filter == "CONTAINERS" and not station)
                or (filter == "STATIONS" and station) then
            drawStorageIcon(self, player, playerNum, entry)
        end
        i = i + 1
    end
    if filter == nil or filter == "WATER" then
        i = 1
        while summary.waterSources and summary.waterSources[i] do
            drawWaterSourceIcon(self, player, playerNum, summary.waterSources[i])
            i = i + 1
        end
    end
end

function NPCFW_SafehouseStorageOverlay:onMouseDown(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onMouseUp(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onMouseDownOutside(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onMouseUpOutside(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onMouseMove(dx, dy) return false end
function NPCFW_SafehouseStorageOverlay:onMouseMoveOutside(dx, dy) return false end
function NPCFW_SafehouseStorageOverlay:onRightMouseDown(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onRightMouseUp(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onRightMouseDownOutside(x, y) return false end
function NPCFW_SafehouseStorageOverlay:onRightMouseUpOutside(x, y) return false end

function NPCFW_SafehouseStorageOverlay.Ensure()
    if isServer and isServer() then return nil end
    if NPCFW_SafehouseStorageOverlay.instance then
        return NPCFW_SafehouseStorageOverlay.instance
    end

    local ok, panel = pcall(function()
        local ui = NPCFW_SafehouseStorageOverlay:new()
        ui:initialise()
        ui:addToUIManager()
        ui:setVisible(false)
        pcall(function() ui:backMost() end)
        return ui
    end)
    if ok and panel then
        NPCFW_SafehouseStorageOverlay.instance = panel
        return panel
    end
    return nil
end

function NPCFW_SafehouseStorageOverlay.SetActive(active)
    active = active == true
    if NPCFW_SafehouseStorageOverlay.active == active then
        local existing = NPCFW_SafehouseStorageOverlay.instance
        if existing then return end
    end

    NPCFW_SafehouseStorageOverlay.active = active == true
    if not active then NPCFW_SafehouseStorageOverlay.selectedKey = nil end
    local panel = NPCFW_SafehouseStorageOverlay.Ensure()
    if panel then
        panel:setVisible(NPCFW_SafehouseStorageOverlay.active)
        if NPCFW_SafehouseStorageOverlay.active then
            pcall(function() panel:backMost() end)
        end
    end
end

function NPCFW_SafehouseStorageOverlay.SetSelected(key)
    NPCFW_SafehouseStorageOverlay.selectedKey = key and tostring(key) or nil
end

function NPCFW_SafehouseStorageOverlay.SetSafehouseFilter(filter)
    local value = filter and tostring(filter) or nil
    if value ~= "CONTAINERS" and value ~= "STATIONS" and value ~= "WATER" then
        value = nil
    end
    NPCFW_SafehouseStorageOverlay.safehouseFilter = value
    NPCFW_SafehouseStorageOverlay.selectedKey = nil
end

function NPCFW_SafehouseStorageOverlay.GetSafehouseFilter()
    return NPCFW_SafehouseStorageOverlay.safehouseFilter
end

local function ensureOverlay()
    NPCFW_SafehouseStorageOverlay.Ensure()
end

Events.OnGameStart.Add(ensureOverlay)
if Events.OnCreatePlayer then Events.OnCreatePlayer.Add(ensureOverlay) end
