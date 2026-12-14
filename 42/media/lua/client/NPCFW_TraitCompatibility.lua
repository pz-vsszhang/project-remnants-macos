-- Compatibility initialization for traits registered by other Build 42 mods.
-- The Java layer handles namespaced IDs, save/load, recipes, XP, and modData.
-- This file supplies the per-character defaults that More Traits normally
-- creates only from OnCreatePlayer (an event unsafe to replay for fake players).

if HaloTextHelper and not HaloTextHelper.NPCFWLegacyAddText then
    local addText = HaloTextHelper.addText
    HaloTextHelper.NPCFWLegacyAddText = true
    HaloTextHelper.addText = function(player, text, separator, ...)
        if separator ~= nil and type(separator) ~= "string" then
            return addText(player, text, "", separator, ...)
        end
        if separator == nil then return addText(player, text) end
        return addText(player, text, separator, ...)
    end
end

local function hasTraitNamespace(character, namespace)
    if npcfwHasTraitNamespace then
        local ok, result = pcall(npcfwHasTraitNamespace, character, namespace)
        if ok then return result == true end
    end
    if not character or not character.getCharacterTraits then return false end
    local ok, known = pcall(function()
        return character:getCharacterTraits():getKnownTraits()
    end)
    if not ok or not known then return false end

    for i = 0, known:size() - 1 do
        local trait = known:get(i)
        local okId, id = pcall(function()
            return trait and tostring(trait) or ""
        end)
        if okId and string.sub(id, 1, #namespace) == namespace then return true end
    end
    return false
end

local moreTraitsDefaults = {
    secondwinddisabled = false,
    secondwindrecoveredfatigue = false,
    secondwindcooldown = 0,
    bToadTraitDepressed = false,
    indefatigablecooldown = 0,
    indefatigablecuredinfection = false,
    indefatigabledisabled = false,
    bindefatigable = false,
    IndefatigableHasBeenDraggedDown = false,
    bSatedDrink = true,
    iHoursSinceDrink = 0,
    iTimesCannibal = 0,
    fPreviousHealthFromFoodTimer = 1000,
    bWasInfected = false,
    iHardyEndurance = 5,
    iHardyMaxEndurance = 5,
    iHardyInterval = 1000,
    iWithdrawalCooldown = 24,
    iParanoiaCooldown = 10,
    SuperImmuneRecovery = 0,
    SuperImmuneActive = false,
    SuperImmuneMinutesPassed = 0,
    SuperImmuneTextSaid = false,
    SuperImmuneHealedOnce = false,
    SuperImmuneMinutesWellFed = 0,
    SuperImmuneAbsoluteWellFedAmount = 0,
    SuperImmuneInfections = 0,
    SuperImmuneLethal = false,
    MotionActive = false,
    HasSlept = false,
    FatigueWhenSleeping = 0,
    NeckHadPain = false,
    ContainerTraitIllegal = false,
    ContainerTraitPlayerCurrentPositionX = 0,
    ContainerTraitPlayerCurrentPositionY = 0,
    AlbinoTimeSpentOutside = 0,
    isMTAlcoholismInitialized = false,
    iBouncercooldown = 0,
    bisInfected = false,
    bisAlbinoOutside = false,
    bWasJustSprinting = false,
    UnwaveringInjurySpeedChanged = false,
    OldCalories = 810,
    IngenuitiveActivated = false,
    EvasivePlayerInfected = false,
    isSleeping = false,
    QuickRestActive = false,
    QuickRestEndurance = -1,
    QuickRestFinished = false,
    AntiGunProcessing = false,
}

local function initializeMoreTraits(character, newlyCreated)
    local moreTraitsLoaded = ToadTraitsRegistries ~= nil
        or MTModVersion ~= nil
        or hasTraitNamespace(character, "ToadTraits:")
    if not moreTraitsLoaded and not MTDInitializeData then return end
    local data = character:getModData()
    if not data then return end

    if data.MTModVersion == nil then data.MTModVersion = MTModVersion or 42.17 end
    for key, value in pairs(moreTraitsDefaults) do
        if data[key] == nil then data[key] = value end
    end
    if data.InjuredBodyList == nil then data.InjuredBodyList = {} end
    if data.TraitInjuredBodyList == nil then data.TraitInjuredBodyList = {} end

    -- Use More Traits' own private OnCreatePlayer/OnNewGame closures exactly
    -- once. Java scopes their globals to this NPC and keeps Dynamic's event
    -- registration global rather than duplicating it once per NPC.
    if moreTraitsLoaded and data.NPCFWMoreTraitsBridgeVersion ~= 2 then
        data.NPCFWMoreTraitsBridgeVersion = 2
        local applyStartingEffects = newlyCreated == true
            and data.NPCFWMoreTraitsInitialized ~= true
        if npcfwInitializeMoreTraitsCharacter then
            pcall(npcfwInitializeMoreTraitsCharacter,
                character, applyStartingEffects)
        end
    end

    if MTDInitializeData and data.MoreTraitsDynamic == nil then
        pcall(MTDInitializeData, -1, character)
    end
    data.NPCFWMoreTraitsInitialized = true
end

local function initializeSomewhatTraits(character, newlyCreated)
    if not hasTraitNamespace(character, "SWTraits:") then return end
    local data = character:getModData()
    if not data or data.NPCFWSomewhatTraitsInitialized == true then return end

    if npcfwInitializeSomewhatTraitsCharacter then
        pcall(npcfwInitializeSomewhatTraitsCharacter,
            character, newlyCreated == true)
    end
    data.NPCFWSomewhatTraitsInitialized = true
end

local function onTraitsApplied(character, newlyCreated)
    if not character then return end
    pcall(initializeMoreTraits, character, newlyCreated)
    pcall(initializeSomewhatTraits, character, newlyCreated)
end

local hookInstalled = false
local bridgeHooksInstalled = false
local somewhatBridgeHooksInstalled = false

local function moreTraitsPlayerUpdate(player)
    if npcfwMoreTraitsPlayerUpdate then
        npcfwMoreTraitsPlayerUpdate(player)
    end
end

local function moreTraitsEveryOneMinute()
    if npcfwMoreTraitsPeriodic then
        npcfwMoreTraitsPeriodic("EveryOneMinute")
    end
end

local function moreTraitsEveryTenMinutes()
    if npcfwMoreTraitsPeriodic then
        npcfwMoreTraitsPeriodic("EveryTenMinutes")
    end
end

local function moreTraitsEveryHours()
    if npcfwMoreTraitsPeriodic then
        npcfwMoreTraitsPeriodic("EveryHours")
    end
end

local function moreTraitsWeaponHit(actor, target, weapon, damage)
    if npcfwMoreTraitsWeaponHit then
        npcfwMoreTraitsWeaponHit(actor, target, weapon, damage or 0)
    end
end

local function moreTraitsZombieDead(zombie)
    if npcfwMoreTraitsZombieDead then
        npcfwMoreTraitsZombieDead(zombie)
    end
end

local function somewhatTraitsPlayerUpdate(player)
    if npcfwSomewhatTraitsPlayerUpdate then
        npcfwSomewhatTraitsPlayerUpdate(player)
    end
end

local function somewhatTraitsStateChange(actor, currentState, previousState)
    if npcfwSomewhatTraitsStateChange then
        npcfwSomewhatTraitsStateChange(actor, currentState, previousState)
    end
end

local function installHookWhenFrameworkIsReady()
    if hookInstalled or not Events or not Events.OnNPCTraitsApplied then return end

    local bridgeInstalled = false
    if npcfwInstallMoreTraitsCompatibility then
        local ok, result = pcall(npcfwInstallMoreTraitsCompatibility)
        bridgeInstalled = ok and result == true
    end
    if bridgeInstalled and not bridgeHooksInstalled then
        Events.OnPlayerUpdate.Add(moreTraitsPlayerUpdate)
        Events.EveryOneMinute.Add(moreTraitsEveryOneMinute)
        Events.EveryTenMinutes.Add(moreTraitsEveryTenMinutes)
        Events.EveryHours.Add(moreTraitsEveryHours)
        Events.OnWeaponHitCharacter.Add(moreTraitsWeaponHit)
        Events.OnZombieDead.Add(moreTraitsZombieDead)
        bridgeHooksInstalled = true
    end


    local somewhatBridgeInstalled = false
    if npcfwInstallSomewhatTraitsCompatibility then
        local ok, result = pcall(npcfwInstallSomewhatTraitsCompatibility)
        somewhatBridgeInstalled = ok and result == true
    end
    if somewhatBridgeInstalled and not somewhatBridgeHooksInstalled then
        Events.OnPlayerUpdate.Add(somewhatTraitsPlayerUpdate)
        Events.OnAIStateChange.Add(somewhatTraitsStateChange)
        somewhatBridgeHooksInstalled = true
    end

    Events.OnNPCTraitsApplied.Add(onTraitsApplied)
    hookInstalled = true
    if Events.OnTick then Events.OnTick.Remove(installHookWhenFrameworkIsReady) end

    -- The Java bridge is injected a few seconds after client Lua loads. Refresh
    -- NPCs restored during that small window so they receive the same setup.
    if npcfwRefreshTraitCompatibility then
        pcall(npcfwRefreshTraitCompatibility)
    end
end

installHookWhenFrameworkIsReady()
if not hookInstalled and Events and Events.OnTick then
    Events.OnTick.Add(installHookWhenFrameworkIsReady)
end
