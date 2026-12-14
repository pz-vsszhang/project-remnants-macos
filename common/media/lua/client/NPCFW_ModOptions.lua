pcall(require, "PZAPI/ModOptions")

NPCFW_ModOptions = NPCFW_ModOptions or {}

NPCFW_ModOptions.ID = "ProjectRemnantsMacOS"
NPCFW_ModOptions.PORTRAIT_SCALE_OPTION = "partyPortraitScale"
NPCFW_ModOptions.FACTION_PANEL_SCALE_OPTION = "factionPanelScale"
NPCFW_ModOptions.PARTY_BUTTON_SIZE_OPTION = "partyButtonSize"
NPCFW_ModOptions.PARTY_RADIAL_MODE_OPTION = "partyRadialMode"
NPCFW_ModOptions.PARTY_RADIAL_KEY_OPTION = "partyRadialKey"
NPCFW_ModOptions.VEHICLE_OPTIMIZED_DRIVING_OPTION = "vehicleOptimizedDriving"
NPCFW_ModOptions.SHOW_CHARACTER_NAMES_OPTION = "showCharacterNames"
NPCFW_ModOptions.LLM_CONVERSATIONS_OPTION = "llmConversations"
NPCFW_ModOptions.LLM_ACTIONS_OPTION = "llmActions"
NPCFW_ModOptions.LLM_RELATIONSHIPS_OPTION = "llmRelationships"
NPCFW_ModOptions.SPEECH_ENABLED_OPTION = "speechToText"
NPCFW_ModOptions.SPEECH_KEY_OPTION = "speechPushToTalkKey"
NPCFW_ModOptions.SPEECH_AUTO_SEND_OPTION = "speechAutoSend"
NPCFW_ModOptions.PORTRAIT_SCALE_VALUES = {"small", "default", "large"}
NPCFW_ModOptions.FACTION_PANEL_SCALE_VALUES = {"default", "large", "extra_large"}
NPCFW_ModOptions.PARTY_BUTTON_SIZE_VALUES = {"default", "large"}
NPCFW_ModOptions.PARTY_RADIAL_MODE_VALUES = {"hold", "toggle"}
NPCFW_ModOptions.PORTRAIT_SCALE_MULTIPLIERS = {
    small = 0.85,
    default = 1.0,
    large = 1.2
}
NPCFW_ModOptions.FACTION_PANEL_SCALE_MULTIPLIERS = {
    default = 1.0,
    large = 1.2,
    extra_large = 1.35
}
NPCFW_ModOptions.PARTY_BUTTON_SIZE_MULTIPLIERS = {
    default = 1.0,
    large = 1.35
}

local registrationWarningShown = false

local function getModOptionsAPI()
    if PZAPI and PZAPI.ModOptions then return PZAPI.ModOptions end
    pcall(require, "PZAPI/ModOptions")
    return PZAPI and PZAPI.ModOptions or nil
end

local function getRegisteredOptions()
    local api = getModOptionsAPI()
    if not api then return nil end
    if type(api.getOptions) == "function" then
        local ok, options = pcall(function()
            return api:getOptions(NPCFW_ModOptions.ID)
        end)
        if ok and options then return options end
    end
    return type(api.Dict) == "table"
        and api.Dict[NPCFW_ModOptions.ID] or nil
end

local function normalizeIndex(index, values, defaultIndex)
    index = tonumber(index) or defaultIndex or 1
    if index < 1 then return 1 end
    if index > #values then
        return #values
    end
    return math.floor(index)
end

function NPCFW_ModOptions.SetOptionValue(option, value)
    if not option then return end
    if option.setValue and pcall(function() option:setValue(value) end) then return end
    option.value = value
    option.val = value
    option.selected = value
    option.key = value
end

function NPCFW_ModOptions.GetPartyPortraitScaleKey()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.PORTRAIT_SCALE_OPTION) or nil
    local index = option and normalizeIndex(option:getValue(), NPCFW_ModOptions.PORTRAIT_SCALE_VALUES, 2) or 2
    return NPCFW_ModOptions.PORTRAIT_SCALE_VALUES[index] or "default"
end

function NPCFW_ModOptions.GetPartyPortraitScaleMultiplier()
    local key = NPCFW_ModOptions.GetPartyPortraitScaleKey()
    return NPCFW_ModOptions.PORTRAIT_SCALE_MULTIPLIERS[key] or 1.0
end

function NPCFW_ModOptions.GetFactionPanelScaleMultiplier()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.FACTION_PANEL_SCALE_OPTION) or nil
    local index = option and normalizeIndex(
        option:getValue(), NPCFW_ModOptions.FACTION_PANEL_SCALE_VALUES, 1) or 1
    local key = NPCFW_ModOptions.FACTION_PANEL_SCALE_VALUES[index] or "default"
    return NPCFW_ModOptions.FACTION_PANEL_SCALE_MULTIPLIERS[key] or 1.0
end

function NPCFW_ModOptions.GetPartyButtonSizeKey()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.PARTY_BUTTON_SIZE_OPTION) or nil
    local index = option and normalizeIndex(option:getValue(), NPCFW_ModOptions.PARTY_BUTTON_SIZE_VALUES, 1) or 1
    return NPCFW_ModOptions.PARTY_BUTTON_SIZE_VALUES[index] or "default"
end

function NPCFW_ModOptions.GetPartyButtonSizeMultiplier()
    local key = NPCFW_ModOptions.GetPartyButtonSizeKey()
    return NPCFW_ModOptions.PARTY_BUTTON_SIZE_MULTIPLIERS[key] or 1.0
end

function NPCFW_ModOptions.GetPartyRadialModeKey()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.PARTY_RADIAL_MODE_OPTION) or nil
    local index = option and normalizeIndex(option:getValue(), NPCFW_ModOptions.PARTY_RADIAL_MODE_VALUES, 1) or 1
    return NPCFW_ModOptions.PARTY_RADIAL_MODE_VALUES[index] or "hold"
end

function NPCFW_ModOptions.GetPartyRadialKey()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.PARTY_RADIAL_KEY_OPTION) or nil
    return option and tonumber(option:getValue()) or Keyboard.KEY_PERIOD
end

function NPCFW_ModOptions.ApplyPartyPortraitScale()
    if not NPCFW_PartyUI then
        pcall(function() require "ISUI/NPCFW_PartyUI" end)
    end
    if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
        pcall(function() NPCFW_PartyUI.RefreshNow(true) end)
    end
end

function NPCFW_ModOptions.GetShowCharacterNames()
    local options = getRegisteredOptions()
    local option = options and options:getOption(
        NPCFW_ModOptions.SHOW_CHARACTER_NAMES_OPTION) or nil
    return option == nil or option:getValue() ~= false
end

function NPCFW_ModOptions.ApplyShowCharacterNames()
    if not npcfwSetShowCharacterNames then return end
    pcall(npcfwSetShowCharacterNames, NPCFW_ModOptions.GetShowCharacterNames())
end

function NPCFW_ModOptions.GetSpeechEnabled()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.SPEECH_ENABLED_OPTION) or nil
    return option ~= nil and option:getValue() == true
end

function NPCFW_ModOptions.SetSpeechEnabled(enabled)
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.SPEECH_ENABLED_OPTION) or nil
    NPCFW_ModOptions.SetOptionValue(option, enabled == true)
    local api = getModOptionsAPI()
    if option and api then pcall(function() api:save() end) end
end

function NPCFW_ModOptions.GetSpeechKey()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.SPEECH_KEY_OPTION) or nil
    return option and tonumber(option:getValue()) or Keyboard.KEY_RCONTROL
end

function NPCFW_ModOptions.GetSpeechAutoSend()
    local options = getRegisteredOptions()
    local option = options and options:getOption(NPCFW_ModOptions.SPEECH_AUTO_SEND_OPTION) or nil
    return option == nil or option:getValue() ~= false
end

function NPCFW_ModOptions.ApplyLLM()
    local settings = SandboxVars and SandboxVars.ProjectRemnants
    local options = getRegisteredOptions()
    if not settings or not options or not npcfwSetLLMSettings then return end
    local conversations = options:getOption(NPCFW_ModOptions.LLM_CONVERSATIONS_OPTION):getValue() == true
    local actions = options:getOption(NPCFW_ModOptions.LLM_ACTIONS_OPTION):getValue() == true
    local relationships = options:getOption(NPCFW_ModOptions.LLM_RELATIONSHIPS_OPTION):getValue() == true
    local ok, applied = pcall(npcfwSetLLMSettings, conversations, actions, relationships)
    if not ok or not applied then return end
    settings.EnableLLMConversations = conversations
    settings.EnableLLMActions = actions
    settings.EnableLLMRelationships = relationships
end

local function savedLLMOptions()
    local saved = {}
    pcall(function()
        local reader = getFileReader("ModOptions.ini", true)
        if not reader then return end
        while true do
            local line = reader:readLine()
            if not line then break end
            local id = line:match("^tickbox|" .. NPCFW_ModOptions.ID .. "|([^|]+)|")
            if id then saved[id] = true end
        end
        reader:close()
    end)
    return saved
end

local function applyWorldLLMSettings()
    local settings = SandboxVars and SandboxVars.ProjectRemnants
    local options = getRegisteredOptions()
    if not settings or not options then return end
    local saved = savedLLMOptions()
    local flags = {
        [NPCFW_ModOptions.LLM_CONVERSATIONS_OPTION] = "EnableLLMConversations",
        [NPCFW_ModOptions.LLM_ACTIONS_OPTION] = "EnableLLMActions",
        [NPCFW_ModOptions.LLM_RELATIONSHIPS_OPTION] = "EnableLLMRelationships"
    }
    for id, key in pairs(flags) do
        if not saved[id] then
            NPCFW_ModOptions.SetOptionValue(options:getOption(id), settings[key] == true)
        end
    end
    NPCFW_ModOptions.ApplyLLM()
end

function NPCFW_ModOptions.GetVehicleOptimizedDriving()
    local options = getRegisteredOptions()
    local option = options and options:getOption(
        NPCFW_ModOptions.VEHICLE_OPTIMIZED_DRIVING_OPTION) or nil
    return option == nil or option:getValue() ~= false
end

function NPCFW_ModOptions.ApplyVehicleOptimizedDriving()
    if not npcfwSetVehicleOptimizedDriving then return end
    pcall(function()
        npcfwSetVehicleOptimizedDriving(
            NPCFW_ModOptions.GetVehicleOptimizedDriving())
    end)
end

function NPCFW_ModOptions.ApplyFactionPanelScale()
    local guardClaim = NPCFW_GuardClaimUI and NPCFW_GuardClaimUI.instance or nil
    if guardClaim then
        pcall(function() guardClaim:close() end)
    end
    local class = NPCFW_FactionManagementUI
    local panel = class and class.instance or nil
    if panel and panel.farmingClaimCompact ~= true then
        local reopen = panel:isVisible()
        local player = panel.player
        panel:setVisible(false)
        panel:removeFromUIManager()
        class.instance = nil
        if reopen and NPCFW_OpenFactionManagement then
            pcall(NPCFW_OpenFactionManagement, player)
        end
    end
    local cookClass = NPCFW_CookRequestUI
    local cookPanel = cookClass and cookClass.instance or nil
    if cookPanel then
        local cookReopen = cookPanel:isVisible()
        local cookPlayer = cookPanel.player
        local cookNpc = cookPanel.cook
        cookPanel:setVisible(false)
        cookPanel:removeFromUIManager()
        cookClass.instance = nil
        if cookReopen and NPCFW_OpenCookRequest and cookNpc then
            pcall(NPCFW_OpenCookRequest, cookPlayer, cookNpc)
        end
    end
end

function NPCFW_ModOptions.ApplyPartyButtonSize()
    if not NPCFW_PartyUI then
        pcall(function() require "ISUI/NPCFW_PartyUI" end)
    end
    if NPCFW_PartyUI and NPCFW_PartyUI.RefreshNow then
        pcall(function() NPCFW_PartyUI.RefreshNow(true) end)
    end
end

local function registerOptions()
    local api = getModOptionsAPI()
    if not api or type(api.create) ~= "function" then
        if not registrationWarningShown then
            print("[NPCFW] Project Remnants settings unavailable: PZAPI.ModOptions not ready")
            registrationWarningShown = true
        end
        return false
    end
    local options = getRegisteredOptions()
    if options then return true end

    local ok, created = pcall(function()
        return api:create(NPCFW_ModOptions.ID, "Project Remnants MacOS")
    end)
    if not ok or not created then
        print("[NPCFW] Project Remnants settings registration failed: " .. tostring(created))
        return false
    end
    options = created
    options:addTitle("IGUI_NPCFW_ModOptions_PartyFaction")

    options:addTickBox(
        NPCFW_ModOptions.SHOW_CHARACTER_NAMES_OPTION,
        "IGUI_NPCFW_ModOptions_ShowNames",
        true,
        "IGUI_NPCFW_ModOptions_ShowNamesTooltip")

    local scale = options:addComboBox(NPCFW_ModOptions.PORTRAIT_SCALE_OPTION, "IGUI_NPCFW_ModOptions_PortraitScale")
    scale:addItem("IGUI_NPCFW_ModOptions_Small", false)
    scale:addItem("IGUI_NPCFW_ModOptions_Default", true)
    scale:addItem("IGUI_NPCFW_ModOptions_Large", false)
    scale.onChangeApply = function(option, selected)
        NPCFW_ModOptions.SetOptionValue(option, normalizeIndex(selected, NPCFW_ModOptions.PORTRAIT_SCALE_VALUES, 2))
        NPCFW_ModOptions.ApplyPartyPortraitScale()
    end

    local factionScale = options:addComboBox(
        NPCFW_ModOptions.FACTION_PANEL_SCALE_OPTION, "IGUI_NPCFW_ModOptions_FactionScale")
    factionScale:addItem("IGUI_NPCFW_ModOptions_Default", true)
    factionScale:addItem("IGUI_NPCFW_ModOptions_Large", false)
    factionScale:addItem("IGUI_NPCFW_ModOptions_ExtraLarge", false)
    factionScale.onChangeApply = function(option, selected)
        NPCFW_ModOptions.SetOptionValue(option, normalizeIndex(
            selected, NPCFW_ModOptions.FACTION_PANEL_SCALE_VALUES, 1))
        NPCFW_ModOptions.ApplyFactionPanelScale()
    end

    local buttonSize = options:addComboBox(NPCFW_ModOptions.PARTY_BUTTON_SIZE_OPTION, "IGUI_NPCFW_ModOptions_ButtonSize")
    buttonSize:addItem("IGUI_NPCFW_ModOptions_Default", true)
    buttonSize:addItem("IGUI_NPCFW_ModOptions_Large", false)
    buttonSize.onChangeApply = function(option, selected)
        NPCFW_ModOptions.SetOptionValue(option, normalizeIndex(selected, NPCFW_ModOptions.PARTY_BUTTON_SIZE_VALUES, 1))
        NPCFW_ModOptions.ApplyPartyButtonSize()
    end

    local radialMode = options:addComboBox(NPCFW_ModOptions.PARTY_RADIAL_MODE_OPTION, "IGUI_NPCFW_ModOptions_RadialMode")
    radialMode:addItem("IGUI_NPCFW_ModOptions_Hold", true)
    radialMode:addItem("IGUI_NPCFW_ModOptions_Toggle", false)
    radialMode.onChangeApply = function(option, selected)
        NPCFW_ModOptions.SetOptionValue(option, normalizeIndex(selected, NPCFW_ModOptions.PARTY_RADIAL_MODE_VALUES, 1))
    end

    options:addKeyBind(NPCFW_ModOptions.PARTY_RADIAL_KEY_OPTION, "IGUI_NPCFW_ModOptions_RadialKey", Keyboard.KEY_PERIOD)

    options:addTitle("IGUI_NPCFW_ModOptions_VehicleAI")
    options:addTickBox(
        NPCFW_ModOptions.VEHICLE_OPTIMIZED_DRIVING_OPTION,
        "IGUI_NPCFW_ModOptions_OptimizedDriving",
        true,
        "IGUI_NPCFW_ModOptions_OptimizedDrivingTooltip")

    options:addTitle("IGUI_NPCFW_ModOptions_LLM")
    options:addDescription("IGUI_NPCFW_ModOptions_LLMDescription")
    options:addTickBox(
        NPCFW_ModOptions.LLM_CONVERSATIONS_OPTION,
        "IGUI_NPCFW_ModOptions_Conversations",
        false,
        "IGUI_NPCFW_ModOptions_ConversationsTooltip")
    options:addTickBox(
        NPCFW_ModOptions.LLM_ACTIONS_OPTION,
        "IGUI_NPCFW_ModOptions_Actions",
        false,
        "IGUI_NPCFW_ModOptions_ActionsTooltip")
    options:addTickBox(
        NPCFW_ModOptions.LLM_RELATIONSHIPS_OPTION,
        "IGUI_NPCFW_ModOptions_Relationships",
        false,
        "IGUI_NPCFW_ModOptions_RelationshipsTooltip")

    options:addTitle("IGUI_NPCFW_ModOptions_Voice")
    options:addDescription("IGUI_NPCFW_ModOptions_VoiceDescription")
    options:addTickBox(
        NPCFW_ModOptions.SPEECH_ENABLED_OPTION,
        "IGUI_NPCFW_ModOptions_HandsFree",
        false,
        "IGUI_NPCFW_ModOptions_HandsFreeTooltip")
    options:addKeyBind(NPCFW_ModOptions.SPEECH_KEY_OPTION, "IGUI_NPCFW_ModOptions_TalkKey", Keyboard.KEY_RCONTROL)
    options:addTickBox(
        NPCFW_ModOptions.SPEECH_AUTO_SEND_OPTION,
        "IGUI_NPCFW_ModOptions_AutoSend",
        true,
        "IGUI_NPCFW_ModOptions_AutoSendTooltip")

    options.apply = function()
        NPCFW_ModOptions.ApplyShowCharacterNames()
        NPCFW_ModOptions.ApplyPartyPortraitScale()
        NPCFW_ModOptions.ApplyFactionPanelScale()
        NPCFW_ModOptions.ApplyPartyButtonSize()
        NPCFW_ModOptions.ApplyVehicleOptimizedDriving()
        NPCFW_ModOptions.ApplyLLM()
    end

    pcall(function() api:load() end)
    NPCFW_ModOptions.ApplyShowCharacterNames()
    NPCFW_ModOptions.ApplyPartyButtonSize()
    NPCFW_ModOptions.ApplyVehicleOptimizedDriving()
    print("[NPCFW] Project Remnants settings registered")
    return true
end

NPCFW_ModOptions.Register = registerOptions
registerOptions()

if Events and Events.OnGameBoot then
    Events.OnGameBoot.Add(registerOptions)
end

if Events and Events.OnGameStart then
    Events.OnGameStart.Add(function()
        registerOptions()
        applyWorldLLMSettings()
        NPCFW_ModOptions.ApplyShowCharacterNames()
        NPCFW_ModOptions.ApplyVehicleOptimizedDriving()
    end)
end

if Events and Events.OnNPCFWReady then
    Events.OnNPCFWReady.Add(applyWorldLLMSettings)
end
