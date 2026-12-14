-- Draws active NPC markers on the world map.

require "ISUI/Maps/ISWorldMap"

local ISWorldMap_render = ISWorldMap.render

function ISWorldMap:render(...)
    ISWorldMap_render(self, ...)

    if not NPCFW or not NPCFW.ready or not npcfwGetNPCMapMarkers then return end

    local npcs = npcfwGetNPCMapMarkers()
    if not npcs then return end

    local mapAPI = self.mapAPI
    if not mapAPI then return end

    local zoom = mapAPI:getZoomF()
    local dotSize = math.max(4, 10 / zoom)

    for i=1, #npcs do
        local npcData = npcs[i]
        if npcData then
            local uiX = mapAPI:worldToUIX(npcData.posX, npcData.posY)
            local uiY = mapAPI:worldToUIY(npcData.posX, npcData.posY)

            if uiX > 0 and uiX < self.width and uiY > 0 and uiY < self.height then
                self:drawRect(uiX - (dotSize/2), uiY - (dotSize/2), dotSize, dotSize, 1.0, 1.0, 0.0, 0.0)
                self:drawRectBorder(uiX - (dotSize/2), uiY - (dotSize/2), dotSize, dotSize, 1.0, 0.0, 0.0, 0.0)
                
                if npcData.displayName then
                    self:drawTextCentre(npcData.displayName, uiX, uiY - dotSize - 15, 1.0, 1.0, 1.0, 1.0, UIFont.Small)
                end
            end
        end
    end
end
