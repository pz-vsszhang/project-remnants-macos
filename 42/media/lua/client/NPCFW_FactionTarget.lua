NPCFW_FactionTarget = NPCFW_FactionTarget or {}
local Target = NPCFW_FactionTarget

function Target.title(fallback)
    if Target.id then
        return getText("IGUI_NPCFW_Creator_EditingFaction", Target.name)
    end
    return fallback
end

function Target.bind(name)
    return function(...)
        if not Target.id then
            local native = _G[name]
            if native then return native(...) end
            return nil
        end
        local ok, result = pcall(npcfwCreatorFactionUI, Target.id, name, { ... })
        if ok and result and result.ok then return result.value end
        local message = getText(ok and result and result.error == "WORK_AREA_OUTSIDE_CLAIM"
            and "IGUI_NPCFW_Creator_WorkInsideClaim" or "IGUI_NPCFW_Creator_EditFailed")
        local player = Target.owner and Target.owner.player
        if player and player.setHaloNote then
            player:setHaloNote(message, 255, 130, 110, 220)
        end
        if Target.owner then
            Target.owner.statusText = message
                .. " " .. tostring(ok and result and result.error or result or "")
        end
        return nil
    end
end

function Target.closePopups()
    if NPCFW_SafehouseStorage and NPCFW_SafehouseStorage.CloseEditorPopups then
        NPCFW_SafehouseStorage.CloseEditorPopups()
    end
    if getPlayerContextMenu then
        local context = getPlayerContextMenu(0)
        if context and context.closeAll then context:closeAll() end
    end
end

function Target.finish()
    Target.closePopups()
    local owner = Target.owner
    Target.id, Target.name, Target.owner = nil, nil, nil
    if owner then
        owner:refresh()
        owner:setVisible(true)
        owner:bringToTop()
    end
end

Events.OnMainMenuEnter.Add(function()
    Target.id, Target.name, Target.owner = nil, nil, nil
end)
