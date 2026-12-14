require "ISUI/ISPanel"

NPCFW_RangedCrosshairOverlay = ISPanel:derive("NPCFW_RangedCrosshairOverlay")

NPCFW_RangedCrosshairOverlay.textures = NPCFW_RangedCrosshairOverlay.textures or {}
NPCFW_RangedCrosshairOverlay.offsets = NPCFW_RangedCrosshairOverlay.offsets or {}

local function clamp(value, minValue, maxValue)
    value = tonumber(value) or minValue
    return math.max(minValue, math.min(maxValue, value))
end

local function getTextureCached(path)
    local cache = NPCFW_RangedCrosshairOverlay.textures
    if cache[path] == nil then
        local ok, texture = pcall(getTexture, path)
        cache[path] = ok and texture or false
    end
    return cache[path] or nil
end

local function reticlePath(prefix, index)
    return "media/ui/Reticle/" .. prefix .. string.format("%02d", index) .. ".png"
end

local function crosshairPath(index, subIndex)
    return "media/ui/Reticle/crosshair" .. tostring(index) .. tostring(subIndex) .. ".png"
end

local function coreNumber(call, fallback)
    local ok, value = pcall(call)
    if ok and value ~= nil then return tonumber(value) or fallback end
    return fallback
end

local function coreBool(call, fallback)
    local ok, value = pcall(call)
    if ok and value ~= nil then return value == true end
    return fallback
end

local function colorInfo(call, fallback)
    local ok, color = pcall(call)
    if ok and color then
        return {
            r = coreNumber(function() return color:getR() end, fallback.r),
            g = coreNumber(function() return color:getG() end, fallback.g),
            b = coreNumber(function() return color:getB() end, fallback.b),
        }
    end
    return fallback
end

local function textureSize(texture, reticleZoom)
    if not texture then return 16 * reticleZoom, 16 * reticleZoom end
    local width = coreNumber(function() return texture:getWidth() end, 256) / 16 * reticleZoom
    local height = coreNumber(function() return texture:getHeight() end, 256) / 16 * reticleZoom
    return math.max(8, width), math.max(8, height)
end

local function drawAtCenter(ui, texture, x, y, width, height, alpha, r, g, b)
    if not texture then return end
    ui:drawTextureScaled(texture, x - width * 0.5, y - height * 0.5, width, height, alpha, r, g, b)
end

local function aimColorForChance(chance)
    local core = getCore()
    local bad = colorInfo(function() return core:getBadHighlitedColor() end, { r = 1.0, g = 0.1, b = 0.1 })
    local good = colorInfo(function() return core:getGoodHighlitedColor() end, { r = 0.2, g = 1.0, b = 0.2 })
    local delta
    if chance < 70 then
        delta = chance / 140
    else
        delta = ((chance - 70) / 30) * 0.5 + 0.5
    end
    delta = clamp(delta, 0, 1)
    return {
        r = bad.r * (1 - delta) + good.r * delta,
        g = bad.g * (1 - delta) + good.g * delta,
        b = bad.b * (1 - delta) + good.b * delta,
    }
end

local function drawMarker(ui, entry)
    if not entry then return end
    local x = tonumber(entry.x)
    local y = tonumber(entry.y)
    if not x or not y then return end

    local core = getCore()
    local zoom = coreNumber(function() return core:getZoom(0) end, 1.0)
    if zoom <= 0 then zoom = 1.0 end
    local reticleZoom = coreBool(function() return core:getOptionReticleCameraZoom() end, false) and (1.0 / zoom) or 1.0
    local alpha = coreNumber(function() return core:getIsoCursorAlpha() end, 1.0)

    local crosshairIndex = math.floor(clamp(coreNumber(function() return core:getOptionCrosshairTextureIndex() end, 0), 0, 2))
    local aimIndex = math.floor(clamp(coreNumber(function() return core:getOptionAimTextureIndex() end, 0), 0, 17))
    local reticleIndex = math.floor(clamp(coreNumber(function() return core:getOptionReticleTextureIndex() end, 0), 0, 6))
    local validTargetIndex = math.floor(clamp(coreNumber(function() return core:getOptionValidTargetReticleTextureIndex() end, 3), 0, 6))

    local aimTexture = getTextureCached(reticlePath("aimCircle", aimIndex))
    local width, height = textureSize(aimTexture, reticleZoom)
    local screenWidth = coreNumber(function() return core:getScreenWidth() end, 1920)
    local maxOffset = screenWidth * (clamp(coreNumber(function() return core:getOptionMaxCrosshairOffset() end, 50), 0, 100) / 100.0)
    local chance = clamp(entry.chance, 0, 100)
    local aimPenalty = clamp(entry.aimPenalty, 0, 100)
    local reticleMode = coreNumber(function() return core:getOptionReticleMode() end, 0)
    local penaltyDelta = reticleMode == 1 and (aimPenalty / 20.0) or (1.0 - chance / 100.0)
    local targetOffset = 5.0 + (maxOffset - 5.0) * penaltyDelta

    local id = tostring(entry.id or "npc")
    local previous = NPCFW_RangedCrosshairOverlay.offsets[id] or 60.0
    local offset = previous + (targetOffset - previous) * 0.1
    NPCFW_RangedCrosshairOverlay.offsets[id] = offset

    local left = getTextureCached(crosshairPath(crosshairIndex, 0))
    local top = getTextureCached(crosshairPath(crosshairIndex, 1))
    local right = getTextureCached(crosshairPath(crosshairIndex, 2))
    local bottom = getTextureCached(crosshairPath(crosshairIndex, 3))
    drawAtCenter(ui, left, x - offset, y, width, height, alpha, 1, 1, 1)
    drawAtCenter(ui, right, x + offset, y, width, height, alpha, 1, 1, 1)
    drawAtCenter(ui, top, x, y - offset, width, height, alpha, 1, 1, 1)
    drawAtCenter(ui, bottom, x, y + offset, width, height, alpha, 1, 1, 1)

    local hasTarget = entry.hasTarget == true
    local aimColor = hasTarget and aimColorForChance(chance) or { r = 0.5, g = 0.5, b = 0.5 }
    if hasTarget and coreBool(function() return core:getOptionShowAimTexture() end, true) then
        drawAtCenter(ui, aimTexture, x, y, width, height, alpha, aimColor.r, aimColor.g, aimColor.b)
    end

    local reticleColor = hasTarget
        and colorInfo(function() return core:getTargetColor() end, { r = 1.0, g = 1.0, b = 1.0 })
        or colorInfo(function() return core:getNoTargetColor() end, { r = 1.0, g = 1.0, b = 1.0 })
    if hasTarget and coreBool(function() return core:getOptionShowValidTargetReticleTexture() end, true) then
        drawAtCenter(ui, getTextureCached(reticlePath("targetReticle", validTargetIndex)),
            x, y, width, height, alpha, reticleColor.r, reticleColor.g, reticleColor.b)
    end
    if coreBool(function() return core:getOptionShowReticleTexture() end, true) then
        drawAtCenter(ui, getTextureCached(reticlePath("targetReticle", reticleIndex)),
            x, y, width, height, alpha, reticleColor.r, reticleColor.g, reticleColor.b)
    end
end

function NPCFW_RangedCrosshairOverlay:instantiate()
    ISPanel.instantiate(self)
    pcall(function() self.javaObject:setConsumeMouseEvents(false) end)
    pcall(function() self.javaObject:setWantExtraMouseEvents(false) end)
    pcall(function() self.javaObject:setCapture(false) end)
end

function NPCFW_RangedCrosshairOverlay:new()
    local o = ISPanel.new(self, 0, 0, 1, 1)
    o.backgroundColor.a = 0
    o.borderColor.a = 0
    o.moveWithMouse = false
    o.wantMouseEvents = false
    o.wantExtraMouseEvents = false
    return o
end

function NPCFW_RangedCrosshairOverlay:initialise()
    ISPanel.initialise(self)
    pcall(function() self:noBackground() end)
    pcall(function() self:setAlwaysOnTop(true) end)
end

function NPCFW_RangedCrosshairOverlay:prerender()
    self:setX(0)
    self:setY(0)
    self:setWidth(1)
    self:setHeight(1)
end

local function drawFieldOfView(ui)
    if not npcfwGetFieldOfViewDebugData then return end
    local ok, data = pcall(npcfwGetFieldOfViewDebugData)
    if not ok or not data then return end
    for _, entry in ipairs(data) do
        local function point(angle, radius)
            local dx, dy = math.cos(angle) * radius, math.sin(angle) * radius
            return entry.x + dx * entry.xx + dy * entry.yx,
                entry.y + dx * entry.xy + dy * entry.yy
        end
        local function arc(startAngle, sweep, radius, count, r, g, b, edges)
            local x, y = point(startAngle, radius)
            if edges then ui:drawLine(nil, entry.x, entry.y, x, y, 1, 0.65, r, g, b) end
            for i = 1, count do
                local nx, ny = point(startAngle + sweep * i / count, radius)
                ui:drawLine(nil, x, y, nx, ny, 1, 0.65, r, g, b)
                x, y = nx, ny
            end
            if edges then ui:drawLine(nil, entry.x, entry.y, x, y, 1, 0.65, r, g, b) end
        end
        arc(entry.heading - entry.halfAngle, entry.halfAngle * 2, entry.range, 32, 0.2, 0.9, 1, true)
        arc(0, math.pi * 2, entry.closeRange, 16, 1, 0.8, 0.2, false)
        local x, y = point(entry.heading, 3)
        ui:drawLine(nil, entry.x, entry.y, x, y, 2, 0.9, 0.2, 0.9, 1)
    end
end

function NPCFW_RangedCrosshairOverlay:render()
    drawFieldOfView(self)
    local visibleFn = npcfwIsRangedCrosshairVisible or npcfwIsRangedCrosshairDebug
    if visibleFn then
        local okVisible, visible = pcall(visibleFn)
        if not okVisible or not visible then return end
    end

    local dataFn = npcfwGetRangedCrosshairData or npcfwGetRangedCrosshairDebugData
    if not dataFn then return end
    local okData, data = pcall(dataFn)
    if not okData or not data then return end

    local i = 1
    while data[i] do
        drawMarker(self, data[i])
        i = i + 1
    end
end

function NPCFW_RangedCrosshairOverlay:onMouseDown(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onMouseUp(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onMouseDownOutside(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onMouseUpOutside(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onMouseMove(dx, dy) return false end
function NPCFW_RangedCrosshairOverlay:onMouseMoveOutside(dx, dy) return false end
function NPCFW_RangedCrosshairOverlay:onRightMouseDown(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onRightMouseUp(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onRightMouseDownOutside(x, y) return false end
function NPCFW_RangedCrosshairOverlay:onRightMouseUpOutside(x, y) return false end

local function ensureNPCFWRangedCrosshairOverlay()
    if isServer and isServer() then return end
    if NPCFW_RangedCrosshairOverlay.instance then return end
    local ok, ui = pcall(function()
        local panel = NPCFW_RangedCrosshairOverlay:new()
        panel:initialise()
        panel:addToUIManager()
        panel:setVisible(true)
        return panel
    end)
    if ok and ui then
        NPCFW_RangedCrosshairOverlay.instance = ui
    end
end

local function ensureNPCFWRangedCrosshairOverlayOnce()
    ensureNPCFWRangedCrosshairOverlay()
    if NPCFW_RangedCrosshairOverlay.instance and Events.OnTick then
        Events.OnTick.Remove(ensureNPCFWRangedCrosshairOverlayOnce)
    end
end

Events.OnGameStart.Add(ensureNPCFWRangedCrosshairOverlay)
if Events.OnCreatePlayer then Events.OnCreatePlayer.Add(ensureNPCFWRangedCrosshairOverlay) end
if Events.OnTick then Events.OnTick.Add(ensureNPCFWRangedCrosshairOverlayOnce) end
