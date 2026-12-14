local states = setmetatable({}, { __mode = "k" })

local function papaChadPvpDisabled()
    if not PZAPI or not PZAPI.ModOptions then return false end
    local options = PZAPI.ModOptions:getOptions("MilitaryToolKit")
    local option = options and options:getOption("DisablePVP")
    return option and option:getValue() or false
end

local papaChadPlayerUpdate
local function hasOtherNpcGunner(character)
    local vehicle = character and character:getVehicle() or nil
    local gunner = vehicle and vehicle:getCharacter(1) or nil
    return gunner and gunner ~= character
        and npcfwIsNPC and npcfwIsNPC(gunner)
end

local function runPapaChadPlayerUpdate(character)
    if not hasOtherNpcGunner(character) then
        papaChadPlayerUpdate(character)
        return
    end

    -- PapaChad has driver and gunner weapons writing one physical turret.
    -- Keep its projectile updater alive, but do not let driver mouse input
    -- override an NPC occupying the dedicated gunner seat.
    local originalMouseButtonDown = isMouseButtonDown
    isMouseButtonDown = function() return false end
    local ok, errorMessage = pcall(papaChadPlayerUpdate, character)
    isMouseButtonDown = originalMouseButtonDown
    if not ok then
        print("[NPCFW] PapaChad isolated update failed: " .. tostring(errorMessage))
    end
end

local function preparePapaChadProjectiles()
    if npcfwPreparePapaChadProjectiles then
        npcfwPreparePapaChadProjectiles(not papaChadPvpDisabled())
    end
end

local function isolatePapaChadPlayerInput()
    if papaChadPlayerUpdate or type(tankAimSystemPC) ~= "function" then return end
    papaChadPlayerUpdate = tankAimSystemPC
    Events.OnPlayerUpdate.Remove(papaChadPlayerUpdate)
    Events.OnPlayerUpdate.Add(function(character)
        if character == getPlayer() then
            preparePapaChadProjectiles()
            runPapaChadPlayerUpdate(character)
        end
    end)
end

local function installPapaChadCompatibility()
    isolatePapaChadPlayerInput()
    preparePapaChadProjectiles()
end

Events.OnGameStart.Add(installPapaChadCompatibility)
Events.OnCreatePlayer.Add(installPapaChadCompatibility)
Events.OnTick.Add(preparePapaChadProjectiles)
if Events.OnNPCFWReady then Events.OnNPCFWReady.Add(installPapaChadCompatibility) end
isolatePapaChadPlayerInput()

local function shortestAngle(from, to)
    return ((to - from + 540) % 360) - 180
end

local function updateGunnerPose(actor, state, rotation)
    local step = math.floor((rotation + 22.5) / 45) * 45
    if step == 360 then step = 0 end
    local variable = "M2_" .. string.format("%03d", step == 0 and 360 or step) .. "Anim"
    if state.poseActor == actor and state.lastPoseStep == step
            and actor:getVariableBoolean(variable) then return end

    state.poseActor, state.lastPoseStep = actor, step
    actor:setSneaking(true)
    actor:setVariable("M2_idle", "false")
    for angle = 0, 315, 45 do
        local name = "M2_" .. string.format("%03d", angle == 0 and 360 or angle) .. "Anim"
        actor:setVariable(name, angle == step and "true" or "false")
    end
end

local function itemType(item)
    return item and ((item.getFullType and item:getFullType())
        or (item.getType and item:getType()))
end

local function findLoadedMagazine(container, fullType)
    if not container or not fullType then return nil end
    local items = container:getItems()
    for i = 0, items:size() - 1 do
        local item = items:get(i)
        if itemType(item) == fullType and item.getCurrentAmmoCount
                and item:getCurrentAmmoCount() > 0 then
            return item
        end
    end
    return nil
end

local function weaponReady(container, weapon)
    if not container then return false end
    if weapon.hasBox then
        return findLoadedMagazine(container, weapon.clipItem) ~= nil
    end
    return (weapon.requiredItem and container:containsType(weapon.requiredItem))
        or (weapon.requiredItemHE and container:containsType(weapon.requiredItemHE))
end

function NPCFW_PapaChadChooseWeapon(actor, wantCoax)
    local vehicle = actor and actor:getVehicle() or nil
    if not vehicle or type(weaponConfig) ~= "table" then return nil end
    local seat = vehicle:getSeat(actor)
    local seatName = seat == 0 and "SeatFrontLeft"
        or seat == 1 and "SeatGunner" or nil
    if not seatName then return nil end

    local best
    for _, weapon in pairs(weaponConfig) do
        if (weapon.coax == true) == (wantCoax == true)
                and weapon.requiredSeat == seatName
                and weapon.requiredPart
                and vehicle:getPartById(weapon.requiredPart)
                and (not best or tostring(weapon.requiredPart)
                    < tostring(best.requiredPart)) then
            best = weapon
        end
    end
    return best
end

local function reload(actor, vehicle, weapon, state, now)
    if now < (state.nextReloadAt or 0) then return end
    state.nextReloadAt = now + 1000
    if not ReloadTurretAction or not ISTimedActionQueue then return end

    local weaponPart = vehicle:getPartById(weapon.requiredPart)
    local storagePart = vehicle:getPartById("AmmoStor")
    local weaponInv = weaponPart and weaponPart:getItemContainer()
    local storageInv = storagePart and storagePart:getItemContainer()
    if not weaponInv or not storageInv then return end

    local ammo
    if weapon.hasBox then
        ammo = findLoadedMagazine(storageInv, weapon.clipItem)
        local empty = weaponInv:FindAndReturn(weapon.clipItem)
        if empty and empty.getCurrentAmmoCount and empty:getCurrentAmmoCount() <= 0 then
            weaponInv:Remove(empty)
            storageInv:AddItem(empty)
        end
    else
        if not weapon.coax and weapon.requiredItemHE then
            ammo = storageInv:FindAndReturn(weapon.requiredItemHE)
        end
        if not ammo and weapon.requiredItem then
            ammo = storageInv:FindAndReturn(weapon.requiredItem)
        end
        if not ammo and weapon.requiredItemHE then
            ammo = storageInv:FindAndReturn(weapon.requiredItemHE)
        end
    end
    if ammo then
        ISTimedActionQueue.add(ReloadTurretAction:new(
            actor, storageInv, weaponInv, ammo, 90))
    end
end

function NPCFW_PapaChadTurretPrepare(actor, target, weapon)
    if not actor or not target or not weapon or not turretAngles
            or not calculateVehicleRotation then return false end
    local vehicle = actor:getVehicle()
    local turret = vehicle and vehicle:getPartById("Turrent")
    if not vehicle or not turret then return false end
    local seat = vehicle:getSeat(actor)
    local seatName = seat == 0 and "SeatFrontLeft"
        or seat == 1 and "SeatGunner" or nil
    if weapon.requiredSeat ~= seatName then return false end

    local actions = actor:getCharacterActions()
    if actions and not actions:isEmpty() then return false end

    local now = getTimeInMillis()
    local state = states[vehicle]
    if not state then
        local md = vehicle:getModData()
        local saved = md and tonumber(md.turretAnimID)
        state = {
            rotation = saved and ((saved - 2 + 360) % 360) or 0,
            updatedAt = now,
            lastAnim = saved,
        }
        states[vehicle] = state
    end

    local dx, dy = target:getX() - actor:getX(), target:getY() - actor:getY()
    if dx * dx + dy * dy < 0.01 then return false end
    local worldTarget = (math.deg(math.atan2(dy, dx)) + 360) % 360
    local body = calculateVehicleRotation(
        vehicle:getAngleX(), vehicle:getAngleY(), vehicle:getAngleZ())
    local relativeTarget = (body - worldTarget + 720) % 360
    if weapon.angleConst then
        local signed = ((relativeTarget + 540) % 360) - 180
        signed = math.max(-weapon.angleValue, math.min(weapon.angleValue, signed))
        relativeTarget = (signed + 360) % 360
    end

    local dt = math.min(0.1, math.max(0, (now - state.updatedAt) * 0.001))
    state.updatedAt = now
    local speed = weapon.rotationTime and weapon.rotationTime > 0
        and 360 / weapon.rotationTime or 0
    local diff = shortestAngle(state.rotation, relativeTarget)
    local step = speed * dt
    if math.abs(diff) <= step then
        state.rotation = relativeTarget
    elseif step > 0 then
        state.rotation = (state.rotation + (diff < 0 and -step or step) + 360) % 360
    end

    updateGunnerPose(actor, state, state.rotation)

    local anim = math.floor(math.floor(state.rotation + 0.5) / 2) * 2 + 2
    if anim > 360 then anim = 2 elseif anim < 2 then anim = 360 end
    if anim ~= state.lastAnim then
        local formatted = string.format("%03d", anim)
        vehicle:playPartAnim(turret, formatted)
        vehicle:getModData().turretAnimID = formatted
        sendClientCommand("turret_sync", "syncAnim", {
            vehicleID = vehicle:getId(), animID = formatted,
        })
        state.lastAnim = anim
    end

    local worldActual = (body - state.rotation + 720) % 360
    turretAngles[vehicle:getId()] = worldActual
    if not weaponReady(vehicle:getPartById(weapon.requiredPart):getItemContainer(), weapon) then
        reload(actor, vehicle, weapon, state, now)
        return false
    end
    return math.abs(shortestAngle(worldActual, worldTarget)) <= 2.5
end
