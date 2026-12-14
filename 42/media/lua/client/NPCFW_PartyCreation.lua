-- Adds a party-size step and spawns extra characters as companions.

require "ISUI/ISPanel"
require "ISUI/ISButton"
require "ISUI/ISLabel"
require "ISUI/ISRichTextPanel"
require "ISUI/ISModalDialog"
require "ISUI/ISTextEntryBox"
require "NPCFW_UIScale"

local KOFI_URL = "https://ko-fi.com/patricius"
local DISCORD_URL = "https://discord.gg/KFqXt4n5VN"
-- Unmodified official brand marks from the Ko-fi creator kit and Discord brand kit.
local KOFI_ICON = getTexture("media/ui/NPCFW_KoFi.png")
local DISCORD_ICON = getTexture("media/ui/NPCFW_Discord.png")

local SUPPORT_TEXT = getText("IGUI_NPCFW_PartyCreation_SupportText")
local CREDITS_TEXT = getText("IGUI_NPCFW_PartyCreation_CreditsText")

local function readModVersion()
    if not npcfwGetModVersion then return nil end
    local ok, version = pcall(npcfwGetModVersion)
    if ok and type(version) == "string" and version:match("%S") then
        return version
    end
end

NPCFW_Party = NPCFW_Party or {}
NPCFW_Party.size = 1
NPCFW_Party.currentIndex = 1
NPCFW_Party.savedDescs = {}
-- SurvivorDesc drops selected traits, so we keep them beside each desc.
NPCFW_Party.savedTraits = {}
NPCFW_Party.savedTraitNames = {}
NPCFW_Party.savedProfiles = {}
NPCFW_Party.playerProfile = nil
NPCFW_Party.firstTraitsForWorld = nil
NPCFW_Party.firstTraitTypesForWorld = nil
NPCFW_Party.inPartyFlow = false
NPCFW_Party.pendingSpawnAttempts = 0

local partySizePanel = nil
local resetPartyCreationState
local showPartySizePanel
local resetCharacterCreationDetails
local resetProfessionBuild
local captureTraitDefinitions
local restoreSelectedTraitDefinitions
local traitDefinitionsToNames
local traitDefinitionsToTypes

local PROFILE_LIMIT = 2000
local PROFILE_PRESET_KEY = "npcfwProfileHex"

local function profilePrefix(value, limit)
    value = tostring(value or "")
    local count = 0
    local last = 0
    for i = 1, #value do
        local byte = string.byte(value, i)
        if byte < 128 or byte >= 192 then
            if count >= limit then return string.sub(value, 1, last), count end
            count = count + 1
        end
        last = i
    end
    return value, count
end

local function profileText(self)
    if not self or not self.profileEntry then return "" end
    return profilePrefix(self.profileEntry:getText(), PROFILE_LIMIT)
end

local function updateProfileCount(self)
    if not self or not self.profileEntry or self.profileUpdating then return end
    local value, count = profileText(self)
    if value ~= self.profileEntry:getText() then
        self.profileUpdating = true
        self.profileEntry:setText(value)
        self.profileUpdating = false
    end
    if self.profileCountLabel then
        self.profileCountLabel:setNameWithoutMoving(tostring(count) .. "/" .. tostring(PROFILE_LIMIT))
        self.profileCountLabel:setX(self.profileEntry:getX() + self.profileEntry:getWidth()
            - self.profileCountLabel:getWidth() - 4)
    end
end

local function setProfileText(self, value)
    if not self or not self.profileEntry then return end
    local clean = profilePrefix(value, PROFILE_LIMIT)
    self.profileEntry:setText(clean)
    updateProfileCount(self)
end

local function arrangeProfile(self)
    if not self or not self.profileEntry or not self.characterPanel then return end
    local panel = self.characterPanel
    local contentBottom = 0
    for _, child in pairs(panel:getChildren()) do
        if child ~= panel.vscroll and child ~= panel.hscroll
                and child ~= self.profileLabel and child ~= self.profileGenerateButton
                and child ~= self.profileEntry and child ~= self.profileCountLabel
                and child:isVisible() then
            contentBottom = math.max(contentBottom, child:getBottom())
        end
    end
    local y = contentBottom + 18
    local width = math.max(180, self.characterPanel:getWidth() - 34)
    self.profileLabel:setY(y)
    local buttonW = self.profileGenerateButton:getWidth()
    local wrapped = self.profileLabel:getWidth() + buttonW + 14 > width
    local buttonY = wrapped and self.profileLabel:getBottom() + 4 or y
    self.profileGenerateButton:setX(4 + width - buttonW)
    self.profileGenerateButton:setY(buttonY)
    self.profileEntry:setY(math.max(self.profileLabel:getBottom(),
        self.profileGenerateButton:getBottom()) + 4)
    self.profileEntry:setX(4)
    self.profileEntry:setWidth(width)
    self.profileCountLabel:setY(self.profileEntry:getBottom() + 4)
    self.profileCountLabel:setX(self.profileEntry:getX() + width
        - self.profileCountLabel:getWidth() - 4)
    self.characterPanel:setScrollHeight(self.profileCountLabel:getBottom() + 16)
    self.characterPanel:positionRelativeToScrollBar()
end

local function profileGenerationInputs(self)
    local desc = MainScreen and MainScreen.instance and MainScreen.instance.desc
    local first = self.forenameEntry and self.forenameEntry:getText() or ""
    local last = self.surnameEntry and self.surnameEntry:getText() or ""
    local name = (first .. " " .. last):gsub("^%s+", ""):gsub("%s+$", "")
    local profession = desc and desc:getCharacterProfession()
    local professionDefinition = profession and CharacterProfessionDefinition
        and CharacterProfessionDefinition.getCharacterProfessionDefinition(profession)
    local job = professionDefinition and professionDefinition:getUIName()
        or profession and profession:getName() or "Unemployed"
    local chosen = MainScreen and MainScreen.instance
        and MainScreen.instance.charCreationProfession
    local traits = {}
    local items = chosen and chosen.listboxTraitSelected
        and chosen.listboxTraitSelected.items or {}
    for _, entry in ipairs(items) do
        if entry and entry.item then
            traits[#traits + 1] = tostring(entry.item:getLabel())
        end
    end
    return name, tostring(job), table.concat(traits, ", "),
        getText("IGUI_NPCFW_PartyCreation_ProfileLanguage")
end

local function showProfileDialog(self, message, confirmation, callback)
    local width = 520
    local height = 140
    local screenW = getCore():getScreenWidth()
    local screenH = getCore():getScreenHeight()
    local modal = ISModalDialog:new((screenW - width) / 2, (screenH - height) / 2,
        width, height, message, confirmation, self, callback)
    modal:initialise()
    modal:setCapture(true)
    modal:addToUIManager()
    modal:setAlwaysOnTop(true)
end

local function setProfileGenerateBusy(self, busy)
    if not self.profileGenerateButton then return end
    self.profileGenerateButton:setEnable(not busy)
    self.profileGenerateButton:setTitle(getText(busy
        and "IGUI_NPCFW_PartyCreation_ProfileGenerating"
        or "IGUI_NPCFW_PartyCreation_ProfileGenerate"))
end

local function cancelProfileGeneration(self)
    if not self.profileRequestId then return end
    if npcfwCancelProfileGeneration then
        pcall(npcfwCancelProfileGeneration, self.profileRequestId)
    end
    self.profileRequestId = nil
    self.profileGenerationInput = nil
    self.profileGenerationText = nil
    setProfileGenerateBusy(self, false)
end

local function startProfileGeneration(self)
    if self.profileRequestId then return end
    if not npcfwStartProfileGeneration then
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileBridgeUnavailable"), false)
        return
    end
    local name, job, traits, language = profileGenerationInputs(self)
    local ok, result = pcall(npcfwStartProfileGeneration, name, job, traits, language)
    if not ok or not result then
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileBridgeUnavailable"), false)
        return
    end
    if result.status ~= "ACCEPTED" or not result.requestId or result.requestId == "" then
        local message = result.status == "NO_PROVIDER"
            and getText("IGUI_NPCFW_PartyCreation_ProfileProviderMissing")
            or result.status == "BUSY"
                and getText("IGUI_NPCFW_PartyCreation_ProfileBusy")
            or getText("IGUI_NPCFW_PartyCreation_ProfileGenerateFailed",
                result.reason ~= "" and result.reason
                    or getText("IGUI_NPCFW_PartyCreation_ProfileUnknownError"))
        showProfileDialog(self, message, false)
        return
    end
    self.profileRequestId = result.requestId
    self.profileGenerationInput = { name, job, traits, language }
    self.profileGenerationText = profileText(self)
    setProfileGenerateBusy(self, true)
end

local function pollProfileGeneration(self)
    if not self.profileRequestId then return end
    if not self:getIsVisible() then
        cancelProfileGeneration(self)
        return
    end
    if not npcfwPollProfileGeneration then
        cancelProfileGeneration(self)
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileBridgeUnavailable"), false)
        return
    end
    local ok, result = pcall(npcfwPollProfileGeneration, self.profileRequestId)
    if not ok or not result then
        cancelProfileGeneration(self)
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileBridgeUnavailable"), false)
        return
    end
    if result.status == "PENDING" then return end
    local original = self.profileGenerationInput
    local originalText = self.profileGenerationText
    self.profileRequestId = nil
    self.profileGenerationInput = nil
    self.profileGenerationText = nil
    setProfileGenerateBusy(self, false)
    if result.status == "READY" and result.text and result.text ~= "" then
        local name, job, traits, language = profileGenerationInputs(self)
        if original and name == original[1] and job == original[2]
                and traits == original[3] and language == original[4]
                and profileText(self) == originalText then
            setProfileText(self, result.text)
        else
            showProfileDialog(self,
                getText("IGUI_NPCFW_PartyCreation_ProfileChanged"), false)
        end
    elseif result.status == "EXPIRED" then
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileExpired"), false)
    else
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileGenerateFailed",
                result.reason and result.reason ~= "" and result.reason
                    or getText("IGUI_NPCFW_PartyCreation_ProfileUnknownError")), false)
    end
end

local function encodeProfile(value)
    local parts = {}
    for i = 1, #value do parts[i] = string.format("%02X", string.byte(value, i)) end
    return table.concat(parts)
end

local function decodeProfile(value)
    if type(value) ~= "string" or #value % 2 ~= 0
            or value:find("[^0-9A-Fa-f]") then return "" end
    local parts = {}
    for i = 1, #value, 2 do
        parts[#parts + 1] = string.char(tonumber(value:sub(i, i + 1), 16))
    end
    return table.concat(parts)
end

NPCFW_PartySizePanel = ISPanel:derive("NPCFW_PartySizePanel")

function NPCFW_PartySizePanel:new(x, y, w, h)
    local o = ISPanel:new(x, y, w, h)
    setmetatable(o, self)
    self.__index = self
    return o
end

function NPCFW_PartySizePanel:initialise()
    ISPanel.initialise(self)
end

function NPCFW_PartySizePanel:createChildren()
    local midX = self.width / 2
    local midY = self.height / 2

    local title = getText("IGUI_NPCFW_PartyCreation_HowManySurvivors")
    local titleFont = NPCFW_UIScale.fontLarge()
    local titleW = getTextManager():MeasureStringX(titleFont, title)
    self.title = ISLabel:new(midX - (titleW / 2), midY - NPCFW_UIScale.px(90), NPCFW_UIScale.px(30), title, 1, 1, 1, 1, titleFont, true)
    self:addChild(self.title)

    self.sizeButtons = {}
    local btnW = NPCFW_UIScale.px(72)
    local btnH = NPCFW_UIScale.px(48)
    local gap = NPCFW_UIScale.px(24)
    local totalW = 4 * btnW + 3 * gap
    local startX = midX - totalW / 2

    for i = 1, 4 do
        local btn = ISButton:new(startX + (i-1) * (btnW + gap), midY - NPCFW_UIScale.px(15), btnW, btnH, tostring(i), self, self.onSizeClick)
        btn.internal = tostring(i)
        btn:initialise()
        btn:instantiate()
        btn:enableAcceptColor()
        self:addChild(btn)
        self.sizeButtons[i] = btn
    end

    if not npcfwIsReady then
        local warningW = math.min(NPCFW_UIScale.px(720), math.floor(self.width * 0.82))
        local warningH = NPCFW_UIScale.px(70)
        self.installWarning = ISRichTextPanel:new(
            midX - warningW / 2,
            math.max(NPCFW_UIScale.px(30), self.title:getY() - warningH - NPCFW_UIScale.px(18)),
            warningW, warningH)
        self.installWarning:initialise()
        self.installWarning.background = false
        self.installWarning.autosetheight = false
        self.installWarning.clip = true
        self.installWarning.defaultFont = NPCFW_UIScale.fontSmall()
        self.installWarning.text = getText("IGUI_NPCFW_PartyCreation_InstallWarning")
        self.installWarning:paginate()
        self:addChild(self.installWarning)
    end

    local margin = NPCFW_UIScale.px(12)
    local BUTTON_HGT = NPCFW_UIScale.px(28)
    local btnWidth = NPCFW_UIScale.px(120)
    self.backButton = ISButton:new(margin, self.height - BUTTON_HGT - margin, btnWidth, BUTTON_HGT, getText("UI_btn_back"), self, self.onBack)
    self.backButton:initialise()
    self.backButton:instantiate()
    self:addChild(self.backButton)

    local cardMargin = NPCFW_UIScale.px(18)
    local cardPad = NPCFW_UIScale.px(14)
    local headerH = NPCFW_UIScale.px(62)
    local footerH = NPCFW_UIScale.px(46)
    self.supportCardW = math.min(NPCFW_UIScale.px(430), math.floor(self.width * 0.42))
    self.supportCardH = math.min(NPCFW_UIScale.px(250), math.floor(self.height * 0.36))
    self.supportCardX = self.width - self.supportCardW - cardMargin
    self.supportCardY = self.height - self.supportCardH - cardMargin
    self.supportCardPad = cardPad
    self.supportHeaderH = headerH
    self.supportFooterH = footerH

    self.versionResolved = npcfwGetModVersion ~= nil
    local version = readModVersion() or "Older version"
    local versionFont = NPCFW_UIScale.fontSmall()
    self.versionLabel = ISLabel:new(
        self.supportCardX - NPCFW_UIScale.px(12),
        self.supportCardY + self.supportCardH - NPCFW_UIScale.px(24),
        NPCFW_UIScale.px(18), version,
        0.72, 0.68, 0.61, 1, versionFont, false)
    self:addChild(self.versionLabel)

    self.supportKicker = ISLabel:new(
        self.supportCardX + cardPad,
        self.supportCardY + cardPad - NPCFW_UIScale.px(2),
        NPCFW_UIScale.px(16), getText("IGUI_NPCFW_PartyCreation_ProjectRemnants"),
        0.72, 0.68, 0.61, 1, NPCFW_UIScale.fontSmall(), true)
    self:addChild(self.supportKicker)

    local headingFont = NPCFW_UIScale.get() >= 1.45 and UIFont.Large or UIFont.Medium
    self.supportTitle = ISLabel:new(
        self.supportCardX + cardPad,
        self.supportCardY + cardPad + NPCFW_UIScale.px(18),
        NPCFW_UIScale.px(24), getText("IGUI_NPCFW_PartyCreation_SupportDevelopment"),
        0.94, 0.93, 0.89, 1, headingFont, true)
    self:addChild(self.supportTitle)

    self.supportText = ISRichTextPanel:new(
        self.supportCardX + cardPad,
        self.supportCardY + headerH,
        self.supportCardW - cardPad * 2,
        self.supportCardH - headerH - footerH - NPCFW_UIScale.px(6))
    self.supportText:initialise()
    self.supportText.background = false
    self.supportText.autosetheight = false
    self.supportText.clip = true
    self.supportText.defaultFont = NPCFW_UIScale.fontSmall()
    self.supportText:setMargins(0, 0, NPCFW_UIScale.px(4), 0)
    self.supportText:addScrollBars()
    self.supportText.text = SUPPORT_TEXT
    self.supportText:paginate()
    self:addChild(self.supportText)

    local buttonH = NPCFW_UIScale.px(32)
    local footerY = self.supportCardY + self.supportCardH
        - footerH + math.floor((footerH - buttonH) / 2)
    local kofiW = NPCFW_UIScale.px(82)
    self.kofiButton = ISButton:new(self.supportCardX + cardPad, footerY,
        kofiW, buttonH, getText("IGUI_NPCFW_PartyCreation_KoFi"), self, self.onSocialClick)
    self.kofiButton.internal = KOFI_URL
    self.kofiButton.iconTexture = KOFI_ICON
    self.kofiButton.joypadTextureWH = NPCFW_UIScale.px(18)
    self.kofiButton.font = NPCFW_UIScale.fontSmall()
    self.kofiButton.tooltip = getText("IGUI_NPCFW_PartyCreation_SupportProjectRemnantsOnKoFi")
    self.kofiButton.backgroundColor = { r = 0.10, g = 0.10, b = 0.10, a = 0.92 }
    self.kofiButton.backgroundColorMouseOver = { r = 0.20, g = 0.16, b = 0.14, a = 1 }
    self.kofiButton.borderColor = { r = 0.48, g = 0.43, b = 0.38, a = 0.9 }
    self.kofiButton:initialise()
    self.kofiButton:instantiate()
    self:addChild(self.kofiButton)

    self.discordButton = ISButton:new(self.kofiButton:getRight() + NPCFW_UIScale.px(8),
        footerY, NPCFW_UIScale.px(100), buttonH, getText("IGUI_NPCFW_PartyCreation_Discord"), self, self.onSocialClick)
    self.discordButton.internal = DISCORD_URL
    self.discordButton.iconTexture = DISCORD_ICON
    self.discordButton.joypadTextureWH = NPCFW_UIScale.px(18)
    self.discordButton.font = NPCFW_UIScale.fontSmall()
    self.discordButton.tooltip = getText("IGUI_NPCFW_PartyCreation_JoinTheProjectRemnantsDiscord")
    self.discordButton.backgroundColor = { r = 0.345, g = 0.396, b = 0.949, a = 0.82 }
    self.discordButton.backgroundColorMouseOver = { r = 0.45, g = 0.50, b = 1, a = 1 }
    self.discordButton.borderColor = { r = 0.56, g = 0.60, b = 1, a = 0.9 }
    self.discordButton:initialise()
    self.discordButton:instantiate()
    self:addChild(self.discordButton)

    local creditsW = NPCFW_UIScale.px(90)
    self.creditsButton = ISButton:new(
        self.supportCardX + self.supportCardW - cardPad - creditsW,
        footerY, creditsW, buttonH, getText("IGUI_NPCFW_PartyCreation_Credits"), self, self.onCreditsClick)
    self.creditsButton.font = NPCFW_UIScale.fontSmall()
    self.creditsButton.backgroundColor = { r = 0.10, g = 0.095, b = 0.085, a = 0.92 }
    self.creditsButton.backgroundColorMouseOver = { r = 0.20, g = 0.18, b = 0.15, a = 1 }
    self.creditsButton.borderColor = { r = 0.48, g = 0.43, b = 0.38, a = 0.9 }
    self.creditsButton:initialise()
    self.creditsButton:instantiate()
    self:addChild(self.creditsButton)
    self.showingCredits = false
end

function NPCFW_PartySizePanel:onSocialClick(button)
    local url = button and button.internal
    if not url then return end
    npcfwOpenExternalUrl(url)
end

function NPCFW_PartySizePanel:onCreditsClick()
    self.showingCredits = not self.showingCredits
    self.supportText:setYScroll(0)
    self.supportText.text = self.showingCredits and CREDITS_TEXT or SUPPORT_TEXT
    self.supportText:paginate()
    self.supportTitle:setName(self.showingCredits
        and getText("IGUI_NPCFW_PartyCreation_Credits")
        or getText("IGUI_NPCFW_PartyCreation_SupportDevelopment"))
    self.creditsButton:setTitle(self.showingCredits
        and getText("IGUI_NPCFW_PartyCreation_Support")
        or getText("IGUI_NPCFW_PartyCreation_Credits"))
end

function NPCFW_PartySizePanel:onSizeClick(button)
    local size = tonumber(button.internal)
    resetPartyCreationState()
    NPCFW_Party.size = size
    NPCFW_Party.currentIndex = 1
    NPCFW_Party.inPartyFlow = true
    resetCharacterCreationDetails()

    self:setVisible(false)

    MainScreen.instance.charCreationProfession.previousScreen = "NPCFW_PartySize"
    MainScreen.instance.charCreationProfession:setVisible(true, self.joyfocus)
    resetProfessionBuild(MainScreen.instance.charCreationProfession)
end

function NPCFW_PartySizePanel:onBack()
    resetPartyCreationState()

    self:setVisible(false)
    pcall(function() self:removeFromUIManager() end)
    if partySizePanel == self then partySizePanel = nil end

    if MapSpawnSelect and MapSpawnSelect.instance then
        MapSpawnSelect.instance:setVisible(true, self.joyfocus)
    end
end

function NPCFW_PartySizePanel:prerender()
    ISPanel.prerender(self)
    self:drawRect(0, 0, self.width, self.height, 0.9, 0, 0, 0)
    self:drawRectBorder(0, 0, self.width, self.height, 1, 0.3, 0.3, 0.3)
    if self.installWarning then
        self:drawRect(self.installWarning.x - NPCFW_UIScale.px(8),
            self.installWarning.y - NPCFW_UIScale.px(6),
            self.installWarning.width + NPCFW_UIScale.px(16),
            self.installWarning.height + NPCFW_UIScale.px(12),
            0.88, 0.18, 0.035, 0.025)
        self:drawRectBorder(self.installWarning.x - NPCFW_UIScale.px(8),
            self.installWarning.y - NPCFW_UIScale.px(6),
            self.installWarning.width + NPCFW_UIScale.px(16),
            self.installWarning.height + NPCFW_UIScale.px(12),
            1, 0.85, 0.18, 0.12)
    end
    self:drawRect(self.supportCardX, self.supportCardY,
        self.supportCardW, self.supportCardH, 0.94, 0.045, 0.042, 0.036)
    self:drawRect(self.supportCardX, self.supportCardY,
        NPCFW_UIScale.px(3), self.supportCardH, 1, 0.67, 0.24, 0.10)
    self:drawRect(self.supportCardX + NPCFW_UIScale.px(3),
        self.supportCardY + self.supportHeaderH - 1,
        self.supportCardW - NPCFW_UIScale.px(3), 1, 0.72, 0.32, 0.29, 0.24)
    self:drawRect(self.supportCardX + NPCFW_UIScale.px(3),
        self.supportCardY + self.supportCardH - self.supportFooterH,
        self.supportCardW - NPCFW_UIScale.px(3), 1, 0.72, 0.32, 0.29, 0.24)
    self:drawRectBorder(self.supportCardX, self.supportCardY,
        self.supportCardW, self.supportCardH, 0.92, 0.34, 0.31, 0.27)
end

-- Keep this panel above vanilla screens so it keeps input focus.
function NPCFW_PartySizePanel:update()
    ISPanel.update(self)
    if not self.versionResolved and npcfwGetModVersion then
        self.versionResolved = true
        local version = readModVersion()
        if version then self.versionLabel:setName(version) end
    end
    if self:getIsVisible() then
        pcall(function() self:bringToTop() end)
    end
end

-- Vanilla keeps old appearance indices between characters; clamp before reads.
local origCharMainCreate = CharacterCreationMain.create

function CharacterCreationMain:onGenerateProfile()
    if self.profileRequestId then return end
    if profileText(self):match("%S") then
        showProfileDialog(self,
            getText("IGUI_NPCFW_PartyCreation_ProfileReplacePrompt"), true,
            self.onConfirmGenerateProfile)
    else
        startProfileGeneration(self)
    end
end

function CharacterCreationMain:onConfirmGenerateProfile(button)
    if button.internal == "YES" then startProfileGeneration(self) end
end

CharacterCreationMain.create = function(self, ...)
    origCharMainCreate(self, ...)
    self.profileLabel = ISLabel:new(4, 0, 22,
        getText("IGUI_NPCFW_PartyCreation_CharacterProfile"),
        1, 1, 1, 1, UIFont.Medium, true)
    self.profileLabel:initialise()
    self.profileLabel:instantiate()
    self.characterPanel:addChild(self.profileLabel)

    local generateTitle = getText("IGUI_NPCFW_PartyCreation_ProfileGenerate")
    local generatingTitle = getText("IGUI_NPCFW_PartyCreation_ProfileGenerating")
    local buttonW = math.max(90,
        getTextManager():MeasureStringX(UIFont.Small, generateTitle) + 20,
        getTextManager():MeasureStringX(UIFont.Small, generatingTitle) + 20)
    self.profileGenerateButton = ISButton:new(4, 0, buttonW, 24,
        generateTitle, self, self.onGenerateProfile)
    self.profileGenerateButton:initialise()
    self.profileGenerateButton:instantiate()
    self.characterPanel:addChild(self.profileGenerateButton)

    self.profileEntry = ISTextEntryBox:new("", 4, 0, 300, 174)
    self.profileEntry:initialise()
    self.profileEntry:instantiate()
    self.profileEntry:setMultipleLine(true)
    self.profileEntry:setMaxTextLength(PROFILE_LIMIT * 4)
    self.profileEntry:setPlaceholderText(getText("IGUI_NPCFW_PartyCreation_ProfileHint"))
    self.profileEntry.target = self
    self.profileEntry.onTextChangeFunction = updateProfileCount
    self.characterPanel:addChild(self.profileEntry)

    self.profileCountLabel = ISLabel:new(4, 0, 20, "0/2000",
        0.75, 0.75, 0.75, 1, UIFont.Small, false)
    self.profileCountLabel:initialise()
    self.profileCountLabel:instantiate()
    self.characterPanel:addChild(self.profileCountLabel)
    arrangeProfile(self)
end

local origProfileUpdate = CharacterCreationMain.update

CharacterCreationMain.update = function(self, ...)
    local result = origProfileUpdate(self, ...)
    pollProfileGeneration(self)
    return result
end

local origProfileSetVisible = CharacterCreationMain.setVisible

CharacterCreationMain.setVisible = function(self, visible, ...)
    if not visible then cancelProfileGeneration(self) end
    return origProfileSetVisible(self, visible, ...)
end

local origProfileResolutionChange = CharacterCreationMain.onResolutionChange

CharacterCreationMain.onResolutionChange = function(self, ...)
    local result = origProfileResolutionChange(self, ...)
    arrangeProfile(self)
    return result
end

local origProfilePanelPrerender = CharacterCreationMainCharacterPanel.prerender

CharacterCreationMainCharacterPanel.prerender = function(self, ...)
    local result = origProfilePanelPrerender(self, ...)
    arrangeProfile(self.parent)
    return result
end

local origProfileJoypadButtons = CharacterCreationMainCharacterPanel.loadJoypadButtons

CharacterCreationMainCharacterPanel.loadJoypadButtons = function(self, joypadData)
    origProfileJoypadButtons(self, joypadData)
    if self.parent and self.parent.profileEntry and self.parent.profileGenerateButton then
        self:insertNewLineOfButtons(self.parent.profileGenerateButton)
        self:insertNewLineOfButtons(self.parent.profileEntry)
    end
end

local origDisableBtn = CharacterCreationMain.disableBtn
local function ensureColorTable(value, fallback)
    fallback = fallback or { r = 1, g = 1, b = 1, a = 1 }
    if type(value) ~= "table" then
        return { r = fallback.r or 1, g = fallback.g or 1, b = fallback.b or 1, a = fallback.a or 1 }
    end
    if value.r == nil then value.r = fallback.r or 1 end
    if value.g == nil then value.g = fallback.g or 1 end
    if value.b == nil then value.b = fallback.b or 1 end
    if value.a == nil then value.a = fallback.a or 1 end
    return value
end

local function firstValidSkinColorIndex(colors)
    if type(colors) ~= "table" then return nil end
    local count = #colors
    for i = 1, count do
        if type(colors[i]) == "table" then
            return i
        end
    end
    return nil
end

local function sanitizeCreationColors(self)
    if not self then return end

    if type(self.skinColors) ~= "table" or not firstValidSkinColorIndex(self.skinColors) then
        self.skinColors = {
            { r = 1, g = 0.91, b = 0.72 },
            { r = 0.85, g = 0.60, b = 0.45 },
            { r = 0.55, g = 0.38, b = 0.25 },
            { r = 0.30, g = 0.20, b = 0.12 },
        }
    end

    local validSkinIndex = firstValidSkinColorIndex(self.skinColors) or 1
    if type(self.skinColor) ~= "number"
            or self.skinColor < 1
            or self.skinColor > #self.skinColors
            or type(self.skinColors[self.skinColor]) ~= "table" then
        self.skinColor = validSkinIndex
    end

    local skinColor = ensureColorTable(self.skinColors[self.skinColor], self.skinColors[validSkinIndex])
    self.skinColors[self.skinColor] = skinColor
    if self.skinColorButton then
        self.skinColorButton.backgroundColor = ensureColorTable(self.skinColorButton.backgroundColor, skinColor)
    end
    if self.hairColorButton then
        self.hairColorButton.backgroundColor = ensureColorTable(self.hairColorButton.backgroundColor, { r = 0.15, g = 0.09, b = 0.04, a = 1 })
    end
end

local function syncCreationGender(self, forceFromCombo)
    if not MainScreen or not MainScreen.instance or not MainScreen.instance.desc then return end

    local desc = MainScreen.instance.desc
    local desiredFemale = desc:isFemale()

    if forceFromCombo and self and self.genderCombo and (self.genderCombo.selected == 1 or self.genderCombo.selected == 2) then
        desiredFemale = self.genderCombo.selected == 1
        if desc:isFemale() ~= desiredFemale then
            desc:setFemale(desiredFemale)
            CharacterCreationMain.forceUpdateCombo = true
        end
    end

    if MainScreen.instance.avatar then
        pcall(function() MainScreen.instance.avatar:setFemale(desiredFemale) end)
    end

    if self and self.genderCombo then
        self.genderCombo.selected = desiredFemale and 1 or 2
    end

    local visual = desc:getHumanVisual()
    if visual then
        if desiredFemale then
            pcall(function() visual:removeBodyVisualFromItemType("Base.M_Hair_Stubble") end)
            pcall(function() visual:removeBodyVisualFromItemType("Base.M_Beard_Stubble") end)
            pcall(function() visual:setBodyHairIndex(-1) end)
            pcall(function() visual:setBeardModel(nil) end)
        else
            pcall(function() visual:removeBodyVisualFromItemType("Base.F_Hair_Stubble") end)
        end
    end

    if self and self.avatarPanel then
        pcall(function() self:setAvatarFromUI() end)
    end
end

local function expectedVoicePrefix(desc)
    if desc and desc:isFemale() then
        return "VoiceFemale"
    end
    return "VoiceMale"
end

local function voiceStyleMatchesSex(desc, voiceStyle)
    if not desc or not voiceStyle then return false end
    local ok, bodyType = pcall(function() return voiceStyle:getBodyTypeDefault() end)
    local wantedBodyType = desc:isFemale() and 1 or 2
    return ok and bodyType == wantedBodyType
end

local function selectedVoiceStyle(self, desc)
    if not self or not self.voiceTypeCombo then return nil end
    local voiceStyle = self.voiceTypeCombo:getOptionData(self.voiceTypeCombo.selected)
    if voiceStyleMatchesSex(desc, voiceStyle) then
        return voiceStyle
    end
    return nil
end

-- vanilla falls back to VoiceFemale when a reused combo has no valid option.
CharacterCreationMain.getVoicePrefix = function(self)
    local desc = MainScreen and MainScreen.instance and MainScreen.instance.desc
    local voiceStyle = selectedVoiceStyle(self, desc)
    if voiceStyle then
        local ok, prefix = pcall(function() return voiceStyle:getPrefix() end)
        if ok and type(prefix) == "string" and prefix ~= "" then
            return prefix
        end
    end
    return expectedVoicePrefix(desc)
end

local origGetVoiceType = CharacterCreationMain.getVoiceType
CharacterCreationMain.getVoiceType = function(self)
    local desc = MainScreen and MainScreen.instance and MainScreen.instance.desc
    if selectedVoiceStyle(self, desc) then
        return origGetVoiceType(self)
    end
    return "0"
end

local function syncCreationVoice(self, reroll)
    if not MainScreen or not MainScreen.instance or not MainScreen.instance.desc then return end

    local desc = MainScreen.instance.desc
    local combo = self and self.voiceTypeCombo
    if combo then
        local choices = {}
        for i in ipairs(combo.options or {}) do
            if voiceStyleMatchesSex(desc, combo:getOptionData(i)) then
                table.insert(choices, i)
            end
        end

        if #choices > 0 and (reroll or not selectedVoiceStyle(self, desc)) then
            combo.selected = choices[ZombRand(#choices) + 1]
        end
    end

    desc:setVoicePrefix(self and self:getVoicePrefix() or expectedVoicePrefix(desc))
    if self then
        desc:setVoiceType(self:getVoiceType())
        if self.voicePitchSlider then
            desc:setVoicePitch(self:getVoicePitch())
        end
    end
end

CharacterCreationMain.disableBtn = function(self)
    -- The same CharacterCreationMain instance is reused for every party member.
    -- Keep vanilla's cached indices valid, but still let vanilla rebuild its
    -- hair/beard/clothing combo contents when the cache was intentionally reset.
    if not self.hairType then self.hairType = 0 end
    syncCreationGender(self, false)
    sanitizeCreationColors(self)
    pcall(origDisableBtn, self)
    arrangeProfile(self)
end

local origOnGenderSelected = CharacterCreationMain.onGenderSelected
CharacterCreationMain.onGenderSelected = function(self, combo, ...)
    local result = origOnGenderSelected(self, combo, ...)
    syncCreationGender(self, true)
    syncCreationVoice(self, false)
    CharacterCreationMain.forceUpdateCombo = true
    pcall(function() self:disableBtn() end)
    pcall(function() self:arrangeClothingUI() end)
    return result
end

local origOnVoiceTypeSelected = CharacterCreationMain.onVoiceTypeSelected
CharacterCreationMain.onVoiceTypeSelected = function(self, ...)
    syncCreationVoice(self, false)
    return origOnVoiceTypeSelected(self, ...)
end

-- Final NEXT would otherwise overwrite char 1 with the last NPC's UI state.
local origInitPlayer = CharacterCreationMain.initPlayer
CharacterCreationMain.initPlayer = function(self, ...)
    if NPCFW_Party._skipInitPlayer then return end
    return origInitPlayer(self, ...)
end

local origSaveBuildStep2 = CharacterCreationMain.saveBuildStep2

CharacterCreationMain.saveBuildStep2 = function(self, button, ...)
    local result = origSaveBuildStep2(self, button, ...)
    if not button or button.internal == "CANCEL" then return result end
    local name = self.savedBuilds.options[self.savedBuilds.selected]
    if not name then return result end
    local builds = CharacterCreationMain.readSavedOutfitFile()
    if not builds[name] then return result end
    local value = profileText(self)
    builds[name] = builds[name] .. PROFILE_PRESET_KEY .. "=" .. encodeProfile(value) .. ";"
    CharacterCreationMain.writeSaveFile(builds)
    return result
end

local origLoadOutfit = CharacterCreationMain.loadOutfit

CharacterCreationMain.loadOutfit = function(self, box, ...)
    local result = origLoadOutfit(self, box, ...)
    local name = box and box.options and box.options[box.selected]
    if name then
        local builds = CharacterCreationMain.readSavedOutfitFile()
        local encoded = (builds[name] or ""):match(PROFILE_PRESET_KEY .. "=([0-9A-Fa-f]*)")
        setProfileText(self, decodeProfile(encoded))
    end
    return result
end

local function getOrCreatePanel()
    -- Re-entry from Back/Next can leave hidden panels in UIManager.
    if partySizePanel then
        pcall(function() partySizePanel:removeFromUIManager() end)
        partySizePanel = nil
    end
    local sw = getCore():getScreenWidth()
    local sh = getCore():getScreenHeight()
    partySizePanel = NPCFW_PartySizePanel:new(0, 0, sw, sh)
    partySizePanel:initialise()
    partySizePanel:instantiate()
    partySizePanel:addToUIManager()
    partySizePanel:setVisible(false)
    return partySizePanel
end

resetPartyCreationState = function()
    NPCFW_Party.size = 1
    NPCFW_Party.currentIndex = 1
    NPCFW_Party.savedDescs = {}
    NPCFW_Party.savedTraits = {}
    NPCFW_Party.savedTraitNames = {}
    NPCFW_Party.savedProfiles = {}
    NPCFW_Party.playerProfile = nil
    NPCFW_Party.firstTraitsForWorld = nil
    NPCFW_Party.firstTraitTypesForWorld = nil
    NPCFW_Party.pendingPartyPanel = false
    NPCFW_Party.pendingSpawnAttempts = 0
    NPCFW_Party._skipInitPlayer = false
    NPCFW_Party.inPartyFlow = false

    local prof = MainScreen and MainScreen.instance and MainScreen.instance.charCreationProfession
    if prof and prof.previousScreen == "NPCFW_PartySize" then
        prof.previousScreen = "MapSpawnSelect"
    end
end

showPartySizePanel = function(joypadData)
    if MainScreen and MainScreen.instance then
        if MainScreen.instance.charCreationMain then
            MainScreen.instance.charCreationMain:setVisible(false)
        end
        if MainScreen.instance.charCreationProfession then
            MainScreen.instance.charCreationProfession:setVisible(false)
        end
    end

    local panel = getOrCreatePanel()
    panel:setVisible(true, joypadData)
    pcall(function() panel:bringToTop() end)
end

resetCharacterCreationDetails = function()
    if MainScreen and MainScreen.instance then
        local previousDesc = MainScreen.instance.desc
        local previousForename = previousDesc and previousDesc:getForename() or nil
        local previousSurname = previousDesc and previousDesc:getSurname() or nil
        local desc = SurvivorFactory.CreateSurvivor()

        -- the screen is reused, so make a new identity before copying it to the fields.
        for _ = 1, 8 do
            SurvivorFactory.randomName(desc)
            if desc:getForename() ~= previousForename or desc:getSurname() ~= previousSurname then
                break
            end
        end

        MainScreen.instance.desc = desc
        local cm = MainScreen.instance.charCreationMain
        if cm then
            setProfileText(cm, "")
            cm.skinColor = nil
            cm.hairType = 0
            cm.beardType = 0
            cm.female = nil
            if cm.forenameEntry then cm.forenameEntry:setText(desc:getForename()) end
            if cm.surnameEntry then cm.surnameEntry:setText(desc:getSurname()) end
            if cm.voicePitchSlider then cm.voicePitchSlider:setCurrentValue(0.0, true) end
            syncCreationGender(cm, false)
            syncCreationVoice(cm, true)
            sanitizeCreationColors(cm)
            CharacterCreationMain.forceUpdateCombo = true
        else
            desc:setVoicePrefix(expectedVoicePrefix(desc))
        end
    end
end

resetProfessionBuild = function(profScreen)
    if not profScreen then return end
    if profScreen.resetBuild then
        local ok = pcall(function() profScreen:resetBuild() end)
        if ok then return end
    end
    if profScreen.listbox and profScreen.listbox.items and #profScreen.listbox.items > 0 then
        profScreen.listbox.selected = 1
        local firstProf = profScreen.listbox.items[1].item
        if firstProf then
            pcall(function() profScreen:onSelectProf(firstProf) end)
        end
    end
end

captureTraitDefinitions = function(prof)
    local traits = {}
    if prof and prof.listboxTraitSelected and prof.listboxTraitSelected.items then
        for i = 1, #prof.listboxTraitSelected.items do
            local entry = prof.listboxTraitSelected.items[i]
            if entry and entry.item then
                table.insert(traits, entry.item)
            end
        end
    end
    return traits
end

restoreSelectedTraitDefinitions = function(prof, traits)
    if not prof or not prof.listboxTraitSelected then return end
    local selected = prof.listboxTraitSelected

    if selected.clear then
        pcall(function() selected:clear() end)
    else
        selected.items = {}
    end
    selected.items = {}
    selected.itemheightoverride = {}
    selected.count = 0

    if prof.freeTraits and prof.freeTraits.clear then
        pcall(function() prof.freeTraits:clear() end)
    end

    for _, trait in ipairs(traits or {}) do
        local okLabel, label = pcall(function() return trait:getLabel() end)
        if okLabel and label then
            local okDesc, desc = pcall(function() return trait:getDescription() end)
            local item = {
                text = label,
                item = trait,
                tooltip = okDesc and desc or nil,
                index = #selected.items + 1,
                height = selected.itemheight,
            }
            table.insert(selected.items, item)
            selected.count = #selected.items
            selected.itemheightoverride[label] = selected.itemheight

            local okFree, free = pcall(function() return trait:isFree() end)
            if okFree and free and prof.freeTraits then
                pcall(function() prof.freeTraits:add(label) end)
            end
        end
    end

    selected.selected = -1
    pcall(function() prof:checkXPBoost() end)
    pcall(function() CharacterCreationMain.sort(selected.items) end)
end

traitDefinitionsToNames = function(traits)
    local traitNames = {}
    for _, def in ipairs(traits or {}) do
        local ok, t = pcall(function() return def:getType() end)
        if ok and t then
            -- Build 42 getName() returns only the registry path. tostring()
            -- retains the namespace required by mod traits, for example
            -- ToadTraits:fast or SWTraits:SWPacer.
            local okN, tn = pcall(function() return tostring(t) end)
            if (not okN or not tn) then
                okN, tn = pcall(function() return t:getName() end)
            end
            if okN and tn then table.insert(traitNames, tn) end
        end
    end
    return traitNames
end

traitDefinitionsToTypes = function(traits)
    local traitTypes = {}
    for _, def in ipairs(traits or {}) do
        local ok, t = pcall(function() return def:getType() end)
        if ok and t then table.insert(traitTypes, t) end
    end
    return traitTypes
end

NPCFW_Party.captureTraitDefinitions = captureTraitDefinitions
NPCFW_Party.traitDefinitionsToNames = traitDefinitionsToNames

local origClickNext = MapSpawnSelect.clickNext
MapSpawnSelect.clickNext = function(self)
    if MainScreen.instance.createWorld then
        self:saveGenParams()
        getWorld():setWorld(sanitizeWorldName(self.textEntry:getText()))
    end

    if self.listbox.items[self.listbox.selected].item.name == getText("UI_mapspawn_random") then
        local roll = ZombRand((#self.listbox.items - 1)) + 1
        self.listbox.selected = roll
    end

    self.selectedRegion = self.listbox.items[self.listbox.selected].item.region
    setSpawnRegion(self.selectedRegion.name)
    getCore():setSelectedMap(tostring(self.selectedRegion.name))
    self:setVisible(false)

    if getWorld():getGameMode() == GameMode.SANDBOX and not checkSaveFileExists("map_sand.bin") then
        -- Sandbox options must appear before our party-size panel.
        resetPartyCreationState()
        NPCFW_Party.pendingPartyPanel = true
        MainScreen.instance.sandOptions.previousScreen = "MapSpawnSelect"
        MainScreen.instance.sandOptions:setVisible(true, self.joyfocus)
    else
        resetPartyCreationState()
        showPartySizePanel(self.joyfocus)
    end
end

-- Redirect the sandbox path to party size before profession selection.
local origProfSetVisible = CharacterCreationProfession.setVisible
CharacterCreationProfession.setVisible = function(self, visible, joypadData)
    if visible and NPCFW_Party.pendingPartyPanel then
        NPCFW_Party.pendingPartyPanel = false
        if partySizePanel and partySizePanel:getIsVisible() then
            return
        end
        showPartySizePanel(joypadData)
        return
    end
    return origProfSetVisible(self, visible, joypadData)
end

local origProfOnOptionMouseDown = CharacterCreationProfession.onOptionMouseDown
CharacterCreationProfession.onOptionMouseDown = function(self, button, x, y)
    if button and button.internal == "BACK" and self.previousScreen == "NPCFW_PartySize" then
        local joypadData = JoypadState.getMainMenuJoypad() or CoopCharacterCreation.getJoypad()
        if self.infoRichText then
            pcall(function() self.infoRichText:removeFromUIManager() end)
            self.infoRichText = nil
        end
        self:setVisible(false)
        resetPartyCreationState()
        showPartySizePanel(joypadData)
        return
    end

    return origProfOnOptionMouseDown(self, button, x, y)
end

local origOnOptionMouseDown = CharacterCreationMain.onOptionMouseDown
CharacterCreationMain.onOptionMouseDown = function(self, button, x, y)
    if button.internal == "BACK" or button.internal == "NEXT" then
        cancelProfileGeneration(self)
    end
    if button.internal == "NEXT" and NPCFW_Party.size > 1 then
        local selectedProfile = profileText(self)
        self:initPlayer()
        local descCopy = MainScreen.instance.desc
        table.insert(NPCFW_Party.savedDescs, descCopy)
        table.insert(NPCFW_Party.savedProfiles, selectedProfile)

        local prof = CharacterCreationProfession and CharacterCreationProfession.instance
        local traits = captureTraitDefinitions(prof)
        table.insert(NPCFW_Party.savedTraits, traits)
        table.insert(NPCFW_Party.savedTraitNames, traitDefinitionsToNames(traits))

        if NPCFW_Party.currentIndex < NPCFW_Party.size then
            NPCFW_Party.currentIndex = NPCFW_Party.currentIndex + 1
            MainScreen.instance.charCreationMain:setVisible(false)

            resetCharacterCreationDetails()

            local profScreen = MainScreen.instance.charCreationProfession
            profScreen.previousScreen = "NPCFW_PartySize"
            profScreen:setVisible(true, self.joyfocus)
            resetProfessionBuild(profScreen)
            return
        else
            -- Start as char 1; savedDescs now only contains companion bodies.
            MainScreen.instance.desc = NPCFW_Party.savedDescs[1]
            NPCFW_Party.firstTraitsForWorld = NPCFW_Party.savedTraits[1] or {}
            NPCFW_Party.firstTraitTypesForWorld = traitDefinitionsToTypes(NPCFW_Party.firstTraitsForWorld)
            NPCFW_Party.playerProfile = table.remove(NPCFW_Party.savedProfiles, 1)
            table.remove(NPCFW_Party.savedDescs, 1)
            if NPCFW_Party.savedTraits and #NPCFW_Party.savedTraits > 0 then
                table.remove(NPCFW_Party.savedTraits, 1)
            end
            if NPCFW_Party.savedTraitNames and #NPCFW_Party.savedTraitNames > 0 then
                table.remove(NPCFW_Party.savedTraitNames, 1)
            end

            restoreSelectedTraitDefinitions(prof, NPCFW_Party.firstTraitsForWorld)
            syncCreationGender(self, false)
            NPCFW_Party._skipInitPlayer = true
            pcall(origOnOptionMouseDown, self, button, x, y)
            NPCFW_Party._skipInitPlayer = false
            return
        end
    end
    if button.internal == "NEXT" then
        NPCFW_Party.playerProfile = profileText(self)
    end
    origOnOptionMouseDown(self, button, x, y)
end

local origCharMainPrerender = CharacterCreationMain.prerender
CharacterCreationMain.prerender = function(self)
    origCharMainPrerender(self)
    if NPCFW_Party.size > 1 and NPCFW_Party.currentIndex < NPCFW_Party.size then
        if self.playButton then
            self.playButton:setTitle(getText("IGUI_NPCFW_PartyCreation_Next") .. NPCFW_Party.currentIndex .. "/" .. NPCFW_Party.size .. ")")
        end
    else
        if self.playButton then
            self.playButton:setTitle(getText("UI_btn_play"))
        end
    end
end

local function applyFirstTraitsForWorld()
    local traitTypes = NPCFW_Party.firstTraitTypesForWorld
    if not traitTypes then return end
    local okTraits, worldTraits = pcall(function() return getWorld():getLuaTraits() end)
    if not okTraits or not worldTraits then return end

    pcall(function() worldTraits:clear() end)
    local applied = 0
    for _, traitType in ipairs(traitTypes) do
        local okAdd = pcall(function() getWorld():addLuaTrait(traitType) end)
        if okAdd then applied = applied + 1 end
    end
    print("[NPCFW] Party creation applied primary trait set: " .. tostring(applied))
end

local function clearTemporaryWorldTraits()
    if not NPCFW_Party.firstTraitTypesForWorld then return end
    local okTraits, worldTraits = pcall(function() return getWorld():getLuaTraits() end)
    if okTraits and worldTraits then
        pcall(function() worldTraits:clear() end)
    end
    NPCFW_Party.firstTraitsForWorld = nil
    NPCFW_Party.firstTraitTypesForWorld = nil
end

local function onGameStart()
    local player = getSpecificPlayer(0)
    if NPCFW_Party.playerProfile ~= nil and player then
        player:getModData().npcfwCharacterProfile = NPCFW_Party.playerProfile
    end
    if not NPCFW_Party.savedDescs or #NPCFW_Party.savedDescs == 0 then
        if NPCFW_Party.playerProfile ~= nil and not player then
            NPCFW_Party.pendingSpawnAttempts = 600
            return
        end
        clearTemporaryWorldTraits()
        resetPartyCreationState()
        return
    end

    if not player then
        NPCFW_Party.pendingSpawnAttempts = 600
        print("[NPCFW] Party creation spawn delayed: player is not ready yet.")
        return
    end

    if not npcfwSpawnFromDesc then
        NPCFW_Party.pendingSpawnAttempts = 600
        print("[NPCFW] Party creation spawn delayed: NPCFW spawn API is not ready yet.")
        return
    end

    local x = player:getX()
    local y = player:getY()
    local z = player:getZ()
    local spawned = 0

    for i, desc in ipairs(NPCFW_Party.savedDescs) do
        local npcId = npcfwSpawnFromDesc(desc, x + i, y, z)
        if npcId and npcfwSetCharacterProfile then
            npcfwSetCharacterProfile(npcId, NPCFW_Party.savedProfiles[i] or "")
        end
        if npcId and npcfwGetNPC then
            local npc = npcfwGetNPC(npcId)
            if npc then
                spawned = spawned + 1
                if npcfwOrderFollow then
                    npcfwOrderFollow(npc, player)
                end

                -- Java applies traits through the same vanilla path as players.
                if npcfwApplyTraits then
                    local traitNames = NPCFW_Party.savedTraitNames and NPCFW_Party.savedTraitNames[i] or {}
                    if (not traitNames or #traitNames == 0) and NPCFW_Party.savedTraits then
                        traitNames = traitDefinitionsToNames(NPCFW_Party.savedTraits[i] or {})
                    end
                    pcall(function() npcfwApplyTraits(npcId, traitNames) end)
                end
            end
        end
    end

    print("[NPCFW] Party creation spawned " .. tostring(spawned) .. " companion(s).")
    clearTemporaryWorldTraits()
    resetPartyCreationState()
end

local function onTick()
    if not NPCFW_Party.pendingSpawnAttempts or NPCFW_Party.pendingSpawnAttempts <= 0 then
        return
    end
    if (not NPCFW_Party.savedDescs or #NPCFW_Party.savedDescs == 0)
            and NPCFW_Party.playerProfile == nil then
        clearTemporaryWorldTraits()
        resetPartyCreationState()
        return
    end
    NPCFW_Party.pendingSpawnAttempts = NPCFW_Party.pendingSpawnAttempts - 1
    if getSpecificPlayer(0) and (npcfwSpawnFromDesc or #NPCFW_Party.savedDescs == 0) then
        onGameStart()
    elseif NPCFW_Party.pendingSpawnAttempts <= 0 then
        print("[NPCFW] Party creation spawn abandoned: player or NPCFW spawn API did not become ready.")
        clearTemporaryWorldTraits()
        resetPartyCreationState()
    end
end

Events.OnInitWorld.Add(applyFirstTraitsForWorld)
Events.OnGameStart.Add(onGameStart)
Events.OnTick.Add(onTick)
