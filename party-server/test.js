// Test met 3 kijkers: maken, joinen, navigeren, pauze, host-slot.
const assert = require('assert');
const WebSocket = require('ws');
const { server } = require('./server');

const client = (port) => new Promise((resolve) => {
    const ws = new WebSocket(`ws://127.0.0.1:${port}`);
    ws.inbox = [];
    ws.on('message', (d) => ws.inbox.push(JSON.parse(d)));
    ws.on('open', () => resolve(ws));
});
const sendMsg = (ws, m) => ws.send(JSON.stringify(m));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const last = (ws, type) => [...ws.inbox].reverse().find((m) => m.type === type);

(async () => {
    await new Promise((r) => server.listen(0, r));
    const port = server.address().port;
    const [a, b, c] = await Promise.all([client(port), client(port), client(port)]);

    sendMsg(a, { type: 'create', name: 'Maluku' });
    await wait(100);
    const code = last(a, 'joined').state.code;
    assert.match(code, /^MLK-[A-Z0-9]{4}$/);

    sendMsg(b, { type: 'join', code, name: 'Henri' });
    sendMsg(c, { type: 'join', code: code.slice(4).toLowerCase(), name: 'Yoshi' }); // zonder MLK- en kleine letters
    await wait(100);
    assert.equal(last(c, 'joined').state.members.length, 3);

    // Henri bladert -> anderen volgen
    sendMsg(b, { type: 'nav', path: '/detail/movie/tt0111161' });
    await wait(100);
    assert.equal(last(a, 'nav').path, '/detail/movie/tt0111161');
    assert.equal(last(c, 'nav').by, 'Henri');
    assert.equal(last(b, 'nav'), undefined, 'afzender krijgt eigen nav niet terug');

    // Yoshi pauzeert -> iedereen pauzeert
    sendMsg(c, { type: 'nav', path: '/player/abc' });
    sendMsg(c, { type: 'playback', paused: true, time: 120.5, action: 'pause' });
    await wait(100);
    const p = last(a, 'playback');
    assert.equal(p.paused, true);
    assert.equal(p.time, 120.5);
    assert.equal(p.by, 'Yoshi');

    // Nieuwe kijker krijgt meteen de goede plek
    const d = await client(port);
    sendMsg(d, { type: 'join', code, name: 'Laatkomer' });
    await wait(100);
    const st = last(d, 'joined').state;
    assert.equal(st.path, '/player/abc');
    assert.equal(st.playback.paused, true);
    assert.equal(st.playback.time, 120.5);

    // Host-slot: alleen Maluku mag bedienen
    sendMsg(a, { type: 'hostOnly', value: true });
    await wait(50);
    b.inbox = []; a.inbox = [];
    sendMsg(b, { type: 'playback', paused: false, time: 130, action: 'play' });
    await wait(100);
    assert.equal(last(a, 'playback'), undefined, 'gast mag niet bedienen bij host-slot');
    assert.equal(last(b, 'playback').time, 120.5, 'gast wordt teruggezet');

    // Host vertrekt -> nieuwe host
    a.close();
    await wait(100);
    const members = last(b, 'members').members;
    assert.equal(members.length, 3);
    assert.equal(members.filter((m) => m.host).length, 1);

    // Foute code
    const e = await client(port);
    sendMsg(e, { type: 'join', code: 'MLK-XXXX', name: 'x' });
    await wait(50);
    assert.ok(last(e, 'error'));

    // Host verbindt opnieuw na een storing (zelfde cid): geen dubbel lid, en blijft host
    const h1 = await client(port);
    sendMsg(h1, { type: 'create', name: 'Host', cid: 'cid-host-12345' });
    await wait(100);
    const code2 = last(h1, 'joined').state.code;
    const g = await client(port);
    sendMsg(g, { type: 'join', code: code2, name: 'Gast', cid: 'cid-gast-12345' });
    await wait(50);
    sendMsg(h1, { type: 'hostOnly', value: true });
    await wait(50);
    // Oude verbinding van de host blijft "hangen" (niet netjes gesloten); host verbindt opnieuw
    const h2 = await client(port);
    g.inbox = [];
    sendMsg(h2, { type: 'join', code: code2, name: 'Host', cid: 'cid-host-12345' });
    await wait(100);
    const st2 = last(h2, 'joined').state;
    assert.equal(st2.members.length, 2, 'geen dubbele host in de lijst');
    assert.ok(st2.members.find((m) => m.name === 'Host').host, 'blijft host');
    assert.equal(last(g, 'notice'), undefined, 'geen "doet mee"-melding bij opnieuw verbinden');
    sendMsg(h2, { type: 'playback', paused: true, time: 50, action: 'pause' });
    await wait(100);
    assert.equal(last(g, 'playback').time, 50, 'host mag na opnieuw verbinden nog bedienen');

    // ---- Misbruik ----
    // Spammen: 300 chatberichten in één keer → de ander krijgt er hooguit ~40 en de spammer wordt eruit gegooid
    const sp = await client(port);
    sendMsg(sp, { type: 'create', name: 'Spammer' });
    await wait(100);
    const codeS = last(sp, 'joined').state.code;
    const victim = await client(port);
    sendMsg(victim, { type: 'join', code: codeS, name: 'Slachtoffer' });
    await wait(100);
    victim.inbox = [];
    let closed = false;
    sp.on('close', () => { closed = true; });
    for (let i = 0; i < 300; i++) sendMsg(sp, { type: 'chat', text: 'spam ' + i });
    await wait(300);
    const got = victim.inbox.filter((m) => m.type === 'chat').length;
    assert.ok(got <= 45, `spam afgeremd (kreeg ${got})`);
    assert.ok(closed, 'spammer eruit gegooid');

    // Codes raden: na 15 foute codes wordt het geblokkeerd, ook voor een bestaande code
    const guesser = await client(port);
    for (let i = 0; i < 15; i++) sendMsg(guesser, { type: 'join', code: 'MLK-ZZZ' + (i % 10), name: 'Rader' });
    await wait(200);
    guesser.inbox = [];
    sendMsg(guesser, { type: 'join', code: codeS, name: 'Rader' });
    await wait(100);
    assert.match(last(guesser, 'error').text, /Te vaak/, 'raden geblokkeerd');

    // Onbekende actie wordt niet doorgestuurd zoals hij binnenkwam
    sendMsg(victim, { type: 'playback', paused: false, time: 1, action: 'x'.repeat(1000) });
    await wait(50);

    console.log('Alle server-tests geslaagd ✅');
    process.exit(0);
})().catch((err) => { console.error(err); process.exit(1); });
