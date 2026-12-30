import { parseVietnamTime } from './helpers.js';

const startOfDay = (value) => value ? new Date(`${value}T00:00:00`) : null;
const endOfDay = (value) => value ? new Date(`${value}T23:59:59.999`) : null;

export const hasEventEnded = (event, now = Date.now()) =>
  event.status === 'COMPLETED' || parseVietnamTime(event.endTime) <= now;

export function filterAndSortEvents(events, filters, now = Date.now()) {
  const from = startOfDay(filters.fromDate);
  const to = endOfDay(filters.toDate);
  const minPrice = filters.minPrice === '' ? null : Number(filters.minPrice);
  const maxPrice = filters.maxPrice === '' ? null : Number(filters.maxPrice);

  const result = events.filter(event => {
    if (hasEventEnded(event, now)) return false;
    const date = new Date(event.startTime);
    const price = event.minPrice == null && event.onSale !== undefined ? null : Number(event.minPrice || 0);
    if (from && date < from) return false;
    if (to && date > to) return false;
    if (minPrice !== null && Number.isFinite(minPrice) && (price === null || price < minPrice)) return false;
    if (maxPrice !== null && Number.isFinite(maxPrice) && (price === null || price > maxPrice)) return false;
    return true;
  });

  const sorters = {
    dateAsc: (a, b) => new Date(a.startTime) - new Date(b.startTime),
    dateDesc: (a, b) => new Date(b.startTime) - new Date(a.startTime),
    priceAsc: (a, b) => (a.minPrice == null) - (b.minPrice == null) || Number(a.minPrice || 0) - Number(b.minPrice || 0),
    priceDesc: (a, b) => (a.minPrice == null) - (b.minPrice == null) || Number(b.minPrice || 0) - Number(a.minPrice || 0),
    titleAsc: (a, b) => (a.title || '').localeCompare(b.title || '', 'vi'),
  };
  return result.sort(sorters[filters.sort] || sorters.dateAsc);
}

export function filterBookings(bookings, keyword = '', status = 'ALL') {
  const normalized = keyword.trim().toLocaleLowerCase('vi');
  return bookings.filter(booking => {
    const matchesKeyword = !normalized ||
      booking.bookingCode?.toLocaleLowerCase('vi').includes(normalized) ||
      booking.eventTitle?.toLocaleLowerCase('vi').includes(normalized);
    const matchesStatus = status === 'ALL' ||
      (status === 'CHECKED_IN' ? Boolean(booking.isCheckedIn) : booking.status === status);
    return matchesKeyword && matchesStatus;
  });
}

