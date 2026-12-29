const formatCalendarDate = (value) => new Date(value)
  .toISOString()
  .replace(/[-:]/g, '')
  .replace(/\.\d{3}Z$/, 'Z');

const eventLocation = (event) => [
  event?.venue?.name,
  event?.venue?.address || event?.eventAddress,
  event?.venue?.city,
].filter(Boolean).join(', ');

export const buildSharePayload = (event, url = '') => ({
  title: event?.title || 'Sự kiện',
  text: event?.shortDescription || `Xem thông tin sự kiện ${event?.title || ''}`.trim(),
  url,
});

export async function shareEvent(event, url, browserNavigator = navigator) {
  if (!event?.title?.trim() || !url?.trim()) {
    throw new Error('Thiếu thông tin sự kiện hoặc liên kết chia sẻ');
  }
  const payload = buildSharePayload(event, url);
  if (typeof browserNavigator?.share === 'function') {
    const canShare = typeof browserNavigator.canShare !== 'function' || browserNavigator.canShare(payload);
    if (canShare) {
      try {
        await browserNavigator.share(payload);
        return 'shared';
      } catch (error) {
        if (error?.name === 'AbortError') return 'cancelled';
        if (typeof browserNavigator?.clipboard?.writeText !== 'function') throw error;
      }
    }
  }
  if (typeof browserNavigator?.clipboard?.writeText === 'function') {
    await browserNavigator.clipboard.writeText(url);
    return 'copied';
  }
  throw new Error('Trình duyệt không hỗ trợ chia sẻ hoặc sao chép liên kết');
}

export const buildGoogleCalendarUrl = (event) => {
  const params = new URLSearchParams({
    action: 'TEMPLATE',
    text: event.title,
    dates: `${formatCalendarDate(event.startTime)}/${formatCalendarDate(event.endTime)}`,
    details: event.shortDescription || event.description || '',
    location: eventLocation(event),
  });
  return `https://calendar.google.com/calendar/render?${params.toString()}`;
};

const escapeIcs = (value = '') => String(value)
  .replace(/\\/g, '\\\\')
  .replace(/\r?\n/g, '\\n')
  .replace(/,/g, '\\,')
  .replace(/;/g, '\\;');

export const buildIcsContent = (event) => [
  'BEGIN:VCALENDAR',
  'VERSION:2.0',
  'PRODID:-//EventHub//Event Calendar//VI',
  'CALSCALE:GREGORIAN',
  'METHOD:PUBLISH',
  'BEGIN:VEVENT',
  `UID:event-${event.id}@eventhub.local`,
  `DTSTAMP:${formatCalendarDate(new Date())}`,
  `DTSTART:${formatCalendarDate(event.startTime)}`,
  `DTEND:${formatCalendarDate(event.endTime)}`,
  `SUMMARY:${escapeIcs(event.title)}`,
  `DESCRIPTION:${escapeIcs(event.shortDescription || event.description || '')}`,
  `LOCATION:${escapeIcs(eventLocation(event))}`,
  'END:VEVENT',
  'END:VCALENDAR',
].join('\r\n');

export function createCalendarEntry(event, type) {
  if (!event?.title?.trim()) {
    throw new Error('Sự kiện phải có tên');
  }
  const start = new Date(event.startTime);
  const end = new Date(event.endTime);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    throw new Error('Thời gian sự kiện không hợp lệ');
  }
  if (end <= start) {
    throw new Error('Thời gian kết thúc phải sau thời gian bắt đầu');
  }
  if (type === 'google') {
    return { kind: 'url', value: buildGoogleCalendarUrl(event) };
  }
  if (type === 'ics') {
    return { kind: 'file', value: buildIcsContent(event), filename: `event-${event.id}.ics` };
  }
  throw new Error('Định dạng lịch không được hỗ trợ');
}

export function downloadIcs(event, documentObject = document, urlObject = URL) {
  const calendar = createCalendarEntry(event, 'ics');
  const blob = new Blob([calendar.value], { type: 'text/calendar;charset=utf-8' });
  const objectUrl = urlObject.createObjectURL(blob);
  const link = documentObject.createElement('a');
  link.href = objectUrl;
  link.download = calendar.filename;
  documentObject.body.appendChild(link);
  link.click();
  link.remove();
  urlObject.revokeObjectURL(objectUrl);
}
