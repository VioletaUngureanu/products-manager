'use strict';

const { Router } = require('express');
const store = require('../store');
const hub = require('../ws-hub');
const log = require('./../logger');

const router = Router();

/** Consistent error envelope: { error: { code, message } } — never a raw stack trace. */
function sendError(res, status, code, message, extra) {
  return res.status(status).json({ error: { code, message, ...(extra || {}) } });
}

/** Validate the fields a client may send. Returns an error string, or null when valid. */
function validate(body) {
  if (!body || typeof body.name !== 'string' || body.name.trim() === '') {
    return 'name is required';
  }
  if (typeof body.category !== 'string' || body.category.trim() === '') {
    return 'category is required';
  }
  if (typeof body.shelfLifeMonths !== 'number' || body.shelfLifeMonths <= 0) {
    return 'shelfLifeMonths must be a positive number';
  }
  return null;
}

// READ — list all products.
router.get('/', (req, res) => {
  log.info('GET /products');
  return res.json({ products: store.all() });
});

// READ — one product by id.
router.get('/:id', (req, res) => {
  const id = Number(req.params.id);
  log.info('GET /products/:id', { id });
  const product = store.byId(id);
  return product ? res.json(product) : sendError(res, 404, 'not_found', 'Product not found');
});

// CREATE — the server assigns the id; only the new element is stored.
router.post('/', (req, res) => {
  const key = req.get('Idempotency-Key');
  log.info('POST /products', { idempotencyKey: key });

  // Replayed request (offline outbox retry): return the first result, don't create a duplicate.
  const remembered = store.rememberedResponse(key);
  if (remembered) {
    log.info('POST /products replayed from idempotency cache', { idempotencyKey: key });
    return res.status(remembered.status).json(remembered.body);
  }

  const invalid = validate(req.body);
  if (invalid) return sendError(res, 400, 'validation', invalid);

  try {
    const product = store.create(req.body);
    store.remember(key, 201, product);
    hub.broadcast({ type: 'created', product });
    log.info('Created product', { id: product.id });
    return res.status(201).json(product);
  } catch (err) {
    log.error('Create failed', { error: String(err) });
    return sendError(res, 500, 'persistence', 'Could not save the product');
  }
});

// UPDATE — reuse the same server element (same id); never delete+recreate. Last-Write-Wins on
// the optional baseUpdatedAt the client sends.
router.patch('/:id', (req, res) => {
  const id = Number(req.params.id);
  const key = req.get('Idempotency-Key');
  log.info('PATCH /products/:id', { id, idempotencyKey: key });

  const remembered = store.rememberedResponse(key);
  if (remembered) {
    log.info('PATCH replayed from idempotency cache', { id, idempotencyKey: key });
    return res.status(remembered.status).json(remembered.body);
  }

  const invalid = validate(req.body);
  if (invalid) return sendError(res, 400, 'validation', invalid);

  try {
    const result = store.update(id, req.body, req.body.baseUpdatedAt);
    if (result.notFound) return sendError(res, 404, 'not_found', 'Product not found');
    if (result.conflict) {
      log.info('Update conflict (stale base version)', { id });
      return sendError(res, 409, 'conflict', 'Product was changed by someone else', {
        current: result.current,
      });
    }
    store.remember(key, 200, result.product);
    hub.broadcast({ type: 'updated', product: result.product });
    log.info('Updated product', { id });
    return res.json(result.product);
  } catch (err) {
    log.error('Update failed', { id, error: String(err) });
    return sendError(res, 500, 'persistence', 'Could not update the product');
  }
});

// DELETE — only the id is used to identify and remove the element.
router.delete('/:id', (req, res) => {
  const id = Number(req.params.id);
  const key = req.get('Idempotency-Key');
  log.info('DELETE /products/:id', { id, idempotencyKey: key });

  const remembered = store.rememberedResponse(key);
  if (remembered) {
    log.info('DELETE replayed from idempotency cache', { id });
    return res.status(remembered.status).end();
  }

  try {
    const removed = store.remove(id);
    // Deleting an already-absent row is still a success for the client (idempotent delete).
    store.remember(key, 204, null);
    if (removed) {
      hub.broadcast({ type: 'deleted', id });
      log.info('Deleted product', { id });
    } else {
      log.info('Delete: product already absent', { id });
    }
    return res.status(204).end();
  } catch (err) {
    log.error('Delete failed', { id, error: String(err) });
    return sendError(res, 500, 'persistence', 'Could not delete the product');
  }
});

module.exports = router;
