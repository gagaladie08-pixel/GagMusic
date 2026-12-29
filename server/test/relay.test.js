import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import WebSocket from 'ws';
import { startRelay, CODE_ALPHABET, CODE_LENGTH, HEADER_BYTES, MAX_MEMBERS } from '../relay.js';

let relay;
const open = [];
before(async () => { relay = await startRelay({ port: 0, host: '127.0.0.1', now: () => 1_700_000_000_000 }); });
after(async () => { for (const c of open) c.ws.terminate(); await relay.close(); });

/** Petit client de test : garde les messages reçus et permet d'attendre le suivant d'un type donné. */
async function connect() {
  const ws = new WebSocket(`ws://127.0.0.1:${relay.port}`);
  const client = { ws, texts: [], binaries: [], waiters: [] };
  ws.on('message', (data, isBinary) => {
    if (isBinary) client.binaries.push(data);
    else {
      const message = JSON.parse(data.toString());
      client.texts.push(message);
      client.waiters = client.waiters.filter((w) => !(w.type === message.t && (w.resolve(message), true)));
    }
  });
  client.send = (message) => ws.send(JSON.stringify(message));
  client.next = (type) => new Promise((resolve, reject) => {
    const index = client.texts.findIndex((m) => m.t === type);
    if (index >= 0) return resolve(client.texts.splice(index, 1)[0]);
    const timer = setTimeout(() => reject(new Error(`pas de message "${type}"`)), 2000);
    client.waiters.push({ type, resolve: (m) => { clearTimeout(timer); client.texts.splice(client.texts.indexOf(m), 1); resolve(m); } });
  });
  open.push(client);
  await new Promise((resolve) => ws.once('open', resolve));
  return client;
}
const pause = (ms = 80) => new Promise((resolve) => setTimeout(resolve, ms));

async function newRoom() {
  const host = await connect();
  host.send({ t: 'create', name: 'Awa' });
  const created = await host.next('created');
  return { host, code: created.code, created };
}

test('créer une session donne un code de 5 caractères sans caractères ambigus', async () => {
  const { created } = await newRoom();
  assert.equal(created.code.length, CODE_LENGTH);
  assert.ok([...created.code].every((c) => CODE_ALPHABET.includes(c)));
  assert.deepEqual(created.members.map((m) => [m.name, m.isHost]), [['Awa', true]]);
});

test('un code inconnu ou mal formé est refusé', async () => {
  const guest = await connect();
  guest.send({ t: 'join', code: 'AB', name: 'Bob' });
  assert.equal((await guest.next('error')).reason, 'bad_code');
  guest.send({ t: 'join', code: 'ZZZZZ', name: 'Bob' });
  assert.equal((await guest.next('error')).reason, 'not_found');
});

test('un invité rejoint, et l\'hôte voit la liste mise à jour', async () => {
  const { host, code } = await newRoom();
  const guest = await connect();
  guest.send({ t: 'join', code: code.toLowerCase(), name: 'Bob' });
  const joined = await guest.next('joined');
  assert.equal(joined.members.length, 2);
  const update = await host.next('members');
  assert.deepEqual(update.members.map((m) => m.name).sort(), ['Awa', 'Bob']);
});

test('le son de l\'hôte arrive aux invités avec heure et numéro de trame', async () => {
  const { host, code } = await newRoom();
  const guests = [await connect(), await connect()];
  for (const g of guests) { g.send({ t: 'join', code, name: 'x' }); await g.next('joined'); }
  const frameA = Buffer.from([0xff, 0xf1, 1, 2, 3]);
  const frameB = Buffer.from([0xff, 0xf1, 9, 9]);
  host.ws.send(frameA);
  host.ws.send(frameB);
  await pause();
  for (const g of guests) {
    assert.equal(g.binaries.length, 2);
    const [a, b] = g.binaries;
    assert.equal(a.readBigUInt64BE(0), 1_700_000_000_000n);
    assert.equal(a.readUInt32BE(8), 0);
    assert.equal(b.readUInt32BE(8), 1);
    assert.deepEqual([...a.subarray(HEADER_BYTES)], [...frameA]);
    assert.deepEqual([...b.subarray(HEADER_BYTES)], [...frameB]);
  }
});

test('un invité ne peut pas envoyer de son aux autres', async () => {
  const { host, code } = await newRoom();
  const guest = await connect();
  const other = await connect();
  for (const g of [guest, other]) { g.send({ t: 'join', code, name: 'x' }); await g.next('joined'); }
  guest.ws.send(Buffer.from([1, 2, 3]));
  await pause();
  assert.equal(host.binaries.length, 0);
  assert.equal(other.binaries.length, 0);
});

test('la salle est complète à 5 personnes', async () => {
  const { code } = await newRoom();
  for (let i = 0; i < MAX_MEMBERS - 1; i++) {
    const g = await connect();
    g.send({ t: 'join', code, name: `g${i}` });
    await g.next('joined');
  }
  const late = await connect();
  late.send({ t: 'join', code, name: 'trop tard' });
  assert.equal((await late.next('error')).reason, 'full');
});

test('quand un invité part, une place se libère et les autres le voient', async () => {
  const { host, code } = await newRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob' });
  await guest.next('joined');
  await host.next('members');
  guest.ws.close();
  const update = await host.next('members');
  assert.deepEqual(update.members.map((m) => m.name), ['Awa']);
});

test('quand l\'hôte part, la session se termine pour tous et le code disparaît', async () => {
  const { host, code } = await newRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob' });
  await guest.next('joined');
  host.ws.close();
  await guest.next('ended');
  const late = await connect();
  late.send({ t: 'join', code, name: 'Tard' });
  assert.equal((await late.next('error')).reason, 'not_found');
});

test('on ne peut pas être dans deux sessions à la fois', async () => {
  const { host } = await newRoom();
  host.send({ t: 'create', name: 'Encore' });
  assert.equal((await host.next('error')).reason, 'busy');
});

test('ping répond avec l\'heure du serveur', async () => {
  const c = await connect();
  c.send({ t: 'ping', c: 42 });
  const pong = await c.next('pong');
  assert.equal(pong.c, 42);
  assert.equal(pong.s, 1_700_000_000_000);
});

test('un message illisible est refusé sans faire tomber le serveur', async () => {
  const c = await connect();
  c.ws.send('pas du json');
  assert.equal((await c.next('error')).reason, 'bad_request');
  c.send({ t: 'inconnu' });
  assert.equal((await c.next('error')).reason, 'bad_request');
});

test('qui devine des codes au hasard est coupé après quelques essais', async () => {
  const c = await connect();
  const closed = new Promise((resolve) => c.ws.once('close', resolve));
  for (let i = 0; i < 6; i++) c.send({ t: 'join', code: 'ZZZZZ', name: 'x' });
  await closed;
});

test('la page d\'accueil répond, pour les hébergeurs qui vérifient que le service vit', async () => {
  const response = await fetch(`http://127.0.0.1:${relay.port}/`);
  assert.equal(response.status, 200);
  assert.match(await response.text(), /relay ok/);
});

// ---- mot de passe de session ----

async function protectedRoom(password = 'secret') {
  const host = await connect();
  host.send({ t: 'create', name: 'Awa', password });
  const { code } = await host.next('created');
  return { host, code };
}

test('une session protégée refuse un invité sans mot de passe ou avec un mauvais', async () => {
  const { code } = await protectedRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob' });
  assert.equal((await guest.next('error')).reason, 'wrong_password');
  guest.send({ t: 'join', code, name: 'Bob', password: 'autre' });
  assert.equal((await guest.next('error')).reason, 'wrong_password');
});

test('une session protégée accepte le bon mot de passe', async () => {
  const { host, code } = await protectedRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob', password: 'secret' });
  assert.equal((await guest.next('joined')).members.length, 2);
  assert.deepEqual((await host.next('members')).members.map((m) => m.name).sort(), ['Awa', 'Bob']);
});

test('sans mot de passe à la création, tout le monde peut entrer, même en en envoyant un', async () => {
  const { code } = await newRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob', password: 'inutile' });
  await guest.next('joined');
});

test('le mot de passe n\'est jamais renvoyé aux invités', async () => {
  const { host, code } = await protectedRoom('tres-secret');
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob', password: 'tres-secret' });
  await guest.next('joined');
  await pause();
  const everything = JSON.stringify([host.texts, guest.texts]);
  assert.ok(!everything.includes('tres-secret'));
});

test('un mot de passe faux ne révèle pas si la salle est pleine', async () => {
  const { code } = await protectedRoom();
  for (let i = 0; i < MAX_MEMBERS - 1; i++) {
    const g = await connect();
    g.send({ t: 'join', code, name: `g${i}`, password: 'secret' });
    await g.next('joined');
  }
  const intruder = await connect();
  intruder.send({ t: 'join', code, name: 'x', password: 'faux' });
  assert.equal((await intruder.next('error')).reason, 'wrong_password');
});

// ---- morceau en cours ----

const trackMessage = { t: 'track', id: 'm1', title: 'Titre', artist: 'Artiste', durationMs: 215000, cover: 'QUJD', lyrics: 'ligne 1\nligne 2', timing: '0:1000' };

async function roomWithGuest() {
  const { host, code } = await newRoom();
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob' });
  await guest.next('joined');
  return { host, guest, code };
}

test('le morceau de l\'hôte arrive aux invités, daté par le serveur', async () => {
  const { host, guest } = await roomWithGuest();
  host.send(trackMessage);
  const track = await guest.next('track');
  assert.equal(track.title, 'Titre');
  assert.equal(track.artist, 'Artiste');
  assert.equal(track.durationMs, 215000);
  assert.equal(track.cover, 'QUJD');
  assert.equal(track.lyrics, 'ligne 1\nligne 2');
  assert.equal(track.s, 1_700_000_000_000);
});

test('l\'état du lecteur arrive aux invités', async () => {
  const { host, guest } = await roomWithGuest();
  host.send({ t: 'playback', playing: true, positionMs: 12345.9, durationMs: 215000 });
  const state = await guest.next('playback');
  assert.deepEqual([state.playing, state.positionMs, state.durationMs], [true, 12345, 215000]);
});

test('un invité qui arrive après voit le dernier morceau et le dernier état', async () => {
  const { host, code } = await newRoom();
  host.send(trackMessage);
  await pause(250);
  host.send({ t: 'playback', playing: true, positionMs: 5000, durationMs: 215000 });
  await pause(250);
  const late = await connect();
  late.send({ t: 'join', code, name: 'Tard' });
  await late.next('joined');
  assert.equal((await late.next('track')).title, 'Titre');
  assert.equal((await late.next('playback')).positionMs, 5000);
});

test('un nouveau morceau efface l\'ancien état du lecteur', async () => {
  const { host, code } = await newRoom();
  host.send(trackMessage);
  await pause(250);
  host.send({ t: 'playback', playing: true, positionMs: 5000, durationMs: 215000 });
  await pause(250);
  host.send({ ...trackMessage, title: 'Autre' });
  await pause(250);
  const late = await connect();
  late.send({ t: 'join', code, name: 'Tard' });
  await late.next('joined');
  assert.equal((await late.next('track')).title, 'Autre');
  await pause();
  assert.equal(late.texts.filter((m) => m.t === 'playback').length, 0);
});

test('seul l\'hôte peut changer le morceau', async () => {
  const { host, guest } = await roomWithGuest();
  const other = await connect();
  guest.send({ ...trackMessage, title: 'Pirate' });
  other.send({ ...trackMessage, title: 'Pirate' });
  await pause();
  assert.equal(host.texts.filter((m) => m.t === 'track').length, 0);
  assert.equal(guest.texts.filter((m) => m.t === 'track').length, 0);
});

test('une pochette trop grosse est écartée mais le morceau passe', async () => {
  const { host, guest } = await roomWithGuest();
  host.send({ ...trackMessage, cover: 'A'.repeat(200_000) });
  const track = await guest.next('track');
  assert.equal(track.cover, '');
  assert.equal(track.title, 'Titre');
});

test('les champs inconnus ne sont pas retransmis et les textes sont bornés', async () => {
  const { host, guest } = await roomWithGuest();
  host.send({ ...trackMessage, title: 'T'.repeat(500), secret: 'x', t2: 'y' });
  const track = await guest.next('track');
  assert.equal(track.title.length, 200);
  assert.equal(track.secret, undefined);
  assert.deepEqual(Object.keys(track).sort(), ['artist', 'cover', 'durationMs', 'id', 'lyrics', 's', 't', 'timing', 'title']);
});

test('un hôte qui inonde d\'états de lecture est ralenti', async () => {
  const { host, guest } = await roomWithGuest();
  for (let i = 0; i < 20; i++) host.send({ t: 'playback', playing: true, positionMs: i, durationMs: 1000 });
  await pause(300);
  assert.ok(guest.texts.filter((m) => m.t === 'playback').length < 20);
});

test('un message écrit arrive à tout le monde, avec le nom donné par le serveur', async () => {
  const { host, guest } = await roomWithGuest();
  guest.send({ t: 'chat', text: '  Salut   à tous  ', name: 'Pirate', from: 'xxxx' });
  const atHost = await host.next('chat');
  const atGuest = await guest.next('chat'); // l'expéditeur le reçoit aussi
  assert.equal(atHost.text, 'Salut à tous');
  assert.equal(atHost.name, 'Bob');
  assert.notEqual(atHost.from, 'xxxx');
  assert.deepEqual(atGuest, atHost);
});

test('un message vide, trop long ou hors session est traité sans danger', async () => {
  const { host, guest } = await roomWithGuest();
  guest.send({ t: 'chat', text: '   ' });
  guest.send({ t: 'chat', text: 42 });
  guest.send({ t: 'chat', text: 'x'.repeat(2000) });
  const only = await host.next('chat');
  assert.equal(only.text.length, 500);
  await pause();
  assert.equal(host.texts.filter((m) => m.t === 'chat').length, 0);

  const alone = await connect();
  alone.send({ t: 'chat', text: 'personne ne m\'écoute' });
  await pause();
  assert.equal(alone.texts.filter((m) => m.t === 'chat').length, 0);
});

test('trop de messages d\'affilée : les suivants sont ignorés', async () => {
  const { host, guest } = await roomWithGuest();
  for (let i = 0; i < 9; i++) guest.send({ t: 'chat', text: `m${i}` });
  await pause(200);
  const received = host.texts.filter((m) => m.t === 'chat');
  assert.equal(received.length, 5);
  assert.deepEqual(received.map((m) => m.text), ['m0', 'm1', 'm2', 'm3', 'm4']);
});

test('un nouvel arrivant reçoit les derniers messages dans l\'ordre', async () => {
  const { host, code } = await newRoom();
  host.send({ t: 'chat', text: 'premier' });
  host.send({ t: 'chat', text: 'second' });
  await host.next('chat'); await host.next('chat');
  const late = await connect();
  late.send({ t: 'join', code, name: 'Retard' });
  await late.next('joined');
  const first = await late.next('chat');
  const second = await late.next('chat');
  assert.deepEqual([first.text, second.text], ['premier', 'second']);
  assert.ok(second.n > first.n);
});

test('l\'historique est limité aux 30 derniers messages', async () => {
  const { host, code } = await newRoom();
  const talker = await connect();
  talker.send({ t: 'join', code, name: 'Bavard' });
  await talker.next('joined');
  // 5 par fenêtre de 5 s et par personne : on alterne avec 7 expéditeurs fictifs impossibles ici,
  // donc on remplit l'historique en plusieurs fois, en attendant que la fenêtre se libère.
  const late = await connect();
  let sent = 0;
  while (sent < 32) {
    const sender = sent % 2 === 0 ? host : talker;
    sender.send({ t: 'chat', text: `n${sent}` });
    sent++;
    if (sent % 8 === 0) await pause(100);
  }
  await pause(300);
  late.send({ t: 'join', code, name: 'Retard' });
  await late.next('joined');
  await pause(150);
  const lines = late.texts.filter((m) => m.t === 'chat');
  assert.ok(lines.length <= 30);
  assert.ok(lines.length > 0);
});

// ---- Terrain d'Entente -----------------------------------------------------------

/** Une session d'entente de `size` personnes : [créateur, ...autres] et leurs identifiants. */
async function entente(size) {
  const creator = await connect();
  creator.send({ t: 'create', mode: 'entente', name: 'P0' });
  const created = await creator.next('created');
  const people = [creator];
  const ids = [created.id];
  for (let i = 1; i < size; i++) {
    const guest = await connect();
    guest.send({ t: 'join', mode: 'entente', code: created.code, name: `P${i}` });
    ids.push((await guest.next('joined')).id);
    people.push(guest);
  }
  await pause();
  for (const p of people) p.texts.length = 0;
  return { people, ids, code: created.code };
}

test('entente : une Listening Party simple ne peut pas la rejoindre', async () => {
  const { code } = await entente(1);
  const old = await connect();
  old.send({ t: 'join', code, name: 'Ancien' });
  assert.equal((await old.next('error')).reason, 'not_found');
});

test('entente : le diffuseur passe d\'un membre à l\'autre', async () => {
  const { people: [a, b, c], ids } = await entente(3);
  b.ws.send(Buffer.from([1]));
  await pause();
  assert.equal(a.binaries.length + c.binaries.length, 0);
  a.send({ t: 'handoff', to: ids[1] });
  assert.equal((await c.next('dj')).id, ids[1]);
  b.ws.send(Buffer.from([2]));
  b.send({ t: 'track', id: 'x', title: 'Halo' });
  assert.equal((await a.next('track')).title, 'Halo');
  await pause();
  assert.equal(a.binaries.length, 1);
  assert.equal(c.binaries.length, 1);
  assert.equal(b.binaries.length, 0);
});

test('entente : les titres partagés ne vont qu\'au coordinateur, la liste va à tous', async () => {
  const { people: [a, b, c], ids, code } = await entente(3);
  b.send({ t: 'share', titles: [{ title: 'Halo', artist: 'Beyonce', plays: 4, path: '/secret' }] });
  const share = await a.next('share');
  assert.deepEqual(share.titles, [{ title: 'Halo', artist: 'Beyonce', plays: 4 }]);
  assert.equal(share.from, ids[1]);
  a.send({ t: 'list', entries: [{ key: 'k', title: 'Halo', artist: 'Beyonce', owners: [ids[1]], owner: ids[1], part: 'SIGNATURE' }] });
  assert.equal((await c.next('list')).entries.length, 1);
  assert.ok(!c.texts.some((m) => m.t === 'share'));
  const late = await connect();
  late.send({ t: 'join', mode: 'entente', code, name: 'Tard' });
  assert.equal((await late.next('list')).entries[0].title, 'Halo');
});

test('entente : passer demande plus de la moitié des présents', async () => {
  const { people: [a, b, c, d] } = await entente(4);
  a.send({ t: 'skip' });
  b.send({ t: 'skip' });
  b.send({ t: 'skip' });
  await pause();
  assert.ok(!d.texts.some((m) => m.t === 'skipped'));
  c.send({ t: 'skip' });
  await d.next('skipped');
});

test('entente : la session continue sans le créateur tant qu\'il reste deux personnes', async () => {
  const { people: [a, b, c], ids } = await entente(3);
  a.ws.close();
  const update = await c.next('members');
  assert.deepEqual(update.members.map((m) => [m.id, m.isHost]), [[ids[1], true], [ids[2], false]]);
  assert.equal((await c.next('dj')).id, ids[1]);
  assert.ok(!c.texts.some((m) => m.t === 'ended'));
  // Plus qu'une personne après ce départ : la session se termine.
  b.ws.close();
  await c.next('ended');
  const fresh = await entente(2);
  fresh.people[0].ws.close();
  await fresh.people[1].next('ended');
});

test('un vocal arrive chez tout le monde, et est marqué ancien pour un nouvel arrivant', async () => {
  const { host, code, created } = await newRoom();
  assert.equal(created.voice, true);
  const guest = await connect();
  guest.send({ t: 'join', code, name: 'Bob' });
  await guest.next('joined');
  host.send({ t: 'voice', data: 'AAAA', ms: 99_000 });
  const line = await guest.next('chat');
  assert.deepEqual([line.voice, line.ms, line.name, line.old], ['AAAA', 60_000, 'Awa', undefined]);
  const late = await connect();
  late.send({ t: 'join', code, name: 'Issa' });
  assert.equal((await late.next('chat')).old, true);
});

test('un vocal d\'une minute passe', async () => {
  const { host } = await newRoom();
  host.send({ t: 'voice', data: 'A'.repeat(300_000), ms: 60_000 });
  assert.equal((await host.next('chat')).voice.length, 300_000);
});

test('un vocal trop gros ou mal formé est ignoré', async () => {
  const { host } = await newRoom();
  host.send({ t: 'voice', data: 'A'.repeat(370_000), ms: 1000 });
  host.send({ t: 'voice', data: '<x>', ms: 1000 });
  host.send({ t: 'chat', text: 'ok' });
  assert.equal((await host.next('chat')).text, 'ok');
});

test('après une coupure, hôte et invité reprennent leur place avec leur jeton', async () => {
  const host = await connect();
  host.send({ t: 'create', name: 'Awa', resume: true, password: 'secret' });
  const created = await host.next('created');
  const guest = await connect();
  guest.send({ t: 'join', code: created.code, name: 'Bob', password: 'secret', resume: true });
  const joined = await guest.next('joined');
  assert.ok(created.token && joined.token);

  host.ws.terminate(); // coupure réseau : pas de fermeture propre
  const back = await connect();
  back.send({ t: 'resume', code: created.code, token: created.token });
  const resumed = await back.next('resumed');
  assert.equal(resumed.id, created.id);
  assert.deepEqual(resumed.members.map((m) => m.name), ['Awa', 'Bob']);

  guest.ws.terminate();
  const again = await connect();
  again.send({ t: 'resume', code: created.code, token: joined.token });
  assert.equal((await again.next('resumed')).id, joined.id);

  back.ws.close(1000); // départ volontaire : la session se termine tout de suite
  await again.next('ended');
});

test('un jeton inconnu ne reprend rien, et la place expire après le délai', async () => {
  const short = await startRelay({ port: 0, host: '127.0.0.1', graceMs: 50 });
  const { default: WebSocket } = await import('ws');
  const open_ = () => new Promise((resolve) => {
    const ws = new WebSocket(`ws://127.0.0.1:${short.port}`);
    const got = [];
    ws.on('message', (d) => got.push(JSON.parse(d)));
    ws.on('open', () => resolve({ ws, got }));
  });
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));
  const host = await open_();
  host.ws.send(JSON.stringify({ t: 'create', name: 'Awa', resume: true }));
  await wait(100);
  const other = await open_();
  other.ws.send(JSON.stringify({ t: 'resume', code: host.got[0].code, token: 'faux' }));
  await wait(100);
  assert.equal(other.got[0].reason, 'not_found');
  host.ws.terminate();
  await wait(200);
  assert.equal(short.roomCount(), 0);
  other.ws.terminate();
  await short.close();
});

test('les messages disent qui rejoint, quitte, est coupé et revient ; les invités savent si l\'hôte est coupé', async () => {
  const host = await connect();
  host.send({ t: 'create', name: 'Awa', resume: true });
  const created = await host.next('created');
  const guest = await connect();
  guest.send({ t: 'join', code: created.code, name: 'Bob', resume: true });
  assert.equal((await guest.next('notice')).kind, 'joined');
  assert.equal((await host.next('notice')).name, 'Bob');

  host.ws.terminate();
  assert.equal((await guest.next('notice')).kind, 'lost');
  assert.equal((await guest.next('host')).away, true);
  const back = await connect();
  back.send({ t: 'resume', code: created.code, token: created.token });
  assert.equal((await guest.next('host')).away, false);
  assert.equal((await guest.next('notice')).kind, 'back');

  guest.ws.close(1000);
  let line = await back.next('notice');
  while (line.kind !== 'left') line = await back.next('notice');
  assert.equal(line.name, 'Bob');
});

test('une réaction va à tous, et un membre coupé est signalé dans la liste', async () => {
  const host = await connect();
  host.send({ t: 'create', name: 'Awa', resume: true });
  const created = await host.next('created');
  const guest = await connect();
  guest.send({ t: 'join', code: created.code, name: 'Bob', resume: true });
  await guest.next('joined');
  await host.next('members');
  guest.send({ t: 'react', emoji: '🔥' });
  assert.equal((await host.next('react')).name, 'Bob');
  assert.equal((await guest.next('react')).emoji, '🔥');
  guest.ws.terminate();
  const update = await host.next('members');
  assert.deepEqual(update.members.map((m) => Boolean(m.away)), [false, true]);
  host.ws.close(1000);
});
