NPCFW_DriveOrders = NPCFW_DriveOrders or {}

local function isNPCFW(obj)
    if not obj then return false end
    if npcfwIsNPC then
        return npcfwIsNPC(obj) == true
    end
    if obj.isNpc and obj:isNpc() and obj.setOrderFollow then
        return true
    end
    return false
end

local function isAIControlledOriginal(character)
    if not character then return false end
    if not (npcfwIsPossessing and npcfwIsPossessing() and npcfwGetOriginalPlayer) then return false end

    local ok, original = pcall(function() return npcfwGetOriginalPlayer() end)
    return ok and original ~= nil and character == original
end

function NPCFW_DriveOrders.isPartyDriver(character)
    return isNPCFW(character) or isAIControlledOriginal(character)
end

function NPCFW_DriveOrders.getPartyDriverForPassenger(player)
    if not player or not player.getVehicle then return nil, nil end

    local okVehicle, vehicle = pcall(function() return player:getVehicle() end)
    if not okVehicle or not vehicle then return nil, nil end

    local okDriver, driver = pcall(function() return vehicle:getDriver() end)
    if not okDriver or not driver or driver == player then return nil, nil end
    if not NPCFW_DriveOrders.isPartyDriver(driver) then return nil, nil end

    return driver, vehicle
end

function NPCFW_DriveOrders.orderDriveTo(player, driver, x, y, z)
    if not player or not driver or not x or not y or not npcfwOrderDriveTo then return false end

    local ok, accepted = pcall(function()
        return npcfwOrderDriveTo(driver, x, y, z or 0)
    end)

    if ok and accepted then
        if player.Say then player:Say(getText("IGUI_NPCFW_DriveOrders_DriveThere")) end
        return true
    end

    if player.Say then player:Say(getText("IGUI_NPCFW_DriveOrders_ICanTDriveThere")) end
    return false
end

local function driverVehicle(character)
    if not character or not character.getVehicle then return nil end
    local ok, vehicle = pcall(function() return character:getVehicle() end)
    if not ok or not vehicle then return nil end
    local okDriver, isDriver = pcall(function()
        return vehicle:isDriver(character)
    end)
    return okDriver and isDriver and vehicle or nil
end

local function characterName(character)
    if not character then return "NPC" end
    local ok, name = pcall(function() return character:getUsername() end)
    return ok and name and name ~= "" and name or "NPC"
end

function NPCFW_DriveOrders.addVehicleFollowOption(context, player, follower)
    if not context or not player or not follower or player == follower then return false end
    if not (npcfwCanOrderFollowVehicle and npcfwOrderFollowVehicle
            and npcfwIsFollowingVehicle and npcfwStopDriving) then
        return false
    end
    if not NPCFW_DriveOrders.isPartyDriver(follower) then return false end

    local okParty, activeParty = pcall(function()
        return isAIControlledOriginal(follower)
            or (npcfwIsActivePartyMember and npcfwIsActivePartyMember(follower))
    end)
    if not okParty or not activeParty then return false end

    local leaderVehicle = driverVehicle(player)
    if not leaderVehicle then return false end
    local okEligible, eligible = pcall(function()
        return npcfwCanOrderFollowVehicle(follower, player)
    end)
    if not okEligible or not eligible then return false end

    local okFollowing, followsLeader = pcall(function()
        return npcfwIsFollowingVehicle(follower, player)
    end)
    local followerName = characterName(follower)
    if okFollowing and followsLeader then
        context:addOption(getText("IGUI_NPCFW_DriveOrders_StopFollowing") .. followerName, follower, function(driver)
            npcfwStopDriving(driver)
        end)
        return true
    end

    local label = isNPCFW(player)
        and (getText("IGUI_NPCFW_DriveOrders_Follow") .. characterName(player) .. ": " .. followerName)
        or (getText("IGUI_NPCFW_DriveOrders_FollowMe_2") .. followerName)
    context:addOption(label, player, function(leader, driver)
        local ok, accepted = pcall(function()
            return npcfwOrderFollowVehicle(driver, leader)
        end)
        if ok and accepted then
            if leader.Say then leader:Say(getText("IGUI_NPCFW_DriveOrders_FollowMe")) end
        elseif leader.Say then
            leader:Say(getText("IGUI_NPCFW_DriveOrders_ICanTGetThatVehicleToFollow"))
        end
    end, follower)
    return true
end

function NPCFW_DriveOrders.addMapDriveOption(context, player, worldX, worldY, worldZ)
    if not context or not player or not worldX or not worldY or not npcfwOrderDriveTo then return false end

    local driver = NPCFW_DriveOrders.getPartyDriverForPassenger(player)
    if not driver then return false end

    context:addOption(getText("IGUI_NPCFW_DriveOrders_DriveHere"), player, function(playerObj)
        NPCFW_DriveOrders.orderDriveTo(playerObj, driver, worldX, worldY, worldZ or 0)
    end)
    return true
end
