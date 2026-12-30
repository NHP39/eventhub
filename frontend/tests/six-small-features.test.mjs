import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildGoogleCalendarUrl,
  buildIcsContent,
  buildSharePayload,
  createCalendarEntry,
  shareEvent,
} from '../src/utils/eventActions.js';
import { filterAndSortEvents, filterBookings, hasEventEnded } from '../src/utils/eventFilters.js';
import { buildAttendeeCsv } from '../src/utils/csv.js';
import { loadTicketQrImages } from '../src/utils/ticketActions.js';

const event = {
  id: 7,
  title: 'Đêm nhạc mùa thu',
  shortDescription: 'Một đêm nhạc đáng nhớ',
  startTime: '2026-10-20T12:00:00.000Z',
  endTime: '2026-10-20T15:00:00.000Z',
  minPrice: 250000,
  isSoldOut: false,
  venue: { name: 'Nhà hát A', address: '1 Nguyễn Huệ', city: 'HCM' },
};

test('share payload contains title, description and current URL', () => {
  assert.deepEqual(buildSharePayload(event, 'https://event.test/events/7'), {
    title: event.title,
    text: event.shortDescription,
    url: 'https://event.test/events/7',
  });
});

test('native share is preferred when available', async () => {
  let shared;
  const result = await shareEvent(event, 'https://event.test/events/7', {
    share: async payload => { shared = payload; },
  });
  assert.equal(result, 'shared');
  assert.equal(shared.title, event.title);
});

test('share falls back to clipboard', async () => {
  let copied;
  const result = await shareEvent(event, 'https://event.test/events/7', {
    clipboard: { writeText: async value => { copied = value; } },
  });
  assert.equal(result, 'copied');
  assert.equal(copied, 'https://event.test/events/7');
});

test('share falls back to clipboard when native sharing fails', async () => {
  let copied;
  const result = await shareEvent(event, 'https://event.test/events/7', {
    share: async () => { throw new Error('Native share failed'); },
    clipboard: { writeText: async value => { copied = value; } },
  });
  assert.equal(result, 'copied');
  assert.equal(copied, 'https://event.test/events/7');
});

test('Google Calendar and ICS contain complete event data', () => {
  const calendarUrl = new URL(buildGoogleCalendarUrl(event));
  assert.equal(calendarUrl.hostname, 'calendar.google.com');
  assert.equal(calendarUrl.searchParams.get('text'), event.title);
  assert.match(calendarUrl.searchParams.get('dates'), /^20261020T120000Z\/20261020T150000Z$/);
  assert.match(calendarUrl.searchParams.get('location'), /Nhà hát A/);

  const ics = buildIcsContent(event);
  assert.match(ics, /BEGIN:VCALENDAR/);
  assert.match(ics, /SUMMARY:Đêm nhạc mùa thu/);
  assert.match(ics, /DTSTART:20261020T120000Z/);
  assert.match(ics, /END:VCALENDAR/);
  assert.equal(createCalendarEntry(event, 'google').kind, 'url');
  assert.equal(createCalendarEntry(event, 'ics').filename, 'event-7.ics');
  assert.throws(() => createCalendarEntry({ ...event, endTime: event.startTime }, 'ics'), /kết thúc/);
  assert.throws(() => createCalendarEntry(event, 'outlook'), /không được hỗ trợ/);
});

test('advanced filters combine date, price and sorting while retaining sold-out events', () => {
  const events = [
    event,
    { ...event, id: 8, title: 'Sự kiện rẻ', startTime: '2026-10-18T12:00:00.000Z', minPrice: 100000 },
    { ...event, id: 9, title: 'Sự kiện hết vé', startTime: '2026-10-19T12:00:00.000Z', minPrice: 150000, isSoldOut: true },
  ];
  const result = filterAndSortEvents(events, {
    fromDate: '2026-10-18', toDate: '2026-10-20', minPrice: '90000', maxPrice: '300000',
    sort: 'priceAsc',
  }, Date.parse('2026-10-17T00:00:00Z'));
  assert.deepEqual(result.map(item => item.id), [8, 9, 7]);
});

test('ended events are excluded before pagination, using Vietnam time and the completed status', () => {
  const now = Date.parse('2026-10-20T10:00:00Z');
  const events = [
    { ...event, id: 11, status: 'PUBLISHED', endTime: '2026-10-20T16:59:59' },
    { ...event, id: 12, status: 'ONGOING', endTime: '2026-10-20T17:00:00' },
    { ...event, id: 13, status: 'COMPLETED', endTime: '2026-10-20T18:00:00' },
    { ...event, id: 14, status: 'ONGOING', endTime: '2026-10-20T17:00:01' },
  ];
  assert.deepEqual(events.map(item => hasEventEnded(item, now)), [true, true, true, false]);
  assert.deepEqual(filterAndSortEvents(events, { minPrice: '', maxPrice: '' }, now).map(item => item.id), [14]);
});

test('my bookings can be searched and filtered by check-in state', () => {
  const bookings = [
    { bookingCode: 'BK-AAA', eventTitle: 'Đêm nhạc', status: 'CONFIRMED', isCheckedIn: true },
    { bookingCode: 'BK-BBB', eventTitle: 'Hội nghị', status: 'PENDING', isCheckedIn: false },
  ];
  assert.equal(filterBookings(bookings, 'đêm', 'ALL').length, 1);
  assert.equal(filterBookings(bookings, 'BK-AAA', 'CHECKED_IN').length, 1);
  assert.equal(filterBookings(bookings, '', 'PENDING')[0].bookingCode, 'BK-BBB');
});

test('ticket QR loader validates data and cleans created URLs after a partial failure', async () => {
  const revoked = [];
  const urlObject = {
    createObjectURL: value => `blob:${value}`,
    revokeObjectURL: value => revoked.push(value),
  };
  const booking = { status: 'CONFIRMED', qrSecretToken: 'QR-1, QR-2' };

  const images = await loadTicketQrImages(
    booking,
    12,
    async (_bookingId, ticketIndex) => ({ data: `image-${ticketIndex}` }),
    urlObject,
  );
  assert.deepEqual(images, ['blob:image-1', 'blob:image-2']);

  await assert.rejects(
    loadTicketQrImages(
      booking,
      12,
      async (_bookingId, ticketIndex) => {
        if (ticketIndex === 2) throw new Error('network error');
        return { data: 'image-1' };
      },
      urlObject,
    ),
    /network error/,
  );
  assert.deepEqual(revoked, ['blob:image-1']);
  await assert.rejects(
    loadTicketQrImages({ status: 'PENDING', qrSecretToken: 'QR-1' }, 12, async () => ({}), urlObject),
    /đã xác nhận/,
  );
  await assert.rejects(
    loadTicketQrImages({ status: 'CONFIRMED', qrSecretToken: '' }, 12, async () => ({}), urlObject),
    /chưa có mã QR/,
  );
});

test('attendee CSV validates, filters and safely escapes attendee data', () => {
  const attendees = [
    {
      bookingCode: 'BK-001', fullName: 'Nguyễn, An', email: 'an@test.com', ticketCount: 2,
      ticketDetails: 'VIP "A"', totalAmount: 500000, isCheckedIn: true,
    },
    {
      bookingCode: 'BK-002', fullName: 'Bình', email: 'binh@test.com', ticketCount: 1,
      ticketDetails: 'Standard', totalAmount: 100000, isCheckedIn: false,
    },
    { bookingCode: 'BK-INVALID', fullName: 'Thiếu email' },
  ];

  const csv = buildAttendeeCsv(attendees, 'CHECKED_IN');
  assert.ok(csv.startsWith('\uFEFF'));
  assert.match(csv, /"Nguyễn, An"/);
  assert.match(csv, /"VIP ""A"""/);
  assert.match(csv, /Đã check-in/);
  assert.doesNotMatch(csv, /BK-002/);
  assert.doesNotMatch(csv, /BK-INVALID/);
  assert.match(buildAttendeeCsv(attendees, 'NOT_CHECKED_IN'), /BK-002/);
  assert.throws(() => buildAttendeeCsv(null), /phải là một mảng/);
  assert.throws(() => buildAttendeeCsv(attendees, 'UNKNOWN'), /không hợp lệ/);
});
