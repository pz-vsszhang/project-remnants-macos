require "NPCFW_SafehouseSelection"

function NPCFW_StartSafehouseClaimCursor(player)
    if NPCFW_SafehouseSelection and NPCFW_SafehouseSelection.Start then
        NPCFW_SafehouseSelection.Start(player, "claim")
    end
end
