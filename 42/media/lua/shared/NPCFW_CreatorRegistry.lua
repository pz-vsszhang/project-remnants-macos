NPCFW_CreatorRegistry = NPCFW_CreatorRegistry or { addons = {}, newWorld = false }

function NPCFW_CreatorRegistry.register(id)
    for _, existing in ipairs(NPCFW_CreatorRegistry.addons) do
        if existing == id then return end
    end
    table.insert(NPCFW_CreatorRegistry.addons, id)
end

Events.OnInitGlobalModData.Add(function(newWorld)
    NPCFW_CreatorRegistry.newWorld = newWorld == true
    NPCFW_CreatorRegistry.pending = true
end)
