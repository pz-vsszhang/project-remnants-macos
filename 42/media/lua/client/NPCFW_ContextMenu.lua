require "NPCFW_FactionTarget"
local npcfwAssignPartySafehouseBed = NPCFW_FactionTarget.bind("npcfwAssignPartySafehouseBed")
local npcfwAssignPartySafehouseWaterSource = NPCFW_FactionTarget.bind("npcfwAssignPartySafehouseWaterSource")
local npcfwGetNPC = NPCFW_FactionTarget.bind("npcfwGetNPC")
local npcfwGetPartySafehouseBedInfo = NPCFW_FactionTarget.bind("npcfwGetPartySafehouseBedInfo")
local npcfwGetPartySafehouseSummary = NPCFW_FactionTarget.bind("npcfwGetPartySafehouseSummary")
local npcfwGetPlayerFactionRoster = NPCFW_FactionTarget.bind("npcfwGetPlayerFactionRoster")
local npcfwGetSafehouseJob = NPCFW_FactionTarget.bind("npcfwGetSafehouseJob")
local npcfwUnassignPartySafehouseBed = NPCFW_FactionTarget.bind("npcfwUnassignPartySafehouseBed")

require "NPCFW_DriveOrders"
require "NPCFW_CombatReplay"
require "NPCFW_CombatTest"
require "NPCFW_PartyRest"
require "NPCFW_FactionManagementUI"
require "NPCFW_CookRequestUI"
require "NPCFW_SleepActions"
require "NPCFW_Gibberish"
require "NPCFW_PartyCommands"
require "NPCFW_Haul"
require "NPCFW_LLM"
require "TimedActions/ISMedicalCheckAction"
require "XpSystem/ISUI/ISHealthPanel"

local function canIndexValue(value)
    local valueType = type(value)
    return valueType == "table" or valueType == "userdata"
end

local function safeGetSquare(obj)
    if not canIndexValue(obj) then return nil end
    local okHasMethod, method = pcall(function() return obj.getSquare end)
    if not okHasMethod or not method then return nil end
    local ok, square = pcall(function() return obj:getSquare() end)
    if ok then return square end
    return nil
end

local function safeMenuOptions(menu)
    if not canIndexValue(menu) then return nil end
    local ok, options = pcall(function() return menu.options end)
    if ok and type(options) == "table" then return options end
    return nil
end

local function isNPCFW(obj)
    if not obj then return false end
    -- Java check first, duck-type fallback during early startup.
    if npcfwIsNPC then
        return npcfwIsNPC(obj) == true
    end
    if obj.isNpc and obj:isNpc() and obj.setOrderFollow then
        return true
    end
    return false
end

local function isInteractableNPCFW(obj)
    if not isNPCFW(obj) then return false end

    local okDead, dead = pcall(function() return obj:isDead() end)
    if okDead and dead then return false end

    if npcfwIsManagedRuntimeNPC then
        local okManaged, managed = pcall(function()
            return npcfwIsManagedRuntimeNPC(obj)
        end)
        if okManaged then return managed == true end
    end

    -- Compatibility fallback for an older Java bridge: detached corpse-source
    -- IsoNPC objects have no current square after vanilla creates IsoDeadBody.
    local okSquare, square = pcall(function() return obj:getCurrentSquare() end)
    return okSquare and square ~= nil
end

local function isRecruitedNPC(npc)
    if not isNPCFW(npc) then return false end
    if npcfwIsPlayerFactionMember then
        local ok, member = pcall(function() return npcfwIsPlayerFactionMember(npc) end)
        if ok then return member == true end
    end
    if npcfwGetClassificationOf then
        local ok, cls = pcall(function() return npcfwGetClassificationOf(npc) end)
        return ok and (cls == "COMPANION" or cls == "FACTION")
    end
    return false
end

local function getAssignmentOf(npc)
    if not npc then return nil end
    if npcfwGetAssignmentOf then
        local ok, assignment = pcall(function() return npcfwGetAssignmentOf(npc) end)
        if ok then return assignment end
    end
    return nil
end

local function getSafehouseJobOf(npc)
    if not npc then return nil end
    if npcfwGetSafehouseJobOf then
        local ok, job = pcall(function() return npcfwGetSafehouseJobOf(npc) end)
        if ok then return job end
    end
    if npcfwGetSafehouseJob and npc.getNPCId then
        local okId, npcId = pcall(function() return npc:getNPCId() end)
        if okId and npcId then
            local ok, job = pcall(function() return npcfwGetSafehouseJob(npcId) end)
            if ok then return job end
        end
    end
    return nil
end

local function getCharacterName(character)
    if not character then return "NPC" end
    local ok, name = pcall(function() return character:getUsername() end)
    if ok and name and name ~= "" then return name end
    return "NPC"
end

local function orderRecruit(player, npc)
    if npc.exitCombatStance then npc:exitCombatStance() end
    if npc.stopMovement then npc:stopMovement() end

    local assignment = nil
    if npcfwRecruitToPlayerFaction then
        local ok, result = pcall(function() return npcfwRecruitToPlayerFaction(npc, player) end)
        if ok then assignment = result end
    else
        if npc.setOrderFollow then
            npc:setOrderFollow(player)
        elseif npcfwOrderFollow then
            npcfwOrderFollow(npc, player)
        end
        assignment = "ACTIVE_PARTY"
    end
    if npc.getBlackboard then
        local bb = npc:getBlackboard()
        if bb then
            bb:set("inCombat", false)
        end
    end
    if assignment == "BASE_RESIDENT" then
        if player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_HeadToTheSafehouse")) end
        NPCFW_Gibberish.emitSituation(npc, "Orders", "Sent to safehouse", {})
    else
        if player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_JoinMe")) end
        NPCFW_Gibberish.emitSituation(npc, "Orders", "Follow order accepted", {})
    end
end

local function orderAddToParty(player, npc)
    local ok, added = false, false
    if npcfwAddToActiveParty then
        ok, added = pcall(function() return npcfwAddToActiveParty(npc, player) end)
    end
    if ok and added then
        if player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_YouReWithMe")) end
        NPCFW_Gibberish.emitSituation(npc, "Party", "NPC is added to the active party", {})
        if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
            pcall(function() NPCFW_PartyUI.RefreshNow() end)
        end
    elseif player.Say then
        player:Say(getText("IGUI_NPCFW_ContextMenu_NoRoomInTheActiveGroup"))
    end
end

local function showSafehouseStatus(player)
    if not npcfwGetPartySafehouseSummary then
        if player and player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_SafehouseSystemIsNotReady")) end
        return
    end
    local ok, summary = pcall(npcfwGetPartySafehouseSummary)
    if not ok or not summary then
        if player and player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_SafehouseStatusUnavailable")) end
        return
    end
    local text = summary.summary or getText("IGUI_NPCFW_ContextMenu_NoSafehouseSet")
    print("[NPCFW] " .. tostring(text))
    if summary.hasSafehouse then
        print(getText("IGUI_NPCFW_ContextMenu_NpcfwSafehouseBounds")
            .. tostring(summary.minX) .. "," .. tostring(summary.minY) .. "," .. tostring(summary.minZ)
            .. " -> "
            .. tostring(summary.maxX) .. "," .. tostring(summary.maxY) .. "," .. tostring(summary.maxZ)
            .. getText("IGUI_NPCFW_ContextMenu_Tiles") .. tostring(summary.squareCount))
    end
    if player and player.Say then player:Say(text) end
end

NPCFW_ShowSafehouseStatus = showSafehouseStatus

local function safehouseContainsSquare(square)
    if not square or not npcfwGetPartySafehouseSummary then return false end
    local ok, summary = pcall(npcfwGetPartySafehouseSummary)
    if not ok or not summary or not summary.hasSafehouse or not summary.areas then return false end

    local x = square:getX()
    local y = square:getY()
    for _, area in pairs(summary.areas) do
        if area
                and x >= area.x1 and x <= area.x2
                and y >= area.y1 and y <= area.y2 then
            return true
        end
    end
    return false
end

local function assignSafehouseWaterSource(player, obj)
    if not player or not obj or not npcfwAssignPartySafehouseWaterSource then return end
    local ok, assigned = pcall(function() return npcfwAssignPartySafehouseWaterSource(obj) end)
    if ok and assigned then
        if player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_WaterSourceAssigned")) end
        NPCFW_Gibberish.emitResident(
            getText("IGUI_NPCFW_ContextMenu_OrdersAssignedWaterStorageOrContainer"), {})
        if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
            NPCFW_FactionManagementUI.instance:refresh()
        end
    elseif player.Say then
        player:Say(getText("IGUI_NPCFW_ContextMenu_CanTAssignThatWaterSource"))
    end
end

local function optionName(option)
    if not canIndexValue(option) then return "" end
    local ok, name = pcall(function() return option.name end)
    if ok then return tostring(name or "") end
    return ""
end

local function objectIcon(obj)
    if not obj then return nil end
    local spriteName = nil
    if obj.getSpriteName then
        local ok, value = pcall(function() return obj:getSpriteName() end)
        if ok then spriteName = value end
    end
    if spriteName and spriteName ~= "" then
        if Texture and Texture.trygetTexture then
            local ok, tex = pcall(Texture.trygetTexture, spriteName)
            if ok and tex then
                if tex.splitIcon then
                    local splitOk, split = pcall(function() return tex:splitIcon() end)
                    if splitOk and split then return split end
                end
                return tex
            end
        end
        local ok, tex = pcall(getTexture, spriteName)
        if ok and tex then return tex end
    end
    local ok, tex = pcall(getTexture, "Item_WaterBottle")
    if ok then return tex end
    return nil
end

local function submenuForOption(context, option)
    if not canIndexValue(context) or not canIndexValue(option) then return nil end
    local okSubOption, subOption = pcall(function() return option.subOption end)
    if not okSubOption or not subOption then return nil end
    local okGetSubMenu, getSubMenuMethod = pcall(function() return context.getSubMenu end)
    if okGetSubMenu and getSubMenuMethod then
        local ok, submenu = pcall(function() return context:getSubMenu(subOption) end)
        if ok and submenu then return submenu end
    end
    local player = nil
    local okPlayer, playerValue = pcall(function() return context.player end)
    if okPlayer then player = playerValue end
    local root = getPlayerContextMenu and getPlayerContextMenu(player) or context
    if canIndexValue(root) then
        local okMap, instanceMap = pcall(function() return root.instanceMap end)
        if okMap and instanceMap then return instanceMap[subOption] end
    end
    return nil
end

local function submenuHasOption(menu, name)
    local options = safeMenuOptions(menu)
    if not options then return false end
    for _, option in ipairs(options) do
        if optionName(option) == name then return true end
    end
    return false
end

local function findMenuOption(menu, name)
    local options = safeMenuOptions(menu)
    if not options then return nil end
    for _, option in ipairs(options) do
        if optionName(option) == name then return option end
    end
    return nil
end

local function addWaterAssignmentOption(menu, player, waterSource)
    if not menu or not waterSource then return false end
    local label = getText("IGUI_NPCFW_ContextMenu_AssignWaterSource")
    if submenuHasOption(menu, label) then return true end
    local option = menu:addOption(label, player, assignSafehouseWaterSource, waterSource)
    option.iconTexture = objectIcon(waterSource)
    if not safehouseContainsSquare(safeGetSquare(waterSource)) then
        option.notAvailable = true
        if ISWorldObjectContextMenu and ISWorldObjectContextMenu.addToolTip then
            local tooltip = ISWorldObjectContextMenu.addToolTip()
            tooltip.description = getText("IGUI_NPCFW_ContextMenu_WaterSourceMustBeInsideTheClaimedSafehouseArea")
            option.toolTip = tooltip
        end
    end
    return true
end

local function optionParam(option, index)
    if not canIndexValue(option) then return nil end
    local ok, value = pcall(function() return option["param" .. tostring(index)] end)
    if ok then return value end
    return nil
end

local function optionOnSelect(option)
    if not canIndexValue(option) then return nil end
    local ok, value = pcall(function() return option.onSelect end)
    if ok then return value end
    return nil
end

local function sameCallback(a, b)
    if not a or not b then return false end
    if a == b then return true end
    return tostring(a) == tostring(b)
end

local function vanillaWaterAction(callback)
    local menu = ISWorldObjectContextMenu
    if not menu or not callback then return false end
    return sameCallback(callback, menu.onDrink)
        or sameCallback(callback, menu.onTakeWater)
        or sameCallback(callback, menu.onWashYourself)
        or sameCallback(callback, menu.onWashClothing)
end

local function sourceFromVanillaWaterAction(option)
    if not canIndexValue(option) then return nil end

    if vanillaWaterAction(optionOnSelect(option)) then
        local source = optionParam(option, 1)
        if safeGetSquare(source) then return source end
    end

    if vanillaWaterAction(optionParam(option, 1)) then
        local source = optionParam(option, 3)
        if safeGetSquare(source) then return source end
    end

    return nil
end

local function sourceFromDescendantWaterAction(menu, seen)
    if not canIndexValue(menu) or seen[menu] then return nil end
    seen[menu] = true

    local options = safeMenuOptions(menu)
    if not options then return nil end

    for _, option in ipairs(options) do
        local source = sourceFromVanillaWaterAction(option)
        if source then return source end

        local submenu = submenuForOption(menu, option)
        source = sourceFromDescendantWaterAction(submenu, seen)
        if source then return source end
    end

    return nil
end

local function addWaterSourceAssignmentMenus(context, player, seen)
    local options = safeMenuOptions(context)
    if not options or seen[context] then return false end
    seen[context] = true

    local added = false
    local directSource = nil

    for _, option in ipairs(options) do
        directSource = directSource or sourceFromVanillaWaterAction(option)

        local submenu = submenuForOption(context, option)
        if submenu then
            local source = sourceFromDescendantWaterAction(submenu, {})
            if source then
                added = addWaterAssignmentOption(submenu, player, source) or added
            else
                added = addWaterSourceAssignmentMenus(submenu, player, seen) or added
            end
        end
    end

    if directSource then
        added = addWaterAssignmentOption(context, player, directSource) or added
    end

    return added
end

local function isBedObject(obj)
    if not canIndexValue(obj) then return false end
    local ok, isBed = pcall(function()
        local properties = obj:getProperties()
        if not properties or not properties:has(IsoFlagType.bed) then
            return false
        end
        -- Build 42 gives chairs and couches the bed flag for vanilla's sleep
        -- option. Safehouse assignment is only for an actual bed or mattress.
        local customName = string.lower(tostring(properties:get("CustomName") or ""))
        local padded = " " .. customName .. " "
        return string.find(customName, "mattress", 1, true) ~= nil
            or string.find(padded, " bed ", 1, true) ~= nil
            or string.find(padded, " beds ", 1, true) ~= nil
    end)
    return ok and isBed == true
end

local function findClickedBed(worldObjects)
    if type(worldObjects) ~= "table" then return nil end
    for _, obj in ipairs(worldObjects) do
        if isBedObject(obj) then return obj end
    end
    return nil
end

local function bedAssignmentRows(info)
    local byNpc = {}
    local rows = info and info.assignments or nil
    local index = 1
    while canIndexValue(rows) and rows[index] do
        local row = rows[index]
        if canIndexValue(row) and row.npcId then
            byNpc[tostring(row.npcId)] = row
        end
        index = index + 1
    end
    return byNpc
end

local function playerFactionRoster()
    local members = {}
    if not npcfwGetPlayerFactionRoster then return members end
    local ok, roster = pcall(npcfwGetPlayerFactionRoster)
    if not ok then return members end
    local index = 1
    while canIndexValue(roster) and roster[index] do
        local row = roster[index]
        if canIndexValue(row) and row.npcId and row.displayName then
            table.insert(members, row)
        end
        index = index + 1
    end
    table.sort(members, function(a, b)
        local aName = string.lower(tostring(a.displayName or ""))
        local bName = string.lower(tostring(b.displayName or ""))
        if aName == bName then
            return tostring(a.npcId or "") < tostring(b.npcId or "")
        end
        return aName < bName
    end)
    return members
end

local function setBedAssignment(player, bed, npcId, displayName, unassign)
    local ok, changed
    if unassign and npcfwUnassignPartySafehouseBed then
        ok, changed = pcall(npcfwUnassignPartySafehouseBed, npcId)
    elseif not unassign and npcfwAssignPartySafehouseBed then
        ok, changed = pcall(npcfwAssignPartySafehouseBed, bed, npcId)
    end

    if ok and changed == true then
        if player and player.Say then
            player:Say(unassign
                and (tostring(displayName) .. getText("IGUI_NPCFW_ContextMenu_NoLongerHasThisBed"))
                or (tostring(displayName) .. getText("IGUI_NPCFW_ContextMenu_NowHasThisBed")))
        end
        local npc = npcfwGetNPC and npcfwGetNPC(tostring(npcId)) or nil
        if npc then
            if unassign then
                NPCFW_Gibberish.emitSituation(
                    npc, "Orders", "Bed assignment removed", {})
            else
                NPCFW_Gibberish.emitSituation(
                    npc, "Orders", "Assigned a bed", {})
            end
        end
        return
    end
    if player then
        HaloTextHelper.addBadText(player, getText("IGUI_NPCFW_ContextMenu_BedAssignmentCouldNotBeChanged"))
    end
end

local function orderSafehouseSleep(player, npc)
    if not npcfwOrderSafehouseSleep then return end
    local ok, ordered = pcall(function()
        return npcfwOrderSafehouseSleep(npc)
    end)
    if ok and ordered then
        if player.Say then
            player:Say(getCharacterName(npc) .. getText("IGUI_NPCFW_ContextMenu_GetSomeSleep"))
        end
    elseif player.Say then
        player:Say(getText("IGUI_NPCFW_ContextMenu_ThereIsNoAvailableSleepingPlace"))
        NPCFW_Gibberish.emitSituation(npc, "Sleep", "No valid sleep spot exists", {})
    end
end

local function addBedAssignmentMenu(context, player, worldObjects)
    local bed = findClickedBed(worldObjects)
    if not bed or not npcfwGetPartySafehouseBedInfo then return end

    local ok, info = pcall(npcfwGetPartySafehouseBedInfo, bed)
    if not ok or not canIndexValue(info) or info.validBed ~= true then return end

    local root = context:addOption(getText("IGUI_NPCFW_ContextMenu_AssignBed"))
    if info.hasSafehouse ~= true then
        root.notAvailable = true
        local tooltip = ISWorldObjectContextMenu.addToolTip()
        tooltip.description = getText("IGUI_NPCFW_ContextMenu_ClaimASafehouseAreaFirst")
        root.toolTip = tooltip
        return
    end
    if info.insideSafehouse ~= true then
        root.notAvailable = true
        local tooltip = ISWorldObjectContextMenu.addToolTip()
        tooltip.description = getText("IGUI_NPCFW_ContextMenu_EveryTileOfTheBedMustBeInsideTheClaimedSafehouse")
        root.toolTip = tooltip
        return
    end

    local submenu = ISContextMenu:getNew(context)
    context:addSubMenu(root, submenu)
    local members = playerFactionRoster()
    if #members == 0 then
        local empty = submenu:addOption(getText("IGUI_NPCFW_ContextMenu_NoRecruitedNpcsAvailable"))
        empty.notAvailable = true
        return
    end

    local assignments = bedAssignmentRows(info)
    local capacity = tonumber(info.capacity) or 1
    local assignedCount = tonumber(info.assignedCount) or 0
    for _, member in ipairs(members) do
        local npcId = tostring(member.npcId)
        local displayName = tostring(member.displayName)
        local assignment = assignments[npcId]
        local assignedHere = assignment and assignment.thisBed == true
        local label = displayName
        if assignedHere then
            label = displayName .. getText("IGUI_NPCFW_ContextMenu_AssignedToSlot")
                .. tostring(math.floor(tonumber(assignment.slot) or 1))
        elseif assignment then
            label = displayName .. getText("IGUI_NPCFW_ContextMenu_AssignedToAnotherBed")
        end

        local option = submenu:addOption(
            label, player, setBedAssignment, bed, npcId, displayName, assignedHere)
        if not assignedHere and assignedCount >= capacity then
            option.notAvailable = true
            local tooltip = ISWorldObjectContextMenu.addToolTip()
            tooltip.description = capacity > 1
                and getText("IGUI_NPCFW_ContextMenu_BothSleepingSlotsAreAlreadyAssigned")
                or getText("IGUI_NPCFW_ContextMenu_ThisBedIsAlreadyAssigned")
            option.toolTip = tooltip
        elseif assignedHere then
            local tooltip = ISWorldObjectContextMenu.addToolTip()
            tooltip.description = getText("IGUI_NPCFW_ContextMenu_SelectToRemoveThisBedAssignment")
            option.toolTip = tooltip
        elseif assignment then
            local tooltip = ISWorldObjectContextMenu.addToolTip()
            tooltip.description = getText("IGUI_NPCFW_ContextMenu_SelectToMoveThisNpcSAssignmentToThisBed")
            option.toolTip = tooltip
        end
    end
end

local function addSafehouseMenu(context, player, square, worldObjects)
    if not context or not player then return end
    local root = findMenuOption(context, getText("IGUI_NPCFW_ContextMenu_ProjectRemnants"))
    local rootMenu = root and submenuForOption(context, root) or nil
    if not root then
        root = context:addOption(getText("IGUI_NPCFW_ContextMenu_ProjectRemnants"))
    end
    if not rootMenu then
        rootMenu = ISContextMenu:getNew(context)
        context:addSubMenu(root, rootMenu)
    end

    if not submenuHasOption(rootMenu, getText("IGUI_NPCFW_ContextMenu_FactionManagement")) then
        rootMenu:addOption(getText("IGUI_NPCFW_ContextMenu_FactionManagement"), player, NPCFW_OpenFactionManagement)
    end
    if NPCFW_AddDebugContextMenu and not submenuHasOption(rootMenu, getText("IGUI_NPCFW_ContextMenu_DebugTools")) then
        pcall(NPCFW_AddDebugContextMenu, rootMenu, player, worldObjects)
    end
    if NPCFW_AddCombatReplayMenu and not submenuHasOption(rootMenu, getText("IGUI_NPCFW_Replay_Title")) then
        NPCFW_AddCombatReplayMenu(rootMenu, player, square)
    end
    if NPCFW_AddCombatTestMenu and not submenuHasOption(rootMenu, getText("IGUI_NPCFW_CombatTest_Title")) then
        NPCFW_AddCombatTestMenu(rootMenu, player, square)
    end
end

local function orderDismiss(player, npc)
    if npc.clearOrder then
        npc:clearOrder()
    elseif npcfwOrderClear then
        npcfwOrderClear(npc)
    end
    if player.Say then player:Say(getText("IGUI_NPCFW_ContextMenu_YouReFreeToGo")) end
    NPCFW_Gibberish.emitSituation(
        npc, "Orders", "Follow order cancelled", {})
end

local function findNearbyNPCs(worldObjects)
    local found = {}
    local seen  = {}

    local refSquare = nil
    for _, obj in ipairs(worldObjects) do
        refSquare = safeGetSquare(obj)
        if refSquare then break end
    end
    if not refSquare then return found end

    local cx, cy, cz = refSquare:getX(), refSquare:getY(), refSquare:getZ()
    local cell = getCell()
    if not cell then return found end

    for dx = -1, 1 do
        for dy = -1, 1 do
            local sq = cell:getGridSquare(cx + dx, cy + dy, cz)
            if sq then
                local moving = sq:getMovingObjects()
                for i = 0, moving:size() - 1 do
                    local mo = moving:get(i)
                    if isInteractableNPCFW(mo) and not seen[mo] then
                        seen[mo] = true
                        table.insert(found, mo)
                    end
                end
            end
        end
    end

    return found
end

local function getReferenceSquare(worldObjects)
    for _, obj in ipairs(worldObjects) do
        local square = safeGetSquare(obj)
        if square then return square end
    end
    return nil
end

local function isAIControlledOriginal(character)
    if not character then return false end
    if not (npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer) then return false end

    local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
    return ok and original ~= nil and character == original
end

local function isPartyDriver(character)
    if NPCFW_DriveOrders and NPCFW_DriveOrders.isPartyDriver then
        return NPCFW_DriveOrders.isPartyDriver(character)
    end
    return isNPCFW(character) or isAIControlledOriginal(character)
end

local function isPartyMedicalTarget(character)
    return isNPCFW(character) or isAIControlledOriginal(character)
end

local function getPartyDriverForPassenger(player)
    if NPCFW_DriveOrders and NPCFW_DriveOrders.getPartyDriverForPassenger then
        return NPCFW_DriveOrders.getPartyDriverForPassenger(player)
    end
    return nil, nil
end

local function orderDriveHere(player, driver, square)
    if not player or not driver or not square or not npcfwOrderDriveTo then return end

    local x = square:getX() + 0.5
    local y = square:getY() + 0.5
    local z = square:getZ()

    if NPCFW_DriveOrders and NPCFW_DriveOrders.orderDriveTo then
        NPCFW_DriveOrders.orderDriveTo(player, driver, x, y, z)
    end
end

function NPCFW_StartMedicalCheck(requester, target)
    if not requester or not target or requester == target then return false end
    if not ISHealthPanel or not ISMedicalCheckAction or not ISTimedActionQueue then return false end

    if ISHealthPanel.canPerformMedicalCheck and not ISHealthPanel.canPerformMedicalCheck(target, requester) then
        if requester.Say then requester:Say(getText("IGUI_NPCFW_ContextMenu_TooFarAway")) end
        return false
    end

    if isNPCFW(target) then
        pcall(function()
            if target.stopMovement then target:stopMovement() end
        end)
    end

    ISTimedActionQueue.add(ISMedicalCheckAction:new(requester, target))
    return true
end

function NPCFW_UpdateVehicleDashboard(playerIdx)
    playerIdx = playerIdx or 0
    local playerObj = getSpecificPlayer(playerIdx)
    if not playerObj or not getPlayerVehicleDashboard then return end

    pcall(function()
        local dash = getPlayerVehicleDashboard(playerIdx)
        if not dash then return end

        dash.playerNum = playerIdx
        dash.character = playerObj

        local vehicle = playerObj:getVehicle()
        if vehicle and vehicle:isDriver(playerObj) then
            dash:setVehicle(vehicle)
        else
            dash:setVehicle(nil)
        end
    end)
end

local function NPCFW_RebindHotbar(hotbar, playerObj, playerIdx)
    if not hotbar or not playerObj then return end

    hotbar.chr = playerObj
    hotbar.character = playerObj
    hotbar.playerNum = playerIdx or 0

    -- Vanilla ISHotbar keeps the previous body's attachedItems table. If it
    -- updates once with that stale table while chr points at the new body, it
    -- removes those old attachments from their items. Rebuild from the new
    -- character instead.
    hotbar.attachedItems = {}
    hotbar.wornItems = nil
    if hotbar.availableSlot then
        hotbar.availableSlot = {}
    end

    if hotbar.loadPosition then
        pcall(function() hotbar:loadPosition() end)
    end
    if hotbar.refresh then
        pcall(function() hotbar:refresh() end)
    end
    if hotbar.reloadIcons then
        pcall(function() hotbar:reloadIcons() end)
    end

    hotbar.needsRefresh = false
end

-- Possession swaps engine player refs; vanilla UI keeps stale Lua refs.
function NPCFW_RebindUI(playerIdx)
    playerIdx = playerIdx or 0
    local playerObj = getSpecificPlayer(playerIdx)
    if not playerObj or playerObj:isDead() then return end
    local pdata = getPlayerData(playerIdx)
    if not pdata and createPlayerData then
        createPlayerData(playerIdx)
        pdata = getPlayerData(playerIdx)
    end
    if not pdata then return end

    -- Craft/build logic owns the character passed at construction. Closing is
    -- the only complete rebind; vanilla recreates it for the new controller.
    if ISEntityUI and ISEntityUI.CloseWindows then
        pcall(function() ISEntityUI.CloseWindows() end)
    end

    if pdata.playerInventory and pdata.playerInventory.inventoryPane then
        pdata.playerInventory.inventoryPane.inventory = playerObj:getInventory()
        pcall(function() pdata.playerInventory:refreshBackpacks() end)
    end

    if pdata.lootInventory then
        pcall(function() pdata.lootInventory:refreshBackpacks() end)
    end

    if pdata.playerInventory and pdata.lootInventory then
        pcall(function()
            UIManager.setPlayerInventory(playerIdx, pdata.playerInventory.javaObject, pdata.lootInventory.javaObject)
        end)
    end

    if pdata.characterInfo then
        local ci = pdata.characterInfo
        if ci.charScreen then
            ci.charScreen.char = playerObj
            if ci.charScreen.avatarPanel and ci.charScreen.avatarPanel.setCharacter then
                ci.charScreen.avatarPanel:setCharacter(playerObj)
            end
        end
        if ci.characterView then
            ci.characterView.char = playerObj
            ci.characterView.reloadSkillBar = true
        end
        if ci.healthView then
            ci.healthView.character = playerObj
            if ci.healthView.healthPanel then
                local hp = ci.healthView.healthPanel
                if hp.javaObject then
                    ci.healthView:removeChild(hp)
                end
                ci.healthView.healthPanel = ISNewHealthPanel:new(hp.x, hp.y, playerObj)
                ci.healthView.healthPanel:initialise()
                ci.healthView.healthPanel:instantiate()
                ci.healthView.healthPanel:setVisible(true)
                ci.healthView:addChild(ci.healthView.healthPanel)
            end
        end
        if ci.protectionView then
            ci.protectionView.char = playerObj
        end
        if ci.clothingView then
            ci.clothingView.player = playerObj
        end
    end

    NPCFW_RebindHotbar(pdata.playerHotbar, playerObj, playerIdx)

    if pdata.equipped then
        pdata.equipped.character = playerObj
        pdata.equipped.chr = playerObj
    end

    NPCFW_UpdateVehicleDashboard(playerIdx)
end

local function onNPCFWVehicleDashboardEvent(character)
    local active = getSpecificPlayer(0)
    if character and active and character == active then
        NPCFW_UpdateVehicleDashboard(0)
    end
end

NPCFW_VehicleDashboardHooks = NPCFW_VehicleDashboardHooks or {}

local function installNPCFWVehicleDashboardHooks()
    if not NPCFW_VehicleDashboardHooks.enter and Events.OnEnterVehicle then
        Events.OnEnterVehicle.Add(onNPCFWVehicleDashboardEvent)
        NPCFW_VehicleDashboardHooks.enter = true
    end
    if not NPCFW_VehicleDashboardHooks.exit and Events.OnExitVehicle then
        Events.OnExitVehicle.Add(onNPCFWVehicleDashboardEvent)
        NPCFW_VehicleDashboardHooks.exit = true
    end
    if not NPCFW_VehicleDashboardHooks.switch and Events.OnSwitchVehicleSeat then
        Events.OnSwitchVehicleSeat.Add(onNPCFWVehicleDashboardEvent)
        NPCFW_VehicleDashboardHooks.switch = true
    end
    if NPCFW_VehicleDashboardHooks.enter
            and NPCFW_VehicleDashboardHooks.exit
            and NPCFW_VehicleDashboardHooks.switch then
        Events.OnTick.Remove(installNPCFWVehicleDashboardHooks)
    end
end

installNPCFWVehicleDashboardHooks()
Events.OnGameStart.Add(installNPCFWVehicleDashboardHooks)
if not (NPCFW_VehicleDashboardHooks.enter
        and NPCFW_VehicleDashboardHooks.exit
        and NPCFW_VehicleDashboardHooks.switch) then
    Events.OnTick.Add(installNPCFWVehicleDashboardHooks)
end

local function addOrderMenu(context, player, npc)
    if npc == player or not isInteractableNPCFW(npc) then return end

    local name = getCharacterName(npc)

    -- Use the bridge here; Kahlua is flaky with IsoPlayer-typed args.
    local isRecruited = isRecruitedNPC(npc)

    NPCFW_LLM.addOption(context, player, npc, false)
    context:addOption(getText("ContextMenu_Medical_Check") .. ": " .. name, player, NPCFW_StartMedicalCheck, npc)

    if isRecruited then
        NPCFW_Haul.menu(context, player, npc)
        if NPCFW_PartyCommands.IsLooting(npc) then
            local stop = context:addOption(getText("IGUI_NPCFW_ContextMenu_StopLooting") .. name,
                player, NPCFW_PartyCommands.StopLootingOne, npc)
            stop.iconTexture = NPCFW_PartyCommands.LootIcon()
        else
            local loot = context:addOption(getText("IGUI_NPCFW_ContextMenu_LootCurrentBuilding") .. name)
            loot.iconTexture = NPCFW_PartyCommands.LootIcon()
            local lootMenu = ISContextMenu:getNew(context)
            context:addSubMenu(loot, lootMenu)
            for _, filter in ipairs(NPCFW_PartyCommands.LootFilters()) do
                local option = lootMenu:addOption(filter.label,
                    player, NPCFW_PartyCommands.LootOne, npc, filter.id)
                option.iconTexture = filter.icon
            end
        end
        local assignment = getAssignmentOf(npc)
        local job = getSafehouseJobOf(npc)
        if assignment == "BASE_RESIDENT" and npcfwCanOrderSafehouseSleep then
            local ok, canSleep = pcall(function()
                return npcfwCanOrderSafehouseSleep(npc)
            end)
            if ok and canSleep then
                context:addOption(getText("IGUI_NPCFW_ContextMenu_GoToSleep") .. name,
                    player, orderSafehouseSleep, npc)
            end
        end
        if assignment == "BASE_RESIDENT" and job == "COOK" and NPCFW_OpenCookRequest then
            context:addOption(getText("IGUI_NPCFW_ContextMenu_RequestCooking") .. name, player, NPCFW_OpenCookRequest, npc)
        end
        if assignment == "BASE_RESIDENT" then
            local opt = context:addOption(getText("IGUI_NPCFW_ContextMenu_AddToActiveParty") .. name, player, orderAddToParty, npc)
            if npcfwHasActivePartySlot then
                local ok, hasSlot = pcall(npcfwHasActivePartySlot)
                if ok and not hasSlot then opt.notAvailable = true end
            end
        end
        return
    else
        context:addOption(getText("IGUI_NPCFW_ContextMenu_Recruit") .. name, player, orderRecruit, npc)
    end
end

local function markContextMenuAvailable(test)
    if not test then return false end
    if ISWorldObjectContextMenu and ISWorldObjectContextMenu.setTest then
        ISWorldObjectContextMenu.setTest()
    end
    return true
end

-- The Project Remnants root is a global command, not a world-object action.
-- Build 42 may skip OnFillWorldObjectContextMenu when its fetch/permission
-- phase finds nothing interactable, so create the root during the unconditional
-- pre-fill event. The normal fill callback below repeats this idempotently as a
-- compatibility fallback for older context-menu implementations.
local function onPreFillWorldObjectContextMenu(playerIndex, context, worldObjects, test)
    if markContextMenuAvailable(test) then return end
    local player = getSpecificPlayer(playerIndex)
    if not player then return end

    NPCFW_Haul.containers(context, player, getReferenceSquare(worldObjects))
    addSafehouseMenu(context, player, getReferenceSquare(worldObjects), worldObjects)
end

local function onFillWorldObjectContextMenu(playerIndex, context, worldObjects, test)
    if markContextMenuAvailable(test) then return end
    local player = getSpecificPlayer(playerIndex)
    if not player then return end

    local refSquare = getReferenceSquare(worldObjects)
    addSafehouseMenu(context, player, refSquare, worldObjects)
    addWaterSourceAssignmentMenus(context, player, {})
    addBedAssignmentMenu(context, player, worldObjects)
    if NPCFW_FactionTarget.id then
        context:addOption(NPCFW_FactionTarget.title("")).notAvailable = true
        return
    end
    if NPCFW_AddSleepDebugContextMenu then
        pcall(NPCFW_AddSleepDebugContextMenu, context, player, worldObjects)
    end

    local driver = getPartyDriverForPassenger(player)
    if refSquare and driver and npcfwOrderDriveTo then
        context:addOption(getText("IGUI_NPCFW_ContextMenu_DriveHere"), player, orderDriveHere, driver, refSquare)
    end

    local npcs = findNearbyNPCs(worldObjects)
    for _, npc in ipairs(npcs) do
        if NPCFW_AddCharacterDebugContextOption then
            pcall(NPCFW_AddCharacterDebugContextOption, context, player, npc)
        end
        addOrderMenu(context, player, npc)
    end
end

NPCFW_ContextMenuHooks = NPCFW_ContextMenuHooks or {}

local function installNPCFWContextMenuHooks()
    local hooks = NPCFW_ContextMenuHooks
    if hooks.preFill then
        Events.OnPreFillWorldObjectContextMenu.Remove(hooks.preFill)
    end
    if hooks.fill then
        Events.OnFillWorldObjectContextMenu.Remove(hooks.fill)
    end
    Events.OnPreFillWorldObjectContextMenu.Add(onPreFillWorldObjectContextMenu)
    Events.OnFillWorldObjectContextMenu.Add(onFillWorldObjectContextMenu)
    hooks.preFill = onPreFillWorldObjectContextMenu
    hooks.fill = onFillWorldObjectContextMenu
    if not hooks.reported then
        print(getText("IGUI_NPCFW_ContextMenu_NpcfwProjectRemnantsContextMenuHooksRegistered"))
        hooks.reported = true
    end
end

if NPCFW_ContextMenuHooks.install then
    Events.OnGameStart.Remove(NPCFW_ContextMenuHooks.install)
end
NPCFW_ContextMenuHooks.install = installNPCFWContextMenuHooks
installNPCFWContextMenuHooks()
Events.OnGameStart.Add(installNPCFWContextMenuHooks)

-- Medical checks must follow moving NPC targets.
local function installNPCFWMedicalHooks()
    NPCFW_MedicalHooks = NPCFW_MedicalHooks or {}
    if NPCFW_MedicalHooks.installed then return end
    NPCFW_MedicalHooks.installed = true

    if ISHealthPanel and ISHealthPanel.canPerformMedicalCheck then
        local origCanPerformMedicalCheck = ISHealthPanel.canPerformMedicalCheck
        ISHealthPanel.canPerformMedicalCheck = function(target, requester)
            if not target or not requester then return false end
            if isPartyMedicalTarget(target) then
                if target:isSeatedInVehicle() and requester:isSeatedInVehicle() and target:getVehicle() == requester:getVehicle() then
                    return true
                end
                local square = target:getCurrentSquare()
                return square ~= nil and luautils.walkAdj(requester, square)
            end
            return origCanPerformMedicalCheck(target, requester)
        end

        local origDidPatientMove = ISHealthPanel.DidPatientMove
        ISHealthPanel.DidPatientMove = function(doctor, patient, patientX, patientY)
            if isPartyMedicalTarget(patient) then
                if not doctor or not patient then return true end
                if ISHealthPanel.IsCharactersInSameCar(doctor, patient) then return false end
                return (math.abs(patient:getX() - doctor:getX()) > 2)
                    or (math.abs(patient:getY() - doctor:getY()) > 2)
            end
            return origDidPatientMove(doctor, patient, patientX, patientY)
        end

        local origHealthPanelUpdate = ISHealthPanel.update
        ISHealthPanel.update = function(self)
            if self.otherPlayer and isPartyMedicalTarget(self.character) then
                self.characterX = self.character:getX()
                self.characterY = self.character:getY()
                self.otherPlayerX = self.otherPlayer:getX()
                self.otherPlayerY = self.otherPlayer:getY()
            end
            return origHealthPanelUpdate(self)
        end
    end

    if ISMedicalCheckAction and ISMedicalCheckAction.isValid then
        local origIsValid = ISMedicalCheckAction.isValid
        ISMedicalCheckAction.isValid = function(self)
            if self.otherPlayer and isPartyMedicalTarget(self.otherPlayer) then
                return true
            end
            return origIsValid(self)
        end
    end
end

installNPCFWMedicalHooks()
Events.OnGameStart.Add(installNPCFWMedicalHooks)
