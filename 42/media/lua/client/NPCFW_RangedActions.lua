require "TimedActions/ISTimedActionQueue"
require "TimedActions/ISQueueActionsAction"
require "TimedActions/ISEjectMagazine"
require "TimedActions/ISInsertMagazine"
require "TimedActions/ISLoadBulletsInMagazine"
require "TimedActions/ISRackFirearm"
require "TimedActions/ISReloadWeaponAction"
require "TimedActions/ISEquipWeaponAction"
require "Hotbar/ISHotbar"
require "ISUI/ISInventoryPaneContextMenu"
require "Entity/ISEntityUI"
require "Entity/TimedActions/ISHandcraftAction"

NPCFW_RangedActions = NPCFW_RangedActions or {}

local Actions = NPCFW_RangedActions

if ISReloadWeaponAction and ISReloadWeaponAction.setReloadSpeed and not ISReloadWeaponAction.NPCFWReloadSpeedOriginal then
    local nativeReloadSpeed = ISReloadWeaponAction.setReloadSpeed
    ISReloadWeaponAction.NPCFWReloadSpeedOriginal = nativeReloadSpeed
    ISReloadWeaponAction.setReloadSpeed = function(character, rack)
        local managed = character and ((npcfwIsManagedRuntimeNPC and npcfwIsManagedRuntimeNPC(character))
            or (npcfwIsNPC and npcfwIsNPC(character)))
        if not managed then return nativeReloadSpeed(character, rack) end
        local gun = character:getPrimaryHandItem()
        if not gun then return nativeReloadSpeed(character, rack) end
        local strap = character:getWornItem(ItemBodyLocation.AMMO_STRAP)
        local fast = character:hasEquippedTag(ItemTag.RELOAD_FAST_SHELLS)
            or character:hasEquippedTag(ItemTag.RELOAD_FAST_BULLETS)
            or character:hasEquippedTag(ItemTag.RELOAD_FAST_MAGAZINES)
            or character:hasWornTag(ItemTag.RELOAD_FAST_MAGAZINES)
        if not fast and not (strap and strap:getClothingItem()) then return nativeReloadSpeed(character, rack) end
        if instanceof(gun, "HandWeapon") then
            local shell = gun:getAmmoType() == AmmoType.SHOTGUN_SHELLS
            local magazine = not shell and gun:getMagazineType()
            local matching = shell and (character:hasEquippedTag(ItemTag.RELOAD_FAST_SHELLS)
                    or character:hasWornTag(ItemTag.RELOAD_FAST_SHELLS))
                or not shell and not magazine and (character:hasEquippedTag(ItemTag.RELOAD_FAST_BULLETS)
                    or character:hasWornTag(ItemTag.RELOAD_FAST_BULLETS))
            if strap or magazine or matching then return nativeReloadSpeed(character, rack) end
        end
        -- 42.22 reads a missing strap or a firearm-only method on these inputs.
        local speed = 0.8 + character:getPerkLevel(Perks.Reloading) * (rack and 0.04 or 0.10)
        if not rack then speed = speed - character:getMoodles():getMoodleLevel(MoodleType.PANIC) * 0.05 end
        local vehicle = character:getVehicle()
        if vehicle and vehicle:getDriver() == character then speed = speed * 0.8 end
        character:setVariable("ReloadSpeed", speed)
    end
end

local recoveryStates = setmetatable({}, { __mode = "k" })
local recoveryScope
local withRecoveryScope
local STATUS_FIRED = "fired"

local STATUS_QUEUED = "queued"
local STATUS_UNPACKING = "unpacking"
local STATUS_BUSY = "busy"
local STATUS_CANNOT_SHOOT = "cannotShoot"
local STATUS_NO_AMMO = "noAmmo"
local STATUS_INVALID = "invalid"
local STATUS_READY = "ready"
local STATUS_BLOCKED_BUSY_ATTACK = "blockedAttackStarted"
local STATUS_BLOCKED_UNAUTHORIZED = "blockedUnauthorized"
local STATUS_BLOCKED_HAND_COMBAT = "blockedHandCombat"
local STATUS_BLOCKED_WEAPON_READY = "blockedWeaponReady"
local STATUS_BLOCKED_NOT_ACCEPTED = "blockedNotAccepted"
local STATUS_ALREADY_FULL = "already_full"
local STATUS_FAILED = "failed"
local STATUS_JAMMED = "jammed"
local STATUS_NO_MAGAZINES = "no_magazines"
local STATUS_NO_WEAPON = "no_weapon"
local STATUS_NOT_RANGED = "not_ranged"

local function getWeapon(character, weapon)
    if weapon then return weapon end
    if not character then return nil end
    return character:getPrimaryHandItem()
end

local function validate(character, weapon)
    if not character or not weapon then return false end
    local deadOk, dead = pcall(function() return character:isDead() end)
    if deadOk and dead then return false end
    if character:getPrimaryHandItem() ~= weapon then return false end
    local rangedOk, ranged = pcall(function() return weapon:isRanged() end)
    if not rangedOk or not ranged then return false end
    return true
end

local function getQueue(character)
    if not character or not ISTimedActionQueue then return nil end
    return ISTimedActionQueue.getTimedActionQueue(character)
end

local function queueLength(character)
    local queue = getQueue(character)
    if not queue or not queue.queue then return 0 end
    return #queue.queue
end

local function hasQueuedAction(character, actionType)
    local queue = getQueue(character)
    return queue and queue.indexOfType and queue:indexOfType(actionType) > -1
end

local function ammoKey(ammoType)
    if not ammoType then return nil end
    return ammoType:getItemKey()
end

local function inventoryAmmoCount(character, itemKey)
    if not character or not itemKey then return 0 end
    local inv = character:getInventory()
    if not inv then return 0 end
    return inv:getItemCountRecurse(itemKey)
end

local magazineProfiles
local magazineProfilesChecked = false

local function compatibleMagazine(character, weapon)
    if not magazineProfilesChecked then
        magazineProfilesChecked = true
        local ok, module = pcall(require, "WeaponSystems/Utils/Magazine")
        if ok and type(module) == "table" then magazineProfiles = module end
    end
    if magazineProfiles
            and magazineProfiles.GetProfileForGun
            and magazineProfiles.getBestMagazineForGun
            and magazineProfiles.GetProfileForGun(weapon) then
        return magazineProfiles.getBestMagazineForGun(character, weapon)
    end
    return weapon:getBestMagazine(character)
end

local function compatibleAmmoBox(character, weapon)
    local inventory = character and character:getInventory()
    local boxType = weapon and weapon:getAmmoBox()
    if not inventory or not boxType or tostring(boxType) == "" then return nil end
    local boxes = inventory:getAllEvalRecurse(function(item)
        return item and tostring(item:getFullType()) == tostring(boxType)
    end)
    return boxes and boxes:size() > 0 and boxes:get(0) or nil
end

local function hasDirectReloadSupply(character, weapon)
    local inv = character and character:getInventory()
    if not inv or not weapon then return false end

    local magazineType = weapon:getMagazineType()
    if magazineType then
        local magazine = compatibleMagazine(character, weapon)
        if magazine then
            if magazine:getCurrentAmmoCount() > 0 then return true end
            if inventoryAmmoCount(character, ammoKey(magazine:getAmmoType())) > 0 then return true end
        end

        if weapon:isContainsClip()
                and inventoryAmmoCount(character, ammoKey(weapon:getAmmoType())) > 0 then
            return true
        end

        return false
    end

    if weapon:isJammed() then return false end
    return inventoryAmmoCount(character, ammoKey(weapon:getAmmoType())) > 0
end

local function hasReloadSupply(character, weapon)
    if hasDirectReloadSupply(character, weapon) then return true end
    if weapon:getMagazineType()
            and not weapon:isContainsClip()
            and not compatibleMagazine(character, weapon) then
        return false
    end
    return compatibleAmmoBox(character, weapon) ~= nil
end

local function collectCraftContainers(container, result, depth)
    if not container or depth > 4 then return end
    result:add(container)
    local items = container:getItems()
    if not items then return end
    for index = 0, items:size() - 1 do
        local item = items:get(index)
        if item and instanceof(item, "InventoryContainer") then
            collectCraftContainers(item:getInventory(), result, depth + 1)
        end
    end
end

local function finishOpeningAmmo(state)
    if not state then return end
    if state.logic then state.logic:stopCraftAction() end
    if state.recovery and state.recovery.cancelled then return end
    if validate(state.character, state.weapon)
            and ISReloadWeaponAction and ISReloadWeaponAction.BeginAutomaticReload then
        if state.recovery then
            local previous = state.recovery.building
            state.recovery.building = true
            local ok, failure = pcall(withRecoveryScope, state.recovery, ISReloadWeaponAction.BeginAutomaticReload, state.character, state.weapon)
            state.recovery.building = previous
            if not ok then error(failure) end
        else
            ISReloadWeaponAction.BeginAutomaticReload(state.character, state.weapon)
        end
    end
end

local function queueOpenAmmoBox(character, weapon)
    local box = compatibleAmmoBox(character, weapon)
    local recipeName = box and box:getDoubleClickRecipe()
    local recipe = recipeName and getScriptManager():getCraftRecipe(recipeName)
    if not recipe or not ISEntityUI or not HandcraftLogic then return false end

    local containers = ArrayList.new()
    collectCraftContainers(character:getInventory(), containers, 0)
    local logic = HandcraftLogic.new(character, nil, nil)
    logic:setIsoObject(logic:findCraftSurface(character, 2))
    logic:setContainers(containers)
    logic:setRecipeFromContextClick(recipe, box)
    if not logic:canPerformCurrentRecipe() then return false end

    local action = ISEntityUI.HandcraftStart(character, logic, false, true, 0)
    if not action or action.ignoreAction then return false end
    action.stopOnWalk = false
    action.stopOnRun = false
    action.stopOnAim = false
    action:setOnComplete(finishOpeningAmmo, {
        logic = logic,
        character = character,
        weapon = weapon,
        recovery = recoveryScope,
    })
    logic:startCraftAction(action)
    return true
end

local function beginAutomaticReload(character, weapon)
    if not hasDirectReloadSupply(character, weapon) then
        return queueOpenAmmoBox(character, weapon) and STATUS_QUEUED or STATUS_NO_AMMO
    end
    local before = queueLength(character)
    ISReloadWeaponAction.BeginAutomaticReload(character, weapon)
    local after = queueLength(character)
    if after > before then return STATUS_QUEUED end
    if after > 0 then return STATUS_BUSY end
    return STATUS_NO_AMMO
end

local function canShoot(character, weapon)
    if ISReloadWeaponAction and ISReloadWeaponAction.canShoot then
        return ISReloadWeaponAction.canShoot(character, weapon)
    end

    if weapon:isSelectFire() and weapon:getFireMode() == "Safe" then return false end
    if character:isUnlimitedAmmo() then return true end
    if weapon:isJammed() then return false end
    if weapon:haveChamber() and not weapon:isRoundChambered() then return false end
    if not weapon:haveChamber() and weapon:getCurrentAmmoCount() <= 0 then return false end
    return true
end

local function emptyForShot(character, weapon)
    if character:isUnlimitedAmmo() then return false end
    if weapon:haveChamber() then
        return not weapon:isRoundChambered()
                and weapon:getCurrentAmmoCount() < math.max(1, weapon:getAmmoPerShoot())
    end
    return weapon:getCurrentAmmoCount() < math.max(1, weapon:getAmmoPerShoot())
end

local function authorizeAttack(character)
    pcall(function()
        character:setAuthorizeMeleeAction(true)
    end)
    pcall(function()
        character:setAuthorizedHandToHandAction(true)
    end)
end

local function boolMethod(character, methodName, fallback)
    if not character then return fallback end
    local ok, value
    if methodName == "isAttackStarted" then
        ok, value = pcall(function() return character:isAttackStarted() end)
    elseif methodName == "isPerformingAttackAnimation" then
        ok, value = pcall(function() return character:isPerformingAttackAnimation() end)
    elseif methodName == "isAuthorizeMeleeAction" then
        ok, value = pcall(function() return character:isAuthorizeMeleeAction() end)
    elseif methodName == "isAuthorizedHandToHandAction" then
        ok, value = pcall(function() return character:isAuthorizedHandToHandAction() end)
    elseif methodName == "canPerformHandToHandCombat" then
        ok, value = pcall(function() return character:canPerformHandToHandCombat() end)
    elseif methodName == "isWeaponReady" then
        ok, value = pcall(function() return character:isWeaponReady() end)
    elseif methodName == "isInitiateAttack" then
        ok, value = pcall(function() return character:isInitiateAttack() end)
    else
        return fallback
    end
    if not ok or value == nil then return fallback end
    return value == true
end

local function isAttackBusy(character)
    return boolMethod(character, "isAttackStarted", false)
            or boolMethod(character, "isPerformingAttackAnimation", false)
end

local function canEnterVanillaAttack(character)
    if boolMethod(character, "isAttackStarted", false) then
        return false, STATUS_BLOCKED_BUSY_ATTACK
    end
    if not boolMethod(character, "isAuthorizeMeleeAction", true) then
        return false, STATUS_BLOCKED_UNAUTHORIZED
    end
    if not boolMethod(character, "isAuthorizedHandToHandAction", true) then
        return false, STATUS_BLOCKED_UNAUTHORIZED
    end
    if not boolMethod(character, "canPerformHandToHandCombat", true) then
        return false, STATUS_BLOCKED_HAND_COMBAT
    end
    if not boolMethod(character, "isWeaponReady", true) then
        return false, STATUS_BLOCKED_WEAPON_READY
    end
    return true, nil
end

function Actions.requestReload(character, weapon)
    weapon = getWeapon(character, weapon)
    if not validate(character, weapon) then return STATUS_INVALID end
    if canShoot(character, weapon) then return STATUS_CANNOT_SHOOT end
    if not ISReloadWeaponAction or not ISReloadWeaponAction.BeginAutomaticReload then
        return STATUS_INVALID
    end
    if queueLength(character) > 0 then return STATUS_BUSY end
    return beginAutomaticReload(character, weapon)
end

function Actions.requestTacticalReload(character, weapon)
    weapon = getWeapon(character, weapon)
    if not validate(character, weapon) then return STATUS_INVALID end
    if not ISReloadWeaponAction or not ISReloadWeaponAction.BeginAutomaticReload then
        return STATUS_INVALID
    end
    if queueLength(character) > 0 then return STATUS_BUSY end
    return beginAutomaticReload(character, weapon)
end

local function activePartyCommand(character)
    if not character or not npcfwGetPartyCommand then return "none" end
    local ok, command = pcall(npcfwGetPartyCommand, character)
    return ok and tostring(command or "none") or "none"
end

local function magazineMatches(magazine, wanted, selected)
    if selected and selected ~= "" and not selected:find(";" .. tostring(magazine:getID()) .. ";", 1, true) then return false end
    if not wanted or wanted == "" then return true end
    local fullType = tostring(magazine:getFullType())
    local shortType = fullType:match("^[^%.]+%.(.+)$") or fullType
    return wanted == fullType or wanted == shortType or wanted == tostring(magazine:getName())
end

local function carriedMagazinePlan(character, wanted, selected)
    local inventory = character and character:getInventory() or nil
    if not inventory then return {}, {}, 0, 0, {} end

    local magazines = inventory:getAllEvalRecurse(function(item)
        return item and not instanceof(item, "HandWeapon")
            and item:getMaxAmmo() > 0 and item:getAmmoType() ~= nil
            and magazineMatches(item, wanted, selected)
    end)
    local candidates = {}
    for index = 0, magazines:size() - 1 do
        local magazine = magazines:get(index)
        table.insert(candidates, {
            item = magazine,
            current = math.max(0, magazine:getCurrentAmmoCount()),
            maximum = math.max(0, magazine:getMaxAmmo()),
            ammoKey = ammoKey(magazine:getAmmoType()),
        })
    end

    -- fullest first bc scarce ammo should leave as many usable mags as possible.
    table.sort(candidates, function(left, right)
        if left.ammoKey ~= right.ammoKey then
            return tostring(left.ammoKey) < tostring(right.ammoKey)
        end
        if left.current ~= right.current then return left.current > right.current end
        return left.item:getID() < right.item:getID()
    end)

    local plan = {}
    local ammoRequests = {}
    local ammoRemaining = {}
    local incomplete = 0
    for _, candidate in ipairs(candidates) do
        local missing = math.max(0, candidate.maximum - candidate.current)
        if missing > 0 then
            incomplete = incomplete + 1
            local key = candidate.ammoKey
            if key and ammoRemaining[key] == nil then
                ammoRemaining[key] = inventoryAmmoCount(character, key)
            end
            local available = key and math.max(0, ammoRemaining[key] or 0) or 0
            local rounds = math.min(missing, available)
            if rounds > 0 then
                table.insert(plan, {
                    magazine = candidate.item,
                    rounds = rounds,
                })
                ammoRemaining[key] = available - rounds
                ammoRequests[key] = (ammoRequests[key] or 0) + rounds
            end
        end
    end
    return plan, ammoRequests, #candidates, incomplete, candidates
end

local function equippedWeaponReloadStatus(character)
    local weapon = getWeapon(character)
    if not weapon then return STATUS_NO_WEAPON end
    local rangedOk, ranged = pcall(function() return weapon:isRanged() end)
    if not rangedOk or not ranged then return STATUS_NOT_RANGED end
    if weapon:isJammed() then return STATUS_JAMMED end
    if weapon:getCurrentAmmoCount() >= weapon:getMaxAmmo() then
        return STATUS_ALREADY_FULL, weapon
    end

    if weapon:getMagazineType() then
        local magazine = compatibleMagazine(character, weapon)
        if magazine and magazine:getCurrentAmmoCount() > weapon:getCurrentAmmoCount() then
            return STATUS_READY, weapon
        end
        if not weapon:isContainsClip() and not magazine then
            return STATUS_NO_MAGAZINES
        end
        local loose = inventoryAmmoCount(character, ammoKey(weapon:getAmmoType()))
        if loose <= 0 and not compatibleAmmoBox(character, weapon) then
            return STATUS_NO_AMMO
        end
        return STATUS_READY, weapon
    end

    return hasReloadSupply(character, weapon)
        and STATUS_READY or STATUS_NO_AMMO, weapon
end

local function assessPartyReload(character)
    if not character then return STATUS_FAILED end
    local deadOk, dead = pcall(function() return character:isDead() end)
    if deadOk and dead then return STATUS_FAILED end
    if queueLength(character) > 0 and activePartyCommand(character) ~= "break" then
        return STATUS_BUSY
    end
    if not ISLoadBulletsInMagazine or not ISInventoryPaneContextMenu then
        return STATUS_FAILED
    end

    local weaponStatus, weapon = equippedWeaponReloadStatus(character)
    if weaponStatus == STATUS_READY then
        return STATUS_READY, "weapon", weapon
    end
    if weaponStatus ~= STATUS_ALREADY_FULL
            and weaponStatus ~= STATUS_NO_WEAPON
            and weaponStatus ~= STATUS_NOT_RANGED then
        return weaponStatus
    end

    local plan, ammoRequests, magazineCount, incomplete =
        carriedMagazinePlan(character)
    if magazineCount <= 0 or incomplete <= 0 then return weaponStatus end
    if #plan <= 0 then return STATUS_NO_AMMO end
    return STATUS_READY, "magazines", plan, ammoRequests
end

function Actions.partyReloadStatus(character)
    local status = assessPartyReload(character)
    return status
end

function Actions.requestPartyReload(character)
    local status, mode, payload, ammoRequests = assessPartyReload(character)
    if status ~= STATUS_READY then return status end
    if mode == "weapon" then
        return Actions.requestTacticalReload(character, payload)
    end

    local before = queueLength(character)
    local inventory = character:getInventory()
    for itemKey, rounds in pairs(ammoRequests) do
        ISInventoryPaneContextMenu.transferIfNeeded(
            character, inventory:getSomeTypeRecurse(itemKey, rounds))
    end
    for _, entry in ipairs(payload) do
        ISInventoryPaneContextMenu.transferIfNeeded(character, entry.magazine)
    end
    for _, entry in ipairs(payload) do
        ISTimedActionQueue.add(ISLoadBulletsInMagazine:new(
            character, entry.magazine, entry.rounds))
    end
    local after = queueLength(character)

    if after > before then return STATUS_QUEUED end
    if after > 0 then return STATUS_BUSY end
    return STATUS_FAILED
end

-- Guard maintenance uses the same vanilla timed action as the inventory
-- context menu. It is deliberately separate from combat reload so a guard can
-- fill every issued loose magazine while no threat is present.
function Actions.requestFillMagazine(character, magazine)
    if not character or not magazine then return STATUS_INVALID end
    local inventory = character:getInventory()
    if not inventory then return STATUS_INVALID end

    local ammoType = magazine:getAmmoType()
    local itemKey = ammoKey(ammoType)
    local current = math.max(0, magazine:getCurrentAmmoCount())
    local maximum = math.max(0, magazine:getMaxAmmo())
    if current >= maximum then return STATUS_READY end
    if not itemKey then return STATUS_INVALID end

    local available = inventoryAmmoCount(character, itemKey)
    if available <= 0 then return STATUS_NO_AMMO end
    if queueLength(character) > 0 then return STATUS_BUSY end

    ISInventoryPaneContextMenu.transferIfNeeded(character, magazine)
    local wanted = current + math.min(maximum - current, available)
    local before = queueLength(character)
    ISTimedActionQueue.add(
        ISLoadBulletsInMagazine:new(character, magazine, wanted))
    local after = queueLength(character)
    if after > before then return STATUS_QUEUED end
    if after > 0 then return STATUS_BUSY end
    return STATUS_INVALID
end

-- Maintenance never cycles a usable external magazine just to top it off.
-- Loose magazines are filled first; the weapon reload chain is only used for
-- an empty/missing magazine (or for an internal-magazine firearm).
function Actions.requestGuardTopUp(character, weapon)
    weapon = getWeapon(character, weapon)
    if not validate(character, weapon) then return STATUS_INVALID end
    local hasExternalMagazine = weapon:getMagazineType() ~= nil
    if hasExternalMagazine
            and weapon:isContainsClip()
            and weapon:getCurrentAmmoCount() > 0 then
        return STATUS_READY
    end
    if weapon:getCurrentAmmoCount() >= weapon:getMaxAmmo()
            and (not hasExternalMagazine or weapon:isContainsClip()) then
        return STATUS_READY
    end
    if not ISReloadWeaponAction or not ISReloadWeaponAction.BeginAutomaticReload then
        return STATUS_INVALID
    end
    if not hasReloadSupply(character, weapon) then return STATUS_NO_AMMO end
    if queueLength(character) > 0 then return STATUS_BUSY end

    local before = queueLength(character)
    ISReloadWeaponAction.BeginAutomaticReload(character, weapon)
    local after = queueLength(character)
    if after > before then return STATUS_QUEUED end
    if after > 0 then return STATUS_BUSY end
    return STATUS_NO_AMMO
end

function Actions.cancelGuardAmmo(character)
    if not character or not ISTimedActionQueue then return false end
    if queueLength(character) <= 0 then return true end
    ISTimedActionQueue.clear(character)
    return true
end

-- Java must poll the queue it created, not IsoGameCharacter:hasTimedActions().
-- The latter also includes the animation graph's IsPerformingAnAction flag,
-- which may remain set briefly after the owned reload chain has completed.
function Actions.guardAmmoStatus(character)
    if not character or not ISTimedActionQueue then return STATUS_INVALID end
    if queueLength(character) > 0 then return STATUS_BUSY end
    return STATUS_READY
end

function Actions.requestRack(character, weapon)
    weapon = getWeapon(character, weapon)
    if not validate(character, weapon) then return STATUS_INVALID end
    if not ISReloadWeaponAction or not ISReloadWeaponAction.canRack or not ISRackFirearm then
        return STATUS_INVALID
    end
    if not ISReloadWeaponAction.canRack(weapon) then return STATUS_CANNOT_SHOOT end
    if hasQueuedAction(character, "ISRackFirearm") then return STATUS_BUSY end
    if queueLength(character) > 0 then return STATUS_BUSY end

    local queue = ISTimedActionQueue.add(ISRackFirearm:new(character, weapon))
    if queue then return STATUS_QUEUED end
    return STATUS_INVALID
end

withRecoveryScope = function(state, callback, ...)
    if state.cancelled then return nil end
    local previous, oldHotbar = recoveryScope, getPlayerHotbar
    recoveryScope = state
    if state.hotbar and oldHotbar then
        getPlayerHotbar = function(index)
            if index == state.character:getPlayerNum() then return state.hotbar end
            return oldHotbar(index)
        end
    end
    local values = { pcall(callback, ...) }
    recoveryScope, getPlayerHotbar = previous, oldHotbar
    if not values[1] then error(values[2]) end
    table.remove(values, 1)
    return unpack(values)
end

local function ownRecoveryAction(action, state)
    if not action or action.NPCFWRecovery then return end
    action.NPCFWRecovery = state
    for _, name in ipairs({ "start", "update", "animEvent", "complete", "perform", "execute" }) do
        local original = action[name]
        if original then
            action[name] = function(self, ...)
                return withRecoveryScope(state, original, self, ...)
            end
        end
    end
    local originalStop = action.stop
    if originalStop then
        action.stop = function(self, ...)
            state.cancelled = true
            local queue = getQueue(state.character)
            local saved, owned = {}, {}
            for _, entry in ipairs(queue and queue.queue or {}) do
                table.insert(entry.NPCFWRecovery == state and owned or saved, entry)
            end
            if queue then queue.queue = owned end
            local values = { pcall(originalStop, self, ...) }
            if queue then
                queue.queue = saved
                queue.current = saved[1]
                if queue.current and queue.current.begin and not queue.current:isStarted() then queue.current:begin() end
            end
            state.status = "cancelled"
            if recoveryStates[state.character] == state then
                recoveryStates[state.character] = { token = state.token, status = state.status, cancelled = true }
            end
            state.hotbar = nil
            if not values[1] then error(values[2]) end
            table.remove(values, 1)
            return unpack(values)
        end
    end
end

local function installRecoveryQueueHooks()
    if ISTimedActionQueue.NPCFWRecoveryAdd then return end
    ISTimedActionQueue.NPCFWRecoveryAdd = ISTimedActionQueue.add
    ISTimedActionQueue.add = function(action)
        local state = recoveryScope
        local queue = action and getQueue(action.character)
        if state and action and action.character == state.character
                and (state.building or not queue or not queue.current or queue.current.NPCFWRecovery == state) then
            if state.cancelled then return nil end
            ownRecoveryAction(action, state)
        end
        return ISTimedActionQueue.NPCFWRecoveryAdd(action)
    end
    if ISTimedActionQueue.addAfter then
        ISTimedActionQueue.NPCFWRecoveryAddAfter = ISTimedActionQueue.addAfter
        ISTimedActionQueue.addAfter = function(previous, action)
            local state = previous and previous.NPCFWRecovery
            if state then
                if state.cancelled then return nil end
                ownRecoveryAction(action, state)
            end
            return ISTimedActionQueue.NPCFWRecoveryAddAfter(previous, action)
        end
    end
end

function Actions.beginRecovery(character, weapon, operation, token)
    if not character or not weapon or not token or token <= 0 then return STATUS_INVALID end
    if operation ~= "RELOAD" and operation ~= "TACTICAL_RELOAD"
            and operation ~= "RACK" and operation ~= "EQUIP" then return STATUS_INVALID end
    if character:isDead() or not weapon:isRanged() or weapon:getCondition() <= 0 then return STATUS_INVALID end
    if queueLength(character) > 0 then return STATUS_BUSY end
    if operation ~= "EQUIP" and not validate(character, weapon) then return STATUS_INVALID end
    if operation == "EQUIP" then
        local container = weapon:getContainer()
        if not container or not container:isInCharacterInventory(character) or not canShoot(character, weapon) then return STATUS_INVALID end
    end
    local old = recoveryStates[character]
    if old then old.cancelled = true end
    local state = { character = character, weapon = weapon, token = token, operation = operation, status = "busy", building = true }
    recoveryStates[character] = state
    installRecoveryQueueHooks()
    if operation == "EQUIP" and ISHotbar and getSpecificPlayer
            and character ~= getSpecificPlayer(character:getPlayerNum()) then
        local ok, hotbar = pcall(function() return ISHotbar:new(character) end)
        if ok then state.hotbar = hotbar end
    end
    local ok, result = pcall(withRecoveryScope, state, function()
        if operation == "RELOAD" then return Actions.requestReload(character, weapon) end
        if operation == "TACTICAL_RELOAD" then return Actions.requestTacticalReload(character, weapon) end
        if operation == "RACK" then return Actions.requestRack(character, weapon) end
        ISInventoryPaneContextMenu.transferIfNeeded(character, weapon)
        ISTimedActionQueue.add(ISEquipWeaponAction:new(character, weapon, 50, true, weapon:isTwoHandWeapon()))
        return queueLength(character) > 0 and STATUS_QUEUED or STATUS_FAILED
    end)
    state.building = false
    if not ok or result ~= STATUS_QUEUED then
        Actions.cancelRecovery(character, token)
        state.status = "failed"
        return ok and result or STATUS_FAILED
    end
    return STATUS_QUEUED
end

function Actions.recoveryStatus(character, token)
    local state = recoveryStates[character]
    if not state or state.token ~= token then return { status = "invalid" } end
    if not state.character then return { status = state.status } end
    local queue = getQueue(character)
    local action, count
    count = 0
    for _, entry in ipairs(queue and queue.queue or {}) do
        if entry.NPCFWRecovery == state then count = count + 1; action = action or entry end
    end
    if state.status == "failed" then return { status = "failed" } end
    if not action then
        state.status = state.cancelled and "cancelled" or "ready"
        state.hotbar = nil
        state.cancelled = true
        recoveryStates[character] = { token = token, status = state.status, cancelled = true }
        return { status = state.status }
    end
    local progress = 0
    if action.getJobDelta then
        local ok, value = pcall(action.getJobDelta, action)
        if ok then progress = tonumber(value) or 0 end
    end
    local gun = state.weapon
    local stamp = tostring(action) .. ":" .. tostring(count) .. ":" .. tostring(gun:getCurrentAmmoCount())
        .. ":" .. tostring(gun:isRoundChambered()) .. ":" .. tostring(gun:isContainsClip()) .. ":" .. tostring(gun:isJammed())
        .. ":" .. tostring(action.magazine and action.magazine:getCurrentAmmoCount() or "")
    return { status = state.cancelled and "cancelling" or "busy",
        stage = tostring(action.Type or action.kind or state.operation) .. ":" .. stamp,
        progress = progress, canWalk = queue.queue[1] == action and action.stopOnWalk == false,
        canRun = queue.queue[1] == action and action.stopOnRun == false }
end

function Actions.cancelRecovery(character, token)
    local state = recoveryStates[character]
    if not state or state.token ~= token then return "invalid" end
    if state.cancelled then return state.status end
    state.cancelled = true
    state.status = "cancelling"
    local queue = getQueue(character)
    local current = queue and queue.queue[1]
    for index = #(queue and queue.queue or {}), 1, -1 do
        local action = queue.queue[index]
        if action.NPCFWRecovery == state and action ~= current then
            if action.forceCancel then action:forceCancel() end
            table.remove(queue.queue, index)
        end
    end
    if current and current.NPCFWRecovery == state then
        if current.forceStop then current:forceStop()
        elseif current.stop then current:stop()
        else table.remove(queue.queue, 1); state.status = "cancelled" end
    else state.status = "cancelled" end
    return state.status
end

function NPCFW_RangedActions_beginRecovery(character, weapon, operation, token)
    return Actions.beginRecovery(character, weapon, operation, token)
end
function NPCFW_RangedActions_recoveryStatus(character, token)
    return Actions.recoveryStatus(character, token)
end
function NPCFW_RangedActions_cancelRecovery(character, token)
    return Actions.cancelRecovery(character, token)
end

local gunworksRate
local gunworksFire = setmetatable({}, { __mode = "k" })

local function prepareGunworksFire(character, weapon)
    if not ISReloadWeaponAction.RAFattackHook then return true end
    if gunworksRate == nil then
        local ok, value = pcall(require, "WeaponSystems/Utils/RateOfFire")
        gunworksRate = ok and type(value) == "table" and value or false
    end
    local rate = gunworksRate
    if not rate or not rate.IsWeaponRegistered(weapon) then return true end
    local mode = weapon:getFireMode()
    if mode == "Auto" or mode == "Burst" or mode == "Single" then
        mode = "Real" .. mode
        weapon:setFireMode(mode)
    end
    local rpm = rate.getWeaponRPM(weapon)
    if type(rpm) ~= "number" or rpm <= 0 or rpm ~= rpm or rpm == math.huge then return true end
    local now, interval = getTimestampMs(), 60000 / rpm
    local state = gunworksFire[character]
    if not state or state.weapon ~= weapon then
        state = { weapon = weapon, nextAt = 0, spread = {} }
        gunworksFire[character] = state
    end
    if state.mode ~= mode then
        state.mode = mode
        character:setFireMode(mode)
        rate.RecoilDelayAdjuster(character, weapon)
    end
    if now < state.nextAt then return false end
    state.nextAt = now + interval

    -- Gunworks indexes spread by player slot; NPCs must not share the player's state.
    local playerId = character:getPlayerNum()
    local spread = state.spread[playerId]
    if spread and now - spread.lastShotTime >= spread.intervalMs then
        local profile = rate.WeaponProfiles[spread.weaponType]
        local step = profile and (profile.sustainedSpread or rate.SPREAD_SUSTAINED_DEFAULT) or 0
        local initial = profile and (profile.initialSpread or rate.SPREAD_INITIAL_DEFAULT) or 0
        spread.currentSpread = math.max(initial, spread.currentSpread
            - step * (now - spread.lastDecayTime) / spread.intervalMs)
        spread.lastDecayTime = now
    end
    local previous = rate.spreadState
    rate.spreadState = state.spread
    local ok, failure = pcall(rate.applySpreadOnShot, character, weapon, interval)
    rate.spreadState = previous
    if not ok then error(failure) end
    return true
end

function Actions.requestFire(character, weapon)
    weapon = getWeapon(character, weapon)
    if not validate(character, weapon) then return STATUS_INVALID end
    if not ISReloadWeaponAction or not ISReloadWeaponAction.attackHook then
        return STATUS_INVALID
    end
    if queueLength(character) > 0 then return STATUS_BUSY end
    if isAttackBusy(character) then return STATUS_BUSY end
    if not canShoot(character, weapon) then
        if emptyForShot(character, weapon) then return STATUS_NO_AMMO end
        return STATUS_CANNOT_SHOOT
    end

    if not npcfwRangedFireGate then return STATUS_INVALID end
    local gateOK, fireGate = pcall(npcfwRangedFireGate, character, weapon)
    if not gateOK then return STATUS_INVALID end
    if fireGate ~= "ready" then return fireGate or STATUS_INVALID end

    if not prepareGunworksFire(character, weapon) then return STATUS_BUSY end

    authorizeAttack(character)
    character:setAttackStarted(false)
    character:setInitiateAttack(true)

    local canAttack, blockStatus = canEnterVanillaAttack(character)
    if not canAttack then
        character:setInitiateAttack(false)
        return blockStatus
    end

    ISReloadWeaponAction.attackHook(character, 0, weapon)
    if npcfwRangedShotConfirmed then
        local ok, confirmed = pcall(npcfwRangedShotConfirmed, character, weapon)
        if ok and confirmed == true then
            return STATUS_FIRED
        end
    end

    if boolMethod(character, "isAttackStarted", false)
            or boolMethod(character, "isPerformingAttackAnimation", false) then
        return STATUS_QUEUED
    end

    character:setInitiateAttack(false)
    return STATUS_BLOCKED_NOT_ACCEPTED
end

function Actions.resolveFire(character, weapon)
    if not npcfwResolveRangedShot then return STATUS_INVALID end
    local ok, resolved = pcall(npcfwResolveRangedShot, character, weapon)
    return ok and resolved == true and STATUS_FIRED or STATUS_BUSY
end

function NPCFW_RangedActions_resolveFire(character, weapon)
    return Actions.resolveFire(character, weapon)
end

local ammoPackageCatalog

local function mappedRecipeOutput(output, inputType)
    local mapper = output:getOutputMapper()
    local results = output:getPossibleResultItems()
    if not mapper or not results then return nil end
    local fallback
    for index = 0, results:size() - 1 do
        local result = results:get(index)
        local pattern = mapper:getPatternForResult(result)
        if pattern and pattern:size() == 1
                and tostring(pattern:get(0):getFullName()) == inputType then
            return result
        end
        if pattern and pattern:size() == 0 then fallback = result end
    end
    return fallback
end

local function ammoPackageProfile(manager, scriptItem)
    local recipeName = scriptItem:getDoubleClickRecipe()
    if not recipeName or tostring(recipeName) == "" then return nil end
    local recipe = manager:getCraftRecipe(recipeName)
    if not recipe then return nil end
    local inputs = recipe:getInputs()
    if not inputs or inputs:size() ~= 1 then return nil end
    local input = inputs:get(0)
    local fullType = tostring(scriptItem:getFullName())
    if input:getResourceType() ~= ResourceType.Item or input:isKeep()
            or input:isVariableAmount() or input:isAutomationOnly()
            or input:hasConsumeFromItem() or input:hasCreateToItem()
            or input:getIntAmount(fullType) ~= 1 then return nil end
    local possible = input:getPossibleInputItems()
    local matches = false
    for index = 0, possible:size() - 1 do
        if tostring(possible:get(index):getFullName()) == fullType then matches = true; break end
    end
    if not matches then return nil end
    local yields = {}
    local hasYield = false
    local outputs = recipe:getOutputs()
    for index = 0, outputs:size() - 1 do
        local output = outputs:get(index)
        if output:getResourceType() == ResourceType.Item and not output:isAutomationOnly()
                and not output:isApplyOnTick()
                and not output:isVariableAmount() and output:getChance() >= 1 then
            local result = mappedRecipeOutput(output, fullType)
            local amount = output:getIntAmount()
            if result and amount > 0 then
                local itemKey = tostring(result:getFullName())
                if itemKey ~= fullType then
                    yields[itemKey] = (yields[itemKey] or 0) + amount
                    hasYield = true
                end
            end
        end
    end
    if not hasYield then return nil end
    return { fullType = fullType, recipe = recipe, recipeName = tostring(recipeName), yields = yields }
end

local function getAmmoPackageCatalog()
    local manager = getScriptManager()
    local scripts = manager:getAllItems()
    local count = scripts:size()
    if ammoPackageCatalog and ammoPackageCatalog.manager == manager
            and ammoPackageCatalog.scripts == scripts and ammoPackageCatalog.count == count then
        return ammoPackageCatalog
    end
    local catalog = { manager = manager, scripts = scripts, count = count, byType = {}, byAmmo = {} }
    local failures = 0
    for index = 0, count - 1 do
        local ok, profile = pcall(ammoPackageProfile, manager, scripts:get(index))
        if not ok then
            failures = failures + 1
            if failures <= 3 then print("[NPCFW] Ammo recipe lookup failed: " .. tostring(profile)) end
        end
        if ok and profile then
            catalog.byType[profile.fullType] = profile
            for itemKey, amount in pairs(profile.yields) do
                local options = catalog.byAmmo[itemKey]
                if not options then options = {}; catalog.byAmmo[itemKey] = options end
                table.insert(options, { fullType = profile.fullType, rounds = amount })
            end
        end
    end
    if failures > 0 then print("[NPCFW] Ammo recipe lookup failures: " .. tostring(failures)) end
    ammoPackageCatalog = catalog
    return catalog
end

if Events.OnGameStart then
    Events.OnGameStart.Add(function() ammoPackageCatalog = nil end)
end

function Actions.pendingMagazineAmmo(character, magazineType, selected)
    if not character then return "" end
    local _, _, _, _, candidates = carriedMagazinePlan(character, magazineType, selected)
    local ammoRequests = {}
    local wanted = magazineType and tostring(magazineType)
    for _, candidate in ipairs(candidates) do
        if candidate.ammoKey and magazineMatches(candidate.item, wanted) then
            local missing = math.max(0, candidate.maximum - candidate.current)
            ammoRequests[candidate.ammoKey] = (ammoRequests[candidate.ammoKey] or 0) + missing
        end
    end
    local pending = {}
    local catalog = getAmmoPackageCatalog()
    for itemKey, rounds in pairs(ammoRequests) do
        if itemKey and rounds and rounds > 0 then
            local missing = rounds - inventoryAmmoCount(character, itemKey)
            if missing > 0 then
                local entry = tostring(itemKey) .. ":" .. tostring(missing)
                local options = catalog.byAmmo[tostring(itemKey)]
                if options then
                    for _, option in ipairs(options) do
                        table.insert(pending, entry .. ":" .. option.fullType .. ":" .. tostring(option.rounds))
                    end
                else
                    table.insert(pending, entry)
                end
            end
        end
    end
    table.sort(pending)
    return table.concat(pending, ";")
end

local function unpackCarriedBoxes(character, neededByAmmo)
    if not character then return false end
    local inventory = character:getInventory()
    if not inventory or not ISEntityUI or not HandcraftLogic then return false end
    local catalog = getAmmoPackageCatalog()
    local deficits = {}
    local hasDeficit = false
    for itemKey, need in pairs(neededByAmmo) do
        local deficit = need.rounds - inventoryAmmoCount(character, itemKey)
        if deficit > 0 then
            deficits[tostring(itemKey)] = deficit
            hasDeficit = true
        end
    end
    if not hasDeficit then return false end
    local boxes = inventory:getAllEvalRecurse(function(item)
        local profile = item and catalog.byType[tostring(item:getFullType())]
        if not profile or tostring(item:getDoubleClickRecipe()) ~= profile.recipeName then return false end
        for itemKey in pairs(deficits) do
            if profile.yields[itemKey] then return true end
        end
        return false
    end)
    if not boxes or boxes:size() == 0 then return false end
    local containers = ArrayList.new()
    collectCraftContainers(inventory, containers, 0)
    for index = 0, boxes:size() - 1 do
        local box = boxes:get(index)
        local profile = catalog.byType[tostring(box:getFullType())]
        local logic = HandcraftLogic.new(character, nil, nil)
        logic:setIsoObject(logic:findCraftSurface(character, 2))
        logic:setContainers(containers)
        logic:setRecipeFromContextClick(profile.recipe, box)
        if logic:canPerformCurrentRecipe() then
            local action = ISEntityUI.HandcraftStart(character, logic, false, true, 0)
            if action and not action.ignoreAction then
                action.stopOnWalk = false
                action.stopOnRun = false
                action.stopOnAim = false
                logic:startCraftAction(action)
                return true
            end
        end
    end
    return false
end

function Actions.fillAllMagazines(character, magazineType, selected)
    if not character then return STATUS_INVALID end
    if queueLength(character) > 0 then return STATUS_BUSY end
    local inventory = character:getInventory()
    if not inventory then return STATUS_INVALID end

    local plan, _, total, incomplete, candidates = carriedMagazinePlan(character, magazineType, selected)
    if total <= 0 then return STATUS_NO_MAGAZINES end
    if incomplete <= 0 then return STATUS_ALREADY_FULL end

    local wanted = magazineType and tostring(magazineType)
    local filtered = {}
    local matchedAny = false
    local neededByAmmo = {}
    for _, candidate in ipairs(candidates) do
        local magazine = candidate.item
        if magazineMatches(magazine, wanted) then
            matchedAny = true
            local missing = math.max(0, candidate.maximum - candidate.current)
            if candidate.ammoKey and missing > 0 then
                local need = neededByAmmo[candidate.ammoKey]
                if not need then
                    need = { rounds = 0, ammoType = magazine:getAmmoType() }
                    neededByAmmo[candidate.ammoKey] = need
                end
                need.rounds = need.rounds + missing
            end
        end
    end
    if wanted ~= nil and wanted ~= "" and not matchedAny then return STATUS_NO_MAGAZINES end
    if unpackCarriedBoxes(character, neededByAmmo) then return STATUS_UNPACKING end
    for _, entry in ipairs(plan) do
        if magazineMatches(entry.magazine, wanted) then
            table.insert(filtered, entry)
        end
    end
    if #filtered <= 0 then return STATUS_NO_AMMO end

    local transferred = {}
    for _, entry in ipairs(filtered) do
        local itemKey = ammoKey(entry.magazine:getAmmoType())
        if not transferred[itemKey] then
            transferred[itemKey] = true
            local bullets = inventory:getAllEvalRecurse(function(item)
                return item and tostring(item:getFullType()) == tostring(itemKey)
            end)
            for index = 0, bullets:size() - 1 do
                ISInventoryPaneContextMenu.transferIfNeeded(character, bullets:get(index))
            end
        end
        ISInventoryPaneContextMenu.transferIfNeeded(character, entry.magazine)
        ISTimedActionQueue.add(ISLoadBulletsInMagazine:new(
            character, entry.magazine, entry.rounds))
    end
    return STATUS_QUEUED
end

NPCFW_RangedActions_pendingMagazineAmmo = Actions.pendingMagazineAmmo
NPCFW_RangedActions_fillAllMagazines = Actions.fillAllMagazines

function NPCFW_RangedActions_requestReload(character, weapon)
    return Actions.requestReload(character, weapon)
end

function NPCFW_RangedActions_hasReloadSupply(character, weapon)
    return hasReloadSupply(character, weapon)
end

function NPCFW_RangedActions_requestTacticalReload(character, weapon)
    return Actions.requestTacticalReload(character, weapon)
end

function NPCFW_RangedActions_requestPartyReload(character, weapon)
    return Actions.requestPartyReload(character, weapon)
end

function NPCFW_RangedActions_requestFillMagazine(character, magazine)
    return Actions.requestFillMagazine(character, magazine)
end

function NPCFW_RangedActions_requestGuardTopUp(character, weapon)
    return Actions.requestGuardTopUp(character, weapon)
end

function NPCFW_RangedActions_cancelGuardAmmo(character)
    return Actions.cancelGuardAmmo(character)
end

function NPCFW_RangedActions_guardAmmoStatus(character)
    return Actions.guardAmmoStatus(character)
end

function NPCFW_RangedActions_requestRack(character, weapon)
    return Actions.requestRack(character, weapon)
end

function NPCFW_RangedActions_requestFire(character, weapon)
    return Actions.requestFire(character, weapon)
end

local function resolveEventCharacter(character)
    if type(character) == "string" and npcfwGetNPC then
        return npcfwGetNPC(character)
    end
    return character
end

local function onReloadRequested(character, weapon)
    character = resolveEventCharacter(character)
    Actions.requestReload(character, getWeapon(character, weapon))
end

local function onRackRequested(character, weapon)
    character = resolveEventCharacter(character)
    Actions.requestRack(character, getWeapon(character, weapon))
end

local function onFireRequested(character, weapon)
    character = resolveEventCharacter(character)
    Actions.requestFire(character, getWeapon(character, weapon))
end

if not Actions._eventsRegistered then
    if Events.OnNPCFWRangedReloadRequested then
        Events.OnNPCFWRangedReloadRequested.Add(onReloadRequested)
    end
    if Events.OnNPCFWRackRequested then
        Events.OnNPCFWRackRequested.Add(onRackRequested)
    end
    if Events.OnNPCFWFireRequested then
        Events.OnNPCFWFireRequested.Add(onFireRequested)
    end
    Actions._eventsRegistered = true
end
