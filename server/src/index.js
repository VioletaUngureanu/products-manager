'use strict';

const http = require('http');
const { createApp } = require('./app');
const store = require('./store');
const hub = require('./ws-hub');
const log = require('./logger');

// 0.0.0.0 so the Android emulator can reach it; the emulator uses 10.0.2.2 to talk to the host.
const PORT = process.env.PORT || 3000;
const HOST = '0.0.0.0';

store.load();

const app = createApp();
const server = http.createServer(app);
// Share the one HTTP server between REST (Express) and the WebSocket hub (ws).
hub.attach(server);

server.listen(PORT, HOST, () => {
  log.info(`CosmeticManager server listening on http://${HOST}:${PORT}`);
  log.info('Android emulator reaches it at http://10.0.2.2:' + PORT);
  log.info('WebSocket endpoint: ws://10.0.2.2:' + PORT + '/ws');
});
