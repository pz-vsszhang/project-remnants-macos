require "NPCFW_FactionManagementUI"
require "NPCFW_DebugMenu"
require "NPCFW_PartyCreation"
require "NPCFW_CreatorRegistry"
require "ISUI/ISUI3DModel"
require "ISUI/NPCFW_PartyInventoryUI"
require "ISUI/ISContextMenu"
require "ISUI/ISTextBox"
require "ISUI/ISLabel"
require "ISUI/ISInventoryItem"

NPCFW_CreatorUI = NPCFW_FactionManagementUI:derive("NPCFW_CreatorUI")
local UI = NPCFW_CreatorUI
local function T(key)
    local textKey = "IGUI_NPCFW_Creator_" .. key
    return getText(textKey)
end

function NPCFW_CreatorSyncObject(object)
    for index = 0, SGlobalObjects.getSystemCount() - 1 do
        local system = SGlobalObjects.getSystemByIndex(index):getModData()
        if system.isValidIsoObject and system:isValidIsoObject(object) then
            local state = system:getLuaObjectOnSquare(object:getSquare())
            if state and state.stateToIsoObject then state:stateToIsoObject(object) end
        end
    end
end
local function px(n)
    local fit = math.min((getCore():getScreenWidth() - 20) / 900, (getCore():getScreenHeight() - 20) / 640)
    return math.min(NPCFW_UIScale.factionPx(n), math.floor(n * fit + 0.5))
end
local function windowSize()
    return math.min(px(1400), getCore():getScreenWidth() - 20), math.min(px(900), getCore():getScreenHeight() - 20)
end
local jobs = { "NONE", "HAULER", "FARMER", "COOK", "GUARD", "LUMBERJACK" }
local tabs = { "NPCs", "Factions", "Export" }
local function request(op, args)
    if not npcfwCreatorCommand then return { ok = false, error = T("Unavailable") } end
    return npcfwCreatorCommand(op, args or {})
end

local function button(parent, x, y, w, label, callback)
    local b = ISButton:new(x, y, w, px(28), label, parent, function(_, selected) selected.action() end)
    b.action = callback
    b:initialise()
    parent:addChild(b)
    b:setWidth(w)
    b:setTitle(NPCFW_FactionManagementUI.fitText(label, UIFont.Small, w - px(10)))
    if b.title ~= label then b.tooltip = label end
    return b
end

local function label(parent, x, y, text)
    local l = ISLabel:new(x, y, px(24), text, 0.9, 0.9, 0.9, 1, UIFont.Small, true)
    parent:addChild(l)
    return l
end

local function entry(parent, x, y, w, value, height)
    local e = ISTextEntryBox:new(tostring(value or ""), x, y, w, height or px(26))
    e:initialise()
    e:instantiate()
    if height then e:setMultipleLine(true) end
    parent:addChild(e)
    return e
end

local function combo(parent, x, y, w, options, selected)
    local c = ISComboBox:new(x, y, w, px(26), parent, nil)
    c:initialise()
    for i, o in ipairs(options) do
        c:addOptionWithData(o.name or o.id, o.id)
        if o.id == selected then c.selected = i end
    end
    parent:addChild(c)
    return c
end

local function value(c) return c:getOptionData(c.selected) end
local function list(parent, x, y, w, h, callback)
    local l = ISScrollingListBox:new(x, y, w, h)
    l:initialise()
    l:setFont(UIFont.Small, 4)
    l:setOnMouseDownFunction(parent, function(_, item) callback(item) end)
    parent:addChild(l)
    return l
end

function UI:new(x, y, w, h, player)
    local o = ISCollapsableWindow.new(self, x, y, w, h)
    o.player = player
    o.title = T("Title")
    o.resizable = false
    o.tab = "NPCs"
    o.selectedIds = {}
    o.statusText = ""
    o.model = { npcs = {}, factions = {}, presets = {} }
    return o
end

function UI:initialise() ISCollapsableWindow.initialise(self) end

function UI:createChildren()
    ISCollapsableWindow.createChildren(self)
    self.layoutScale = px(100)
    self.sidebarWidth = math.min(px(260), math.floor(self.width * 0.18))
    local sidebar = self.sidebarWidth
    self.tabButtons = {}
    for i, tab in ipairs(tabs) do
        self.tabButtons[i] = button(self, px(12 + (i - 1) * 145), px(35), px(138), T(tab), function()
            if self.picking or not self:flushDraft() then return end
            local faction = self.tab ~= "NPCs" and self.selectedId
                or self.record and self.record.faction
            self.tab = tab
            self.selectedId = tab ~= "NPCs" and faction ~= "" and faction or nil
            self.search:setText("")
            self:refresh()
        end)
    end
    self.search = entry(self, px(12), px(73), sidebar, "")
    self.search.onTextChange = function() self:refreshList() end
    self.roster = list(self, px(12), px(140), sidebar, self.height - px(220), function(record)
        if self.tab == "NPCs" and isCtrlKeyDown() then
            self.selectedIds[record.id] = not self.selectedIds[record.id]
            self:refreshList()
            return
        end
        if not self:flushDraft() then return end
        self.selectedId = record.id
        self:showRecord()
    end)
    self.filter = combo(self, px(12), px(106), sidebar, {
        { id = "ALL", name = T("All") }, { id = "DRAFT", name = T("Drafts") },
        { id = "PLACED", name = T("Deployed") }, { id = "UNASSIGNED", name = T("Unassigned") }
    }, "ALL")
    self.filter.onChange = function() self:refreshList() end
    self.newButton = button(self, px(12), self.height - px(70), (sidebar - px(8)) / 2, T("NewNPC"), function() self:newRecord() end)
    self.duplicateButton = button(self, px(16) + sidebar / 2, self.height - px(70), (sidebar - px(8)) / 2, T("Duplicate"), function()
        if self.tab == "NPCs" and self.selectedId then
            local r = self:call("duplicate", { id = self.selectedId })
            if r.ok then self.selectedId = r.id self:refresh() end
        end
    end)
    self:refresh()
end

function UI:call(op, args)
    local result = request(op, args)
    if result.ok == false then
        local error = tostring(result.error)
        local code, detail = string.match(error, "^([A-Z_]+):?%s*(.*)$")
        local messages = { ITEM_CANNOT_BE_WORN = "CannotWear", EMPTY_BAG_BEFORE_REMOVING = "EmptyBagFirst",
            BAG_CANNOT_CONTAIN_ITSELF = "BagCycle", INVALID_QUANTITY = "InvalidQuantity",
            UPDATE_DEPLOYED_DRAFT = "UpdateBeforeExport", NPC_OUTSIDE_CLAIM = "PlaceInsideClaim" }
        self.statusText = messages[code] and (T(messages[code]) .. (detail ~= "" and (": " .. detail) or "")) or error
    end
    return result
end

function UI:refresh()
    local model = self:call("list")
    if model.ok then self.model = model end
    self.newButton:setTitle(T(self.tab == "NPCs" and "NewNPC" or "NewFaction"))
    self.newButton:setVisible(self.tab ~= "Export")
    self.duplicateButton:setVisible(self.tab == "NPCs")
    self.filter:setVisible(self.tab == "NPCs")
    self:refreshList()
    self:showRecord()
end

function UI:refreshList()
    if not self.roster then return end
    self.roster:clear()
    local query = string.lower(self.search:getText())
    local records = self.tab == "NPCs" and self.model.npcs or self.model.factions
    local filter = value(self.filter)
    for _, record in ipairs(records or {}) do
        local matches = true
        if self.tab == "NPCs" then
            matches = filter == "ALL" or (filter == "DRAFT" and not record.deployed)
                or (filter == "PLACED" and record.deployed)
                or (filter == "UNASSIGNED" and (not record.faction or record.faction == ""))
        end
        local factionName = ""
        for _, f in ipairs(self.model.factions or {}) do if f.id == record.faction then factionName = f.name end end
        if matches and string.find(string.lower(record.name .. " " .. factionName .. " " .. (record.job or "")), query, 1, true) then
            self.roster:addItem((self.selectedIds[record.id] and "[+] " or "") .. record.name, record)
            if record.id == self.selectedId then self.roster.selected = #self.roster.items end
        end
    end
end

function UI:newForm()
    self.inventoryPage, self.draftDue = nil, nil
    if self.previewModel then self.previewModel:setCharacter(nil) self.previewModel = nil end
    if self.form then self:removeChild(self.form) end
    self.exportStatus, self.exportCounts, self.exportDependencies = nil, nil, nil
    local left = self.sidebarWidth + px(24)
    self.form = ISPanel:new(left, px(73), self.width - left - px(16), self.height - px(118))
    self.form:initialise()
    local fixed = self.tab == "NPCs" and self.npcTab == "Inventory"
    self.form:setScrollChildren(not fixed)
    if not fixed then
        self.form:addScrollBars()
        self.form.onMouseWheel = function(panel, del) panel:setYScroll(panel:getYScroll() - del * px(40)) return true end
    end
    self.form.prerender = function(panel)
        ISPanel.prerender(panel)
        panel:setStencilRect(0, 0, panel.width, panel.height)
    end
    self.form.render = function(panel) panel:clearStencilRect() end
    self:addChild(self.form)
    self.fields = {}
    self.formY = px(12)
end

function UI:field(key, val, multiline)
    label(self.form, px(12), self.formY, T(key))
    local h = multiline and px(88) or nil
    local e = entry(self.form, px(162), self.formY, self.form.width - px(188), val, h)
    self.fields[key] = e
    self.formY = self.formY + (h or px(26)) + px(10)
    return e
end

function UI:selectField(key, options, selected)
    label(self.form, px(12), self.formY, T(key))
    local c = combo(self.form, px(162), self.formY, self.form.width - px(188), options, selected)
    self.fields[key] = c
    self.formY = self.formY + px(36)
    return c
end

function UI:factionOptions(includeNone)
    local result = {}
    if includeNone then table.insert(result, { id = "", name = T("Unassigned") }) end
    for _, f in ipairs(self.model.factions or {}) do table.insert(result, { id = f.id, name = f.name }) end
    return result
end

function UI:showRecord()
    self.catalogDrag = nil
    self:newForm()
    self.record = nil
    if not self.selectedId then
        label(self.form, px(12), px(15), T("SelectRecord"))
        return
    end
    local record = self:call("get", { kind = self.tab == "NPCs" and "npcs" or "factions", id = self.selectedId })
    if not record.ok then return end
    self.record = record
    if self.tab == "NPCs" then self:showNPC(record)
    elseif self.tab == "Factions" then self:showFaction(record)
    else self:showExport(record) end
    self.form:setScrollHeight(self.npcTab == "Inventory" and self.tab == "NPCs" and self.form.height or self.formY + px(20))
end

function UI:npcHeader(record)
    local w = (self.form.width - px(40)) / 3
    for i, tab in ipairs({ "ProfileTab", "Inventory", "Skills" }) do
        button(self.form, px(12) + (i - 1) * (w + px(8)), px(12), w, T(tab), function()
            if not self:flushDraft() then return end
            self.npcTab = tab
            self:showRecord()
        end)
    end
    local deploy = button(self.form, px(12), px(50), w, T(record.deployed and "Reposition" or "Deploy"), function()
        if self:flushDraft() then self:startPicker(record.id) end
    end)
    self.deployButton = deploy
    self:updatePlacementButton(record)
    local update = button(self.form, px(20) + w, px(50), w, T("UpdateDeployed"), function()
        if self:flushDraft() and self:call("updateDeployment", { id = record.id }).ok then self:refresh() end
    end)
    update:setEnable(record.deployed == true)
    local remove = button(self.form, px(28) + w * 2, px(50), w, T("Undeploy"), function()
        if self:flushDraft() and self:call("undeploy", { id = record.id }).ok then self:refresh() end
    end)
    remove:setEnable(record.deployed == true)
    self.formY = px(90)
    if record.deploymentChanged then label(self.form, px(12), self.formY, T("DeploymentPending")) self.formY = self.formY + px(30) end
end

function UI:updatePlacementButton(record)
    if not self.deployButton then return end
    self.deployButton.tooltip = nil
    local hasFaction = record.faction and record.faction ~= ""
    local hasClaim = false
    for _, faction in ipairs(self.model.factions or {}) do
        if faction.id == record.faction and #(faction.claims or {}) > 0 then hasClaim = true end
    end
    self.deployButton:setEnable(hasFaction and hasClaim)
    if not hasFaction then self.deployButton.tooltip = T("AssignFactionFirst")
    elseif not hasClaim then self.deployButton.tooltip = T("ClaimFactionFirst") end
end

function UI:showNPC(record)
    self:npcHeader(record)
    if self.npcTab == "Inventory" then self:showInventory(record.id, true) return end
    if self.npcTab == "Skills" then self:showSkills(record) return end
    self:field("Name", record.name)
    self:field("Age", record.age)
    self:field("Profile", record.profile, true)
    local courage, discipline = {}, {}
    for _, id in ipairs({ "CAUTIOUS", "BALANCED", "BOLD" }) do
        local textKey = "IGUI_NPCFW_Combat_" .. id
        table.insert(courage, { id = id, name = getText(textKey) })
    end
    for _, id in ipairs({ "IMPROVISED", "TRAINED", "VETERAN" }) do
        local textKey = "IGUI_NPCFW_Combat_" .. id
        table.insert(discipline, { id = id, name = getText(textKey) })
    end
    self:selectField("CombatCourage", courage, record.combatCourage or "BALANCED")
    self:selectField("CombatDiscipline", discipline, record.combatDiscipline or "TRAINED")
    self.fields.CombatCourage.tooltip = getText("IGUI_NPCFW_Combat_CourageHelp")
    self.fields.CombatDiscipline.tooltip = getText("IGUI_NPCFW_Combat_DisciplineHelp")
    self:selectField("Faction", self:factionOptions(true), record.faction)
    local roles = {}
    for _, job in ipairs(jobs) do
        local textKey = "IGUI_NPCFW_FactionManagementUI_" .. ({ NONE = "Idle", HAULER = "Hauler", FARMER = "Farmer", COOK = "Cook", GUARD = "Guard", LUMBERJACK = "Lumberjack" })[job]
        table.insert(roles, { id = job, name = getText(textKey) })
    end
    self:selectField("Job", roles, record.job)
    self:field("Health", (record.health or 1) * 100)
    local directions = {}
    for i, name in ipairs({ "North", "NorthWest", "West", "SouthWest", "South", "SouthEast", "East", "NorthEast" }) do
        table.insert(directions, { id = i - 1, name = T(name) })
    end
    self:selectField("Direction", directions, record.direction or 0)
    local w = self.form.width - px(24)
    button(self.form, px(12), self.formY, w, T("Appearance"), function() if self:flushDraft() then self:designNPC(record.id) end end)
    self.formY = self.formY + px(40)
    self:addPreview(record.id, px(12), self.formY, self.form.width - px(24), px(200))
    self.formY = self.formY + px(210)
    for _, field in pairs(self.fields) do
        field.onTextChange = function() self.draftDue = getTimestampMs() + 600 self.statusText = T("Unsaved") end
        field.onChange = field.onTextChange
    end
end

function UI:addPreview(id, x, y, w, h)
    self.previewModel = ISUI3DModel:new(x, y, w, h)
    self.previewModel:initialise()
    self.form:addChild(self.previewModel)
    self.previewModel:setAnimateWhilePaused(true)
    npcfwCreatorSetPreview(self.previewModel.javaObject, id)
end

function UI:targetIds(fallback)
    local ids = {}
    for id, selected in pairs(self.selectedIds) do if selected then table.insert(ids, id) end end
    if #ids == 0 then ids = { fallback } end
    return ids
end

function UI:flushDraft()
    if not self.draftDue then return true end
    return self:saveNPC()
end

function UI:saveNPC()
    if not self.fields.Name then return true end
    local r = self:call("saveNpc", { id = self.selectedId, name = self.fields.Name:getText(),
        profile = self.fields.Profile:getText(), age = tonumber(self.fields.Age:getText()) or -1,
        combatCourage = value(self.fields.CombatCourage), combatDiscipline = value(self.fields.CombatDiscipline),
        health = (tonumber(self.fields.Health:getText()) or -100) / 100, direction = value(self.fields.Direction),
        faction = value(self.fields.Faction), job = value(self.fields.Job) })
    if r.ok then
        self.draftDue = nil
        self.record = request("get", { kind = "npcs", id = self.selectedId })
        for i, npc in ipairs(self.model.npcs) do if npc.id == self.selectedId then self.model.npcs[i] = self.record break end end
        self:refreshList()
        if self.previewModel then npcfwCreatorSetPreview(self.previewModel.javaObject, self.selectedId) end
        self:updatePlacementButton(self.record)
        self.statusText = T("DraftSaved")
    end
    return r.ok
end

function UI:showSkills(record)
    local y = self.formY
    local search = entry(self.form, px(12), y, self.form.width - px(24), "")
    search:setTooltip(T("SearchSkills"))
    local result = self:call("skills", { id = record.id })
    local skills = list(self.form, px(12), y + px(36), self.form.width - px(24), px(250), function(skill)
        if self.skillLevel then self.skillLevel.selected = skill.level + 1 end
    end)
    local function refreshSkills()
        skills:clear()
        local query = string.lower(search:getText())
        for _, skill in ipairs(result.skills or {}) do
            if string.find(string.lower(skill.name), query, 1, true) then skills:addItem(skill.name .. "   " .. skill.level .. "/10", skill) end
        end
    end
    search.onTextChange = refreshSkills
    refreshSkills()
    local levels = {}
    for i = 0, 10 do table.insert(levels, { id = i, name = tostring(i) }) end
    self.skillLevel = combo(self.form, px(12), y + px(296), px(140), levels, 0)
    button(self.form, px(164), y + px(296), px(230), T("SetSkill"), function()
        local selected = skills.items[skills.selected]
        if not selected then return end
        local saved = record.skills or {}
        saved[selected.item.id] = value(self.skillLevel)
        if self:call("saveNpc", { id = record.id, skills = saved }).ok then
            record.skills = saved selected.item.level = value(self.skillLevel) refreshSkills() self.statusText = T("DraftSaved")
        end
    end)
    self.formY = y + px(338)
end

function UI:designNPC(existing)
    self:setVisible(false)
    NPCFW_OpenCharacterDraft(self.player, function(desc, traits)
        local r = npcfwCreatorNewNPC(desc, traits)
        if not r.ok then error(r.error) end
        if existing then
            local replaced = self:call("replaceAppearance", { id = existing, source = r.id })
            if not replaced.ok then error(replaced.error) end
        end
        self.selectedId = existing or r.id
        return self.selectedId
    end, function()
        self:setVisible(true)
        self:refresh()
        self:bringToTop()
    end)
end

function UI:newRecord()
    if not self:flushDraft() then return end
    if self.tab == "NPCs" then self:designNPC(nil) return end
    local modal = ISTextBox:new(self.x + px(70), self.y + px(90), px(400), px(180), T("FactionName"), "", self, function(owner, selected)
        if selected.internal ~= "OK" then return end
        local r = owner:call("newFaction", { name = selected.parent.entry:getText() })
        if r.ok then owner.selectedId = r.id owner:refresh() end
    end)
    modal:initialise()
    modal:addToUIManager()
end

function UI:showInventory(id, embedded)
    if not embedded then self.npcTab = "Inventory" self.selectedId = id self:showRecord() return end
    local character = npcfwCreatorPreview(id)
    if not character then label(self.form, px(12), self.formY, T("PreviewUnavailable")) return end
    local y, width = self.formY, self.form.width - px(24)
    local bottom = self.form.height - px(40)
    local height, inventoryX, inventoryY = bottom - y, px(12), y
    local previewWidth = width >= px(1000) and px(180) or 0
    if previewWidth > 0 then inventoryX = inventoryX + previewWidth + px(12) end
    local available = width - (inventoryX - px(12))
    local inventoryWidth = math.max(320, math.floor((available - px(12)) * 0.50))
    local catalogX, catalogWidth = inventoryX + inventoryWidth + px(12), available - inventoryWidth - px(12)
    if previewWidth > 0 then
        self:addPreview(id, px(12), y, previewWidth, math.min(height, px(360)))
    else
        local previewHeight = math.min(px(210), math.floor(height * 0.35))
        self:addPreview(id, px(12), y, inventoryWidth, previewHeight)
        inventoryY = y + previewHeight + px(8)
    end
    local catalogY = y
    local page = NPCFW_PartyInventoryUI.createMemberInventoryPage(self,
        { character = character, name = self.record.name, creatorEditor = true }, inventoryX, inventoryY, inventoryWidth, bottom - inventoryY - px(36))
    self.inventoryPage = page
    self.form:addChild(page)
    local pane = page.inventoryPane
    local function containerId(container)
        local item = container and container:getContainingItem()
        return item and item:getID() or -1
    end
    local function idsFor(items)
        local ids = {}
        for _, item in ipairs(ISInventoryPane.getActualItems(items or {})) do table.insert(ids, item:getID()) end
        return ids
    end
    local function edit(action, ids, bag, itemType, count)
        local r = self:call("editInventory", { id = id, action = action, ids = ids or {}, bag = bag or -1, type = itemType, count = count })
        if not r.ok then return false end
        self.statusText = T("DraftSaved")
        self:showRecord()
        return true
    end
    local function clearDrag()
        if ISMouseDrag and ISMouseDrag.draggingFocus == pane then
            ISMouseDrag.dragging, ISMouseDrag.draggingFocus = nil, nil
        end
        pane.dragging, pane.dragStarted, pane.draggingMarquis = nil, false, false
        if pane.draggedItems then pane.draggedItems:reset() end
    end
    local count, destination, inventoryMessage
    local function addItem(item, bag)
        if not item then
            self.statusText = T("SelectCatalogItem")
            inventoryMessage:setName(self.statusText)
            return false
        end
        self.catalogItemType = item.type
        self.catalogQuantity = count:getText()
        self.catalogDestination = bag or value(destination)
        local success = edit("ADD", {}, self.catalogDestination, item.type, tonumber(self.catalogQuantity) or 0)
        if not success then inventoryMessage:setName(self.statusText) end
        return success
    end
    local function dropCatalog(container)
        local drag = self.catalogDrag
        if not drag then return false end
        self.catalogDrag = nil
        if math.abs(getMouseX() - drag.x) + math.abs(getMouseY() - drag.y) < px(4) then return false end
        addItem(drag.item, containerId(container))
        return true
    end
    local function drop(container)
        if dropCatalog(container) then return true end
        if not ISMouseDrag or ISMouseDrag.draggingFocus ~= pane or not ISMouseDrag.dragging or not pane.dragStarted then return false end
        local ids = idsFor(ISMouseDrag.dragging)
        clearDrag()
        edit("MOVE", ids, containerId(container))
        return true
    end
    page.dropItemsInContainer = function(_, selected) return drop(selected.inventory) end
    pane.onMouseUp = function()
        if not drop(pane.inventory) then clearDrag() end
        return true
    end
    pane.onRightMouseUp = function(_, x, mouseY)
        if pane.mouseOverOption and pane.mouseOverOption ~= 0 and pane.items[pane.mouseOverOption] and not pane.selected[pane.mouseOverOption] then
            pane.selected = {} pane:selectIndex(pane.mouseOverOption)
        end
        local selected = {}
        for _, row in pairs(pane.selected or {}) do table.insert(selected, row) end
        if #selected == 0 and pane.items and pane.mouseOverOption then
            local row = pane.items[pane.mouseOverOption]
            if row then table.insert(selected, row) end
        end
        local ids = idsFor(selected)
        if #ids == 0 then return true end
        local canWear = true
        for _, item in ipairs(ISInventoryPane.getActualItems(selected)) do
            if not (item:canBeEquipped() or item:getBodyLocation()) then canWear = false end
        end
        local menu = ISContextMenu.get(0, getMouseX(), getMouseY())
        for _, option in ipairs({ { "WEAR", "Wear" }, { "PRIMARY", "PrimaryHand" }, { "SECONDARY", "SecondaryHand" },
                { "BOTH", "BothHands" }, { "UNEQUIP", "Unequip" }, { "REMOVE", "RemoveItem" } }) do
            local action = option[1]
            if action ~= "WEAR" or canWear then
                menu:addOption(T(option[2]), nil, function() edit(action, ids) end)
            end
        end
        local move = menu:addOption(T("MoveTo"))
        local destinations = ISContextMenu:getNew(menu)
        menu:addSubMenu(move, destinations)
        for _, bag in ipairs(page.backpacks) do
            local destination = containerId(bag.inventory)
            destinations:addOption(bag.name or getText("IGUI_InventoryTooltip"), nil, function() edit("MOVE", ids, destination) end)
        end
        return true
    end
    page:refreshBackpacks()
    local destinations = { { id = -1, name = getText("IGUI_InventoryTooltip") } }
    for _, bag in ipairs(page.backpacks) do
        local bagId = containerId(bag.inventory)
        if bagId ~= -1 then table.insert(destinations, { id = bagId, name = bag.name }) end
    end
    button(self.form, inventoryX, bottom - px(28), inventoryWidth, T("Loadout"), function()
        local menu = ISContextMenu.get(0, getMouseX(), getMouseY())
        menu:addOption(T("SavePreset"), nil, function()
        local modal = ISTextBox:new(self.x + px(70), self.y + px(90), px(400), px(180), T("PresetName"), self.record.name, self, function(owner, selected)
            if selected.internal == "OK" and owner:call("preset", { id = id, name = selected.parent.entry:getText() }).ok then owner:refresh() end
        end)
        modal:initialise() modal:addToUIManager()
        end)
        local presets = ISContextMenu:getNew(menu)
        menu:addSubMenu(menu:addOption(T("UsePresetSelected")), presets)
        for _, preset in ipairs(self.model.presets or {}) do
            presets:addOption(preset.name, nil, function()
                if self:call("applyPreset", { ids = self:targetIds(id), preset = preset.id }).ok then self:refresh() self.statusText = T("DraftSaved") end
            end)
        end
        local sources = ISContextMenu:getNew(menu)
        menu:addSubMenu(menu:addOption(T("CopyLoadout")), sources)
        for _, npc in ipairs(self.model.npcs or {}) do if npc.id ~= id then
            sources:addOption(npc.name, nil, function()
                if self:call("copyLoadout", { id = id, source = npc.id }).ok then self:refresh() self.statusText = T("DraftSaved") end
            end)
        end end
    end)
    y = catalogY
    label(self.form, catalogX, y, T("AddItems"))
    y = y + px(28)
    local searchWidth = math.min(catalogWidth * 0.45, getTextManager():MeasureStringX(UIFont.Small, T("SearchItems")) + px(14))
    local search = entry(self.form, catalogX, y, catalogWidth - searchWidth - px(6), self.catalogQuery or "")
    local catalog, category, modFilter, offset, total
    offset, total = self.catalogOffset or 0, 0
    local function searchItems()
        self.catalogQuery, self.catalogOffset = search:getText(), offset
        self.catalogCategory = category and value(category) or self.catalogCategory or ""
        self.catalogMod = modFilter and value(modFilter) or self.catalogMod or ""
        local r = self:call("catalog", { query = self.catalogQuery, category = self.catalogCategory, mod = self.catalogMod, offset = offset })
        catalog:clear() total = r.total or 0
        catalog:setYScroll(0)
        catalog.smoothScrollTargetY, catalog.smoothScrollY = nil, nil
        for _, item in ipairs(r.items or {}) do
            catalog:addItem(item.name, item, item.name .. " <LINE> " .. item.type .. " <LINE> " .. item.mod)
            if item.type == self.catalogItemType then catalog.selected = #catalog.items end
        end
        return r
    end
    button(self.form, catalogX + catalogWidth - searchWidth, y, searchWidth, T("SearchItems"), function() offset = 0 searchItems() end)
    search.onCommandEntered = function() offset = 0 searchItems() end
    local catalogBottom = bottom - px(140)
    catalog = list(self.form, catalogX, y + px(72), catalogWidth, catalogBottom - y - px(72), function(item)
        self.catalogItemType = item.type
    end)
    catalog.itemheight = math.max(px(44), getTextManager():getFontHeight(UIFont.Small) * 2 + px(12))
    catalog.doDrawItem = function(rows, rowY, row)
        local height = rows.itemheight
        if rowY + rows:getYScroll() + height <= 0 or rowY + rows:getYScroll() >= rows.height then return rowY + height end
        local right = rows.width - (rows.vscroll and rows.vscroll:getWidth() or 0) - px(4)
        local iconSize, textX = px(32), px(46)
        local data = row.item
        if rows.selected == row.index then rows:drawSelection(0, rowY, right, height - 1)
        elseif rows.mouseoverselected == row.index and not rows:isMouseOverScrollBar() then
            rows:drawMouseOverHighlight(0, rowY, right, height - 1)
        end
        if row.previewItem == nil then
            local ok, item = pcall(instanceItem, data.type)
            row.previewItem = ok and item or false
        end
        if row.previewItem then
            ISInventoryItem.renderItemIcon(rows, row.previewItem, px(6), rowY + (height - iconSize) / 2, 1, iconSize, iconSize)
        else
            ISInventoryItem.renderScriptItemIcon(rows, getScriptManager():FindItem(data.type), px(6), rowY + (height - iconSize) / 2, 1, iconSize, iconSize)
        end
        if row.textWidth ~= right - textX then
            row.textWidth = right - textX
            row.nameText = NPCFW_FactionManagementUI.fitText(data.name, UIFont.Small, row.textWidth)
            row.modText = NPCFW_FactionManagementUI.fitText(data.mod, UIFont.Small, row.textWidth)
        end
        rows:drawText(row.nameText, textX, rowY + px(4), 0.95, 0.95, 0.95, 1, UIFont.Small)
        rows:drawText(row.modText, textX, rowY + px(6) + getTextManager():getFontHeight(UIFont.Small), 0.6, 0.65, 0.7, 1, UIFont.Small)
        return rowY + height
    end
    self.catalog = catalog
    local originalMouseDown = catalog.onMouseDown
    catalog.onMouseDown = function(selected, x, mouseY)
        if selected:isMouseOverScrollBar() then return end
        originalMouseDown(selected, x, mouseY)
        local row = selected:rowAt(x, mouseY)
        if selected.items[row] then
            self.catalogDrag = { item = selected.items[row].item, x = getMouseX(), y = getMouseY() }
        end
        return true
    end
    catalog.onMouseUp = function() self.catalogDrag = nil return true end
    catalog.onMouseUpOutside = function()
        for _, bag in ipairs(page.backpacks) do
            if bag:isMouseOver() then return dropCatalog(bag.inventory) end
        end
        if pane:isMouseOver() then return dropCatalog(pane.inventory) end
        self.catalogDrag = nil
    end
    catalog.onMouseDoubleClick = function(selected)
        if selected:isMouseOverScrollBar() then return true end
        self.catalogDrag = nil
        local row = selected.items[selected.selected]
        addItem(row and row.item)
        return true
    end
    local filters = searchItems()
    local categories, mods = { { id = "", name = T("AllCategories") } }, { { id = "", name = T("AllMods") } }
    for _, name in ipairs(filters.categories or {}) do table.insert(categories, { id = name, name = getText("IGUI_ItemCat_" .. name) }) end
    for _, name in ipairs(filters.mods or {}) do table.insert(mods, { id = name, name = name }) end
    category = combo(self.form, catalogX, y + px(36), (catalogWidth - px(8)) / 2, categories, self.catalogCategory)
    modFilter = combo(self.form, catalogX + (catalogWidth + px(8)) / 2, y + px(36), (catalogWidth - px(8)) / 2, mods, self.catalogMod)
    category.onChange = function() offset = 0 searchItems() end
    modFilter.onChange = category.onChange
    y = catalogBottom + px(8)
    button(self.form, catalogX, y, (catalogWidth - px(8)) / 2, T("Previous"), function() offset = math.max(0, offset - 100) searchItems() end)
    button(self.form, catalogX + (catalogWidth + px(8)) / 2, y, (catalogWidth - px(8)) / 2, T("Next"), function() if offset + 100 < total then offset = offset + 100 searchItems() end end)
    y = y + px(38)
    label(self.form, catalogX, y, T("Quantity"))
    local quantityWidth = getTextManager():MeasureStringX(UIFont.Small, T("Quantity")) + px(8)
    count = entry(self.form, catalogX + quantityWidth, y, catalogWidth - quantityWidth, self.catalogQuantity or 1)
    y = y + px(32)
    destination = combo(self.form, catalogX, y, catalogWidth, destinations, self.catalogDestination or -1)
    y = y + px(34)
    button(self.form, catalogX, y, catalogWidth, T("AddItem"), function()
        local selected = catalog.items[catalog.selected]
        addItem(selected and selected.item)
    end)
    inventoryMessage = label(self.form, px(12), bottom + px(6), "")
    self.formY = self.form.height
    self.form:setScrollHeight(self.formY)
end

function UI:showFaction(record)
    self:field("Name", record.name)
    self:selectField("PlayerRelation", { { id = "NEUTRAL", name = T("Neutral") }, { id = "FRIENDLY", name = T("Friendly") }, { id = "HOSTILE", name = T("Hostile") } }, record.relations.PLAYER or "NEUTRAL")
    local relationFields = {}
    for _, other in ipairs(self.model.factions or {}) do
        if other.id ~= record.id then
            label(self.form, px(12), self.formY, other.name)
            relationFields[other.id] = combo(self.form, px(162), self.formY, self.form.width - px(188), {
                { id = "NEUTRAL", name = T("Neutral") }, { id = "FRIENDLY", name = T("Friendly") },
                { id = "HOSTILE", name = T("Hostile") } }, record.relations[other.id] or "NEUTRAL")
            self.formY = self.formY + px(36)
        end
    end
    button(self.form, px(12), self.formY, px(200), T("SaveFaction"), function()
        record.relations.PLAYER = value(self.fields.PlayerRelation)
        for id, field in pairs(relationFields) do record.relations[id] = value(field) end
        if self:call("saveFaction", { id = record.id, name = self.fields.Name:getText(), relations = record.relations }).ok then self:refresh() end
    end)
    self.formY = self.formY + px(42)
    self:showFactionArea(record)
    self.formY = self.formY + px(16)
    label(self.form, px(12), self.formY, T("Members"))
    self.formY = self.formY + px(28)
    for _, npc in ipairs(self.model.npcs or {}) do
        if npc.faction == record.id then
            label(self.form, px(12), self.formY, npc.name .. " / " .. tostring(npc.job) .. " / " .. T(npc.deployed and "Deployed" or "Drafts"))
            self.formY = self.formY + px(26)
        end
    end
end

function UI:showFactionArea(record)
    button(self.form, px(12), self.formY, self.form.width - px(24), T("ManageArea"), function()
        NPCFW_OpenCreatorFaction(self.player, record, self)
    end)
    self.formY = self.formY + px(42)
    label(self.form, px(12), self.formY, T("AreaHelp"))
    self.formY = self.formY + px(30)
    label(self.form, px(12), self.formY, T("AreaHelpAssignments"))
    self.formY = self.formY + px(30)
    label(self.form, px(12), self.formY, T("Claims") .. ": " .. tostring(#(record.claims or {})))
    self.formY = self.formY + px(34)
end

function UI:showExport(record)
    label(self.form, px(12), self.formY, T("ExportHelp"))
    self.formY = self.formY + px(38)
    label(self.form, px(12), self.formY, T("Claims") .. ": " .. tostring(#(record.claims or {})))
    self.formY = self.formY + px(28)
    local deployed, drafts = 0, 0
    for _, npc in ipairs(self.model.npcs or {}) do if npc.faction == record.id then
        if npc.deployed then deployed = deployed + 1 else drafts = drafts + 1 end
    end end
    label(self.form, px(12), self.formY, T("Deployed") .. ": " .. deployed .. " / " .. T("Drafts") .. ": " .. drafts)
    self.formY = self.formY + px(36)
    label(self.form, px(12), self.formY, T("DraftExportHelp"))
    self.formY = self.formY + px(42)
    button(self.form, px(12), self.formY, px(220), T("Validate"), function() self:startCapture("validate", record.id) end)
    button(self.form, px(246), self.formY, px(220), T("ExportAddon"), function() self:startCapture("export", record.id) end)
    self.formY = self.formY + px(50)
    self.exportStatus = label(self.form, px(12), self.formY, "")
    self.formY = self.formY + px(32)
    self.exportCounts = label(self.form, px(12), self.formY, "")
    self.formY = self.formY + px(32)
    self.exportDependencies = entry(self.form, px(12), self.formY, self.form.width - px(24), "", px(110))
    self.exportDependencies:setEditable(false)
    self.formY = self.formY + px(125)
end

function UI:startCapture(op, id)
    NPCFW_CreatorPause(true)
    local r = self:call(op, { id = id })
    if not r.ok then NPCFW_CreatorPause(false) end
end

function UI:startPicker(id)
    local faction = self:call("get", { kind = "factions", id = self.record.faction })
    if not faction or faction.ok == false then return end
    self.picking = { id = id }
    self.statusText = ""
    self.fullSize = { x = self.x, y = self.y, w = self.width, h = self.height }
    for _, child in pairs(self.children) do child:setVisible(false) end
    self:setWidth(px(520))
    self:setHeight(px(190))
    self:setX(px(20))
    self:setY(px(60))
    local areas = {}
    local floor = math.floor(self.player:getZ())
    for _, a in ipairs(faction.claims or {}) do
        if floor >= a[3] and floor <= a[6] then
            table.insert(areas, { x1 = a[1], y1 = a[2], x2 = a[4], y2 = a[5], z = floor })
        end
    end
    NPCFW_SafehouseSelection.StartCreator(self.player, areas, true)
    self.pickLabel = label(self, px(12), px(38), T("PickHelp"))
    self.pickBounds = label(self, px(12), px(73), "")
    self.pickConfirm = button(self, px(12), px(112), px(220), T("Confirm"), function() self:confirmPicker() end)
    self.pickConfirm:setEnable(false)
    self.pickCancel = button(self, px(245), px(112), px(120), T("Cancel"), function() self:endPicker() end)
end

function UI:updatePicker()
    local b = NPCFW_SafehouseSelection.GetCreatorBounds()
    self.pickConfirm:setEnable(b ~= nil and NPCFW_SafehouseSelection.CanConfirm())
    if b then self.pickBounds:setName(b.x1 .. ", " .. b.y1 .. " / Z " .. b.z) end
end

function UI:confirmPicker()
    local b = NPCFW_SafehouseSelection.GetCreatorBounds()
    if not b then return end
    local r = self:call("deploy", { id = self.picking.id,
        position = { b.x1 + 0.5, b.y1 + 0.5, b.z }, direction = self.record.direction or 0 })
    if r and r.ok then self:endPicker() end
end

function UI:endPicker()
    NPCFW_SafehouseSelection.EndCreator(self.player)
    for _, c in ipairs({ self.pickLabel, self.pickBounds, self.pickConfirm, self.pickCancel }) do if c then self:removeChild(c) end end
    self.picking = nil
    local size = self.fullSize
    self:setX(size.x) self:setY(size.y) self:setWidth(size.w) self:setHeight(size.h)
    for _, child in pairs(self.children) do child:setVisible(true) end
    self:refresh()
end

function UI:prerender()
    ISCollapsableWindow.prerender(self)
    if self.picking then self:updatePicker() end
    local state = request("status")
    if self.tab == "Export" and state.state == "ERROR" then self.statusText = tostring(state.detail or T("Failed"))
    elseif self.tab == "Export" and state.state ~= "IDLE" then
        self.statusText = T(state.state) .. " " .. tostring(state.done or "") .. "/" .. tostring(state.total or "")
        if state.path then self.statusText = state.path end
    end
    if self.tab == "Export" and self.exportStatus then
        self.exportStatus:setName(self.statusText)
        local counts = {}
        for _, pair in ipairs({ { "Objects", "objects" }, { "Items", "items" }, { "Vehicles", "vehicles" }, { "Animals", "animals" }, { "Corpses", "bodies" } }) do
            table.insert(counts, T(pair[1]) .. ": " .. tostring(state[pair[2]] or 0))
        end
        self.exportCounts:setName(table.concat(counts, " / "))
        self.exportDependencies:setText(T("Dependencies") .. ":\n" .. table.concat(state.dependencies or {}, "\n"))
    end
    self:drawText(self.statusText, px(12), self.height - px(32), 0.9, 0.82, 0.6, 1, UIFont.Small)
end

function UI:render()
    ISCollapsableWindow.render(self)
    local drag = self.catalogDrag
    if drag and isMouseButtonDown(0) then
        self:drawText(drag.item.name, self:getMouseX() + px(16), self:getMouseY() + px(16), 1, 1, 1, 1, UIFont.Small)
    end
end
function UI:onButton() end
function UI:update()
    local w, h = windowSize()
    if not self.picking and (self.width ~= w or self.height ~= h or self.layoutScale ~= px(100)) and self:flushDraft() then
        local query = self.search:getText()
        if self.previewModel then self.previewModel:setCharacter(nil) self.previewModel = nil end
        local children = {}
        for _, child in pairs(self.children) do table.insert(children, child) end
        for _, child in ipairs(children) do self:removeChild(child) end
        self.form = nil
        self:setWidth(w) self:setHeight(h)
        self:setX(math.max(0, math.min(self.x, getCore():getScreenWidth() - w)))
        self:setY(math.max(0, math.min(self.y, getCore():getScreenHeight() - h)))
        self:createChildren()
        self.search:setText(query) self:refreshList()
    end
    if self.draftDue and getTimestampMs() >= self.draftDue then
        if not self:saveNPC() then self.draftDue = getTimestampMs() + 2000 end
    end
end
function UI:close()
    if not self:flushDraft() then return end
    if request("status").busy then return end
    if self.picking then self:endPicker() end
    if self.previewModel then self.previewModel:setCharacter(nil) end
    request("edit", { enabled = false })
    ISCollapsableWindow.close(self)
end

function NPCFW_OpenCreator(player)
    if NPCFW_FactionTarget and NPCFW_FactionTarget.id then
        local manager = NPCFW_FactionManagementUI.instance
        if manager then manager:close() end
        return
    end
    if not NPCFW or not NPCFW.ready or not npcfwCreatorCommand or isClient() then return end
    if UI.instance and UI.instance:isVisible() then UI.instance:bringToTop() return end
    if UI.instance then UI.instance:removeFromUIManager() end
    local w, h = windowSize()
    local ui = UI:new((getCore():getScreenWidth() - w) / 2, (getCore():getScreenHeight() - h) / 2, w, h, player or getSpecificPlayer(0))
    ui:initialise() ui:instantiate() ui:addToUIManager()
    UI.instance = ui
    request("edit", { enabled = true })
end

local previousSpeed
function NPCFW_CreatorPause(enabled)
    local speed = UIManager.getSpeedControls()
    if not speed then return end
    if enabled then
        if previousSpeed == nil then previousSpeed = speed:getCurrentGameSpeed() end
        speed:SetCurrentGameSpeed(0)
    elseif previousSpeed ~= nil then
        speed:SetCurrentGameSpeed(previousSpeed)
        previousSpeed = nil
    end
end

local progress
local function updateCreator()
    if not NPCFW or not NPCFW.ready or not npcfwCreatorTick then return end
    local registry = NPCFW_CreatorRegistry
    if registry.pending then
        registry.pending = false
        if #registry.addons > 0 then
            NPCFW_CreatorPause(true)
            local r = npcfwCreatorImport(registry.newWorld, registry.addons)
            if not r.ok then registry.importError = r.error end
        end
    end
    local state = request("status")
    if state.busy or registry.importError then
        NPCFW_CreatorPause(true)
        if not progress then
            progress = ISCollapsableWindow:new((getCore():getScreenWidth() - px(720)) / 2, px(90), px(720), px(170))
            progress.title = T("Working")
            progress:initialise() progress:addToUIManager()
            progress.close = function() end
            progress.message = label(progress, px(12), px(42), "")
            progress.retry = button(progress, px(12), px(110), px(180), T("Retry"), function()
                if registry.importError then
                    registry.importError = nil
                    registry.pending = true
                else request("retry") end
            end)
        end
        progress:setVisible(true)
        progress.message:setName(registry.importError or state.detail or (T(state.state) .. " " .. tostring(state.done or 0) .. "/" .. tostring(state.total or 0)))
        progress.retry:setVisible(registry.importError ~= nil or state.state == "ERROR")
        progress:bringToTop()
        if not registry.importError and state.state ~= "ERROR" then npcfwCreatorTick() end
    else
        if progress then progress:setVisible(false) end
        NPCFW_CreatorPause(false)
    end
end

Events.OnTickEvenPaused.Add(updateCreator)
Events.OnFillWorldObjectContextMenu.Add(function(playerNum, context, objects, test)
    if test or not NPCFW or not NPCFW.ready or isClient() then return end
    context:addOption(T("Title"), getSpecificPlayer(playerNum), NPCFW_OpenCreator)
end)
Events.OnMainMenuEnter.Add(function()
    previousSpeed = nil
    progress = nil
    UI.instance = nil
    NPCFW_CreatorRegistry.importError = nil
end)
