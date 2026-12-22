// Party sync server: rooms, gedeelde navigatie en gedeelde afspeelbediening.
// Start: node server.js   (poort via PORT, standaard 8787)

const http = require('http');
const { WebSocketServer } = require('ws');

const PORT = Number(process.env.PORT) || 8787;
const MAX_MEMBERS = 12;
const EMPTY_ROOM_MS = Number(process.env.EMPTY_ROOM_MS) || 30 * 60 * 1000; // lege party 30 min bewaren
const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

const rooms = new Map(); // code -> room

// ---- Bescherming tegen misbruik (vastlopen / spammen / codes raden) ----
const MAX_ROOMS = Number(process.env.MAX_ROOMS) || 2000;            // nooit meer parties tegelijk
const MAX_CONN_PER_IP = Number(process.env.MAX_CONN_PER_IP) || 20;  // verbindingen per internetadres
const MSG_PER_SEC = 15;                                              // berichten per seconde per verbinding…
const MSG_BURST = 40;                                                // …met even een piek tot 40
const MAX_FAILED_JOINS = 15;                                         // foute codes per adres per 10 minuten
const MAX_CREATES = 10;                                              // nieuwe parties per adres per 10 minuten
const WINDOW_MS = 10 * 60 * 1000;

const connsByIp = new Map(); // ip -> aantal open verbindingen
const strikes = new Map();   // ip -> { failedJoins, creates, since }

const strikeFor = (ip) => {
    let st = strikes.get(ip);
    if (!st || now() - st.since > WINDOW_MS) {
        st = { failedJoins: 0, creates: 0, since: now() };
        strikes.set(ip, st);
    }
    return st;
};
setInterval(() => {
    for (const [ip, st] of strikes) if (now() - st.since > WINDOW_MS) strikes.delete(ip);
}, WINDOW_MS).unref();

const ACTIONS = new Set(['play', 'pause', 'seek', 'sync', 'join']);

/** Per verbinding: hoe vaak mag iets (bijv. max 5 chats per 10 s). Geeft false als het te vaak is. */
const allowed = (ws, key, max, windowMs) => {
    ws.limits = ws.limits || {};
    const t = now();
    const list = (ws.limits[key] || []).filter((x) => t - x < windowMs);
    if (list.length >= max) { ws.limits[key] = list; return false; }
    list.push(t);
    ws.limits[key] = list;
    return true;
};

const now = () => Date.now();

const makeCode = () => {
    // Nooit eindeloos zoeken (eerst kon dit vastlopen als er heel veel parties waren)
    for (let i = 0; i < 50; i++) {
        const code = 'MLK-' + Array.from({ length: 4 }, () => CODE_CHARS[Math.floor(Math.random() * CODE_CHARS.length)]).join('');
        if (!rooms.has(code)) return code;
    }
    return null;
};

const cleanName = (name) => String(name || '').trim().slice(0, 24) || 'Gast';

const send = (ws, msg) => {
    if (ws.readyState === ws.OPEN) ws.send(JSON.stringify(msg));
};

const memberList = (room) => [...room.members.values()].map((m) => ({ id: m.id, name: m.name, host: m.id === room.hostId }));

const broadcast = (room, msg, exceptWs = null) => {
    for (const m of room.members.values()) {
        if (m.ws !== exceptWs) send(m.ws, msg);
    }
};

// Verwachte tijd nu, rekening houdend met hoe lang er al afgespeeld wordt.
const expectedTime = (pb) => {
    if (!pb || typeof pb.time !== 'number') return null;
    if (pb.paused) return pb.time;
    return pb.time + (now() - pb.updatedAt) / 1000;
};

const roomState = (room) => ({
    code: room.code,
    members: memberList(room),
    hostOnly: room.hostOnly,
    path: room.path,
    playback: room.playback ? { ...room.playback, time: expectedTime(room.playback), updatedAt: now() } : null,
});

const canControl = (room, member) => !room.hostOnly || member.id === room.hostId;

const leave = (ws) => {
    const member = ws.member;
    const room = ws.room;
    if (!member || !room) return;
    room.members.delete(member.id);
    ws.room = null;
    if (room.members.size === 0) {
        // Even bewaren: valt de verbinding kort weg (scherm uit, andere app), dan kan iedereen terug in dezelfde party
        clearTimeout(room.emptyTimer);
        room.emptyTimer = setTimeout(() => {
            if (room.members.size === 0 && rooms.get(room.code) === room) rooms.delete(room.code);
        }, EMPTY_ROOM_MS);
        return;
    }
    if (room.hostId === member.id) {
        room.hostId = room.members.keys().next().value;
    }
    broadcast(room, { type: 'members', members: memberList(room), hostOnly: room.hostOnly });
    broadcast(room, { type: 'notice', text: `${member.name} heeft de party verlaten` });
};

const join = (ws, room, name, cid) => {
    // Door de host verwijderd: niet meer terug in deze party (zelfde app of zelfde internetadres)
    if ((cid && room.banned.has('cid:' + cid)) || room.banned.has('ip:' + ws.ip)) {
        send(ws, { type: 'error', text: 'Je bent uit deze party verbannen' });
        return;
    }
    // Zelfde app die na een storing opnieuw verbindt (zelfde cid): de oude, dode verbinding meteen opruimen
    // en de rol (host) overnemen. Eerst bleef de oude ~1 minuut hangen: dubbel in de lijst, en de echte host
    // kon in "Alleen ik"-stand niet meer bedienen.
    let wasHost = false;
    let rejoin = false;
    const clientId = typeof cid === 'string' && cid.length >= 8 && cid.length <= 64 ? cid : null;
    if (clientId) {
        for (const m of [...room.members.values()]) {
            if (m.cid === clientId && m.ws !== ws) {
                if (room.hostId === m.id) wasHost = true;
                room.members.delete(m.id);
                m.ws.room = null;
                m.ws.member = null;
                try { m.ws.terminate(); } catch { /* al dicht */ }
                rejoin = true;
            }
        }
    }
    if (room.members.size >= MAX_MEMBERS) {
        send(ws, { type: 'error', text: 'Deze party is vol' });
        return;
    }
    leave(ws);
    const member = { id: ws.id, name: cleanName(name), ws, cid: clientId };
    clearTimeout(room.emptyTimer);
    room.members.set(member.id, member);
    if (wasHost || !room.hostId || !room.members.has(room.hostId)) room.hostId = member.id;
    ws.member = member;
    ws.room = room;
    send(ws, { type: 'joined', you: member.id, state: roomState(room) });
    broadcast(room, { type: 'members', members: memberList(room), hostOnly: room.hostOnly }, ws);
    if (!rejoin) broadcast(room, { type: 'notice', text: `${member.name} doet mee` }, ws);
};

/**
 * Echt internetadres van de bezoeker. Render zet Cloudflare ervoor; Cloudflare vult cf-connecting-ip /
 * true-client-ip zelf in (kan de bezoeker niet vervalsen). x-forwarded-for wordt door Render alleen
 * aangevuld, dus het EERSTE adres daarin kan iemand zelf verzinnen (om een ban of grens te ontlopen).
 */
const clientIp = (req) => {
    const h = req.headers;
    const cf = String(h['cf-connecting-ip'] || h['true-client-ip'] || '').trim();
    if (cf) return cf;
    const list = String(h['x-forwarded-for'] || '').split(',').map((x) => x.trim()).filter(Boolean);
    // Client → Cloudflare → Render: het voorlaatste adres is wat Cloudflare zag
    if (list.length >= 2) return list[list.length - 2];
    return list[0] || req.socket.remoteAddress || '?';
};

let nextId = 1;

const handle = (ws, msg) => {
    const room = ws.room;
    const member = ws.member;
    switch (msg.type) {
        case 'create': {
            if (!allowed(ws, 'enter', 6, 60_000)) { send(ws, { type: 'error', text: 'Even wachten en dan opnieuw proberen' }); return; } // steeds in/uit = iedereen "doet mee"-meldingen
            const st = strikeFor(ws.ip);
            if (++st.creates > MAX_CREATES || rooms.size >= MAX_ROOMS) {
                send(ws, { type: 'error', text: 'Even te druk. Probeer het over een paar minuten opnieuw.' });
                return;
            }
            let code = makeCode();
            if (!code) {
                send(ws, { type: 'error', text: 'Even te druk. Probeer het over een paar minuten opnieuw.' });
                return;
            }
            // Eigen code (bijv. "PAPA"): alleen letters en cijfers, 3 tot 12 tekens
            if (msg.code) {
                const own = String(msg.code).toUpperCase().replace(/[^A-Z0-9]/g, '');
                if (own.length < 3 || own.length > 12) {
                    send(ws, { type: 'error', text: 'Eigen code moet 3 tot 12 letters of cijfers zijn' });
                    return;
                }
                // Een lege party met deze code (iedereen is weg) mag je gewoon opnieuw gebruiken
                const old = rooms.get(own);
                if (old && old.members.size === 0) {
                    clearTimeout(old.emptyTimer);
                    rooms.delete(own);
                }
                if (rooms.has(own) || rooms.has('MLK-' + own)) {
                    send(ws, { type: 'error', text: 'Deze code is al in gebruik. Kies een andere.' });
                    return;
                }
                code = own;
            }
            const newRoom = { code, members: new Map(), hostId: null, hostOnly: false, path: null, playback: null, banned: new Set() };
            rooms.set(code, newRoom);
            join(ws, newRoom, msg.name, msg.cid);
            break;
        }
        case 'join': {
            if (!allowed(ws, 'enter', 6, 60_000)) { send(ws, { type: 'error', text: 'Even wachten en dan opnieuw proberen' }); return; }
            const code = String(msg.code || '').trim().toUpperCase().slice(0, 20);
            const bare = code.replace(/[^A-Z0-9]/g, '');
            const target = rooms.get(code) || rooms.get(bare) || rooms.get('MLK-' + bare) ||
                (bare.startsWith('MLK') ? rooms.get('MLK-' + bare.slice(3)) : undefined);
            const st = strikeFor(ws.ip);
            if (st.failedJoins >= MAX_FAILED_JOINS) {
                // Te vaak een foute code: waarschijnlijk iemand die codes probeert te raden
                send(ws, { type: 'error', text: 'Te vaak een foute code. Probeer het over 10 minuten opnieuw.' });
                return;
            }
            if (!target) {
                st.failedJoins++;
                send(ws, { type: 'error', text: 'Party niet gevonden. Klopt de code?' });
                return;
            }
            join(ws, target, msg.name, msg.cid);
            break;
        }
        case 'leave':
            leave(ws);
            send(ws, { type: 'left' });
            break;
        case 'nav': {
            if (!room || typeof msg.path !== 'string' || msg.path.length > 4000) return;
            if (!canControl(room, member)) return;
            if (room.path === msg.path) return;
            room.path = msg.path;
            // Nieuwe pagina of andere video = oude afspeelstatus vervalt
            room.playback = null;
            if (!allowed(ws, 'nav', 3, 2_000)) {
                // Te snel geklikt: niet elke tussenstap doorsturen, maar wel de LAATSTE plek (na 2 s).
                // Eerst viel hij gewoon weg, en dan begon de film bij de anderen soms niet.
                room.navLater = { path: msg.path, by: member.name, from: ws };
                if (!room.navTimer) room.navTimer = setTimeout(() => {
                    room.navTimer = null;
                    const n = room.navLater; room.navLater = null;
                    if (!n || rooms.get(room.code) !== room || room.path !== n.path) return;
                    broadcast(room, { type: 'nav', path: n.path, by: n.by }, n.from);
                }, 2_000);
                return;
            }
            room.navLater = null;
            broadcast(room, { type: 'nav', path: msg.path, by: member.name }, ws);
            break;
        }
        case 'playback': {
            if (!room) return;
            if (!canControl(room, member)) {
                send(ws, { type: 'notice', text: 'Alleen de host bedient nu' });
                // stuur juiste status terug zodat deze kijker weer gelijk loopt
                if (room.playback) send(ws, { type: 'playback', ...room.playback, time: expectedTime(room.playback), action: 'sync', by: null });
                return;
            }
            const time = Number(msg.time);
            if (!Number.isFinite(time) || time < 0 || time > 24 * 3600) return; // geen 'spoel naar minuut 10 miljard'
            room.playback = { paused: !!msg.paused, time, updatedAt: now() };
            const action = ACTIONS.has(msg.action) ? msg.action : 'sync';
            broadcast(room, { type: 'playback', ...room.playback, action, by: action === 'sync' ? null : member.name }, ws);
            break;
        }
        case 'stateRequest':
            if (room) send(ws, { type: 'state', state: roomState(room) });
            break;
        case 'hostOnly':
            if (!room || member.id !== room.hostId) return;
            if (!allowed(ws, 'hostOnly', 4, 10_000)) return;
            room.hostOnly = !!msg.value;
            broadcast(room, { type: 'members', members: memberList(room), hostOnly: room.hostOnly });
            broadcast(room, { type: 'notice', text: room.hostOnly ? 'Alleen de host bedient nu' : 'Iedereen mag weer bedienen' });
            break;
        case 'kick': {
            // Alleen de host kan iemand verwijderen; die kan daarna niet meer terug in deze party
            if (!room || member.id !== room.hostId) return;
            const target = room.members.get(String(msg.id || ''));
            if (!target || target.id === member.id) return;
            // ban = nooit meer terug in deze party; anders alleen eruit (mag later met de code terugkomen)
            const ban = msg.ban === true;
            if (ban) {
                if (target.cid) room.banned.add('cid:' + target.cid);
                if (target.ws.ip && target.ws.ip !== ws.ip) room.banned.add('ip:' + target.ws.ip); // niet de host zelf buitensluiten
            }
            send(target.ws, { type: 'error', text: ban ? 'Je bent uit deze party verbannen' : 'Je bent uit deze party gezet' });
            leave(target.ws);
            send(target.ws, { type: 'left' });
            broadcast(room, { type: 'notice', text: ban ? `${target.name} is verbannen` : `${target.name} is eruit gezet` });
            break;
        }
        case 'chat':
            if (!room) return;
            if (!allowed(ws, 'chat', 5, 10_000)) {
                send(ws, { type: 'notice', text: 'Relax nigga' });
                return;
            }
            broadcast(room, { type: 'chat', by: member.name, text: String(msg.text || '').slice(0, 300) });
            break;
        case 'ping':
            send(ws, { type: 'pong', t: msg.t, serverTime: now() });
            break;
    }
};

const server = http.createServer((req, res) => {
    res.writeHead(200, { 'Content-Type': 'text/plain', 'Access-Control-Allow-Origin': '*' });
    res.end(`party server ok — ${rooms.size} rooms\n`);
});

// Max 64 KB per bericht (standaard 100 MB: één groot bericht kon de gratis server laten vastlopen)
const wss = new WebSocketServer({ server, maxPayload: 64 * 1024 });

wss.on('connection', (ws, req) => {
    ws.ip = clientIp(req);
    const open = (connsByIp.get(ws.ip) || 0) + 1;
    if (open > MAX_CONN_PER_IP) {
        ws.close(1008, 'Te veel verbindingen');
        return;
    }
    connsByIp.set(ws.ip, open);
    ws.id = String(nextId++);
    ws.isAlive = true;
    ws.tokens = MSG_BURST;
    ws.refill = now();
    ws.dropped = 0;
    ws.on('pong', () => { ws.isAlive = true; });
    ws.on('message', (data) => {
        // Maximaal ~15 berichten per seconde; wie blijft spammen wordt eruit gegooid
        const t = now();
        ws.tokens = Math.min(MSG_BURST, ws.tokens + ((t - ws.refill) / 1000) * MSG_PER_SEC);
        ws.refill = t;
        if (ws.tokens < 1) {
            if (++ws.dropped > 200) ws.terminate();
            return;
        }
        ws.tokens -= 1;
        let msg;
        try { msg = JSON.parse(data); } catch { return; }
        if (!msg || typeof msg.type !== 'string') return;
        // Eén raar bericht mag nooit de hele server (en alle parties) laten crashen
        try { handle(ws, msg); } catch (e) { console.error('Fout bij bericht', msg.type, e && e.message); }
    });
    ws.on('close', () => {
        leave(ws);
        const left = (connsByIp.get(ws.ip) || 1) - 1;
        if (left <= 0) connsByIp.delete(ws.ip); else connsByIp.set(ws.ip, left);
    });
});

// Dode verbindingen opruimen
setInterval(() => {
    for (const ws of wss.clients) {
        if (!ws.isAlive) { ws.terminate(); continue; }
        ws.isAlive = false;
        ws.ping();
    }
}, 30000);

// Laatste vangnet: server blijft draaien bij een onverwachte fout
process.on('uncaughtException', (e) => console.error('Onverwachte fout:', e && e.message));

if (require.main === module) {
    server.listen(PORT, () => console.log(`Party server op poort ${PORT}`));
}

module.exports = { server, rooms };
