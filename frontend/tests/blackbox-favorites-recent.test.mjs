import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { runInNewContext } from 'node:vm';
import test from 'node:test';
import {
  clearRecentlyViewedEvents,
  getRecentlyViewedEvents,
  refreshRecentlyViewedEvents,
  saveRecentlyViewedEvent,
} from '../src/utils/recentEvents.js';
import api from '../src/services/api.js';

class MemoryStorage {
  constructor() { this.data = new Map(); }
  getItem(key) { return this.data.has(key) ? this.data.get(key) : null; }
  setItem(key, value) { this.data.set(key, String(value)); }
  removeItem(key) { this.data.delete(key); }
}

globalThis.CustomEvent = class CustomEvent {
  constructor(type, init = {}) { this.type = type; this.detail = init.detail; }
};
globalThis.window = { dispatchEvent() {} };

const detailPath = fileURLToPath(new URL('../src/pages/EventDetailPage.jsx', import.meta.url));
const detailSource = readFileSync(detailPath, 'utf8');
const handlerSource = detailSource.match(/^  const handleToggleFavorite = async \(\) => \{[\s\S]*?^  \};/m)?.[0];
assert.ok(handlerSource);

test('FAV_002 guest is redirected and no favorite API is called', async () => {
  const calls = [];
  const sandbox = {
    user: null,
    id: '1',
    isFavorite: false,
    favoriteApi: {
      add: async () => calls.push('add'),
      remove: async () => calls.push('remove'),
    },
    navigate: path => calls.push(['navigate', path]),
    setFavoriteLoading: value => calls.push(['loading', value]),
    setIsFavorite: value => calls.push(['favorite', value]),
    toast: {
      success: value => calls.push(['success', value]),
      error: value => calls.push(['error', value]),
    },
  };
  const handler = runInNewContext(`${handlerSource}\nhandleToggleFavorite`, sandbox);
  await handler();
  assert.deepEqual(calls, [
    ['error', 'Hãy đăng nhập để lưu sự kiện yêu thích!'],
    ['navigate', '/login'],
  ]);
});

test.beforeEach(() => {
  globalThis.localStorage = new MemoryStorage();
  globalThis.window = { dispatchEvent() {}, location: { pathname: '/', href: '/' } };
});

test('FAV_009 a 401 response clears authentication and redirects to login', async () => {
  localStorage.setItem('token', 'expired-token');
  localStorage.setItem('user', '{"id":1}');
  window.location = { pathname: '/favorites', href: '/favorites' };

  await assert.rejects(api.get('/favorites', {
    adapter: () => Promise.reject({ response: { status: 401 } }),
  }));

  assert.equal(localStorage.getItem('token'), null);
  assert.equal(localStorage.getItem('user'), null);
  assert.equal(window.location.href, '/login');
});

const event = id => ({
  id,
  title: `Event E${String(id).padStart(2, '0')}`,
  startTime: '2026-10-01T19:00:00',
  endTime: '2026-10-01T22:00:00',
  venueName: 'Test Venue',
});

test('REC_001 first valid event is recorded', () => {
  saveRecentlyViewedEvent(event(1));
  assert.deepEqual(getRecentlyViewedEvents().map(item => item.id), [1]);
});

test('REC_002 revisited event moves to front without duplicate', () => {
  saveRecentlyViewedEvent(event(1));
  saveRecentlyViewedEvent(event(2));
  saveRecentlyViewedEvent(event(3));
  saveRecentlyViewedEvent(event(1));
  assert.deepEqual(getRecentlyViewedEvents().map(item => item.id), [1, 3, 2]);
});

test('REC_003 exactly ten events are retained', () => {
  for (let id = 1; id <= 10; id += 1) saveRecentlyViewedEvent(event(id));
  assert.equal(getRecentlyViewedEvents().length, 10);
});

test('REC_004 eleventh event removes the oldest', () => {
  for (let id = 1; id <= 11; id += 1) saveRecentlyViewedEvent(event(id));
  const ids = getRecentlyViewedEvents().map(item => item.id);
  assert.equal(ids.length, 10);
  assert.equal(ids[0], 11);
  assert.ok(!ids.includes(1));
});

test('REC_005 missing event data is not recorded', () => {
  saveRecentlyViewedEvent(event(1));
  const before = JSON.stringify(getRecentlyViewedEvents());
  saveRecentlyViewedEvent(undefined);
  assert.equal(JSON.stringify(getRecentlyViewedEvents()), before);
});

test('REC_006 invalid ID types are rejected', () => {
  localStorage.setItem('eventhub_recent_events', JSON.stringify([
    { id: null, title: 'Null ID' },
    { id: '', title: 'Empty ID' },
    { id: true, title: 'Boolean ID' },
  ]));
  const actual = getRecentlyViewedEvents();
  assert.equal(actual.length, 0, 'null, empty-string and boolean IDs must be rejected');
});

test('REC_007 clear removes all recent events', () => {
  saveRecentlyViewedEvent(event(1));
  saveRecentlyViewedEvent(event(2));
  clearRecentlyViewedEvents();
  assert.deepEqual(getRecentlyViewedEvents(), []);
  assert.equal(localStorage.getItem('eventhub_recent_events'), null);
});

test('recent history refreshes stale artwork and removes events no longer listed', () => {
  saveRecentlyViewedEvent({ ...event(2), title: 'Triển lãm', thumbnailUrl: '/uploads/events/old.jpg' });
  saveRecentlyViewedEvent(event(3));
  const previous = getRecentlyViewedEvents().find(item => item.id === 2);

  const refreshed = refreshRecentlyViewedEvents([
    { ...event(2), title: 'Vietnam Expo 2027', thumbnailUrl: '/uploads/events/eventhub-seed/02-vietnam-expo.webp' },
  ]);

  assert.deepEqual(refreshed.map(item => item.id), [2]);
  assert.equal(refreshed[0].title, 'Vietnam Expo 2027');
  assert.equal(refreshed[0].thumbnailUrl, '/uploads/events/eventhub-seed/02-vietnam-expo.webp');
  assert.equal(refreshed[0].viewedAt, previous.viewedAt);
  assert.equal(getRecentlyViewedEvents()[0].thumbnailUrl, refreshed[0].thumbnailUrl);
});

test('REC_008 guest usage works without an authentication token', () => {
  assert.equal(localStorage.getItem('token'), null);
  saveRecentlyViewedEvent(event(1));
  assert.deepEqual(getRecentlyViewedEvents().map(item => item.id), [1]);
});

test('REC_009 data survives a simulated reload and login changes', () => {
  saveRecentlyViewedEvent(event(1));
  saveRecentlyViewedEvent(event(2));
  localStorage.setItem('token', 'temporary-token');
  localStorage.removeItem('token');
  assert.deepEqual(getRecentlyViewedEvents().map(item => item.id), [2, 1]);
});

test('REC_010 blocked storage does not crash feature methods', () => {
  globalThis.localStorage = {
    getItem() { throw new Error('SecurityError'); },
    setItem() { throw new Error('SecurityError'); },
    removeItem() { throw new Error('SecurityError'); },
  };
  assert.doesNotThrow(() => saveRecentlyViewedEvent(event(1)));
  assert.doesNotThrow(() => clearRecentlyViewedEvents());
  assert.deepEqual(getRecentlyViewedEvents(), []);
});
