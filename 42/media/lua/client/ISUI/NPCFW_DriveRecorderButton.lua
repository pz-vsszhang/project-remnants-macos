-- Small toggle for vehicle-driving telemetry.

require "ISUI/ISButton"
require "NPCFW_UIScale"

NPCFW_DriveRecorderButton = NPCFW_DriveRecorderButton or {}

NPCFW_DriveRecorderButton.button = nil
NPCFW_DriveRecorderButton.BASE_WIDTH = 54
NPCFW_DriveRecorderButton.BASE_HEIGHT = 24
NPCFW_DriveRecorderButton.BASE_X = 8
NPCFW_DriveRecorderButton.BASE_Y = 122
NPCFW_DriveRecorderButton.WIDTH = NPCFW_DriveRecorderButton.BASE_WIDTH
NPCFW_DriveRecorderButton.HEIGHT = NPCFW_DriveRecorderButton.BASE_HEIGHT
NPCFW_DriveRecorderButton.X = NPCFW_DriveRecorderButton.BASE_X
NPCFW_DriveRecorderButton.Y = NPCFW_DriveRecorderButton.BASE_Y

function NPCFW_DriveRecorderButton.RefreshScale()
    NPCFW_DriveRecorderButton.WIDTH = NPCFW_UIScale.px(NPCFW_DriveRecorderButton.BASE_WIDTH)
    NPCFW_DriveRecorderButton.HEIGHT = NPCFW_UIScale.px(NPCFW_DriveRecorderButton.BASE_HEIGHT)
    NPCFW_DriveRecorderButton.X = NPCFW_UIScale.px(NPCFW_DriveRecorderButton.BASE_X)
    NPCFW_DriveRecorderButton.Y = NPCFW_UIScale.px(NPCFW_DriveRecorderButton.BASE_Y)
end

NPCFW_DriveRecorderButton.RefreshScale()

local function halo(player, text, r, g, b)
    if player and player.setHaloNote then
        player:setHaloNote(text, r or 220, g or 220, b or 220, 300)
    end
end

local function isRecording()
    if not npcfwIsVehicleDriveRecording then return false end
    local ok, value = pcall(function() return npcfwIsVehicleDriveRecording() end)
    return ok and value == true
end

local function getLastPath()
    if not npcfwGetVehicleDriveRecordingPath then return "" end
    local ok, value = pcall(function() return npcfwGetVehicleDriveRecordingPath() end)
    return ok and value or ""
end

local function getLastError()
    if not npcfwGetVehicleDriveRecordingError then return "" end
    local ok, value = pcall(function() return npcfwGetVehicleDriveRecordingError() end)
    return ok and value or ""
end

function NPCFW_DriveRecorderButton.UpdateVisual()
    NPCFW_DriveRecorderButton.RefreshScale()
    local btn = NPCFW_DriveRecorderButton.button
    if not btn then return end

    local ready = NPCFW and NPCFW.ready and npcfwToggleVehicleDriveRecording ~= nil
    btn:setEnable(ready == true)
    btn:setVisible(true)
    btn:setWidth(NPCFW_DriveRecorderButton.WIDTH)
    btn:setHeight(NPCFW_DriveRecorderButton.HEIGHT)
    btn:setX(NPCFW_DriveRecorderButton.X)
    btn:setY(NPCFW_DriveRecorderButton.Y)

    if not ready then
        btn:setTitle(getText("IGUI_NPCFW_DriveRecorderButton_Rec"))
        btn.borderColor = {r=0.35, g=0.35, b=0.35, a=0.85}
        btn.backgroundColor = {r=0.04, g=0.04, b=0.04, a=0.82}
        btn.backgroundColorMouseOver = {r=0.08, g=0.08, b=0.08, a=0.90}
        btn:setTooltip(getText("IGUI_NPCFW_DriveRecorderButton_VehicleDrivingRecorderUnavailable"))
        return
    end

    if isRecording() then
        btn:setTitle(getText("IGUI_NPCFW_DriveRecorderButton_Stop"))
        btn.borderColor = {r=1.0, g=0.25, b=0.20, a=1.0}
        btn.backgroundColor = {r=0.30, g=0.02, b=0.02, a=0.92}
        btn.backgroundColorMouseOver = {r=0.55, g=0.05, b=0.04, a=0.98}
        btn:setTooltip(getText("IGUI_NPCFW_DriveRecorderButton_StopVehicleDrivingRecord"))
    else
        btn:setTitle(getText("IGUI_NPCFW_DriveRecorderButton_Rec"))
        btn.borderColor = {r=0.95, g=0.25, b=0.20, a=1.0}
        btn.backgroundColor = {r=0.10, g=0.08, b=0.08, a=0.88}
        btn.backgroundColorMouseOver = {r=0.28, g=0.10, b=0.10, a=0.95}
        btn:setTooltip(getText("IGUI_NPCFW_DriveRecorderButton_StartVehicleDrivingRecord"))
    end
end

function NPCFW_DriveRecorderButton.OnClick(target, button)
    local player = getSpecificPlayer(0)

    if not NPCFW or not NPCFW.ready or not npcfwToggleVehicleDriveRecording then
        halo(player, getText("IGUI_NPCFW_DriveRecorderButton_ProjectRemnantsNotReady"), 255, 100, 100)
        return
    end

    local wasRecording = isRecording()
    local ok, nowRecording = pcall(function()
        return npcfwToggleVehicleDriveRecording(player)
    end)

    NPCFW_DriveRecorderButton.UpdateVisual()

    if not ok then
        halo(player, getText("IGUI_NPCFW_DriveRecorderButton_DriveRecordingToggleFailed"), 255, 100, 100)
        return
    end

    if nowRecording == true then
        halo(player, getText("IGUI_NPCFW_DriveRecorderButton_DriveRecordingStarted"), 120, 255, 120)
        return
    end

    if wasRecording then
        local path = getLastPath()
        if path and path ~= "" then
            halo(player, getText("IGUI_NPCFW_DriveRecorderButton_DriveRecordingSaved"), 120, 220, 255)
        else
            halo(player, getText("IGUI_NPCFW_DriveRecorderButton_DriveRecordingStopped"), 220, 220, 220)
        end
        return
    end

    local err = getLastError()
    if err and err ~= "" then
        halo(player, err, 255, 120, 100)
    else
        halo(player, getText("IGUI_NPCFW_DriveRecorderButton_DriveRecordingUnavailable"), 255, 120, 100)
    end
end

function NPCFW_DriveRecorderButton.Create()
    if isServer() then return end
    NPCFW_DriveRecorderButton.RefreshScale()

    if NPCFW_DriveRecorderButton.button then
        NPCFW_DriveRecorderButton.button:removeFromUIManager()
        NPCFW_DriveRecorderButton.button = nil
    end

    local btn = ISButton:new(
        NPCFW_DriveRecorderButton.X,
        NPCFW_DriveRecorderButton.Y,
        NPCFW_DriveRecorderButton.WIDTH,
        NPCFW_DriveRecorderButton.HEIGHT,
        getText("IGUI_NPCFW_DriveRecorderButton_Rec"),
        nil,
        NPCFW_DriveRecorderButton.OnClick
    )
    btn:initialise()
    btn:instantiate()
    btn:setTooltip(getText("IGUI_NPCFW_DriveRecorderButton_StartVehicleDrivingRecord"))
    btn:addToUIManager()
    NPCFW_DriveRecorderButton.button = btn
    NPCFW_DriveRecorderButton.UpdateVisual()
end

function NPCFW_DriveRecorderButton.OnGameStart()
    local ticksToWait = 80
    local tickCount = 0

    local function delayedCreate()
        tickCount = tickCount + 1
        if tickCount >= ticksToWait then
            NPCFW_DriveRecorderButton.Create()
            Events.OnTick.Remove(delayedCreate)
        end
    end

    Events.OnTick.Add(delayedCreate)
end

function NPCFW_DriveRecorderButton.OnTick()
    NPCFW_DriveRecorderButton.UpdateVisual()
end

function NPCFW_DriveRecorderButton.OnResolutionChange()
    NPCFW_DriveRecorderButton.UpdateVisual()
end

-- Disabled by default. Vehicle drive recording is now controlled from the
-- Project Remnants debug context menu instead of an always-visible HUD button.
