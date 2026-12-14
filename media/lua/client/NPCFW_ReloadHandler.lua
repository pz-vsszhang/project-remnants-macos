-- Java asks Lua to run vanilla reload actions for NPC guns.

local function onReloadRequested(npcId)
    if not npcId then return end

    local npc = npcfwGetNPC(npcId)
    if not npc then return end

    local gun = npc:getPrimaryHandItem()
    if not gun then
        npc:getBlackboard():set("combat.reloadPending", false)
        return
    end
    if not gun:isRanged() then
        npc:getBlackboard():set("combat.reloadPending", false)
        return
    end

    if ISReloadWeaponAction and ISReloadWeaponAction.BeginAutomaticReload then
        ISReloadWeaponAction.BeginAutomaticReload(npc, gun)
    else
        npc:getBlackboard():set("combat.reloadPending", false)
    end
end

local function onEveryMinute()
end

Events.OnNPCFWReloadRequested.Add(onReloadRequested)
