-- Run from the repository root with Lua 5.1.
function require() end
ISPanel = { derive = function() return {} end }
NPCFW_UIScale = { partyPx = tonumber, px = tonumber }
Events = setmetatable({}, {__index = function() return {Add = function() end} end})
dofile(arg[1] or "42/media/lua/client/ISUI/NPCFW_PartyUI.lua")
local ui = NPCFW_PartyUI
local first, second = {dead=true}, {}
local active = first
for _, actor in ipairs({first, second}) do
    function actor:isDead() return self.dead end
    function actor:isAlive() return not self.dead end
end
function getSpecificPlayer() return active end
function npcfwGetPartyMemberIds() return {1} end
function npcfwGetNPC() return second end
function npcfwIsActivePartyMember() return true end
function npcfwTransferControl(npc) active = npc return true end
local function panel()
    return {setVisible = function() end, removeFromUIManager = function(self) self.removed = true end}
end
local panels = {}
ISPostDeathUI = {instance = panels}
ui.OnPlayerDeath(first)
assert(active == second)
local stale = panel()
panels[0] = stale
ui.OnTickSuppressDeath()
assert(stale.removed, "first death panel still present")
second.dead = true
ui.OnPlayerDeath(second)
local final = panel()
panels[0] = final
MainScreen = {instance = {isVisible = function() return true end, setVisible = function(self) self.hidden = true end}}
for i = 1, 121 do ui.OnTickSuppressDeath() end
assert(panels[0] == final and not final.removed and not MainScreen.instance.hidden, "last death UI lost")

-- Java can transfer control before the Lua death callback runs.
local screen = {char = first}
function getPlayerData() return {characterInfo = {charScreen = screen}} end
function NPCFW_RebindUI() screen.char = active end
second.dead = false
panels[0], panels[1] = panel(), panel()
ui.OnTickSuppressDeath()
assert(not panels[0] and not panels[1].removed, "wrong slot cleared")
for _, reason in ipairs({"dead", "switched", "expired"}) do
    screen.char, active, second.dead = first, second, false
    panels[0] = nil
    ui.OnTickSuppressDeath()
    if reason == "dead" then second.dead = true
    elseif reason == "switched" then active = {isDead = function() return false end}
    else for i = 1, 121 do ui.OnTickSuppressDeath() end end
    panels[0] = panel()
    ui.OnTickSuppressDeath()
    assert(panels[0] and not panels[0].removed and not MainScreen.instance.hidden, reason)
end
print("PASS S08 delayed UI, rapid death, rebind, slot isolation, switch and timeout")
