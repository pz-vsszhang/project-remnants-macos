require "ISUI/Maps/ISWorldMap"
require "ISUI/Maps/ISMiniMap"
require "NPCFW_DriveOrders"

local function addDriveHereMapOption(mapUI, x, y, playerNum)
    if not mapUI or not mapUI.mapAPI or not NPCFW_DriveOrders then return false end
    if not NPCFW_DriveOrders.getPartyDriverForPassenger or not NPCFW_DriveOrders.addMapDriveOption then return false end

    playerNum = playerNum or mapUI.playerNum or 0
    local player = getSpecificPlayer(playerNum)
    if not player then return false end

    local driver = NPCFW_DriveOrders.getPartyDriverForPassenger(player)
    if not driver then return false end

    local worldX = mapUI.mapAPI:uiToWorldX(x, y)
    local worldY = mapUI.mapAPI:uiToWorldY(x, y)
    if not worldX or not worldY then return false end

    local worldZ = 0
    if player.getZ then
        local ok, z = pcall(function() return player:getZ() end)
        if ok and z then worldZ = z end
    end

    local context = ISContextMenu.get(playerNum, x + mapUI:getAbsoluteX(), y + mapUI:getAbsoluteY())
    return NPCFW_DriveOrders.addMapDriveOption(context, player, worldX, worldY, worldZ)
end

local ISWorldMap_onRightMouseUp = ISWorldMap.onRightMouseUp

function ISWorldMap:onRightMouseUp(x, y)
    if self.symbolsUI and self.symbolsUI:onRightMouseUpMap(x, y) then
        return true
    end
    if addDriveHereMapOption(self, x, y, self.playerNum or 0) then
        return true
    end
    return ISWorldMap_onRightMouseUp(self, x, y)
end

if ISMiniMapInner then
    local ISMiniMapInner_onRightMouseUp = ISMiniMapInner.onRightMouseUp

    function ISMiniMapInner:onRightMouseUp(x, y)
        if addDriveHereMapOption(self, x, y, self.playerNum or 0) then
            self.rightMouseDown = false
            return true
        end
        return ISMiniMapInner_onRightMouseUp(self, x, y)
    end
end
