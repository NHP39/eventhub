import test from 'node:test';
import assert from 'node:assert/strict';
import { describeAttendance, describeTicketUsage } from '../src/utils/checkInStatus.js';
import { buildAttendeeCsv } from '../src/utils/csv.js';

test('two-ticket attendance distinguishes each QR and exports the scanned count', () => {
  const attendee = { bookingCode: 'BK-FIXTURE', email: 'qa@example.invalid', ticketCount: 2 };
  for (const [numbers, label] of [
    [[], 'Chưa vào'],
    [[1], 'Đã vào một phần'],
    [[1, 2], 'Đã vào đủ'],
  ]) {
    const booking = { ...attendee, checkedInTicketNumbers: numbers, checkedInTicketCount: numbers.length };
    assert.equal(describeAttendance(booking).label, label);
    for (const ticket of [1, 2]) {
      assert.equal(describeTicketUsage(booking, ticket), numbers.includes(ticket) ? 'Đã sử dụng' : 'Chưa sử dụng');
    }
    assert.match(buildAttendeeCsv([booking]), new RegExp(',' + numbers.length + ',' + label));
  }
  assert.equal(describeTicketUsage({ legacyCheckIn: true }, 1), 'Đã khóa theo lượt check-in cũ');
});
