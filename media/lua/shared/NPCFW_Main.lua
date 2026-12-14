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
    print("[NPCFW] NPC needs applied: fatigue=" .. tostring(needs.FatigueRate)
        .. " hunger=" .. tostring(needs.HungerRate)
        .. " thirst=" .. tostring(needs.ThirstRate)
        .. " disableBumping=" .. tostring(NPCFW.npcBumpingDisabled))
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
        else
            print("[NPCFW] ERROR: Framework initialization failed.")
        end
    else
        print("[NPCFW] WARNING: Java Agent not detected.")
        print("[NPCFW] Make sure -javaagent:NPCFW.jar is in ProjectZomboid64.json")
    end
end

local function onSave()
    if NPCFW.ready and npcfwSave then
        npcfwSave()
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
Events.OnTick.Add(onTick)
Events.OnPreMapLoad.Add(function()
    if NPCFW.ready and npcfwShutdown then
        npcfwShutdown()
        NPCFW.ready = false
    end
end)

_G.NPCFW = NPCFW
