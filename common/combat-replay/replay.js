(function () {
  'use strict';
  const finite = Number.isFinite;
  const point = p => Array.isArray(p) && p.length >= 3 && p.slice(0, 3).every(finite);
  function upperBound(list, time) {
    let lo = 0, hi = list.length;
    while (lo < hi) { const mid = (lo + hi) >>> 1; if (list[mid].t <= time) lo = mid + 1; else hi = mid; }
    return lo;
  }
  function parse(text) {
    if (typeof text !== 'string' || text.length > 136 * 1024 * 1024) throw Error('fileTooLarge');
    const lines = text.replace(/^\uFEFF/, '').split('\n');
    if (lines.length > 1000000) throw Error('fileTooLarge');
    const data = { header: null, actors: new Map(), frames: [], events: [], tiles: new Map(), duration: 0, complete: false, limited: false, warnings: [] };
    let order = 0, end = null;
    for (let n = 0; n < lines.length; n++) {
      const line = lines[n].trim();
      if (!line) continue;
      let v;
      try { v = JSON.parse(line); }
      catch (error) {
        if (n === lines.length - 1 && data.header) { data.warnings.push('partial'); break; }
        throw Error('badLine:' + (n + 1));
      }
      if (!v || typeof v !== 'object' || Array.isArray(v)) throw Error('badLine:' + (n + 1));
      if (!data.header) {
        if (v.type !== 'header' || v.format !== 'remnants-combat-replay' || v.version !== 1
            || !Array.isArray(v.area) || v.area.length !== 4 || !v.area.every(n => finite(n) && Math.abs(n) <= 1000000)
            || v.area[2] <= v.area[0] || v.area[3] <= v.area[1] || v.area[2] - v.area[0] > 100
            || v.area[3] - v.area[1] > 100 || !Number.isInteger(v.floor) || v.floor < -32 || v.floor > 31) throw Error('badFormat');
        data.header = v; continue;
      }
      if (v.type === 'header' || !finite(v.t) || v.t < 0 || v.t > 3600000) throw Error('badLine:' + (n + 1));
      v.order = order++;
      data.duration = Math.max(data.duration, v.t);
      if (v.type === 'actor') {
        if (typeof v.id !== 'string' || v.id.length > 256 || data.actors.size >= 4096) throw Error('badLine:' + (n + 1));
        data.actors.set(v.id, v);
      } else if (v.type === 'frame') {
        if (!Array.isArray(v.actors) || v.actors.length > 128) throw Error('badLine:' + (n + 1));
        const ids = new Set();
        for (const a of v.actors) {
          if (!a || typeof a.id !== 'string' || !point(a.p)) throw Error('badLine:' + (n + 1));
          if (ids.has(a.id)) throw Error('badLine:' + (n + 1)); ids.add(a.id);
          if (a.contacts && (!Array.isArray(a.contacts) || a.contacts.length > 16 || a.contacts.some(c => !c || !point(c.p)))) throw Error('badLine:' + (n + 1));
          if(a.nativeVisible && (!Array.isArray(a.nativeVisible) || a.nativeVisible.length>128 || a.nativeVisible.some(id=>typeof id!=='string')))throw Error('badLine:'+(n+1));
          if (a.route && (!Array.isArray(a.route) || a.route.length > 64 || a.route.some(p => !point(p)))) throw Error('badLine:' + (n + 1));
        }
        if (v.vehicles && (!Array.isArray(v.vehicles) || v.vehicles.length > 32 || v.vehicles.some(shapes => !Array.isArray(shapes)
            || shapes.length > 64 || shapes.some(s => !Array.isArray(s) || s.length !== 7 || !s.every(finite))))) throw Error('badLine:' + (n + 1));
        v.byId = new Map(v.actors.map(a => [a.id, a]));
        data.frames.push(v); data.limited ||= !!v.limited;
      } else if (v.type === 'geometry') {
        if (!Array.isArray(v.tiles) || v.tiles.length > 96) throw Error('badLine:' + (n + 1));
        for (const tile of v.tiles) {
          if (!tile || ![tile.x, tile.y, tile.z].every(Number.isInteger) || !Array.isArray(tile.shapes)
              || tile.shapes.length > 4096 || tile.shapes.some(s => !Array.isArray(s) || s.length !== 7 || !s.every(finite))) throw Error('badLine:' + (n + 1));
          const key = `${tile.x},${tile.y},${tile.z}`;
          if (!data.tiles.has(key)) {
            if (data.tiles.size >= 30000) throw Error('fileTooLarge');
            data.tiles.set(key, []);
          }
          data.tiles.get(key).push({ ...tile, t: v.t });
        }
      } else if (['shot', 'hit', 'trace', 'candidate'].includes(v.type)) {
        if ((v.at && !point(v.at)) || (v.from && !point(v.from)) || (v.to && !point(v.to))) throw Error('badLine:' + (n + 1));
        data.events.push(v);
      } else if (v.type === 'end') { end = v; data.complete = true; }
    }
    if (!data.header) throw Error('badFormat');
    if (!data.frames.length) throw Error('noFrames');
    data.frames.sort((a, b) => a.t - b.t || a.order - b.order);
    const decisions = new Map();
    for (const frame of data.frames) for (const a of frame.actors) {
      const key = [a.action, a.reason, a.fireGate, a.coverStage].join('/');
      if (a.action && decisions.get(a.id) !== key) data.events.push({ type: 'decision', actor: a.id, t: frame.t, action: a.action, reason: a.reason, order: frame.order });
      decisions.set(a.id, key);
    }
    data.events.sort((a, b) => a.t - b.t || a.order - b.order);
    for (const history of data.tiles.values()) history.sort((a, b) => a.t - b.t);
    if (!data.complete) data.warnings.push('partial');
    if (data.limited) data.warnings.push('actorLimit');
    if (data.header.source !== 'game') data.warnings.push('fixture');
    if (end && end.error) data.warnings.push('captureError');
    if (end && ['size_limit', 'time_limit', 'geometry_limit'].includes(end.reason)) data.warnings.push('captureLimit');
    data.warnings = [...new Set(data.warnings)];
    return data;
  }
  function frameIndex(data, t) { return Math.max(0, upperBound(data.frames, t) - 1); }
  function actorsAt(data, t) {
    if (t < data.frames[0].t) return [];
    const i = frameIndex(data, t), first = data.frames[i], next = data.frames[i + 1];
    return first.actors.map(a => {
      const b = next && next.byId.get(a.id);
      if (!b || a.dead || b.dead || Math.floor(a.p[2]) !== Math.floor(b.p[2]) || next.t - first.t > 500
          || Math.hypot(a.p[0] - b.p[0], a.p[1] - b.p[1]) > 3) return a;
      const f = Math.max(0, Math.min(1, (t - first.t) / (next.t - first.t || 1)));
      return { ...a, p: a.p.map((v, j) => v + (b.p[j] - v) * f) };
    });
  }
  const api = { parse, upperBound, frameIndex, actorsAt };
  if (typeof module !== 'undefined') module.exports = api;
  if (typeof document === 'undefined') return;
  window.CombatReplay = api;
  const $ = id => document.getElementById(id), ctx = $('map').getContext('2d');
  let language = 'EN';
  try { language = localStorage.getItem('combatReplayLanguage') || 'EN'; } catch (_) {}
  if (!window.ReplayLabels[language]) language = 'EN';
  let followControlled=false;
  let data = null, t = 0, playing = false, selected = '', floor = 0, camera = { x: 0, y: 0, scale: 12 };
  let width = 1, height = 1, poses = [], lastUI = -1, lastClock = 0, loadSequence = 0;
  let statusKey = 'empty', statusExtra = '', statusClass = '';
  const tr = key => window.ReplayLabels[language][key] || window.ReplayLabels.EN[key] || key;
  const label = value => String(value == null ? '—' : value).replace(/_/g, ' ').toLowerCase();
  const clock = ms => `${String(Math.floor(ms / 60000)).padStart(2, '0')}:${String(Math.floor(ms / 1000) % 60).padStart(2, '0')}.${String(Math.floor(ms % 1000)).padStart(3, '0')}`;
  function status(key, extra = '', kind = '') { statusKey = key; statusExtra = extra; statusClass = kind; $('status').textContent = tr(key) + extra; $('status').className = kind; }
  function translate() {
    $('language').value = language; document.documentElement.lang = { EN: 'en', JP: 'ja', IT: 'it', PTBR: 'pt-BR', RU: 'ru' }[language];
    document.querySelectorAll('[data-i18n]').forEach(e => { e.textContent = tr(e.dataset.i18n); });
    $('map').setAttribute('aria-label', tr('map')); $('file').setAttribute('aria-label', tr('open')); $('events').setAttribute('aria-label', tr('events'));
    document.title = 'Project Remnants · ' + tr('title');
    if (data) recordingStatus(); else status(statusKey, statusExtra, statusClass);
    lastUI = -1; controls();
  }
  function recordingStatus() {
    const warnings = data.warnings.map(tr);
    status(warnings.length ? 'notice' : 'ready', warnings.length ? ' ' + warnings.join(' · ') : '', warnings.length ? 'warning' : '');
  }
  function actorName(id) { const a = data && data.actors.get(id); return a ? String(a.name || id) : String(id || '—'); }
  function color(actor) {
    const info = data.actors.get(actor.id) || {};
    if (info.kind === 'zombie') return '#c59366';
    const faction = actor.faction || info.faction || info.kind || '';
    let hash = 0; for (const ch of faction) hash = (hash * 31 + ch.charCodeAt(0)) | 0;
    return `hsl(${Math.abs(hash) % 360} 65% 72%)`;
  }
  function fit() {
    if (!data) return;
    const a = data.header.area;
    camera = { x: (a[0] + a[2]) / 2, y: (a[1] + a[3]) / 2, scale: Math.max(3, Math.min((width - 36) / (a[2] - a[0]), (height - 36) / (a[3] - a[1]))) };
    render();
  }
  function resize() {
    const box = $('viewport').getBoundingClientRect(), ratio = Math.min(window.devicePixelRatio || 1, 2);
    width = box.width; height = box.height;
    $('map').width = Math.round(width * ratio); $('map').height = Math.round(height * ratio);
    ctx.setTransform(ratio, 0, 0, ratio, 0, 0); render();
  }
  function screen(p) { return [(p[0] - camera.x) * camera.scale + width / 2, (p[1] - camera.y) * camera.scale + height / 2]; }
  function world(x, y) { return [(x - width / 2) / camera.scale + camera.x, (y - height / 2) / camera.scale + camera.y]; }
  function line(points, color, dashed = false, thick = 1.4) {
    if (points.length < 2 || points.some(p => !point(p))) return;
    ctx.strokeStyle = color; ctx.lineWidth = thick; ctx.setLineDash(dashed ? [5, 4] : []); ctx.beginPath();
    points.forEach((p, i) => { const [x, y] = screen(p); if (!i) ctx.moveTo(x, y); else ctx.lineTo(x, y); });
    ctx.stroke(); ctx.setLineDash([]);
  }
  function circle(p, radius, color, fill = false, dashed = false) {
    if (!point(p) || !finite(radius)) return;
    const [x, y] = screen(p); ctx.beginPath(); ctx.arc(x, y, Math.max(1, radius), 0, Math.PI * 2);
    ctx.setLineDash(dashed ? [4, 4] : []); ctx.lineWidth = 1.4;
    if (fill) { ctx.fillStyle = color; ctx.fill(); } else { ctx.strokeStyle = color; ctx.stroke(); } ctx.setLineDash([]);
  }
  function geometry(shapes) {
    if (!Array.isArray(shapes)) return;
    for (const s of shapes) {
      if (!Array.isArray(s) || s.length !== 7 || !s.every(finite) || s[2] >= floor + 1 || s[5] <= floor) continue;
      const [x, y] = screen(s), w = (s[3] - s[0]) * camera.scale, h = (s[4] - s[1]) * camera.scale;
      if (x + w < 0 || y + h < 0 || x > width || y > height) continue;
      ctx.fillStyle = s[6] > 0 ? '#485b68' : '#28363f'; ctx.strokeStyle = s[6] > 0 ? '#8b9fa9' : '#45535d';
      ctx.globalAlpha = s[2] - floor > .8 ? .3 : 1;
      ctx.fillRect(x, y, Math.max(1, w), Math.max(1, h)); ctx.lineWidth = .7; ctx.strokeRect(x, y, Math.max(1, w), Math.max(1, h)); ctx.globalAlpha = 1;
    }
  }
  function render() {
    ctx.clearRect(0, 0, width, height);
    if (!data) return;
    poses = actorsAt(data, t);
    if ($('follow').checked) {
      const focus = poses.find(a => a.id === selected);
      if (focus) { camera.x=focus.p[0];camera.y=focus.p[1];floor=Math.floor(focus.p[2]);$('floor').value=String(floor); }
    }
    const current = poses.find(a => a.id === selected), observing = $('perspective').checked && !!current;
    if (camera.scale > 7) {
      ctx.strokeStyle = '#1b2834'; ctx.lineWidth = .5; ctx.beginPath();
      const corner = world(0, 0), end = world(width, height);
      for (let x = Math.floor(corner[0]); x <= end[0]; x++) { const p = screen([x, 0]); ctx.moveTo(p[0], 0); ctx.lineTo(p[0], height); }
      for (let y = Math.floor(corner[1]); y <= end[1]; y++) { const p = screen([0, y]); ctx.moveTo(0, p[1]); ctx.lineTo(width, p[1]); }
      ctx.stroke();
    }
    for (const history of data.tiles.values()) {
      if (history[0].z !== floor) continue;
      const tile = history[upperBound(history, t) - 1];
      if (tile && tile.loaded) geometry(tile.shapes);
    }
    const frame = data.frames[frameIndex(data, t)];
    for (const shapes of frame.vehicles || []) geometry(shapes);
    if (current && Math.floor(current.p[2]) === floor) {
      if ($('ranges').checked && finite(current.range)) {
        circle(current.p, current.range * camera.scale, '#658b8277', false, true);
        if (finite(current.far)) circle(current.p, current.far * camera.scale, '#4f706c55');
      }
      if ($('paths').checked) {
        let trail = [];
        const start = Math.max(0, upperBound(data.frames, t - 8000) - 1);
        for (let i = start; i < data.frames.length && data.frames[i].t <= t; i++) {
          const a = data.frames[i].byId.get(selected);
          if (!a || Math.floor(a.p[2]) !== floor || trail.length && Math.hypot(a.p[0]-trail[trail.length-1][0], a.p[1]-trail[trail.length-1][1]) > 3) { line(trail, '#68dccc'); trail = []; }
          if (a && Math.floor(a.p[2]) === floor) trail.push(a.p);
        }
        trail.push(current.p); line(trail, '#68dccc');
        line([current.p, ...(current.route || [])].filter(p => Math.floor(p[2]) === floor), '#68dccc88', true);
      }
      if ($('cover').checked) {
        if (point(current.cover)) { circle(current.cover, Math.max(5, camera.scale * .35), '#68dccc'); line([current.p, current.cover], '#68dccc66', true); }
        if (point(current.peek)) circle(current.peek, 4, '#f5c16b');
        const start = upperBound(data.events, t - 2500), end = upperBound(data.events, t);
        for (let i = start; i < end; i++) {
          const e = data.events[i];
          if (e.type === 'candidate' && e.actor === selected && point(e.at) && Math.floor(e.at[2]) === floor) circle(e.at, 3, e.accepted ? '#68dccc88' : '#f0788266');
        }
      }
      if (point(current.aim)) line([current.p, current.aim], '#f5c16b66', true);
      if ($('contacts').checked || observing) for (const contact of current.contacts || []) {
        if (Math.floor(contact.p[2]) !== floor) continue;
        const shade = contact.visible ? '#f5c16b99' : '#b4a1f299';
        line([current.p, contact.p], shade, true); circle(contact.p, 8, shade, false, !contact.visible);
        if (!contact.visible && finite(contact.uncertainty)) circle(contact.p, Math.min(contact.uncertainty, 50) * camera.scale, '#b4a1f233', false, true);
      }
    }
    if ($('shots').checked) {
      const start = upperBound(data.events, t - 550), end = upperBound(data.events, t);
      for (let i = start; i < end; i++) {
        const e = data.events[i];
        if (observing && e.actor !== selected && e.target !== selected) continue;
        if (e.type === 'trace' && point(e.from) && Math.floor(e.from[2]) === floor) line([e.from, e.to], '#f5c16b', false, 1.8);
        if (e.type === 'hit' && point(e.at) && Math.floor(e.at[2]) === floor) { circle(e.at, 11, '#f07882'); circle(e.at, 3, '#f07882', true); }
      }
    }
    for (const a of poses) {
      if (Math.floor(a.p[2]) !== floor) continue;
      if (observing && a.id !== selected && !(current.nativeVisible || []).includes(a.id) && !(current.contacts || []).some(c => c.id === a.id && c.visible)) continue;
      const [x, y] = screen(a.p), shade = color(a), radius = Math.max(4, Math.min(8, camera.scale * .35));
      circle(a.p, radius, a.dead ? '#596068' : shade, true);
      if (a.id === selected) circle(a.p, radius + 4, '#efffff');
      if (Array.isArray(a.facing) && a.facing.every(finite)) line([a.p, [a.p[0] + a.facing[0], a.p[1] + a.facing[1], a.p[2]]], a.aiming ? '#f5c16b' : shade);
      if (a.id === selected && point(a.displacement)) {
        const length=Math.hypot(a.displacement[0],a.displacement[1]);
        if(length>.001)line([a.p,[a.p[0]+a.displacement[0]/length*.8,a.p[1]+a.displacement[1]/length*.8,a.p[2]]],'#68dccc',false,2);
      }
      if (a.dead) { line([[a.p[0]-.3,a.p[1]-.3,a.p[2]],[a.p[0]+.3,a.p[1]+.3,a.p[2]]], '#f07882'); }
      if (a.id === selected || camera.scale >= 17) { ctx.font = '11px system-ui'; ctx.fillStyle = '#e3edf5'; ctx.fillText(actorName(a.id).slice(0, 32), x + radius + 5, y - 5); }
    }
  }
  function seek(value) { if (!data) return; t = Math.max(0, Math.min(data.duration, value)); lastUI = -1; controls(); render(); }
  function controls() {
    $('play').textContent = tr(playing ? 'pause' : 'play');
    if (!data) return;
    $('timeline').value = String(t); $('time').textContent = clock(t) + ' / ' + clock(data.duration);
    if(followControlled) {
      const focus=data.frames[frameIndex(data,t)].focus;
      if(focus && focus!==selected){selected=focus;$('actor').value=selected;lastUI=-1;}
    }
    const bucket = Math.floor(t / 100);
    if (lastUI === bucket) return;
    lastUI = bucket;
    const current = actorsAt(data, t).find(a => a.id === selected);
    const details = $('details'); details.replaceChildren();
    if (current) {
      const decision = document.createElement('div'); decision.className = 'decision';
      const title = document.createElement('strong'), reason = document.createElement('span');
      const action=current.action || (current.dead ? 'dead' : 'manual');
      title.textContent = tr(action)===action ? label(action) : tr(action); reason.textContent = label(current.reason || '');
      decision.append(title, reason); details.append(decision);
      const dl = document.createElement('dl');
      const fields = [['faction', current.faction || (data.actors.get(selected) || {}).faction], ['weapon', current.weapon], ['ammo', current.ammo == null ? null : current.ammo + (current.chambered ? ' + 1' : '')], ['health', finite(current.health) ? current.health.toFixed(1) : null], ['actionPhase', current.phase], ['fireGate', current.fireGate], ['opportunity', current.opportunity], ['movement', current.movement], ['target', current.target ? actorName(current.target) : null], ['coverState', current.coverStage], ['reason', current.coverReason], ['position', current.p.map(n => n.toFixed(2)).join(', ')], ['posture', current.prone ? tr('prone') : current.crouched ? tr('crouched') : tr('standing')], ['range', finite(current.range) ? current.range.toFixed(1) : null]];
      for (const [key, value] of fields) { const dt = document.createElement('dt'), dd = document.createElement('dd'); dt.textContent = tr(key); dd.textContent = value == null ? '—' : String(value); dl.append(dt, dd); }
      for(const [key,value] of [['pressure',finite(current.pressure)?Math.round(current.pressure*100)+'%':null],
        ['pressureHold',finite(current.holdMs)?(current.holdMs/1000).toFixed(2)+' s':null],
        ['suppressionRounds',current.suppressionRounds],['requestedMove',current.requestedMove?.map(n=>n.toFixed(2)).join(', ')],
        ['displacement',current.displacement?.map(n=>n.toFixed(2)).join(', ')],
        ['control',current.control?tr(current.control):null],['moveSpeed',finite(current.speed)?current.speed.toFixed(2):null],
        ['fireMode',current.fireMode],['jammed',current.jammed==null?null:tr(current.jammed?'yes':'no')],
        ['nativeState',current.nativeState],['bleedingParts',current.bleedingParts],
        ['decisionHealth',finite(current.decisionHealth)?Math.round(current.decisionHealth*100)+'%':null],
        ['movementBlocked',current.movementBlocked==null?null:tr(current.movementBlocked?'yes':'no')],
        ['fireBlock',current.fireBlock],['shotRequestMs',current.shotRequestMs],
        ['routeCancellation',current.routeCancellation||null],['runReason',current.locomotion?.reason],
        ['searchStage',current.searchStage?tr(current.searchStage):null],
        ['searchTime',finite(current.searchMs)?(current.searchMs/1000).toFixed(1)+' s':null],
        ['alertTime',finite(current.alertMs)?(current.alertMs/1000).toFixed(1)+' s':null]]) {
        if(value==null)continue;const dt=document.createElement('dt'),dd=document.createElement('dd');dt.textContent=tr(key);dd.textContent=String(value);dl.append(dt,dd);
      }
      details.append(dl);
    } else { const p = document.createElement('p'); p.className = 'muted'; p.textContent = tr(selected ? 'notInFrame' : 'selectActor'); details.append(p); }
    const events = $('events'); events.replaceChildren();
    const end = upperBound(data.events, t); let count = 0;
    for (let i = end - 1; i >= 0 && count < 16; i--) {
      const e = data.events[i]; if (!eligible(e)) continue;
      const button = document.createElement('button'); button.className = 'event ' + e.type;
      const time = document.createElement('b'); time.textContent = clock(e.t);
      let description = tr(e.type) + ' · ' + actorName(e.actor);
      if (e.type === 'decision') description += ' · ' + label(e.action) + ': ' + label(e.reason);
      if (e.type === 'candidate') description += ' · ' + tr(e.accepted ? 'accepted' : 'rejected') + ' · ' + label(e.reason);
      if (e.type === 'hit') description += ' → ' + actorName(e.target) + (finite(e.damage) ? ' · ' + e.damage.toFixed(2) : '');
      button.append(time, document.createTextNode(description)); button.addEventListener('click', () => { playing = false; seek(e.t); }); events.append(button); count++;
    }
  }
  function eligible(e) { return e.type !== 'trace' && ($('allEvents').checked || !selected || e.actor === selected || e.target === selected); }
  function eventStep(direction) {
    if (!data) return;
    let i = direction > 0 ? upperBound(data.events, t) : upperBound(data.events, t - 1) - 1;
    for (; i >= 0 && i < data.events.length; i += direction) if (eligible(data.events[i])) { playing = false; seek(data.events[i].t); return; }
  }
  function frameStep(direction) {
    if (!data) return;
    const i = direction > 0 ? upperBound(data.frames, t) : upperBound(data.frames, t - 1) - 1;
    playing = false; seek(data.frames[Math.max(0, Math.min(data.frames.length - 1, i))].t);
  }
  async function load(file) {
    if (!file) return;
    const sequence = ++loadSequence; playing = false; controls(); status('loading');
    try {
      if (file.size > 136 * 1024 * 1024) throw Error('fileTooLarge');
      const text = await file.text();
      if (sequence !== loadSequence) return;
      const loaded = parse(text); data = loaded; t = data.frames[0].t; floor = data.header.floor;
      $('empty').hidden = true; $('filename').textContent = file.name;
      for (const id of ['play','previous','next','timeline','actor','floor','fit','prevEvent','nextEvent']) $(id).disabled = false;
      $('timeline').max = String(data.duration); $('floor').replaceChildren();
      const floors = new Set([floor]); for (const frame of data.frames) for (const a of frame.actors) floors.add(Math.floor(a.p[2]));
      for (const history of data.tiles.values()) floors.add(history[0].z);
      [...floors].sort((a,b) => a-b).forEach(z => $('floor').add(new Option(String(z), String(z)))); $('floor').value = String(floor);
      $('actor').replaceChildren();
      for (const [id, actor] of data.actors) $('actor').add(new Option(String(actor.name || id), id));
      followControlled=data.header.mode==='player';
      $('follow').checked=followControlled;
      selected = (data.header.mode==='player' && data.frames[0].focus) || [...data.actors].find(([,a]) => a.kind === 'npc')?.[0] || data.frames[0].actors[0]?.id || '';
      $('actor').value = selected;
      lastUI = -1; recordingStatus(); fit(); controls();
    } catch (error) {
      if (sequence !== loadSequence) return;
      const [key, line] = String(error.message).split(':'); status(window.ReplayLabels.EN[key] ? key : 'badFormat', line ? ' ' + line : '', 'error');
    }
  }
  api.load = load; api.seek = seek;
  api.getState = () => ({ time: t, selected, floor, playing, loaded: !!data });
  $('openFile').addEventListener('click', () => $('file').click());
  $('file').addEventListener('change', e => load(e.target.files[0]));
  $('language').addEventListener('change', e => { language = e.target.value; try { localStorage.setItem('combatReplayLanguage', language); } catch (_) {} translate(); });
  $('actor').addEventListener('change', e => { followControlled=false;selected = e.target.value; lastUI = -1; controls(); render(); });
  $('floor').addEventListener('change', e => { floor = Number(e.target.value); render(); });
  $('fit').addEventListener('click', fit);
  $('play').addEventListener('click', () => { if (data && t >= data.duration) t = 0; playing = !playing; controls(); });
  $('previous').addEventListener('click', () => frameStep(-1)); $('next').addEventListener('click', () => frameStep(1));
  $('prevEvent').addEventListener('click', () => eventStep(-1)); $('nextEvent').addEventListener('click', () => eventStep(1));
  $('timeline').addEventListener('input', e => { playing = false; seek(Number(e.target.value)); });
  for (const id of ['paths','ranges','contacts','cover','shots','perspective','allEvents','follow']) $(id).addEventListener('change', () => { lastUI = -1; controls(); render(); });
  document.addEventListener('dragover', e => { e.preventDefault(); document.body.classList.add('dragging'); });
  document.addEventListener('dragleave', e => { if (!e.relatedTarget) document.body.classList.remove('dragging'); });
  document.addEventListener('drop', e => { e.preventDefault(); document.body.classList.remove('dragging'); load(e.dataTransfer.files[0]); });
  let pointer = null;
  $('map').addEventListener('pointerdown', e => { if (!data || e.button !== 0) return; pointer = { x: e.clientX, y: e.clientY, cx: camera.x, cy: camera.y }; $('map').setPointerCapture(e.pointerId); });
  $('map').addEventListener('pointermove', e => { if (!pointer) return; if(Math.hypot(e.clientX-pointer.x,e.clientY-pointer.y)>5)$('follow').checked=false; camera.x = pointer.cx - (e.clientX - pointer.x) / camera.scale; camera.y = pointer.cy - (e.clientY - pointer.y) / camera.scale; render(); });
  $('map').addEventListener('pointerup', e => {
    if (!pointer) return;
    if (Math.hypot(e.clientX - pointer.x, e.clientY - pointer.y) < 5) {
      const box = $('map').getBoundingClientRect(); let nearest = null, distance = 18;
      const current = poses.find(a => a.id === selected);
      for (const a of poses) {
        if (Math.floor(a.p[2]) !== floor) continue;
        if ($('perspective').checked && current && a.id !== selected && !(current.nativeVisible || []).includes(a.id) && !(current.contacts || []).some(c => c.id === a.id && c.visible)) continue;
        const p = screen(a.p), d = Math.hypot(p[0] - e.clientX + box.left, p[1] - e.clientY + box.top);
        if (d < distance) { distance = d; nearest = a; }
      }
      if (nearest) { followControlled=false; selected = nearest.id; $('actor').value = selected; lastUI = -1; controls(); }
    }
    pointer = null; render();
  });
  $('map').addEventListener('pointercancel', () => { pointer = null; });
  $('map').addEventListener('wheel', e => {
    if (!data) return; e.preventDefault(); const rect = $('map').getBoundingClientRect(), x = e.clientX - rect.left, y = e.clientY - rect.top, before = world(x,y);
    camera.scale = Math.max(3, Math.min(90, camera.scale * Math.exp(-e.deltaY * .0015)));
    const after = world(x,y); camera.x += before[0]-after[0]; camera.y += before[1]-after[1]; render();
  }, { passive: false });
  $('map').addEventListener('keydown', e => {
    if (!data) return;
    if (e.code === 'Space') { e.preventDefault(); playing = !playing; controls(); }
    if (e.code === 'ArrowLeft') { e.preventDefault(); frameStep(-1); }
    if (e.code === 'ArrowRight') { e.preventDefault(); frameStep(1); }
  });
  new ResizeObserver(resize).observe($('viewport'));
  function animate(now) {
    const elapsed = lastClock ? Math.min(250, now - lastClock) : 0; lastClock = now;
    if (playing && data) { t = Math.min(data.duration, t + elapsed * Number($('speed').value)); if (t >= data.duration) playing = false; controls(); render(); }
    requestAnimationFrame(animate);
  }
  translate(); resize(); requestAnimationFrame(animate);
}());
