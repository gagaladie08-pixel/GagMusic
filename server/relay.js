// Relais de la Listening Party : l'hôte envoie le son une seule fois, le serveur le redistribue.
//
// Protocole (WebSocket) :
//   texte JSON  : create / join / ping  (client -> serveur)
//                 track / playback  (hôte -> serveur : le morceau en cours et l'état du lecteur)
//                 created / joined / members / ended / error / pong  (serveur -> client)
//                 track / playback  (serveur -> invités, datés ; un nouvel arrivant reçoit les derniers)
//                 chat              (tout membre -> serveur -> tous, sans délai ; les 30 derniers sont rejoués aux arrivants)
//   binaire     : l'hôte envoie des trames AAC (ADTS) ; chaque invité reçoit
//                 [8 octets : heure du serveur en ms][4 octets : numéro de trame][trames ADTS]
//
// L'heure du serveur sert à synchroniser les invités entre eux : ils jouent la même trame au même
// instant, quel que soit le moment où elle leur est arrivée. Le relais ne décode ni ne garde le son.
import http from 'node:http';
import { createHash, randomInt, randomUUID, timingSafeEqual } from 'node:crypto';
import { WebSocketServer } from 'ws';

export const MAX_MEMBERS = 5;
export const CODE_LENGTH = 5;
// Ni I, L, O, 0 ni 1 : même alphabet que l'application.
export const CODE_ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';
export const HEADER_BYTES = 12;

const MAX_ROOMS = 200;
const MAX_FAILED_JOINS = 5;
const MAX_FRAME_BYTES = 256 * 1024;
const MAX_QUEUED_BYTES = 1_000_000; // au-delà, un invité trop lent saute des trames au lieu de tout ralentir
const HEARTBEAT_MS = 30_000;
const MAX_PASSWORD = 32;
const MAX_COVER_CHARS = 120_000; // une pochette réduite en base64 ; plus grosse, elle est écartée
const MIN_PLAYBACK_GAP_MS = 200;
const MAX_CHAT_CHARS = 500;
const CHAT_HISTORY = 30;      // derniers messages rejoués à un nouvel arrivant
const CHAT_WINDOW_MS = 5_000; // anti-inondation : 5 messages par fenêtre de 5 s et par personne
const CHAT_WINDOW_MAX = 5;

export const isValidCode = (code) =>
  typeof code === 'string' && code.length === CODE_LENGTH && [...code].every((c) => CODE_ALPHABET.includes(c));

const cleanName = (name, fallback) => {
  const text = typeof name === 'string' ? name.trim().replace(/\s+/g, ' ').slice(0, 24) : '';
  return text || fallback;
};

const digest = (text) => createHash('sha256').update(text).digest();
const text = (value, max) => (typeof value === 'string' ? value.slice(0, max) : '');
const count = (value) => (Number.isFinite(value) && value >= 0 ? Math.floor(value) : 0);

// Ce que les invités ont le droit de recevoir : des champs connus, de taille bornée, rien d'autre.
const cleanTrack = (m) => ({
  t: 'track',
  id: text(m.id, 200),
  title: text(m.title, 200),
  artist: text(m.artist, 200),
  durationMs: count(m.durationMs),
  cover: typeof m.cover === 'string' && m.cover.length <= MAX_COVER_CHARS ? m.cover : '',
  lyrics: text(m.lyrics, 30_000),
  timing: text(m.timing, 60_000),
});
const cleanPlayback = (m) => ({
  t: 'playback',
  playing: m.playing === true,
  positionMs: count(m.positionMs),
  durationMs: count(m.durationMs),
});

const generateCode = (taken) => {
  for (let attempt = 0; attempt < 50; attempt++) {
    let code = '';
    for (let i = 0; i < CODE_LENGTH; i++) code += CODE_ALPHABET[randomInt(CODE_ALPHABET.length)];
    if (!taken.has(code)) return code;
  }
  return null;
};

export function startRelay({ port = 0, host = '0.0.0.0', now = Date.now } = {}) {
  const rooms = new Map(); // code -> { code, host: client, guests: Map(id -> client), seq }

  const httpServer = http.createServer((req, res) => {
    // Les hébergeurs interrogent souvent "/" pour savoir si le service est vivant.
    res.writeHead(200, { 'content-type': 'text/plain; charset=utf-8' });
    res.end('GagMusic relay ok - messages\n');
  });
  const wss = new WebSocketServer({ server: httpServer, maxPayload: MAX_FRAME_BYTES });

  const send = (client, message) => {
    if (client.ws.readyState === 1) client.ws.send(JSON.stringify(message));
  };
  const membersOf = (room) => [
    { id: room.host.id, name: room.host.name, isHost: true },
    ...[...room.guests.values()].map((g) => ({ id: g.id, name: g.name, isHost: false })),
  ];
  const broadcastMembers = (room) => {
    const members = membersOf(room);
    for (const client of [room.host, ...room.guests.values()]) send(client, { t: 'members', members });
  };

  const leave = (client) => {
    const room = client.room;
    if (!room) return;
    client.room = null;
    if (room.host === client) {
      rooms.delete(room.code);
      for (const guest of room.guests.values()) {
        guest.room = null;
        send(guest, { t: 'ended' });
      }
    } else if (room.guests.delete(client.id)) {
      broadcastMembers(room);
    }
  };

  const onText = (client, raw) => {
    let message;
    try { message = JSON.parse(raw); } catch { return send(client, { t: 'error', reason: 'bad_request' }); }
    if (!message || typeof message !== 'object') return send(client, { t: 'error', reason: 'bad_request' });

    if (message.t === 'ping') return send(client, { t: 'pong', c: message.c ?? null, s: now() });

    if (message.t === 'create') {
      if (client.room) return send(client, { t: 'error', reason: 'busy' });
      if (rooms.size >= MAX_ROOMS) return send(client, { t: 'error', reason: 'busy' });
      const code = generateCode(rooms);
      if (!code) return send(client, { t: 'error', reason: 'busy' });
      client.name = cleanName(message.name, 'Hôte');
      const password = text(message.password, MAX_PASSWORD);
      const room = { code, host: client, guests: new Map(), seq: 0, password: password ? digest(password) : null, track: null, playback: null, chat: [], chatSeq: 0 };
      rooms.set(code, room);
      client.room = room;
      return send(client, { t: 'created', code, id: client.id, members: membersOf(room) });
    }

    if (message.t === 'join') {
      if (client.room) return send(client, { t: 'error', reason: 'busy' });
      const code = typeof message.code === 'string' ? message.code.toUpperCase() : '';
      const fail = (reason) => {
        send(client, { t: 'error', reason });
        // Quelqu'un qui essaie des codes au hasard est coupé au bout de quelques essais.
        if (++client.failedJoins >= MAX_FAILED_JOINS) client.ws.close(1008, 'trop d\'essais');
      };
      if (!isValidCode(code)) return fail('bad_code');
      const room = rooms.get(code);
      if (!room) return fail('not_found');
      if (room.password) {
        const given = digest(text(message.password, MAX_PASSWORD));
        if (!timingSafeEqual(given, room.password)) return fail('wrong_password');
      }
      if (1 + room.guests.size >= MAX_MEMBERS) return fail('full');
      client.name = cleanName(message.name, 'Invité');
      room.guests.set(client.id, client);
      client.room = room;
      send(client, { t: 'joined', code, id: client.id, members: membersOf(room) });
      broadcastMembers(room);
      // Un nouvel arrivant voit tout de suite le morceau en cours, sans attendre le prochain changement.
      if (room.track) send(client, room.track);
      if (room.playback) send(client, room.playback);
      for (const line of room.chat) send(client, line);
      return;
    }

    if (message.t === 'chat') {
      const room = client.room;
      if (!room) return;
      const body = typeof message.text === 'string' ? message.text.replace(/\s+/g, ' ').trim().slice(0, MAX_CHAT_CHARS) : '';
      if (!body) return;
      const at = performance.now();
      client.chatTimes = client.chatTimes.filter((time) => at - time < CHAT_WINDOW_MS);
      if (client.chatTimes.length >= CHAT_WINDOW_MAX) return; // trop de messages d'affilée : ignoré
      client.chatTimes.push(at);
      // Le nom vient du serveur, jamais du message : personne ne peut écrire au nom d'un autre.
      const line = { t: 'chat', n: room.chatSeq++, from: client.id, name: client.name, text: body, s: now() };
      room.chat.push(line);
      if (room.chat.length > CHAT_HISTORY) room.chat.shift();
      for (const member of [room.host, ...room.guests.values()]) send(member, line);
      return;
    }

    if (message.t === 'track' || message.t === 'playback') {
      const room = client.room;
      if (!room || room.host !== client) return; // seul l'hôte décide de ce qui est joué
      if (message.t === 'playback') {
        const at = performance.now();
        if (at - client.lastPlaybackAt < MIN_PLAYBACK_GAP_MS) return; // un hôte qui inonde est ignoré
        client.lastPlaybackAt = at;
      }
      const forwarded = message.t === 'track' ? cleanTrack(message) : cleanPlayback(message);
      forwarded.s = now();
      if (message.t === 'track') { room.track = forwarded; room.playback = null; } else room.playback = forwarded;
      for (const guest of room.guests.values()) send(guest, forwarded);
      return;
    }

    return send(client, { t: 'error', reason: 'bad_request' });
  };

  const onBinary = (client, data) => {
    const room = client.room;
    if (!room || room.host !== client || room.guests.size === 0) return; // seul l'hôte émet du son
    const header = Buffer.alloc(HEADER_BYTES);
    header.writeBigUInt64BE(BigInt(now()), 0);
    header.writeUInt32BE(room.seq++ >>> 0, 8);
    const packet = Buffer.concat([header, data]);
    for (const guest of room.guests.values()) {
      if (guest.ws.readyState !== 1) continue;
      if (guest.ws.bufferedAmount > MAX_QUEUED_BYTES) continue;
      guest.ws.send(packet, { binary: true });
    }
  };

  wss.on('connection', (ws) => {
    const client = { ws, id: randomUUID().slice(0, 8), name: '', room: null, failedJoins: 0, alive: true, lastPlaybackAt: -Infinity, chatTimes: [] };
    ws.on('pong', () => { client.alive = true; });
    ws.on('message', (data, isBinary) => (isBinary ? onBinary(client, data) : onText(client, data.toString())));
    ws.on('close', () => leave(client));
    ws.on('error', () => leave(client));
  });

  const heartbeat = setInterval(() => {
    for (const ws of wss.clients) {
      const client = [...rooms.values()].flatMap((r) => [r.host, ...r.guests.values()]).find((c) => c.ws === ws);
      if (client && !client.alive) { ws.terminate(); continue; }
      if (client) client.alive = false;
      ws.ping();
    }
  }, HEARTBEAT_MS);
  heartbeat.unref();

  return new Promise((resolve) => {
    httpServer.listen(port, host, () => {
      resolve({
        port: httpServer.address().port,
        roomCount: () => rooms.size,
        close: () => new Promise((done) => {
          clearInterval(heartbeat);
          for (const ws of wss.clients) ws.terminate();
          wss.close(() => httpServer.close(() => done()));
        }),
      });
    });
  });
}
