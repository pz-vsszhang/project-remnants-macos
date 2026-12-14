local NPCFW = {}
NPCFW.ready = false
NPCFW.npcBumpingDisabled = nil

local function applyNPCNeeds()
    local needs = SandboxVars and SandboxVars.ProjectRemnants
    if not needs then return end
    npcfwSetNPCFatigueRate(needs.FatigueRate or 1.0)
    npcfwSetNPCHungerRate(needs.HungerRate or 1.0)
    npcfwSetNPCThirstRate(needs.ThirstRate or 1.0)
    npcfwSetNPCSleepThreshold(needs.SleepThreshold or 0.6)
    npcfwSetNPCAutoSelfCare(needs.AutoSelfCare ~= false)
    NPCFW.npcBumpingDisabled = needs.DisableNPCBumping == true
    npcfwSetNPCBumpingDisabled(NPCFW.npcBumpingDisabled)
    npcfwSetSafehouseAlertRadius(needs.SafehouseAlertRadius or 18.0)
    npcfwConfigureOmni(needs.OmniEnabled == true, needs.HungerRate or 1.0,
        needs.ThirstRate or 1.0, needs.FatigueRate or 1.0)
    print("[NPCFW] NPC needs applied: fatigue=" .. tostring(needs.FatigueRate)
        .. " hunger=" .. tostring(needs.HungerRate)
        .. " thirst=" .. tostring(needs.ThirstRate)
        .. " disableBumping=" .. tostring(NPCFW.npcBumpingDisabled)
        .. " alertRadius=" .. tostring(needs.SafehouseAlertRadius))
end

local function onGameStart()
    if npcfwIsReady and npcfwIsReady() then
        local success = npcfwInit()
        if success then
            applyNPCNeeds()
            NPCFW.ready = true
            
            if npcfwLoad then
                npcfwLoad()
            end
        end
    end
end

local function onSave()
    if NPCFW.ready and npcfwSave then
        npcfwSave()
    end
end

local function onPostSave()
    if NPCFW.ready and npcfwPostSave then
        npcfwPostSave()
    end
end

local function onTick()
    if NPCFW.ready and npcfwTick then
        local needs = SandboxVars and SandboxVars.ProjectRemnants
        local disabled = needs and needs.DisableNPCBumping == true or false
        if disabled ~= NPCFW.npcBumpingDisabled then
            NPCFW.npcBumpingDisabled = disabled
            npcfwSetNPCBumpingDisabled(disabled)
        end
        npcfwTick()
    end
end

local function onGameExit()
    if NPCFW.ready and npcfwShutdown then
        npcfwShutdown()
        NPCFW.ready = false
    end
end

Events.OnGameStart.Add(onGameStart)
Events.OnSave.Add(onSave)
Events.OnPostSave.Add(onPostSave)
Events.OnTick.Add(onTick)
Events.OnPreMapLoad.Add(function()
    if NPCFW.ready and npcfwShutdown then
        npcfwShutdown()
        NPCFW.ready = false
    end
end)

_G.NPCFW = NPCFW
