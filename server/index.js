import { startRelay } from './relay.js';

const port = Number(process.env.PORT) || 8080;
const relay = await startRelay({ port });
console.log(`GagMusic relay en écoute sur le port ${relay.port}`);

const stop = async () => { await relay.close(); process.exit(0); };
process.on('SIGTERM', stop);
process.on('SIGINT', stop);
