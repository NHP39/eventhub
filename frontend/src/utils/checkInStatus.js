export function describeAttendance(booking) {
  const count = booking.checkedInTicketCount;
  if (!Number.isInteger(count)) {
    return { count: null, label: booking.isCheckedIn ? 'Đã check-in' : 'Chưa check-in' };
  }
  if (booking.legacyCheckIn) return { count, label: 'Check-in theo đơn cũ' };
  if (count === 0) return { count, label: 'Chưa vào' };
  return { count, label: count >= booking.ticketCount ? 'Đã vào đủ' : 'Đã vào một phần' };
}

export function describeTicketUsage(booking, number) {
  if (booking.legacyCheckIn) return 'Đã khóa theo lượt check-in cũ';
  if (!Array.isArray(booking.checkedInTicketNumbers)) return 'Chưa có dữ liệu sử dụng';
  return booking.checkedInTicketNumbers.includes(number) ? 'Đã sử dụng' : 'Chưa sử dụng';
}
