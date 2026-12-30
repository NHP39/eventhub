import test from 'node:test';
import assert from 'node:assert/strict';
import { visibleEvents } from '../src/utils/eventVisibility.js';

const event = { id: 1, title: 'Nhạc Việt', managerId: 2, venueId: 3, startTime: '10:00', endTime: '12:00', status: 'PUBLISHED' };
test('hide explicit seed markers only', () => {
  const titles = [' [Test] A', 'DEMO: A', 'seed_01', 'Test', 'Demo Day', 'Contest', 'Test Drive'];
  assert.deepEqual(visibleEvents(titles.map(title => ({ title }))).map(e => e.title), titles.slice(4));
});
test('prefer available tickets and leave source untouched', () => {
  const rows = [event, { ...event, id: 2, title: 'NHẠC   việt', onSale: true }];
  assert.deepEqual(visibleEvents(rows), [rows[1]]);
  assert.equal(rows.length, 2);
});
test('keep different sessions, organizers and incomplete records', () => {
  for (const key of ['title', 'managerId', 'venueId', 'startTime', 'endTime', 'status']) {
    assert.equal(visibleEvents([event, { ...event, [key]: 'other' }]).length, 2);
    const incomplete = { ...event, [key]: null };
    assert.equal(visibleEvents([incomplete, { ...incomplete, id: 2 }]).length, 2);
  }
});
