import test from 'node:test';
import assert from 'node:assert/strict';
import { activeRequest, matchingRequests, processingAmount, settlementStatus, hasFinancialActivity } from '../src/utils/financeSummary.js';

const event = { eventId: 1, totals: { gross: 100, organizer: 90, eligible: 90 } };
const pending = { eventId: 1, code: 'QT-1', status: 'PENDING', amount: 90 };
const paid = { eventId: 2, code: 'QT-2', receipt: 'BN-2', status: 'PAID', amount: 200 };

test('a sent request takes priority over eligibility', () => {
  assert.equal(settlementStatus(event, pending), 'Chờ duyệt');
  assert.equal(settlementStatus(event, { ...pending, status: 'APPROVED' }), 'Đã duyệt');
  assert.equal(settlementStatus(event, null), 'Có thể gửi yêu cầu');
  assert.equal(activeRequest([paid]), undefined);
});
test('filtering by receipt leaves processing amount intact and respects payment dates', () => {
  const requests = [pending, paid];
  assert.deepEqual(matchingRequests(requests, { code: 'bn-2', status: '' }), [paid]);
  assert.equal(processingAmount([event], requests), 90);
  assert.equal(processingAmount([{ ...event, totals: { organizer: 20 } }], requests), 20);
});
test('keep unresolved or historical items visible even with no net revenue', () => {
  const empty = { eventId: 2, totals: { gross: 0, organizer: 0 } };
  assert.equal(hasFinancialActivity(empty, []), false);
  assert.equal(hasFinancialActivity(empty, [paid]), true);
  assert.equal(hasFinancialActivity({ ...empty, totals: { unmatched: 100 } }, []), true);
  assert.equal(hasFinancialActivity({ ...empty, totals: { recovery: 90 } }, []), true);
});
