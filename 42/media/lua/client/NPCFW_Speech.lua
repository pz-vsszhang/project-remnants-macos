require "NPCFW_ModOptions"

NPCFW_Speech = NPCFW_Speech or {}

local IDLE = "IDLE"
local LISTENING = "LISTENING"
local HEARING = "HEARING"
local TRANSCRIBING = "TRANSCRIBING"

local MIN_LISTEN_MS = 300
local MAX_LISTEN_MS = 12000
local TRANSCRIBE_TIMEOUT_MS = 30000
local NOTICE_MS = 5000
local AVAILABILITY_MS = 1000
local HANDS_FREE_POLL_MS = 60
local HANDS_FREE_RETRY_MS = 1500
local MAX_TAP_HINTS = 2

local state = IDLE
local requestId = nil
local phaseStartedAt = 0
local keyWasDown = false
local noticeText = nil
local noticeUntil = 0
local availabilityAt = nil
local availabilityOk = false
local availabilityReason = nil
local tapHints = 0
local missingNoticed = false

local handsFreeRunning = false
local handsFreeNpc = nil
local handsFreeState = LISTENING
local handsFreeBlocked = false
local handsFreeNextPoll = 0
local handsFreeNextStart = 0

local function nowMs()
    if getTimestampMs then return getTimestampMs() end
    return 0
end

local function trim(value)
    local text = tostring(value or "")
    text = text:gsub("^%s+", "")
    text = text:gsub("%s+$", "")
    return text
end

local function setNotice(text)
    noticeText = text
    noticeUntil = nowMs() + NOTICE_MS
end

local function failureText(ok, result)
    if ok and result and result.reason and result.reason ~= "" then
        return tostring(result.reason)
    end
    return getText("IGUI_NPCFW_Speech_BridgeFailed")
end

local function bridgeReady()
    return npcfwSpeechStart ~= nil and npcfwSpeechStop ~= nil
        and npcfwSpeechPoll ~= nil and npcfwSpeechCancel ~= nil
end

local function handsFreeBridgeReady()
    return npcfwSpeechListenStart ~= nil and npcfwSpeechListenPoll ~= nil
        and npcfwSpeechListenStop ~= nil
end

local function probeAvailability()
    if not bridgeReady() then
        return false, getText("IGUI_NPCFW_Speech_NotInstalled")
    end
    if not npcfwSpeechStatus then return true, nil end
    local ok, info = pcall(npcfwSpeechStatus)
    if not ok or not info then
        return false, getText("IGUI_NPCFW_Speech_BridgeFailed")
    end
    if info.available == true then return true, nil end
    local reason = info.reason
    if reason == nil or reason == "" then
        reason = getText("IGUI_NPCFW_Speech_NotInstalled")
    end
    return false, tostring(reason)
end

function NPCFW_Speech.isAvailable()
    local now = nowMs()
    if availabilityAt == nil or now < availabilityAt
            or now - availabilityAt >= AVAILABILITY_MS then
        availabilityOk, availabilityReason = probeAvailability()
        availabilityAt = now
    end
    return availabilityOk, availabilityReason
end

function NPCFW_Speech.isEnabled()
    return NPCFW_ModOptions ~= nil and NPCFW_ModOptions.GetSpeechEnabled ~= nil
        and NPCFW_ModOptions.GetSpeechEnabled() == true
end

function NPCFW_Speech.isHandsFree()
    return NPCFW_Speech.isEnabled()
end

function NPCFW_Speech.key()
    if NPCFW_ModOptions and NPCFW_ModOptions.GetSpeechKey then
        return NPCFW_ModOptions.GetSpeechKey()
    end
    return Keyboard.KEY_RCONTROL
end

function NPCFW_Speech.keyName()
    local key = NPCFW_Speech.key()
    local ok, name = pcall(function() return Keyboard.getKeyName(key) end)
    if ok and name and name ~= "" then return tostring(name) end
    return tostring(key)
end

function NPCFW_Speech.autoSend()
    if NPCFW_ModOptions and NPCFW_ModOptions.GetSpeechAutoSend then
        return NPCFW_ModOptions.GetSpeechAutoSend() == true
    end
    return true
end

function NPCFW_Speech.state()
    if NPCFW_Speech.isHandsFree() then
        if handsFreeRunning then return handsFreeState end
        return IDLE
    end
    return state
end

function NPCFW_Speech.notice()
    if noticeText and nowMs() < noticeUntil then return noticeText end
    return nil
end

local function stopHandsFree()
    if handsFreeRunning and npcfwSpeechListenStop then
        pcall(npcfwSpeechListenStop)
    end
    handsFreeRunning = false
    handsFreeNpc = nil
    handsFreeState = LISTENING
    handsFreeNextStart = 0
end

function NPCFW_Speech.cancel()
    if state ~= IDLE and npcfwSpeechCancel then
        pcall(npcfwSpeechCancel, requestId)
    end
    state = IDLE
    requestId = nil
    stopHandsFree()
end

local function keyDown()
    local ok, down = pcall(isKeyDown, NPCFW_Speech.key())
    return ok and down == true
end

function NPCFW_Speech.setEnabled(enabled)
    if NPCFW_ModOptions and NPCFW_ModOptions.SetSpeechEnabled then
        NPCFW_ModOptions.SetSpeechEnabled(enabled == true)
    end
    NPCFW_Speech.cancel()
    handsFreeBlocked = false
    handsFreeNextStart = 0
    keyWasDown = keyDown()
end

function NPCFW_Speech.arm()
    keyWasDown = keyDown()
    handsFreeBlocked = false
    handsFreeNextStart = 0
    tapHints = 0
    missingNoticed = false
    if NPCFW_Speech.isEnabled() and npcfwSpeechWarmup then
        pcall(npcfwSpeechWarmup)
    end
end

local function beginCapture(player, npc, now)
    local available, reason = NPCFW_Speech.isAvailable()
    if not available then
        if not missingNoticed then
            missingNoticed = true
            setNotice(reason)
        end
        return
    end
    local ok, result = pcall(npcfwSpeechStart, player, npc)
    if ok and result and result.status == "LISTENING" then
        state = LISTENING
        phaseStartedAt = now
        noticeText = nil
        return
    end
    setNotice(failureText(ok, result))
end

local function finishCapture(now)
    if now - phaseStartedAt < MIN_LISTEN_MS then
        NPCFW_Speech.cancel()
        if tapHints < MAX_TAP_HINTS then
            tapHints = tapHints + 1
            setNotice(getText("IGUI_NPCFW_Speech_HoldToSpeak", NPCFW_Speech.keyName()))
        end
        return
    end
    local ok, result = pcall(npcfwSpeechStop)
    if ok and result and result.status == "TRANSCRIBING"
            and result.requestId and result.requestId ~= "" then
        state = TRANSCRIBING
        requestId = tostring(result.requestId)
        phaseStartedAt = now
        return
    end
    state = IDLE
    requestId = nil
    if ok and result and result.status == "EMPTY" then
        setNotice(getText("IGUI_NPCFW_Speech_NothingHeard"))
    else
        setNotice(failureText(ok, result))
    end
end

local function pollTranscription(now)
    if now - phaseStartedAt >= TRANSCRIBE_TIMEOUT_MS then
        NPCFW_Speech.cancel()
        setNotice(getText("IGUI_NPCFW_Speech_TimedOut"))
        return nil
    end
    local ok, result = pcall(npcfwSpeechPoll, requestId)
    if not ok or not result then
        NPCFW_Speech.cancel()
        setNotice(getText("IGUI_NPCFW_Speech_BridgeFailed"))
        return nil
    end
    if result.status == "PENDING" then return nil end
    state = IDLE
    requestId = nil
    if result.status == "READY" then
        local text = trim(result.text)
        if text ~= "" then return text end
        setNotice(getText("IGUI_NPCFW_Speech_NothingHeard"))
    elseif result.status == "EMPTY" then
        setNotice(getText("IGUI_NPCFW_Speech_NothingHeard"))
    else
        setNotice(failureText(true, result))
    end
    return nil
end

local function pushToTalkTick(player, npc, active, now)
    local down = active and keyDown()
    if state == LISTENING then
        if not active then
            NPCFW_Speech.cancel()
        elseif not down or now - phaseStartedAt >= MAX_LISTEN_MS then
            finishCapture(now)
        end
    elseif state == IDLE and down and not keyWasDown then
        beginCapture(player, npc, now)
    end
    keyWasDown = down
    if state == TRANSCRIBING then return pollTranscription(now) end
    return nil
end

local function startHandsFree(player, npc, now)
    if now < handsFreeNextStart then return false end
    handsFreeNextStart = now + HANDS_FREE_RETRY_MS
    local available, reason = NPCFW_Speech.isAvailable()
    if not available then
        handsFreeBlocked = true
        setNotice(reason)
        return false
    end
    if not handsFreeBridgeReady() then
        handsFreeBlocked = true
        setNotice(getText("IGUI_NPCFW_Speech_NotInstalled"))
        return false
    end
    local ok, result = pcall(npcfwSpeechListenStart, player, npc)
    if ok and result and result.status == "LISTENING" then
        handsFreeRunning = true
        handsFreeNpc = npc
        handsFreeState = LISTENING
        handsFreeNextPoll = 0
        noticeText = nil
        return true
    end
    handsFreeBlocked = true
    setNotice(failureText(ok, result))
    return false
end

local function pollHandsFree(now)
    if now < handsFreeNextPoll then return nil end
    handsFreeNextPoll = now + HANDS_FREE_POLL_MS
    local ok, result = pcall(npcfwSpeechListenPoll)
    if not ok or not result then
        stopHandsFree()
        handsFreeBlocked = true
        setNotice(getText("IGUI_NPCFW_Speech_BridgeFailed"))
        return nil
    end
    local status = result.status
    if status == "READY" then
        handsFreeState = LISTENING
        local text = trim(result.text)
        if text ~= "" then return text end
    elseif status == LISTENING or status == HEARING or status == TRANSCRIBING then
        handsFreeState = status
    elseif status == "ERROR" then
        setNotice(failureText(true, result))
    elseif status == "STOPPED" then
        handsFreeRunning = false
        handsFreeNpc = nil
        handsFreeBlocked = true
        setNotice(failureText(true, result))
    elseif status == IDLE then
        handsFreeRunning = false
        handsFreeNpc = nil
    end
    return nil
end

local function handsFreeTick(player, npc, active, now)
    if not active then
        if handsFreeRunning then stopHandsFree() end
        return nil
    end
    if handsFreeRunning and handsFreeNpc ~= npc then stopHandsFree() end
    if not handsFreeRunning then
        if handsFreeBlocked or not startHandsFree(player, npc, now) then return nil end
    end
    return pollHandsFree(now)
end

function NPCFW_Speech.tick(player, npc, active)
    local now = nowMs()
    local isActive = active == true
    if NPCFW_Speech.isHandsFree() then
        if state ~= IDLE then
            if npcfwSpeechCancel then pcall(npcfwSpeechCancel, requestId) end
            state = IDLE
            requestId = nil
        end
        keyWasDown = keyDown()
        return handsFreeTick(player, npc, isActive, now)
    end
    if handsFreeRunning then stopHandsFree() end
    return pushToTalkTick(player, npc, isActive, now)
end

return NPCFW_Speech
