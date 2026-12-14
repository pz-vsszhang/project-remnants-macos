NPCFW_UIScale = NPCFW_UIScale or {}

local BASE_W = 1920
local BASE_H = 1080
local MIN_SCALE = 1.0
local MAX_SCALE = 2.2

local cacheW, cacheH, cacheFont, cacheRes = -1, -1, -1, nil

function NPCFW_UIScale.getVanillaFontSize()
    local core = getCore and getCore() or nil
    if not core or not core.getOptionFontSizeReal then return 3 end
    local ok, real = pcall(core.getOptionFontSizeReal, core)
    if not ok or not tonumber(real) then return 3 end
    return math.max(1, math.min(5, math.floor(tonumber(real))))
end

function NPCFW_UIScale.get()
    local core = getCore and getCore() or nil
    if not core then return 1 end

    local w = core:getScreenWidth()
    local h = core:getScreenHeight()
    local font = 0
    if core.getOptionFontSizeReal then
        local ok, real = pcall(core.getOptionFontSizeReal, core)
        if ok and tonumber(real) then font = tonumber(real) end
    end

    if w == cacheW and h == cacheH and font == cacheFont and cacheRes then
        return cacheRes
    end

    local scale = math.min(w / BASE_W, h / BASE_H)
    if scale < MIN_SCALE then scale = MIN_SCALE end
    if scale > MAX_SCALE then scale = MAX_SCALE end

    cacheW, cacheH, cacheFont, cacheRes = w, h, font, scale
    return scale
end

function NPCFW_UIScale.getPartyPortraitScale()
    local requested = 1
    if NPCFW_ModOptions and NPCFW_ModOptions.GetPartyPortraitScaleMultiplier then
        local ok, scale = pcall(NPCFW_ModOptions.GetPartyPortraitScaleMultiplier)
        if ok and tonumber(scale) then
            requested = tonumber(scale)
        end
    end
    local dock = NPCFW_PartyUI and NPCFW_PartyUI.instance
    if dock and dock.slotOrder then
        local rows = math.max(1, math.min(6, #dock.slotOrder))
        local height = 30 + rows * 118 + (rows - 1) * 14
        requested = math.min(requested, (getCore():getScreenHeight() - 24) / (height * NPCFW_UIScale.get()))
    end
    return requested
end

function NPCFW_UIScale.getFactionPanelScale()
    if NPCFW_ModOptions and NPCFW_ModOptions.GetFactionPanelScaleMultiplier then
        local ok, scale = pcall(NPCFW_ModOptions.GetFactionPanelScaleMultiplier)
        if ok and tonumber(scale) then
            return tonumber(scale)
        end
    end
    return 1
end

function NPCFW_UIScale.px(value)
    return math.floor((value * NPCFW_UIScale.get()) + 0.5)
end

function NPCFW_UIScale.partyPx(value)
    return math.floor((value * NPCFW_UIScale.get() * NPCFW_UIScale.getPartyPortraitScale()) + 0.5)
end

function NPCFW_UIScale.factionPx(value)
    return math.floor((value * NPCFW_UIScale.getFactionPanelLayoutScale()) + 0.5)
end

function NPCFW_UIScale.getFactionPanelLayoutScale()
    return NPCFW_UIScale.get() * NPCFW_UIScale.getFactionPanelScale()
end

function NPCFW_UIScale.pick(small, medium, large)
    local scale = NPCFW_UIScale.get()
    if scale >= 1.95 then return large end
    if scale >= 1.45 then return medium end
    return small
end

function NPCFW_UIScale.fontSmall()
    return NPCFW_UIScale.pick(UIFont.Small, UIFont.Medium, UIFont.Large)
end

function NPCFW_UIScale.fontMedium()
    return NPCFW_UIScale.pick(UIFont.Medium, UIFont.Medium, UIFont.Large)
end

function NPCFW_UIScale.fontLarge()
    return UIFont.Large
end

function NPCFW_UIScale.fontHeight(font)
    local ok, height = pcall(function() return getTextManager():getFontHeight(font) end)
    return (ok and tonumber(height)) or 12
end

function NPCFW_UIScale.factionFontSmall()
    local scale = NPCFW_UIScale.getFactionPanelLayoutScale()
    if scale >= 1.95 then return UIFont.Large end
    if scale >= 1.45 then return UIFont.Medium end
    return UIFont.Small
end

function NPCFW_UIScale.factionFontMedium()
    return NPCFW_UIScale.getFactionPanelLayoutScale() >= 1.75
        and UIFont.Large or UIFont.Medium
end
