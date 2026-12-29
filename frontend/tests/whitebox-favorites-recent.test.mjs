import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { runInNewContext } from 'node:vm';
import test from 'node:test';
import { getRecentlyViewedEvents } from '../src/utils/recentEvents.js';

const detailPath = fileURLToPath(new URL('../src/pages/EventDetailPage.jsx', import.meta.url));
const detailSource = readFileSync(detailPath, 'utf8');
const handlerSource = detailSource.match(/^  const handleToggleFavorite = async \(\) => \{[\s\S]*?^  \};/m)?.[0];
assert.ok(handlerSource, 'Cannot locate the real favorite handler in EventDetailPage.jsx');

function favoriteHarness({ user = { id: 1 }, isFavorite = false, outcome = 'success', message } = {}) {
  const calls = [];
  const apiMethod = (name) => async (id) => {
    calls.push([name, id]);
    if (outcome === 'error') {
      const error = new Error('request failed');
      if (message) error.response = { data: { message } };
      throw error;
    }
  };
  const sandbox = {
    user,
    id: '1',
    isFavorite,
    favoriteApi: { add: apiMethod('add'), remove: apiMethod('remove') },
    navigate: (path) => calls.push(['navigate', path]),
    setFavoriteLoading: (value) => calls.push(['loading', value]),
    setIsFavorite: (value) => calls.push(['favorite', value]),
    toast: {
      success: (value) => calls.push(['success', value]),
      error: (value) => calls.push(['error', value]),
    },
  };
  const handleToggleFavorite = runInNewContext(`${handlerSource}\nhandleToggleFavorite`, sandbox);
  return { handleToggleFavorite, calls };
}

test('F-W01: unauthenticated user stops before API', async () => {
  const h = favoriteHarness({ user: null });
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['error', 'Hãy đăng nhập để lưu sự kiện yêu thích!'],
    ['navigate', '/login'],
  ]);
});

test('F-W02: favorite is removed successfully', async () => {
  const h = favoriteHarness({ isFavorite: true });
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['loading', true], ['remove', '1'], ['favorite', false],
    ['success', 'Đã bỏ khỏi danh sách yêu thích'], ['loading', false],
  ]);
});

test('F-W03: new favorite is added successfully', async () => {
  const h = favoriteHarness();
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['loading', true], ['add', '1'], ['favorite', true],
    ['success', 'Đã lưu sự kiện yêu thích'], ['loading', false],
  ]);
});

test('F-W04: remove error displays server message', async () => {
  const h = favoriteHarness({ isFavorite: true, outcome: 'error', message: 'Không có quyền' });
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['loading', true], ['remove', '1'], ['error', 'Không có quyền'], ['loading', false],
  ]);
});

test('F-W05: add error displays fallback message', async () => {
  const h = favoriteHarness({ outcome: 'error' });
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['loading', true], ['add', '1'], ['error', 'Không thể cập nhật yêu thích'], ['loading', false],
  ]);
});

test('F-W06: remove error without server message displays fallback', async () => {
  const h = favoriteHarness({ isFavorite: true, outcome: 'error' });
  await h.handleToggleFavorite();
  assert.deepEqual(h.calls, [
    ['loading', true], ['remove', '1'], ['error', 'Không thể cập nhật yêu thích'], ['loading', false],
  ]);
});

function setStorage(value, throws = false) {
  globalThis.localStorage = {
    getItem: () => {
      if (throws) throw new Error('SecurityError');
      return value;
    },
  };
}

test('R-W01: storage read throws', () => {
  setStorage(null, true);
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W02: absent storage key uses [] fallback', () => {
  setStorage(null);
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W03: malformed JSON is caught', () => {
  setStorage('{bad');
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W04: valid non-array JSON is rejected', () => {
  setStorage('{"id":1}');
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W05: empty array skips filter iteration', () => {
  setStorage('[]');
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W06: falsy array item is discarded', () => {
  setStorage('[null]');
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W07: non-finite item ID is discarded', () => {
  setStorage('[{"id":"abc"}]');
  assert.deepEqual(getRecentlyViewedEvents(), []);
});

test('R-W08: valid items are kept and capped at ten', () => {
  const items = Array.from({ length: 11 }, (_, index) => ({ id: index + 1 }));
  setStorage(JSON.stringify(items));
  assert.deepEqual(getRecentlyViewedEvents(), items.slice(0, 10));
});
