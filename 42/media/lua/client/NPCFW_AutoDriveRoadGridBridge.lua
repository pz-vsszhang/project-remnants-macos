-- Optional read-only compatibility with Workshop 3777990422 / AutoDriveRoadGrid.
-- We consume its exported navigation graph but never touch its active route or
-- controller, so an NPC order cannot hijack a player's AutoDrive session.

local cachedGraph = false
local NODE_STRIDE = 4
-- These radii deliberately match the bounded Java endpoint planner.  The
-- stock AutoDrive start radius (18) rejected ordinary house parking spaces;
-- the selected graph endpoint is still accepted only after Java proves a
-- footprint-clear local path from the actual vehicle position.
local START_ENDPOINT_RADIUS = 58
local FINISH_ENDPOINT_RADIUS = 82

local function navigationGraph()
    if cachedGraph ~= false then return cachedGraph end
    local ok, graph = pcall(require, "AutoDriveNavigationGraph")
    if ok and type(graph) == "table" and type(graph.nodes) == "table"
            and type(graph.edges) == "table" and type(graph.spatial) == "table" then
        cachedGraph = graph
    else
        cachedGraph = nil
    end
    return cachedGraph
end

local function nodeAt(graph, node)
    local offset = (node - 1) * NODE_STRIDE
    local x, y = graph.nodes[offset + 1], graph.nodes[offset + 2]
    if type(x) ~= "number" or type(y) ~= "number" then return nil end
    return { x = x, y = y }
end

local function distance(ax, ay, bx, by)
    local dx, dy = bx - ax, by - ay
    return math.sqrt(dx * dx + dy * dy)
end

local function nearestNodes(graph, x, y, radius, maximum)
    local result = {}
    local cellSize = tonumber(graph.spatialCellSize) or 100
    local minX, maxX = math.floor((x - radius) / cellSize), math.floor((x + radius) / cellSize)
    local minY, maxY = math.floor((y - radius) / cellSize), math.floor((y + radius) / cellSize)
    for cellY = minY, maxY do
        for cellX = minX, maxX do
            local bucket = graph.spatial[tostring(cellX) .. "_" .. tostring(cellY)]
            if type(bucket) == "table" then
                for index = 1, #bucket do
                    local node = bucket[index]
                    local point = nodeAt(graph, node)
                    if point then
                        local separation = distance(x, y, point.x, point.y)
                        if separation <= radius then
                            result[#result + 1] = {
                                node = node,
                                distance = separation,
                            }
                        end
                    end
                end
            end
        end
    end
    table.sort(result, function(a, b) return a.distance < b.distance end)
    while #result > maximum do result[#result] = nil end
    return result
end

local function heapPush(heap, value)
    local index = #heap + 1
    while index > 1 do
        local parent = math.floor(index / 2)
        if heap[parent].score <= value.score then break end
        heap[index] = heap[parent]
        index = parent
    end
    heap[index] = value
end

local function heapPop(heap)
    if #heap == 0 then return nil end
    local root, tail = heap[1], heap[#heap]
    heap[#heap] = nil
    if #heap == 0 then return root end
    local index = 1
    while true do
        local left, right = index * 2, index * 2 + 1
        if left > #heap then break end
        local child = left
        if right <= #heap and heap[right].score < heap[left].score then child = right end
        if heap[child].score >= tail.score then break end
        heap[index] = heap[child]
        index = child
    end
    heap[index] = tail
    return root
end

local function distanceToSegmentSquared(px, py, ax, ay, bx, by)
    local dx, dy = bx - ax, by - ay
    local lengthSquared = dx * dx + dy * dy
    if lengthSquared < 0.0001 then
        local ox, oy = px - ax, py - ay
        return ox * ox + oy * oy
    end
    local t = ((px - ax) * dx + (py - ay) * dy) / lengthSquared
    t = math.max(0, math.min(1, t))
    local ox, oy = px - (ax + dx * t), py - (ay + dy * t)
    return ox * ox + oy * oy
end

local function edgeBlocked(current, neighbour, blockage)
    if not blockage then return false end
    local radiusSquared = blockage.radius * blockage.radius
    local startDx, startDy = current.x - blockage.x, current.y - blockage.y
    local endDx, endDy = neighbour.x - blockage.x, neighbour.y - blockage.y
    local startSquared = startDx * startDx + startDy * startDy
    local endSquared = endDx * endDx + endDy * endDy
    if startSquared <= radiusSquared then
        return endSquared <= startSquared + 0.01
    end
    return distanceToSegmentSquared(
        blockage.x, blockage.y,
        current.x, current.y, neighbour.x, neighbour.y
    ) <= radiusSquared
end

local function findPath(graph, startNode, finishNode, blockage)
    local finish = nodeAt(graph, finishNode)
    local start = nodeAt(graph, startNode)
    if not start or not finish then return nil end

    local open, cameFrom, cost, closed = {}, {}, { [startNode] = 0 }, {}
    heapPush(open, {
        node = startNode,
        score = distance(start.x, start.y, finish.x, finish.y),
    })

    while #open > 0 do
        local entry = heapPop(open)
        local current = entry and entry.node or nil
        if current and not closed[current] then
            if current == finishNode then
                local path = { current }
                while cameFrom[current] do
                    current = cameFrom[current]
                    table.insert(path, 1, current)
                end
                return path
            end

            closed[current] = true
            local currentPoint = nodeAt(graph, current)
            local neighbours = graph.edges[current]
            if currentPoint and type(neighbours) == "table" then
                for index = 1, #neighbours do
                    local neighbour = neighbours[index]
                    if not closed[neighbour] then
                        local neighbourPoint = nodeAt(graph, neighbour)
                        if neighbourPoint and not edgeBlocked(
                                currentPoint, neighbourPoint, blockage) then
                            local candidate = cost[current] + distance(
                                currentPoint.x, currentPoint.y,
                                neighbourPoint.x, neighbourPoint.y
                            )
                            if cost[neighbour] == nil or candidate < cost[neighbour] then
                                cost[neighbour] = candidate
                                cameFrom[neighbour] = current
                                heapPush(open, {
                                    node = neighbour,
                                    score = candidate + distance(
                                        neighbourPoint.x, neighbourPoint.y,
                                        finish.x, finish.y
                                    ),
                                })
                            end
                        end
                    end
                end
            end
        end
    end
    return nil
end

function NPCFW_buildAutoDriveRoadGridRoute(
        startX, startY, finishX, finishY,
        blockedX, blockedY, blockedRadius)
    local graph = navigationGraph()
    if not graph then return nil, "graph-unavailable" end
    if type(startX) ~= "number" or type(startY) ~= "number"
            or type(finishX) ~= "number" or type(finishY) ~= "number" then
        return nil, "invalid-endpoint"
    end

    local starts = nearestNodes(graph, startX, startY, START_ENDPOINT_RADIUS, 3)
    if #starts == 0 then return nil, "start-off-grid" end
    local finishes = nearestNodes(graph, finishX, finishY, FINISH_ENDPOINT_RADIUS, 4)
    if #finishes == 0 then return nil, "destination-off-grid" end
    local blockage = nil
    if type(blockedX) == "number" and type(blockedY) == "number"
            and type(blockedRadius) == "number" and blockedRadius > 0 then
        blockage = {
            x = blockedX,
            y = blockedY,
            radius = math.max(1.25, math.min(12, blockedRadius)),
        }
    end
    for startIndex = 1, #starts do
        for finishIndex = 1, #finishes do
            local path = findPath(
                graph, starts[startIndex].node,
                finishes[finishIndex].node, blockage)
            if path then
                local points = {}
                for index = 1, #path do
                    points[index] = nodeAt(graph, path[index])
                end
                return { points = points }
            end
        end
    end
    return nil, "disconnected-endpoints"
end
