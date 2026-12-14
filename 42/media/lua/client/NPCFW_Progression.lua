-- Progression fixes for framework-controlled party bodies.

local mediaCooldowns = {}

local MEDIA_XP_CODES = {
    SPR = { perk = Perks.Sprinting, name = "IGUI_perks_Sprinting" },
    LFT = { perk = Perks.Lightfoot, name = "IGUI_perks_Lightfooted" },
    NIM = { perk = Perks.Nimble, name = "IGUI_perks_Nimble" },
    SNE = { perk = Perks.Sneak, name = "IGUI_perks_Sneaking" },
    BAA = { perk = Perks.Axe, name = "IGUI_perks_Axe" },
    BUA = { perk = Perks.Blunt, name = "IGUI_perks_Blunt" },
    CRP = { perk = Perks.Woodwork, name = "IGUI_perks_Carpentry" },
    COO = { perk = Perks.Cooking, name = "IGUI_perks_Cooking" },
    FRM = { perk = Perks.Farming, name = "IGUI_perks_Farming" },
    DOC = { perk = Perks.Doctor, name = "IGUI_perks_Doctor" },
    ELC = { perk = Perks.Electricity, name = "IGUI_perks_Electricity" },
    MTL = { perk = Perks.MetalWelding, name = "IGUI_perks_MetalWelding" },
    FKN = { perk = Perks.FlintKnapping, name = "IGUI_perks_FlintKnapping" },
    CRV = { perk = Perks.Carving, name = "IGUI_perks_Carving" },
    AIM = { perk = Perks.Aiming, name = "IGUI_perks_Aiming" },
    REL = { perk = Perks.Reloading, name = "IGUI_perks_Reloading" },
    FIS = { perk = Perks.Fishing, name = "IGUI_perks_Fishing" },
    TRA = { perk = Perks.Trapping, name = "IGUI_perks_Trapping" },
    FOR = { perk = Perks.PlantScavenging, name = "IGUI_perks_Foraging" },
    TAI = { perk = Perks.Tailoring, name = "IGUI_perks_Tailoring" },
    MEC = { perk = Perks.Mechanics, name = "IGUI_perks_Mechanics" },
    CMB = { perk = Perks.Combat, name = "IGUI_perks_Combat" },
    SPE = { perk = Perks.Spear, name = "IGUI_perks_Spear" },
    SBU = { perk = Perks.SmallBlunt, name = "IGUI_perks_SmallBlunt" },
    LBA = { perk = Perks.LongBlade, name = "IGUI_perks_LongBlade" },
    SBA = { perk = Perks.SmallBlade, name = "IGUI_perks_SmallBlade" },
    MAS = { perk = Perks.Masonry, name = "IGUI_perks_Masonry" },
    POT = { perk = Perks.Pottery, name = "IGUI_perks_Pottery" },
    BLA = { perk = Perks.Blacksmith, name = "IGUI_perks_Blacksmith" },
    GLA = { perk = Perks.Glassmaking, name = "IGUI_perks_Glassmaking" },
    HUS = { perk = Perks.Husbandry, name = "IGUI_perks_Husbandry" },
    BUT = { perk = Perks.Butchering, name = "IGUI_perks_Butchering" },
    TRK = { perk = Perks.Tracking, name = "IGUI_perks_Tracking" },
}

local MEDIA_STAT_CODES = {
    ANG = { stat = CharacterStat.ANGER, scale = 0.05 },
    BOR = { stat = CharacterStat.BOREDOM, scale = 5 },
    END = { stat = CharacterStat.ENDURANCE, scale = 0.05 },
    FAT = { stat = CharacterStat.FATIGUE, scale = 0.05 },
    FIT = { stat = CharacterStat.FITNESS, scale = 0.05 },
    HUN = { stat = CharacterStat.HUNGER, scale = 0.05 },
    MOR = { stat = CharacterStat.MORALE, scale = 0.05 },
    STS = { stat = CharacterStat.STRESS, scale = 0.05 },
    PAN = { stat = CharacterStat.PANIC, scale = 5 },
    SAN = { stat = CharacterStat.SANITY, scale = 0.05 },
    SIC = { stat = CharacterStat.SICKNESS, scale = 0.05 },
    PAI = { stat = CharacterStat.PAIN, scale = 0.05 },
    DRU = { stat = CharacterStat.INTOXICATION, scale = 0.05 },
    THI = { stat = CharacterStat.THIRST, scale = 0.05 },
    UHP = { stat = CharacterStat.UNHAPPINESS, scale = 5 },
}

local function isLiving(character)
    if not character then return false end
    local okDead, dead = pcall(function() return character:isDead() end)
    if okDead and dead then return false end
    return true
end

local function shouldHandleCharacter(character)
    if not isLiving(character) then return false end
    if getSpecificPlayer(0) == character then return false end
    if npcfwIsPartyAICharacter then
        local ok, result = pcall(function() return npcfwIsPartyAICharacter(character) end)
        return ok and result == true
    end
    return false
end

local function addUnique(list, seen, character)
    if not shouldHandleCharacter(character) or seen[character] then return end
    seen[character] = true
    table.insert(list, character)
end

local function getPartyAICharacters()
    local result = {}
    local seen = {}

    if npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer then
        local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
        if ok then addUnique(result, seen, original) end
    end

    if NPCFW_PartyUI and NPCFW_PartyUI.GetPartyCharacters then
        local ok, members = pcall(function() return NPCFW_PartyUI.GetPartyCharacters() end)
        if ok and members then
            for _, member in ipairs(members) do
                addUnique(result, seen, member and member.character)
            end
        end
        return result
    end

    if not (npcfwGetNPCMapMarkers and npcfwGetNPC and npcfwGetClassification) then
        return result
    end

    local okMarkers, markers = pcall(function() return npcfwGetNPCMapMarkers() end)
    if not okMarkers or not markers then return result end

    local i = 1
    while true do
        local entry = markers[i]
        if not entry then break end
        local id = entry.npcId
        if id then
            local active = false
            if npcfwGetAssignment then
                local okAssign, assignment = pcall(function() return npcfwGetAssignment(id) end)
                active = okAssign and assignment == "ACTIVE_PARTY"
            else
                local okCls, cls = pcall(function() return npcfwGetClassification(id) end)
                active = okCls and cls == "COMPANION"
            end
            if active then
                local okNpc, npc = pcall(function() return npcfwGetNPC(id) end)
                if okNpc then addUnique(result, seen, npc) end
            end
        end
        i = i + 1
    end

    return result
end

local function splitCodes(str)
    local fields = {}
    if not str then return fields end
    str:gsub("([^,]+)", function(code)
        fields[#fields + 1] = code
    end)
    return fields
end

local function playerInRange(player, x, y, z)
    if x == -1 and y == -1 and z == -1 then return true end
    if math.floor(player:getZ()) ~= math.floor(z) then return false end
    if player:getX() < x - 5 or player:getX() > x + 5 then return false end
    if player:getY() < y - 5 or player:getY() > y + 5 then return false end

    local source = getCell():getGridSquare(x, y, z)
    local square = player:getSquare()
    if source and square and source:isOutside() ~= square:isOutside() then
        return false
    end
    return true
end

local function isDeviceListener(player, x, y, z, device)
    if x ~= -1 or y ~= -1 or z ~= -1 then
        return playerInRange(player, x, y, z)
    end
    if not device then return false end

    local okOwner, owner = pcall(function() return device:getPlayer() end)
    if okOwner and owner then return owner == player end

    local okVehicle, vehicle = pcall(function() return device:getVehicle() end)
    if okVehicle and vehicle then
        local okPlayerVehicle, playerVehicle =
            pcall(function() return player:getVehicle() end)
        return okPlayerVehicle and playerVehicle == vehicle
    end

    local okData, data = pcall(function() return device:getDeviceData() end)
    if okData and data then
        local okParent, parent = pcall(function() return data:getParent() end)
        if okParent and parent and parent ~= device then
            return isDeviceListener(player, x, y, z, parent)
        end
    end
    return false
end

local function cooldownReady(player, code)
    local tbl = mediaCooldowns[player]
    return not tbl or not tbl[code] or tbl[code] <= 0
end

local function setCooldown(player, code)
    mediaCooldowns[player] = mediaCooldowns[player] or {}
    mediaCooldowns[player][code] = 30
end

local function awardMediaXP(player, def, amount)
    if not def or not def.perk or not amount or amount <= 0 then return end
    if SandboxVars and player:getPerkLevel(def.perk) >= SandboxVars.LevelForMediaXPCutoff then
        return
    end

    local oldXp = player:getXp():getXP(def.perk)
    addXp(player, def.perk, 50 * amount)
    local gained = player:getXp():getXP(def.perk) - oldXp

    if gained > 0 and HaloTextHelper then
        HaloTextHelper.addTextWithArrow(player, getText(def.name), "[br/]", true, HaloTextHelper.getGoodColor())
    end
end

local function applyMediaStat(player, def, amount, isSet)
    if not def or not def.stat or not amount then return end
    local stats = player:getStats()
    if not stats then return end
    if isSet then
        stats:set(def.stat, amount)
    else
        stats:add(def.stat, amount * def.scale)
    end
end

local function handleRecipe(player, recipe)
    if not recipe or recipe == "" then return end
    local ok, learned = pcall(function() return player:learnRecipe(recipe) end)
    if not ok or not learned or not HaloTextHelper then return end
    local displayName = recipe
    local index = string.find(recipe, "%.")
    if index then displayName = string.sub(recipe, index + 1, recipe:len()) end
    HaloTextHelper.addGoodText(player,
        getText("IGUI_HaloNote_LearnedRecipe", getRecipeDisplayName(tostring(displayName))))
end

local function handleMediaLineForPlayer(player, guid, interactCodes, x, y, z, device)
    if not shouldHandleCharacter(player) then return end
    if not isDeviceListener(player, x, y, z, device) then return end
    if player:isAsleep() then return end

    if guid and guid ~= "" then
        local okKnown, known = pcall(function() return player:isKnownMediaLine(guid) end)
        if okKnown and known then return end
        pcall(function() player:addKnownMediaLine(guid) end)
    end

    if not interactCodes or interactCodes:len() == 0 then return end
    for _, rawCode in ipairs(splitCodes(interactCodes)) do
        if rawCode:len() > 4 then
            local code = string.sub(rawCode, 1, 3)
            local op = string.sub(rawCode, 4, 4)
            if code == "RCP" then
                handleRecipe(player, string.sub(rawCode, 5, rawCode:len()))
            else
                local amount = tonumber(string.sub(rawCode, 5, rawCode:len()))
                if amount and cooldownReady(player, code) then
                    if op == "-" then amount = amount * -1 end
                    if MEDIA_XP_CODES[code] then
                        awardMediaXP(player, MEDIA_XP_CODES[code], amount)
                        setCooldown(player, code)
                    elseif MEDIA_STAT_CODES[code] then
                        applyMediaStat(player, MEDIA_STAT_CODES[code], amount, op == "=")
                        setCooldown(player, code)
                    end
                end
            end
        end
    end

    local moodles = player:getMoodles()
    if moodles then moodles:Update() end
end

local function onDeviceText(guid, interactCodes, x, y, z, line, device)
    for _, character in ipairs(getPartyAICharacters()) do
        pcall(function()
            handleMediaLineForPlayer(character, guid, interactCodes, x, y, z, device)
        end)
    end
end

local function onTick()
    local multiplier = getGameTime():getMultiplier()
    for player, tbl in pairs(mediaCooldowns) do
        if not isLiving(player) then
            mediaCooldowns[player] = nil
        else
            for code, value in pairs(tbl) do
                if value > 0 then tbl[code] = value - multiplier end
            end
        end
    end
end

Events.OnDeviceText.Add(onDeviceText)
Events.OnTick.Add(onTick)
