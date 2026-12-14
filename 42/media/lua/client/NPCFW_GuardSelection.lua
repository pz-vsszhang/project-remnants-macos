require "NPCFW_FactionTarget"
local npcfwGetNPC = NPCFW_FactionTarget.bind("npcfwGetNPC")
local npcfwSetGuardPatrolRoute = NPCFW_FactionTarget.bind("npcfwSetGuardPatrolRoute")
local npcfwSetGuardPostBounds = NPCFW_FactionTarget.bind("npcfwSetGuardPostBounds")

NPCFW_GuardSelection = NPCFW_GuardSelection or {}
require "NPCFW_Gibberish"

local Selection = NPCFW_GuardSelection

local MAX_POST_SIZE = 3
local MAX_ROUTE_TILES = 4096
local COLOR_CURRENT = { r = 0.20, g = 0.58, b = 0.92, a = 0.24 }
local COLOR_POST = { r = 0.12, g = 0.74, b = 1.00, a = 0.50 }
local COLOR_ROUTE = { r = 1.00, g = 0.68, b = 0.12, a = 0.55 }
local COLOR_BAD = { r = 1.00, g = 0.12, b = 0.10, a = 0.55 }
local COLOR_HOVER = { r = 1.00, g = 1.00, b = 1.00, a = 0.42 }

local state = nil
local preview = nil

local function say(player, text)
    if player and player.Say then player:Say(text) end
end

local function toInt(value)
    return math.floor(tonumber(value) or 0)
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

local function isLeftButtonDown()
    if Mouse and Mouse.isLeftDown then return Mouse.isLeftDown() end
    if isMouseButtonDown then return isMouseButtonDown(0) end
    return false
end

local function normalizeBounds(x1, y1, x2, y2, z)
    return {
        x1 = math.min(toInt(x1), toInt(x2)),
        y1 = math.min(toInt(y1), toInt(y2)),
        x2 = math.max(toInt(x1), toInt(x2)),
        y2 = math.max(toInt(y1), toInt(y2)),
        z = toInt(z),
    }
end

local function postIsValid(bounds)
    return bounds
        and bounds.x2 - bounds.x1 + 1 <= MAX_POST_SIZE
        and bounds.y2 - bounds.y1 + 1 <= MAX_POST_SIZE
end

local function tileKey(tile)
    return tostring(tile.x) .. ":" .. tostring(tile.y) .. ":" .. tostring(tile.z)
end

local function coordinateKey(x, y, z)
    return tostring(x) .. ":" .. tostring(y) .. ":" .. tostring(z)
end

-- A route is one tile wide. Neighboring tiles are valid only when they are
-- consecutive steps, or when the final tile closes a loop back to the first.
local function routeKeepsOneTileWidth(route)
    local count = #(route or {})
    if count <= 2 then return true end

    local indexByTile = {}
    for index, tile in ipairs(route) do
        indexByTile[tileKey(tile)] = index
    end

    for index, tile in ipairs(route) do
        local neighbors = {
            coordinateKey(tile.x - 1, tile.y, tile.z),
            coordinateKey(tile.x + 1, tile.y, tile.z),
            coordinateKey(tile.x, tile.y - 1, tile.z),
            coordinateKey(tile.x, tile.y + 1, tile.z),
        }
        for _, neighborKey in ipairs(neighbors) do
            local neighborIndex = indexByTile[neighborKey]
            if neighborIndex then
                local consecutive = math.abs(index - neighborIndex) == 1
                local closesLoop = (index == 1 and neighborIndex == count)
                    or (neighborIndex == 1 and index == count)
                if not consecutive and not closesLoop then return false end
            end
        end
    end
    return true
end

local function tileArea(tile)
    if not tile then return nil end
    return { x1 = tile.x, y1 = tile.y, x2 = tile.x, y2 = tile.y, z = tile.z }
end

local function routeAreas(route)
    local areas = {}
    for _, tile in ipairs(route or {}) do
        table.insert(areas, tileArea(tile))
    end
    return areas
end

local function configAreas(config, mode)
    if not config then return {} end
    if mode == "GUARD_POST" then
        local post = config.guardPost
        if not post then return {} end
        return { normalizeBounds(post.x1, post.y1, post.x2, post.y2, post.z) }
    end

    local route = {}
    local index = 1
    while config.patrolRoute and config.patrolRoute[index] do
        local tile = config.patrolRoute[index]
        table.insert(route, {
            x = toInt(tile.x),
            y = toInt(tile.y),
            z = toInt(tile.z),
        })
        index = index + 1
    end
    return routeAreas(route)
end

local function pickTile(player, selectedZ)
    if not player or not screenToIsoX or not screenToIsoY then return nil end
    local z = selectedZ ~= nil and toInt(selectedZ) or getVisibleZ(player)
    local playerNum = getPlayerNum(player)
    local worldX = screenToIsoX(playerNum, getMouseX(), getMouseY(), z)
    local worldY = screenToIsoY(playerNum, getMouseX(), getMouseY(), z)
    if not worldX or not worldY then return nil end
    return { x = math.floor(worldX), y = math.floor(worldY), z = z }
end

local function highlightAreas(playerNum, areas, z, color)
    if not areas or #areas == 0 then return end
    local level = toInt(z)
    local visibleAreas = {}
    for _, area in ipairs(areas) do
        if area.z == nil or toInt(area.z) == level then
            table.insert(visibleAreas, area)
        end
    end
    if #visibleAreas == 0 then return end
    areas = visibleAreas
    if npcfwRenderSafehouseAreaHighlight then
        local ok, rendered = pcall(
            npcfwRenderSafehouseAreaHighlight,
            playerNum,
            areas,
            z,
            color.r,
            color.g,
            color.b,
            color.a)
        if ok and rendered then return end
    end
    if not addAreaHighlightForPlayer then return end
    for _, area in ipairs(areas) do
        addAreaHighlightForPlayer(
            playerNum,
            area.x1,
            area.y1,
            area.x2 + 1,
            area.y2 + 1,
            area.z or z,
            color.r,
            color.g,
            color.b,
            color.a)
    end
end

local function clearWorldMenuBlock()
    if ISWorldObjectContextMenu then
        ISWorldObjectContextMenu.disableWorldMenu = false
    end
end

local function appendRouteSegment(route, target)
    if not target then return false, getText("IGUI_NPCFW_GuardSelection_NoWorldTileSelected") end
    if #route == 0 then
        table.insert(route, { x = target.x, y = target.y, z = target.z })
        return true
    end

    local last = route[#route]
    if last.x == target.x and last.y == target.y and last.z == target.z then
        return true
    end
    if last.z ~= target.z then
        return false, getText("IGUI_NPCFW_GuardSelection_APatrolRouteMustStayOnOneFloor")
    end

    local seen = {}
    for _, tile in ipairs(route) do seen[tileKey(tile)] = true end
    local additions = {}
    local x, y = last.x, last.y
    while x ~= target.x do
        x = x + (target.x > x and 1 or -1)
        table.insert(additions, { x = x, y = y, z = last.z })
    end
    while y ~= target.y do
        y = y + (target.y > y and 1 or -1)
        table.insert(additions, { x = x, y = y, z = last.z })
    end

    if #route + #additions > MAX_ROUTE_TILES then
        return false, getText("IGUI_NPCFW_GuardSelection_PatrolRouteIsTooLong")
    end
    for _, tile in ipairs(additions) do
        if seen[tileKey(tile)] then
            return false, getText("IGUI_NPCFW_GuardSelection_PatrolRouteCannotCrossOrRevisitItself")
        end
        seen[tileKey(tile)] = true
    end

    local candidateRoute = {}
    for _, tile in ipairs(route) do table.insert(candidateRoute, tile) end
    for _, tile in ipairs(additions) do table.insert(candidateRoute, tile) end
    if not routeKeepsOneTileWidth(candidateRoute) then
        return false, getText("IGUI_NPCFW_GuardSelection_PatrolRouteNeedsAOneTileGapBetweenParallelSections")
    end

    for _, tile in ipairs(additions) do table.insert(route, tile) end
    return true
end

function Selection.Start(player, mode, npcId, config)
    if not player or not npcId then return false end
    if mode ~= "PATROL" then mode = "GUARD_POST" end

    if NPCFW_SafehouseSelection
            and NPCFW_SafehouseSelection.IsActive
            and NPCFW_SafehouseSelection.IsActive() then
        NPCFW_SafehouseSelection.Cancel(player)
    end

    preview = nil
    state = {
        active = true,
        mode = mode,
        npcId = tostring(npcId),
        playerNum = getPlayerNum(player),
        selectedZ = getVisibleZ(player),
        awaitRelease = isLeftButtonDown(),
        dragging = false,
        startTile = nil,
        bounds = nil,
        route = {},
        existingAreas = configAreas(config, mode),
        error = nil,
    }
    say(player, mode == "PATROL"
        and getText("IGUI_NPCFW_GuardSelection_DragOneContinuousPatrolRouteThenConfirmItInFactionManagement")
        or getText("IGUI_NPCFW_GuardSelection_DragAGuardPostUpTo3X3ThenConfirmItInFactionManagement"))
    return true
end

function Selection.Cancel(player, silent)
    local wasActive = state ~= nil
    state = nil
    clearWorldMenuBlock()
    if wasActive and not silent then say(player, getText("IGUI_NPCFW_GuardSelection_GuardAreaSelectionCancelled")) end
end

function Selection.IsActive(npcId)
    if not state or state.active ~= true then return false end
    return npcId == nil or state.npcId == tostring(npcId)
end

function Selection.GetActiveMode()
    return Selection.IsActive() and state.mode or nil
end

function Selection.HasPending()
    if not Selection.IsActive() then return false end
    if state.mode == "PATROL" then return #state.route > 0 end
    return state.bounds ~= nil
end

function Selection.CanConfirm()
    if not Selection.HasPending() then return false end
    if state.mode == "PATROL" then return #state.route >= 2 and state.error == nil end
    return postIsValid(state.bounds)
end

function Selection.GetPendingStatusLabel()
    if not Selection.IsActive() then return nil end
    if state.error then return state.error end
    if state.mode == "PATROL" then
        if #state.route == 0 then return getText("IGUI_NPCFW_GuardSelection_DragAcrossTheFirstRouteTile") end
        if #state.route == 1 then return getText("IGUI_NPCFW_GuardSelection_ContinueDraggingAPatrolNeedsAtLeast2Tiles") end
        return getText("IGUI_NPCFW_GuardSelection_NewPatrolRoute") .. tostring(#state.route) .. getText("IGUI_NPCFW_GuardSelection_OrderedTiles")
    end
    if not state.bounds then return getText("IGUI_NPCFW_GuardSelection_DragAcrossTheGuardPostTiles") end
    local width = state.bounds.x2 - state.bounds.x1 + 1
    local height = state.bounds.y2 - state.bounds.y1 + 1
    if not postIsValid(state.bounds) then
        return getText("IGUI_NPCFW_GuardSelection_GuardPostIs") .. tostring(width) .. "x" .. tostring(height)
            .. getText("IGUI_NPCFW_GuardSelection_MaximumIs3X3")
    end
    return getText("IGUI_NPCFW_GuardSelection_NewGuardPost") .. tostring(width) .. "x" .. tostring(height)
end

function Selection.SetPreviewActive(player, active, npcId, config)
    if active ~= true or not player or not npcId or not config then
        preview = nil
        return
    end
    local mode = tostring(config.focus or "GUARD_POST")
    local areas = configAreas(config, mode)
    if #areas == 0 then
        preview = nil
        return
    end
    preview = {
        active = true,
        playerNum = getPlayerNum(player),
        npcId = tostring(npcId),
        mode = mode,
        areas = areas,
    }
end

function Selection.IsPreviewActive(npcId)
    if not preview or preview.active ~= true then return false end
    return npcId == nil or preview.npcId == tostring(npcId)
end

function Selection.RefreshPreview(npcId, config)
    if not Selection.IsPreviewActive(npcId) then return end
    local mode = tostring(config and config.focus or "GUARD_POST")
    local areas = configAreas(config, mode)
    if #areas == 0 then
        preview = nil
        return
    end
    preview.mode = mode
    preview.areas = areas
end

function Selection.Confirm(player)
    if not Selection.CanConfirm() then
        say(player, Selection.GetPendingStatusLabel() or getText("IGUI_NPCFW_GuardSelection_DrawAValidGuardAssignmentFirst"))
        return false
    end

    local ok, saved
    if state.mode == "PATROL" then
        ok, saved = pcall(npcfwSetGuardPatrolRoute, state.npcId, state.route)
    else
        local bounds = state.bounds
        ok, saved = pcall(
            npcfwSetGuardPostBounds,
            state.npcId,
            bounds.x1,
            bounds.y1,
            bounds.x2,
            bounds.y2,
            bounds.z)
    end

    if ok and saved then
        local mode = state.mode
        local npcId = state.npcId
        state = nil
        clearWorldMenuBlock()
        say(player, mode == "PATROL" and getText("IGUI_NPCFW_GuardSelection_GuardPatrolRouteSaved") or getText("IGUI_NPCFW_GuardSelection_GuardPostSaved"))
        local npc = npcfwGetNPC and npcfwGetNPC(tostring(npcId)) or nil
        if npc then
            NPCFW_Gibberish.emitSituation(npc, "Guard", "Guard post assigned", {})
        end
        return true
    end
    say(player, getText("IGUI_NPCFW_GuardSelection_CouldNotSaveTheGuardAssignment"))
    return false
end

local function updatePost(tile)
    if not state.dragging then
        state.dragging = true
        state.startTile = tile
    end
    state.bounds = normalizeBounds(
        state.startTile.x,
        state.startTile.y,
        tile.x,
        tile.y,
        state.startTile.z)
end

local function updateRoute(tile)
    if not state.dragging then state.dragging = true end
    local ok, reason = appendRouteSegment(state.route, tile)
    state.error = ok and nil or reason
end

local function updateDrag(player)
    local tile = pickTile(player, state.selectedZ)
    if not tile then return end
    local down = isLeftButtonDown()
    if state.awaitRelease then
        if not down then state.awaitRelease = false end
        return
    end
    if Selection.HasPending() and not state.dragging then return end

    if down then
        if ISWorldObjectContextMenu then ISWorldObjectContextMenu.disableWorldMenu = true end
        if state.mode == "PATROL" then updateRoute(tile) else updatePost(tile) end
        return
    end

    if state.dragging then
        state.dragging = false
        state.startTile = nil
        clearWorldMenuBlock()
        say(player, getText("IGUI_NPCFW_GuardSelection_GuardAssignmentPaintedConfirmItInFactionManagement"))
    end
end

function Selection.Render()
    if state and state.active then
        local player = getSpecificPlayer(state.playerNum)
        if not player then
            state = nil
            clearWorldMenuBlock()
            return
        end

        updateDrag(player)
        local z = state.selectedZ
        highlightAreas(state.playerNum, state.existingAreas, z, COLOR_CURRENT)
        if state.mode == "PATROL" and #state.route > 0 then
            highlightAreas(
                state.playerNum,
                routeAreas(state.route),
                z,
                state.error and COLOR_BAD or COLOR_ROUTE)
        elseif state.bounds then
            highlightAreas(
                state.playerNum,
                { state.bounds },
                state.bounds.z,
                postIsValid(state.bounds) and COLOR_POST or COLOR_BAD)
        else
            local hover = pickTile(player, state.selectedZ)
            if hover then highlightAreas(state.playerNum, { tileArea(hover) }, hover.z, COLOR_HOVER) end
        end
        return
    end

    if preview and preview.active then
        local player = getSpecificPlayer(preview.playerNum)
        if not player then
            preview = nil
            return
        end
        highlightAreas(
            preview.playerNum,
            preview.areas,
            getVisibleZ(player),
            preview.mode == "PATROL" and COLOR_ROUTE or COLOR_POST)
    end
end

Events.OnRenderTick.Add(Selection.Render)
