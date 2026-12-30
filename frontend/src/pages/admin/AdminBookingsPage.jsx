import { describeAttendance } from '../../utils/checkInStatus';
import ScrollableTable from '../../components/ScrollableTable';
import { useState, useEffect } from 'react';
import { bookingApi } from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { formatCurrency, formatDateTime, STATUS_LABELS, STATUS_COLORS } from '../../utils/helpers';

export default function AdminBookingsPage() {
  const { isManager } = useAuth();
  const [bookings, setBookings] = useState([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);

  const [loadedKey, setLoadedKey] = useState(null);
  const [error, setError] = useState('');
  const [draft, setDraft] = useState('');
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('');
  const queryKey = JSON.stringify([page, keyword, status]);
  const loading = loadedKey !== queryKey;

  useEffect(() => {
    let active = true;
    bookingApi.getAll({ page, size: 20, keyword, status: status || undefined })
      .then(({ data }) => {
        if (!active) return;
        const rows = Array.isArray(data) ? data : data?.content;
        if (!Array.isArray(rows)) throw new Error('Dữ liệu danh sách không hợp lệ');
        setError('');
        setBookings(rows);
        setTotalPages(data.totalPages || 0);
      })
      .catch(err => {
        if (active) setError(err.response?.data?.message || 'Không tải được dữ liệu. Vui lòng thử lại.');
      })
      .finally(() => { if (active) setLoadedKey(queryKey); });
    return () => { active = false; };
  }, [page, keyword, status, queryKey]);


  return (
    <>
      <div className="admin-header">
        <h1>🎫 {isManager ? 'Đơn đặt vé' : 'Quản lý đặt vé'}</h1>
        {isManager && <p style={{ color: 'var(--text-muted)', margin: '4px 0 0', fontSize: '0.9rem' }}>Chỉ hiển thị đơn đặt vé thuộc sự kiện bạn quản lý</p>}
      </div>

      <form style={{ display: 'flex', flexWrap: 'wrap', gap: 12, marginBottom: 16 }}
        onSubmit={e => { e.preventDefault(); setPage(0); setKeyword(draft.trim()); }}>
        <input type="search" className="form-input" style={{ maxWidth: 320 }} placeholder="Mã đơn hoặc tên sự kiện"
          aria-label="Mã đơn hoặc tên sự kiện" value={draft} onChange={e => setDraft(e.target.value)} />
        <select className="form-input" style={{ maxWidth: 220 }} value={status} aria-label="Trạng thái đơn"
          onChange={e => { setPage(0); setKeyword(draft.trim()); setStatus(e.target.value); }}>
          <option value="">Tất cả trạng thái</option>
          {['PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED'].map(key =>
            <option key={key} value={key}>{STATUS_LABELS[key]}</option>)}
        </select>
        <button className="btn btn-primary">Tìm đơn</button>
        {(keyword || status || draft) && <button type="button" className="btn btn-outline"
          onClick={() => { setDraft(''); setKeyword(''); setStatus(''); setPage(0); }}>Xóa bộ lọc</button>}
      </form>
      {!loading && error ? <p role="alert">{error}</p> : loading ? <div className="spinner" /> : (
        <>
          <ScrollableTable label="Đơn đặt vé">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Mã</th><th>Khách hàng</th><th>Sự kiện</th><th>Số vé</th><th>Tổng tiền</th><th>Trạng thái</th><th>Check-in</th><th>Thời gian</th>
                </tr>
              </thead>
              <tbody>
                {bookings.length === 0 ? (
                  <tr><td colSpan={8} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                    {keyword || status ? 'Không tìm thấy đơn phù hợp' : isManager ? 'Chưa có đơn đặt vé nào cho sự kiện của bạn' : 'Chưa có đơn đặt vé nào'}
                  </td></tr>
                ) : bookings.map(b => (
                  <tr key={b.id}>
                    <td className="booking-code">{b.bookingCode}</td>
                    <td>
                      <div style={{ fontWeight: 500 }}>{b.userFullName || 'Khách vãng lai'}</div>
                      <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{b.userEmail}</div>
                    </td>
                    <td style={{ maxWidth: 200, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{b.eventTitle}</td>
                    <td>{b.totalTickets}</td>
                    <td style={{ fontWeight: 600, color: 'var(--primary-light)' }}>{formatCurrency(b.totalAmount)}</td>
                    <td>
                      <span className="badge" style={{ background: STATUS_COLORS[b.status], color: 'white' }}>
                        {STATUS_LABELS[b.status] || b.status}
                      </span>
                    </td>
                    <td>
                      {b.status === 'CONFIRMED' ? (
                        <span className="badge" style={{ background: !b.isCheckedIn ? '#64748b' : b.checkedInTicketCount < b.totalTickets && !b.legacyCheckIn ? '#b45309' : '#15803d', color: 'white', fontSize: '0.75rem' }}>
                          <Attendance booking={b} />
                        </span>
                      ) : '—'}
                    </td>
                    <td style={{ fontSize: '0.85rem' }}>{formatDateTime(b.bookingDate)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </ScrollableTable>
          {totalPages > 1 && (
            <div className="pagination">
              {Array.from({ length: totalPages }, (_, i) => (
                <button key={i} className={i === page ? 'active' : ''} onClick={() => setPage(i)}>{i + 1}</button>
              ))}
            </div>
          )}
        </>
      )}
    </>
  );
}

function Attendance({ booking }) {
  const { count, label } = describeAttendance({ ...booking, ticketCount: booking.totalTickets });
  return count == null || booking.legacyCheckIn ? label : label + ' (' + count + '/' + booking.totalTickets + ')';
}
