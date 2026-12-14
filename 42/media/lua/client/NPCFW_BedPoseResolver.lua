NPCFW_BedPoseResolver = NPCFW_BedPoseResolver or {}

local Resolver = NPCFW_BedPoseResolver

local function gridCoordinates(value)
    if not value or value == "" then return nil, nil end
    local east, south = string.match(value, "^([^,]+),([^,]+)$")
    if east then return east, south end

    -- B42 shortens a one-row grid from "x,0" to just "x".
    local only = string.match(value, "^([^,]+)$")
    return only, only and "0" or nil
end

local function familyOf(object)
    local texture = object and object:getTextureName() or nil
    return texture and string.match(texture, "^([a-z0-9_]+)_[0-9]+$") or nil
end

local function configuration(object)
    local properties = object and object:getProperties() or nil
    if not properties then return nil, nil, nil, nil end
    local rawGrid = properties:get("SpriteGridPos")
    local east, south = gridCoordinates(rawGrid)
    return properties:get("Facing"), east, south
end

local function samePart(object, family, expectedEast, expectedSouth)
    if not object or familyOf(object) ~= family then return false end
    local properties = object:getProperties()
    if not properties or not properties:has(IsoFlagType.bed) then return false end
    local east, south = gridCoordinates(properties:get("SpriteGridPos"))
    return east == tostring(expectedEast) and south == tostring(expectedSouth)
end

local function linkedPart(object, dx, dy, expectedEast, expectedSouth)
    local square = object and object:getSquare() or nil
    if not square then return false end
    local neighbor = getCell():getGridSquare(
        square:getX() + dx, square:getY() + dy, square:getZ())
    if not neighbor then return false end

    local family = familyOf(object)
    local objects = neighbor:getObjects()
    for index = 0, objects:size() - 1 do
        if samePart(objects:get(index), family, expectedEast, expectedSouth) then
            return true
        end
    end
    return false
end

-- Resolve the body axis from the actual connected footprint. Facing chooses
-- the length axis; neighboring grid parts choose which way the body extends.
local function bodyDirection(object, facing, eastText, southText)
    local east = tonumber(eastText)
    local south = tonumber(southText)
    if not east or not south then return nil end

    if facing == "E" or facing == "W" then
        if linkedPart(object, 1, 0, east + 1, south) then
            return IsoDirections.E
        end
        if linkedPart(object, -1, 0, east - 1, south) then
            return IsoDirections.W
        end
        return south == 0 and IsoDirections.S or IsoDirections.N
    end

    if facing == "N" or facing == "S" then
        if linkedPart(object, 0, 1, east, south + 1) then
            return IsoDirections.S
        end
        if linkedPart(object, 0, -1, east, south - 1) then
            return IsoDirections.N
        end
        return east == 0 and IsoDirections.E or IsoDirections.W
    end
    return nil
end

-- Native seating provides the anchor. These small corrections align the
-- vanilla sleeping clip to the layouts characterized in B42.
local function resolveOffset(
        character, family, direction, eastText, southText)
    local sitDirection = character and character:getSitOnFurnitureDirection()
    local sit = sitDirection and sitDirection:name() or nil
    local lie = direction and direction:name() or nil
    local east = tonumber(eastText)
    local south = tonumber(southText)

    if family and string.match(family, "^furniture_bedding_") then
        if sit == "N" and south == 0 and (lie == "E" or lie == "W") then
            local lengthInset = lie == "E" and 0.4 or 0.3
            return 0.2, lengthInset
        end
        if sit == "E" and east == 0
                and ((lie == "S" and south == 0)
                    or (lie == "N" and south == 1)) then
            return 0, 0
        end
    end

    if family == "furniture_seating_indoor_02"
            and sit == "E" and lie == "S" and east == 0 and south == 0 then
        return 0, 0
    end
    return 0, 0
end

function Resolver.resolve(character, object)
    local facing, east, south = configuration(object)
    if not facing or not east or not south then return nil end

    local direction = bodyDirection(object, facing, east, south)
    if not direction then return nil end
    local family = familyOf(object)
    local offsetX, offsetY = resolveOffset(
        character, family, direction, east, south)
    return {
        direction = direction,
        offsetX = offsetX,
        offsetY = offsetY,
    }
end
