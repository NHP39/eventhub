export const settlementLabels = {
  PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', PAID: 'Đã quyết toán',
  REJECTED: 'Đã từ chối', STALE: 'Hết hiệu lực',
};

export function activeRequest(requests) {
  return requests.find(item => ['PENDING', 'APPROVED'].includes(item.status));
}

// Request filters only affect the history table, never the amounts or event status.
export function matchingRequests(requests, { status, code }) {
  const search = code.trim().toUpperCase();
  return requests.filter(item => (!status || item.status === status)
    && (!search || [item.code, item.receipt].some(value => value?.toUpperCase().includes(search))));
}

export function processingAmount(events, requests) {
  const open = new Set(requests.filter(item => ['PENDING', 'APPROVED'].includes(item.status))
    .map(item => item.eventId));
  // Event totals respect the payment date filter. Request amounts span the entire event.
  return events.reduce((sum, item) => open.has(item.eventId)
    ? sum + Number(item.totals.organizer) : sum, 0);
}

export function settlementStatus(event, request) {
  if (event.blockReason) return event.blockReason;
  if (request) return settlementLabels[request.status];
  return Number(event.totals.eligible) > 0 ? 'Có thể gửi yêu cầu' : 'Chưa có khoản quyết toán';
}

export function hasFinancialActivity(event, requests) {
  const { gross, paid, recovery, unmatched, organizer } = event.totals;
  return [gross, paid, recovery, unmatched, organizer].some(value => Number(value) !== 0 && value != null)
    || requests.some(request => request.eventId === event.eventId)
    || Boolean(event.blockReason?.includes('kiểm tra'));
}
