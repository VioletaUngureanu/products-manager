'use strict';

const express = require('express');
const log = require('./logger');
const products = require('./routes/products');

/**
 * Builds the Express app (routes + JSON parsing + a health check). The HTTP server and WebSocket
 * hub are wired up in index.js so they can share one port.
 */
function createApp() {
  const app = express();
  app.use(express.json());

  // Log every incoming request (method + path) — server-logs criterion.
  app.use((req, _res, next) => {
    log.info('HTTP request', { method: req.method, path: req.path });
    next();
  });

  // Simple liveness probe the client can use to detect "server reachable".
  app.get('/health', (_req, res) => res.json({ status: 'ok' }));

  app.use('/products', products);

  // Unknown route -> consistent 404 envelope.
  app.use((req, res) => {
    res.status(404).json({ error: { code: 'not_found', message: 'Route not found' } });
  });

  return app;
}

module.exports = { createApp };
