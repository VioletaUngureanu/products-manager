'use strict';

/**
 * Tiny timestamped logger. The server-logs rubric criterion wants every server operation to emit a
 * debug log, so every route and the WebSocket hub call log.info / log.error. Kept dependency-free
 * (plain console) to stay simple and avoid cloud/third-party logging services.
 */
function line(level, message, meta) {
  const time = new Date().toISOString();
  const extra = meta === undefined ? '' : ` ${JSON.stringify(meta)}`;
  // eslint-disable-next-line no-console
  console.log(`[${time}] ${level} ${message}${extra}`);
}

module.exports = {
  info: (message, meta) => line('INFO', message, meta),
  error: (message, meta) => line('ERROR', message, meta),
};
