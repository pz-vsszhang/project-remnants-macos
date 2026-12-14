-- Party inventory viewer with controlled drag/drop transfers.

require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/ISInventoryPage"
require "ISUI/ISInventoryPane"
require "Hotbar/ISHotbar"
require "TimedActions/ISBaseTimedAction"
require "TimedActions/ISAttachItemHotbar"
require "TimedActions/ISDetachItemHotbar"
require "TimedActions/ISEquipWeaponAction"
require "TimedActions/ISUnequipAction"
require "TimedActions/ISTransferAction"
require "NPCFW_UIScale"

NPCFW_PartyInventoryUI = ISPanel:derive("NPCFW_PartyInventoryUI")

NPCFW_PartyInventoryUI.instance = nil

NPCFW_PartyInventoryUI.BASE_PADDING = 8
NPCFW_PartyInventoryUI.BASE_HEADER_HEIGHT = 30
NPCFW_PartyInventoryUI.BASE_PANEL_GAP = 8
NPCFW_PartyInventoryUI.BASE_DESIRED_PANEL_WIDTH = 330
NPCFW_PartyInventoryUI.BASE_MIN_PANEL_WIDTH = 220
NPCFW_PartyInventoryUI.BASE_WINDOW_HEIGHT = 540
NPCFW_PartyInventoryUI.BASE_SIDE_MARGIN = 40
NPCFW_PartyInventoryUI.BASE_BOTTOM_MARGIN = 150
NPCFW_PartyInventoryUI.BASE_SCREEN_MARGIN = 20
NPCFW_PartyInventoryUI.BASE_CLOSE_SIZE = 22
NPCFW_PartyInventoryUI.PADDING = NPCFW_PartyInventoryUI.BASE_PADDING
NPCFW_PartyInventoryUI.HEADER_HEIGHT = NPCFW_PartyInventoryUI.BASE_HEADER_HEIGHT
NPCFW_PartyInventoryUI.PANEL_GAP = NPCFW_PartyInventoryUI.BASE_PANEL_GAP
NPCFW_PartyInventoryUI.DESIRED_PANEL_WIDTH = NPCFW_PartyInventoryUI.BASE_DESIRED_PANEL_WIDTH
NPCFW_PartyInventoryUI.MIN_PANEL_WIDTH = NPCFW_PartyInventoryUI.BASE_MIN_PANEL_WIDTH
NPCFW_PartyInventoryUI.WINDOW_HEIGHT = NPCFW_PartyInventoryUI.BASE_WINDOW_HEIGHT
NPCFW_PartyInventoryUI.SIDE_MARGIN = NPCFW_PartyInventoryUI.BASE_SIDE_MARGIN
NPCFW_PartyInventoryUI.BOTTOM_MARGIN = NPCFW_PartyInventoryUI.BASE_BOTTOM_MARGIN
NPCFW_PartyInventoryUI.SCREEN_MARGIN = NPCFW_PartyInventoryUI.BASE_SCREEN_MARGIN
NPCFW_PartyInventoryUI.CLOSE_SIZE = NPCFW_PartyInventoryUI.BASE_CLOSE_SIZE
NPCFW_PartyInventoryUI.TRANSFER_RANGE_SQ = 2.0 * 2.0
NPCFW_PartyInventoryUI.TRANSFER_TIMEOUT_TICKS = 1800
NPCFW_PartyInventoryUI.DROP_REFRESH_TICKS = 600
NPCFW_PartyInventoryUI.DROP_REFRESH_INTERVAL_TICKS = 10
NPCFW_PartyInventoryUI.pendingTransfers = NPCFW_PartyInventoryUI.pendingTransfers or {}
NPCFW_PartyInventoryUI.pendingRefreshTicks = NPCFW_PartyInventoryUI.pendingRefreshTicks or 0
NPCFW_PartyInventoryUI.pendingRefreshInterval = NPCFW_PartyInventoryUI.pendingRefreshInterval or 0

function NPCFW_PartyInventoryUI.RefreshScale()
    NPCFW_PartyInventoryUI.PADDING = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_PADDING)
    NPCFW_PartyInventoryUI.HEADER_HEIGHT = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_HEADER_HEIGHT)
    NPCFW_PartyInventoryUI.PANEL_GAP = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_PANEL_GAP)
    NPCFW_PartyInventoryUI.DESIRED_PANEL_WIDTH = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_DESIRED_PANEL_WIDTH)
    NPCFW_PartyInventoryUI.MIN_PANEL_WIDTH = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_MIN_PANEL_WIDTH)
    NPCFW_PartyInventoryUI.WINDOW_HEIGHT = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_WINDOW_HEIGHT)
    NPCFW_PartyInventoryUI.SIDE_MARGIN = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_SIDE_MARGIN)
    NPCFW_PartyInventoryUI.BOTTOM_MARGIN = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_BOTTOM_MARGIN)
    NPCFW_PartyInventoryUI.SCREEN_MARGIN = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_SCREEN_MARGIN)
    NPCFW_PartyInventoryUI.CLOSE_SIZE = NPCFW_UIScale.px(NPCFW_PartyInventoryUI.BASE_CLOSE_SIZE)
end

NPCFW_PartyInventoryUI.RefreshScale()

local completeQueuedItemOperation
local refreshVisibleInventories

local function getDisplayName(char)
    if not char then return getText("IGUI_NPCFW_Common_Unknown") end

    local okName, username = pcall(function() return char:getUsername() end)
    if okName and username and username ~= "" then return username end

    local okDesc, desc = pcall(function() return char:getDescriptor() end)
    if okDesc and desc then
        local firstName = ""
        local lastName = ""

        local okFirst, first = pcall(function() return desc:getForename() end)
        if okFirst and first then firstName = first end

        local okLast, last = pcall(function() return desc:getSurname() end)
        if okLast and last then lastName = last end

        local fullName = (firstName .. " " .. lastName):gsub("^%s+", ""):gsub("%s+$", "")
        if fullName ~= "" then return fullName end
    end

    return getText("IGUI_NPCFW_Common_Unknown")
end

local function getRootInventory(char)
    if not char or not char.getInventory then return nil end
    local ok, inv = pcall(function() return char:getInventory() end)
    if ok then return inv end
    return nil
end

local function clearDragForPane(pane)
    if pane then
        pane.dragging = nil
        pane.dragStarted = false
        pane.draggingMarquis = false
        if pane.draggedItems then
            pcall(function() pane.draggedItems:reset() end)
        end
    end

    if ISMouseDrag and ISMouseDrag.draggingFocus == pane then
        ISMouseDrag.dragging = nil
        ISMouseDrag.draggingFocus = nil
    end
end

local function clearAnyMouseDrag()
    if ISMouseDrag then
        ISMouseDrag.dragging = nil
        ISMouseDrag.draggingFocus = nil
    end
end

local function isEquippedContainer(owner, item)
    if not owner or not item then return false end

    local okCategory, category = pcall(function() return item:getCategory() end)
    if not okCategory or category ~= "Container" then return false end

    local okEquipped, equipped = pcall(function() return owner:isEquipped(item) end)
    return okEquipped and equipped == true
end

local function isKeyRing(item)
    if not item then return false end

    if ItemType and item.isItemType then
        local okItemType, result = pcall(function() return item:isItemType(ItemType.KEY_RING) end)
        if okItemType and result then return true end
    end

    if ItemTag and item.hasTag then
        local okTag, result = pcall(function() return item:hasTag(ItemTag.KEY_RING) end)
        if okTag and result then return true end
    end

    return false
end

local function withCharacterOwner(owner, playerNum, callback, ...)
    if not owner then return callback(...) end

    local originalGetSpecificPlayer = getSpecificPlayer
    getSpecificPlayer = function(index)
        if playerNum ~= nil and index == playerNum then
            return owner
        end
        return originalGetSpecificPlayer(index)
    end

    local ok, result = pcall(callback, ...)
    getSpecificPlayer = originalGetSpecificPlayer

    if not ok then error(result) end
    return result
end

local function withInventoryOwner(pane, callback, ...)
    local owner = pane and (pane.ownerCharacter or (pane.parent and pane.parent.ownerCharacter))
    return withCharacterOwner(owner, pane and pane.player, callback, pane, ...)
end

local function withInventoryContextOwner(pane, callback, ...)
    local owner = pane and (pane.ownerCharacter or (pane.parent and pane.parent.ownerCharacter))
    local hotbar = pane and (pane.ownerHotbar or (pane.parent and pane.parent.ownerHotbar))
    if not hotbar then
        return withCharacterOwner(owner, pane and pane.player, callback, ...)
    end

    local originalGetPlayerHotbar = getPlayerHotbar
    getPlayerHotbar = function(index)
        if pane.player ~= nil and index == pane.player then return hotbar end
        return originalGetPlayerHotbar(index)
    end

    local ok, result = pcall(withCharacterOwner, owner, pane.player, callback, ...)
    getPlayerHotbar = originalGetPlayerHotbar
    if not ok then error(result) end
    return result
end

local function withActionHotbar(action, callback, ...)
    if not action or not action.hotbar or not action.character then
        return callback(action, ...)
    end

    local originalGetPlayerHotbar = getPlayerHotbar
    getPlayerHotbar = function(index)
        if index == action.character:getPlayerNum() then return action.hotbar end
        return originalGetPlayerHotbar(index)
    end

    local ok, result = pcall(callback, action, ...)
    getPlayerHotbar = originalGetPlayerHotbar
    if not ok then error(result) end
    return result
end

local function runOwnerContextCallback(pane, callback, ...)
    if ISInventoryPaneContextMenu
            and callback == ISInventoryPaneContextMenu.onDropItems then
        local hotbar = pane and (pane.ownerHotbar or (pane.parent and pane.parent.ownerHotbar))
        local items = select(1, ...)
        if hotbar and items then
            for _, item in ipairs(ISInventoryPane.getActualItems(items)) do
                if hotbar:isInHotbar(item) then hotbar:removeItem(item, false) end
            end
        end
    end
    return withInventoryContextOwner(pane, callback, ...)
end

local function installOwnerHotbarActionHooks()
    if ISAttachItemHotbar and not ISAttachItemHotbar.NPCFW_partyInventoryAnimEvent then
        ISAttachItemHotbar.NPCFW_partyInventoryAnimEvent = ISAttachItemHotbar.animEvent
        ISAttachItemHotbar.animEvent = function(self, event, parameter)
            return withActionHotbar(self,
                ISAttachItemHotbar.NPCFW_partyInventoryAnimEvent, event, parameter)
        end
    end
    if ISDetachItemHotbar and not ISDetachItemHotbar.NPCFW_partyInventoryAnimEvent then
        ISDetachItemHotbar.NPCFW_partyInventoryAnimEvent = ISDetachItemHotbar.animEvent
        ISDetachItemHotbar.animEvent = function(self, event, parameter)
            return withActionHotbar(self,
                ISDetachItemHotbar.NPCFW_partyInventoryAnimEvent, event, parameter)
        end
    end
    if ISEquipWeaponAction and not ISEquipWeaponAction.NPCFW_partyInventoryAnimEvent then
        ISEquipWeaponAction.NPCFW_partyInventoryAnimEvent = ISEquipWeaponAction.animEvent
        ISEquipWeaponAction.animEvent = function(self, event, parameter)
            return withActionHotbar(self,
                ISEquipWeaponAction.NPCFW_partyInventoryAnimEvent, event, parameter)
        end
    end
    if ISEquipWeaponAction and not ISEquipWeaponAction.NPCFW_partyInventoryPerform then
        ISEquipWeaponAction.NPCFW_partyInventoryPerform = ISEquipWeaponAction.perform
        ISEquipWeaponAction.perform = function(self)
            return withActionHotbar(self, ISEquipWeaponAction.NPCFW_partyInventoryPerform)
        end
    end
end

installOwnerHotbarActionHooks()

local function wrapOwnerContextCallbacks(pane, context)
    local owner = pane and (pane.ownerCharacter or (pane.parent and pane.parent.ownerCharacter))
    if not owner or not context then return end

    local menus = {}
    for _, subMenu in pairs(context.instanceMap or {}) do
        table.insert(menus, subMenu)
    end
    table.insert(menus, context)

    if owner ~= getSpecificPlayer(pane.player) then
        for _, menu in ipairs(menus) do
            local changed = false
            for index = #(menu.options or {}), 1, -1 do
                local option = menu.options[index]
                local callback = option and option.onSelect
                local subMenu = option and option.subOption
                    and context:getSubMenu(option.subOption) or nil
                local isPlace = (ISMoveableContextMenu
                        and callback == ISMoveableContextMenu.openMovableCursor)
                    or (ISInventoryPaneContextMenu
                        and callback == ISInventoryPaneContextMenu.onPlaceItemOnGround)
                    or (subMenu and subMenu:isEmpty())
                if isPlace then
                    table.insert(menu.optionPool, option)
                    table.remove(menu.options, index)
                    changed = true
                end
            end
            if changed then
                menu.numOptions = #menu.options + 1
                menu:calcHeight()
                menu:setWidth(menu:calcWidth())
            end
        end
    end

    local function wrapMenu(menu)
        for _, option in ipairs(menu and menu.options or {}) do
            if type(option.onSelect) == "function" then
                local onSelect = option.onSelect
                option.onSelect = function(...)
                    return runOwnerContextCallback(pane, onSelect, ...)
                end
            end
        end
    end

    for _, menu in ipairs(menus) do wrapMenu(menu) end
end

local function createOwnerHotbar(owner, playerNum)
    if not owner or not ISHotbar then return nil end
    if owner == getSpecificPlayer(playerNum) then return getPlayerHotbar(playerNum) end
    local ok, hotbar = pcall(function() return ISHotbar:new(owner) end)
    return ok and hotbar or nil
end

local function fitOwnerPageTitle(page, text)
    local value = tostring(text or "")
    if not page or not page.width then return value end
    local font = page.font or UIFont.Small
    local okWidth, maxWidth = pcall(function()
        local offset = (5 - getCore():getOptionFontSizeReal()) * 2
        local startX = page.infoButton:getRight() + offset
        local weightWid = getTextManager():MeasureStringX(
            UIFont.Small, "9999.99 / 9999") + 30
        return (page.width - 20 - weightWid) - startX
    end)
    if not okWidth or type(maxWidth) ~= "number" or maxWidth <= 0 then
        return value
    end
    if getTextManager():MeasureStringX(font, value) <= maxWidth then
        return value
    end
    while #value > 1 do
        value = string.sub(value, 1, #value - 1)
        if getTextManager():MeasureStringX(font, value .. "...") <= maxWidth then
            return value .. "..."
        end
    end
    return "..."
end

local function setOwnerPageTitle(page, ownerName, containerName)
    if not page then return end
    local title = tostring(ownerName or "")
    if containerName and containerName ~= "" then
        title = title .. " - " .. tostring(containerName)
    end
    page.title = fitOwnerPageTitle(page, title)
end

function NPCFW_PartyInventoryUI.refreshOwnerInventoryPane(self)
    return withInventoryOwner(self, ISInventoryPane.refreshContainer)
end

function NPCFW_PartyInventoryUI.renderOwnerInventoryDetails(self, doDragged)
    return withInventoryOwner(self, ISInventoryPane.renderdetails, doDragged)
end

function NPCFW_PartyInventoryUI.updateOwnerInventoryPageFrame(self)
    return withInventoryOwner(self, ISInventoryPage.update)
end

function NPCFW_PartyInventoryUI.prerenderOwnerInventoryPage(self)
    return withInventoryOwner(self, ISInventoryPage.prerender)
end

function NPCFW_PartyInventoryUI.selectOwnerInventoryContainer(self, button)
    return withInventoryOwner(self, ISInventoryPage.selectContainer, button)
end

function NPCFW_PartyInventoryUI.selectOwnerButtonForContainer(self, container)
    return withInventoryOwner(self, ISInventoryPage.selectButtonForContainer, container)
end

local function resolvePaneOwner(pane)
    if not pane then return nil end
    if pane.ownerCharacter then return pane.ownerCharacter end
    if pane.inventoryPage and pane.inventoryPage.ownerCharacter then return pane.inventoryPage.ownerCharacter end
    if pane.parent and pane.parent.ownerCharacter then return pane.parent.ownerCharacter end
    if pane.parent and pane.parent.parent and pane.parent.parent.ownerCharacter then return pane.parent.parent.ownerCharacter end

    local playerNum = pane.player
    if playerNum == nil and pane.parent then playerNum = pane.parent.player end
    if playerNum ~= nil then
        local ok, player = pcall(function() return getSpecificPlayer(playerNum) end)
        if ok then return player end
    end

    return nil
end

local function isContainerInCharacterInventory(container, owner)
    if not container or not owner then return false end
    local ok, result = pcall(function() return container:isInCharacterInventory(owner) end)
    return ok and result == true
end

local function isDeadCharacter(character)
    if not character then return true end
    local okDead, dead = pcall(function() return character:isDead() end)
    return okDead and dead == true
end

local function areSamePartyGroup(left, right)
    if not left or not right then return false end
    if left == right then return true end
    if not npcfwArePartyMembersLinked then return false end
    local ok, linked = pcall(function()
        return npcfwArePartyMembersLinked(left, right)
    end)
    return ok and linked == true
end

local function isEquippedItem(owner, item)
    if not owner or not item then return false end

    local okEquipped, equipped = pcall(function() return owner:isEquipped(item) end)
    if okEquipped and equipped then return true end

    local okHand, hand = pcall(function() return owner:isHandItem(item) end)
    if okHand and hand then return true end

    local okPrimary, primary = pcall(function() return owner:getPrimaryHandItem() end)
    if okPrimary and primary == item then return true end

    local okSecondary, secondary = pcall(function() return owner:getSecondaryHandItem() end)
    if okSecondary and secondary == item then return true end

    local okWorn, worn = pcall(function()
        return owner:getWornItems() and owner:getWornItems():contains(item)
    end)
    return okWorn and worn == true
end

local function isAttachedItem(owner, item)
    if not owner or not item then return false end

    local okSlot, slot = pcall(function() return item:getAttachedSlot() end)
    if not okSlot or not slot or slot <= -1 then return false end

    local okAttached, attached = pcall(function() return owner:isAttachedItem(item) end)
    if okAttached and attached then return true end

    return true
end

local function detachBeforeMove(owner, item)
    if not owner or not item or not isAttachedItem(owner, item) then return false end

    pcall(function() owner:removeAttachedItem(item) end)
    pcall(function() item:setAttachedSlot(-1) end)
    pcall(function() item:setAttachedSlotType(nil) end)
    pcall(function() item:setAttachedToModel(nil) end)
    return true
end

NPCFW_PartyInventoryQueuedItemAction = ISBaseTimedAction:derive("NPCFW_PartyInventoryQueuedItemAction")

function NPCFW_PartyInventoryQueuedItemAction:isValid()
    local operation = self.operation
    if not operation or not operation.item or not operation.sourceOwner then return false end
    if isDeadCharacter(operation.sourceOwner) then return false end
    if operation.kind == "transfer" and isDeadCharacter(operation.recipientOwner) then return false end

    local okContainer, container = pcall(function() return operation.item:getContainer() end)
    return okContainer and container ~= nil
end

function NPCFW_PartyInventoryQueuedItemAction:start()
    if self.item then
        pcall(function() self.item:setJobType(self.jobType or getText("IGUI_NPCFW_PartyInventoryUI_MovingItem")) end)
        pcall(function() self.item:setJobDelta(0.0) end)
    end
end

function NPCFW_PartyInventoryQueuedItemAction:perform()
    if self.item then pcall(function() self.item:setJobDelta(0.0) end) end

    if completeQueuedItemOperation then
        pcall(function() completeQueuedItemOperation(self.operation) end)
    end

    NPCFW_PartyInventoryUI.requestRefresh(120)
    refreshVisibleInventories()
    ISBaseTimedAction.perform(self)
end

function NPCFW_PartyInventoryQueuedItemAction:new(character, operation)
    local o = ISBaseTimedAction.new(self, character)
    o.operation = operation
    o.item = operation and operation.item or nil
    o.maxTime = 1
    o.stopOnWalk = false
    o.stopOnRun = false
    o.stopOnAim = false
    o.jobType = operation and operation.jobType or getText("IGUI_NPCFW_PartyInventoryUI_MovingItem")
    return o
end

local function getDistanceSq(a, b)
    if not a or not b then return math.huge end

    local ok, dx, dy, dz = pcall(function()
        return a:getX() - b:getX(), a:getY() - b:getY(), a:getZ() - b:getZ()
    end)
    if not ok then return math.huge end
    if math.floor(dz or 0) ~= 0 then return math.huge end

    return (dx * dx) + (dy * dy)
end

local function isControlledCharacter(character)
    local active = getSpecificPlayer(0)
    return active ~= nil and character == active
end

local function showTransferNote(message, r, g, b)
    local player = getSpecificPlayer(0)
    if player and player.setHaloNote then
        pcall(function() player:setHaloNote(message, r or 200, g or 220, b or 255, 300) end)
    end
end

local function isTransferableItem(sourceOwner, recipientOwner, destContainer, item)
    if not sourceOwner or not recipientOwner then return false end
    if isDeadCharacter(sourceOwner) or isDeadCharacter(recipientOwner) then return false end
    if sourceOwner ~= recipientOwner
            and not areSamePartyGroup(sourceOwner, recipientOwner) then return false end
    if not item or not item.getContainer then return false end
    if not isContainerInCharacterInventory(destContainer, recipientOwner) then return false end

    local okSrc, srcContainer = pcall(function() return item:getContainer() end)
    if not okSrc or not srcContainer or srcContainer == destContainer then return false end

    local okInside, inside = pcall(function() return destContainer:isInside(item) end)
    if okInside and inside then return false end

    local okAllowed, allowed = pcall(function() return destContainer:isItemAllowed(item) end)
    if okAllowed and not allowed then return false end

    local okRoom, hasRoom = pcall(function() return destContainer:hasRoomFor(recipientOwner, item) end)
    if okRoom and not hasRoom then return false end

    return true, srcContainer
end

local function collectTransferEntries(sourceOwner, recipientOwner, destContainer, dragging)
    local entries = {}
    if not dragging or #dragging == 0 then return entries end

    local actualItems = ISInventoryPane.getActualItems(dragging)
    for _, item in ipairs(actualItems) do
        local ok, srcContainer = isTransferableItem(sourceOwner, recipientOwner, destContainer, item)
        if ok then
            table.insert(entries, { item = item, srcContainer = srcContainer })
        end
    end

    return entries
end

local function clearHandledDrag(sourcePane)
    clearDragForPane(sourcePane)
    clearAnyMouseDrag()
end

local function isOwnedPane(pane)
    if not pane then return false end
    if pane.ownerCharacter or pane.ownerHotbar then return true end
    if pane.inventoryPage and pane.inventoryPage.ownerCharacter then return true end
    if pane.parent and pane.parent.ownerCharacter then return true end
    if pane.parent and pane.parent.parent and pane.parent.parent.ownerCharacter then return true end
    return false
end

local function dragFromOwnedPane()
    if not ISMouseDrag or not ISMouseDrag.dragging or #ISMouseDrag.dragging == 0 then return false end
    return isOwnedPane(ISMouseDrag.draggingFocus)
end

local function installForeignDropGuard()
    if not ISHotbar or ISHotbar.NPCFW_partyInventoryBlockForeignDrop then return end
    ISHotbar.NPCFW_partyInventoryBlockForeignDrop = true

    local originalOnMouseUp = ISHotbar.onMouseUp
    ISHotbar.onMouseUp = function(self, x, y)
        if dragFromOwnedPane() then
            local dragOwner = resolvePaneOwner(ISMouseDrag.draggingFocus)
            local hotbarOwner = self and (self.chr or self.character)
            if dragOwner and hotbarOwner and dragOwner ~= hotbarOwner then
                showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_DropOntoAPartyMemberInventory"),
                    255, 220, 120)
                clearAnyMouseDrag()
                return
            end
        end
        return originalOnMouseUp(self, x, y)
    end
end

local function getPanePlayerNum(pane)
    local playerNum = pane and pane.player
    if playerNum == nil and pane and pane.inventoryPage then playerNum = pane.inventoryPage.player end
    if playerNum == nil then playerNum = 0 end
    return playerNum
end

local function getFloorContainerForPane(pane)
    if not ISInventoryPage or not ISInventoryPage.GetFloorContainer then return nil end
    local ok, container = pcall(function() return ISInventoryPage.GetFloorContainer(getPanePlayerNum(pane)) end)
    if ok then return container end
    return nil
end

local function isGroundDroppable(item)
    if not item then return false end

    local okFavorite, favorite = pcall(function() return item:isFavorite() end)
    if okFavorite and favorite then return false end

    if instanceof(item, "Moveable") then
        local okDrop, canDrop = pcall(function() return item:CanBeDroppedOnFloor() end)
        return okDrop and canDrop == true
    end

    return true
end

local function queueUnequipThenOperation(owner, item, operation)
    if not owner or not item or not operation or not isEquippedItem(owner, item) then return false end
    if not ISUnequipAction or not ISTimedActionQueue then return false end

    operation.sourceOwner = operation.sourceOwner or owner
    operation.item = item

    ISTimedActionQueue.add(ISUnequipAction:new(owner, item, 50, "drop"))
    ISTimedActionQueue.add(NPCFW_PartyInventoryQueuedItemAction:new(owner, operation))
    return true
end

local function dropItemToOwnerGround(owner, floorContainer, item)
    if not owner or not floorContainer or not item then return false end
    if not isGroundDroppable(item) then return false end
    if isEquippedItem(owner, item) then return false end

    local okContainer, srcContainer = pcall(function() return item:getContainer() end)
    if not okContainer or not srcContainer then return false end

    local okContains, contains = pcall(function() return srcContainer:contains(item) end)
    if not okContains or not contains then return false end

    detachBeforeMove(owner, item)

    local okSquare, square = pcall(function()
        return ISTransferAction:getNotFullFloorSquare(owner, item, floorContainer)
    end)
    if not okSquare or not square then return false end

    local okTransfer = pcall(function()
        ISTransferAction:transferItem(owner, item, srcContainer, floorContainer, square)
    end)

    if okTransfer then
        pcall(function() srcContainer:setDrawDirty(true) end)
        pcall(function() srcContainer:setHasBeenLooted(true) end)
        pcall(function() floorContainer:setDrawDirty(true) end)
        return true
    end

    return false
end

local function transferItemBetweenOwners(sourceOwner, recipientOwner, destContainer, item)
    if not sourceOwner or not recipientOwner or not destContainer or not item then return false end
    if isEquippedItem(sourceOwner, item) then return false end

    local okTransferable, srcContainer = isTransferableItem(sourceOwner, recipientOwner, destContainer, item)
    if not okTransferable or not srcContainer then return false end

    detachBeforeMove(sourceOwner, item)

    pcall(function() srcContainer:setDrawDirty(true) end)
    local okMove = pcall(function()
        ISTransferAction:transferItem(sourceOwner, item, srcContainer, destContainer, nil)
    end)
    if not okMove then return false end

    pcall(function() srcContainer:setHasBeenLooted(true) end)
    pcall(function() destContainer:setDrawDirty(true) end)
    return true
end

completeQueuedItemOperation = function(operation)
    if not operation or not operation.kind or not operation.item then return false end

    if operation.kind == "drop" then
        return dropItemToOwnerGround(operation.sourceOwner, operation.floorContainer, operation.item)
    end

    if operation.kind == "transfer" then
        return transferItemBetweenOwners(
            operation.sourceOwner,
            operation.recipientOwner,
            operation.destContainer,
            operation.item
        )
    end

    return false
end

function NPCFW_PartyInventoryUI.dropDraggedItemsToGround(sourcePane)
    if not (ISMouseDrag and ISMouseDrag.dragging and #ISMouseDrag.dragging > 0) then return false end
    if ISMouseDrag.draggingFocus ~= sourcePane then return false end

    local owner = resolvePaneOwner(sourcePane)
    local floorContainer = getFloorContainerForPane(sourcePane)
    if not owner or not floorContainer then return false end

    local dropped = 0
    local queued = 0
    local dragging = ISInventoryPane.getActualItems(ISMouseDrag.dragging)
    for _, item in ipairs(dragging) do
        if isEquippedItem(owner, item) then
            if queueUnequipThenOperation(owner, item, {
                    kind = "drop",
                    floorContainer = floorContainer,
                    jobType = getText("IGUI_NPCFW_PartyInventoryUI_DroppingItem")
            }) then
                queued = queued + 1
            end
        elseif dropItemToOwnerGround(owner, floorContainer, item) then
            dropped = dropped + 1
        end
    end

    if sourcePane.selected then table.wipe(sourcePane.selected) end
    clearHandledDrag(sourcePane)
    NPCFW_PartyInventoryUI.requestRefresh(90)
    refreshVisibleInventories()

    if dropped == 0 and queued == 0 then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_NoItemCouldBeDropped"), 255, 180, 120)
    elseif queued > 0 then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_UnequippingBeforeDrop"), 180, 220, 255)
    end

    return true
end

refreshVisibleInventories = function()
    ISInventoryPage.renderDirty = true

    local ui = NPCFW_PartyInventoryUI.instance
    if ui and ui.pages then
        for _, page in ipairs(ui.pages) do
            pcall(function() page:refreshBackpacks() end)
            if page.inventoryPane then
                pcall(function() page.inventoryPane:refreshContainer() end)
            end
            pcall(function() page:refreshWeight() end)
            pcall(function() page:updateItemCount() end)
        end
    end

    pcall(function()
        local pdata = getPlayerData(0)
        if pdata and pdata.playerInventory then pdata.playerInventory:refreshBackpacks() end
        if pdata and pdata.lootInventory then pdata.lootInventory:refreshBackpacks() end
    end)
end

function NPCFW_PartyInventoryUI.requestRefresh(ticks)
    NPCFW_PartyInventoryUI.pendingRefreshTicks = math.max(
        NPCFW_PartyInventoryUI.pendingRefreshTicks or 0,
        ticks or NPCFW_PartyInventoryUI.DROP_REFRESH_TICKS
    )
    NPCFW_PartyInventoryUI.pendingRefreshInterval = 0
end

function NPCFW_PartyInventoryUI.updateOwnerInventoryPane(self)
    if self.creatorEditor and ISMouseDrag and ISMouseDrag.draggingFocus == self and not isMouseButtonDown(0) then
        clearHandledDrag(self)
    end
    local outsideDragRelease = ISMouseDrag
            and ISMouseDrag.dragging ~= nil
            and ISMouseDrag.draggingFocus == self
            and not isMouseButtonDown(0)

    local releasedOverFloor = false
    if outsideDragRelease and self.draggedItems then
        self.draggedItems.playerNum = getPanePlayerNum(self)
        local okDrop, _, dropTarget = pcall(function()
            return self.draggedItems:getDropContainer()
        end)
        releasedOverFloor = okDrop and dropTarget == "floor"
    end

    if releasedOverFloor and NPCFW_PartyInventoryUI.dropDraggedItemsToGround(self) then
        return true
    end

    local result = withInventoryOwner(self, ISInventoryPane.update)

    if outsideDragRelease then
        NPCFW_PartyInventoryUI.requestRefresh()
        refreshVisibleInventories()
    end

    return result
end

function NPCFW_PartyInventoryUI.processRefreshes()
    local ticks = NPCFW_PartyInventoryUI.pendingRefreshTicks or 0
    if ticks <= 0 then return end

    NPCFW_PartyInventoryUI.pendingRefreshTicks = ticks - 1
    NPCFW_PartyInventoryUI.pendingRefreshInterval = (NPCFW_PartyInventoryUI.pendingRefreshInterval or 0) - 1
    if NPCFW_PartyInventoryUI.pendingRefreshInterval <= 0 then
        refreshVisibleInventories()
        NPCFW_PartyInventoryUI.pendingRefreshInterval = NPCFW_PartyInventoryUI.DROP_REFRESH_INTERVAL_TICKS
    end
end

function NPCFW_PartyInventoryUI.performTransferRequest(request)
    if not request or not request.entries then return 0 end
    if isDeadCharacter(request.sourceOwner) or isDeadCharacter(request.recipientOwner) then return 0 end

    local handled = 0
    local queued = 0
    for _, entry in ipairs(request.entries) do
        local item = entry.item
        local okTransferable, srcContainer = isTransferableItem(request.sourceOwner, request.recipientOwner, request.destContainer, item)
        if okTransferable and srcContainer then
            if isEquippedItem(request.sourceOwner, item) then
                if queueUnequipThenOperation(request.sourceOwner, item, {
                        kind = "transfer",
                        recipientOwner = request.recipientOwner,
                        destContainer = request.destContainer,
                        jobType = getText("IGUI_NPCFW_PartyInventoryUI_TransferringItem")
                }) then
                    handled = handled + 1
                    queued = queued + 1
                end
            elseif transferItemBetweenOwners(request.sourceOwner, request.recipientOwner, request.destContainer, item) then
                handled = handled + 1
            end
        end
    end

    refreshVisibleInventories()
    if queued > 0 then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_UnequippingBeforeTransfer"), 180, 220, 255)
    end
    return handled
end

function NPCFW_PartyInventoryUI.queueTransfer(sourceOwner, recipientOwner, destContainer, entries)
    if not sourceOwner or not recipientOwner or not destContainer or not entries or #entries == 0 then return false end
    if sourceOwner ~= recipientOwner
            and not areSamePartyGroup(sourceOwner, recipientOwner) then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_ThatCharacterIsNotInYourPartyGroup"), 255, 180, 120)
        return false
    end

    for _, pending in ipairs(NPCFW_PartyInventoryUI.pendingTransfers) do
        if pending.recipientOwner == recipientOwner then
            if pending.sourceOwner == sourceOwner and pending.destContainer == destContainer then
                for _, entry in ipairs(entries) do
                    table.insert(pending.entries, entry)
                end
                return true
            end
            showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_CouldNotOrderRecipientToMove"), 255, 120, 120)
            return false
        end
    end

    local request = {
        sourceOwner = sourceOwner,
        recipientOwner = recipientOwner,
        destContainer = destContainer,
        entries = entries,
        ticks = 0
    }

    if getDistanceSq(recipientOwner, sourceOwner) <= NPCFW_PartyInventoryUI.TRANSFER_RANGE_SQ then
        local moved = NPCFW_PartyInventoryUI.performTransferRequest(request)
        if moved > 0 then
            showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_Transferred") .. tostring(moved) .. getText("IGUI_NPCFW_PartyInventoryUI_ItemS"), 120, 255, 120)
        end
        return moved > 0
    end

    local approach = nil
    if not isControlledCharacter(recipientOwner) and npcfwBeginPartyInventoryApproach then
        local ok, result = pcall(npcfwBeginPartyInventoryApproach, recipientOwner, sourceOwner)
        if ok then approach = result end
    end

    if approach then
        request.approach = approach
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_RecipientMovingCloserForTransfer"), 180, 220, 255)
    elseif isControlledCharacter(recipientOwner) then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_MoveCloserToReceiveTheItem"), 255, 230, 120)
    else
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_CouldNotOrderRecipientToMove"), 255, 120, 120)
        return false
    end

    table.insert(NPCFW_PartyInventoryUI.pendingTransfers, request)
    return true
end

function NPCFW_PartyInventoryUI.processTransfers()
    local pending = NPCFW_PartyInventoryUI.pendingTransfers
    if not pending or #pending == 0 then return end

    for i = #pending, 1, -1 do
        local request = pending[i]
        request.ticks = (request.ticks or 0) + 1

        if request.ticks > NPCFW_PartyInventoryUI.TRANSFER_TIMEOUT_TICKS
                or isDeadCharacter(request.sourceOwner)
                or isDeadCharacter(request.recipientOwner)
                or not areSamePartyGroup(request.sourceOwner, request.recipientOwner) then
            if request.approach and npcfwEndPartyInventoryApproach then
                pcall(npcfwEndPartyInventoryApproach, request.recipientOwner, request.approach)
            end
            table.remove(pending, i)
            showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_TransferCancelled"), 255, 150, 120)
        elseif getDistanceSq(request.recipientOwner, request.sourceOwner) <= NPCFW_PartyInventoryUI.TRANSFER_RANGE_SQ then
            local moved = NPCFW_PartyInventoryUI.performTransferRequest(request)
            if request.approach and npcfwEndPartyInventoryApproach then
                pcall(npcfwEndPartyInventoryApproach, request.recipientOwner, request.approach)
            end
            table.remove(pending, i)
            if moved > 0 then
                showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_Transferred") .. tostring(moved) .. getText("IGUI_NPCFW_PartyInventoryUI_ItemS"), 120, 255, 120)
            else
                showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_NoItemCouldBeTransferred"), 255, 180, 120)
            end
        end
    end
end

function NPCFW_PartyInventoryUI.handleDrop(targetPane, destContainer)
    if ISMouseDrag and ISMouseDrag.draggingFocus and ISMouseDrag.draggingFocus.creatorEditor then
        clearHandledDrag(ISMouseDrag.draggingFocus)
        return true
    end
    if not (ISMouseDrag and ISMouseDrag.dragging and #ISMouseDrag.dragging > 0) then return false end

    local sourcePane = ISMouseDrag.draggingFocus
    local sourceOwner = resolvePaneOwner(sourcePane)
    local recipientOwner = resolvePaneOwner(targetPane)
    if not sourceOwner or not recipientOwner then return false end
    if not destContainer then return false end
    if not isContainerInCharacterInventory(destContainer, recipientOwner) then return false end

    local entries = collectTransferEntries(sourceOwner, recipientOwner, destContainer, ISMouseDrag.dragging)
    clearHandledDrag(sourcePane)

    if #entries == 0 then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_NoItemCouldBeTransferred"), 255, 180, 120)
        return true
    end

    return NPCFW_PartyInventoryUI.queueTransfer(sourceOwner, recipientOwner, destContainer, entries)
end

function NPCFW_PartyInventoryUI.handlePortraitDrop(recipientOwner)
    if ISMouseDrag and ISMouseDrag.draggingFocus and ISMouseDrag.draggingFocus.creatorEditor then
        clearHandledDrag(ISMouseDrag.draggingFocus)
        return true
    end
    if not recipientOwner or not (ISMouseDrag and ISMouseDrag.dragging
            and #ISMouseDrag.dragging > 0) then return false end

    local sourcePane = ISMouseDrag.draggingFocus
    local sourceOwner = resolvePaneOwner(sourcePane)
    local destContainer = getRootInventory(recipientOwner)
    if not sourceOwner or not destContainer then return false end

    if sourceOwner ~= recipientOwner
            and not areSamePartyGroup(sourceOwner, recipientOwner) then
        clearHandledDrag(sourcePane)
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_ThatCharacterIsNotInYourPartyGroup"), 255, 180, 120)
        return true
    end

    local entries = collectTransferEntries(
        sourceOwner, recipientOwner, destContainer, ISMouseDrag.dragging)
    clearHandledDrag(sourcePane)
    if #entries == 0 then
        showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_NoItemCouldBeTransferred"), 255, 180, 120)
        return true
    end

    NPCFW_PartyInventoryUI.queueTransfer(
        sourceOwner, recipientOwner, destContainer, entries)
    return true
end

function NPCFW_PartyInventoryUI.tryHandleExternalPaneDrop(targetPane)
    if ISMouseDrag and ISMouseDrag.draggingFocus and ISMouseDrag.draggingFocus.creatorEditor then
        clearHandledDrag(ISMouseDrag.draggingFocus)
        return true
    end
    if not (NPCFW_PartyInventoryUI.instance and NPCFW_PartyInventoryUI.instance:isVisible()) then return false end
    if not (ISMouseDrag and ISMouseDrag.dragging and #ISMouseDrag.dragging > 0) then return false end

    local sourceOwner = resolvePaneOwner(ISMouseDrag.draggingFocus)
    local targetOwner = resolvePaneOwner(targetPane)
    if not sourceOwner or not targetOwner or sourceOwner == targetOwner then return false end
    if not isContainerInCharacterInventory(targetPane.inventory, targetOwner) then
        if sourceOwner ~= getSpecificPlayer(0) then
            clearHandledDrag(ISMouseDrag.draggingFocus)
            showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_DropOntoAPartyMemberInventory"), 255, 220, 120)
            return true
        end
        return false
    end

    return NPCFW_PartyInventoryUI.handleDrop(targetPane, targetPane.inventory)
end

function NPCFW_PartyInventoryUI.tryHandleExternalPageDrop(page, button)
    if ISMouseDrag and ISMouseDrag.draggingFocus and ISMouseDrag.draggingFocus.creatorEditor then
        clearHandledDrag(ISMouseDrag.draggingFocus)
        return true
    end
    if not (NPCFW_PartyInventoryUI.instance and NPCFW_PartyInventoryUI.instance:isVisible()) then return false end
    if not page or not button or not button.inventory then return false end
    if not (ISMouseDrag and ISMouseDrag.dragging and #ISMouseDrag.dragging > 0) then return false end

    local sourceOwner = resolvePaneOwner(ISMouseDrag.draggingFocus)
    local targetOwner = page.ownerCharacter or getSpecificPlayer(page.player or 0)
    if not sourceOwner or not targetOwner or sourceOwner == targetOwner then return false end
    if not isContainerInCharacterInventory(button.inventory, targetOwner) then
        if sourceOwner ~= getSpecificPlayer(0) then
            clearHandledDrag(ISMouseDrag.draggingFocus)
            showTransferNote(getText("IGUI_NPCFW_PartyInventoryUI_DropOntoAPartyMemberInventory"), 255, 220, 120)
            return true
        end
        return false
    end

    return NPCFW_PartyInventoryUI.handleDrop(page.inventoryPane, button.inventory)
end

function NPCFW_PartyInventoryUI.CalculateGeometry(memberCount)
    NPCFW_PartyInventoryUI.RefreshScale()
    local screenW = getCore():getScreenWidth()
    local screenH = getCore():getScreenHeight()

    local gap = NPCFW_PartyInventoryUI.PANEL_GAP
    local sideMargin = NPCFW_PartyInventoryUI.SIDE_MARGIN
    local maxW = math.max(320, screenW - (sideMargin * 2))
    local maxH = math.max(320, screenH - NPCFW_PartyInventoryUI.BOTTOM_MARGIN)
    local desiredW = NPCFW_PartyInventoryUI.DESIRED_PANEL_WIDTH
    local gapW = gap * math.max(0, memberCount - 1)
    local panelW = desiredW

    if (panelW * memberCount) + gapW > maxW then
        panelW = math.floor((maxW - gapW) / memberCount)
        panelW = math.max(NPCFW_PartyInventoryUI.MIN_PANEL_WIDTH, panelW)
    end

    local totalW = (panelW * memberCount) + gapW + (NPCFW_PartyInventoryUI.PADDING * 2)
    if totalW > screenW - NPCFW_PartyInventoryUI.SCREEN_MARGIN then
        totalW = screenW - NPCFW_PartyInventoryUI.SCREEN_MARGIN
    end

    local totalH = math.min(NPCFW_PartyInventoryUI.WINDOW_HEIGHT, maxH)

    local x = math.floor((screenW - totalW) / 2)
    local y = math.floor((screenH - totalH) / 2)

    return x, y, totalW, totalH, panelW
end

function NPCFW_PartyInventoryUI:new(x, y, width, height, members, panelWidth)
    NPCFW_PartyInventoryUI.RefreshScale()
    local o = ISPanel:new(x, y, width, height)
    setmetatable(o, self)
    self.__index = self

    o.members = members or {}
    o.panelWidth = panelWidth or NPCFW_PartyInventoryUI.DESIRED_PANEL_WIDTH
    o.pages = {}
    o.moveWithMouse = true
    o.minimumWidth = NPCFW_PartyInventoryUI.MIN_PANEL_WIDTH + (NPCFW_PartyInventoryUI.PADDING * 2)
    o.minimumHeight = NPCFW_PartyInventoryUI.HEADER_HEIGHT + NPCFW_UIScale.px(180) + NPCFW_PartyInventoryUI.PADDING
    o.background = false
    o.borderColor = {r=0.35, g=0.35, b=0.35, a=1.0}
    o.backgroundColor = {r=0.02, g=0.02, b=0.025, a=0.92}

    return o
end

function NPCFW_PartyInventoryUI:initialise()
    ISPanel.initialise(self)
end

function NPCFW_PartyInventoryUI:createChildren()
    ISPanel.createChildren(self)
    NPCFW_PartyInventoryUI.RefreshScale()

    local closeSize = NPCFW_PartyInventoryUI.CLOSE_SIZE
    self.closeButton = ISButton:new(self.width - closeSize - NPCFW_PartyInventoryUI.PADDING, NPCFW_UIScale.px(4),
        closeSize, closeSize, getText("IGUI_NPCFW_PartyInventoryUI_X"), self, NPCFW_PartyInventoryUI.onClose)
    self.closeButton:initialise()
    self.closeButton:instantiate()
    self.closeButton.borderColor = {r=0.55, g=0.55, b=0.55, a=0.8}
    self.closeButton.backgroundColor = {r=0.12, g=0.12, b=0.13, a=0.95}
    self.closeButton.backgroundColorMouseOver = {r=0.35, g=0.12, b=0.12, a=0.95}
    self:addChild(self.closeButton)

    local x = NPCFW_PartyInventoryUI.PADDING
    local y = NPCFW_PartyInventoryUI.HEADER_HEIGHT
    local pageH = self.height - y - NPCFW_PartyInventoryUI.PADDING

    for _, member in ipairs(self.members) do
        local page = self:createMemberInventoryPage(member, x, y, self.panelWidth, pageH)
        if page then
            self:addChild(page)
            table.insert(self.pages, page)
        end
        x = x + self.panelWidth + NPCFW_PartyInventoryUI.PANEL_GAP
    end
end

function NPCFW_PartyInventoryUI:createMemberInventoryPage(member, x, y, width, height)
    if not member or not member.character then return nil end

    local inventory = getRootInventory(member.character)
    if not inventory then return nil end

    local page = ISInventoryPage:new(x, y, width, height, inventory, true, 1)
    page.player = 0
    page.creatorEditor = member.creatorEditor
    page.ownerCharacter = member.character
    page.ownerHotbar = createOwnerHotbar(member.character, page.player)
    page.ownerName = member.name or getDisplayName(member.character)
    page.update = NPCFW_PartyInventoryUI.updateOwnerInventoryPageFrame
    page.prerender = NPCFW_PartyInventoryUI.prerenderOwnerInventoryPage
    page.selectContainer = NPCFW_PartyInventoryUI.selectOwnerInventoryContainer
    page.selectButtonForContainer = NPCFW_PartyInventoryUI.selectOwnerButtonForContainer
    page.refreshBackpacks = NPCFW_PartyInventoryUI.refreshMemberInventoryPage
    page.updateContainerHighlight = function() end
    page.dropItemsInContainer = NPCFW_PartyInventoryUI.dropItemsInPartyContainer

    page:initialise()
    page:instantiate()
    page:setPinned()

    if page.closeButton then page.closeButton:setVisible(false) end
    if page.pinButton then page.pinButton:setVisible(false) end
    if page.collapseButton then page.collapseButton:setVisible(false) end
    if page.resizeWidget then page.resizeWidget:setVisible(false) end
    if page.resizeWidget2 then page.resizeWidget2:setVisible(false) end

    if page.controlsUI then
        page:removeChild(page.controlsUI)
        page.controlsUI = nil
    end

    if page.inventoryPane then
        page.inventoryPane.creatorEditor = member.creatorEditor
        page.inventoryPane.ownerCharacter = member.character
        page.inventoryPane.ownerHotbar = page.ownerHotbar
        page.inventoryPane.hotbar = page.ownerHotbar
        page.inventoryPane.update = NPCFW_PartyInventoryUI.updateOwnerInventoryPane
        page.inventoryPane.refreshContainer = NPCFW_PartyInventoryUI.refreshOwnerInventoryPane
        page.inventoryPane.renderdetails = NPCFW_PartyInventoryUI.renderOwnerInventoryDetails
        page.inventoryPane:setHeight(page.height - page.inventoryPane.y - 2)
        NPCFW_PartyInventoryUI.MakePaneReadOnly(page.inventoryPane)
        page.inventoryPane:refreshContainer()
    end

    return page
end

function NPCFW_PartyInventoryUI.dropItemsInPartyContainer(self, button)
    local pane = self and self.inventoryPane
    local destContainer = button and button.inventory or (pane and pane.inventory)
    if NPCFW_PartyInventoryUI.handleDrop(pane, destContainer) then return true end
    return false
end

function NPCFW_PartyInventoryUI.MakePaneReadOnly(pane)
    if not pane then return end

    pane.transferAll = function() end
    pane.lootAll = function() end
    pane.doButtons = function(self)
        if self.contextButton1 then self.contextButton1:setVisible(false) end
        if self.contextButton2 then self.contextButton2:setVisible(false) end
        if self.contextButton3 then self.contextButton3:setVisible(false) end
    end

    pane.onRightMouseUp = function(self, x, y)
        pcall(function()
            withInventoryContextOwner(self, ISInventoryPane.onRightMouseUp, self, x, y)
            wrapOwnerContextCallbacks(self, getPlayerContextMenu(self.player))
        end)
        return true
    end

    pane.onMouseDoubleClick = function(self, x, y)
        if self.vscroll and self:isMouseOverScrollBar() then
            return self.vscroll:onMouseDoubleClick(x - self.vscroll.x, y + self:getYScroll() - self.vscroll.y)
        end

        if self.items and self.mouseOverOption and self.mouseOverOption ~= 0 then
            local row = self.items[self.mouseOverOption]
            if row and not instanceof(row, "InventoryItem") and x < self.column2 then
                self.collapsed[row.name] = not self.collapsed[row.name]
                self:refreshContainer()
            end
        end

        return true
    end

    pane.onMouseDown = function(self, x, y)
        if self.parent then self.parent:bringToTop() end
        pcall(function() withInventoryOwner(self, ISInventoryPane.onMouseDown, x, y) end)
        return true
    end

    pane.onMouseMove = function(self, dx, dy)
        pcall(function() withInventoryOwner(self, ISInventoryPane.onMouseMove, dx, dy) end)
        return true
    end

    pane.onMouseUp = function(self, x, y)
        if NPCFW_PartyInventoryUI.handleDrop(self, self.inventory) then return true end
        self.previousMouseUp = self.mouseOverOption
        clearDragForPane(self)
        clearAnyMouseDrag()
        return true
    end
end

function NPCFW_PartyInventoryUI.refreshMemberInventoryPage(self)
    local owner = self.ownerCharacter
    local rootInventory = getRootInventory(owner)
    if not owner or not rootInventory or not self.inventoryPane then return end

    if self.ownerHotbar then
        pcall(function() self.ownerHotbar:refresh() end)
        pcall(function() self.ownerHotbar:reloadIcons() end)
        self.inventoryPane.ownerHotbar = self.ownerHotbar
        self.inventoryPane.hotbar = self.ownerHotbar
    end

    self.buttonPool = self.buttonPool or {}
    for i, button in ipairs(self.backpacks) do
        self.containerButtonPanel:removeChild(button)
        table.insert(self.buttonPool, i, button)
    end

    self.inventoryPane.lastinventory = self.inventoryPane.inventory
    self.inventoryPane:hideButtons()
    table.wipe(self.backpacks)

    local oldInventory = self.inventoryPane.lastinventory or rootInventory

    local function addContainer(container, texture, name, tooltip)
        if not container then return nil end
        local button = self:addContainerButton(container, texture, name, tooltip)
        button.onRightMouseDown = function() return true end

        local okCapacity, capacity = pcall(function() return container:getEffectiveCapacity(owner) end)
        if okCapacity and capacity then button.capacity = capacity end

        return button
    end

    local mainButton = addContainer(rootInventory, self.invbasic,
        getText("IGUI_InventoryTooltip"), nil)
    if mainButton then
        local okMax, maxWeight = pcall(function() return rootInventory:getMaxWeight() end)
        if okMax and maxWeight then mainButton.capacity = maxWeight end
    end

    local okItems, items = pcall(function() return rootInventory:getItems() end)
    if self.creatorEditor then
        local containers = {}
        local function collect(container)
            local entries = container:getItems()
            for i = 0, entries:size() - 1 do
                local item = entries:get(i)
                if instanceof(item, "InventoryContainer") then
                    table.insert(containers, item)
                    collect(item:getInventory())
                end
            end
        end
        collect(rootInventory)
        for _, item in ipairs(containers) do addContainer(item:getInventory(), item:getTex(), item:getName(), item:getName()) end
    elseif okItems and items then
        for i = 0, items:size() - 1 do
            local item = items:get(i)
            if isEquippedContainer(owner, item) or isKeyRing(item) then
                local okInv, itemInventory = pcall(function() return item:getInventory() end)
                if okInv and itemInventory then
                    local okTex, texture = pcall(function() return item:getTex() end)
                    if not okTex then texture = nil end

                    local okName, itemName = pcall(function() return item:getName() end)
                    if not okName or not itemName then itemName = getText("IGUI_NPCFW_Common_Container") end

                    local button = addContainer(itemInventory, texture, itemName, itemName)
                    if button and item.getVisual and item.getClothingItem then
                        local okTint, tint = pcall(function()
                            if item:getVisual() and item:getClothingItem() then
                                return item:getVisual():getTint(item:getClothingItem())
                            end
                            return nil
                        end)
                        if okTint and tint then
                            button:setTextureRGBA(tint:getRedFloat(), tint:getGreenFloat(), tint:getBlueFloat(), 1.0)
                        end
                    end
                end
            end
        end
    end

    local selectedButton = nil
    for _, button in ipairs(self.backpacks) do
        if button.inventory == oldInventory then
            selectedButton = button
            break
        end
    end
    if not selectedButton then selectedButton = self.backpacks[1] end

    if selectedButton then
        self.inventoryPane.inventory = selectedButton.inventory
        self.inventory = selectedButton.inventory
        self.capacity = selectedButton.capacity
        self.selectedButton = selectedButton
        local containerName = selectedButton.inventory == rootInventory
            and nil or selectedButton.name
        setOwnerPageTitle(self, self.ownerName, containerName)

        for _, button in ipairs(self.backpacks) do
            if button == selectedButton then
                button:setBackgroundRGBA(0.7, 0.7, 0.7, 1.0)
            else
                button:setBackgroundRGBA(0.0, 0.0, 0.0, 0.0)
            end
        end
    else
        self.inventoryPane.inventory = rootInventory
        self.inventory = rootInventory
        setOwnerPageTitle(self, self.ownerName, nil)
    end

    self.inventoryPane:bringToTop()
    self.inventoryPane:refreshContainer()
    self:refreshWeight()
    pcall(function() self:updateItemCount() end)

    if self.containerButtonPanel and #self.backpacks > 0 then
        self.containerButtonPanel:setHeight(self.inventoryPane.height)
        self.containerButtonPanel:setY(self.inventoryPane.y)
        self.containerButtonPanel:setScrollHeight(self.backpacks[#self.backpacks]:getBottom())
    end
end

function NPCFW_PartyInventoryUI:prerender()
    NPCFW_PartyInventoryUI.RefreshScale()
    self:drawRect(0, 0, self.width, self.height, self.backgroundColor.a,
        self.backgroundColor.r, self.backgroundColor.g, self.backgroundColor.b)
    self:drawRectBorder(0, 0, self.width, self.height, 0.85, 0.35, 0.35, 0.35)
    self:drawText(getText("IGUI_NPCFW_PartyInventoryUI_PartyInventory"), NPCFW_PartyInventoryUI.PADDING, NPCFW_UIScale.px(8), 1, 1, 1, 1, NPCFW_UIScale.fontSmall())
end

function NPCFW_PartyInventoryUI:render()
    ISPanel.render(self)
end

function NPCFW_PartyInventoryUI.onClose(target, button)
    NPCFW_PartyInventoryUI.Close()
end

function NPCFW_PartyInventoryUI.BuildMembers()
    local result = {}
    if not NPCFW_PartyUI or not NPCFW_PartyUI.GetPartyCharacters then return result end

    local members = NPCFW_PartyUI.GetPartyCharacters()
    local active = getSpecificPlayer(0)
    for _, member in ipairs(members) do
        if member.character and getRootInventory(member.character)
                and areSamePartyGroup(active, member.character) then
            member.name = getDisplayName(member.character)
            table.insert(result, member)
        end
    end

    return result
end

function NPCFW_PartyInventoryUI.Open()
    NPCFW_PartyInventoryUI.Close()
    NPCFW_PartyInventoryUI.RefreshScale()

    local members = NPCFW_PartyInventoryUI.BuildMembers()
    if #members == 0 then return end

    local x, y, w, h, panelW = NPCFW_PartyInventoryUI.CalculateGeometry(#members)
    local ui = NPCFW_PartyInventoryUI:new(x, y, w, h, members, panelW)
    ui:initialise()
    ui:instantiate()
    ui:addToUIManager()
    ui:setVisible(true)
    ui:bringToTop()

    NPCFW_PartyInventoryUI.instance = ui
end

function NPCFW_PartyInventoryUI.Close()
    local ui = NPCFW_PartyInventoryUI.instance
    if not ui then return end

    for _, page in ipairs(ui.pages or {}) do
        if page.inventoryPane then
            pcall(function() page.inventoryPane:clearWorldObjectHighlights() end)
        end
    end

    ui:setVisible(false)
    ui:removeFromUIManager()
    NPCFW_PartyInventoryUI.instance = nil
end

function NPCFW_PartyInventoryUI.Toggle()
    if NPCFW_PartyInventoryUI.instance and NPCFW_PartyInventoryUI.instance:isVisible() then
        NPCFW_PartyInventoryUI.Close()
    else
        NPCFW_PartyInventoryUI.Open()
    end
end

function NPCFW_PartyInventoryUI.RefreshOpen()
    if NPCFW_PartyInventoryUI.instance and NPCFW_PartyInventoryUI.instance:isVisible() then
        NPCFW_PartyInventoryUI.Open()
    end
end

local function installPartyInventoryDropHooks()
    if ISInventoryPane and not ISInventoryPane.NPCFW_partyInventoryOriginalOnMouseUp then
        ISInventoryPane.NPCFW_partyInventoryOriginalOnMouseUp = ISInventoryPane.onMouseUp
        ISInventoryPane.onMouseUp = function(self, x, y)
            if NPCFW_PartyInventoryUI
                    and NPCFW_PartyInventoryUI.tryHandleExternalPaneDrop
                    and NPCFW_PartyInventoryUI.tryHandleExternalPaneDrop(self) then
                return true
            end
            return ISInventoryPane.NPCFW_partyInventoryOriginalOnMouseUp(self, x, y)
        end
    end

    if ISInventoryPage and not ISInventoryPage.NPCFW_partyInventoryOriginalDropItemsInContainer then
        ISInventoryPage.NPCFW_partyInventoryOriginalDropItemsInContainer = ISInventoryPage.dropItemsInContainer
        ISInventoryPage.dropItemsInContainer = function(self, button)
            if NPCFW_PartyInventoryUI
                    and NPCFW_PartyInventoryUI.tryHandleExternalPageDrop
                    and NPCFW_PartyInventoryUI.tryHandleExternalPageDrop(self, button) then
                return true
            end
            return ISInventoryPage.NPCFW_partyInventoryOriginalDropItemsInContainer(self, button)
        end
    end

    installForeignDropGuard()
end

installPartyInventoryDropHooks()

local function onPartyInventoryTransferTick()
    if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.processTransfers then
        NPCFW_PartyInventoryUI.processTransfers()
    end
    if NPCFW_PartyInventoryUI and NPCFW_PartyInventoryUI.processRefreshes then
        NPCFW_PartyInventoryUI.processRefreshes()
    end
end

if not NPCFW_PartyInventoryUI_TransferTickHooked then
    Events.OnTick.Add(onPartyInventoryTransferTick)
    NPCFW_PartyInventoryUI_TransferTickHooked = true
end
