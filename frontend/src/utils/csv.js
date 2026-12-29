import { describeAttendance } from './checkInStatus.js';

export function buildAttendeeCsv(attendees, status = 'ALL') {
  if (!Array.isArray(attendees)) {
    throw new TypeError('Danh sách người tham dự phải là một mảng');
  }

  const normalizedStatus = String(status).trim().toUpperCase();
  const allowedStatuses = ['ALL', 'CHECKED_IN', 'NOT_CHECKED_IN'];
  if (!allowedStatuses.includes(normalizedStatus)) {
    throw new Error('Trạng thái lọc không hợp lệ');
  }

  const header = [
    'Mã đơn', 'Họ tên', 'Email', 'Số vé',
    'Chi tiết vé', 'Tổng tiền', 'Số vé đã quét', 'Trạng thái check-in',
  ];
  const rows = [];

  for (const attendee of attendees) {
    if (!attendee || !attendee.bookingCode || !attendee.email) {
      continue;
    }

    const { count, label } = describeAttendance(attendee);
    const checkedIn = count === null ? Boolean(attendee.isCheckedIn) : count > 0;
    if (normalizedStatus === 'CHECKED_IN' && !checkedIn) {
      continue;
    }
    if (normalizedStatus === 'NOT_CHECKED_IN' && checkedIn) {
      continue;
    }

    const values = [
      attendee.bookingCode,
      attendee.fullName,
      attendee.email,
      attendee.ticketCount,
      attendee.ticketDetails,
      attendee.totalAmount,
      attendee.legacyCheckIn ? '' : count,
      label,
    ];
    const escapedValues = values.map(value => {
      const text = value == null ? '' : String(value);
      return /[",\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
    });
    rows.push(escapedValues.join(','));
  }

  const headerLine = header.join(',');
  return `\uFEFF${[headerLine, ...rows].join('\r\n')}`;
}

export function downloadAttendeeCsv(attendees, eventId, documentObject = document, urlObject = URL) {
  const blob = new Blob([buildAttendeeCsv(attendees)], { type: 'text/csv;charset=utf-8' });
  const objectUrl = urlObject.createObjectURL(blob);
  const link = documentObject.createElement('a');
  link.href = objectUrl;
  link.download = `event-${eventId}-attendees.csv`;
  documentObject.body.appendChild(link);
  link.click();
  link.remove();
  urlObject.revokeObjectURL(objectUrl);
}
