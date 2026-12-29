// Relais de la Listening Party : l'hôte envoie le son une seule fois, le serveur le redistribue.
//
// Protocole (WebSocket) :
//   texte JSON  : create / join / ping  (client -> serveur)
//                 track / playback  (hôte -> serveur : le morceau en cours et l'état du lecteur)
//                 created / joined / members / ended / error / pong  (serveur -> client)
//                 track / playback  (serveur -> invités, datés ; un nouvel arrivant reçoit les derniers)
//                 voice             (tout membre -> tous, sous forme de ligne 'chat' avec le son ; les 3 derniers sont rejoués)
//                 chat              (tout membre -> serveur -> tous, sans délai ; les 30 derniers sont rejoués aux arrivants)
//   resume            (membre coupé -> serveur, avec son jeton) -> resumed. Seuls les clients qui ont
//                     demandé « resume: true » à la création ou à l'arrivée gardent leur place pendant la coupure.
//   notice            (serveur -> tous) : un membre rejoint, quitte, est déconnecté ou revient
//   host              (serveur -> invités) : { away } l'hôte est coupé, ou de retour
//   react             (tout membre -> tous) : une réaction, jamais gardée
//   binaire     : l'hôte envoie des trames AAC (ADTS) ; chaque invité reçoit
//                 [8 octets : heure du serveur en ms][4 octets : numéro de trame][trames ADTS]
//
// Terrain d'Entente : create / join avec mode: 'entente'. La diffusion passe d'un membre à l'autre.
//   share   (membre -> coordinateur seulement, jamais gardé)     accept (membre) -> accepted (tous)
//   list    (coordinateur -> tous, gardée pour les arrivants)    handoff (coordinateur ou diffuseur) -> dj
//   skip    (membre) -> skipVotes puis skipped quand plus de la moitié des présents a voté
//   Le coordinateur est le créateur ; s'il part et qu'il reste deux personnes, un autre prend le relais.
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
const MAX_FRAME_BYTES = 384 * 1024;
const MAX_QUEUED_BYTES = 1_000_000; // au-delà, un invité trop lent saute des trames au lieu de tout ralentir
const HEARTBEAT_MS = 15_000; // une coupure est remarquée en 30 s au plus
const MAX_PASSWORD = 32;
const REACTIONS = ['❤️', '🔥', '😂', '👏'];
const REACTION_WINDOW_MAX = 10; // par fenêtre de 5 s et par personne
const RESUME_GRACE_MS = 90_000; // place gardée après une coupure réseau
const MAX_COVER_CHARS = 120_000; // une pochette réduite en base64 ; plus grosse, elle est écartée
const MIN_PLAYBACK_GAP_MS = 200;
const MAX_CHAT_CHARS = 500;
const CHAT_HISTORY = 30;      // derniers messages rejoués à un nouvel arrivant
const CHAT_WINDOW_MS = 5_000; // anti-inondation : 5 messages par fenêtre de 5 s et par personne
const CHAT_WINDOW_MAX = 5;
const MAX_VOICE_CHARS = 360_000; // vocal en base64 : 60 s en AAC mono tiennent largement
const MAX_VOICE_MS = 60_000;
const VOICES_KEPT = 3;        // au-delà, les anciens vocaux ne sont plus rejoués (mémoire du serveur)
const MAX_LIST = 60;          // 12 titres pour 5 personnes
const MAX_SHARE = 500;        // titres déclarés par une personne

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

const cleanShare = (titles) => (Array.isArray(titles) ? titles : []).slice(0, MAX_SHARE).map((e) => ({
  title: text(e?.title, 200), artist: text(e?.artist, 200), plays: count(e?.plays),
}));
const cleanList = (entries) => (Array.isArray(entries) ? entries : []).slice(0, MAX_LIST).map((e) => ({
  key: text(e?.key, 400),
  title: text(e?.title, 200),
  artist: text(e?.artist, 200),
  owners: (Array.isArray(e?.owners) ? e.owners : []).slice(0, MAX_MEMBERS).map((o) => text(o, 8)),
  owner: text(e?.owner, 8),
  part: text(e?.part, 20),
}));

const generateCode = (taken) => {
  for (let attempt = 0; attempt < 50; attempt++) {
    let code = '';
    for (let i = 0; i < CODE_LENGTH; i++) code += CODE_ALPHABET[randomInt(CODE_ALPHABET.length)];
    if (!taken.has(code)) return code;
  }
  return null;
};

export function startRelay({ port = 0, host = '0.0.0.0', now = Date.now, graceMs = RESUME_GRACE_MS } = {}) {
  const rooms = new Map(); // code -> { code, host: client, guests: Map(id -> client), seq }

  const httpServer = http.createServer((req, res) => {
    // Autorise Android à ouvrir les liens d'invitation directement dans l'application.
    if (req.url === '/.well-known/assetlinks.json') {
      res.writeHead(200, { 'content-type': 'application/json' });
      return res.end(JSON.stringify([{ relation: ['delegate_permission/common.handle_all_urls'], target: { namespace: 'android_app', package_name: 'com.gagmusic.app',
        sha256_cert_fingerprints: ['29:ED:92:05:6F:E6:BB:F5:73:3F:59:D3:74:F0:9F:81:47:29:76:D8:58:25:6B:E6:94:E2:3B:30:9E:CF:D9:D8'] } }]));
    }

    // Lien d'invitation : une adresse https, cliquable dans les messageries, qui ouvre l'application.
    const invite = /^\/j\/([A-Za-z0-9]{5})\/?$/.exec(req.url ?? '');
    const code = invite?.[1].toUpperCase();
    if (isValidCode(code)) {
      res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' });
      return res.end(`<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>GagMusic</title><body style="font-family:sans-serif;text-align:center;padding:48px 16px"><h1>${code}</h1><p><a href="gagmusic://join/${code}" style="font-size:20px">Ouvrir dans GagMusic</a></p><script>location.href='gagmusic://join/${code}'</script>`);
    }
    // Les hébergeurs interrogent souvent "/" pour savoir si le service est vivant.
    res.writeHead(200, { 'content-type': 'text/plain; charset=utf-8' });
    res.end('GagMusic relay ok - messages\n');
  });
  const wss = new WebSocketServer({ server: httpServer, maxPayload: MAX_FRAME_BYTES });

  const send = (client, message) => {
    if (client.ws.readyState === 1) client.ws.send(JSON.stringify(message));
  };
  const membersOf = (room) => [
    { id: room.host.id, name: room.host.name, isHost: true, ...(room.host.awayTimer && { away: true }) },
    ...[...room.guests.values()].map((g) => ({ id: g.id, name: g.name, isHost: false, ...(g.awayTimer && { away: true }) })),
  ];
  const broadcastMembers = (room) => {
    const members = membersOf(room);
    for (const client of [room.host, ...room.guests.values()]) send(client, { t: 'members', members });
  };

  const everyone = (room) => [room.host, ...room.guests.values()];
  // Qui diffuse : l'hôte d'une Listening Party, le propriétaire du titre dans un Terrain d'Entente.
  // Une ligne écrite par le serveur dans les messages (pas dans un Terrain d'Entente). Gardée comme les autres.
  const notice = (room, kind, name) => {
    if (room.entente) return;
    const line = { t: 'notice', n: room.chatSeq++, kind, name, s: now() };
    room.chat.push(line);
    if (room.chat.length > CHAT_HISTORY) room.chat.shift();
    for (const member of everyone(room)) send(member, line);
  };
  const tellHost = (room, away) => {
    for (const guest of room.guests.values()) send(guest, { t: 'host', away });
  };
  const djOf = (room) => (room.entente ? room.dj : room.host);
  const setDj = (room, member) => {
    if (room.dj === member) return;
    room.dj = member;
    room.track = null;
    room.playback = null;
    room.votes.clear();
    for (const m of everyone(room)) send(m, { t: 'dj', id: member.id });
  };
  const countVotes = (room) => {
    const present = everyone(room).length;
    const needed = Math.floor(present / 2) + 1;
    for (const m of everyone(room)) send(m, { t: 'skipVotes', votes: room.votes.size, needed });
    if (present >= 2 && room.votes.size >= needed) {
      room.votes.clear();
      for (const m of everyone(room)) send(m, { t: 'skipped' });
    }
  };
  const endRoom = (room) => {
    rooms.delete(room.code);
    for (const member of everyone(room)) {
      if (member.room !== room) continue;
      member.room = null;
      send(member, { t: 'ended' });
    }
  };
  const leaveEntente = (client, room) => {
    const wasCreator = room.host === client;
    if (wasCreator) {
      // Le coordinateur part : un autre reprend s'il reste au moins deux personnes.
      if (room.guests.size < 2) return endRoom(room);
      const [next] = room.guests.values();
      room.guests.delete(next.id);
      room.host = next;
    } else if (!room.guests.delete(client.id)) return;
    room.accepted.delete(client.id);
    room.votes.delete(client.id);
    broadcastMembers(room);
    if (room.dj === client) setDj(room, room.host);
    if (room.votes.size) countVotes(room);
  };

  // intentional : le membre est parti de lui-même (fermeture 1000), pas à cause du réseau.
  const leave = (client, intentional = false) => {
    const room = client.room;
    if (!room) return;
    if (!intentional && client.token) {
      if (client.awayTimer) return;
      client.awayTimer = setTimeout(() => leave(client, true), graceMs);
      client.awayTimer.unref();
      broadcastMembers(room);
      notice(room, 'lost', client.name);
      if (room.host === client) tellHost(room, true);
      return;
    }
    const wasAway = Boolean(client.awayTimer);
    clearTimeout(client.awayTimer);
    client.room = null;
    if (room.entente) return leaveEntente(client, room);
    if (room.host === client) {
      rooms.delete(room.code);
      for (const guest of room.guests.values()) {
        guest.room = null;
        send(guest, { t: 'ended' });
      }
    } else if (room.guests.delete(client.id)) {
      broadcastMembers(room);
      // Après « déconnecté », une place qui expire n'annonce rien de plus.
      if (!wasAway) notice(room, 'left', client.name);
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
      if (message.mode === 'entente') Object.assign(room, { entente: true, dj: client, list: null, accepted: new Set(), votes: new Set() });
      rooms.set(code, room);
      client.room = room;
      if (message.resume === true && !room.entente) client.token = randomUUID();
      return send(client, { t: 'created', ...(client.token && { token: client.token }), voice: true, code, id: client.id, members: membersOf(room), ...(room.entente && { mode: 'entente', dj: client.id }) });
    }

    // Aperçu avant de rejoindre. Une session protégée ne dit rien de plus que « protégée ».
    if (message.t === 'peek') {
      const code = typeof message.code === 'string' ? message.code.toUpperCase() : '';
      const room = rooms.get(code);
      if (!room || room.entente) {
        send(client, { t: 'error', reason: 'not_found' });
        if (++client.failedJoins >= MAX_FAILED_JOINS) client.ws.close(1008, 'trop d\'essais');
        return;
      }
      if (room.password) return send(client, { t: 'peek', protected: true });
      return send(client, { t: 'peek', protected: false, host: room.host.name, members: 1 + room.guests.size, title: room.track?.title ?? '', artist: room.track?.artist ?? '' });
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
      // Une application ne rejoint que le genre de session qu'elle a demandé.
      if (!room || Boolean(room.entente) !== (message.mode === 'entente')) return fail('not_found');
      if (room.password) {
        const given = digest(text(message.password, MAX_PASSWORD));
        if (!timingSafeEqual(given, room.password)) return fail('wrong_password');
      }
      if (1 + room.guests.size >= MAX_MEMBERS) return fail('full');
      client.name = cleanName(message.name, 'Invité');
      room.guests.set(client.id, client);
      client.room = room;
      if (message.resume === true && !room.entente) client.token = randomUUID();
      send(client, { t: 'joined', ...(client.token && { token: client.token }), voice: true, code, id: client.id, members: membersOf(room), ...(room.entente && { mode: 'entente', dj: room.dj.id }) });
      broadcastMembers(room);
      // Un nouvel arrivant voit tout de suite le morceau en cours, sans attendre le prochain changement.
      if (room.track) send(client, room.track);
      if (room.playback) send(client, room.playback);
      for (const line of room.chat) send(client, { ...line, old: true });
      if (room.host.awayTimer) send(client, { t: 'host', away: true });
      notice(room, 'joined', client.name);
      if (room.entente) {
        if (room.list) send(client, room.list);
        send(client, { t: 'accepted', ids: [...room.accepted] });
      }
      return;
    }

    // Retour après une coupure : le jeton remplace le mot de passe, et le membre garde son identité.
    if (message.t === 'resume') {
      if (client.room) return send(client, { t: 'error', reason: 'busy' });
      const room = rooms.get(typeof message.code === 'string' ? message.code.toUpperCase() : '');
      const old = room && everyone(room).find((m) => m.token && m.token === message.token);
      if (!old) {
        send(client, { t: 'error', reason: 'not_found' });
        if (++client.failedJoins >= MAX_FAILED_JOINS) client.ws.close(1008, 'trop d\'essais');
        return;
      }
      const wasAway = Boolean(old.awayTimer);
      clearTimeout(old.awayTimer);
      Object.assign(client, { id: old.id, name: old.name, token: old.token, chatTimes: old.chatTimes, room });
      const isHost = room.host === old;
      if (isHost) room.host = client; else room.guests.set(client.id, client);
      old.room = null;
      old.ws.terminate(); // une ancienne liaison à moitié morte ne doit plus rien recevoir
      send(client, { t: 'resumed', voice: true, code: room.code, id: client.id, members: membersOf(room) });
      broadcastMembers(room);
      if (!isHost) {
        if (room.track) send(client, room.track);
        if (room.playback) send(client, room.playback);
        for (const line of room.chat) send(client, { ...line, old: true });
        send(client, { t: 'host', away: Boolean(room.host.awayTimer) });
      } else if (wasAway) tellHost(room, false);
      if (wasAway) notice(room, 'back', client.name);
      return;
    }

    if (message.t === 'react') {
      const room = client.room;
      if (!room || room.entente || !REACTIONS.includes(message.emoji)) return;
      const at = performance.now();
      client.reactTimes = (client.reactTimes ?? []).filter((time) => at - time < CHAT_WINDOW_MS);
      if (client.reactTimes.length >= REACTION_WINDOW_MAX) return;
      client.reactTimes.push(at);
      for (const member of everyone(room)) send(member, { t: 'react', emoji: message.emoji, name: client.name });
      return;
    }

    if (message.t === 'chat' || message.t === 'voice') {
      const room = client.room;
      if (!room) return;
      let body = '';
      let voice = null;
      if (message.t === 'chat') {
        body = typeof message.text === 'string' ? message.text.replace(/\s+/g, ' ').trim().slice(0, MAX_CHAT_CHARS) : '';
        if (!body) return;
      } else {
        const data = message.data;
        if (typeof data !== 'string' || !data || data.length > MAX_VOICE_CHARS || !/^[A-Za-z0-9+/]+={0,2}$/.test(data)) return;
        voice = { voice: data, ms: Math.min(count(message.ms), MAX_VOICE_MS) };
      }
      const at = performance.now();
      client.chatTimes = client.chatTimes.filter((time) => at - time < CHAT_WINDOW_MS);
      if (client.chatTimes.length >= CHAT_WINDOW_MAX) return; // trop de messages d'affilée : ignoré
      client.chatTimes.push(at);
      // Le nom vient du serveur, jamais du message : personne ne peut écrire au nom d'un autre.
      const line = { t: 'chat', n: room.chatSeq++, from: client.id, name: client.name, text: body, s: now(), ...voice };
      room.chat.push(line);
      if (room.chat.length > CHAT_HISTORY) room.chat.shift();
      const voices = room.chat.filter((l) => l.voice);
      if (voices.length > VOICES_KEPT) room.chat.splice(room.chat.indexOf(voices[0]), 1);
      for (const member of [room.host, ...room.guests.values()]) send(member, line);
      return;
    }

    if (['share', 'accept', 'list', 'handoff', 'skip'].includes(message.t)) {
      const room = client.room;
      if (!room?.entente) return send(client, { t: 'error', reason: 'bad_request' });
      if (message.t === 'share') {
        // Transmis au seul coordinateur, jamais gardé par le relais.
        if (room.host !== client) send(room.host, { t: 'share', from: client.id, name: client.name, titles: cleanShare(message.titles) });
      } else if (message.t === 'accept') {
        room.accepted.add(client.id);
        for (const m of everyone(room)) send(m, { t: 'accepted', ids: [...room.accepted] });
      } else if (message.t === 'list') {
        if (room.host !== client) return;
        room.list = { t: 'list', entries: cleanList(message.entries) };
        for (const m of everyone(room)) send(m, room.list);
      } else if (message.t === 'handoff') {
        if (room.host !== client && room.dj !== client) return;
        const next = everyone(room).find((m) => m.id === message.to);
        if (next) setDj(room, next);
      } else {
        room.votes.add(client.id);
        countVotes(room);
      }
      return;
    }

    if (message.t === 'track' || message.t === 'playback') {
      const room = client.room;
      if (!room || djOf(room) !== client) return; // seul le diffuseur décide de ce qui est joué
      if (message.t === 'playback') {
        const at = performance.now();
        if (at - client.lastPlaybackAt < MIN_PLAYBACK_GAP_MS) return; // un hôte qui inonde est ignoré
        client.lastPlaybackAt = at;
      }
      const forwarded = message.t === 'track' ? cleanTrack(message) : cleanPlayback(message);
      forwarded.s = now();
      if (message.t === 'track') { room.track = forwarded; room.playback = null; room.votes?.clear(); } else room.playback = forwarded;
      for (const member of everyone(room)) if (member !== client) send(member, forwarded);
      return;
    }

    return send(client, { t: 'error', reason: 'bad_request' });
  };

  const onBinary = (client, data) => {
    const room = client.room;
    if (!room || djOf(room) !== client || room.guests.size === 0) return; // seul le diffuseur émet du son
    const header = Buffer.alloc(HEADER_BYTES);
    header.writeBigUInt64BE(BigInt(now()), 0);
    header.writeUInt32BE(room.seq++ >>> 0, 8);
    const packet = Buffer.concat([header, data]);
    for (const guest of everyone(room)) {
      if (guest === client || guest.ws.readyState !== 1) continue;
      if (guest.ws.bufferedAmount > MAX_QUEUED_BYTES) continue;
      guest.ws.send(packet, { binary: true });
    }
  };

  wss.on('connection', (ws) => {
    const client = { ws, id: randomUUID().slice(0, 8), name: '', room: null, failedJoins: 0, alive: true, lastPlaybackAt: -Infinity, chatTimes: [] };
    ws.on('pong', () => { client.alive = true; });
    ws.on('message', (data, isBinary) => (isBinary ? onBinary(client, data) : onText(client, data.toString())));
    ws.on('close', (code) => leave(client, code === 1000));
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
