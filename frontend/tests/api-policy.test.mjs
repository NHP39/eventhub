import test from 'node:test';
import assert from 'node:assert/strict';
import api, { eventApi, getAllPages, paymentApi, uploadApi } from '../src/services/api.js';

test('pagination keeps filters, removes duplicate IDs and stops at the original page count', async () => {
  const calls = [];
  const rows = await getAllPages(async params => {
    calls.push(params);
    const page = params.page;
    return { data: { page, totalPages: 2 + page, last: false, content: [{ id: page }, { id: page + 1 }] } };
  }, { status: 'PENDING' });
  assert.deepEqual(calls, [0, 1].map(page => ({ status: 'PENDING', page, size: 100 })));
  assert.deepEqual(rows.map(row => row.id), [0, 1, 2]);
});

test('pagination stops on empty, terminal, invalid and repeated pages', async () => {
  for (const data of [{ content: [], totalPages: 3 }, { content: [{ id: 1 }], last: true, totalPages: 3 }, []]) {
    let calls = 0;
    await getAllPages(async () => { calls++; return { data }; });
    assert.equal(calls, 1);
  }
  for (const data of [{ last: false, content: [{ id: 1 }] }, { page: 1, content: [] },
    { content: [{ id: 1 }], totalPages: 100 }]) {
    let calls = 0;
    await assert.rejects(getAllPages(async () => { calls++; return { data }; }));
    assert.ok(calls <= 2);
  }
});

test('leaving a paginated view prevents the next request', async () => {
  const controller = new AbortController();
  let calls = 0;
  await assert.rejects(getAllPages(async () => {
    calls++;
    controller.abort();
    return { data: { content: [{ id: 1 }], totalPages: 4 } };
  }, {}, controller.signal), { name: 'AbortError' });
  assert.equal(calls, 1);
});

test('Axios applies operation-specific timeouts and sends each request only once', async t => {
  const adapter = api.defaults.adapter;
  const storage = globalThis.localStorage;
  t.after(() => {
    api.defaults.adapter = adapter;
    globalThis.localStorage = storage;
  });
  globalThis.localStorage = { getItem: () => null };
  const calls = [];
  api.defaults.adapter = async config => {
    calls.push(config.timeout);
    throw Object.assign(new Error('timeout'), { code: 'ECONNABORTED' });
  };
  await assert.rejects(eventApi.getAll({}), /timeout/);
  await assert.rejects(paymentApi.createZaloPayOrder(1), /timeout/);
  await assert.rejects(uploadApi.userAvatar(new Blob(['test'])), /timeout/);
  assert.deepEqual(calls, [30000, 60000, 90000]);
});
