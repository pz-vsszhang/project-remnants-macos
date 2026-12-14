-- Small, non-queued animation bridge for Java-owned paired conversations.
-- The social coordinator owns duration, interruption, movement and pairing;
-- Lua only asks the vanilla emote state to play a restrained gesture.

local SOCIAL_GESTURES = {
    wavehi = true,
    yes = true,
    no = true,
    shrug = true,
    undecided = true,
    thankyou = true,
    thumbsup = true,
    thumbsdown = true,
    stop = true,
    wavebye = true,
}

function NPCFW_playSocialGesture(character, gesture)
    if not character or not SOCIAL_GESTURES[gesture] then return false end
    local alive, dead = pcall(function() return character:isDead() end)
    if not alive or dead then return false end

    local readingWorked, current = pcall(function()
        return character:getVariableString("emote")
    end)
    if readingWorked and current and current ~= "" then return false end

    local played = pcall(function() character:playEmote(gesture) end)
    return played == true
end

function NPCFW_clearSocialGesture(character)
    if not character then return false end
    local cleared = pcall(function()
        character:clearVariable("emote")
    end)
    return cleared == true
end
