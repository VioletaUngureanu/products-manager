'use strict';

const fs = require('fs');
const path = require('path');
const log = require('./logger');

/**
 * The server's data store. Products live in a plain JSON file on disk (no cloud service) so the
 * data survives a server restart, which makes grading repeatable.
 *
 * The SERVER owns two fields the client never sets:
 *   - id:        a monotonically increasing integer the server assigns on create.
 *   - updatedAt: epoch millis set on every create/update, used for Last-Write-Wins conflict checks.
 *
 * Idempotency: each processed Idempotency-Key is remembered with the response it produced, so a
 * client that retries a create/update/delete (e.g. after an offline replay) gets the same result
 * instead of a duplicate. This is the L07 "Idempotency-Key" rule on the server side.
 */

const DATA_FILE = path.join(__dirname, '..', 'data', 'products.json');

let products = [];
let nextId = 1;
// Map<idempotencyKey, { status, body }> — the first result for each key, replayed on retry.
const idempotency = new Map();

function load() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
      products = Array.isArray(parsed.products) ? parsed.products : [];
      nextId = Number(parsed.nextId) || computeNextId();
      log.info('Store loaded from disk', { count: products.length });
      return;
    }
  } catch (err) {
    log.error('Failed to read data file, starting with seed', { error: String(err) });
  }
  seed();
  persist();
}

function computeNextId() {
  return products.reduce((max, p) => Math.max(max, p.id), 0) + 1;
}

function persist() {
  try {
    fs.mkdirSync(path.dirname(DATA_FILE), { recursive: true });
    fs.writeFileSync(DATA_FILE, JSON.stringify({ products, nextId }, null, 2));
  } catch (err) {
    // A write failure must surface, not be swallowed: the route turns it into a 500 + log.
    log.error('Failed to write data file', { error: String(err) });
    throw err;
  }
}

/** A small demo set so a fresh server isn't empty. Matches the app's categories. */
function seed() {
  const now = Date.now();
  products = [
    {
      id: 1, name: 'Sheabutter Cream', description: 'Hydrating body cream for very dry skin.',
      category: 'BODY', boughtDate: null, openedDate: null, shelfLifeMonths: 6,
      ingredients: 'Shea butter, glycerin, vitamin E', updatedAt: now,
    },
    {
      id: 2, name: 'Vitamin C Serum', description: 'Brightening serum for a glowing complexion.',
      category: 'SKINCARE', boughtDate: null, openedDate: null, shelfLifeMonths: 2,
      ingredients: 'Ascorbic acid, ferulic acid, vitamin E', updatedAt: now,
    },
  ];
  nextId = 3;
  log.info('Store seeded with demo products', { count: products.length });
}

// --- queries ---

function all() {
  return products;
}

function byId(id) {
  return products.find((p) => p.id === id) || null;
}

// --- idempotency helpers ---

function rememberedResponse(key) {
  return key ? idempotency.get(key) || null : null;
}

function remember(key, status, body) {
  if (key) idempotency.set(key, { status, body });
}

// --- mutations (each returns the stored product; the server owns id + updatedAt) ---

/** Insert a new product. The server assigns the id and updatedAt. */
function create(fields) {
  const product = {
    id: nextId++,
    name: fields.name,
    description: fields.description || '',
    category: fields.category,
    boughtDate: fields.boughtDate ?? null,
    openedDate: fields.openedDate ?? null,
    shelfLifeMonths: fields.shelfLifeMonths,
    ingredients: fields.ingredients || '',
    updatedAt: Date.now(),
  };
  products.push(product);
  persist();
  return product;
}

/**
 * Update an existing product in place (same object, same id — never delete+recreate).
 * Returns { conflict: true, current } when the client's base version is older than the server's
 * (Last-Write-Wins), so the caller can answer 409 with the current copy.
 */
function update(id, fields, baseUpdatedAt) {
  const product = byId(id);
  if (!product) return { notFound: true };

  if (typeof baseUpdatedAt === 'number' && baseUpdatedAt < product.updatedAt) {
    return { conflict: true, current: product };
  }

  product.name = fields.name;
  product.description = fields.description || '';
  product.category = fields.category;
  product.boughtDate = fields.boughtDate ?? null;
  product.openedDate = fields.openedDate ?? null;
  product.shelfLifeMonths = fields.shelfLifeMonths;
  product.ingredients = fields.ingredients || '';
  product.updatedAt = Date.now();
  persist();
  return { product };
}

/** Remove the product with this id. Returns true if something was removed. */
function remove(id) {
  const before = products.length;
  products = products.filter((p) => p.id !== id);
  const removed = products.length < before;
  if (removed) persist();
  return removed;
}

module.exports = {
  load, all, byId, create, update, remove, rememberedResponse, remember,
};
