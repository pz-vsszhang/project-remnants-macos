require "NPCFW_FactionTarget"
local npcfwAssignPartySafehouseStorage = NPCFW_FactionTarget.bind("npcfwAssignPartySafehouseStorage")
local npcfwGetPartySafehouseSummary = NPCFW_FactionTarget.bind("npcfwGetPartySafehouseSummary")
local npcfwGetSafehouseStorageItemCatalog = NPCFW_FactionTarget.bind("npcfwGetSafehouseStorageItemCatalog")
local npcfwRemovePartySafehouseStorage = NPCFW_FactionTarget.bind("npcfwRemovePartySafehouseStorage")
local npcfwSetPartySafehouseStorageItems = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseStorageItems")
local npcfwSetPartySafehouseStorageName = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseStorageName")
local npcfwSetPartySafehouseStorageRoles = NPCFW_FactionTarget.bind("npcfwSetPartySafehouseStorageRoles")

require "ISUI/ISInventoryPage"
require "ISUI/ISContextMenu"
require "ISUI/ISToolTip"
require "ISUI/ISPanel"
require "ISUI/ISPanelJoypad"
require "ISUI/ISButton"
require "ISUI/ISTextEntryBox"

NPCFW_SafehouseStorage = NPCFW_SafehouseStorage or {}
require "NPCFW_Gibberish"
local ITEM_TEXTURE_CACHE = {}

local function texture(path)
    if not path then return nil end
    if Texture and Texture.trygetTexture then
        local ok, tex = pcall(Texture.trygetTexture, path)
        if ok and tex then return tex end
    end
    local ok, tex = pcall(getTexture, path)
    if ok then return tex end
    return nil
end

local function shortItemType(fullType)
    if not fullType then return nil end
    return tostring(fullType):match("%.([^%.]+)$") or tostring(fullType)
end

local function splitIcon(tex)
    if not tex then return nil end
    if type(tex) == "string" then
        return texture("Item_" .. tex) or texture(tex)
    end
    if tex.splitIcon then
        local ok, split = pcall(function()
            return tex:splitIcon()
        end)
        if ok and split then return split end
    end
    return tex
end

local function itemScriptTexture(item)
    local scriptOk, scriptItem = pcall(function()
        return item:getScriptItem()
    end)
    if not scriptOk or not scriptItem then return nil end
    for _, getter in ipairs({ "getNormalTexture", "getTexture", "getIcon" }) do
        local ok, value = pcall(function() return scriptItem[getter](scriptItem) end)
        if ok and value then
            local resolved = splitIcon(value)
            if resolved then return resolved end
        end
    end
    return nil
end

local function itemTexture(fullType)
    if not fullType then return nil end

    if InventoryItemFactory then
        local ok, item = pcall(function()
            return InventoryItemFactory.CreateItem(fullType)
        end)
        if ok and item then
            -- the script's declared texture is the real icon. getTex() on a fresh item often
            -- resolves to a shared generic sheet, so it must not win over the authored icon.
            local scriptTexture = itemScriptTexture(item)
            if scriptTexture then return scriptTexture end

            local iconOk, icon = pcall(function()
                return item:getIcon()
            end)
            if iconOk and icon then
                local resolved = splitIcon(icon)
                if resolved then return resolved end
            end

            local textureOk, itemTexture = pcall(function()
                return item:getTexture()
            end)
            if textureOk and itemTexture then
                local resolved = splitIcon(itemTexture)
                if resolved then return resolved end
            end

            local texOk, tex = pcall(function()
                return item:getTex()
            end)
            if texOk and tex then
                local resolved = splitIcon(tex)
                if resolved then return resolved end
            end
        end
    end

    return splitIcon(texture("Item_" .. tostring(shortItemType(fullType))))
end

local DEFAULT_ROLE_ICON = texture("media/ui/Container_ToolCabinet.png")

local function inventoryItemTexture(item, fullType)
    local cacheKey = tostring(fullType or "")
    local cached = cacheKey ~= "" and ITEM_TEXTURE_CACHE[cacheKey] or nil
    if cached and cached ~= false then return cached end

    local function remember(resolved)
        if resolved and cacheKey ~= "" then ITEM_TEXTURE_CACHE[cacheKey] = resolved end
        return resolved
    end

    if item then
        -- authored script icon is the real icon. instance getTex() often points at a
        -- shared generic sheet, so it must not win.
        local scriptOk, scriptItem = pcall(function()
            return item:getScriptItem()
        end)
        if scriptOk and scriptItem then
            local ok, resolved = pcall(function()
                return splitIcon(scriptItem:getNormalTexture())
            end)
            if ok and resolved then return remember(resolved) end

            ok, resolved = pcall(function()
                return splitIcon(scriptItem:getTexture())
            end)
            if ok and resolved then return remember(resolved) end

            ok, resolved = pcall(function()
                return splitIcon(scriptItem:getIcon())
            end)
            if ok and resolved then return remember(resolved) end
        end

        local ok, resolved = pcall(function()
            return splitIcon(item:getTexture())
        end)
        if ok and resolved then return remember(resolved) end

        ok, resolved = pcall(function()
            return splitIcon(item:getIcon())
        end)
        if ok and resolved then return remember(resolved) end

        ok, resolved = pcall(function()
            return splitIcon(item:getTex())
        end)
        if ok and resolved then return remember(resolved) end
    end

    return NPCFW_SafehouseStorage.GetItemTexture(fullType)
end

function NPCFW_SafehouseStorage.GetItemTexture(fullType)
    local key = tostring(fullType or "")
    if key == "" then return nil end
    local cached = ITEM_TEXTURE_CACHE[key]
    if cached ~= nil then return cached ~= false and cached or nil end
    local resolved = itemTexture(key)
    ITEM_TEXTURE_CACHE[key] = resolved or false
    return resolved
end

local function roleIcon(role)
    if role.itemTypes then
        local icons = {}
        for _, itemType in ipairs(role.itemTypes) do
            local icon = itemTexture(itemType)
            if icon then table.insert(icons, icon) end
        end
        if #icons > 0 then return icons end
    end
    return itemTexture(role.itemType)
        or texture(role.iconPath)
        or texture(role.fallbackIconPath)
        or DEFAULT_ROLE_ICON
end

NPCFW_SafehouseStorage.Roles = {
    { id = "GENERAL",   label = getText("IGUI_NPCFW_SafehouseStorage_LootDumpGeneral"),   iconPath = "media/ui/Container_ToolCabinet.png" },
    { id = "FOOD_GENERAL", label = getText("IGUI_NPCFW_SafehouseStorage_GeneralFood"), itemType = "Base.Bread", iconPath = "Item_Bread" },
    { id = "FOOD_READY",   label = getText("IGUI_NPCFW_SafehouseStorage_ReadyToEat"), itemType = "Base.Crisps", iconPath = "Item_Crisps" },
    { id = "FOOD_COOKED",  label = getText("IGUI_NPCFW_SafehouseStorage_CookedMeals"), itemType = "Base.SoupBowl", iconPath = "Item_BowlFull" },
    { id = "FOOD_FRESH",   label = getText("IGUI_NPCFW_SafehouseStorage_FreshIngredients"), itemTypes = { "Base.Steak", "Base.Lettuce" }, iconPath = "Item_Steak" },
    { id = "FOOD_PANTRY",  label = getText("IGUI_NPCFW_SafehouseStorage_PantryIngredients"), itemType = "Base.Salt", iconPath = "Item_Salt", fallbackIconPath = "Item_Pepper" },
    { id = "FOOD_DRINKS",  label = getText("IGUI_NPCFW_SafehouseStorage_Drinks"), itemType = "Base.WaterBottle", iconPath = "Item_WaterBottle" },
    { id = "FOOD_ALCOHOL", label = getText("IGUI_NPCFW_SafehouseStorage_Alcohol"), itemType = "Base.Whiskey", iconPath = "Item_Whiskey" },
    { id = "MEDICAL",   label = getText("IGUI_NPCFW_SafehouseStorage_Medical"),   itemType = "Base.Bandage", iconPath = "Item_Bandage" },
    { id = "WEAPONS",   label = getText("IGUI_NPCFW_SafehouseStorage_Weapons"),   itemType = "Base.AssaultRifle", iconPath = "Item_AssaultRifle" },
    { id = "WEAPONS_MELEE", label = getText("IGUI_NPCFW_SafehouseStorage_MeleeWeapons"), itemType = "Base.Machete", iconPath = "Item_Machete" },
    { id = "WEAPONS_FIREARMS", label = getText("IGUI_NPCFW_SafehouseStorage_Firearms"), itemType = "Base.AssaultRifle", iconPath = "Item_AssaultRifle" },
    { id = "AMMO",      label = getText("IGUI_NPCFW_SafehouseStorage_Ammo"),      itemType = "Base.556Box", iconPath = "Item_RifleAmmo308" },
    { id = "AMMO_MAGAZINES", label = getText("IGUI_NPCFW_SafehouseStorage_Magazines"), itemType = "Base.556Clip", iconPath = "Item_m16clip" },
    { id = "MATERIALS_GENERAL",   label = getText("IGUI_NPCFW_SafehouseStorage_GeneralMaterials"), itemType = "Base.Plank", iconPath = "Item_Plank" },
    { id = "MATERIALS_WOOD",      label = getText("IGUI_NPCFW_SafehouseStorage_Wood"),              itemType = "Base.Log", iconPath = "Item_Logs" },
    { id = "MATERIALS_FASTENERS", label = getText("IGUI_NPCFW_SafehouseStorage_Fasteners"),         itemType = "Base.NailsBox", iconPath = "Item_NailsBox" },
    { id = "MATERIALS_METAL",     label = getText("IGUI_NPCFW_SafehouseStorage_Metal"),             itemType = "Base.SheetMetal", iconPath = "Item_SheetMetal" },
    { id = "MATERIALS_ELECTRICAL", label = getText("IGUI_NPCFW_SafehouseStorage_Electrical"),       itemType = "Base.ElectronicsScrap", iconPath = "Item_ElectronicsScrap" },
    { id = "MATERIALS_TEXTILE",   label = getText("IGUI_NPCFW_SafehouseStorage_Textiles"),          itemType = "Base.Thread", iconPath = "Item_Thread" },
    { id = "MATERIALS_ADHESIVE",  label = getText("IGUI_NPCFW_SafehouseStorage_Adhesives"),         itemType = "Base.DuctTape", iconPath = "Item_DuctTape" },
    { id = "MATERIALS_MASONRY",   label = getText("IGUI_NPCFW_SafehouseStorage_Masonry"),           itemType = "Base.ConcretePowder", iconPath = "Item_Concrete_Powder" },
    { id = "MATERIALS_PAINT",     label = getText("IGUI_NPCFW_SafehouseStorage_Paint"),             itemType = "Base.PaintRed", iconPath = "Item_Paint_Red" },
    { id = "MATERIALS_FUEL",      label = getText("IGUI_NPCFW_SafehouseStorage_Fuel"),              itemType = "Base.PropaneTank", iconPath = "Item_PropaneTank" },
    { id = "TOOLS_GENERAL",   label = getText("IGUI_NPCFW_SafehouseStorage_GeneralTools"), itemType = "Base.Crowbar", iconPath = "Item_Crowbar" },
    { id = "TOOLS_BUILDING",  label = getText("IGUI_NPCFW_SafehouseStorage_Building"),      itemTypes = { "Base.Hammer", "Base.Saw" }, iconPath = "Item_Hammer" },
    { id = "TOOLS_MECHANICS", label = getText("IGUI_NPCFW_SafehouseStorage_Mechanics"),     itemType = "Base.Wrench", iconPath = "Item_Wrench" },
    { id = "TOOLS_METALWORK", label = getText("IGUI_NPCFW_SafehouseStorage_Metalworking"),  itemType = "Base.BlowTorch", iconPath = "Item_BlowTorch" },
    { id = "TOOLS_FARMING",   label = getText("IGUI_NPCFW_SafehouseStorage_Farming"),       itemType = "Base.Shovel", iconPath = "Item_Shovel", fallbackIconPath = "Item_Hoe" },
    { id = "TOOLS_COOKING",   label = getText("IGUI_NPCFW_SafehouseStorage_CookingTools"), itemType = "Base.Saucepan", iconPath = "Item_Saucepan" },
    { id = "TOOLS_TAILORING", label = getText("IGUI_NPCFW_SafehouseStorage_Tailoring"),     itemType = "Base.Needle", iconPath = "Item_Needle" },
    { id = "FARMING_SEEDS", label = getText("IGUI_NPCFW_SafehouseStorage_Seeds"), group = getText("IGUI_NPCFW_SafehouseStorage_FarmingSupplies"), itemTypes = { "Base.TomatoBagSeed2", "Base.PotatoBagSeed2" }, iconPath = "Item_Seeds_Tomato", fallbackIconPath = "Item_Seeds_Generic" },
    { id = "FARMING_SUPPLIES", label = getText("IGUI_NPCFW_SafehouseStorage_FarmingSupplies"), group = getText("IGUI_NPCFW_SafehouseStorage_FarmingSupplies"), itemTypes = { "Base.GardeningSprayMilk", "Base.Fertilizer", "Base.CompostBag" }, iconPath = "Item_TZ_GardeningSprayCan", fallbackIconPath = "Item_TZ_IndieStoneNPK" },
    { id = "BOOKS",     label = getText("IGUI_NPCFW_SafehouseStorage_GeneralBooks"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.Book", iconPath = "Item_Book" },
    { id = "CLOTHING",  label = getText("IGUI_NPCFW_SafehouseStorage_Clothing"),  itemType = "Base.Trousers", iconPath = "Item_Trousers" },
    { id = "CLOTHING_PROTECTIVE", label = getText("IGUI_NPCFW_SafehouseStorage_ProtectiveClothing"), itemType = "Base.Vest_BulletPolice", iconPath = "Item_BulletVestPolice" },
    { id = "GEAR_BAGS", label = getText("IGUI_NPCFW_SafehouseStorage_Bags"), itemType = "Base.Bag_ALICEpack", iconPath = "Item_AliceBag", fallbackIconPath = "Item_Duffelbag" },
    { id = "COOKING",   label = getText("IGUI_NPCFW_SafehouseStorage_CookingStation"), itemType = "Base.Saucepan", iconPath = "Item_Saucepan" },
    { id = "TRASH",     label = getText("IGUI_NPCFW_SafehouseStorage_Trash"),     itemType = "Base.Garbagebag", iconPath = "Item_Garbagebag" },
    { id = "VEHICLE_PARTS", label = getText("IGUI_NPCFW_SafehouseStorage_VehicleParts"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.EngineParts", iconPath = "Item_EngineParts" },
    { id = "HOUSEHOLD", label = getText("IGUI_NPCFW_SafehouseStorage_HygieneAndCleaning"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.Soap2", iconPath = "Item_Soap" },
    { id = "ELECTRONICS_DEVICES", label = getText("IGUI_NPCFW_SafehouseStorage_WorkingElectronics"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.RadioBlack", iconPath = "Item_RadioBlack" },
    { id = "LIGHTING", label = getText("IGUI_NPCFW_SafehouseStorage_LightingAndBatteries"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.HandTorch", iconPath = "Item_Flashlight2" },
    { id = "SECURITY", label = getText("IGUI_NPCFW_SafehouseStorage_KeysAndSecurity"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.Key1", iconPath = "Item_Key_Blank" },
    { id = "LIQUIDS_UNSAFE", label = getText("IGUI_NPCFW_SafehouseStorage_UnsafeLiquids"), group = getText("IGUI_NPCFW_SafehouseStorage_HouseholdAndGarage"), itemType = "Base.Bleach", iconPath = "Item_Bleach" },
    { id = "CONTAINERS_EMPTY", label = getText("IGUI_NPCFW_SafehouseStorage_EmptyBottlesAndJars"), group = getText("IGUI_NPCFW_SafehouseStorage_ContainersAndFurniture"), itemType = "Base.EmptyJar", iconPath = "Item_GlassJar" },
    { id = "GEAR_CONTAINERS", label = getText("IGUI_NPCFW_SafehouseStorage_PortableContainers"), group = getText("IGUI_NPCFW_SafehouseStorage_ContainersAndFurniture"), itemType = "Base.Toolbox", iconPath = "Item_Toolbox" },
    { id = "FURNITURE", label = getText("IGUI_NPCFW_SafehouseStorage_PackedFurniture"), group = getText("IGUI_NPCFW_SafehouseStorage_ContainersAndFurniture"), iconPath = "Item_Moveable_object", fallbackIconPath = "Item_Flatpack" },
    { id = "OUTDOORS_FISHING", label = getText("IGUI_NPCFW_SafehouseStorage_FishingSupplies"), group = getText("IGUI_NPCFW_SafehouseStorage_OutdoorSupplies"), itemType = "Base.FishingRod", iconPath = "Item_FishingRod" },
    { id = "OUTDOORS_TRAPPING", label = getText("IGUI_NPCFW_SafehouseStorage_TrappingSupplies"), group = getText("IGUI_NPCFW_SafehouseStorage_OutdoorSupplies"), itemType = "Base.TrapBox", iconPath = "Item_TrapBox" },
    { id = "OUTDOORS_CAMPING", label = getText("IGUI_NPCFW_SafehouseStorage_CampingAndFireStarters"), group = getText("IGUI_NPCFW_SafehouseStorage_OutdoorSupplies"), itemType = "Base.Lighter", iconPath = "Item_Lighter" },
    { id = "FARMING_FEED", label = getText("IGUI_NPCFW_SafehouseStorage_AnimalFeed"), group = getText("IGUI_NPCFW_SafehouseStorage_FarmingSupplies"), itemType = "Base.DogFoodBag", iconPath = "Item_DogFoodBag" },
    { id = "FARMING_COMPOST", label = getText("IGUI_NPCFW_SafehouseStorage_Compostables"), group = getText("IGUI_NPCFW_SafehouseStorage_FarmingSupplies"), itemType = "Base.CompostBag", iconPath = "Item_Compost" },
    { id = "BOOKS_TRAINING", label = getText("IGUI_NPCFW_SafehouseStorage_TrainingBooks"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.BookCarpentry1", iconPath = "Item_Book8" },
    { id = "BOOKS_RECIPES", label = getText("IGUI_NPCFW_SafehouseStorage_RecipeReferences"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.CookingMag1", iconPath = "Item_MagazineFood" },
    { id = "DOCUMENTS", label = getText("IGUI_NPCFW_SafehouseStorage_MapsAndDocuments"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.MuldraughMap", iconPath = "Item_Map" },
    { id = "RECREATION", label = getText("IGUI_NPCFW_SafehouseStorage_MediaAndRecreation"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.VHS_Retail", iconPath = "Item_Cassette3" },
    { id = "KEEPSAKES", label = getText("IGUI_NPCFW_SafehouseStorage_Keepsakes"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.Spiffo", iconPath = "Item_PlushSpiffo" },
    { id = "TOBACCO", label = getText("IGUI_NPCFW_SafehouseStorage_TobaccoSupplies"), group = getText("IGUI_NPCFW_SafehouseStorage_ReadingAndRecreation"), itemType = "Base.CigaretteSingle", iconPath = "Item_Cigarette" },
    { id = "WEAPONS_PARTS", label = getText("IGUI_NPCFW_SafehouseStorage_WeaponAttachments"), itemType = "Base.x2Scope", iconPath = "Item_Scope2x" },
}

NPCFW_SafehouseStorage.RoleById = {}
for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
    role.icon = roleIcon(role)
    NPCFW_SafehouseStorage.RoleById[role.id] = role
end
NPCFW_SafehouseStorage.RoleById.FOOD = NPCFW_SafehouseStorage.RoleById.FOOD_GENERAL
NPCFW_SafehouseStorage.RoleById.MATERIALS = NPCFW_SafehouseStorage.RoleById.MATERIALS_GENERAL
NPCFW_SafehouseStorage.RoleById.TOOLS = NPCFW_SafehouseStorage.RoleById.TOOLS_GENERAL

local function getSummary()
    if not npcfwGetPartySafehouseSummary then return nil end
    local ok, summary = pcall(npcfwGetPartySafehouseSummary)
    if ok then return summary end
    return nil
end

local function say(playerObj, text)
    if playerObj and playerObj.Say then
        playerObj:Say(text)
    end
end

function NPCFW_SafehouseStorage.GetRole(roleId)
    local normalized = NPCFW_SafehouseStorage.NormalizeRoleId(roleId)
    return NPCFW_SafehouseStorage.RoleById[normalized]
        or NPCFW_SafehouseStorage.RoleById.GENERAL
end

function NPCFW_SafehouseStorage.GetRoleLabel(roleId)
    return NPCFW_SafehouseStorage.GetRole(roleId).label
end

function NPCFW_SafehouseStorage.GetRoleIcon(roleId)
    return NPCFW_SafehouseStorage.GetRole(roleId).icon
end

function NPCFW_SafehouseStorage.NormalizeRoleId(roleId)
    local role = tostring(roleId or ""):upper()
    if role == "FOOD" then return "FOOD_GENERAL" end
    if role == "MATERIALS" then return "MATERIALS_GENERAL" end
    if role == "TOOLS" then return "TOOLS_GENERAL" end
    return role
end

function NPCFW_SafehouseStorage.ParseRoles(roleString)
    local roles = {}
    local seen = {}
    roleString = tostring(roleString or "")
    for raw in string.gmatch(roleString, "([^,;|]+)") do
        local role = NPCFW_SafehouseStorage.NormalizeRoleId(raw:gsub("^%s+", ""):gsub("%s+$", ""))
        if role ~= "" and NPCFW_SafehouseStorage.RoleById[role] and not seen[role] then
            table.insert(roles, role)
            seen[role] = true
        end
    end
    if #roles == 0 then
        table.insert(roles, getText("IGUI_NPCFW_SafehouseStorage_General"))
    end
    return roles
end
function NPCFW_SafehouseStorage.RoleStringHas(roleString, roleId)
    local target = NPCFW_SafehouseStorage.NormalizeRoleId(roleId)
    for _, role in ipairs(NPCFW_SafehouseStorage.ParseRoles(roleString)) do
        if role == target then return true end
    end
    return false
end

-- true when a storage assignment carries a custom per-item allow list. that makes it
-- filter-driven, so GENERAL must not read as its loot dump role.
function NPCFW_SafehouseStorage.RoleHasItemFilter(assignment)
    if type(assignment) ~= "table" then return false end
    if assignment.hasItemFilter ~= nil then return assignment.hasItemFilter == true end
    local itemTypes = tostring(assignment.itemTypes or ""):gsub("[;,%s]", "")
    if itemTypes == "" then return false end
    return tostring(assignment.filterMode or "ONLY"):upper() == "ONLY"
end

function NPCFW_SafehouseStorage.JoinRoles(roles)
    if not roles or #roles == 0 then return "" end
    return table.concat(roles, ",")
end

function NPCFW_SafehouseStorage.GetRoleLabels(roleString)
    local labels = {}
    for _, roleId in ipairs(NPCFW_SafehouseStorage.ParseRoles(roleString)) do
        table.insert(labels, NPCFW_SafehouseStorage.GetRoleLabel(roleId))
    end
    return table.concat(labels, ", ")
end

function NPCFW_SafehouseStorage.GetRoleIcons(roleString)
    local icons = {}
    for _, roleId in ipairs(NPCFW_SafehouseStorage.ParseRoles(roleString)) do
        local icon = NPCFW_SafehouseStorage.GetRoleIcon(roleId)
        if type(icon) == "table" then
            for _, subIcon in ipairs(icon) do table.insert(icons, subIcon) end
        elseif icon then
            table.insert(icons, icon)
        end
    end
    return icons
end

-- splits a custom filter itemTypes string like "Base.Bandage;Base.Painkillers" into a list
function NPCFW_SafehouseStorage.ParseItemTypes(itemTypes)
    local types = {}
    for raw in string.gmatch(tostring(itemTypes or ""), "([^;,]+)") do
        local value = raw:gsub("^%s+", ""):gsub("%s+$", "")
        if value ~= "" then table.insert(types, value) end
    end
    return types
end

-- display name for a container. a custom name wins, then a custom filter, then the role
-- label, since a filter-driven container is not a loot dump.
function NPCFW_SafehouseStorage.GetEntryLabel(entry)
    if not entry then return getText("IGUI_NPCFW_Common_Container") end
    local name = tostring(entry.name or ""):gsub("^%s+", ""):gsub("%s+$", "")
    if name ~= "" then return name end
    if NPCFW_SafehouseStorage.RoleHasItemFilter(entry) then
        local types = NPCFW_SafehouseStorage.ParseItemTypes(entry.itemTypes)
        if #types == 1 then
            return getText("IGUI_NPCFW_SafehouseStorage_Custom") .. tostring(shortItemType(types[1]))
        elseif #types > 1 then
            return getText("IGUI_NPCFW_SafehouseStorage_Custom") .. tostring(shortItemType(types[1])) .. " +" .. tostring(#types - 1)
        end
    end
    if entry.kind == "WATER_SOURCE" then return getText("IGUI_NPCFW_SafehouseStorage_WaterSource") end
    return NPCFW_SafehouseStorage.GetRoleLabels(entry.role)
end

-- icons for a container. a custom filter uses the real icons of the listed items.
function NPCFW_SafehouseStorage.GetEntryIcons(entry)
    if not entry then return {} end
    if NPCFW_SafehouseStorage.RoleHasItemFilter(entry) then
        local icons = {}
        for _, itemType in ipairs(NPCFW_SafehouseStorage.ParseItemTypes(entry.itemTypes)) do
            local icon = itemTexture(itemType)
            if icon then table.insert(icons, icon) end
            if #icons >= 4 then break end
        end
        if #icons > 0 then return icons end
        -- nothing resolved, but still do not fall back to the loot dump icon
        return { NPCFW_SafehouseStorage.GetRoleIcon("GENERAL") }
    end
    if entry.kind == "WATER_SOURCE" then
        return NPCFW_SafehouseStorage.GetWaterSourceIcons(entry)
    end
    return NPCFW_SafehouseStorage.GetRoleIcons(entry.role)
end

function NPCFW_SafehouseStorage.GetWaterSourceIcons(entry)
    local icons = {}
    if entry and entry.spriteName and tostring(entry.spriteName) ~= "" then
        local icon = splitIcon(texture(tostring(entry.spriteName)))
        if icon then table.insert(icons, icon) end
    end
    if #icons == 0 then
        local icon = itemTexture("Base.WaterBottle") or texture("Item_WaterBottle")
        if icon then table.insert(icons, icon) end
    end
    return icons
end

function NPCFW_SafehouseStorage.DrawRoleIcons(ui, icons, x, y, w, h, alpha, static)
    if not ui or not icons then return end
    if type(icons) ~= "table" then icons = { icons } end
    local count = math.min(#icons, 4)
    if count <= 0 then return end
    local gap = count > 1 and 2 or 0
    local iconW = count > 1 and math.max(10, math.floor((w - gap * (count - 1)) / count)) or w
    for i = 1, count do
        local icon = icons[i]
        local ix = x + (i - 1) * (iconW + gap)
        if static and ui.drawTextureScaledStatic then
            ui:drawTextureScaledStatic(icon, ix, y, iconW, h, alpha or 1, 1, 1, 1)
        elseif ui.drawTextureScaledAspect then
            ui:drawTextureScaledAspect(icon, ix, y, iconW, h, alpha or 1, 1, 1, 1)
        else
            ui:drawTextureScaled(icon, ix, y, iconW, h, alpha or 1, 1, 1, 1)
        end
    end
end

function NPCFW_SafehouseStorage.GetContainerKey(container)
    if not container then return nil end
    local parent = container:getParent()
    if not parent then return nil end

    local square = parent:getSquare()
    if not square and container.getSourceGrid then
        square = container:getSourceGrid()
    end
    if not square then return nil end

    local objectIndex = parent:getObjectIndex()
    if not objectIndex or objectIndex < 0 then return nil end

    local containerIndex = parent:getContainerIndex(container)
    if (not containerIndex or containerIndex < 0) and parent.getContainerCount then
        for i = 0, parent:getContainerCount() - 1 do
            if parent:getContainerByIndex(i) == container then
                containerIndex = i
                break
            end
        end
    end
    if not containerIndex or containerIndex < 0 then return nil end

    return tostring(square:getX())
        .. ":" .. tostring(square:getY())
        .. ":" .. tostring(square:getZ())
        .. ":" .. tostring(objectIndex)
        .. ":" .. tostring(containerIndex),
        square:getX(),
        square:getY(),
        square:getZ()
end

function NPCFW_SafehouseStorage.IsPortableContainer(container)
    return container and container:getContainingItem() ~= nil
end

function NPCFW_SafehouseStorage.IsWorldStorageCandidate(container)
    if not container then return false end
    if NPCFW_SafehouseStorage.IsPortableContainer(container) then return false end
    local containerType = container:getType()
    if containerType == "floor"
            or containerType == "inventorymale"
            or containerType == "inventoryfemale" then
        return false
    end
    local parent = container:getParent()
    if not parent or instanceof(parent, "BaseVehicle") then return false end
    return NPCFW_SafehouseStorage.GetContainerKey(container) ~= nil
end

function NPCFW_SafehouseStorage.IsCookingContainer(container)
    if not container then return false end

    local containerType = ""
    pcall(function()
        if container.getType then
            containerType = tostring(container:getType() or ""):lower()
        end
    end)

    local parent = container.getParent and container:getParent() or nil
    if parent and (instanceof(parent, "IsoBarbecue") or instanceof(parent, "IsoFireplace")) then
        return true
    end
    return parent and instanceof(parent, "IsoStove") and containerType == "stove"
end

function NPCFW_SafehouseStorage.IsInsideSafehouse(summary, x, y)
    if not summary or summary.hasSafehouse ~= true then return false end
    local areas = summary.areas
    if not areas then return false end
    local i = 1
    while areas[i] do
        local area = areas[i]
        local minX = tonumber(area.x1 or 0)
        local minY = tonumber(area.y1 or 0)
        local maxX = tonumber(area.x2 or 0)
        local maxY = tonumber(area.y2 or 0)
        if x >= minX and x <= maxX and y >= minY and y <= maxY then
            return true
        end
        i = i + 1
    end
    return false
end

function NPCFW_SafehouseStorage.GetAssignmentByKey(summary, key)
    if not summary or not key or not summary.storages then return nil end
    local i = 1
    while summary.storages[i] do
        local assignment = summary.storages[i]
        if assignment.key == key then return assignment end
        i = i + 1
    end
    return nil
end

function NPCFW_SafehouseStorage.ResolveAssignmentContainer(entry)
    if not entry or not getCell then return nil end
    local x = math.floor(tonumber(entry.x or 0) or 0)
    local y = math.floor(tonumber(entry.y or 0) or 0)
    local z = math.floor(tonumber(entry.z or 0) or 0)
    local objectIndex = math.floor(tonumber(entry.objectIndex or -1) or -1)
    local containerIndex = math.floor(tonumber(entry.containerIndex or -1) or -1)
    if objectIndex < 0 or containerIndex < 0 then return nil end

    local ok, container = pcall(function()
        local square = getCell():getGridSquare(x, y, z)
        if not square then return nil end
        local objects = square:getObjects()
        if not objects or objectIndex >= objects:size() then return nil end
        local parent = objects:get(objectIndex)
        if not parent or not parent.getContainerByIndex then return nil end
        return parent:getContainerByIndex(containerIndex)
    end)
    if ok then return container end
    return nil
end

function NPCFW_SafehouseStorage.GetContentsPreview(entry, maxEntries)
    local preview = {
        available = false,
        totalItems = 0,
        totalTypes = 0,
        entries = {},
    }
    local container = NPCFW_SafehouseStorage.ResolveAssignmentContainer(entry)
    if not container then return preview end

    local ok, items = pcall(function() return container:getItems() end)
    if not ok or not items then return preview end
    preview.available = true

    local grouped = {}
    local ordered = {}
    local sizeOk, size = pcall(function() return items:size() end)
    if not sizeOk then return preview end
    preview.totalItems = math.max(0, math.floor(tonumber(size or 0) or 0))

    for index = 0, preview.totalItems - 1 do
        local itemOk, item = pcall(function() return items:get(index) end)
        if itemOk and item then
            local fullType = ""
            local displayName = "Item"
            pcall(function() fullType = tostring(item:getFullType() or "") end)
            pcall(function() displayName = tostring(item:getDisplayName() or displayName) end)
            local key = fullType ~= "" and fullType or displayName
            local row = grouped[key]
            if row then
                row.count = row.count + 1
            else
                row = {
                    fullType = fullType,
                    displayName = displayName,
                    count = 1,
                    sampleItem = item,
                }
                grouped[key] = row
                table.insert(ordered, row)
            end
        end
    end

    table.sort(ordered, function(a, b)
        local an = tostring(a.displayName or ""):lower()
        local bn = tostring(b.displayName or ""):lower()
        if an == bn then return tostring(a.fullType or "") < tostring(b.fullType or "") end
        return an < bn
    end)
    preview.totalTypes = #ordered
    local limit = #ordered
    if maxEntries ~= nil then
        limit = math.max(1, math.floor(tonumber(maxEntries or 1) or 1))
    end
    for index = 1, math.min(limit, #ordered) do
        local row = ordered[index]
        row.icon = inventoryItemTexture(row.sampleItem, row.fullType)
        row.sampleItem = nil
        table.insert(preview.entries, row)
    end
    return preview
end

function NPCFW_SafehouseStorage.Assign(container, roleId, playerObj)
    if not npcfwAssignPartySafehouseStorage then return false end
    if NPCFW_SafehouseStorage.RoleStringHas(roleId, "COOKING")
            and not NPCFW_SafehouseStorage.IsCookingContainer(container) then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CookingStationMustBeAStoveBarbecueOrFireplace"))
        return false
    end
    local ok, assigned = pcall(npcfwAssignPartySafehouseStorage, container, roleId)
    if ok and assigned then
        say(playerObj, NPCFW_SafehouseStorage.GetRoleLabels(roleId) .. getText("IGUI_NPCFW_SafehouseStorage_StorageAssigned"))
        if tostring(roleId or ""):find("FOOD", 1, true) then
            NPCFW_Gibberish.emitResident(
                getText("IGUI_NPCFW_SafehouseStorage_OrdersAssignedFoodStorage"), {})
        end
        if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
            NPCFW_FactionManagementUI.instance:refresh()
        end
        return true
    end
    say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_StorageMustBeAWorldContainerInsideTheSafehouse"))
    return false
end

function NPCFW_SafehouseStorage.ToggleRole(container, roleId, currentRoleString, playerObj)
    local target = NPCFW_SafehouseStorage.NormalizeRoleId(roleId)
    if target == "COOKING" and not NPCFW_SafehouseStorage.IsCookingContainer(container) then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CookingStationMustBeAStoveBarbecueOrFireplace"))
        return false
    end
    if currentRoleString == nil or tostring(currentRoleString) == "" then
        return NPCFW_SafehouseStorage.Assign(container, target, playerObj)
    end

    local roles = NPCFW_SafehouseStorage.ParseRoles(currentRoleString)
    local nextRoles = {}
    local removed = false
    for _, role in ipairs(roles) do
        if role == target then
            removed = true
        else
            table.insert(nextRoles, role)
        end
    end
    if not removed then
        if #nextRoles == 1 and nextRoles[1] == "GENERAL" and target ~= "GENERAL" then
            nextRoles = {}
        end
        table.insert(nextRoles, target)
    end

    local key = NPCFW_SafehouseStorage.GetContainerKey(container)
    if #nextRoles == 0 and key then
        return NPCFW_SafehouseStorage.Remove(key, playerObj)
    end
    return NPCFW_SafehouseStorage.Assign(container, NPCFW_SafehouseStorage.JoinRoles(nextRoles), playerObj)
end

function NPCFW_SafehouseStorage.ToggleAssignmentRole(key, roleId, playerObj)
    local summary = getSummary()
    local current = NPCFW_SafehouseStorage.GetAssignmentByKey(summary, key)
    if not current then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ThatStorageAssignmentNoLongerExists"))
        return false
    end

    local target = NPCFW_SafehouseStorage.NormalizeRoleId(roleId)
    if target == "COOKING" then
        local container = NPCFW_SafehouseStorage.ResolveAssignmentContainer(current)
        if not NPCFW_SafehouseStorage.IsCookingContainer(container) then
            say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CookingStationMustBeAStoveBarbecueOrFireplace"))
            return false
        end
    end

    local nextRoles = {}
    local removed = false
    for _, existing in ipairs(NPCFW_SafehouseStorage.ParseRoles(current.role)) do
        if existing == target then
            removed = true
        else
            table.insert(nextRoles, existing)
        end
    end
    if not removed then
        if #nextRoles == 1 and nextRoles[1] == "GENERAL" and target ~= "GENERAL" then
            nextRoles = {}
        end
        table.insert(nextRoles, target)
    elseif #nextRoles == 0 then
        table.insert(nextRoles, getText("IGUI_NPCFW_SafehouseStorage_General"))
    end

    return NPCFW_SafehouseStorage.SetRolesByKey(
        key, NPCFW_SafehouseStorage.JoinRoles(nextRoles), playerObj)
end

function NPCFW_SafehouseStorage.SetRolesByKey(key, roleString, playerObj)
    if not npcfwSetPartySafehouseStorageRoles or not key then return false end
    local ok, changed = pcall(
        npcfwSetPartySafehouseStorageRoles, tostring(key), tostring(roleString or "GENERAL"))
    if ok and changed then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_StorageAssignmentsUpdated"))
        if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
            NPCFW_FactionManagementUI.instance:refresh()
        end
        return true
    end
    say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CouldNotUpdateThisStorageAssignment"))
    return false
end

function NPCFW_SafehouseStorage.Remove(key, playerObj)
    if not npcfwRemovePartySafehouseStorage then return false end
    local ok, removed = pcall(npcfwRemovePartySafehouseStorage, key)
    if ok and removed then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_StorageAssignmentRemoved"))
        if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
            NPCFW_FactionManagementUI.instance:refresh()
        end
        return true
    end
    say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_NoStorageAssignmentToRemove"))
    return false
end

local function addDisabledOption(context, label, icon, tooltip)
    local option = context:addOption(label)
    option.notAvailable = true
    option.iconTexture = icon
    option.toolTip = ISToolTip:new()
    option.toolTip:initialise()
    option.toolTip.description = tooltip
    return option
end

local function isFoodSubRole(roleId)
    return tostring(roleId or ""):sub(1, 5) == "FOOD_"
end

local function isMaterialSubRole(roleId)
    return tostring(roleId or ""):sub(1, 10) == "MATERIALS_"
end

local function isToolSubRole(roleId)
    return tostring(roleId or ""):sub(1, 6) == "TOOLS_"
end

local function isArmoryRole(roleId)
    return roleId == "WEAPONS" or roleId == "WEAPONS_MELEE" or roleId == "WEAPONS_FIREARMS"
        or roleId == "AMMO" or roleId == "AMMO_MAGAZINES" or roleId == "WEAPONS_PARTS"
end

local function isEquipmentRole(roleId)
    return roleId == "CLOTHING" or roleId == "CLOTHING_PROTECTIVE"
        or roleId == "GEAR_BAGS"
end

function NPCFW_SafehouseStorage.GetItemFilterCatalog(container, currentKey)
    if not npcfwGetSafehouseStorageItemCatalog then return nil, nil end
    local key = currentKey
    if not key then
        key = NPCFW_SafehouseStorage.GetContainerKey(container)
    end
    if not key then return nil, nil end
    local ok, catalog = pcall(npcfwGetSafehouseStorageItemCatalog, tostring(key))
    if ok and catalog then return catalog, tostring(key) end
    return nil, tostring(key)
end

local function itemTypeList(catalog)
    local types = {}
    if catalog and catalog.available and catalog.items then
        local i = 1
        while catalog.items[i] do
            local row = catalog.items[i]
            if row and row.selected == true and row.fullType then
                table.insert(types, tostring(row.fullType))
            end
            i = i + 1
        end
    end
    return table.concat(types, ";")
end

function NPCFW_SafehouseStorage.ApplyItemFilter(key, itemTypes, playerObj)
    if not npcfwSetPartySafehouseStorageItems or not key then return false end
    local ok, changed = pcall(
        npcfwSetPartySafehouseStorageItems, tostring(key), tostring(itemTypes or ""), "ONLY")
    if not ok or not changed then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CouldNotUpdateTheCustomItemFilter"))
        return false
    end
    if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
        NPCFW_FactionManagementUI.instance:refresh()
    end
    local count = #NPCFW_SafehouseStorage.ParseItemTypes(itemTypes)
    if count == 0 then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CustomItemFilterCleared"))
    else
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CustomItemFilterUpdated") .. tostring(count) .. getText("IGUI_NPCFW_SafehouseStorage_ItemType")
            .. (count == 1 and ")" or getText("IGUI_NPCFW_SafehouseStorage_S")))
    end
    return true
end

function NPCFW_SafehouseStorage.SyncContainerName(container, name, playerObj)
    if not container then return false end
    local ok = pcall(function()
        local parent = container:getParent()
        if name == nil or name == "" then
            if parent and parent.getModData then
                parent:getModData()[container:getType() .. "_customContainerName"] = nil
                if parent.transmitModData then parent:transmitModData() end
            end
        else
            container:setCustomName(name)
        end
        local playerNum = 0
        pcall(function() playerNum = playerObj:getPlayerNum() end)
        local pdata = getPlayerData(playerNum)
        if pdata then
            if pdata.playerInventory then pdata.playerInventory:refreshBackpacks() end
            if pdata.lootInventory then pdata.lootInventory:refreshBackpacks() end
        end
    end)
    return ok
end

-- rename a container. blank clears it back to the role label.
function NPCFW_SafehouseStorage.ApplyName(key, name, playerObj, container)
    if not npcfwSetPartySafehouseStorageName or not key then return false end
    local cleaned = tostring(name or ""):gsub("^%s+", ""):gsub("%s+$", "")
    local ok, changed = pcall(npcfwSetPartySafehouseStorageName, tostring(key), cleaned)
    if not ok or not changed then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CouldNotRenameThisContainer"))
        return false
    end
    NPCFW_SafehouseStorage.SyncContainerName(container, cleaned, playerObj)
    if NPCFW_FactionManagementUI and NPCFW_FactionManagementUI.instance then
        NPCFW_FactionManagementUI.instance:refresh()
    end
    if cleaned == "" then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ContainerNameCleared"))
    else
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ContainerRenamedTo") .. cleaned .. "\".")
    end
    return true
end

-- small rename prompt. its own panel so the context menu can close first.
local renameDialog = nil

local function closeRenameDialog()
    if renameDialog then
        renameDialog:setVisible(false)
        renameDialog:removeFromUIManager()
        renameDialog = nil
    end
end

function NPCFW_SafehouseStorage.OpenRenameDialog(key, currentName, playerObj, container)
    if not npcfwSetPartySafehouseStorageName or not key then return false end
    closeRenameDialog()

    local width = 300
    local height = 110
    local panel = ISPanelJoypad:new(getCore():getScreenWidth() / 2 - width / 2,
        getCore():getScreenHeight() / 2 - height / 2, width, height)
    panel:initialise()
    panel:instantiate()
    panel:addToUIManager()
    panel:setAlwaysOnTop(true)
    panel.moveWithMouse = true
    panel.backgroundColor = { r = 0.08, g = 0.08, b = 0.08, a = 0.94 }
    panel.borderColor = { r = 0.35, g = 0.35, b = 0.35, a = 0.9 }
    panel.title = getText("IGUI_NPCFW_SafehouseStorage_NameThisContainer")

    local prefill = tostring(currentName or "")
    if prefill == "" and container then
        local ok, vanillaName = pcall(function() return container:getCustomName() end)
        if ok and vanillaName then prefill = tostring(vanillaName) end
    end

    local entry = ISTextEntryBox:new(prefill, 12, 38, width - 24, 24)
    entry:initialise()
    entry:instantiate()
    entry:setMaxTextLength(28)
    panel:addChild(entry)
    panel.entry = entry

    local function submit()
        local text = panel.entry and panel.entry:getText() or ""
        closeRenameDialog()
        NPCFW_SafehouseStorage.ApplyName(key, text, playerObj, container)
    end

    local save = ISButton:new(12, 70, 120, 26, getText("IGUI_NPCFW_SafehouseStorage_Save"), panel, submit)
    save:initialise()
    save:instantiate()
    panel:addChild(save)

    local cancel = ISButton:new(width - 132, 70, 120, 26, getText("IGUI_NPCFW_SafehouseStorage_Cancel"), panel, closeRenameDialog)
    cancel:initialise()
    cancel:instantiate()
    panel:addChild(cancel)

    panel.onKeyRelease = function(self, keyNum)
        if keyNum == Keyboard.KEY_RETURN or keyNum == Keyboard.KEY_NUMPADENTER then
            submit()
        elseif keyNum == Keyboard.KEY_ESCAPE then
            closeRenameDialog()
        end
    end

    renameDialog = panel
    entry:focus()
    return true
end

local itemFilterPanel = nil

local function closeItemFilterPanel()
    if itemFilterPanel then
        itemFilterPanel:setVisible(false)
        itemFilterPanel:removeFromUIManager()
        itemFilterPanel = nil
    end
end

local function itemTypeSet(list)
    local result = {}
    for _, value in ipairs(list or {}) do
        local normalized = tostring(value or ""):lower()
        if normalized ~= "" then result[normalized] = true end
    end
    return result
end

local function sameItemFilterSelection(a, b)
    for fullType in pairs(a) do
        if not b[fullType] then return false end
    end
    for fullType in pairs(b) do
        if not a[fullType] then return false end
    end
    return true
end

local function collectItemFilterTypes(catalog, selection, extraTypes)
    local types = {}
    local seen = {}
    local function add(fullType)
        local normalized = tostring(fullType or ""):lower()
        if normalized ~= "" and not seen[normalized] then
            seen[normalized] = true
            table.insert(types, tostring(fullType))
        end
    end
    if catalog and catalog.items then
        local i = 1
        while catalog.items[i] do
            local row = catalog.items[i]
            if row and row.fullType and selection[tostring(row.fullType)] == true then
                add(row.fullType)
            end
            i = i + 1
        end
    end
    for _, fullType in ipairs(extraTypes or {}) do
        if selection[tostring(fullType)] == true then add(fullType) end
    end
    return types
end

local function populateItemFilterPanel(panel, catalog, extraTypes)
    panel.itemList:clear()
    panel.itemList.itemheight = 30
    local offered = {}
    if catalog and catalog.available == true and catalog.items then
        local i = 1
        while catalog.items[i] do
            local row = catalog.items[i]
            if row and row.fullType then
                local fullType = tostring(row.fullType)
                local label = tostring(row.displayName or fullType)
                local count = tonumber(row.count) or 0
                if count > 1 then
                    label = label .. getText("IGUI_NPCFW_SafehouseStorage_X") .. tostring(count)
                end
                panel.itemList:addItem(label, {
                    fullType = fullType,
                    texture = itemTexture(fullType)
                        or NPCFW_SafehouseStorage.GetRoleIcon("GENERAL"),
                })
                offered[fullType:lower()] = true
            end
            i = i + 1
        end
    end
    for _, fullType in ipairs(extraTypes or {}) do
        local normalized = tostring(fullType or ""):lower()
        if normalized ~= "" and not offered[normalized] then
            offered[normalized] = true
            panel.itemList:addItem(shortItemType(fullType), {
                fullType = fullType,
                texture = itemTexture(fullType)
                    or NPCFW_SafehouseStorage.GetRoleIcon("GENERAL"),
            })
        end
    end
    if #panel.itemList.items == 0 then
        panel.itemList:addItem(getText("IGUI_NPCFW_FactionManagementUI_ThisContainerIsEmpty"), nil)
    end
end

local function refreshItemFilterCatalog(panel)
    local catalog = NPCFW_SafehouseStorage.GetItemFilterCatalog(nil, panel.key)
    if not catalog or catalog.available ~= true then
        if panel.playerObj and panel.playerObj.Say then
            panel.playerObj:Say(tostring(catalog and catalog.message
                or getText("IGUI_NPCFW_SafehouseStorage_ContainerIsNotCurrentlyLoaded")))
        end
        return false
    end
    panel.catalog = catalog
    return true
end

local function submitItemFilterPanel(panel)
    local catalog = panel.catalog or {}
    local types = collectItemFilterTypes(catalog, panel.selection or {}, panel.extraTypes)
    local current = itemTypeSet(NPCFW_SafehouseStorage.ParseItemTypes(catalog.itemTypes or ""))
    local changed = not sameItemFilterSelection(current, itemTypeSet(types))
    closeItemFilterPanel()
    if changed then
        NPCFW_SafehouseStorage.ApplyItemFilter(panel.key, table.concat(types, ";"), panel.playerObj)
    end
end

function NPCFW_SafehouseStorage.OpenItemFilterPanel(key, playerObj)
    if not key then return false end
    closeItemFilterPanel()

    local panel = {
        key = tostring(key),
        playerObj = playerObj,
        selection = {},
        extraTypes = {},
    }
    if not refreshItemFilterCatalog(panel) then return false end
    local listed = {}
    if panel.catalog.items then
        local i = 1
        while panel.catalog.items[i] do
            local row = panel.catalog.items[i]
            if row and row.fullType then
                listed[tostring(row.fullType):lower()] = true
                if row.selected == true then
                    panel.selection[tostring(row.fullType)] = true
                end
            end
            i = i + 1
        end
    end
    for _, fullType in ipairs(NPCFW_SafehouseStorage.ParseItemTypes(
            panel.catalog.itemTypes or "")) do
        if not listed[fullType:lower()] then
            table.insert(panel.extraTypes, fullType)
            panel.selection[fullType] = true
        end
    end

    local width = 420
    local height = 470
    local x = math.max(0, math.floor((getCore():getScreenWidth() - width) / 2))
    local y = math.max(0, math.floor((getCore():getScreenHeight() - height) / 2))
    local ui = ISPanelJoypad:new(x, y, width, height)
    ui:initialise()
    ui:instantiate()
    ui:setAlwaysOnTop(true)
    ui:setWantKeyEvents(true)
    ui.moveWithMouse = true
    ui.backgroundColor = { r = 0.06, g = 0.07, b = 0.09, a = 0.97 }
    ui.borderColor = { r = 0.35, g = 0.37, b = 0.40, a = 0.95 }
    ui.key = panel.key
    ui.playerObj = playerObj
    ui.catalog = panel.catalog
    ui.selection = panel.selection
    ui.extraTypes = panel.extraTypes
    ui.title = getText("IGUI_NPCFW_SafehouseStorage_CustomItemFilterPanelTitle")

    local pad = 12
    local buttonH = 26
    local headerH = 42
    local footerH = 42

    local list = ISScrollingListBox:new(pad, headerH, width - pad * 2,
        height - headerH - footerH - pad)
    list:initialise()
    list:instantiate()
    list.font = UIFont.Small
    list.fontHgt = getTextManager():getFontFromEnum(list.font):getLineHeight()
    list.itemheight = 30
    list.doDrawItem = function(selfList, ly, item, alt)
        if not item or not item.item then
            selfList:drawText(item and item.text or "", 14, ly + 6, 0.72, 0.74, 0.76, 1, selfList.font)
            return ly + selfList.itemheight
        end
        local data = item.item
        local selected = selfList.parent.selection[tostring(data.fullType)] == true
        if selfList.mouseoverselected == item.index and selfList:isMouseOver()
                and not selfList:isMouseOverScrollBar() then
            selfList:drawRect(0, ly, selfList:getWidth(), selfList.itemheight - 1,
                0.08, 1, 1, 1)
        end
        selfList:drawRectBorder(0, ly, selfList:getWidth(), selfList.itemheight,
            0.25, selfList.borderColor.r, selfList.borderColor.g, selfList.borderColor.b)
        local boxSize = 16
        local boxY = ly + math.floor((selfList.itemheight - boxSize) / 2)
        local boxX = 10
        selfList:drawRectBorder(boxX, boxY, boxSize, boxSize, 0.9, 0.55, 0.56, 0.58)
        if selected then
            selfList:drawRect(boxX + 3, boxY + 3, boxSize - 6, boxSize - 6,
                0.95, 0.42, 0.78, 0.42)
        end
        local textX = boxX + boxSize + 8
        if data.texture then
            local texSize = selfList.itemheight - 8
            selfList:drawTextureScaledAspect(data.texture, textX, ly + 4, texSize, texSize, 1, 1, 1, 1)
            textX = textX + texSize + 8
        end
        local textY = ly + math.floor((selfList.itemheight - selfList.fontHgt) / 2)
        selfList:drawText(item.text, textX, textY, 0.90, 0.90, 0.92, 1, selfList.font)
        return ly + selfList.itemheight
    end
    list:setOnMouseDownFunction(list, function(target, item)
        if not item or not item.fullType then return end
        local selection = target.parent.selection
        local fullType = tostring(item.fullType)
        if selection[fullType] then
            selection[fullType] = nil
        else
            selection[fullType] = true
        end
    end)
    ui:addChild(list)
    ui.itemList = list
    populateItemFilterPanel(ui, ui.catalog, ui.extraTypes)

    local function makeButton(bx, title, onClick)
        local b = ISButton:new(bx, height - footerH + 7, 92, buttonH, title, ui, onClick)
        b:initialise()
        b:instantiate()
        b.backgroundColor = { r = 0.16, g = 0.18, b = 0.22, a = 1 }
        b.backgroundColorMouseOver = { r = 0.28, g = 0.30, b = 0.36, a = 1 }
        b.textColor = { r = 0.92, g = 0.92, b = 0.94, a = 1 }
        b.borderColor = { r = 0.45, g = 0.47, b = 0.50, a = 1 }
        ui:addChild(b)
        return b
    end

    makeButton(pad, getText("IGUI_NPCFW_SafehouseStorage_SelectNone"), function(selfUi)
        selfUi.selection = {}
    end)
    makeButton(width - pad - 192, getText("IGUI_NPCFW_SafehouseStorage_Save"), submitItemFilterPanel)
    makeButton(width - pad - 92, getText("IGUI_NPCFW_SafehouseStorage_Cancel"), function()
        closeItemFilterPanel()
    end)

    ui.render = function(selfUi)
        ISPanelJoypad.render(selfUi)
        selfUi:drawText(selfUi.title, pad, 10, 0.95, 0.95, 0.97, 1, UIFont.Small)
        local count = 0
        for _ in pairs(selfUi.selection or {}) do count = count + 1 end
        local summary = tostring(count)
        local summaryW = getTextManager():MeasureStringX(UIFont.Small, summary)
        selfUi:drawText(summary, selfUi.width - pad - summaryW, 10, 0.55, 0.78, 0.55, 1, UIFont.Small)
        selfUi:drawRectBorder(pad, headerH - 4, selfUi.width - pad * 2, 1,
            0.5, 0.35, 0.37, 0.40)
    end

    ui.onKeyRelease = function(selfUi, keyNum)
        if keyNum == Keyboard.KEY_ESCAPE then
            closeItemFilterPanel()
        elseif keyNum == Keyboard.KEY_RETURN or keyNum == Keyboard.KEY_NUMPADENTER then
            submitItemFilterPanel(selfUi)
        end
    end

    ui:addToUIManager()
    itemFilterPanel = ui
    return true
end

local function openItemFilterToggle(container, key, row, playerObj)
    local catalog = NPCFW_SafehouseStorage.GetItemFilterCatalog(container, key)
    local types = {}
    if catalog and catalog.available and catalog.items then
        local i = 1
        while catalog.items[i] do
            local entry = catalog.items[i]
            local selected = entry and entry.selected == true
            if entry and row and tostring(entry.fullType) == tostring(row.fullType) then
                selected = not selected
            end
            if selected and entry and entry.fullType then
                table.insert(types, tostring(entry.fullType))
            end
            i = i + 1
        end
    end
    if NPCFW_SafehouseStorage.ApplyItemFilter(key, table.concat(types, ";"), playerObj) then
        NPCFW_SafehouseStorage.OpenItemFilterMenu(container, playerObj)
    end
end

local function populateItemFilterMenu(menu, container, key, catalog, playerObj)
    local lastRow = nil
    local i = 1
    while catalog.items and catalog.items[i] do
        local row = catalog.items[i]
        local label = tostring(row.displayName or row.fullType)
        local count = tonumber(row.count) or 0
        if count > 1 then label = label .. getText("IGUI_NPCFW_SafehouseStorage_X") .. tostring(count) end
        local option = menu:addOption(label, container, function()
            openItemFilterToggle(container, key, row, playerObj)
        end)
        option.checkMark = row.selected == true
        option.iconTexture = itemTexture(tostring(row.fullType))
            or NPCFW_SafehouseStorage.GetRoleIcon("GENERAL")
        lastRow = option
        i = i + 1
    end
    if not lastRow then
        local empty = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_NoItemsInThisContainer"))
        empty.notAvailable = true
    end
    local hasFilter = tostring(catalog.itemTypes or ""):gsub("%s", "") ~= ""
    if hasFilter then
        local clear = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_DisableCustomFilter"), container, function()
            if NPCFW_SafehouseStorage.ApplyItemFilter(key, "", playerObj) then
                NPCFW_SafehouseStorage.OpenItemFilterMenu(container, playerObj)
            end
        end)
        clear.iconTexture = NPCFW_SafehouseStorage.GetRoleIcon("GENERAL")
    end
end

function NPCFW_SafehouseStorage.OpenItemFilterMenu(container, playerObj)
    if not container then return false end
    local key = NPCFW_SafehouseStorage.GetContainerKey(container)
    if not key then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ThisContainerCannotBeAssigned"))
        return false
    end

    local catalog = NPCFW_SafehouseStorage.GetItemFilterCatalog(container, key)
    if not catalog or catalog.available ~= true then
        if not npcfwAssignPartySafehouseStorage then
            say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_CustomItemAssignmentIsUnavailable"))
            return false
        end
        local ok, assigned = pcall(npcfwAssignPartySafehouseStorage, container, "GENERAL")
        if not ok or not assigned then
            say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ContainerMustBeInsideTheClaimedSafehouse"))
            return false
        end
        catalog = NPCFW_SafehouseStorage.GetItemFilterCatalog(container, key)
    end
    if not catalog or catalog.available ~= true then
        say(playerObj, tostring(catalog and catalog.message or getText("IGUI_NPCFW_SafehouseStorage_ContainerIsNotCurrentlyLoaded")))
        return false
    end

    local playerNum = 0
    pcall(function() playerNum = playerObj:getPlayerNum() end)
    local context = ISContextMenu.get(playerNum, getMouseX(), getMouseY())
    populateItemFilterMenu(context, container, key, catalog, playerObj)
    return true
end

local function addStorageRoleOption(menu, role, container, current, playerObj)
    local roleId = role.id
    local option = menu:addOption(role.label, container, function(targetContainer)
        NPCFW_SafehouseStorage.ToggleRole(targetContainer, roleId, current and current.role or nil, playerObj)
    end)
    option.iconTexture = type(role.icon) == "table" and role.icon[1] or role.icon
    option.checkMark = current and NPCFW_SafehouseStorage.RoleStringHas(current.role, roleId)
    if roleId == "COOKING" and not NPCFW_SafehouseStorage.IsCookingContainer(container) then
        option.notAvailable = true
        option.toolTip = ISToolTip:new()
        option.toolTip:initialise()
        option.toolTip.description = getText("IGUI_NPCFW_SafehouseStorage_CookingStationMustBeAStoveBarbecueOrFireplace")
    end
    return option
end

local function populateStorageRoleMenu(menu, container, current, playerObj, includeClear)
    local generalIcon = NPCFW_SafehouseStorage.GetRoleIcon("GENERAL")
    local hasItemFilter = current and NPCFW_SafehouseStorage.RoleHasItemFilter(current)

    local customOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_CustomItemAssignment"), container, function(targetContainer)
        NPCFW_SafehouseStorage.OpenItemFilterMenu(targetContainer, playerObj)
    end)
    customOption.iconTexture = generalIcon
    customOption.checkMark = hasItemFilter == true
    customOption.toolTip = ISToolTip:new()
    customOption.toolTip:initialise()
    customOption.toolTip.description =
        getText("IGUI_NPCFW_SafehouseStorage_PickSpecificItemTypesFromInsideThisContainer")
        .. getText("IGUI_NPCFW_SafehouseStorage_OnlyTheTickedTypesMayBeStoredHere")

    if current and current.key then
        local renameOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_RenameContainer"), container, function()
            NPCFW_SafehouseStorage.OpenRenameDialog(
                current.key, current.name, playerObj, container)
        end)
        renameOption.iconTexture = generalIcon
        renameOption.toolTip = ISToolTip:new()
        renameOption.toolTip:initialise()
        renameOption.toolTip.description =
            getText("IGUI_NPCFW_SafehouseStorage_TypeANameForThisContainerLeaveItBlankToGoBack")
            .. getText("IGUI_NPCFW_SafehouseStorage_ToTheRoleLabel")
    end

    local customSeparator = menu:addOption(" ")
    customSeparator.notAvailable = true

    if includeClear and current then
        local removeOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_ClearStorageRoles"), current.key, function(removeKey)
            NPCFW_SafehouseStorage.Remove(removeKey, playerObj)
        end)
        removeOption.iconTexture = generalIcon
        local separator = menu:addOption(" ")
        separator.notAvailable = true
    end

    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if role.id == "GENERAL" then
            -- a pure custom filter is not a loot dump, so only tick GENERAL when no item
            -- filter owns this container.
            local option = addStorageRoleOption(menu, role, container, current, playerObj)
            if hasItemFilter then option.checkMark = false end
        end
    end

    local foodRole = NPCFW_SafehouseStorage.GetRole("FOOD_GENERAL")
    local foodOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_Food"))
    foodOption.iconTexture = type(foodRole.icon) == "table" and foodRole.icon[1] or foodRole.icon
    foodOption.checkMark = current
        and (NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_GENERAL")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_READY")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_COOKED")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_FRESH")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_PANTRY")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_DRINKS")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "FOOD_ALCOHOL"))
    local foodMenu = ISContextMenu:getNew(menu)
    menu:addSubMenu(foodOption, foodMenu)
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if isFoodSubRole(role.id) then
            addStorageRoleOption(foodMenu, role, container, current, playerObj)
        end
    end

    local materialRole = NPCFW_SafehouseStorage.GetRole("MATERIALS_GENERAL")
    local materialOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_Materials"))
    materialOption.iconTexture = type(materialRole.icon) == "table"
        and materialRole.icon[1] or materialRole.icon
    materialOption.checkMark = current
        and (NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_GENERAL")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_WOOD")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_FASTENERS")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_METAL")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_ELECTRICAL")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_TEXTILE")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_ADHESIVE")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_MASONRY")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_PAINT")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "MATERIALS_FUEL"))
    local materialMenu = ISContextMenu:getNew(menu)
    menu:addSubMenu(materialOption, materialMenu)
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if isMaterialSubRole(role.id) then
            addStorageRoleOption(materialMenu, role, container, current, playerObj)
        end
    end

    local toolRole = NPCFW_SafehouseStorage.GetRole("TOOLS_GENERAL")
    local toolOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_Tools"))
    toolOption.iconTexture = type(toolRole.icon) == "table" and toolRole.icon[1] or toolRole.icon
    toolOption.checkMark = current
        and (NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_GENERAL")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_BUILDING")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_MECHANICS")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_METALWORK")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_FARMING")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_COOKING")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "TOOLS_TAILORING"))
    local toolMenu = ISContextMenu:getNew(menu)
    menu:addSubMenu(toolOption, toolMenu)
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if isToolSubRole(role.id) then
            addStorageRoleOption(toolMenu, role, container, current, playerObj)
        end
    end

    local armoryOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_Armory"))
    armoryOption.iconTexture = NPCFW_SafehouseStorage.GetRoleIcon("WEAPONS")
    armoryOption.checkMark = current
        and (NPCFW_SafehouseStorage.RoleStringHas(current.role, "WEAPONS")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "WEAPONS_MELEE")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "WEAPONS_FIREARMS")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "AMMO")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "AMMO_MAGAZINES")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "WEAPONS_PARTS"))
    local armoryMenu = ISContextMenu:getNew(menu)
    menu:addSubMenu(armoryOption, armoryMenu)
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if isArmoryRole(role.id) then
            addStorageRoleOption(armoryMenu, role, container, current, playerObj)
        end
    end

    local equipmentOption = menu:addOption(getText("IGUI_NPCFW_SafehouseStorage_ClothingAndGear"))
    equipmentOption.iconTexture = NPCFW_SafehouseStorage.GetRoleIcon("CLOTHING")
    equipmentOption.checkMark = current
        and (NPCFW_SafehouseStorage.RoleStringHas(current.role, "CLOTHING")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "CLOTHING_PROTECTIVE")
            or NPCFW_SafehouseStorage.RoleStringHas(current.role, "GEAR_BAGS"))
    local equipmentMenu = ISContextMenu:getNew(menu)
    menu:addSubMenu(equipmentOption, equipmentMenu)
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if isEquipmentRole(role.id) then
            addStorageRoleOption(equipmentMenu, role, container, current, playerObj)
        end
    end

    local extraMenus = {}
    for _, role in ipairs(NPCFW_SafehouseStorage.Roles) do
        if role.group then
            local entry = extraMenus[role.group]
            if not entry then
                local option = menu:addOption(role.group)
                option.iconTexture = type(role.icon) == "table" and role.icon[1] or role.icon
                local subMenu = ISContextMenu:getNew(menu)
                menu:addSubMenu(option, subMenu)
                entry = { option = option, menu = subMenu }
                extraMenus[role.group] = entry
            end
            if current and NPCFW_SafehouseStorage.RoleStringHas(current.role, role.id) then
                entry.option.checkMark = true
            end
            addStorageRoleOption(entry.menu, role, container, current, playerObj)
        elseif role.id ~= "GENERAL"
                and not isFoodSubRole(role.id)
                and not isMaterialSubRole(role.id)
                and not isToolSubRole(role.id)
                and not isArmoryRole(role.id)
                and not isEquipmentRole(role.id) then
            addStorageRoleOption(menu, role, container, current, playerObj)
        end
    end
end

function NPCFW_SafehouseStorage.OpenAssignmentRoleMenu(key, playerObj)
    local summary = getSummary()
    local current = NPCFW_SafehouseStorage.GetAssignmentByKey(summary, key)
    local container = NPCFW_SafehouseStorage.ResolveAssignmentContainer(current)
    if not current or not container then
        say(playerObj, getText("IGUI_NPCFW_SafehouseStorage_ThatAssignedContainerIsNotCurrentlyLoaded"))
        return false
    end
    local playerNum = 0
    pcall(function() playerNum = playerObj:getPlayerNum() end)
    local context = ISContextMenu.get(playerNum, getMouseX(), getMouseY())
    populateStorageRoleMenu(context, container, current, playerObj, true)
    return true
end

function NPCFW_SafehouseStorage.AddLootContainerOptions(button)
    local container = button and button.inventory
    if not NPCFW_SafehouseStorage.IsWorldStorageCandidate(container) then return end

    local page = button.parent and button.parent.parent
    if not page or page.onCharacter then return end

    local playerObj = getSpecificPlayer(page.player)
    local key, x, y = NPCFW_SafehouseStorage.GetContainerKey(container)
    local summary = getSummary()
    -- vanilla already built this menu and added actions like Rename Container.
    local context = getPlayerContextMenu(page.player)
    local generalIcon = NPCFW_SafehouseStorage.GetRoleIcon("GENERAL")

    if not summary or summary.hasSafehouse ~= true then
        addDisabledOption(context, getText("IGUI_NPCFW_SafehouseStorage_AssignSafehouseStorage"), generalIcon, getText("IGUI_NPCFW_SafehouseStorage_ClaimASafehouseAreaFirst"))
        return
    end

    if not NPCFW_SafehouseStorage.IsInsideSafehouse(summary, x, y) then
        addDisabledOption(context, getText("IGUI_NPCFW_SafehouseStorage_AssignSafehouseStorage"), generalIcon, getText("IGUI_NPCFW_SafehouseStorage_ContainerMustBeInsideTheClaimedSafehouse"))
        return
    end

    local root = context:addOption(getText("IGUI_NPCFW_SafehouseStorage_AssignSafehouseStorage"))
    root.iconTexture = generalIcon
    local subMenu = ISContextMenu:getNew(context)
    context:addSubMenu(root, subMenu)

    local current = NPCFW_SafehouseStorage.GetAssignmentByKey(summary, key)
    populateStorageRoleMenu(subMenu, container, current, playerObj, true)
end

if ISInventoryPage and not ISInventoryPage.NPCFW_StorageAssignmentHooked then
    ISInventoryPage.NPCFW_StorageAssignmentHooked = true
    ISInventoryPage.NPCFW_OriginalOnBackpackRightMouseDown = ISInventoryPage.onBackpackRightMouseDown

    function ISInventoryPage:onBackpackRightMouseDown(x, y)
        ISInventoryPage.NPCFW_OriginalOnBackpackRightMouseDown(self, x, y)
        NPCFW_SafehouseStorage.AddLootContainerOptions(self)
    end
end

function NPCFW_SafehouseStorage.CloseEditorPopups()
    closeRenameDialog()
    closeItemFilterPanel()
end
