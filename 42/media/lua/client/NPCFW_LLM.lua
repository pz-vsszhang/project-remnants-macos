require "ISUI/ISToolTip"
require "ISUI/ISCollapsableWindow"
require "ISUI/ISPanel"
require "ISUI/ISScrollingListBox"
require "ISUI/ISTextEntryBox"
require "ISUI/ISButton"
require "NPCFW_Speech"

NPCFW_LLM = NPCFW_LLM or {}
NPCFW_LLMChatUI = ISCollapsableWindow:derive("NPCFW_LLMChatUI")
NPCFW_ChatText = ISPanel:derive("NPCFW_ChatText")
NPCFW_ChatLog = ISScrollingListBox:derive("NPCFW_ChatLog")

local PADDING = 10
local SEND_WIDTH = 84
local VOICE_WIDTH = 132
local ACTION_WIDTH = 84
local LABEL_GAP = 6
local HEADER_MAX_ROWS = 10
local PANEL_WIDTH = 700
local PANEL_HEIGHT = 560
local MIN_WIDTH = 540
local MIN_HEIGHT = 420
local SCROLL_WIDTH = math.max(28, math.ceil(getTextManager():getFontHeight(UIFont.Small) * 1.7))
local TEXT_PADDING = 8
local SPACER_HEIGHT = 8
local MAX_MEMORIES = 3
local STATUS_LINES = 2
local REFRESH_TICKS = 30
local NOTICE_MS = 6000

local COLOR_YOU = { r = 0.62, g = 0.8, b = 1.0, a = 1 }
local COLOR_NPC = { r = 0.62, g = 0.95, b = 0.62, a = 1 }
local COLOR_TEXT = { r = 0.93, g = 0.93, b = 0.93, a = 1 }
local COLOR_NPC_TEXT = { r = 0.94, g = 0.98, b = 0.92, a = 1 }
local COLOR_MUTED = { r = 0.65, g = 0.65, b = 0.65, a = 1 }
local COLOR_ORDER = { r = 0.7, g = 0.85, b = 1.0, a = 1 }
local COLOR_DEBUG_TITLE = { r = 0.95, g = 0.78, b = 0.35, a = 1 }
local COLOR_DEBUG = { r = 0.82, g = 0.82, b = 0.82, a = 1 }

local pending = {}
local lastTexts = {}
local polling = false
local chatPlacement = nil
local showMemories = false

local function enabled()
    local settings = SandboxVars and SandboxVars.ProjectRemnants
    return settings and settings.EnableLLMConversations == true or false
end

local function nameOf(character)
    if not character then return getText("IGUI_NPCFW_Common_Survivor") end
    local ok, name = pcall(function() return character:getUsername() end)
    return ok and name and name ~= "" and name or getText("IGUI_NPCFW_Common_Survivor")
end

local function trim(value)
    local text = tostring(value or "")
    text = text:gsub("^%s+", "")
    text = text:gsub("%s+$", "")
    return text
end

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return 0
end

local function measure(font, text)
    return getTextManager():MeasureStringX(font, text)
end

local function splitLongWord(word, font, maxWidth)
    local parts = {}
    local current = ""
    for index = 1, #word do
        local character = word:sub(index, index)
        if current ~= "" and measure(font, current .. character) > maxWidth then
            parts[#parts + 1] = current
            current = character
        else
            current = current .. character
        end
    end
    if current ~= "" then parts[#parts + 1] = current end
    return parts
end

local function wrapText(text, font, maxWidth)
    text = tostring(text or "")
    if maxWidth < 24 then maxWidth = 24 end
    local lines = {}
    local current = ""
    for word in text:gmatch("%S+") do
        local candidate = current == "" and word or (current .. " " .. word)
        if measure(font, candidate) <= maxWidth then
            current = candidate
        else
            if current ~= "" then
                lines[#lines + 1] = current
                current = ""
            end
            if measure(font, word) <= maxWidth then
                current = word
            else
                local parts = splitLongWord(word, font, maxWidth)
                for index = 1, #parts - 1 do lines[#lines + 1] = parts[index] end
                current = parts[#parts] or ""
            end
        end
    end
    if current ~= "" then lines[#lines + 1] = current end
    if #lines == 0 then lines[1] = "" end
    return lines
end

NPCFW_LLM.wrapText = wrapText

local function showError(player, text, npc)
    text = text and tostring(text) or getText("IGUI_NPCFW_LLM_ConversationUnavailable")
    if player and HaloTextHelper then
        HaloTextHelper.addBadText(player, text)
    elseif player and player.Say then
        player:Say(text)
    end
    local chat = NPCFW_LLMChatUI.instance
    if chat and npc and chat.npc == npc then chat:setNotice(text) end
end

local function requestFor(npc)
    for requestId, request in pairs(pending) do
        if request.npc == npc then return requestId, request end
    end
    return nil, nil
end

local function refreshChat(npc)
    local chat = NPCFW_LLMChatUI.instance
    if chat and chat.npc == npc then chat:refresh() end
end

local function stopPollingIfIdle()
    if not polling then return end
    for _ in pairs(pending) do return end
    Events.OnTick.Remove(NPCFW_LLM.poll)
    polling = false
end

function NPCFW_LLM.poll()
    if not npcfwPollTalk then
        for requestId, request in pairs(pending) do
            showError(request.player, getText("IGUI_NPCFW_LLM_LlmConversationBridgeIsUnavailable"), request.npc)
            pending[requestId] = nil
            refreshChat(request.npc)
        end
        stopPollingIfIdle()
        return
    end

    for requestId, request in pairs(pending) do
        local ok, result = pcall(npcfwPollTalk,
            requestId, request.player, request.npc)
        if not ok or not result then
            showError(request.player, getText("IGUI_NPCFW_LLM_LlmConversationBridgeFailed"), request.npc)
            pending[requestId] = nil
            refreshChat(request.npc)
        elseif result.status ~= "PENDING" then
            if result.status == "ERROR" or result.status == "INTERRUPTED" then
                showError(request.player, result.reason, request.npc)
            end
            pending[requestId] = nil
            refreshChat(request.npc)
        end
    end
    stopPollingIfIdle()
end

local function beginPolling()
    if polling then return end
    Events.OnTick.Add(NPCFW_LLM.poll)
    polling = true
end

function NPCFW_LLM.submit(player, npc, text)
    if not enabled() or not player or not npc then return false end
    if not npcfwStartTalk then
        showError(player, getText("IGUI_NPCFW_LLM_LlmConversationBridgeIsUnavailable"), npc)
        return false
    end
    local ok, result = pcall(npcfwStartTalk, player, npc, text or "")
    if ok and result and result.status == "READY" then
        lastTexts[npc] = tostring(text or "")
        refreshChat(npc)
        return true
    end
    if not ok or not result or result.status ~= "ACCEPTED"
            or not result.requestId or result.requestId == "" then
        showError(player, result and result.reason
            or getText("IGUI_NPCFW_LLM_ConversationCouldNotStart"), npc)
        return false
    end

    local spoken = result.text and tostring(result.text) or tostring(text or "")
    lastTexts[npc] = spoken
    if player.Say then pcall(function() player:Say(spoken) end) end
    pending[result.requestId] = { player = player, npc = npc, text = spoken }
    if HaloTextHelper then
        pcall(function()
            HaloTextHelper.addText(player,
                getText("IGUI_NPCFW_LLM_Thinking", nameOf(npc)))
        end)
    end
    beginPolling()
    refreshChat(npc)
    return true
end

local function setButtonColors(button, r, g, b)
    button.backgroundColor = { r = r, g = g, b = b, a = 1 }
    button.backgroundColorMouseOver = {
        r = math.min(r + 0.15, 1), g = math.min(g + 0.15, 1), b = math.min(b + 0.15, 1), a = 1 }
end

function NPCFW_ChatText:new(x, y, width, height)
    local o = ISPanel.new(self, x, y, width, height)
    o.backgroundColor = { r = 0.08, g = 0.08, b = 0.1, a = 0.85 }
    o.borderColor = { r = 0.4, g = 0.4, b = 0.4, a = 0.9 }
    o.rows = {}
    o.rowsKey = nil
    o.font = UIFont.Small
    o.lineHeight = getTextManager():getFontHeight(UIFont.Small)
    o.maxLines = nil
    return o
end

function NPCFW_ChatText:setParagraphs(paragraphs, maxLines)
    local key = {}
    for _, paragraph in ipairs(paragraphs) do
        key[#key + 1] = tostring(paragraph.text) .. "\1" .. tostring(paragraph.color and paragraph.color.r)
            .. tostring(paragraph.color and paragraph.color.g)
    end
    local signature = table.concat(key, "\2") .. "|" .. tostring(self.width) .. "|" .. tostring(maxLines)
    if signature == self.rowsKey then return #self.rows end
    self.rowsKey = signature
    self.maxLines = maxLines
    local rows = {}
    local usable = self.width - TEXT_PADDING * 2
    for _, paragraph in ipairs(paragraphs) do
        local color = paragraph.color or COLOR_TEXT
        for _, line in ipairs(wrapText(paragraph.text, self.font, usable)) do
            rows[#rows + 1] = { text = line, color = color }
        end
    end
    if maxLines and #rows > maxLines then
        local last = rows[maxLines]
        last.text = last.text .. "..."
        for index = #rows, maxLines + 1, -1 do rows[index] = nil end
    end
    self.rows = rows
    return #rows
end

function NPCFW_ChatText:rowCount()
    return #self.rows
end

function NPCFW_ChatText:contentHeight(vertical)
    return #self.rows * self.lineHeight + (vertical or 0) * 2
end

function NPCFW_ChatText:render()
    local y = self.verticalPadding or 0
    for _, row in ipairs(self.rows) do
        self:drawText(row.text, TEXT_PADDING, y, row.color.r, row.color.g, row.color.b, 1, self.font)
        y = y + self.lineHeight
    end
end

function NPCFW_ChatLog:new(x, y, width, height)
    local o = ISScrollingListBox.new(self, x, y, width, height)
    o.drawBorder = true
    o.backgroundColor = { r = 0, g = 0, b = 0, a = 0.55 }
    o.borderColor = { r = 0.4, g = 0.4, b = 0.4, a = 0.9 }
    o.autoAddJoypadButton = false
    o.stealJoypadFocusFromParent = false
    o:setFont(UIFont.Small, 1)
    o.entries = {}
    o.entriesKey = nil
    o.builtWidth = nil
    return o
end

local function chatScrollBarRender(bar)
    local area = bar.parent:getScrollAreaHeight()
    local total = bar.parent:getScrollHeight()
    if total <= area then bar.barwidth = 0; bar.barheight = 0; return end
    local track = math.max(0, bar.height - 40)
    bar.barx = 3
    bar.barwidth = bar.width - 6
    bar.barheight = math.min(track, math.max(36, math.ceil(track * area / total)))
    bar.bary = 20 + (track - bar.barheight) * bar.pos
    local shade = bar.scrolling and 0.9 or bar:isMouseOver() and 0.7 or 0.5
    bar:drawRect(1, 0, bar.width - 2, bar.height, 0.9, 0.08, 0.08, 0.08)
    bar:drawTextureScaled(bar.uptex, 3, 0, bar.barwidth, 20, 1, 1, 1, 1)
    bar:drawTextureScaled(bar.downtex, 3, bar.height - 20, bar.barwidth, 20, 1, 1, 1, 1)
    bar:drawRect(bar.barx, bar.bary, bar.barwidth, bar.barheight, 1, shade, shade, shade)
    bar:drawRectBorder(bar.barx, bar.bary, bar.barwidth, bar.barheight, 1, 0.8, 0.8, 0.8)
end

local function chatScrollBarDrag(bar, dx, dy)
    if not bar.scrolling then return end
    local travel = bar.height - 40 - (bar.barheight or 36)
    local overflow = bar.parent:getScrollHeight() - bar.parent:getScrollAreaHeight()
    if travel <= 0 or overflow <= 0 then return end
    bar.pos = math.max(0, math.min(1, bar.pos + dy / travel))
    bar.parent.smoothScrollTargetY = nil
    bar.parent.smoothScrollY = nil
    bar.parent:setYScroll(-bar.pos * overflow)
    return true
end

function NPCFW_ChatLog:instantiate()
    ISScrollingListBox.instantiate(self)
    self.vscroll.render = chatScrollBarRender
    self.vscroll.onMouseMove = chatScrollBarDrag
    self.vscroll:setX(self.width - SCROLL_WIDTH)
    self.vscroll:setWidth(SCROLL_WIDTH)
end

function NPCFW_ChatLog:isAtEnd()
    if self.vscroll and self.vscroll.scrolling then return false end
    local overflow = self:getScrollHeight() - self:getScrollAreaHeight()
    return overflow <= 0 or (self.smoothScrollTargetY or self:getYScroll()) <= -overflow + 4
end

function NPCFW_ChatLog:scrollToEnd()
    self.smoothScrollTargetY = nil
    self.smoothScrollY = nil
    self:setYScroll(-math.max(0, self:getScrollHeight() - self:getScrollAreaHeight()))
end

function NPCFW_ChatLog:setEntries(entries, key)
    if key == self.entriesKey and self.builtWidth == self.width then return false end
    self.entries = entries
    self.entriesKey = key
    self:rebuild()
    return true
end

function NPCFW_ChatLog:rebuild(stickOverride)
    local stick = stickOverride
    if stick == nil then stick = self:isAtEnd() end
    local previous = self.smoothScrollTargetY or self:getYScroll()
    self.smoothScrollTargetY = nil
    self.smoothScrollY = nil
    self:clear()
    self:setScrollHeight(0)
    self.builtWidth = self.width
    local usable = self.width - SCROLL_WIDTH - TEXT_PADDING * 2
    local total = 0
    for _, entry in ipairs(self.entries) do
        if entry.spacer then
            local item = self:addItem("", { spacer = true })
            item.height = SPACER_HEIGHT
            total = total + SPACER_HEIGHT
        else
            local labelWidth = 0
            if entry.label and entry.label ~= "" then
                labelWidth = math.min(measure(self.font, entry.label) + LABEL_GAP, math.floor(usable * 0.4))
            end
            local lines = wrapText(entry.text, self.font, usable - labelWidth)
            for index, line in ipairs(lines) do
                local item = self:addItem(line, {
                    label = index == 1 and entry.label or nil,
                    labelColor = entry.labelColor or COLOR_TEXT,
                    labelWidth = labelWidth,
                    textColor = entry.textColor or COLOR_TEXT,
                })
                item.height = self.itemheight
                total = total + self.itemheight
            end
        end
    end
    self:setScrollHeight(total)
    if stick then
        self:scrollToEnd()
    else
        self:setYScroll(previous)
    end
end

function NPCFW_ChatLog:doDrawItem(y, item, alt)
    local height = item.height or self.itemheight
    local data = item.item
    if data and not data.spacer
            and y + self:getYScroll() + height >= 0 and y + self:getYScroll() <= self.height then
        if data.label then
            local c = data.labelColor
            self:drawText(data.label, TEXT_PADDING, y + 1, c.r, c.g, c.b, 1, self.font)
        end
        local c = data.textColor
        self:drawText(item.text, TEXT_PADDING + data.labelWidth, y + 1, c.r, c.g, c.b, 1, self.font)
    end
    return y + height
end

function NPCFW_ChatLog:onMouseWheel(del)
    self.smoothScrollY = self.smoothScrollY or self:getYScroll()
    local limit = math.max(0, self:getScrollHeight() - self:getScrollAreaHeight())
    self.smoothScrollTargetY = math.max(-limit, math.min(0,
        (self.smoothScrollTargetY or self:getYScroll()) - del * self.itemheight * 3))
    return true
end

function NPCFW_ChatLog:prerender()
    if self.vscroll then
        self.vscroll:setX(self.width - SCROLL_WIDTH)
        self.vscroll:setWidth(SCROLL_WIDTH)
        self.vscroll:setHeight(self.height)
    end
    if self.vscroll and self.vscroll.scrolling then
        self.smoothScrollTargetY = nil
        self.smoothScrollY = nil
    end
    ISScrollingListBox.prerender(self)
end

function NPCFW_ChatLog:onMouseDown(x, y)
    return true
end

function NPCFW_ChatLog:onMouseDoubleClick(x, y)
    if self:isMouseOverScrollBar() then
        return self.vscroll:onMouseDoubleClick(x - self.vscroll.x, y + self:getYScroll() - self.vscroll.y)
    end
end

function NPCFW_LLMChatUI:createChildren()
    ISCollapsableWindow.createChildren(self)
    self.lineHeight = getTextManager():getFontHeight(UIFont.Small)
    self.rowHeight = self.lineHeight + 12
    self.statusHeight = math.max(self.rowHeight, self.lineHeight * STATUS_LINES + 4)
    self.voiceWidth = math.max(VOICE_WIDTH, math.max(
        measure(UIFont.Small, getText("IGUI_NPCFW_Chat_VoiceOn")),
        measure(UIFont.Small, getText("IGUI_NPCFW_Chat_VoiceOff"))) + 28)
    self.memoryWidth = measure(UIFont.Small, getText("IGUI_NPCFW_Chat_Memories", 99)) + 28

    self.header = NPCFW_ChatText:new(PADDING, 0, self.width - PADDING * 2, 0)
    self.header:initialise()
    self.header.verticalPadding = 4
    self:addChild(self.header)
    self.header:setVisible(false)

    self.transcript = NPCFW_ChatLog:new(PADDING, 0, self.width - PADDING * 2, 100)
    self.transcript:initialise()
    self:addChild(self.transcript)

    self.entry = ISTextEntryBox:new("", PADDING, 0, 100, self.rowHeight)
    self.entry.font = UIFont.Small
    self.entry:initialise()
    self.entry:instantiate()
    self.entry:setMaxTextLength(300)
    self.entry.onCommandEntered = function(entry)
        if entry.parent and entry.parent.onSend then entry.parent:onSend() end
    end
    self:addChild(self.entry)

    self.voice = ISButton:new(0, 0, self.voiceWidth, self.rowHeight,
        "", self, NPCFW_LLMChatUI.onButton)
    self.voice.internal = "VOICE"
    self.voice:initialise()
    self:addChild(self.voice)

    self.send = ISButton:new(0, 0, SEND_WIDTH, self.rowHeight,
        getText("IGUI_NPCFW_Chat_Send"), self, NPCFW_LLMChatUI.onButton)
    self.send.internal = "SEND"
    self.send:initialise()
    self.send:enableAcceptColor()
    self:addChild(self.send)

    self.status = NPCFW_ChatText:new(PADDING, 0, 100, self.statusHeight)
    self.status:initialise()
    self.status.background = false
    self:addChild(self.status)
    self.statusText = getText("IGUI_NPCFW_Common_Ready")
    self.statusColor = COLOR_MUTED

    self.retry = ISButton:new(0, 0, ACTION_WIDTH, self.rowHeight,
        getText("IGUI_NPCFW_Common_Retry"), self, NPCFW_LLMChatUI.onButton)
    self.retry.internal = "RETRY"
    self.retry:initialise()
    self:addChild(self.retry)
    self.cancel = ISButton:new(0, 0, ACTION_WIDTH, self.rowHeight,
        getText("IGUI_NPCFW_Common_Cancel"), self, NPCFW_LLMChatUI.onButton)
    self.cancel.internal = "CANCEL"
    self.cancel:initialise()
    self:addChild(self.cancel)

    self.memories = ISButton:new(0, 0, self.memoryWidth, self.rowHeight,
        "", self, NPCFW_LLMChatUI.onButton)
    self.memories.internal = "MEMORIES"
    self.memories:initialise()
    self.memories:setTooltip(getText("IGUI_NPCFW_Chat_MemoriesTooltip"))
    self:addChild(self.memories)
    self.memories:setVisible(false)
    self.memoriesShown = false

    self:layout()
    self:refresh()
end

function NPCFW_LLMChatUI:layoutActions()
    local width = self.width
    local innerWidth = width - PADDING * 2
    local bottomPad = math.max(PADDING, self:resizeWidgetHeight())
    local actionsY = self.height - bottomPad - self.statusHeight
    self.cancel:setX(width - PADDING - ACTION_WIDTH)
    self.cancel:setY(actionsY)
    self.retry:setX(width - PADDING - ACTION_WIDTH * 2 - 6)
    self.retry:setY(actionsY)
    local reserved = ACTION_WIDTH * 2 + 6
    local showToggle = self.memories:isVisible()
    if showToggle then
        self.memories:setX(width - PADDING - reserved - 6 - self.memoryWidth)
        self.memories:setY(actionsY)
        reserved = reserved + 6 + self.memoryWidth
    end
    self.status:setX(PADDING - TEXT_PADDING)
    self.status:setY(actionsY)
    self.status:setWidth(innerWidth - reserved - 6 + TEXT_PADDING)
    self.status:setHeight(self.statusHeight)
    self.laidOutToggle = showToggle
end

function NPCFW_LLMChatUI:layout()
    if not self.transcript then return end
    local wasAtEnd = self.transcript:isAtEnd()
    local width = self.width
    local height = self.height
    local innerWidth = width - PADDING * 2
    local top = self:titleBarHeight() + 6
    local bottomPad = math.max(PADDING, self:resizeWidgetHeight())

    local actionsY = height - bottomPad - self.statusHeight
    local inputY = actionsY - 8 - self.rowHeight
    self.entry:setX(PADDING)
    self.entry:setY(inputY)
    self.entry:setWidth(innerWidth - SEND_WIDTH - self.voiceWidth - 12)
    self.voice:setX(PADDING + innerWidth - SEND_WIDTH - self.voiceWidth - 6)
    self.voice:setY(inputY)
    self.send:setX(width - PADDING - SEND_WIDTH)
    self.send:setY(inputY)

    self:layoutActions()

    self.header:setWidth(innerWidth)
    local headerRows = self.header:setParagraphs(self.headerContent or {}, HEADER_MAX_ROWS)
    local headerHeight = headerRows > 0 and self.header:contentHeight(self.header.verticalPadding) or 0
    local transcriptY = top
    if headerHeight > 0 then
        self.header:setX(PADDING)
        self.header:setY(top)
        self.header:setHeight(headerHeight)
        self.header:setVisible(true)
        transcriptY = top + headerHeight + 6
    else
        self.header:setVisible(false)
    end
    self.transcript:setX(PADDING)
    self.transcript:setY(transcriptY)
    self.transcript:setWidth(innerWidth)
    self.transcript:setHeight(math.max(60, inputY - 8 - transcriptY))

    self.laidOutWidth = width
    self.laidOutHeight = height
    self.laidOutHeaderRows = headerRows
    self.statusKey = nil
    self.transcript:rebuild(wasAtEnd)
end

function NPCFW_LLMChatUI:setNotice(text)
    self.notice = text
    self.noticeUntil = nowMs() + NOTICE_MS
end

function NPCFW_LLMChatUI:currentNotice()
    if self.notice and nowMs() < (self.noticeUntil or 0) then return self.notice end
    return nil
end

function NPCFW_LLMChatUI:setTarget(player, npc)
    if self.npc ~= npc then
        NPCFW_Speech.cancel()
        self.notice = nil
        self.lastText = nil
        if self.entry then self.entry:setText("") end
    end
    self.player = player
    self.npc = npc
    self.title = getText("IGUI_NPCFW_LLM_ConversationWith", nameOf(npc))
    self.voiceSignature = nil
    self:refresh()
end

function NPCFW_LLMChatUI:refreshAvailability()
    self.talkOk = false
    if not enabled() then
        self.talkReason = getText("IGUI_NPCFW_LLM_ConversationUnavailable")
        return
    end
    if not npcfwCanTalk then
        self.talkReason = getText("IGUI_NPCFW_LLM_LlmConversationBridgeIsUnavailable")
        return
    end
    local ok, result = pcall(npcfwCanTalk, self.player, self.npc)
    if not ok or not result then
        self.talkReason = getText("IGUI_NPCFW_LLM_LlmConversationBridgeFailed")
    elseif result.status == "OK" then
        self.talkOk = true
        self.talkReason = nil
    else
        self.talkReason = result.reason and result.reason ~= "" and tostring(result.reason)
            or getText("IGUI_NPCFW_LLM_ConversationUnavailable")
    end
end

local function sortedMemories(memories)
    local list = {}
    local index = 1
    while memories and memories[index] do
        list[#list + 1] = memories[index]
        index = index + 1
    end
    table.sort(list, function(a, b)
        return (tonumber(a.importance) or 0) > (tonumber(b.importance) or 0)
    end)
    return list
end

function NPCFW_LLMChatUI:headerParagraphs()
    local paragraphs = {}
    self.memoryCount = 0
    if npcfwGetDirectOrderStatus then
        local ok, order = pcall(npcfwGetDirectOrderStatus, self.player, self.npc)
        if ok and order and order.orderSummary and order.orderSummary ~= "" then
            paragraphs[#paragraphs + 1] = {
                text = getText("IGUI_NPCFW_Chat_OrderStatus",
                    tostring(order.orderStatus or ""), tostring(order.orderSummary)),
                color = COLOR_ORDER }
        end
    end
    if isDebugEnabled and isDebugEnabled() and npcfwGetTalkRelationship then
        local ok, relation = pcall(npcfwGetTalkRelationship, self.player, self.npc)
        if ok and relation and relation.available then
            paragraphs[#paragraphs + 1] = {
                text = getText("IGUI_NPCFW_Chat_Relationship",
                    tostring(relation.trust or 0), tostring(relation.warmth or 0),
                    tostring(relation.respect or 0), tostring(relation.fear or 0)),
                color = COLOR_DEBUG_TITLE }
            local lastEvent = relation.lastEvent
            if lastEvent == nil or lastEvent == "" then lastEvent = getText("IGUI_NPCFW_Common_None") end
            paragraphs[#paragraphs + 1] = {
                text = getText("IGUI_NPCFW_Chat_LastEvent", tostring(lastEvent)),
                color = COLOR_DEBUG }
            local memories = sortedMemories(relation.memories)
            self.memoryCount = #memories
            for index = 1, showMemories and math.min(MAX_MEMORIES, #memories) or 0 do
                local memory = memories[index]
                paragraphs[#paragraphs + 1] = {
                    text = getText("IGUI_NPCFW_Chat_Memory", tostring(memory.event or ""),
                        tostring(memory.importance or 0), tostring(memory.summary or "")),
                    color = COLOR_MUTED }
            end
        end
    end
    return paragraphs
end

function NPCFW_LLMChatUI:transcriptEntries()
    local entries = {}
    local keys = {}
    local npcName = nameOf(self.npc)
    local youLabel = getText("IGUI_NPCFW_Chat_YouLabel")
    local npcLabel = getText("IGUI_NPCFW_Chat_NameLabel", npcName)
    self.lastText = lastTexts[self.npc]
    if npcfwGetTalkHistory then
        local ok, history = pcall(npcfwGetTalkHistory, self.player, self.npc)
        if ok and history then
            local index = 1
            while history[index] do
                local row = history[index]
                self.lastText = tostring(row.playerText or "")
                entries[#entries + 1] = { label = youLabel, labelColor = COLOR_YOU,
                    text = tostring(row.playerText or ""), textColor = COLOR_TEXT }
                entries[#entries + 1] = { label = npcLabel, labelColor = COLOR_NPC,
                    text = tostring(row.npcReply or ""), textColor = COLOR_NPC_TEXT }
                entries[#entries + 1] = { spacer = true }
                keys[#keys + 1] = tostring(row.playerText) .. "\1" .. tostring(row.npcReply)
                index = index + 1
            end
        end
    end
    local requestId, request = requestFor(self.npc)
    if request then
        entries[#entries + 1] = { label = youLabel, labelColor = COLOR_YOU,
            text = tostring(request.text or ""), textColor = COLOR_TEXT }
        entries[#entries + 1] = { text = getText("IGUI_NPCFW_LLM_Thinking", npcName),
            textColor = COLOR_MUTED }
        keys[#keys + 1] = "pending\1" .. tostring(request.text)
    end
    if #entries == 0 then
        entries[1] = { text = getText("IGUI_NPCFW_LLM_NoDeliveredConversationYet"), textColor = COLOR_MUTED }
        keys[1] = "empty"
    end
    return entries, npcName .. "\2" .. table.concat(keys, "\2")
end

function NPCFW_LLMChatUI:refresh()
    if not self.transcript then return end
    local entries, key = self:transcriptEntries()
    self.transcript:setEntries(entries, key)
    self.headerContent = self:headerParagraphs()
    local headerRows = self.header:setParagraphs(self.headerContent, HEADER_MAX_ROWS)
    if headerRows ~= self.laidOutHeaderRows then self:layout() end
    self:refreshAvailability()
    if self.entry then self:updateControls() end
end

function NPCFW_LLMChatUI:updateVoiceButton(voiceState)
    local on = NPCFW_Speech.isEnabled()
    local available, reason = NPCFW_Speech.isAvailable()
    local key = NPCFW_Speech.keyName()
    local signature = table.concat({ tostring(on), tostring(available), voiceState, key }, "|")
    if signature == self.voiceSignature then return end
    self.voiceSignature = signature

    local title, tooltip, placeholder
    if not on then
        title = getText("IGUI_NPCFW_Chat_VoiceOff")
        tooltip = getText("IGUI_NPCFW_Chat_VoiceTooltipOff", key)
        placeholder = available and getText("IGUI_NPCFW_Chat_PlaceholderVoice", key)
            or getText("IGUI_NPCFW_Chat_Placeholder")
        setButtonColors(self.voice, 0.12, 0.12, 0.12)
    elseif not available then
        title = getText("IGUI_NPCFW_Chat_VoiceOn")
        tooltip = getText("IGUI_NPCFW_Chat_VoiceTooltipUnavailable", tostring(reason or ""))
        placeholder = getText("IGUI_NPCFW_Chat_Placeholder")
        setButtonColors(self.voice, 0.5, 0.38, 0.05)
    else
        title = getText("IGUI_NPCFW_Chat_VoiceOn")
        tooltip = getText("IGUI_NPCFW_Chat_VoiceTooltipOn", key)
        placeholder = getText("IGUI_NPCFW_Chat_PlaceholderHandsFree")
        if voiceState == "HEARING" then
            setButtonColors(self.voice, 0.65, 0.1, 0.1)
        elseif voiceState == "TRANSCRIBING" then
            setButtonColors(self.voice, 0.5, 0.38, 0.05)
        else
            setButtonColors(self.voice, 0.1, 0.45, 0.2)
        end
    end
    self.voice:setTitle(title)
    self.voice:setTooltip(tooltip)
    self.entry:setPlaceholderText(placeholder)
end

function NPCFW_LLMChatUI:updateStatus(busy, voiceState)
    local text = nil
    local color = COLOR_MUTED
    local notice = self:currentNotice()
    local voiceNotice = NPCFW_Speech.notice()
    local handsFree = NPCFW_Speech.isHandsFree()
    if voiceState == "LISTENING" and not handsFree then
        text = getText("IGUI_NPCFW_Speech_Listening", NPCFW_Speech.keyName())
        color = { r = 1, g = 0.45, b = 0.45, a = 1 }
    elseif voiceState == "HEARING" then
        text = getText("IGUI_NPCFW_Speech_Hearing")
        color = { r = 1, g = 0.45, b = 0.45, a = 1 }
    elseif voiceState == "TRANSCRIBING" then
        text = getText("IGUI_NPCFW_Speech_Transcribing")
        color = { r = 1, g = 0.8, b = 0.4, a = 1 }
    elseif busy then
        text = getText("IGUI_NPCFW_LLM_ProcessingReply")
    elseif notice then
        text = notice
        color = { r = 1, g = 0.6, b = 0.5, a = 1 }
    elseif voiceNotice then
        text = voiceNotice
        color = { r = 1, g = 0.8, b = 0.4, a = 1 }
    elseif self.talkOk ~= true then
        text = self.talkReason or getText("IGUI_NPCFW_LLM_ConversationUnavailable")
        color = { r = 1, g = 0.6, b = 0.5, a = 1 }
    elseif handsFree and voiceState == "LISTENING" then
        text = getText("IGUI_NPCFW_Speech_ListeningHandsFree")
        color = { r = 0.6, g = 0.9, b = 0.6, a = 1 }
    else
        text = getText("IGUI_NPCFW_Common_Ready")
    end
    self.statusText = text
    self.statusColor = color
    self.status:setParagraphs({ { text = text, color = color } }, STATUS_LINES)
end

function NPCFW_LLMChatUI:updateControls()
    local requestId = requestFor(self.npc)
    local busy = requestId ~= nil
    local voiceState = NPCFW_Speech.state()
    local hasText = trim(self.entry:getText()) ~= ""
    self.send:setEnable(self.talkOk ~= false and not busy and hasText)
    self.cancel:setEnable(busy)
    self.retry:setEnable(self.talkOk ~= false and not busy
        and self.lastText ~= nil and self.lastText ~= "")
    self:updateVoiceButton(voiceState)
    self:updateStatus(busy, voiceState)
    self:updateMemoriesButton()
end

function NPCFW_LLMChatUI:updateMemoriesButton()
    local count = self.memoryCount or 0
    local visible = count > 0
    if visible ~= self.memories:isVisible() then
        self.memories:setVisible(visible)
        self:layoutActions()
    end
    if not visible then return end
    local key = tostring(count) .. "|" .. tostring(showMemories)
    if key == self.memoriesKey then return end
    self.memoriesKey = key
    self.memories:setTitle(getText("IGUI_NPCFW_Chat_Memories", count))
    if showMemories then
        setButtonColors(self.memories, 0.2, 0.32, 0.5)
    else
        setButtonColors(self.memories, 0.12, 0.12, 0.12)
    end
end

function NPCFW_LLMChatUI:sendText(text)
    text = trim(text)
    if text == "" or requestFor(self.npc) then return false end
    local sent = NPCFW_LLM.submit(self.player, self.npc, text)
    if sent then self.lastText = text end
    return sent
end

function NPCFW_LLMChatUI:onSend()
    if self:sendText(self.entry:getText()) then self.entry:setText("") end
    self.entry:focus()
end

function NPCFW_LLMChatUI:onVoiceText(text)
    if NPCFW_Speech.autoSend() and self:sendText(text) then return end
    local typed = trim(self.entry:getText())
    self.entry:setText(typed == "" and text or (typed .. " " .. text))
end

function NPCFW_LLMChatUI:update()
    ISCollapsableWindow.update(self)
    if not self.entry then return end
    local current = getSpecificPlayer and getSpecificPlayer(0) or nil
    if current and current ~= self.player then self.player = current end
    if self.laidOutWidth ~= self.width or self.laidOutHeight ~= self.height then
        self:layout()
    end
    self.refreshTicks = (self.refreshTicks or 0) + 1
    if self.refreshTicks >= REFRESH_TICKS then
        self.refreshTicks = 0
        self:refresh()
    end
    local active = self:isVisible() and not self.isCollapsed
    local heard = NPCFW_Speech.tick(self.player, self.npc, active)
    if heard then self:onVoiceText(heard) end
    self:updateControls()
end

function NPCFW_LLMChatUI:onButton(button)
    if button.internal == "SEND" then
        self:onSend()
        return
    end
    if button.internal == "VOICE" then
        NPCFW_Speech.setEnabled(not NPCFW_Speech.isEnabled())
        NPCFW_Speech.arm()
        self.voiceSignature = nil
        if NPCFW_Speech.isEnabled() then
            local available, reason = NPCFW_Speech.isAvailable()
            if not available then self:setNotice(reason) end
        end
        return
    end
    if button.internal == "MEMORIES" then
        showMemories = not showMemories
        self.memoriesKey = nil
        self:refresh()
        return
    end
    local requestId = requestFor(self.npc)
    if button.internal == "CANCEL" and requestId then
        if npcfwCancelTalk then
            pcall(npcfwCancelTalk, requestId, self.player, self.npc)
        end
        pending[requestId] = nil
        stopPollingIfIdle()
        self:refresh()
    elseif button.internal == "RETRY" and self.lastText then
        NPCFW_LLM.submit(self.player, self.npc, self.lastText)
    end
end

function NPCFW_LLMChatUI:close()
    NPCFW_Speech.cancel()
    if self.entry then pcall(function() self.entry:unfocus() end) end
    chatPlacement = { x = self:getX(), y = self:getY(), width = self.width, height = self.height }
    self:setVisible(false)
    self:removeFromUIManager()
    if NPCFW_LLMChatUI.instance == self then NPCFW_LLMChatUI.instance = nil end
end

function NPCFW_LLMChatUI:new(x, y, width, height, player, npc)
    local o = ISCollapsableWindow.new(self, x, y, width, height)
    o.player = player
    o.npc = npc
    o.title = getText("IGUI_NPCFW_LLM_ConversationWith", nameOf(npc))
    o.resizable = true
    o.minimumWidth = MIN_WIDTH
    o.minimumHeight = MIN_HEIGHT
    return o
end

function NPCFW_LLM.openChat(player, npc)
    if not enabled() or not player or not npc then return end
    local chat = NPCFW_LLMChatUI.instance
    if chat then
        chat:setTarget(player, npc)
        chat:bringToTop()
    else
        local core = getCore()
        local screenWidth = core:getScreenWidth()
        local screenHeight = core:getScreenHeight()
        local width = chatPlacement and chatPlacement.width or PANEL_WIDTH
        local height = chatPlacement and chatPlacement.height or PANEL_HEIGHT
        width = math.max(MIN_WIDTH, math.min(width, screenWidth))
        height = math.max(MIN_HEIGHT, math.min(height, screenHeight))
        local x = chatPlacement and chatPlacement.x or math.floor((screenWidth - width) / 2)
        local y = chatPlacement and chatPlacement.y or math.floor((screenHeight - height) / 2)
        x = math.max(0, math.min(x, screenWidth - width))
        y = math.max(0, math.min(y, screenHeight - height))
        chat = NPCFW_LLMChatUI:new(x, y, width, height, player, npc)
        showMemories = false
        chat:initialise()
        chat:addToUIManager()
        NPCFW_LLMChatUI.instance = chat
        chat:refresh()
    end
    NPCFW_Speech.arm()
    if chat.entry and not NPCFW_Speech.isEnabled() then chat.entry:focus() end
end

function NPCFW_LLM.addOption(context, player, npc, alwaysVisible)
    if not enabled() or not context or not player or not npc then return nil end
    local result = nil
    if npcfwCanTalk then
        local ok, value = pcall(npcfwCanTalk, player, npc)
        if ok then result = value end
    end
    local available = result and result.status == "OK"
    local option = nil
    if available or alwaysVisible then
        option = context:addOption(getText("IGUI_NPCFW_LLM_TalkTo", nameOf(npc)),
            player, NPCFW_LLM.openChat, npc)
        if not available then
            option.notAvailable = true
            local tooltip = ISToolTip:new()
            tooltip:initialise()
            tooltip.description = result and result.reason
                or getText("IGUI_NPCFW_LLM_LlmConversationBridgeIsUnavailable")
            option.toolTip = tooltip
        end
    end
    if not available then
        context:addOption(getText("IGUI_NPCFW_LLM_ConversationLog", nameOf(npc)),
            player, NPCFW_LLM.openChat, npc)
    end
    return option
end

return NPCFW_LLM
