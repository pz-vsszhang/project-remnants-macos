require "NPCFW_FactionTarget"
local npcfwAddPartyFarmingAreaBounds = NPCFW_FactionTarget.bind("npcfwAddPartyFarmingAreaBounds")
local npcfwAddPartyFarmingAreaBoundsWithLayout = NPCFW_FactionTarget.bind("npcfwAddPartyFarmingAreaBoundsWithLayout")
local npcfwClearPartyFarmingArea = NPCFW_FactionTarget.bind("npcfwClearPartyFarmingArea")
local npcfwClearPartyLumberArea = NPCFW_FactionTarget.bind("npcfwClearPartyLumberArea")
local npcfwClearPartySafehouse = NPCFW_FactionTarget.bind("npcfwClearPartySafehouse")
local npcfwExpandPartySafehouseBounds = NPCFW_FactionTarget.bind("npcfwExpandPartySafehouseBounds")
local npcfwGetPartySafehouseSummary = NPCFW_FactionTarget.bind("npcfwGetPartySafehouseSummary")
local npcfwSetPartyCorpseZone = NPCFW_FactionTarget.bind("npcfwSetPartyCorpseZone")
local npcfwSetPartyFarmingAreaBounds = NPCFW_FactionTarget.bind("npcfwSetPartyFarmingAreaBounds")
local npcfwSetPartyLumberAreaBounds = NPCFW_FactionTarget.bind("npcfwSetPartyLumberAreaBounds")
local npcfwSetPartyLumberDropSite = NPCFW_FactionTarget.bind("npcfwSetPartyLumberDropSite")
local npcfwSetPartyLumberDropSiteBounds = NPCFW_FactionTarget.bind("npcfwSetPartyLumberDropSiteBounds")
local npcfwSetPartySafehouseBounds = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseBounds")

NPCFW_SafehouseSelection = NPCFW_SafehouseSelection or {}

require "ISUI/ISPanel"
require "Farming/ISUI/ISFarmingMenu"
require "NPCFW_SafehouseStorage"

local Selection = NPCFW_SafehouseSelection

local MAX_SAFEHOUSE_SELECTION_TILES = 2500
local MAX_LUMBER_SELECTION_TILES = 10000
local MAX_LUMBER_DROPSITE_TILES = 2500
local MAX_FARMING_SELECTION_TILES = 2500
local FARM_LAYOUT_CLASSIC = "CLASSIC_ROWS"
local FARM_LAYOUT_DISEASE = "DISEASE_SPACING"
local FARM_LAYOUT_TEND_EXISTING = "TEND_EXISTING"
local COLOR_CURRENT = { r = 1.0, g = 0.88, b = 0.12, a = 0.24 }
local COLOR_CLAIM = { r = 0.05, g = 0.70, b = 1.00, a = 0.45 }
local COLOR_EXPAND = { r = 0.18, g = 1.00, b = 0.35, a = 0.45 }
local COLOR_LUMBER_CURRENT = { r = 0.94, g = 0.56, b = 0.12, a = 0.28 }
local COLOR_LUMBER = { r = 1.00, g = 0.42, b = 0.08, a = 0.48 }
local COLOR_FARMING_CURRENT = { r = 0.42, g = 0.72, b = 0.24, a = 0.30 }
local COLOR_FARMING = { r = 0.32, g = 0.92, b = 0.22, a = 0.50 }
local COLOR_FARMING_ROWS = { r = 0.20, g = 0.96, b = 0.30, a = 0.62 }
local COLOR_FARMING_GAPS = { r = 0.18, g = 0.42, b = 0.20, a = 0.22 }
local COLOR_FARMING_BLOCKED = { r = 0.96, g = 0.22, b = 0.12, a = 0.58 }
local COLOR_DROPSITE_CURRENT = { r = 0.18, g = 0.72, b = 1.00, a = 0.42 }
local COLOR_DROPSITE = { r = 0.12, g = 0.88, b = 1.00, a = 0.64 }
local COLOR_CORPSE = { r = 0.72, g = 0.20, b = 0.16, a = 0.68 }
local COLOR_TREE = { r = 0.16, g = 0.92, b = 0.28, a = 0.62 }
local COLOR_BAD = { r = 1.00, g = 0.10, b = 0.10, a = 0.50 }
local COLOR_HOVER = { r = 1.00, g = 1.00, b = 1.00, a = 0.40 }
local USE_JAVA_SAFEHOUSE_RENDERER = true

local state = nil
local preview = nil
local farmingCropMarker = nil

local NPCFW_FarmingCropMarker = ISPanel:derive("NPCFW_FarmingCropMarker")

function NPCFW_FarmingCropMarker:prerender()
    self:drawRect(0, 0, self.width, self.height, 0.78, 0.035, 0.055, 0.035)
    self:drawRectBorder(0, 0, self.width, self.height, 0.92, 0.40, 0.84, 0.42)
    if self.cropTexture then
        self:drawTextureScaledAspect(
            self.cropTexture, 7, 5, self.width - 14, self.height - 25,
            1, 1, 1, 1)
    else
        self:drawTextCentre("+", math.floor(self.width / 2), 7,
            0.58, 0.86, 0.58, 1, UIFont.Large)
    end
    self:drawTextCentre(tostring(self.cropLabel or getText("IGUI_NPCFW_Common_Automatic")),
        math.floor(self.width / 2), self.height - 18,
        0.90, 0.94, 0.90, 1, UIFont.Small)
end

function NPCFW_FarmingCropMarker:onMouseDown(x, y)
    return false
end

function NPCFW_FarmingCropMarker:onMouseUp(x, y)
    return false
end

function NPCFW_FarmingCropMarker:new()
    local marker = ISPanel.new(self, 0, 0, 76, 72)
    marker:noBackground()
    marker:setVisible(false)
    return marker
end

local function ensureFarmingCropMarker()
    if farmingCropMarker then return farmingCropMarker end
    farmingCropMarker = NPCFW_FarmingCropMarker:new()
    farmingCropMarker:initialise()
    farmingCropMarker:instantiate()
    farmingCropMarker:addToUIManager()
    return farmingCropMarker
end

local function hideFarmingCropMarker()
    if farmingCropMarker then farmingCropMarker:setVisible(false) end
end

local function showFarmingCropMarker(playerNum, areas, cropIconType, cropLabel)
    if not areas or not areas[1] or not isoToScreenX or not isoToScreenY then
        hideFarmingCropMarker()
        return
    end
    local area = areas[1]
    local player = getSpecificPlayer(playerNum)
    local square = player and player:getCurrentSquare() or nil
    local visibleZ = square and square:getZ()
        or player and math.floor(player:getZ()) or 0
    if not player or visibleZ ~= math.floor(tonumber(area.z) or 0) then
        hideFarmingCropMarker()
        return
    end
    local marker = ensureFarmingCropMarker()
    local centerX = (area.x1 + area.x2 + 1) / 2
    local centerY = (area.y1 + area.y2 + 1) / 2
    local screenX = isoToScreenX(playerNum, centerX, centerY, area.z)
    local screenY = isoToScreenY(playerNum, centerX, centerY, area.z)
    marker.cropLabel = cropLabel or getText("IGUI_NPCFW_Common_Automatic")
    marker.cropTexture = cropIconType
        and cropIconType ~= ""
        and NPCFW_SafehouseStorage.GetItemTexture(cropIconType)
        or NPCFW_SafehouseStorage.GetItemTexture("Base.HandShovel")
    marker:setX(math.floor(screenX - marker.width / 2))
    marker:setY(math.floor(screenY - marker.height - 28))
    marker:setVisible(true)
    marker:bringToTop()
end

local function say(player, text)
    if player and player.Say then
        player:Say(text)
    end
end

local function isLeftButtonDown()
    if Mouse and Mouse.isLeftDown then
        return Mouse.isLeftDown()
    end
    if isMouseButtonDown then
        return isMouseButtonDown(0)
    end
    return false
end

local function getPlayerNum(player)
    if not player or not player.getPlayerNum then return 0 end
    return player:getPlayerNum()
end

local function getVisibleZ(player)
    if not player then return 0 end
    local square = player:getCurrentSquare()
    if square then return square:getZ() end
    return math.floor(player:getZ())
end

local function toInt(value)
    return math.floor(tonumber(value) or 0)
end

local function normalizeFarmingLayoutMode(value)
    local mode = string.upper(tostring(value or FARM_LAYOUT_CLASSIC))
    if mode == FARM_LAYOUT_DISEASE then return FARM_LAYOUT_DISEASE end
    if mode == FARM_LAYOUT_TEND_EXISTING then return FARM_LAYOUT_TEND_EXISTING end
    return FARM_LAYOUT_CLASSIC
end

local function normalizeBounds(x1, y1, x2, y2, z)
    if not x1 or not y1 or not x2 or not y2 then return nil end
    return {
        x1 = math.min(toInt(x1), toInt(x2)),
        y1 = math.min(toInt(y1), toInt(y2)),
        x2 = math.max(toInt(x1), toInt(x2)),
        y2 = math.max(toInt(y1), toInt(y2)),
        z = toInt(z or 0),
    }
end

local function tileCount(bounds)
    if not bounds then return 0 end
    return (bounds.x2 - bounds.x1 + 1) * (bounds.y2 - bounds.y1 + 1)
end

local function rangesOverlap(a1, a2, b1, b2)
    return a1 <= b2 and b1 <= a2
end

local function areasOverlapOrShareEdge(first, second)
    if not first or not second then return false end

    local xOverlap = rangesOverlap(first.x1, first.x2, second.x1, second.x2)
    local yOverlap = rangesOverlap(first.y1, first.y2, second.y1, second.y2)
    if xOverlap and yOverlap then return true end

    local verticalEdgeTouch = xOverlap
        and (first.y2 + 1 == second.y1 or second.y2 + 1 == first.y1)
    local horizontalEdgeTouch = yOverlap
        and (first.x2 + 1 == second.x1 or second.x2 + 1 == first.x1)
    return verticalEdgeTouch or horizontalEdgeTouch
end

local function tileKey(x, y)
    return tostring(x) .. ":" .. tostring(y)
end

local function tileInArea(x, y, area)
    return area
        and x >= area.x1
        and x <= area.x2
        and y >= area.y1
        and y <= area.y2
end

local function tileInAnyArea(x, y, areas)
    if not areas then return false end
    for _, area in ipairs(areas) do
        if tileInArea(x, y, area) then return true end
    end
    return false
end

local function buildUnclaimedSegments(bounds, areas)
    local result = {}
    if not bounds then return result end

    local used = {}
    local function blocked(x, y)
        return used[tileKey(x, y)] == true or tileInAnyArea(x, y, areas)
    end

    for y = bounds.y1, bounds.y2 do
        local x = bounds.x1
        while x <= bounds.x2 do
            if blocked(x, y) then
                x = x + 1
            else
                local startX = x
                while x <= bounds.x2 and not blocked(x, y) do
                    x = x + 1
                end
                local endX = x - 1
                local endY = y
                local canGrow = true
                while canGrow and endY + 1 <= bounds.y2 do
                    local nextY = endY + 1
                    for growX = startX, endX do
                        if blocked(growX, nextY) then
                            canGrow = false
                            break
                        end
                    end
                    if canGrow then
                        endY = nextY
                    end
                end

                for markY = y, endY do
                    for markX = startX, endX do
                        used[tileKey(markX, markY)] = true
                    end
                end
                table.insert(result, { x1 = startX, y1 = y, x2 = endX, y2 = endY, z = bounds.z })
            end
        end
    end
    return result
end

local function compactAreas(areas)
    local result = {}
    if not areas or #areas == 0 then return result end

    local minX = nil
    local minY = nil
    local maxX = nil
    local maxY = nil
    local z = areas[1] and areas[1].z or 0
    for _, area in ipairs(areas) do
        if area then
            minX = minX and math.min(minX, area.x1) or area.x1
            minY = minY and math.min(minY, area.y1) or area.y1
            maxX = maxX and math.max(maxX, area.x2) or area.x2
            maxY = maxY and math.max(maxY, area.y2) or area.y2
            z = area.z or z
        end
    end
    if not minX then return result end

    local used = {}
    local function blocked(x, y)
        return used[tileKey(x, y)] == true or not tileInAnyArea(x, y, areas)
    end

    for y = minY, maxY do
        local x = minX
        while x <= maxX do
            if blocked(x, y) then
                x = x + 1
            else
                local startX = x
                while x <= maxX and not blocked(x, y) do
                    x = x + 1
                end
                local endX = x - 1
                local endY = y
                local canGrow = true
                while canGrow and endY + 1 <= maxY do
                    local nextY = endY + 1
                    for growX = startX, endX do
                        if blocked(growX, nextY) then
                            canGrow = false
                            break
                        end
                    end
                    if canGrow then
                        endY = nextY
                    end
                end

                for markY = y, endY do
                    for markX = startX, endX do
                        used[tileKey(markX, markY)] = true
                    end
                end
                table.insert(result, { x1 = startX, y1 = y, x2 = endX, y2 = endY, z = z })
            end
        end
    end
    return result
end

local function insideAnyArea(bounds, areas)
    if not bounds or tileCount(bounds) ~= 1 or not areas then return false end
    for _, area in ipairs(areas) do
        if bounds.x1 >= area.x1 and bounds.x1 <= area.x2
                and bounds.y1 >= area.y1 and bounds.y1 <= area.y2 then
            return true
        end
    end
    return false
end

local function farmingBoundsOverlap(bounds)
    if not state or state.mode ~= "farming" or not bounds then return false end
    for _, area in ipairs(state.currentAreas or {}) do
        if toInt(area.z) == toInt(bounds.z)
                and rangesOverlap(bounds.x1, bounds.x2, area.x1, area.x2)
                and rangesOverlap(bounds.y1, bounds.y2, area.y1, area.y2) then
            return true
        end
    end
    return false
end

local function existingFarmingPlot(x, y, z)
    if not getCell then return false end
    local square = getCell():getGridSquare(x, y, z)
    if not square then return false end
    if CFarmingSystem and CFarmingSystem.instance then
        local ok, plant = pcall(function()
            return CFarmingSystem.instance:getLuaObjectOnSquare(square)
        end)
        if ok and plant then return true end
    end
    return false
end

local function canUseFarmingTile(x, y, z)
    if not getCell then return false end
    local square = getCell():getGridSquare(x, y, z)
    if not square then return false end
    if existingFarmingPlot(x, y, z) then return true end
    if not ISFarmingMenu or not ISFarmingMenu.canDigHereSquare then return false end
    local ok, usable = pcall(ISFarmingMenu.canDigHereSquare, square)
    return ok and usable == true
end

local function cachedFarmingTileUsable(x, y, z)
    if not state or state.mode ~= "farming" then
        return canUseFarmingTile(x, y, z)
    end
    state.farmingTileUsability = state.farmingTileUsability or {}
    local key = tostring(x) .. ":" .. tostring(y) .. ":" .. tostring(z)
    local cached = state.farmingTileUsability[key]
    if cached ~= nil then return cached end
    cached = canUseFarmingTile(x, y, z)
    state.farmingTileUsability[key] = cached
    return cached
end

local function farmingLayoutKey(bounds)
    if not bounds then return "none" end
    return table.concat({
        bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z,
        state and state.farmingLayoutMode or FARM_LAYOUT_CLASSIC,
    }, ":")
end

local function buildFarmingLayout(bounds, requestedMode)
    if not bounds then return nil end
    local mode = normalizeFarmingLayoutMode(requestedMode)
    local usable = {}
    for y = bounds.y1, bounds.y2 do
        for x = bounds.x1, bounds.x2 do
            usable[tileKey(x, y)] = cachedFarmingTileUsable(x, y, bounds.z)
        end
    end

    local width = bounds.x2 - bounds.x1 + 1
    local height = bounds.y2 - bounds.y1 + 1
    -- Keep this identical to FarmingPlotLayout.java.  The longest edge is the
    -- direction of travel and the first boundary row is always a planting row.
    -- Unlike a live getText("IGUI_NPCFW_SafehouseSelection_BestFit") calculation, this cannot flip after crops are
    -- planted or after the save is reloaded.
    local orientation = width >= height and "EAST_WEST" or "NORTH_SOUTH"
    local offset = 0

    local plantTiles = {}
    local gapTiles = {}
    local blockedTiles = {}
    local gapCount = 0
    local blockedCount = 0
    for y = bounds.y1, bounds.y2 do
        for x = bounds.x1, bounds.x2 do
            local inRow
            if mode == FARM_LAYOUT_TEND_EXISTING then
                inRow = existingFarmingPlot(x, y, bounds.z)
            elseif mode == FARM_LAYOUT_DISEASE then
                inRow = ((x - bounds.x1) % 2 == 0)
                    and ((y - bounds.y1) % 2 == 0)
            else
                inRow = orientation == "EAST_WEST"
                    and ((y - bounds.y1) % 2 == offset)
                    or orientation == "NORTH_SOUTH"
                    and ((x - bounds.x1) % 2 == offset)
            end
            local tile = { x1 = x, y1 = y, x2 = x, y2 = y, z = bounds.z }
            if inRow and usable[tileKey(x, y)] then
                table.insert(plantTiles, tile)
            elseif inRow then
                table.insert(blockedTiles, tile)
                blockedCount = blockedCount + 1
            else
                table.insert(gapTiles, tile)
                gapCount = gapCount + 1
            end
        end
    end
    return {
        plantAreas = compactAreas(plantTiles),
        gapAreas = compactAreas(gapTiles),
        blockedAreas = compactAreas(blockedTiles),
        plantCount = #plantTiles,
        gapCount = gapCount,
        blockedCount = blockedCount,
        mode = mode,
        direction = mode == FARM_LAYOUT_TEND_EXISTING
            and getText("IGUI_NPCFW_SafehouseSelection_ExistingPlots")
            or mode == FARM_LAYOUT_DISEASE
            and "disease-spaced"
            or orientation == "EAST_WEST"
            and "east-west" or "north-south",
    }
end

local function currentFarmingLayout(bounds)
    if not state or state.mode ~= "farming" then return nil end
    local key = farmingLayoutKey(bounds)
    if state.farmingLayoutKey ~= key then
        state.farmingLayoutKey = key
        state.farmingLayout = buildFarmingLayout(
            bounds, state.farmingLayoutMode)
    end
    return state.farmingLayout
end

local function selectedNewAreas(bounds)
    if not state or state.mode ~= "expand" then
        return bounds and { bounds } or {}
    end
    local key = bounds and table.concat({
        bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z,
    }, ":") or "none"
    if state.newAreasKey ~= key then
        state.newAreasKey = key
        state.newAreas = buildUnclaimedSegments(bounds, state.currentAreas)
    end
    return state.newAreas
end

local function selectedNewTileCount(bounds)
    local count = 0
    for _, area in ipairs(selectedNewAreas(bounds)) do
        count = count + tileCount(area)
    end
    return count
end

local function hasUsableFloorTile(bounds)
    if not bounds or not getCell then return false end
    local cell = getCell()
    if not cell then return false end
    for y = bounds.y1, bounds.y2 do
        for x = bounds.x1, bounds.x2 do
            local square = cell:getGridSquare(x, y, bounds.z)
            if square and square:TreatAsSolidFloor()
                    and not square:isSolid()
                    and not square:isSolidTrans() then
                return true
            end
        end
    end
    return false
end

local function mainConnectedAreas(areas)
    if not areas or #areas == 0 then return nil end

    local connected = {}
    connected[1] = true
    local changed = true
    while changed do
        changed = false
        for i, candidate in ipairs(areas) do
            if not connected[i] then
                for j, existing in ipairs(areas) do
                    if connected[j] and areasOverlapOrShareEdge(existing, candidate) then
                        connected[i] = true
                        changed = true
                        break
                    end
                end
            end
        end
    end

    local result = {}
    for i, area in ipairs(areas) do
        if connected[i] then
            table.insert(result, area)
        end
    end
    return result
end

local function connectsToCurrentAreas(bounds)
    if not state or state.mode ~= "expand" then return true end
    local anchorAreas = state.mainAreas or state.currentAreas
    if not anchorAreas or #anchorAreas == 0 then return true end
    for _, area in ipairs(anchorAreas) do
        if areasOverlapOrShareEdge(area, bounds) then
            return true
        end
    end
    return false
end

local function isValidSelection(bounds)
    if state and state.mode == "creator" then
        return bounds ~= nil and tileCount(bounds) <= 1048576
    end
    local count = selectedNewTileCount(bounds)
    if state and state.mode == "corpse" then
        return bounds ~= nil and tileCount(bounds) == 1
            and not insideAnyArea(bounds, state.currentAreas)
            and hasUsableFloorTile(bounds)
    end
    if state and state.mode == "lumber_drop" then
        return bounds ~= nil
            and count > 0
            and count <= MAX_LUMBER_DROPSITE_TILES
            and hasUsableFloorTile(bounds)
    end
    local limit = state and state.mode == "lumber"
        and MAX_LUMBER_SELECTION_TILES
        or state and state.mode == "farming"
        and MAX_FARMING_SELECTION_TILES
        or MAX_SAFEHOUSE_SELECTION_TILES
    if state and state.mode == "farming" then
        local layout = currentFarmingLayout(bounds)
        return bounds ~= nil
            and count > 0
            and count <= limit
            and not farmingBoundsOverlap(bounds)
            and layout ~= nil
            and layout.plantCount > 0
    end
    return bounds ~= nil
        and count > 0
        and count <= limit
        and connectsToCurrentAreas(bounds)
end

local function pickTile(player)
    if not player or not screenToIsoX or not screenToIsoY or not getCell then return nil end
    local z = getVisibleZ(player)
    local playerNum = getPlayerNum(player)
    local worldX = screenToIsoX(playerNum, getMouseX(), getMouseY(), z)
    local worldY = screenToIsoY(playerNum, getMouseX(), getMouseY(), z)
    if not worldX or not worldY then return nil end
    return {
        x = math.floor(worldX),
        y = math.floor(worldY),
        z = z,
    }
end

local function highlightArea(playerNum, bounds, z, color)
    if not bounds or not addAreaHighlightForPlayer then return end
    addAreaHighlightForPlayer(
        playerNum,
        bounds.x1,
        bounds.y1,
        bounds.x2 + 1,
        bounds.y2 + 1,
        z,
        color.r,
        color.g,
        color.b,
        color.a)
end

local function highlightAreas(playerNum, areas, z, color)
    if not areas or #areas == 0 then return end

    if USE_JAVA_SAFEHOUSE_RENDERER and npcfwRenderSafehouseAreaHighlight then
        local ok, rendered = pcall(
            npcfwRenderSafehouseAreaHighlight,
            playerNum,
            areas,
            z,
            color.r,
            color.g,
            color.b,
            color.a)
        if ok and rendered then
            return
        end
    end

    for _, area in ipairs(areas) do
        highlightArea(playerNum, area, area.z or z, color)
    end
end

local function appendSummaryArea(areas, area, claimZ)
    local bounds = area and normalizeBounds(area.x1, area.y1, area.x2, area.y2, claimZ)
    if not bounds then return false end
    table.insert(areas, bounds)
    return true
end

local function readAreaByIndex(areaTable, index)
    if not areaTable then return nil end
    return areaTable[index] or areaTable[tostring(index)]
end

local function readSummaryAreas(summary)
    local areas = {}
    if not summary or not summary.areas then return areas end

    local areaCount = toInt(summary.areaCount or 0)
    for i = 1, areaCount do
        appendSummaryArea(areas, readAreaByIndex(summary.areas, i), summary.claimZ)
    end
    if #areas > 0 then return areas end

    local indexed = {}
    for key, area in pairs(summary.areas) do
        local index = tonumber(key) or tonumber(tostring(key)) or 0
        table.insert(indexed, { index = index, area = area })
    end
    table.sort(indexed, function(a, b) return a.index < b.index end)
    for _, entry in ipairs(indexed) do
        appendSummaryArea(areas, entry.area, summary.claimZ)
    end
    return areas
end

local function readCurrentAreas(summary)
    if not summary then
        if not npcfwGetPartySafehouseSummary then return nil end
        local ok, loadedSummary = pcall(npcfwGetPartySafehouseSummary)
        if not ok then return nil end
        summary = loadedSummary
    end
    if not summary or not summary.hasSafehouse then return nil end

    local areas = readSummaryAreas(summary)

    if #areas == 0 then
        local bounds = normalizeBounds(summary.minX, summary.minY, summary.maxX, summary.maxY, summary.claimZ)
        if bounds then
            table.insert(areas, bounds)
        end
    end
    return areas
end

local function readCurrentLumberDropSiteAreas(summary)
    if not summary then
        if not npcfwGetPartySafehouseSummary then return nil end
        local ok, loadedSummary = pcall(npcfwGetPartySafehouseSummary)
        if not ok then return nil end
        summary = loadedSummary
    end
    local lumber = summary and summary.lumberArea or nil
    local hasDropSite = summary
        and (summary.hasLumberDropSite == true
            or (lumber and lumber.hasDropSite == true))
    if not hasDropSite then return nil end
    local x1 = summary.lumberDropSiteX1
        or (lumber and lumber.dropSiteX1)
        or summary.lumberDropSiteX
        or (lumber and lumber.dropSiteX)
    local y1 = summary.lumberDropSiteY1
        or (lumber and lumber.dropSiteY1)
        or summary.lumberDropSiteY
        or (lumber and lumber.dropSiteY)
    local x2 = summary.lumberDropSiteX2
        or (lumber and lumber.dropSiteX2) or x1
    local y2 = summary.lumberDropSiteY2
        or (lumber and lumber.dropSiteY2) or y1
    local z = summary.lumberDropSiteZ
        or (lumber and lumber.dropSiteZ)
    local bounds = normalizeBounds(x1, y1, x2, y2, z)
    return bounds and { bounds } or nil
end

local function readCurrentLumberPreview(summary)
    if not summary then
        if not npcfwGetPartySafehouseSummary then return nil end
        local ok, loadedSummary = pcall(npcfwGetPartySafehouseSummary)
        if not ok then return nil end
        summary = loadedSummary
    end
    if not summary or summary.hasLumberArea ~= true then return nil end
    local area = summary.lumberArea
    if not area then return nil end
    local bounds = normalizeBounds(area.x1, area.y1, area.x2, area.y2, area.z)
    if not bounds then return nil end

    local treeAreas = {}
    local trees = summary.lumberTrees
    local index = 1
    while trees and trees[index] do
        local tree = trees[index]
        local treeBounds = normalizeBounds(tree.x, tree.y, tree.x, tree.y, tree.z or area.z)
        if treeBounds then
            table.insert(treeAreas, treeBounds)
        end
        index = index + 1
    end
    return {
        areas = { bounds },
        treeAreas = treeAreas,
        dropSiteAreas = readCurrentLumberDropSiteAreas(summary),
    }
end

local function readCurrentLumberAreas(summary)
    local lumberPreview = readCurrentLumberPreview(summary)
    return lumberPreview and lumberPreview.areas or nil
end

local function readCurrentCorpseZoneAreas(summary)
    if not summary then
        if not npcfwGetPartySafehouseSummary then return nil end
        local ok, loadedSummary = pcall(npcfwGetPartySafehouseSummary)
        if not ok then return nil end
        summary = loadedSummary
    end
    local zone = summary and summary.corpseZone or nil
    if not zone or summary.hasCorpseZone ~= true then return nil end
    local bounds = normalizeBounds(zone.x, zone.y, zone.x, zone.y, zone.z)
    return bounds and { bounds } or nil
end

local function readCurrentFarmingRecords(summary)
    if not summary then
        if not npcfwGetPartySafehouseSummary then return nil end
        local ok, loadedSummary = pcall(npcfwGetPartySafehouseSummary)
        if not ok then return nil end
        summary = loadedSummary
    end
    if not summary or summary.hasFarmingArea ~= true then return {} end
    local records = {}
    local source = summary.farmingAreas
    local index = 1
    while source and source[index] do
        local area = source[index]
        local bounds = normalizeBounds(
            area.x1, area.y1, area.x2, area.y2, area.z)
        if bounds then
            table.insert(records, {
                id = tostring(area.id or ""),
                bounds = bounds,
                cropPolicy = tostring(area.cropPolicy or "AUTO"),
                layoutMode = normalizeFarmingLayoutMode(area.layoutMode),
                cropIconType = tostring(area.cropIconType or ""),
                cropLabel = tostring(area.cropLabel or getText("IGUI_NPCFW_Common_Automatic")),
            })
        end
        index = index + 1
    end
    if #records == 0 and not source and summary.farmingArea then
        local area = summary.farmingArea
        local bounds = normalizeBounds(
            area.x1, area.y1, area.x2, area.y2, area.z)
        if bounds then
            table.insert(records, {
                id = tostring(area.id or "farm-1"),
                bounds = bounds,
                cropPolicy = tostring(area.cropPolicy or "AUTO"),
                layoutMode = normalizeFarmingLayoutMode(area.layoutMode),
                cropIconType = tostring(area.cropIconType or ""),
                cropLabel = tostring(area.cropLabel or getText("IGUI_NPCFW_Common_Automatic")),
            })
        end
    end
    return records
end

local function readCurrentFarmingPreview(summary, selectedAreaId)
    local records = readCurrentFarmingRecords(summary)
    local areas = {}
    local selected = nil
    for _, record in ipairs(records or {}) do
        if not selectedAreaId or record.id == tostring(selectedAreaId) then
            table.insert(areas, record.bounds)
            if selectedAreaId then selected = record end
        end
    end
    if #areas == 0 then return nil end
    return {
        areas = areas,
        cropPolicy = selected and selected.cropPolicy or "AUTO",
        cropIconType = selected and selected.cropIconType or "",
        cropLabel = selected and selected.cropLabel or getText("IGUI_NPCFW_Common_Automatic"),
    }
end

local function readCurrentFarmingAreas(summary, selectedAreaId)
    local farmingPreview = readCurrentFarmingPreview(summary, selectedAreaId)
    return farmingPreview and farmingPreview.areas or nil
end

function Selection.SetPreviewActive(player, active, target, farmingAreaId,
                                    cropIconType, cropLabel)
    if active ~= true or not player then
        preview = nil
        hideFarmingCropMarker()
        return
    end
    if target ~= "lumber" and target ~= "farming" and target ~= "corpse" then
        target = "safehouse"
    end
    local lumberPreview = target == "lumber" and readCurrentLumberPreview() or nil
    local farmingPreview = target == "farming"
        and readCurrentFarmingPreview(nil, farmingAreaId) or nil
    local areas = nil
    if target == "lumber" then
        areas = lumberPreview and lumberPreview.areas or nil
    elseif target == "farming" then
        areas = farmingPreview and farmingPreview.areas or nil
    elseif target == "corpse" then
        areas = readCurrentCorpseZoneAreas()
    else
        areas = readCurrentAreas()
    end
    if not areas or #areas == 0 then
        preview = nil
        hideFarmingCropMarker()
        return
    end
    preview = {
        active = true,
        playerNum = getPlayerNum(player),
        areas = areas,
        target = target,
        farmingAreaId = target == "farming" and farmingAreaId or nil,
        cropIconType = target == "farming"
            and (cropIconType or farmingPreview.cropIconType) or nil,
        cropLabel = target == "farming"
            and (cropLabel or farmingPreview.cropLabel) or nil,
        treeAreas = lumberPreview and lumberPreview.treeAreas or nil,
        dropSiteAreas = lumberPreview and lumberPreview.dropSiteAreas or nil,
    }
end

function Selection.IsPreviewActive(target, farmingAreaId)
    if not preview or preview.active ~= true then return false end
    if target and preview.target ~= target then return false end
    if farmingAreaId then
        return tostring(preview.farmingAreaId or "") == tostring(farmingAreaId)
    end
    return true
end

function Selection.RefreshPreview(summary)
    if not preview or preview.active ~= true then return end
    local lumberPreview = preview.target == "lumber" and readCurrentLumberPreview(summary) or nil
    local farmingPreview = preview.target == "farming"
        and readCurrentFarmingPreview(summary, preview.farmingAreaId) or nil
    local areas = nil
    if preview.target == "lumber" then
        areas = lumberPreview and lumberPreview.areas or nil
    elseif preview.target == "farming" then
        areas = farmingPreview and farmingPreview.areas or nil
    elseif preview.target == "corpse" then
        areas = readCurrentCorpseZoneAreas(summary)
    else
        areas = readCurrentAreas(summary)
    end
    if not areas or #areas == 0 then
        preview = nil
        hideFarmingCropMarker()
        return
    end
    preview.areas = areas
    preview.treeAreas = lumberPreview and lumberPreview.treeAreas or nil
    preview.dropSiteAreas = lumberPreview and lumberPreview.dropSiteAreas or nil
    if farmingPreview then
        preview.cropIconType = farmingPreview.cropIconType
        preview.cropLabel = farmingPreview.cropLabel
    end
end

local function clearDragCursor(player)
    if not player or not getCell then return end
    pcall(function()
        getCell():setDrag(nil, getPlayerNum(player))
    end)
end

local function clearWorldMenuBlock()
    if ISWorldObjectContextMenu then
        ISWorldObjectContextMenu.disableWorldMenu = false
    end
end

function Selection.Start(player, mode, farmingAreaId, cropPolicy,
                         cropIconType, cropLabel, farmingLayoutMode)
    if not player then return end
    clearDragCursor(player)
    preview = nil

    if mode == "expand" then
        mode = "expand"
    elseif mode == "lumber" then
        mode = "lumber"
    elseif mode == "farming" then
        mode = "farming"
    elseif mode == "lumber_drop" then
        mode = "lumber_drop"
    elseif mode == "corpse" then
        mode = "corpse"
    else
        mode = "claim"
    end
    local farmingRecords = mode == "farming" and readCurrentFarmingRecords() or nil
    local farmingAreas = nil
    if farmingRecords then
        farmingAreas = {}
        for _, record in ipairs(farmingRecords) do
            table.insert(farmingAreas, record.bounds)
        end
    end
    local currentAreas = mode == "lumber"
        and readCurrentLumberAreas()
        or mode == "farming"
        and farmingAreas
        or mode == "lumber_drop"
        and readCurrentLumberDropSiteAreas()
        or mode == "corpse"
        and readCurrentAreas()
        or readCurrentAreas()
    state = {
        active = true,
        mode = mode,
        playerNum = getPlayerNum(player),
        awaitRelease = isLeftButtonDown(),
        dragging = false,
        startTile = nil,
        currentTile = nil,
        bounds = nil,
        currentAreas = currentAreas,
        contextAreas = mode == "lumber_drop"
            and readCurrentLumberAreas()
            or nil,
        farmingCropPolicy = mode == "farming" and (cropPolicy or "AUTO") or nil,
        farmingCropIconType = mode == "farming" and (cropIconType or "") or nil,
        farmingCropLabel = mode == "farming" and (cropLabel or getText("IGUI_NPCFW_Common_Automatic")) or nil,
        farmingLayoutMode = mode == "farming"
            and normalizeFarmingLayoutMode(farmingLayoutMode)
            or nil,
    }

    if mode == "lumber_drop" then
        say(player, getText("IGUI_NPCFW_SafehouseSelection_DragAcrossOpenFloorTilesToDefineTheLogAndPlankDropsite"))
    elseif mode == "corpse" then
        say(player, getText("IGUI_NPCFW_SafehouseSelection_ClickOneFloorTileOutsideTheSafehouseForTheCorpseZone"))
    elseif mode == "lumber" then
        say(player, getText("IGUI_NPCFW_SafehouseSelection_PaintOneContinuousLumberAreaThenConfirmInSafehouseManagement"))
    elseif mode == "farming" then
        say(player, getText("IGUI_NPCFW_SafehouseSelection_PaintANewFarmingBoundaryThenSaveItInFactionManagement"))
    elseif mode == "expand" and (not state.currentAreas or #state.currentAreas == 0) then
        say(player, getText("IGUI_NPCFW_SafehouseSelection_NoSafehouseSetThisExpansionWillCreateOne"))
    else
        say(player, getText("IGUI_NPCFW_SafehouseSelection_PaintSafehouseAreaThenConfirmInSafehouseManagement"))
    end
    state.mainAreas = mainConnectedAreas(state.currentAreas)
end

function Selection.Cancel(player)
    local wasLumber = state and state.mode == "lumber"
    local wasFarming = state and state.mode == "farming"
    local wasDropSite = state and state.mode == "lumber_drop"
    local wasCorpse = state and state.mode == "corpse"
    state = nil
    hideFarmingCropMarker()
    clearDragCursor(player)
    clearWorldMenuBlock()
    say(player, wasDropSite
        and getText("IGUI_NPCFW_SafehouseSelection_LumberDropsiteSelectionCancelled")
        or wasCorpse
        and getText("IGUI_NPCFW_SafehouseSelection_CorpseZoneSelectionCancelled")
        or wasLumber
        and getText("IGUI_NPCFW_SafehouseSelection_LumberAreaSelectionCancelled")
        or wasFarming
        and getText("IGUI_NPCFW_SafehouseSelection_FarmingAreaSelectionCancelled")
        or getText("IGUI_NPCFW_SafehouseSelection_SafehouseSelectionCancelled"))
end

function Selection.IsActive()
    return state ~= nil and state.active == true
end

function Selection.StartCreator(player, areas, point)
    clearDragCursor(player)
    preview = nil
    state = { active = true, mode = "creator", playerNum = getPlayerNum(player),
        awaitRelease = isLeftButtonDown(), dragging = false, currentAreas = areas or {},
        creatorPoint = point == true }
    if ISWorldObjectContextMenu then ISWorldObjectContextMenu.disableWorldMenu = true end
end

function Selection.GetCreatorBounds()
    return state and state.mode == "creator" and state.bounds or nil
end

function Selection.EndCreator(player)
    if state and state.mode == "creator" then
        state = nil
        clearDragCursor(player)
        clearWorldMenuBlock()
    end
end

function Selection.GetActiveMode()
    return Selection.IsActive() and state.mode or nil
end

function Selection.GetPendingFarmingCropPolicy()
    return Selection.IsActive() and state.mode == "farming"
        and state.farmingCropPolicy or nil
end

function Selection.SetPendingFarmingCropPolicy(cropPolicy, cropIconType, cropLabel)
    if not Selection.IsActive() or state.mode ~= "farming" then return false end
    state.farmingCropPolicy = tostring(cropPolicy or "AUTO")
    state.farmingCropIconType = tostring(cropIconType or "")
    state.farmingCropLabel = tostring(cropLabel or getText("IGUI_NPCFW_Common_Automatic"))
    return true
end

function Selection.GetPendingFarmingLayoutMode()
    return Selection.IsActive() and state.mode == "farming"
        and normalizeFarmingLayoutMode(state.farmingLayoutMode) or nil
end

function Selection.SetPendingFarmingLayoutMode(layoutMode)
    if not Selection.IsActive() or state.mode ~= "farming" then return false end
    local normalized = normalizeFarmingLayoutMode(layoutMode)
    if normalized == state.farmingLayoutMode then return true end
    state.farmingLayoutMode = normalized
    state.farmingLayoutKey = nil
    state.farmingLayout = nil
    return true
end

function Selection.HasPending()
    return Selection.IsActive() and state.bounds ~= nil
end

function Selection.GetPendingActionLabel()
    if not Selection.HasPending() then return nil end
    if state.mode == "corpse" then return getText("IGUI_NPCFW_SafehouseSelection_SaveCorpseZone") end
    if state.mode == "lumber_drop" then return getText("IGUI_NPCFW_SafehouseSelection_SaveDropsite") end
    if state.mode == "lumber" then return getText("IGUI_NPCFW_SafehouseSelection_SaveLumberArea") end
    if state.mode == "farming" then
        return getText("IGUI_NPCFW_SafehouseSelection_CreateFarmingArea")
    end
    if state.mode == "expand" then return getText("IGUI_NPCFW_SafehouseSelection_ConfirmExpansion") end
    return getText("IGUI_NPCFW_SafehouseSelection_ConfirmNewArea")
end

function Selection.GetPendingStatusLabel()
    if not Selection.HasPending() then return nil end
    local count = selectedNewTileCount(state.bounds)
    if state.mode == "corpse" then
        if insideAnyArea(state.bounds, state.currentAreas) then
            return getText("IGUI_NPCFW_SafehouseSelection_ChooseATileOutsideTheSafehouse")
        end
        if not hasUsableFloorTile(state.bounds) then
            return getText("IGUI_NPCFW_SafehouseSelection_ChooseAUsableLoadedFloorTile")
        end
        return getText("IGUI_NPCFW_SafehouseSelection_CorpseZone1Tile")
    end
    if state.mode == "lumber_drop" then
        if count > MAX_LUMBER_DROPSITE_TILES then
            return getText("IGUI_NPCFW_SafehouseSelection_DropsiteAreaTooLarge") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles")
        end
        if not hasUsableFloorTile(state.bounds) then
            return getText("IGUI_NPCFW_SafehouseSelection_ChooseAnAreaWithUsableLoadedFloorTiles")
        end
        return getText("IGUI_NPCFW_SafehouseSelection_DropsiteArea") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles_2")
    end
    local limit = state.mode == "lumber"
        and MAX_LUMBER_SELECTION_TILES
        or state.mode == "farming"
        and MAX_FARMING_SELECTION_TILES
        or MAX_SAFEHOUSE_SELECTION_TILES
    if state.mode == "lumber" then
        if count > limit then
            return getText("IGUI_NPCFW_SafehouseSelection_LumberAreaTooLarge") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles")
        end
        return getText("IGUI_NPCFW_SafehouseSelection_LumberArea") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles_2")
    end
    if state.mode == "farming" then
        if count > limit then
            return getText("IGUI_NPCFW_SafehouseSelection_FarmingAreaTooLarge") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles")
        end
        if farmingBoundsOverlap(state.bounds) then
            return getText("IGUI_NPCFW_SafehouseSelection_FarmingAreasCannotOverlap_2")
        end
        local layout = currentFarmingLayout(state.bounds)
        if not layout or layout.plantCount <= 0 then
            return state.farmingLayoutMode == FARM_LAYOUT_TEND_EXISTING
                and getText("IGUI_NPCFW_SafehouseSelection_NoExistingFarmingPlotsInThisBoundary")
                or getText("IGUI_NPCFW_SafehouseSelection_NoDiggablePlantingTilesInThisBoundary")
        end
        if layout.mode == FARM_LAYOUT_TEND_EXISTING then
            return tostring(layout.plantCount)
                .. (layout.plantCount == 1 and getText("IGUI_NPCFW_SafehouseSelection_ExistingPlot") or getText("IGUI_NPCFW_SafehouseSelection_ExistingPlots_2"))
                .. getText("IGUI_NPCFW_SafehouseSelection_NoNewFurrows")
        end
        if layout.mode == FARM_LAYOUT_DISEASE then
            return tostring(layout.plantCount) .. getText("IGUI_NPCFW_SafehouseSelection_PlantingTiles")
                .. getText("IGUI_NPCFW_SafehouseSelection_OneTileDiseaseBuffers")
                .. tostring(layout.gapCount) .. getText("IGUI_NPCFW_SafehouseSelection_BufferTiles")
        end
        return tostring(layout.plantCount) .. getText("IGUI_NPCFW_SafehouseSelection_PlantingTiles")
            .. layout.direction .. getText("IGUI_NPCFW_SafehouseSelection_Rows")
            .. tostring(layout.gapCount) .. getText("IGUI_NPCFW_SafehouseSelection_AccessTiles")
    end
    if count <= 0 then
        return getText("IGUI_NPCFW_SafehouseSelection_SelectedAreaAlreadyClaimed")
    end
    if count > limit then
        return getText("IGUI_NPCFW_SafehouseSelection_SelectedAreaTooLarge") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles")
    end
    if not connectsToCurrentAreas(state.bounds) then
        return getText("IGUI_NPCFW_SafehouseSelection_SelectedAreaMustTouchMainSafehouse")
    end
    return getText("IGUI_NPCFW_SafehouseSelection_SelectedNewArea") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseSelection_Tiles_2")
end

function Selection.CanConfirm()
    return Selection.HasPending() and isValidSelection(state.bounds)
end

local function commitBounds(player, bounds)
    if not bounds then return false end
    if state and state.mode == "corpse" then
        return npcfwSetPartyCorpseZone
            and npcfwSetPartyCorpseZone(bounds.x1, bounds.y1, bounds.z)
            or false
    end
    if state and state.mode == "lumber_drop" then
        if npcfwSetPartyLumberDropSiteBounds then
            return npcfwSetPartyLumberDropSiteBounds(
                bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z)
        end
        if npcfwSetPartyLumberDropSite and tileCount(bounds) == 1 then
            return npcfwSetPartyLumberDropSite(
                bounds.x1, bounds.y1, bounds.z)
        end
        return false
    end
    if state and state.mode == "lumber" then
        if npcfwSetPartyLumberAreaBounds then
            return npcfwSetPartyLumberAreaBounds(
                bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z)
        end
        return false
    end
    if state and state.mode == "farming" then
        if npcfwAddPartyFarmingAreaBoundsWithLayout then
            return npcfwAddPartyFarmingAreaBoundsWithLayout(
                bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z,
                state.farmingCropPolicy or "AUTO",
                normalizeFarmingLayoutMode(state.farmingLayoutMode))
        end
        if npcfwAddPartyFarmingAreaBounds then
            return npcfwAddPartyFarmingAreaBounds(
                bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z,
                state.farmingCropPolicy or "AUTO")
        end
        if npcfwSetPartyFarmingAreaBounds then
            return npcfwSetPartyFarmingAreaBounds(
                bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z)
        end
        return false
    end
    if state and state.mode == "expand" then
        if npcfwExpandPartySafehouseBounds then
            return npcfwExpandPartySafehouseBounds(bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z)
        end
        return false
    end
    if npcfwSetPartySafehouseBounds then
        return npcfwSetPartySafehouseBounds(bounds.x1, bounds.y1, bounds.x2, bounds.y2, bounds.z)
    end
    return false
end

function Selection.Confirm(player)
    if state and state.mode == "creator" then return false end
    if not Selection.HasPending() then
        say(player, state and state.mode == "corpse"
            and getText("IGUI_NPCFW_SafehouseSelection_SelectOneCorpseZoneTileFirst")
        or state and state.mode == "lumber_drop"
            and getText("IGUI_NPCFW_SafehouseSelection_SelectADropsiteAreaFirst")
        or state and state.mode == "lumber"
            and getText("IGUI_NPCFW_SafehouseSelection_PaintALumberAreaFirst")
        or state and state.mode == "farming"
            and getText("IGUI_NPCFW_SafehouseSelection_PaintAFarmingAreaFirst")
            or getText("IGUI_NPCFW_SafehouseSelection_PaintASafehouseAreaFirst"))
        return
    end
    local bounds = state.bounds
    if not isValidSelection(bounds) then
        if state.mode == "corpse" then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_ChooseOneUsableFloorTileOutsideTheSafehouse"))
            return
        elseif state.mode == "lumber_drop" then
            if selectedNewTileCount(bounds) > MAX_LUMBER_DROPSITE_TILES then
                say(player, getText("IGUI_NPCFW_SafehouseSelection_TheLumberDropsiteAreaIsTooLarge"))
            else
                say(player, getText("IGUI_NPCFW_SafehouseSelection_ChooseAnAreaContainingOpenLoadedFloorTiles"))
            end
            return
        elseif state.mode == "lumber" then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_LumberAreaSelectionIsTooLarge"))
            return
        elseif state.mode == "farming" then
            if farmingBoundsOverlap(bounds) then
                say(player, getText("IGUI_NPCFW_SafehouseSelection_FarmingAreasCannotOverlap"))
            elseif selectedNewTileCount(bounds) > MAX_FARMING_SELECTION_TILES then
                say(player, getText("IGUI_NPCFW_SafehouseSelection_FarmingAreaSelectionIsTooLarge"))
            else
                say(player, state.farmingLayoutMode == FARM_LAYOUT_TEND_EXISTING
                    and getText("IGUI_NPCFW_SafehouseSelection_ThatBoundaryHasNoExistingFarmingPlots")
                    or getText("IGUI_NPCFW_SafehouseSelection_ThatBoundaryHasNoUsablePlantingTilesForThisLayout"))
            end
            return
        end
        if selectedNewTileCount(bounds) <= 0 then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_ThatAreaIsAlreadyClaimed"))
            return
        end
        if not connectsToCurrentAreas(bounds) then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_ExpansionMustTouchTheMainSafehouse"))
            return
        end
        say(player, getText("IGUI_NPCFW_SafehouseSelection_SafehouseSelectionIsTooLarge"))
        return
    end

    local wasExpand = state.mode == "expand"
    local wasLumber = state.mode == "lumber"
    local wasFarming = state.mode == "farming"
    local wasDropSite = state.mode == "lumber_drop"
    local wasCorpse = state.mode == "corpse"
    local ok, saved = pcall(function()
        return commitBounds(player, bounds)
    end)

    if ok and saved and saved ~= "" then
        state = nil
        hideFarmingCropMarker()
        clearWorldMenuBlock()
        if wasCorpse then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_CorpseZoneSaved"))
        elseif wasDropSite then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_LumberDropsiteSaved"))
        elseif wasLumber then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_LumberAreaSaved"))
        elseif wasFarming then
            say(player, getText("IGUI_NPCFW_SafehouseSelection_FarmingAreaCreated"))
        else
            say(player, wasExpand and getText("IGUI_NPCFW_SafehouseSelection_SafehouseAreaExpanded") or getText("IGUI_NPCFW_SafehouseSelection_SafehouseAreaClaimed"))
        end
        if NPCFW_ShowSafehouseStatus then
            pcall(function() NPCFW_ShowSafehouseStatus(player) end)
        end
        return saved
    else
        say(player, wasDropSite
            and getText("IGUI_NPCFW_SafehouseSelection_CannotSaveLumberDropsite")
            or wasLumber
            and getText("IGUI_NPCFW_SafehouseSelection_CannotSaveLumberArea")
            or wasFarming
            and getText("IGUI_NPCFW_SafehouseSelection_CannotSaveFarmingArea")
            or getText("IGUI_NPCFW_SafehouseSelection_CannotSaveSafehouseArea"))
    end
    return nil
end

function Selection.Delete(player)
    if not npcfwClearPartySafehouse then return end
    local ok, cleared = pcall(npcfwClearPartySafehouse)
    state = nil
    preview = nil
    hideFarmingCropMarker()
    clearWorldMenuBlock()
    if player and player.Say then
        player:Say(ok and cleared and getText("IGUI_NPCFW_SafehouseSelection_SafehouseAreaDeleted") or getText("IGUI_NPCFW_SafehouseSelection_NoSafehouseSet"))
    end
end

function Selection.DeleteLumberArea(player)
    if not npcfwClearPartyLumberArea then return end
    local ok, cleared = pcall(npcfwClearPartyLumberArea)
    state = nil
    if preview and preview.target == "lumber" then preview = nil end
    clearWorldMenuBlock()
    say(player, ok and cleared and getText("IGUI_NPCFW_SafehouseSelection_LumberAreaCleared") or getText("IGUI_NPCFW_SafehouseSelection_NoLumberAreaSet"))
end

function Selection.DeleteFarmingArea(player)
    if not npcfwClearPartyFarmingArea then return end
    local ok, cleared = pcall(npcfwClearPartyFarmingArea)
    state = nil
    if preview and preview.target == "farming" then preview = nil end
    hideFarmingCropMarker()
    clearWorldMenuBlock()
    say(player, ok and cleared and getText("IGUI_NPCFW_SafehouseSelection_FarmingAreaCleared") or getText("IGUI_NPCFW_SafehouseSelection_NoFarmingAreaSet"))
end

local function pointerOverClaimPanel()
    local creator = NPCFW_CreatorUI and NPCFW_CreatorUI.instance
    if creator and creator:isVisible() and creator:isMouseOver() then return true end
    local safehouseUI = NPCFW_SafehouseClaimUI
        and NPCFW_SafehouseClaimUI.instance or nil
    if safehouseUI and safehouseUI.isVisible and safehouseUI:isVisible()
            and safehouseUI:isMouseOver() == true then
        return true
    end
    local farmingUI = NPCFW_FarmingClaimUI
        and NPCFW_FarmingClaimUI.instance or nil
    if farmingUI and farmingUI.isVisible and farmingUI:isVisible() then
        if farmingUI:isMouseOver() then return true end
        local combo = farmingUI.layoutCombo
        local popup = combo and combo.popup or nil
        if combo and combo.expanded == true
                and popup and popup:isMouseOver() == true then
            return true
        end
    end
    local lumberUI = NPCFW_LumberClaimUI
        and NPCFW_LumberClaimUI.instance or nil
    return lumberUI and lumberUI.isVisible and lumberUI:isVisible()
        and lumberUI:isMouseOver() == true
end

local function updateDrag(player)
    local down = isLeftButtonDown()
    if pointerOverClaimPanel() then
        -- A press which starts on the UI must never become a world drag.  An
        -- existing world drag may cross into the panel without losing the
        -- boundary it already painted.
        if not state.dragging then
            state.awaitRelease = down == true
        end
        return
    end

    if state.awaitRelease then
        if not down then
            state.awaitRelease = false
        end
        return
    end

    local tile = pickTile(player)
    if not tile then return end

    if state.bounds and not state.dragging then
        return
    end

    if down then
        if not state.dragging then
            state.dragging = true
            state.startTile = tile
            state.currentTile = tile
            if ISWorldObjectContextMenu then
                ISWorldObjectContextMenu.disableWorldMenu = true
            end
        else
            state.currentTile = tile
        end
        state.bounds = normalizeBounds(
            state.startTile.x,
            state.startTile.y,
            (state.mode == "corpse" or state.creatorPoint) and state.startTile.x or state.currentTile.x,
            (state.mode == "corpse" or state.creatorPoint) and state.startTile.y or state.currentTile.y,
            state.startTile.z)
        return
    end

    if state.dragging then
        state.dragging = false
        state.startTile = nil
        state.currentTile = nil
        clearWorldMenuBlock()
        if state.mode == "creator" then return end
        if state.bounds then
            if (state.mode == "lumber_drop" or state.mode == "corpse")
                    and not isValidSelection(state.bounds) then
                state.bounds = nil
                say(player, state.mode == "corpse"
                    and getText("IGUI_NPCFW_SafehouseSelection_ChooseAUsableFloorTileOutsideTheSafehouse")
                    or getText("IGUI_NPCFW_SafehouseSelection_ThatAreaHasNoUsableLoadedFloorTilesOrIsTooLarge"))
            else
                say(player, state.mode == "corpse"
                    and getText("IGUI_NPCFW_SafehouseSelection_CorpseZoneSelectedConfirmItInTheCompactPanel")
                    or state.mode == "lumber_drop"
                    and getText("IGUI_NPCFW_SafehouseSelection_DropsiteAreaSelectedConfirmItInTheCompactPanel")
                    or getText("IGUI_NPCFW_SafehouseSelection_AreaPaintedConfirmItInSafehouseManagement"))
            end
        end
    end
end

function Selection.Render()
    if not state or not state.active then
        if not preview or preview.active ~= true then
            hideFarmingCropMarker()
            return
        end
        local previewPlayer = getSpecificPlayer(preview.playerNum)
        if not previewPlayer then
            preview = nil
            hideFarmingCropMarker()
            return
        end
        local visibleZ = getVisibleZ(previewPlayer)
        local color = preview.target == "lumber"
            and COLOR_LUMBER_CURRENT
            or preview.target == "farming"
            and COLOR_FARMING_CURRENT
            or preview.target == "corpse"
            and COLOR_CORPSE
            or COLOR_CURRENT
        highlightAreas(preview.playerNum, preview.areas, visibleZ, color)
        if preview.target == "lumber" then
            hideFarmingCropMarker()
            if preview.treeAreas and #preview.treeAreas > 0 then
                highlightAreas(preview.playerNum, preview.treeAreas,
                    visibleZ, COLOR_TREE)
            end
            if preview.dropSiteAreas and #preview.dropSiteAreas > 0 then
                highlightAreas(preview.playerNum, preview.dropSiteAreas,
                    visibleZ, COLOR_DROPSITE)
            end
        elseif preview.target == "farming" then
            showFarmingCropMarker(
                preview.playerNum, preview.areas,
                preview.cropIconType, preview.cropLabel)
        else
            hideFarmingCropMarker()
        end
        return
    end

    local player = getSpecificPlayer(state.playerNum)
    if not player then
        state = nil
        hideFarmingCropMarker()
        clearWorldMenuBlock()
        return
    end

    updateDrag(player)

    local playerNum = state.playerNum
    local z = getVisibleZ(player)
    if state.contextAreas then
        highlightAreas(playerNum, state.contextAreas, z, COLOR_LUMBER_CURRENT)
    end
    if state.currentAreas then
        local currentColor = state.mode == "lumber_drop"
            and COLOR_DROPSITE_CURRENT
            or state.mode == "lumber"
            and COLOR_LUMBER_CURRENT
            or state.mode == "farming"
            and COLOR_FARMING_CURRENT
            or state.mode == "corpse"
            and COLOR_CURRENT
            or COLOR_CURRENT
        highlightAreas(playerNum, state.currentAreas, z, currentColor)
    end

    if state.bounds then
        local valid = isValidSelection(state.bounds)
        if valid and state.mode == "expand" then
            highlightAreas(playerNum, selectedNewAreas(state.bounds), z, COLOR_EXPAND)
        elseif valid and state.mode == "farming" then
            local layout = currentFarmingLayout(state.bounds)
            if layout.gapAreas and #layout.gapAreas > 0 then
                highlightAreas(playerNum, layout.gapAreas, state.bounds.z,
                    COLOR_FARMING_GAPS)
            end
            if layout.plantAreas and #layout.plantAreas > 0 then
                highlightAreas(playerNum, layout.plantAreas, state.bounds.z,
                    COLOR_FARMING_ROWS)
            end
            if layout.blockedAreas and #layout.blockedAreas > 0 then
                highlightAreas(playerNum, layout.blockedAreas, state.bounds.z,
                    COLOR_FARMING_BLOCKED)
            end
            showFarmingCropMarker(
                playerNum, { state.bounds },
                state.farmingCropIconType, state.farmingCropLabel)
        elseif valid then
            local selectedColor = state.mode == "lumber_drop"
                and COLOR_DROPSITE
                or state.mode == "lumber"
                and COLOR_LUMBER
                or state.mode == "farming"
                and COLOR_FARMING
                or state.mode == "corpse"
                and COLOR_CORPSE
                or COLOR_CLAIM
            highlightAreas(playerNum, { state.bounds }, state.bounds.z or z, selectedColor)
        elseif state.mode == "expand" then
            local newAreas = selectedNewAreas(state.bounds)
            if #newAreas > 0 then
                highlightAreas(playerNum, compactAreas(newAreas), z, COLOR_BAD)
            end
        else
            highlightAreas(playerNum, { state.bounds }, state.bounds.z or z, COLOR_BAD)
        end
        if state.mode ~= "farming" or not valid then hideFarmingCropMarker() end
        return
    end

    hideFarmingCropMarker()

    local hover = pickTile(player)
    if hover then
        local hoverBounds = normalizeBounds(hover.x, hover.y, hover.x, hover.y, hover.z)
        highlightAreas(playerNum, { hoverBounds }, hover.z, COLOR_HOVER)
    end
end

Selection.pickTile = pickTile
Selection.normalizeBounds = normalizeBounds
Selection.highlightArea = highlightArea
Selection.isLeftButtonDown = isLeftButtonDown

Events.OnRenderTick.Add(Selection.Render)
