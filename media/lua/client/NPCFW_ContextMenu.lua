local function isNPCFW(obj)
    if not obj then return false end
    -- Java check first, duck-type fallback during early startup.
    if npcfwIsNPC then
        return npcfwIsNPC(obj) == true
    end
    if obj.isNpc and obj:isNpc() and obj.setOrderFollow then
        return true
    end
    return false
end

local function orderFollow(player, npc)
    if npc.setOrderFollow then
        npc:setOrderFollow(player)
    elseif npcfwOrderFollow then
        npcfwOrderFollow(npc, player)
    end
    if player.Say then player:Say("Follow me!") end
end

local function orderGuard(player, npc)
    if npc.setOrderGuard then
        npc:setOrderGuard()
    elseif npcfwOrderGuard then
        npcfwOrderGuard(npc)
    end
    if player.Say then player:Say("Guard this position.") end
end

local function orderStay(player, npc)
    if npc.setOrderStay then
        npc:setOrderStay()
    elseif npcfwOrderStay then
        npcfwOrderStay(npc)
    end
    if player.Say then player:Say("Stay here.") end
end

local function orderDismiss(player, npc)
    if npc.clearOrder then
        npc:clearOrder()
    elseif npcfwOrderClear then
        npcfwOrderClear(npc)
    end
    if player.Say then player:Say("You're free to go.") end
end

local function findNearbyNPCs(worldObjects)
    local found = {}
    local seen  = {}

    local refSquare = nil
    for _, obj in ipairs(worldObjects) do
        if obj.getSquare then
            refSquare = obj:getSquare()
            if refSquare then break end
        end
    end
    if not refSquare then return found end

    local cx, cy, cz = refSquare:getX(), refSquare:getY(), refSquare:getZ()
    local cell = getCell()
    if not cell then return found end

    for dx = -1, 1 do
        for dy = -1, 1 do
            local sq = cell:getGridSquare(cx + dx, cy + dy, cz)
            if sq then
                local moving = sq:getMovingObjects()
                for i = 0, moving:size() - 1 do
                    local mo = moving:get(i)
                    if isNPCFW(mo) and not seen[mo] then
                        seen[mo] = true
                        table.insert(found, mo)
                    end
                end
            end
        end
    end

    return found
end

local function addOrderMenu(context, player, npc)
    local name    = npc:getUsername() or "NPC"
    local option  = context:addOption("Orders: " .. name)
    local subMenu = ISContextMenu:getNew(context)
    context:addSubMenu(option, subMenu)
    subMenu:addOption("Follow Me",  player, orderFollow,  npc)
    subMenu:addOption("Guard Here", player, orderGuard,   npc)
    subMenu:addOption("Stay",       player, orderStay,    npc)
    subMenu:addOption("Dismiss",    player, orderDismiss, npc)
end

local function onFillWorldObjectContextMenu(playerIndex, context, worldObjects, test)
    if test then return end
    local player = getSpecificPlayer(playerIndex)
    if not player then return end

    local npcs = findNearbyNPCs(worldObjects)
    for _, npc in ipairs(npcs) do
        addOrderMenu(context, player, npc)
    end
end

Events.OnFillWorldObjectContextMenu.Add(onFillWorldObjectContextMenu)
