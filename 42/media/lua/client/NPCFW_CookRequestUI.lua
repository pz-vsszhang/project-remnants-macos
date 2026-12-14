require "ISUI/ISCollapsableWindow"
require "ISUI/ISButton"
require "ISUI/ISScrollingListBox"
require "ISUI/ISTextEntryBox"
require "NPCFW_ActivityLabels"
require "NPCFW_UIScale"

NPCFW_CookRequestUI = ISCollapsableWindow:derive("NPCFW_CookRequestUI")
NPCFW_CookConfirmUI = ISCollapsableWindow:derive("NPCFW_CookConfirmUI")

local function px(value) return NPCFW_UIScale.factionPx(value) end

local FONT_HGT_SMALL = getTextManager():getFontHeight(UIFont.Small)
local BUTTON_HGT = FONT_HGT_SMALL + 8
local PAD = 10
local SIDEBAR_W = 250
local DETAIL_W = 330
local ICON = 36
local UI_SCHEMA_VERSION = 13
local TEXTURE_CACHE = {}

local function refreshCookMetrics()
    FONT_HGT_SMALL = NPCFW_UIScale.fontHeight(NPCFW_UIScale.fontSmall())
    PAD = px(10)
    SIDEBAR_W = px(250)
    DETAIL_W = px(330)
    ICON = px(36)
    BUTTON_HGT = math.max(FONT_HGT_SMALL + px(8), px(27))
end

refreshCookMetrics()

local function tableRows(luaTable)
    local rows = {}
    local i = 1
    while luaTable and luaTable[i] do
        table.insert(rows, luaTable[i])
        i = i + 1
    end
    return rows
end

local function lowerTrim(value)
    value = tostring(value or "")
    value = value:gsub("^%s+", ""):gsub("%s+$", "")
    return string.lower(value)
end

local function missingRequirementEntries(row)
    local result = {}
    local seen = {}
    for _, field in ipairs({ "ingredients", "tools" }) do
        local entries = row and row[field]
        for _, entry in ipairs(tableRows(entries)) do
            if entry and (entry.missing == true or entry.available == false) then
                local label = tostring(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput"))
                local fullType = tostring(entry.fullType or "")
                local key = lowerTrim(fullType ~= "" and fullType or label)
                if key ~= "" and not seen[key] then
                    seen[key] = true
                    table.insert(result, entry)
                end
            end
        end
    end
    return result
end

local function missingRequirementCount(row)
    local reported = math.max(0, math.floor(tonumber(row and row.missingToolsCount or 0) or 0))
        + math.max(0, math.floor(tonumber(row and row.missingIngredientsCount or 0) or 0))
    if reported > 0 then return reported end
    return #missingRequirementEntries(row)
end

local function storedRequirementCount(row)
    local count = 0
    local seen = {}
    for _, field in ipairs({ "ingredients", "tools" }) do
        for _, entry in ipairs(tableRows(row and row[field])) do
            if entry and entry.inSafehouseStorage == true then
                local label = tostring(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput"))
                local fullType = tostring(entry.fullType or "")
                local key = lowerTrim(fullType ~= "" and fullType or label)
                if key ~= "" and not seen[key] then
                    seen[key] = true
                    count = count + 1
                end
            end
        end
    end
    return count
end

local function missingRequirementSummary(row, maxItems)
    local entries = missingRequirementEntries(row)
    local labels = {}
    maxItems = math.max(1, tonumber(maxItems or 3) or 3)
    for index, entry in ipairs(entries) do
        if index > maxItems then break end
        local label = tostring(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput"))
        local amount = tostring(entry.amountLabel or "")
        if amount ~= "" then label = label .. " " .. amount end
        table.insert(labels, label)
    end
    if #entries > maxItems then
        table.insert(labels, "+" .. tostring(#entries - maxItems) .. getText("IGUI_NPCFW_CookRequestUI_More"))
    end
    return table.concat(labels, ", ")
end

local function restockPriorities(rows)
    local priorities = {}
    for _, row in ipairs(rows or {}) do
        local seenForRecipe = {}
        for _, entry in ipairs(missingRequirementEntries(row)) do
            local label = tostring(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput"))
            local fullType = tostring(entry.fullType or "")
            local key = lowerTrim(fullType ~= "" and fullType or label)
            if key ~= "" and not seenForRecipe[key] then
                seenForRecipe[key] = true
                local priority = priorities[key]
                if not priority then
                    priority = { label = label, recipes = 0 }
                    priorities[key] = priority
                end
                priority.recipes = priority.recipes + 1
            end
        end
    end

    local sorted = {}
    for _, priority in pairs(priorities) do table.insert(sorted, priority) end
    table.sort(sorted, function(a, b)
        if a.recipes ~= b.recipes then return a.recipes > b.recipes end
        return lowerTrim(a.label) < lowerTrim(b.label)
    end)

    local labels = {}
    for index, priority in ipairs(sorted) do
        if index > 3 then break end
        local suffix = priority.recipes > 1 and (" (" .. tostring(priority.recipes) .. getText("IGUI_NPCFW_CookRequestUI_Recipes")) or ""
        table.insert(labels, priority.label .. suffix)
    end
    if #sorted > 3 then table.insert(labels, "+" .. tostring(#sorted - 3) .. getText("IGUI_NPCFW_CookRequestUI_More")) end
    return #sorted, table.concat(labels, ", ")
end

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return (os.time() or 0) * 1000
end

local function shortItemType(fullType)
    if not fullType then return nil end
    return tostring(fullType):match("%.([^%.]+)$") or tostring(fullType)
end

local function textureFromIconName(iconName)
    iconName = tostring(iconName or "")
    if iconName == "" then return nil end
    local ok, texture = pcall(getTexture, "Item_" .. iconName)
    if ok and texture then return texture end
    ok, texture = pcall(getTexture, iconName)
    if ok and texture then return texture end
    return nil
end

local function waterRequirementTexture()
    local names = {
        "Item_WaterDrop",
        "Item_Waterdrop_Grey",
        "Waterdrop_Grey",
        "WaterDrop",
        "Item_WaterBottle",
    }
    for _, name in ipairs(names) do
        local ok, texture = pcall(getTexture, name)
        if ok and texture then return texture end
    end
    return nil
end

local function splitIcon(texture)
    if not texture then return nil end
    if type(texture) == "string" then
        return textureFromIconName(texture)
    end
    if texture.splitIcon then
        local ok, split = pcall(function() return texture:splitIcon() end)
        if ok and split then return split end
    end
    return texture
end

local function setButtonEnabled(button, enabled)
    if button then button:setEnable(enabled == true) end
end

local function selectedRecipe(list)
    if not list or not list.items or list.selected == -1 then return nil end
    local selected = list.items[list.selected]
    return selected and selected.item or nil
end

local function recipeRowForRequest(rows, requestId)
    requestId = tostring(requestId or "")
    if requestId == "" then return nil end
    for _, row in ipairs(rows or {}) do
        if tostring(row.backendRecipeId or row.id or "") == requestId then return row end
    end
    return nil
end

local function statusColor(status)
    if status == "CAN_COOK" then return 0.56, 0.94, 0.56 end
    if status == "MISSING_STATION" or status == "MISSING_STORAGE" then return 0.95, 0.78, 0.40 end
    if status == "MISSING_TOOLS" then return 0.95, 0.78, 0.40 end
    if status == "MISSING_INGREDIENTS" then return 0.95, 0.62, 0.42 end
    if status == "MISSING_TOOLS_AND_INGREDIENTS" then return 0.95, 0.50, 0.38 end
    if status == "MULTI_STEP_PENDING" then return 0.50, 0.72, 0.95 end
    if status == "UNAVAILABLE" or status == "PIPELINE_ERROR" then return 0.95, 0.72, 0.42 end
    if status == "LOCKED_RECIPE" or status == "LOCKED_SKILL" then return 0.72, 0.72, 0.72 end
    return 0.82, 0.82, 0.82
end

local function statusRank(row)
    local status = tostring(row and row.status or "")
    if row and row.enabled == true then return 1 end
    if status == "MISSING_TOOLS" or status == "MISSING_STATION" or status == "MISSING_STORAGE" then return 2 end
    if status == "MISSING_INGREDIENTS" then return 3 end
    if status == "MISSING_TOOLS_AND_INGREDIENTS" then return 4 end
    if status == "MULTI_STEP_PENDING" then return 5 end
    if status == "UNAVAILABLE" or status == "PIPELINE_ERROR" then return 5 end
    if status == "LOCKED_RECIPE" or status == "LOCKED_SKILL" then return 6 end
    return 5
end

local function statusMatchesFilter(row, filterMode)
    if filterMode == "AVAILABLE" then
        return row and row.enabled == true
    elseif filterMode == "MISSING" then
        -- A useful restock lead: partially stocked in assigned safehouse storage,
        -- but still missing at least one ingredient, tool, or water container.
        return missingRequirementCount(row) > 0 and storedRequirementCount(row) > 0
    end
    return true
end

local function rowText(row)
    return lowerTrim(tostring(row and row.name or "")
        .. " " .. tostring(row and row.category or "")
        .. " " .. tostring(row and row.outputName or "")
        .. " " .. tostring(row and row.missingTools or "")
        .. " " .. tostring(row and row.missingIngredients or "")
        .. " " .. tostring(row and row.backendMessage or ""))
end

local function matchesSearch(row, searchText)
    if searchText == nil or searchText == "" then return true end
    return string.find(rowText(row), searchText, 1, true) ~= nil
end

local function sortRecipes(rows, filterMode)
    table.sort(rows, function(a, b)
        if filterMode == "MISSING" then
            local am = missingRequirementCount(a)
            local bm = missingRequirementCount(b)
            if am ~= bm then return am < bm end
        elseif filterMode == "ALL" then
            local ac = lowerTrim(a and a.category or "")
            local bc = lowerTrim(b and b.category or "")
            if ac ~= bc then return ac < bc end
            local an = lowerTrim(a and (a.name or a.id) or "")
            local bn = lowerTrim(b and (b.name or b.id) or "")
            if an ~= bn then return an < bn end
        end

        local ar = statusRank(a)
        local br = statusRank(b)
        if ar ~= br then return ar < br end

        local an = tostring(a.name or a.id or "")
        local bn = tostring(b.name or b.id or "")
        return an < bn
    end)
end

local function recipeBookMeta(row)
    local parts = {}
    local category = tostring(row and row.category or "")
    if category ~= "" then table.insert(parts, category) end
    local output = tostring(row and row.outputName or "")
    if output ~= "" then
        local count = math.max(1, math.floor(tonumber(row.outputCount or 1) or 1))
        table.insert(parts, getText("IGUI_NPCFW_CookRequestUI_Makes") .. output .. (count > 1 and (getText("IGUI_NPCFW_CookRequestUI_X") .. tostring(count)) or ""))
    end
    local requirementCount = #tableRows(row and row.ingredients) + #tableRows(row and row.tools)
    if requirementCount > 0 then
        table.insert(parts, tostring(requirementCount) .. getText("IGUI_NPCFW_CookRequestUI_Requirement") .. (requirementCount == 1 and "" or "s"))
    end
    if #parts == 0 then return tostring(row and (row.name or row.id) or getText("IGUI_NPCFW_Common_Recipe")) end
    return table.concat(parts, " | ")
end

local function truncateText(text, maxChars)
    text = tostring(text or "")
    if #text <= maxChars then return text end
    if maxChars <= 3 then return string.sub(text, 1, maxChars) end
    return string.sub(text, 1, maxChars - 3) .. "..."
end

local function splitBlockedReason(text, maxChars)
    text = tostring(text or "")
    if #text <= maxChars then return text, "" end

    local splitAt = maxChars
    while splitAt > 1 and string.sub(text, splitAt, splitAt) ~= " " do
        splitAt = splitAt - 1
    end
    if splitAt <= 1 then
        return string.sub(text, 1, maxChars), truncateText(string.sub(text, maxChars + 1), maxChars)
    end
    return string.sub(text, 1, splitAt - 1), truncateText(string.sub(text, splitAt + 1), maxChars)
end

local function recipeDetail(row)
    if not row then return "" end
    local missingTools = tostring(row.missingTools or "")
    local missingIngredients = tostring(row.missingIngredients or "")
    local backendMessage = tostring(row.backendMessage or "")
    if backendMessage ~= "" and (row.enabled ~= true or tostring(row.status or "") == "UNAVAILABLE") then
        return backendMessage
    end
    if missingTools ~= "" and missingIngredients ~= "" then
        return getText("IGUI_NPCFW_CookRequestUI_MissingTools") .. missingTools .. getText("IGUI_NPCFW_CookRequestUI_MissingIngredients") .. missingIngredients
    elseif missingTools ~= "" then
        return getText("IGUI_NPCFW_CookRequestUI_MissingTools") .. missingTools
    elseif missingIngredients ~= "" then
        return getText("IGUI_NPCFW_CookRequestUI_MissingIngredients_2") .. missingIngredients
    end

    local output = tostring(row.outputName or "")
    if output ~= "" then
        local count = tonumber(row.outputCount or 1) or 1
        if count > 1 then return getText("IGUI_NPCFW_CookRequestUI_Output") .. output .. getText("IGUI_NPCFW_CookRequestUI_X") .. tostring(math.floor(count)) end
        return getText("IGUI_NPCFW_CookRequestUI_Output") .. output
    end
    return tostring(row.category or "")
end

local function recipeMeta(row)
    local parts = {}
    if row and row.multiStep == true then
        table.insert(parts, getText("IGUI_NPCFW_CookRequestUI_FinalGoal"))
    end
    local output = tostring(row and row.outputName or "")
    if output ~= "" then
        local count = math.max(1, math.floor(tonumber(row.outputCount or 1) or 1))
        table.insert(parts, getText("IGUI_NPCFW_CookRequestUI_OutputX") .. tostring(count))
    end
    local tools = tableRows(row and row.tools)
    if #tools > 0 then
        table.insert(parts, tostring(#tools) .. getText("IGUI_NPCFW_CookRequestUI_ToolCookware"))
    end
    local ingredients = tableRows(row and row.ingredients)
    if #ingredients > 0 then
        table.insert(parts, tostring(#ingredients) .. getText("IGUI_NPCFW_CookRequestUI_Ingredient") .. (#ingredients == 1 and "" or "s"))
    end
    if row and row.requiresStation == true then table.insert(parts, getText("IGUI_NPCFW_CookRequestUI_StationNeeded")) end
    if #parts == 0 then return recipeDetail(row) end
    return table.concat(parts, " | ")
end

local function humanizeTask(value)
    return NPCFW_DescribeActivity(value)
end

local function characterName(character)
    if not character then return getText("IGUI_NPCFW_CookRequestUI_AssignedCook_2") end

    local ok, full
    if character.getFullName then
        ok, full = pcall(function() return character:getFullName() end)
        if ok and full and tostring(full) ~= "" then return tostring(full) end
    end

    if character.getDescriptor then
        ok, full = pcall(function()
            local descriptor = character:getDescriptor()
            if descriptor then
                local forename = ""
                local surname = ""
                if descriptor.getForename then forename = tostring(descriptor:getForename() or "") end
                if descriptor.getSurname then surname = tostring(descriptor:getSurname() or "") end
                return (forename .. " " .. surname):gsub("^%s+", ""):gsub("%s+$", "")
            end
            return ""
        end)
        if ok and full and tostring(full) ~= "" then return tostring(full) end
    end

    if character.getUsername then
        ok, full = pcall(function() return character:getUsername() end)
        if ok and full and tostring(full) ~= "" then return tostring(full) end
    end

    return getText("IGUI_NPCFW_CookRequestUI_AssignedCook_2")
end

local function characterId(character)
    if not character then return "" end
    local id = tostring(character):match("IsoNPC%{([^%}]+)%}")
    if id and id ~= "" and id ~= "unbound" then return id end
    return ""
end

local function getItemTexture(fullType)
    fullType = tostring(fullType or "")
    if fullType == "" then return nil end

    local cached = TEXTURE_CACHE[fullType]
    if cached ~= nil then
        if cached == false then return nil end
        return cached
    end

    local texture = nil
    local lowered = string.lower(fullType)
    if lowered == "base.waterdrop" or string.find(lowered, "waterdrop", 1, true) then
        texture = waterRequirementTexture()
    end

    local scriptManager = getScriptManager and getScriptManager() or ScriptManager and ScriptManager.instance or nil
    if not texture and scriptManager then
        local ok, scriptItem = pcall(function() return scriptManager:FindItem(fullType) end)
        if ok and scriptItem then
            local normalOk, normalTexture = pcall(function() return scriptItem:getNormalTexture() end)
            if normalOk and normalTexture then texture = normalTexture end

            if not texture then
                local iconOk, icon = pcall(function() return scriptItem:getIcon() end)
                if iconOk and icon then texture = textureFromIconName(icon) end
            end
        end
    end

    if not texture and InventoryItemFactory then
        local ok, item = pcall(function() return InventoryItemFactory.CreateItem(fullType) end)
        if ok and item then
            local texOk, tex = pcall(function() return item:getTex() end)
            if texOk and tex then texture = tex end

            if not texture then
                local textureOk, itemTexture = pcall(function() return item:getTexture() end)
                if textureOk and itemTexture then texture = itemTexture end
            end

            if not texture then
                local iconOk, icon = pcall(function() return item:getIcon() end)
                if iconOk and icon then texture = textureFromIconName(icon) end
            end
        end
    end

    local resolved = splitIcon(texture)
    if not resolved then
        resolved = textureFromIconName(shortItemType(fullType))
    end
    TEXTURE_CACHE[fullType] = resolved or false
    return resolved
end

local function drawItemIcon(element, fullType, label, x, y, size, alpha)
    size = size or ICON
    alpha = alpha or 1
    element:drawRect(x, y, size, size, 0.58, 0.08, 0.08, 0.08)
    element:drawRectBorder(x, y, size, size, 0.78, 0.56, 0.56, 0.56)

    local texture = getItemTexture(fullType)
    if texture then
        element:drawTextureScaledAspect(texture, x + 2, y + 2, size - 4, size - 4, alpha, 1, 1, 1)
    else
        local char = string.sub(tostring(label or "?"), 1, 1)
        element:drawTextCentre(char, x + size / 2, y + math.floor((size - FONT_HGT_SMALL) / 2), 0.82, 0.82, 0.82, alpha, UIFont.Small)
    end
end

local function addButton(owner, internal, title, x, y, w)
    local button = ISButton:new(x, y, w, BUTTON_HGT, title, owner, NPCFW_CookRequestUI.onButton)
    button.internal = internal
    button:initialise()
    button:instantiate()
    owner:addChild(button)
    owner.buttons[internal] = button
    return button
end

local function addConfirmButton(owner, internal, title, x, y, w)
    local button = ISButton:new(x, y, w, BUTTON_HGT, title, owner, NPCFW_CookConfirmUI.onButton)
    button.internal = internal
    button:initialise()
    button:instantiate()
    owner:addChild(button)
    owner.buttons[internal] = button
    return button
end

local function styleButton(button, active)
    if not button then return end
    if button.backgroundColor then
        button.backgroundColor.r = active and 0.18 or 0.08
        button.backgroundColor.g = active and 0.13 or 0.08
        button.backgroundColor.b = active and 0.06 or 0.08
        button.backgroundColor.a = active and 0.96 or 0.58
    end
    if button.borderColor then
        button.borderColor.r = active and 0.92 or 0.42
        button.borderColor.g = active and 0.72 or 0.42
        button.borderColor.b = active and 0.36 or 0.42
        button.borderColor.a = active and 1.0 or 0.72
    end
end

function NPCFW_CookRequestUI:createChildren()
    ISCollapsableWindow.createChildren(self)

    refreshCookMetrics()
    self.buttons = {}
    self.filterMode = self.filterMode or "ALL"
    self.filteredRows = {}

    local th = self:titleBarHeight()
    self.contentY = th + PAD
    self.panelH = self.height - self.contentY - PAD

    self.sidebarX = PAD
    self.sidebarW = SIDEBAR_W
    self.recipeX = self.sidebarX + self.sidebarW + PAD
    self.detailX = self.width - DETAIL_W - PAD
    self.recipeW = self.detailX - self.recipeX - PAD
    if self.recipeW < px(260) then self.recipeW = px(260) end
    self.detailW = DETAIL_W

    self.sidebarTitleY = self.contentY
    self.cookCardY = self.sidebarTitleY + px(25)
    self.cookCardH = px(78)
    self.controlsY = self.cookCardY + self.cookCardH
    self.searchY = self.controlsY + px(28)
    self.queueY = self.searchY + BUTTON_HGT + px(16)
    self.sidebarFooterY = self.contentY + self.panelH - BUTTON_HGT - PAD
    self.queueBoxY = self.queueY + px(20)
    self.queueCancelY = self.sidebarFooterY - BUTTON_HGT - PAD
    self.queueListH = math.max(px(80), self.queueCancelY - self.queueBoxY - PAD)

    self.searchEntry = ISTextEntryBox:new("", self.sidebarX + PAD, self.searchY, self.sidebarW - PAD * 2, BUTTON_HGT)
    self.searchEntry:initialise()
    self.searchEntry:instantiate()
    self.searchEntry:setText("")
    if self.searchEntry.setClearButton then self.searchEntry:setClearButton(true) end
    self:addChild(self.searchEntry)
    self.searchText = ""

    local sideActionW = math.floor((self.sidebarW - PAD * 2 - PAD) / 2)
    addButton(self, "REFRESH", getText("IGUI_NPCFW_CookRequestUI_Refresh"), self.sidebarX + PAD, self.sidebarFooterY, sideActionW)
    addButton(self, "CLOSE", getText("IGUI_NPCFW_CookRequestUI_Close"), self.sidebarX + PAD + sideActionW + PAD, self.sidebarFooterY, sideActionW)

    self.queueList = ISScrollingListBox:new(self.sidebarX + PAD, self.queueBoxY,
        self.sidebarW - PAD * 2, self.queueListH)
    self.queueList:initialise()
    self.queueList:instantiate()
    self.queueList.itemheight = px(48)
    self.queueList.font = NPCFW_UIScale.fontSmall()
    self.queueList.doDrawItem = NPCFW_CookRequestUI.drawQueueItem
    self:addChild(self.queueList)
    addButton(self, "CANCEL_QUEUE", getText("IGUI_NPCFW_CookRequestUI_RemoveSelected"), self.sidebarX + PAD,
        self.queueCancelY, self.sidebarW - PAD * 2)

    self.tabsY = self.contentY
    local tabW = math.floor(self.recipeW / 3)
    addButton(self, "FILTER_AVAILABLE", getText("IGUI_NPCFW_CookRequestUI_Available_2"), self.recipeX, self.tabsY, tabW)
    addButton(self, "FILTER_MISSING", getText("IGUI_NPCFW_CookRequestUI_NeedItems_2"), self.recipeX + tabW, self.tabsY, tabW)
    addButton(self, "FILTER_ALL", getText("IGUI_NPCFW_CookRequestUI_RecipeBook_2"), self.recipeX + tabW * 2, self.tabsY, self.recipeW - tabW * 2)

    self.summaryY = self.tabsY + BUTTON_HGT
    self.summaryH = math.max(px(36), FONT_HGT_SMALL * 2 + px(14))
    self.centerFooterY = self.contentY + self.panelH - BUTTON_HGT - PAD
    self.listY = self.summaryY + self.summaryH
    self.listH = self.centerFooterY - self.listY - PAD

    self.recipeList = ISScrollingListBox:new(self.recipeX, self.listY, self.recipeW, self.listH)
    self.recipeList:initialise()
    self.recipeList:instantiate()
    self.recipeList.itemheight = px(64)
    self.recipeList.font = UIFont.Small
    self.recipeList.doDrawItem = NPCFW_CookRequestUI.drawRecipeItem
    self:addChild(self.recipeList)

    addButton(self, "REQUEST_MEAL", getText("IGUI_NPCFW_CookRequestUI_RequestMeal"), self.recipeX + PAD, self.centerFooterY, self.recipeW - PAD * 2)

    self.detailY = self.contentY
    self.detailH = self.panelH

    self.ingredientsList = ISScrollingListBox:new(0, 0, 100, 100)
    self.ingredientsList:initialise()
    self.ingredientsList:instantiate()
    self.ingredientsList.itemheight = px(34)
    self.ingredientsList.font = UIFont.Small
    self.ingredientsList.doDrawItem = NPCFW_CookRequestUI.drawRequirementItem
    self.ingredientsList:setVisible(false)
    self:addChild(self.ingredientsList)

    self.toolsList = ISScrollingListBox:new(0, 0, 100, 100)
    self.toolsList:initialise()
    self.toolsList:instantiate()
    self.toolsList.itemheight = px(34)
    self.toolsList.font = UIFont.Small
    self.toolsList.doDrawItem = NPCFW_CookRequestUI.drawRequirementItem
    self.toolsList:setVisible(false)
    self:addChild(self.toolsList)
end

function NPCFW_CookRequestUI:scanCookInfo()
    local info = {
        displayName = characterName(self.cook),
        jobLabel = getText("IGUI_NPCFW_Common_Cook"),
        task = getText("IGUI_NPCFW_Common_Idle"),
    }

    if not npcfwGetPlayerFactionRoster then return info end

    local id = characterId(self.cook)
    if id == "" then return info end

    local ok, roster = pcall(npcfwGetPlayerFactionRoster)
    if not ok or not roster then return info end

    for _, entry in ipairs(tableRows(roster)) do
        if tostring(entry.npcId or "") == id then
            info.displayName = tostring(entry.displayName or info.displayName)
            info.jobLabel = tostring(entry.safehouseJobLabel or info.jobLabel)
            info.task = humanizeTask(entry.currentSafehouseTask or "IDLE")
            return info
        end
    end

    return info
end

function NPCFW_CookRequestUI:queueDisplayEntry(requestId, quantity, state, active, queueIndex)
    local recipe = recipeRowForRequest(self.rows, requestId)
    local name = recipe and tostring(recipe.name or recipe.outputName or requestId) or getText("IGUI_NPCFW_CookRequestUI_AutomaticCooking")
    if not recipe and tostring(requestId or "") ~= "" then
        name = humanizeTask(tostring(requestId):gsub("^COOK_ITEM:", getText("IGUI_NPCFW_CookRequestUI_Cook")))
    end
    return {
        key = active and ("ACTIVE:" .. tostring(requestId or ""))
            or ("QUEUE:" .. tostring(queueIndex or 0) .. ":" .. tostring(requestId or "")),
        requestId = tostring(requestId or ""),
        name = name,
        iconFullType = recipe and (recipe.iconFullType or recipe.outputFullType) or "",
        quantity = math.max(1, math.floor(tonumber(quantity or 1) or 1)),
        state = humanizeTask(state or (active and getText("IGUI_NPCFW_Common_Cooking") or getText("IGUI_NPCFW_Common_Queued"))),
        active = active == true,
        cancelable = active ~= true and tonumber(queueIndex or 0) > 0,
        queueIndex = math.floor(tonumber(queueIndex or 0) or 0),
    }
end

function NPCFW_CookRequestUI:populateQueueList()
    if not self.queueList then return end
    local selectedKey = nil
    local selected = self.queueList.items and self.queueList.items[self.queueList.selected]
    if selected and selected.item then selectedKey = selected.item.key end
    local oldScroll = self.queueList:getYScroll()

    self.queueList:clear()
    self.queueList:setScrollHeight(0)
    local status = self.queueStatus or {}
    local selectedIndex = -1
    if status.active == true then
        local entry = self:queueDisplayEntry(status.activeRequestId, 1, status.activeState, true, 0)
        self.queueList:addItem(entry.name, entry)
        if entry.key == selectedKey then selectedIndex = #self.queueList.items end
    end
    for _, queued in ipairs(tableRows(status.queue)) do
        local blocked = tostring(queued.blockedReason or "")
        local state = blocked ~= "" and (getText("IGUI_NPCFW_CookRequestUI_Waiting") .. blocked) or getText("IGUI_NPCFW_Common_Queued")
        local entry = self:queueDisplayEntry(queued.recipeId, queued.quantity, state, false, queued.queueIndex)
        self.queueList:addItem(entry.name, entry)
        if entry.key == selectedKey then selectedIndex = #self.queueList.items end
    end

    if #self.queueList.items == 0 then
        self.queueList.selected = -1
    elseif selectedIndex > 0 then
        self.queueList.selected = selectedIndex
    else
        self.queueList.selected = 1
    end
    self.queueList:setYScroll(oldScroll)
end

function NPCFW_CookRequestUI:refreshQueue(skipCookInfoScan)
    if skipCookInfoScan ~= true then
        self.cookInfo = self:scanCookInfo()
    end
    if npcfwGetCookQueueStatus then
        local ok, status = pcall(npcfwGetCookQueueStatus, self.cook)
        if ok and status then self.queueStatus = status end
    end
    self.queueStatus = self.queueStatus or { queue = {}, active = false, queuedUnits = 0, capacity = 0 }
    if self.queueStatus.active == true and self.cookInfo then
        self.cookInfo.task =
            humanizeTask(self.queueStatus.activeState or self.cookInfo.task or getText("IGUI_NPCFW_Common_Cooking"))
    end
    self:populateQueueList()
    self.nextQueueRefreshMs = nowMs() + 750
    self:updateButtons()
end

function NPCFW_CookRequestUI:refresh()
    self.options = nil
    self.rows = {}
    self.cookInfo = self:scanCookInfo()

    if npcfwGetCookRequestOptions then
        local ok, result = pcall(npcfwGetCookRequestOptions, self.cook)
        if ok and result then
            self.options = result
            self.rows = tableRows(result.recipes)
        else
            self.options = { status = "ERROR", message = getText("IGUI_NPCFW_CookRequestUI_CookRequestScanFailed") }
        end
    else
        self.options = { status = "ERROR", message = getText("IGUI_NPCFW_CookRequestUI_CookRequestScannerIsNotReady") }
    end

    self:populateRecipeList()
    self:refreshQueue(true)
    setButtonEnabled(self.buttons and self.buttons.REFRESH, true)
    self:updateButtons()
end

function NPCFW_CookRequestUI:populateRecipeList()
    if not self.recipeList then return end

    local previousId = nil
    if self.recipeList.items and self.recipeList.items[self.recipeList.selected] then
        previousId = self.recipeList.items[self.recipeList.selected].item.id
    end

    self.recipeList:clear()
    self.recipeList:setScrollHeight(0)
    self.recipeList:setYScroll(0)
    self.filteredRows = {}

    local searchText = self.searchText or ""
    for _, row in ipairs(self.rows or {}) do
        if statusMatchesFilter(row, self.filterMode)
            and matchesSearch(row, searchText) then
            table.insert(self.filteredRows, row)
        end
    end

    sortRecipes(self.filteredRows, self.filterMode)
    self.recipeList.filterMode = self.filterMode

    local selected = 1
    for index, row in ipairs(self.filteredRows) do
        self.recipeList:addItem(tostring(row.name or row.id or getText("IGUI_NPCFW_CookRequestUI_Recipe")), row)
        if previousId and row.id == previousId then selected = index end
    end

    if #self.recipeList.items == 0 then
        self.recipeList.selected = -1
    else
        self.recipeList.selected = selected
    end
    self:updateTabTitles()
    self:updateDetailLists(true)
end

function NPCFW_CookRequestUI:updateTabTitles()
    local availableCount = 0
    local missingCount = 0
    local matchingCount = 0
    local searchText = self.searchText or ""
    for _, row in ipairs(self.rows or {}) do
        if matchesSearch(row, searchText) then
            matchingCount = matchingCount + 1
            if row.enabled == true then availableCount = availableCount + 1 end
            if statusMatchesFilter(row, "MISSING") then missingCount = missingCount + 1 end
        end
    end
    if self.buttons and self.buttons.FILTER_AVAILABLE then
        self.buttons.FILTER_AVAILABLE:setTitle(getText("IGUI_NPCFW_CookRequestUI_Available") .. tostring(availableCount) .. ")")
    end
    if self.buttons and self.buttons.FILTER_MISSING then
        self.buttons.FILTER_MISSING:setTitle(getText("IGUI_NPCFW_CookRequestUI_NeedItems") .. tostring(missingCount) .. ")")
    end
    if self.buttons and self.buttons.FILTER_ALL then
        self.buttons.FILTER_ALL:setTitle(getText("IGUI_NPCFW_CookRequestUI_RecipeBook") .. tostring(matchingCount) .. ")")
    end
end

function NPCFW_CookRequestUI:update()
    ISCollapsableWindow.update(self)
    if self.searchEntry then
        local text = lowerTrim(self.searchEntry:getInternalText())
        if text ~= self.searchText then
            self.searchText = text
            self:populateRecipeList()
            self:updateButtons()
        end
    end
    if nowMs() >= (self.nextQueueRefreshMs or 0) then
        self:refreshQueue()
    end
    self:updateDetailLists(false)
end

function NPCFW_CookRequestUI:updateButtons()
    local row = selectedRecipe(self.recipeList)
    local canRequest = row and row.enabled == true and npcfwRequestCookRecipe ~= nil
    setButtonEnabled(self.buttons and self.buttons.REQUEST_MEAL, canRequest)
    local queueSelection = self.queueList and self.queueList.items
        and self.queueList.items[self.queueList.selected]
    local canCancel = queueSelection and queueSelection.item
        and queueSelection.item.cancelable == true and npcfwCancelCookRequest ~= nil
    setButtonEnabled(self.buttons and self.buttons.CANCEL_QUEUE, canCancel)

    local activeMap = {
        FILTER_ALL = self.filterMode == "ALL",
        FILTER_AVAILABLE = self.filterMode == "AVAILABLE",
        FILTER_MISSING = self.filterMode == "MISSING",
    }
    for key, active in pairs(activeMap) do
        styleButton(self.buttons and self.buttons[key], active)
    end
end

function NPCFW_CookRequestUI:setFilterMode(mode)
    self.filterMode = tostring(mode or "ALL")
    self:populateRecipeList()
    self:updateButtons()
end

function NPCFW_CookRequestUI:onButton(button)
    if not button then return end

    if button.internal == "REFRESH" then
        self:refresh()
    elseif button.internal == "FILTER_ALL" then
        self:setFilterMode("ALL")
    elseif button.internal == "FILTER_AVAILABLE" then
        self:setFilterMode("AVAILABLE")
    elseif button.internal == "FILTER_MISSING" then
        self:setFilterMode("MISSING")
    elseif button.internal == "REQUEST_MEAL" then
        self:openRequestConfirm()
    elseif button.internal == "CANCEL_QUEUE" then
        local selected = self.queueList and self.queueList.items
            and self.queueList.items[self.queueList.selected]
        local entry = selected and selected.item or nil
        if entry and entry.cancelable == true and npcfwCancelCookRequest then
            local ok, removed = pcall(npcfwCancelCookRequest, self.cook, entry.queueIndex)
            if ok and removed then self:refresh() end
        end
    elseif button.internal == "CLOSE" then
        self:close()
    end

    self:updateButtons()
end

function NPCFW_CookRequestUI:openRequestConfirm()
    local row = selectedRecipe(self.recipeList)
    if not row or row.enabled ~= true then return end

    local requestId = tostring(row.backendRecipeId or row.id or "")
    local maxQuantity = 1
    if npcfwGetCookRequestCapacity then
        local ok, capacity = pcall(npcfwGetCookRequestCapacity, self.cook, requestId)
        if ok then maxQuantity = math.max(0, math.floor(tonumber(capacity or 0) or 0)) end
    end
    if maxQuantity < 1 then
        if self.player and self.player.Say then self.player:Say(getText("IGUI_NPCFW_CookRequestUI_ThereIsNotEnoughAvailableStockForAnotherRequest")) end
        self:refresh()
        return
    end

    if NPCFW_CookConfirmUI.instance then
        NPCFW_CookConfirmUI.instance:close()
    end

    local screenW = getCore():getScreenWidth()
    local screenH = getCore():getScreenHeight()
    local width = px(470)
    local height = px(270)
    local x = math.floor((screenW - width) / 2)
    local y = math.floor((screenH - height) / 2)

    local ui = NPCFW_CookConfirmUI:new(x, y, width, height, self, row, maxQuantity)
    ui:initialise()
    ui:addToUIManager()
    ui:bringToTop()
    NPCFW_CookConfirmUI.instance = ui
end

function NPCFW_CookRequestUI:confirmRequest(row, quantity)
    if row and row.enabled == true and npcfwRequestCookRecipe then
        local requestId = tostring(row.backendRecipeId or row.id or "")
        quantity = math.max(1, math.floor(tonumber(quantity or 1) or 1))
        local ok, queued = pcall(npcfwRequestCookRecipe, self.cook, requestId, quantity)
        if ok and queued then
            if self.player and self.player.Say then
                self.player:Say(quantity > 1 and (getText("IGUI_NPCFW_CookRequestUI_Cook") .. tostring(quantity) .. getText("IGUI_NPCFW_CookRequestUI_BatchesWhenYouCan"))
                    or getText("IGUI_NPCFW_CookRequestUI_CookThisWhenYouCan"))
            end
            self:refresh()
            return true
        elseif self.player and self.player.Say then
            self.player:Say(getText("IGUI_NPCFW_CookRequestUI_TheAvailableStockOrQueueChangedCheckTheRequestAgain"))
        end
    end
    return false
end

function NPCFW_CookRequestUI:drawItemIcon(fullType, label, x, y, size, alpha)
    drawItemIcon(self, fullType, label, x, y, size, alpha)
end

function NPCFW_CookRequestUI:drawPanel(x, y, w, h)
    self:drawRect(x, y, w, h, 0.98, 0.02, 0.02, 0.02)
    self:drawRectBorder(x, y, w, h, 0.74, 0.42, 0.42, 0.42)
end

function NPCFW_CookRequestUI:drawPanelTitle(x, y, w, title)
    self:drawRect(x, y, w, px(25), 0.88, 0.08, 0.08, 0.08)
    self:drawRectBorder(x, y, w, px(25), 0.60, 0.34, 0.34, 0.34)
    self:drawText(title, x + px(8), y + px(6), 1, 1, 1, 1, UIFont.Small)
end

function NPCFW_CookRequestUI:drawRecipeItem(y, item, alt)
    if not item.height then item.height = self.itemheight end
    self:drawRect(0, y, self:getWidth(), item.height - 1, 1.0, 0.03, 0.03, 0.03)
    if alt then
        self:drawRect(0, y, self:getWidth(), item.height - 1, 0.10, 1, 1, 1)
    end
    if self.selected == item.index then
        self:drawSelection(0, y, self:getWidth(), item.height - 1)
    elseif self.mouseoverselected == item.index and self:isMouseOver() and not self:isMouseOverScrollBar() then
        self:drawMouseOverHighlight(0, y, self:getWidth(), item.height - 1)
    end

    local row = item.item or {}
    local iconY = y + math.floor((item.height - ICON) / 2)
    drawItemIcon(self, row.iconFullType or row.outputFullType, row.outputName or row.name, px(8), iconY, ICON, row.enabled == true and 1 or 0.75)

    local sr, sg, sb = statusColor(row.status)
    local badgeW = px(102)
    local badgeX = self:getWidth() - badgeW - px(8)
    local textX = px(54)
    local textW = math.max(px(120), badgeX - textX - px(8))
    local titleChars = math.max(18, math.floor(textW / 7))
    local detailChars = math.max(24, math.floor(textW / 6))

    self:drawText(truncateText(row.name or row.id or getText("IGUI_NPCFW_Common_Recipe"), titleChars), textX, y + px(8), 0.95, 0.95, 0.95, 1, UIFont.Small)
    local detail = recipeMeta(row)
    if self.filterMode == "MISSING" then
        local missing = missingRequirementSummary(row, 3)
        if missing ~= "" then detail = getText("IGUI_NPCFW_CookRequestUI_Get") .. missing end
    elseif self.filterMode == "ALL" then
        detail = recipeBookMeta(row)
    end
    self:drawText(truncateText(detail, detailChars), textX, y + px(31), 0.66, 0.76, 0.86, 1, UIFont.Small)

    self:drawRect(badgeX, y + px(12), badgeW, px(22), 0.34, sr * 0.25, sg * 0.25, sb * 0.25)
    self:drawRectBorder(badgeX, y + px(12), badgeW, px(22), 0.82, sr, sg, sb)
    self:drawTextCentre(truncateText(row.statusLabel or row.status or "", 15), badgeX + badgeW / 2, y + px(16), sr, sg, sb, 1, UIFont.Small)

    return y + item.height
end

function NPCFW_CookRequestUI:drawQueueItem(y, item, alt)
    if not item.height then item.height = self.itemheight end
    local entry = item.item or {}
    self:drawRect(0, y, self:getWidth(), item.height - 1, 0.94, 0.03, 0.03, 0.03)
    if alt then self:drawRect(0, y, self:getWidth(), item.height - 1, 0.07, 1, 1, 1) end
    if self.selected == item.index then
        self:drawSelection(0, y, self:getWidth(), item.height - 1)
    elseif self.mouseoverselected == item.index and self:isMouseOver() and not self:isMouseOverScrollBar() then
        self:drawMouseOverHighlight(0, y, self:getWidth(), item.height - 1)
    end

    local badgeW = px(42)
    local active = entry.active == true
    local br, bg, bb = active and 0.38 or 0.72, active and 0.72 or 0.62, active and 0.98 or 0.34
    self:drawRect(px(6), y + px(8), badgeW, px(22), 0.42, br * 0.22, bg * 0.22, bb * 0.22)
    self:drawRectBorder(px(6), y + px(8), badgeW, px(22), 0.78, br, bg, bb)
    self:drawTextCentre(active and getText("IGUI_NPCFW_Common_Now") or ("x" .. tostring(entry.quantity or 1)),
        px(6) + badgeW / 2, y + px(12), br, bg, bb, 1, UIFont.Small)

    local textX = px(55)
    local textW = math.max(px(90), self:getWidth() - textX - px(8))
    self:drawText(truncateText(entry.name or getText("IGUI_NPCFW_CookRequestUI_CookingRequest"), math.max(14, math.floor(textW / 7))),
        textX, y + px(5), 0.94, 0.94, 0.94, 1, UIFont.Small)
    local sr, sg, sb = active and 0.56 or 0.72, active and 0.78 or 0.72, active and 0.96 or 0.72
    self:drawText(truncateText(entry.state or getText("IGUI_NPCFW_Common_Queued"), math.max(18, math.floor(textW / 6))),
        textX, y + px(25), sr, sg, sb, 1, UIFont.Small)
    return y + item.height
end

function NPCFW_CookRequestUI:drawSection(x, y, w, title)
    self:drawRect(x, y, w, px(24), 0.88, 0.07, 0.07, 0.07)
    self:drawRectBorder(x, y, w, px(24), 0.65, 0.36, 0.36, 0.36)
    self:drawText(title, x + px(8), y + px(5), 1, 1, 1, 1, UIFont.Small)
end

function NPCFW_CookRequestUI.drawRequirementItem(list, y, item, alt)
    if not item.height then item.height = list.itemheight end
    local entry = item.item or {}
    local available = entry.available == true
    local r, g, b = 0.78, 0.78, 0.78
    if available then r, g, b = 0.60, 0.92, 0.58 else r, g, b = 0.95, 0.42, 0.38 end

    list:drawRect(0, y, list:getWidth(), item.height - 1, 0.48, 0.05, 0.05, 0.05)
    if alt then
        list:drawRect(0, y, list:getWidth(), item.height - 1, 0.08, 1, 1, 1)
    end

    drawItemIcon(list, entry.fullType, entry.label, px(4), y + px(4), px(26), available and 1 or 0.45)
    local amount = tostring(entry.amountLabel or "")
    local statusX = list:getWidth() - px(62)
    local amountW = amount ~= "" and px(42) or 0
    local labelW = math.max(px(70), statusX - px(36) - amountW - px(6))
    local labelChars = math.max(12, math.floor(labelW / 6))
    list:drawText(truncateText(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput"), labelChars), px(36), y + px(5), 0.88, 0.88, 0.88, 1, UIFont.Small)
    if amount ~= "" then
        list:drawTextCentre(amount, statusX - amountW / 2 - px(4), y + px(6), 0.78, 0.84, 0.92, 1, UIFont.Small)
    end
    list:drawText(available and getText("IGUI_NPCFW_Common_Ready") or getText("IGUI_NPCFW_Common_Missing"), statusX, y + px(6), r, g, b, 1, UIFont.Small)
    return y + item.height
end

function NPCFW_CookRequestUI:populateRequirementList(list, entries)
    if not list then return end

    list:clear()
    list:setScrollHeight(0)
    list:setYScroll(0)
    list.selected = -1

    for _, entry in ipairs(tableRows(entries)) do
        list:addItem(tostring(entry.label or getText("IGUI_NPCFW_CookRequestUI_RequiredInput")), entry)
    end
end

function NPCFW_CookRequestUI:updateDetailLists(force)
    local row = selectedRecipe(self.recipeList)
    local key = ""
    if row then
        key = tostring(row.id or "") .. "|" .. tostring(row.status or "") .. "|" .. tostring(row.missingTools or "") .. "|" .. tostring(row.missingIngredients or "")
    end
    if not force and self.detailRowKey == key then return end

    self.detailRowKey = key
    self:populateRequirementList(self.ingredientsList, row and row.ingredients)
    self:populateRequirementList(self.toolsList, row and row.tools)
end

function NPCFW_CookRequestUI:layoutRequirementList(list, x, y, w, h, entries, emptyText)
    if not list then return end

    local rows = tableRows(entries)
    list:setX(x)
    list:setY(y)
    list:setWidth(w)
    list:setHeight(h)

    if #rows == 0 then
        list:setVisible(false)
        self:drawRect(x, y, w, math.min(28, h), 0.38, 0.04, 0.04, 0.04)
        self:drawText(emptyText, x + 8, y + 7, 0.62, 0.62, 0.62, 1, UIFont.Small)
    else
        list:setVisible(true)
    end
end

function NPCFW_CookRequestUI:drawStatBox(x, y, w, title, value)
    self:drawRect(x, y, w, px(35), 0.45, 0.06, 0.06, 0.06)
    self:drawRectBorder(x, y, w, px(35), 0.45, 0.30, 0.30, 0.30)
    self:drawText(title, x + px(6), y + px(4), 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(tostring(value or "0"), x + px(6), y + px(18), 0.92, 0.92, 0.92, 1, UIFont.Small)
end

function NPCFW_CookRequestUI:drawSidebar()
    local x = self.sidebarX
    local y = self.contentY
    local w = self.sidebarW
    local h = self.panelH
    self:drawPanel(x, y, w, h)
    self:drawPanelTitle(x, y, w, "Cook")

    local info = self.cookInfo or {}
    self:drawRect(x, self.cookCardY, w, self.cookCardH, 0.62, 0.06, 0.06, 0.06)
    self:drawRectBorder(x, self.cookCardY, w, self.cookCardH, 0.35, 0.28, 0.28, 0.28)

    local textX = x + PAD
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_AssignedCook"), textX, self.cookCardY + px(8), 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(truncateText(info.displayName or getText("IGUI_NPCFW_CookRequestUI_AssignedCook_2"), 30), textX, self.cookCardY + px(23), 1, 1, 1, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_CurrentTask"), textX, self.cookCardY + px(44), 0.62, 0.62, 0.62, 1, UIFont.Small)
    self:drawText(truncateText(info.task or getText("IGUI_NPCFW_Common_Idle"), 30), textX, self.cookCardY + px(59), 0.56, 0.78, 0.96, 1, UIFont.Small)

    self:drawRect(x, self.controlsY, w, self.queueY - self.controlsY - px(6), 0.44, 0.04, 0.04, 0.04)
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_SearchRecipe"), x + PAD, self.controlsY + px(8), 0.68, 0.68, 0.68, 1, UIFont.Small)

    local queueStatus = self.queueStatus or {}
    local queued = math.floor(tonumber(queueStatus.queuedUnits or 0) or 0)
    local capacity = math.floor(tonumber(queueStatus.capacity or 0) or 0)
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_CookingQueue"), x + PAD, self.queueY, 0.68, 0.68, 0.68, 1, UIFont.Small)
    self:drawTextRight(tostring(queued) .. " / " .. tostring(capacity), x + w - PAD,
        self.queueY, 0.68, 0.68, 0.68, 1, UIFont.Small)
    self:drawRect(x + PAD, self.queueBoxY, w - PAD * 2, self.queueListH,
        0.44, 0.04, 0.04, 0.04)
    self:drawRectBorder(x + PAD, self.queueBoxY, w - PAD * 2, self.queueListH,
        0.36, 0.25, 0.25, 0.25)
    if not self.queueList or #self.queueList.items == 0 then
        self:drawTextCentre(getText("IGUI_NPCFW_CookRequestUI_NoCookingRequests"), x + w / 2,
            self.queueBoxY + px(18), 0.58, 0.58, 0.58, 1, UIFont.Small)
    end

    self:drawRect(x, self.sidebarFooterY - px(8), w, BUTTON_HGT + PAD + px(8), 0.58, 0.04, 0.04, 0.04)
end

function NPCFW_CookRequestUI:drawRecipePanel()
    local x = self.recipeX
    local y = self.contentY
    local w = self.recipeW
    local h = self.panelH
    self:drawPanel(x, y, w, h)

    self:drawRect(x, self.tabsY, w, BUTTON_HGT, 0.72, 0.04, 0.04, 0.04)
    self:drawRect(x, self.summaryY, w, self.summaryH, 0.42, 0.04, 0.04, 0.04)
    self:drawRectBorder(x, self.summaryY, w, self.summaryH, 0.32, 0.25, 0.25, 0.25)

    local options = self.options or {}
    local recipeCount = tonumber(options.recipeCount or #(self.rows or {})) or 0
    local shownCount = #(self.filteredRows or {})
    local availableCount = 0
    for _, row in ipairs(self.rows or {}) do
        if row.enabled == true then availableCount = availableCount + 1 end
    end

    local summaryLine = tostring(shownCount) .. getText("IGUI_NPCFW_CookRequestUI_Shown") .. tostring(availableCount)
        .. getText("IGUI_NPCFW_CookRequestUI_Available_3") .. tostring(math.floor(recipeCount)) .. getText("IGUI_NPCFW_CookRequestUI_KnownRecipes")
    local contextLine = getText("IGUI_NPCFW_CookRequestUI_Food") .. tostring(math.floor(tonumber(options.foodStorageCount or 0) or 0))
        .. getText("IGUI_NPCFW_CookRequestUI_Tools") .. tostring(math.floor(tonumber(options.toolStorageCount or 0) or 0))
        .. getText("IGUI_NPCFW_CookRequestUI_Stations") .. tostring(math.floor(tonumber(options.stationCount or 0) or 0))
    if self.filterMode == "MISSING" then
        local uniqueItems, priorities = restockPriorities(self.filteredRows)
        summaryLine = tostring(shownCount) .. getText("IGUI_NPCFW_CookRequestUI_RecipesBlockedBy") .. tostring(uniqueItems) .. getText("IGUI_NPCFW_CookRequestUI_MissingItemType")
            .. (uniqueItems == 1 and "" or "s")
        contextLine = priorities ~= "" and (getText("IGUI_NPCFW_CookRequestUI_RestockFirst") .. priorities) or getText("IGUI_NPCFW_CookRequestUI_NoItemShortagesMatchThisSearch")
    elseif self.filterMode == "ALL" then
        summaryLine = getText("IGUI_NPCFW_CookRequestUI_RecipeBook_3") .. tostring(shownCount) .. getText("IGUI_NPCFW_CookRequestUI_Shown") .. tostring(availableCount) .. getText("IGUI_NPCFW_CookRequestUI_ReadyNow")
        contextLine = getText("IGUI_NPCFW_CookRequestUI_BrowseByCategoryOrSearchByRecipeOutputIngredientOrTool")
    end
    self:drawText(truncateText(summaryLine, 74), x + px(8), self.summaryY + px(7), 0.82, 0.82, 0.82, 1, UIFont.Small)
    self:drawText(truncateText(contextLine, 80), x + px(8), self.summaryY + px(7) + FONT_HGT_SMALL + px(2), 0.74, 0.74, 0.74, 1, UIFont.Small)

    local message = tostring(options.message or "")
    if message ~= "" then
        self:drawText(truncateText(message, 44), x + math.max(px(260), w - px(330)), self.summaryY + px(14), 0.95, 0.72, 0.42, 1, UIFont.Small)
    end

    self:drawRect(x, self.listY, w, self.listH, 0.68, 0, 0, 0)
    self:drawRectBorder(x, self.listY, w, self.listH, 0.62, 0.42, 0.42, 0.42)
    if shownCount == 0 then
        local emptyText = getText("IGUI_NPCFW_CookRequestUI_NoRecipesMatchThisSearch")
        if (self.searchText or "") == "" then
            if self.filterMode == "AVAILABLE" then
                emptyText = getText("IGUI_NPCFW_CookRequestUI_NothingCanBeCookedWithTheCurrentStock")
            elseif self.filterMode == "MISSING" then
                emptyText = getText("IGUI_NPCFW_CookRequestUI_NoRecipesAreWaitingOnIngredientsOrTools")
            elseif self.filterMode == "ALL" then
                emptyText = getText("IGUI_NPCFW_CookRequestUI_NoCookingRecipesWereDiscovered")
            end
        end
        self:drawTextCentre(emptyText, x + w / 2, self.listY + px(22), 0.72, 0.72, 0.72, 1, UIFont.Small)
    end
    self:drawRect(x, self.centerFooterY - px(8), w, BUTTON_HGT + PAD + px(8), 0.58, 0.04, 0.04, 0.04)
end

function NPCFW_CookRequestUI:drawDetailPanel()
    local x = self.detailX
    local y = self.detailY
    local w = self.detailW
    local h = self.detailH
    self:drawPanel(x, y, w, h)
    self:drawPanelTitle(x, y, w, getText("IGUI_NPCFW_CookRequestUI_RecipeDetails"))

    local row = selectedRecipe(self.recipeList)
    if not row then
        if self.ingredientsList then self.ingredientsList:setVisible(false) end
        if self.toolsList then self.toolsList:setVisible(false) end
        self:drawText(getText("IGUI_NPCFW_CookRequestUI_SelectACookingRecipe"), x + PAD, y + px(42), 0.92, 0.92, 0.92, 1, UIFont.Medium)
        self:drawText(getText("IGUI_NPCFW_CookRequestUI_IngredientsToolsAndStationInfoWillAppearHere"), x + PAD, y + px(70), 0.74, 0.74, 0.74, 1, UIFont.Small)
        return
    end

    local heroY = y + px(25)
    local heroH = px(78)
    local textX = x + px(76)
    local sr, sg, sb = statusColor(row.status)
    self:drawRect(x, heroY, w, heroH, 0.62, 0.06, 0.06, 0.06)
    self:drawRectBorder(x, heroY, w, heroH, 0.35, 0.28, 0.28, 0.28)
    self:drawItemIcon(row.iconFullType or row.outputFullType, row.outputName or row.name, x + PAD, heroY + px(12), px(54), row.enabled == true and 1 or 0.75)
    self:drawText(truncateText(row.name or row.id or getText("IGUI_NPCFW_Common_Recipe"), 29), textX, heroY + px(11), 1, 1, 1, 1, UIFont.Medium)
    self:drawText(tostring(row.outputName or "") .. getText("IGUI_NPCFW_CookRequestUI_X") .. tostring(math.max(1, math.floor(tonumber(row.outputCount or 1) or 1))), textX, heroY + px(36), 0.78, 0.78, 0.78, 1, UIFont.Small)
    self:drawText(row.statusLabel or row.status or "", textX, heroY + px(55), sr, sg, sb, 1, UIFont.Small)

    local bodyY = heroY + px(90)
    local statW = math.floor((w - PAD * 2 - px(8)) / 2)
    local options = self.options or {}
    self:drawStatBox(x + PAD, bodyY, statW, getText("IGUI_NPCFW_CookRequestUI_FoodStores"), math.floor(tonumber(options.foodStorageCount or 0) or 0))
    self:drawStatBox(x + PAD + statW + px(8), bodyY, statW, getText("IGUI_NPCFW_Common_Stations"), math.floor(tonumber(options.stationCount or 0) or 0))

    bodyY = bodyY + px(45)
    local listX = x + PAD
    local listW = w - PAD * 2
    local blockedReason = row.enabled ~= true and tostring(row.backendMessage or "") or ""
    if blockedReason ~= "" then
        local line1, line2 = splitBlockedReason(blockedReason, math.max(24, math.floor((listW - px(16)) / 6)))
        self:drawRect(listX, bodyY, listW, px(54), 0.52, 0.16, 0.08, 0.03)
        self:drawRectBorder(listX, bodyY, listW, px(54), 0.74, sr, sg, sb)
        self:drawText(getText("IGUI_NPCFW_CookRequestUI_WhyUnavailable"), listX + px(8), bodyY + px(5), sr, sg, sb, 1, UIFont.Small)
        self:drawText(line1, listX + px(8), bodyY + px(21), 0.88, 0.88, 0.88, 1, UIFont.Small)
        if line2 ~= "" then
            self:drawText(line2, listX + px(8), bodyY + px(36), 0.88, 0.88, 0.88, 1, UIFont.Small)
        end
        bodyY = bodyY + px(64)
    end
    local listBottom = y + h - PAD
    local headerH = px(24)
    local gap = px(10)
    local availableH = math.max(px(190), listBottom - bodyY)
    local listH = math.max(px(68), math.floor((availableH - headerH * 2 - gap) / 2))

    self:drawSection(listX, bodyY, listW, getText("IGUI_NPCFW_Common_Ingredients"))
    self:layoutRequirementList(self.ingredientsList, listX, bodyY + headerH + 1, listW, listH, row.ingredients, getText("IGUI_NPCFW_CookRequestUI_NoListedIngredients"))

    local toolsY = bodyY + headerH + 1 + listH + gap
    local toolsH = math.max(px(60), listBottom - toolsY - headerH - 1)
    self:drawSection(listX, toolsY, listW, getText("IGUI_NPCFW_CookRequestUI_ToolsCookware"))
    self:layoutRequirementList(self.toolsList, listX, toolsY + headerH + 1, listW, toolsH, row.tools, getText("IGUI_NPCFW_CookRequestUI_NoListedToolsOrCookware"))
end

function NPCFW_CookConfirmUI:createChildren()
    ISCollapsableWindow.createChildren(self)

    self.buttons = {}
    self.quantityY = self.height - BUTTON_HGT * 2 - PAD * 3
    addConfirmButton(self, "QTY_MINUS", "-", px(112), self.quantityY, px(42))
    addConfirmButton(self, "QTY_PLUS", "+", px(204), self.quantityY, px(42))
    addConfirmButton(self, "QTY_MAX", getText("IGUI_NPCFW_Common_Max"), px(254), self.quantityY, px(66))
    addConfirmButton(self, "CANCEL", getText("IGUI_NPCFW_Common_Cancel"), PAD, self.height - BUTTON_HGT - PAD, px(120))
    addConfirmButton(self, "CONFIRM", getText("IGUI_NPCFW_CookRequestUI_ConfirmRequest"), self.width - px(170) - PAD, self.height - BUTTON_HGT - PAD, px(170))
    self:updateButtons()
end

function NPCFW_CookConfirmUI:setQuantity(quantity)
    self.quantity = math.max(1, math.min(self.maxQuantity or 1,
        math.floor(tonumber(quantity or 1) or 1)))
    self:updateButtons()
end

function NPCFW_CookConfirmUI:updateButtons()
    setButtonEnabled(self.buttons and self.buttons.QTY_MINUS, (self.quantity or 1) > 1)
    setButtonEnabled(self.buttons and self.buttons.QTY_PLUS, (self.quantity or 1) < (self.maxQuantity or 1))
    setButtonEnabled(self.buttons and self.buttons.QTY_MAX, (self.quantity or 1) < (self.maxQuantity or 1))
    setButtonEnabled(self.buttons and self.buttons.CONFIRM,
        self.row and self.row.enabled == true and (self.maxQuantity or 0) > 0)
    if self.buttons and self.buttons.CONFIRM then
        local count = self.quantity or 1
        self.buttons.CONFIRM:setTitle(count > 1 and (getText("IGUI_NPCFW_CookRequestUI_Queue") .. tostring(count) .. getText("IGUI_NPCFW_CookRequestUI_Batches")) or getText("IGUI_NPCFW_CookRequestUI_Queue1Batch"))
    end
end

function NPCFW_CookConfirmUI:onButton(button)
    if not button then return end
    if button.internal == "CONFIRM" then
        if self.owner then self.owner:confirmRequest(self.row, self.quantity) end
        self:close()
    elseif button.internal == "QTY_MINUS" then
        self:setQuantity((self.quantity or 1) - 1)
    elseif button.internal == "QTY_PLUS" then
        self:setQuantity((self.quantity or 1) + 1)
    elseif button.internal == "QTY_MAX" then
        self:setQuantity(self.maxQuantity or 1)
    elseif button.internal == "CANCEL" then
        self:close()
    end
end

function NPCFW_CookConfirmUI:prerender()
    ISCollapsableWindow.prerender(self)

    local row = self.row or {}
    local y = self:titleBarHeight() + PAD
    local w = self.width - PAD * 2
    local sr, sg, sb = statusColor(row.status)

    self:drawRect(PAD, y, w, px(78), 0.92, 0.05, 0.05, 0.05)
    self:drawRectBorder(PAD, y, w, px(78), 0.58, 0.36, 0.36, 0.36)
    drawItemIcon(self, row.iconFullType or row.outputFullType, row.outputName or row.name, PAD + px(12), y + px(12), px(54), row.enabled == true and 1 or 0.75)
    self:drawText(truncateText(row.name or row.id or getText("IGUI_NPCFW_Common_Recipe"), 38), PAD + px(78), y + px(10), 1, 1, 1, 1, UIFont.Medium)
    local outputPerBatch = math.max(1, math.floor(tonumber(row.outputCount or 1) or 1))
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_PerBatch") .. tostring(row.outputName or row.name or getText("IGUI_NPCFW_Common_Meal")) .. getText("IGUI_NPCFW_CookRequestUI_X") .. tostring(outputPerBatch), PAD + px(78), y + px(36), 0.78, 0.78, 0.78, 1, UIFont.Small)
    self:drawText(row.statusLabel or row.status or "", PAD + px(78), y + px(55), sr, sg, sb, 1, UIFont.Small)

    local infoY = y + px(92)
    local quantity = self.quantity or 1
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_AvailableStockUpTo") .. tostring(self.maxQuantity or 1) .. getText("IGUI_NPCFW_CookRequestUI_BatchEs"),
        PAD, infoY, 0.72, 0.82, 0.92, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_ExpectedOutput") .. tostring(row.outputName or row.name or getText("IGUI_NPCFW_Common_Meal"))
        .. getText("IGUI_NPCFW_CookRequestUI_X") .. tostring(outputPerBatch * quantity), PAD, infoY + px(22),
        0.82, 0.82, 0.82, 1, UIFont.Small)
    self:drawText(getText("IGUI_NPCFW_CookRequestUI_Quantity"), PAD, self.quantityY + px(5), 0.92, 0.92, 0.92, 1, UIFont.Small)
    self:drawRect(px(160), self.quantityY, px(38), BUTTON_HGT, 0.78, 0.04, 0.04, 0.04)
    self:drawRectBorder(px(160), self.quantityY, px(38), BUTTON_HGT, 0.76, 0.52, 0.52, 0.52)
    self:drawTextCentre(tostring(quantity), px(179), self.quantityY + px(4), 1, 1, 1, 1, UIFont.Small)
end

function NPCFW_CookConfirmUI:close()
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_CookConfirmUI.instance == self then
        NPCFW_CookConfirmUI.instance = nil
    end
end

function NPCFW_CookConfirmUI:new(x, y, width, height, owner, row, maxQuantity)
    local o = ISCollapsableWindow.new(self, x, y, width, height)
    o.owner = owner
    o.row = row
    o.title = getText("IGUI_NPCFW_CookRequestUI_RequestCooking")
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.maxQuantity = math.max(1, math.floor(tonumber(maxQuantity or 1) or 1))
    o.quantity = 1
    return o
end

function NPCFW_CookRequestUI:prerender()
    ISCollapsableWindow.prerender(self)
    self:updateButtons()
    self:drawSidebar()
    self:drawRecipePanel()
    self:drawDetailPanel()
end

function NPCFW_CookRequestUI:close()
    if NPCFW_CookConfirmUI.instance and NPCFW_CookConfirmUI.instance.owner == self then
        NPCFW_CookConfirmUI.instance:close()
    end
    self:setVisible(false)
end

function NPCFW_CookRequestUI:new(x, y, width, height, player, cook)
    local o = ISCollapsableWindow.new(self, x, y, width, height)
    o.player = player
    o.cook = cook
    o.title = getText("IGUI_NPCFW_CookRequestUI_FactionManagementCookRequest")
    o.schemaVersion = UI_SCHEMA_VERSION
    o.resizable = false
    o.minimumWidth = width
    o.minimumHeight = height
    o.filterMode = "ALL"
    return o
end

function NPCFW_OpenCookRequest(player, cook)
    player = player or getSpecificPlayer(0)
    if not player or not cook then return end

    local ui = NPCFW_CookRequestUI.instance
    if ui and ui.schemaVersion ~= UI_SCHEMA_VERSION then
        ui:setVisible(false)
        ui:removeFromUIManager()
        NPCFW_CookRequestUI.instance = nil
        ui = nil
    end

    if not ui then
        local screenW = getCore():getScreenWidth()
        local screenH = getCore():getScreenHeight()
        local width = math.min(px(1080), math.max(px(760), screenW - px(40)))
        local height = math.min(px(680), math.max(px(560), screenH - px(40)))
        width = math.max(width, px(940))
        height = math.max(height, px(580))
        width = math.min(width, screenW - px(20))
        height = math.min(height, screenH - px(20))
        local x = math.floor((screenW - width) / 2)
        local y = math.floor((screenH - height) / 2)
        ui = NPCFW_CookRequestUI:new(x, y, width, height, player, cook)
        ui:initialise()
        ui:addToUIManager()
        NPCFW_CookRequestUI.instance = ui
    end

    ui.player = player
    ui.cook = cook
    ui:refresh()
    ui:setVisible(true)
    ui:bringToTop()
end
