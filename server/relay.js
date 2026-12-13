// Relais de la Listening Party : l'hôte envoie le son une seule fois, le serveur le redistribue.
//
// Protocole (WebSocket) :
//   texte JSON  : create / join / ping  (client -> serveur)
//                 created / joined / members / ended / error / pong  (serveur -> client)
//   binaire     : l'hôte envoie des trames AAC (ADTS) ; chaque invité reçoit
//                 [8 octets : heure du serveur en ms][4 octets : numéro de trame][trames ADTS]
//
// L'heure du serveur sert à synchroniser les invités entre eux : ils jouent la même trame au même
// instant, quel que soit le moment où elle leur est arrivée. Le relais ne décode ni ne garde le son.
import http from 'node:http';
import { randomInt, randomUUID } from 'node:crypto';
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

export const isValidCode = (code) =>
  typeof code === 'string' && code.length === CODE_LENGTH && [...code].every((c) => CODE_ALPHABET.includes(c));

const cleanName = (name, fallback) => {
  const text = typeof name === 'string' ? name.trim().replace(/\s+/g, ' ').slice(0, 24) : '';
  return text || fallback;
};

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
    res.end('GagMusic relay ok\n');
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
      const room = { code, host: client, guests: new Map(), seq: 0 };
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
      if (1 + room.guests.size >= MAX_MEMBERS) return fail('full');
      client.name = cleanName(message.name, 'Invité');
      room.guests.set(client.id, client);
      client.room = room;
      send(client, { t: 'joined', code, id: client.id, members: membersOf(room) });
      return broadcastMembers(room);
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
    const client = { ws, id: randomUUID().slice(0, 8), name: '', room: null, failedJoins: 0, alive: true };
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
