require "ISUI/ISCollapsableWindow"
require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/ISComboBox"
require "ISUI/ISRichTextPanel"
require "NPCFW_UIScale"

NPCFW_CombatTest = NPCFW_CombatTest or { markers = {} }
local Test = NPCFW_CombatTest
local UI = ISCollapsableWindow:derive("NPCFW_CombatTestUI")
local scenarios = { "DUEL", "RELOAD", "LOST_CONTACT", "FLANK", "TEAM" }
local weapons = { "Base.AssaultRifle", "Base.Pistol", "Base.Shotgun", "HELD" }
local courage = { "BOLD", "BALANCED", "CAUTIOUS" }
local durations, rounds = { 30, 60, 90, 180 }, { 1, 5, 10, 20 }
local function T(key, ...)
    local textKey = "IGUI_NPCFW_CombatTest_" .. key
    return getText(textKey, ...)
end
local function px(n) return NPCFW_UIScale.factionPx(n) end
local function running(s) return s == "COUNTDOWN" or s == "RUNNING" or s == "SAVING" end
local function state()
    if npcfwCombatTestState then
        local ok, result = pcall(npcfwCombatTestState)
        if ok and result then return result end
    end
    return { state = "UNAVAILABLE" }
end

local function rich(parent)
    local panel = ISRichTextPanel:new(0, 0, 100, 20)
    panel:initialise()
    panel.background = false
    panel.autosetheight = true
    panel.marginLeft, panel.marginRight, panel.marginTop, panel.marginBottom = 0, 0, 0, 0
    parent:addChild(panel)
    return panel
end
local function text(panel, value, x, y, width, font)
    panel:setX(x) panel:setY(y) panel:setWidth(width)
    panel.defaultFont = font
    panel.text = value panel:paginate()
    return panel:getHeight()
end
local function combo(parent, values, target)
    local box = ISComboBox:new(0, 0, 100, 25, target, UI.changed)
    box:initialise()
    for _, value in ipairs(values) do box:addOption(tostring(value)) end
    parent:addChild(box)
    return box
end

function UI:createChildren()
    ISCollapsableWindow.createChildren(self)
    self.form = ISPanel:new(0, 0, 100, 100)
    self.form:initialise() self.form:setScrollChildren(true) self.form:addScrollBars()
    self.form.background = false
    self.form.onMouseWheel = function(panel, delta)
        panel:setYScroll(panel:getYScroll() - delta * px(40)) return true
    end
    self.form.prerender = function(panel) panel:setStencilRect(0, 0, panel.width, panel.height) end
    self.form.render = function(panel) panel:clearStencilRect() end
    self:addChild(self.form)
    self.markers = rich(self.form)
    self.scenarioLabel = rich(self.form)
    local names = {} for _, key in ipairs(scenarios) do table.insert(names, T(key)) end
    self.scenario = combo(self.form, names, self)
    self.sides = {}
    for i = 1, 2 do
        local side = { heading = rich(self.form), weaponLabel = rich(self.form), courageLabel = rich(self.form), skillLabel = rich(self.form) }
        side.weapon = combo(self.form, { T("Rifle"), T("Pistol"), T("Shotgun"), T("Held") }, self)
        side.courage = combo(self.form, { getText("IGUI_NPCFW_Combat_BOLD"), getText("IGUI_NPCFW_Combat_BALANCED"), getText("IGUI_NPCFW_Combat_CAUTIOUS") }, self)
        side.courage.selected = i
        side.skill = combo(self.form, { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 }, self)
        side.skill.selected = 6
        side.countLabel = rich(self.form)
        side.count = combo(self.form, { 1, 2, 3, 4 }, self)
        side.count.selected = 2
        self.sides[i] = side
    end
    self.durationLabel, self.roundsLabel = rich(self.form), rich(self.form)
    self.duration = combo(self.form, durations, self) self.duration.selected = 2
    self.rounds = combo(self.form, rounds, self)
    self.status = rich(self)
    self.start = ISButton:new(0, 0, 100, 25, T("Start"), self, UI.startBatch)
    self.stop = ISButton:new(0, 0, 100, 25, T("Stop"), self, UI.stopBatch)
    self.results = ISButton:new(0, 0, 100, 25, T("Results"), self, UI.openResults)
    for _, button in ipairs({ self.start, self.stop, self.results }) do button:initialise() self:addChild(button) end
    self.current = state()
    self:layout()
end

function UI:changed() self.message = nil self:layout() end

function UI:layout()
    if not self.form then return end
    local font = NPCFW_UIScale.fontSmall()
    local line = NPCFW_UIScale.fontHeight(font)
    local pad, gap, row = px(12), px(8), math.max(px(28), line + px(8))
    local sw, sh = getCore():getScreenWidth(), getCore():getScreenHeight()
    self.screenWidth, self.screenHeight = sw, sh
    self:setWidth(math.min(sw - 24, px(680)))
    self:setHeight(math.min(sh - 40, px(700)))
    self:setX(math.max(0, math.min(self:getX(), sw - self.width)))
    self:setY(math.max(0, math.min(self:getY(), sh - self.height)))
    local top, footer = self:titleBarHeight() + gap, row + line * 3 + pad * 3
    self.form:setX(pad) self.form:setY(top)
    self.form:setWidth(self.width - pad * 2) self.form:setHeight(self.height - top - footer)
    local w = self.form.width - px(22)
    local half = (w - gap) / 2
    local function place(box, x, y, width)
        box:setX(x) box:setY(y) box:setWidth(width) box:setHeight(row) box.font = font
    end
    local coords = {}
    for i, key in ipairs({ "blue", "red" }) do
        local m = Test.markers[key]
        coords[i] = T(i == 1 and "Blue" or "Red") .. ": " .. (m and string.format("%.1f, %.1f, %d", m.x, m.y, m.z) or T("Unset"))
    end
    local y = text(self.markers, table.concat(coords, " <LINE> "), 0, 0, w, font) + gap
    y = y + text(self.scenarioLabel, T("Scenario"), 0, y, w, font)
    place(self.scenario, 0, y, w) y = y + row + gap
    local endY = y
    for i, side in ipairs(self.sides) do
        local x, sy = (i - 1) * (half + gap), y
        sy = sy + text(side.heading, T(i == 1 and "Blue" or "Red"), x, sy, half, font) + gap
        for _, field in ipairs({ { "weapon", "Weapon" }, { "courage", "Courage" }, { "skill", "Skill" }, { "count", "Count" } }) do
            sy = sy + text(side[field[1] .. "Label"], T(field[2]), x, sy, half, font)
            place(side[field[1]], x, sy, half) sy = sy + row + gap
        end
        endY = math.max(endY, sy)
    end
    y = endY
    local h1 = text(self.durationLabel, T("Duration"), 0, y, half, font)
    local h2 = text(self.roundsLabel, T("Rounds"), half + gap, y, half, font)
    y = y + math.max(h1, h2)
    place(self.duration, 0, y, half) place(self.rounds, half + gap, y, half) y = y + row + gap
    self.form:setScrollHeight(y)
    self.form:setYScroll(math.max(math.min(0, self.form:getYScroll()), math.min(0, self.form.height - y)))
    local status = self.message or (self.current.state == "COMPLETE" and "" or T(self.current.state or "IDLE"))
    if running(self.current.state) and self.current.round then status = status .. " " .. T("Progress", self.current.round, self.current.rounds, math.floor((self.current.elapsedMs or 0) / 1000)) end
    if self.current.error and self.current.error ~= "" then status = status .. " <LINE> " .. T(self.current.error)
    elseif self.current.state == "STOPPED" or self.current.state == "ERROR" then status = status .. " <LINE> " .. T(self.current.reason or "Cancelled")
    elseif running(self.current.state) and self.current.interference then status = status .. " <LINE> " .. T("Interference") end
    local statusHeight = text(self.status, status, pad, 0, self.width - pad * 2, font)
    footer = math.max(footer, row + statusHeight + pad * 3)
    self.status:setY(self.height - footer + gap)
    self.form:setHeight(self.height - top - footer)
    self.form:setYScroll(math.max(math.min(0, self.form:getYScroll()), math.min(0, self.form.height - y)))
    local bw = (self.width - pad * 2 - gap * 2) / 3
    for i, button in ipairs({ self.start, self.stop, self.results }) do place(button, pad + (i - 1) * (bw + gap), self.height - pad - row, bw) end
    local busy = running(self.current.state)
    self.start:setEnable(not busy and self.current.state ~= "UNAVAILABLE" and Test.markers.blue ~= nil and Test.markers.red ~= nil)
    self.stop:setEnable(busy)
    self.results:setEnable(self.current.directory ~= nil)
    self.scenario:setEnabled(not busy) self.duration:setEnabled(not busy) self.rounds:setEnabled(not busy)
    for _, side in ipairs(self.sides) do
        side.weapon:setEnabled(not busy) side.courage:setEnabled(not busy) side.skill:setEnabled(not busy)
        side.count:setEnabled(not busy and scenarios[self.scenario.selected] == "TEAM")
    end
end

function UI:startBatch()
    if not Test.markers.blue or not Test.markers.red then return end
    local args = { scenario = scenarios[self.scenario.selected], seconds = durations[self.duration.selected], rounds = rounds[self.rounds.selected] }
    for i, key in ipairs({ "blue", "red" }) do
        local m, side = Test.markers[key], self.sides[i]
        args[key .. "X"], args[key .. "Y"], args[key .. "Z"] = m.x, m.y, m.z
        args[key .. "Count"] = scenarios[self.scenario.selected] == "TEAM" and side.count.selected or 1
        local weapon = weapons[side.weapon.selected]
        if weapon == "HELD" then
            local held = self.player:getPrimaryHandItem()
            if not held or not instanceof(held, "HandWeapon") or not held:isRanged() then self.message = T("HeldRequired") self:layout() return end
            weapon = held:getFullType()
        end
        args[key .. "Weapon"], args[key .. "Courage"], args[key .. "Skill"] = weapon, courage[side.courage.selected], side.skill.selected - 1
    end
    local ok, result = pcall(npcfwStartCombatTest, self.player, args)
    self.message = not ok and T("SetupFailed") or result and result.error and result.error ~= "" and T(result.error) or nil
    self.current = state() self:layout()
end
function UI:stopBatch()
    if npcfwStopCombatTest then pcall(npcfwStopCombatTest) end
    self.message = nil self.current = state() self:layout()
end
function UI:openResults()
    local ok, result = pcall(npcfwOpenCombatTestResults)
    if not ok or not result then self.message = T("OpenFailed") self:layout() end
end
function UI:prerender()
    local now = getTimestampMs()
    if now - (self.lastPoll or 0) >= 1000 or self.screenWidth ~= getCore():getScreenWidth() or self.screenHeight ~= getCore():getScreenHeight() then
        self.lastPoll = now self.current = state() self:layout()
    end
    ISCollapsableWindow.prerender(self)
end

function Test.open(player)
    if Test.panel then Test.panel:removeFromUIManager() end
    local panel = UI:new(math.max(0, (getCore():getScreenWidth() - px(680)) / 2), 20, px(680), px(700))
    panel.player, panel.title = player, T("Title")
    panel.resizable = false panel:initialise() panel:addToUIManager()
    Test.panel = panel
end
local function mark(player, key, x, y, z)
    if running(state().state) then return end
    Test.markers[key] = { x = x, y = y, z = z }
    player:setHaloNote(T(key == "blue" and "BlueMarked" or "RedMarked"), 140, 220, 255, 250)
    if Test.panel then Test.panel.message = nil Test.panel:layout() end
end
function NPCFW_AddCombatTestMenu(menu, player, square)
    local option = menu:addOption(T("Title"))
    local sub = ISContextMenu:getNew(menu) menu:addSubMenu(option, sub)
    sub:addOption(T("Open"), player, Test.open)
    if square and not running(state().state) then
        sub:addOption(T("MarkBlue"), player, mark, "blue", square:getX() + 0.5, square:getY() + 0.5, square:getZ())
        sub:addOption(T("MarkRed"), player, mark, "red", square:getX() + 0.5, square:getY() + 0.5, square:getZ())
    end
    if running(state().state) then sub:addOption(T("Stop"), nil, function() if npcfwStopCombatTest then npcfwStopCombatTest() end end) end
end
local function endWorld()
    if npcfwStopCombatTest then pcall(npcfwStopCombatTest) end
    if Test.panel then Test.panel:removeFromUIManager() Test.panel = nil end
    Test.markers = {}
end
if Events.OnMainMenuEnter then
    if Test.endWorld then Events.OnMainMenuEnter.Remove(Test.endWorld) end
    Test.endWorld = endWorld Events.OnMainMenuEnter.Add(endWorld)
end
