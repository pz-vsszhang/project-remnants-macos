require "NPCFW_SafehouseSelection"
require "ISUI/ISTickBox"
require "ISUI/ISButton"

NPCFW_Haul = {}
local selection = NPCFW_SafehouseSelection
local groups = {"weapon","ammo","food","drink","medical","clothing","tool","material","other","body"}
local session, progress
local function msg(key) return getText("IGUI_Haul_" .. key) end
local function call(s, op, data)
    return npcfwPartyHaul(s.npc, op, data or {})
end

local function clear(s)
    if s.panel then s.panel:removeFromUIManager() end
    if s.draft then call(s, "cancel") end
    session = nil
end

local function pick(s, step)
    s.step, s.anchor = step, nil
    s.player:Say(msg(step))
end

local function describe(e)
    return (e.label or (e.type and getTextOrNull("IGUI_ContainerTitle_" .. e.type)) or e.type or msg(e.kind or "floor")) .. " (" .. e.x1 .. "," .. e.y1 .. "," .. e.z .. ") "
        .. (e.x2-e.x1+1) .. "x" .. (e.y2-e.y1+1)
end

local function summary(info)
    return msg("delivered") .. " " .. info.delivered .. "/" .. info.total
        .. "    " .. msg("cargo") .. " " .. info.cargo .. "    " .. msg("trips") .. " " .. info.trips
        .. "    " .. msg("skipped") .. " " .. info.skipped
end

local function closeProgress()
    if progress then progress:removeFromUIManager(); progress = nil end
end

local function showProgress(s)
    closeProgress()
    local row = getTextManager():getFontHeight(UIFont.Small)+8
    local panel = ISPanel:new(32,math.floor(getCore():getScreenHeight()/3),510,row*5+16)
    panel:initialise()
    panel.moveWithMouse = true
    local close = ISButton:new(472,5,30,row,"X",panel,closeProgress)
    close:initialise()
    panel:addChild(close)
    local info, nextUpdate = nil, 0
    panel.render = function(self)
        -- The game clears cached Lua tables before the final UI render on exit.
        if not getSpecificPlayer(0) or (info and not info.state) then return end
        local now = getTimestampMs()
        if now >= nextUpdate then
            nextUpdate = now + 300
            info = call(s,"status")
            if type(info) ~= "table" or not info.state or info.total == 0 then closeProgress(); return end
        end
        self:drawText(msg("title") .. " - " .. tostring(s.npc:getDisplayName() or ""),12,6,1,1,1,1,UIFont.Small)
        self:drawText(msg(info.state),12,row+6,1,0.85,0.5,1,UIFont.Small)
        self:drawText(summary(info),12,2*row+6,1,1,1,1,UIFont.Small)
        self:drawText(describe(info.source),12,3*row+6,0.5,1,0.6,1,UIFont.Small)
        self:drawText("-> " .. describe(info.dest),12,4*row+6,0.6,0.8,1,1,UIFont.Small)
    end
    progress = panel
    panel:addToUIManager()
    panel:bringToTop()
end

local function preview(s, info)
    local row = math.max(26, getTextManager():getFontHeight(UIFont.Small)+8)
    local width, height = 540, row*(#groups+6)
    local panel = ISPanel:new((getCore():getScreenWidth()-width)/2,
        (getCore():getScreenHeight()-height)/2, width, height)
    panel:initialise()
    s.panel = panel
    local list = ISTickBox:new(16,row*3,width-32,16,"",panel,nil)
    list:initialise()
    panel:addChild(list)
    for i,k in ipairs(groups) do
        local n = info[k] or 0
        if k == "body" and s.dest.box then
            list:addOption(msg("bodyFloor") .. " (" .. n .. ")")
            list:disableOption(msg("bodyFloor") .. " (" .. n .. ")",true)
        else
            list:addOption(msg(k) .. "   " .. n .. "   /   " .. string.format("%.2f",info[k.."Weight"] or 0))
            list:setSelected(i,n>0)
        end
    end
    height = 6*row + list:getHeight()
    panel:setHeight(height)
    panel:setY((getCore():getScreenHeight()-height)/2)
    local function selected()
        local filters, count, weight = {}, 0, 0
        for i,k in ipairs(groups) do
            if list:isSelected(i) then
                filters[k] = true
                count = count + (info[k] or 0)
                weight = weight + (info[k.."Weight"] or 0)
            end
        end
        return filters, count, weight
    end
    panel.render = function(self)
        self:drawText(msg("title"),16,4,1,1,1,1,UIFont.Medium)
        self:drawText(describe(s.source),16,row,0.5,1,0.6,1,UIFont.Small)
        self:drawText("-> " .. describe(s.dest),16,row*2,0.6,0.8,1,1,UIFont.Small)
        local _, count, weight = selected()
        self:drawText(msg("summary") .. " " .. count .. " / " .. string.format("%.2f",weight),
            16,height-row*3,1,1,1,1,UIFont.Small)
    end
    local function button(x,key,fn)
        local b = ISButton:new(x,height-row*2,145,row+2,msg(key),panel,fn)
        b:initialise()
        panel:addChild(b)
    end
    local snapshot = NPCFW_PartyCommands.ResolveTargets()
    local function begin(team)
        local filters, count = selected()
        if count == 0 then s.player:Say(msg("empty")); return end
        if team then filters.crew = NPCFW_PartyCommands.Revalidate(snapshot) end
        local reply = call(s,"begin",filters)
        if reply ~= "accepted" then s.player:Say(msg(reply)); return end
        s.draft = false
        clear(s)
        showProgress(s)
    end
    button(16,"begin",function() begin(false) end)
    for _,member in ipairs(snapshot.members) do
        if member.character ~= s.npc then
            button((width-145)/2,"team",function() begin(true) end)
            break
        end
    end
    button(width-161,"cancel",function() clear(s) end)
    panel:addToUIManager()
    panel:bringToTop()
end

local function scanned(s,reply)
    if reply == "scan" then
        s.draft, s.step = true, "scan"
    elseif type(reply) == "table" then
        s.draft, s.step = true, "preview"
        preview(s,reply)
    else
        s.player:Say(msg(reply))
        clear(s)
    end
end

local function choose(s,e)
    if session ~= s then return end
    s.anchor = nil
    local reply = call(s,"validate",e)
    if reply ~= "accepted" then s.player:Say(msg(reply)); return end
    if s.step == "source" then
        s.source = e
        pick(s,"dest")
    elseif s.change then
        reply = call(s,"change",e)
        if reply == "accepted" then clear(s) else s.player:Say(msg(reply)) end
    else
        s.dest = e
        scanned(s,call(s,"preview",s))
    end
end

local function start(s,change)
    if session then clear(session) end
    session = s
    s.change = change
    if change then call(s,"pause") end
    pick(s,change and "dest" or "source")
end

function NPCFW_Haul.menu(context,player,npc)
    if not npcfwPartyHaul or not npcfwIsActivePartyMember(npc) then return end
    local s = {player=player,npc=npc}
    local info = call(s,"status")
    if info == "changed" then
        context:addOption(msg("changed"),s,nil).notAvailable = true
        context:addOption(msg("cancel"),s,function(t) call(t,"cancel") end)
        return
    end
    if type(info) ~= "table" or info.total == 0 then
        context:addOption(msg("title"),s,start,false)
        return
    end
    context:addOption(msg("progress") .. " - " .. info.delivered .. "/" .. info.total,s,showProgress)
    if info.paused then context:addOption(msg(info.state),s,nil).notAvailable = true end
    local function control(t,op)
        local reply = call(t,op)
        if reply == "accepted" then showProgress(t)
        elseif reply ~= "paused" then t.player:Say(msg(reply)) end
    end
    local op = info.paused and "resume" or "pause"
    context:addOption(msg(op),s,control,op)
    if info.state ~= "saved" then context:addOption(msg("change"),s,start,true) end
    context:addOption(msg("cancel"),s,control,"cancel")
end

local function picking(s)
    return s and (s.step == "source" or s.step == "dest")
end

function NPCFW_Haul.containers(context,player,sq)
    local s = session
    if not picking(s) or s.player ~= player or not sq then return end
    local function add(box,label)
        if not box then return end
        local e = selection.normalizeBounds(sq:getX(),sq:getY(),sq:getX(),sq:getY(),sq:getZ())
        e.box, e.label = box, label
        context:addOption(msg(s.step.."Box") .. " - " .. label,s,choose,e)
    end
    local car = sq:getVehicleContainer()
    local trunk = car and car:getPartById("TruckBed")
    if trunk then add(trunk:getItemContainer(),msg("trunk")) end
    local objects = sq:getObjects()
    for i=0,objects:size()-1 do
        local o = objects:get(i)
        if not instanceof(o,"IsoDeadBody") and not instanceof(o,"IsoWorldInventoryObject") then
            for j=0,o:getContainerCount()-1 do
                local box = o:getContainerByIndex(j)
                if box then add(box,(getTextOrNull("IGUI_ContainerTitle_" .. box:getType()) or box:getType()) .. " #" .. (i+1) .. "." .. (j+1)) end
            end
        end
    end
    local items = sq:getWorldObjects()
    for i=0,items:size()-1 do
        local it = items:get(i):getItem()
        if it and instanceof(it,"InventoryContainer") then add(it:getInventory(),it:getDisplayName()) end
    end
end

Events.OnKeyPressed.Add(function(key)
    local s = session
    if not s then return end
    if key == Keyboard.KEY_ESCAPE then clear(s)
    elseif key == Keyboard.KEY_BACK and not s.change then
        if s.draft then
            clear(s)
            session, s.panel, s.draft = s, nil, false
            pick(s,"dest")
        else
            s.source = nil
            pick(s,"source")
        end
    end
end)

Events.OnMouseDown.Add(function()
    if picking(session) then session.anchor = selection.pickTile(session.player) end
end)

local green, blue = {r=0.1,g=1,b=0.3,a=0.35}, {r=0.2,g=0.6,b=1,a=0.35}
Events.OnRenderTick.Add(function()
    local s = session
    if not s then return end
    if s.player:isDead() or not npcfwIsActivePartyMember(s.npc) then clear(s); return end
    if s.step == "scan" then scanned(s,call(s,"scan")); return end
    if not picking(s) then return end
    local n = s.player:getPlayerNum()
    if s.source then selection.highlightArea(n,s.source,s.source.z,green) end
    local tile = selection.pickTile(s.player)
    if not tile then return end
    local a = s.anchor or tile
    local area = selection.normalizeBounds(a.x,a.y,tile.x,tile.y,a.z)
    selection.highlightArea(n,area,a.z,(s.source or s.change) and blue or green)
    if s.anchor and not selection.isLeftButtonDown() then choose(s,area) end
end)

Events.OnMainMenuEnter.Add(function()
    closeProgress()
    if session and session.panel then session.panel:removeFromUIManager() end
    session = nil
end)
