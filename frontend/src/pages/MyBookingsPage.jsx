import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { bookingApi, getAllPages } from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import { formatCurrency, formatDateTime, STATUS_LABELS, STATUS_COLORS } from '../utils/helpers';
import { filterBookings } from '../utils/eventFilters';

const PAGE_SIZE = 10;

export default function MyBookingsPage() {
  const { user } = useAuth();
  const [bookings, setBookings] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [page, setPage] = useState(0);
  const [keyword, setKeyword] = useState('');
  const [status, setStatus] = useState('ALL');

  useEffect(() => {
    getAllPages(bookingApi.getMy)
      .then(setBookings)
      .catch(() => setLoadError(true))
      .finally(() => setLoading(false));
  }, []);

  const filteredBookings = useMemo(
    () => filterBookings(bookings, keyword, status),
    [bookings, keyword, status]
  );
  const totalPages = Math.ceil(filteredBookings.length / PAGE_SIZE);
  const safePage = totalPages === 0 ? 0 : Math.min(page, totalPages - 1);
  const visibleBookings = filteredBookings.slice(safePage * PAGE_SIZE, (safePage + 1) * PAGE_SIZE);

  if (loadError) return (
    <div className="container section empty-state" role="alert">
      <p>Không thể tải danh sách vé.</p>
      <button className="btn btn-outline" onClick={() => window.location.reload()}>Thử lại</button>
    </div>
  );

  const updateKeyword = (value) => {
    setKeyword(value);
    setPage(0);
  };

  const updateStatus = (value) => {
    setStatus(value);
    setPage(0);
  };

  return (
    <div className="container section fade-in" style={{ maxWidth: 900, margin: '0 auto', padding: '40px 24px' }}>
      {/* Profile Header */}
      <div className="profile-header">
        <div className="profile-avatar">{user?.fullName?.charAt(0)}</div>
        <div>
          <h2 style={{ fontWeight: 700 }}>{user?.fullName}</h2>
          <p style={{ color: 'var(--text-muted)' }}>{user?.email}</p>
        </div>
      </div>

      <h2 style={{ fontWeight: 700, marginBottom: 24 }}>🎫 Vé của tôi</h2>

      <div className="booking-filter-bar">
        <div className="filter-field booking-search-field">
          <label htmlFor="booking-search">Tìm kiếm</label>
          <input id="booking-search" type="search" value={keyword}
            onChange={event => updateKeyword(event.target.value)}
            placeholder="Tên sự kiện hoặc mã booking" />
        </div>
        <div className="filter-field">
          <label htmlFor="booking-status">Trạng thái</label>
          <select id="booking-status" value={status} onChange={event => updateStatus(event.target.value)}>
            <option value="ALL">Tất cả</option>
            <option value="PENDING">Chờ thanh toán</option>
            <option value="CONFIRMED">Đã thanh toán</option>
            <option value="CANCELLED">Đã hủy</option>
            <option value="EXPIRED">{STATUS_LABELS.EXPIRED}</option>
            <option value="CHECKED_IN">Đã check-in</option>
          </select>
        </div>
      </div>

      {!loading && (
        <p className="filter-result-summary">Tìm thấy <strong>{filteredBookings.length}</strong> đơn đặt vé</p>
      )}

      {loading ? <div className="spinner" /> : (
        <>
          {visibleBookings.length > 0 ? visibleBookings.map(b => (
            <Link to={`/bookings/${b.id}`} key={b.id} className="booking-card">
              <div className="booking-header">
                <div>
                  <div className="booking-code">#{b.bookingCode}</div>
                  <h3 style={{ fontWeight: 600, marginTop: 4 }}>{b.eventTitle}</h3>
                </div>
                <span className="badge" style={{ background: STATUS_COLORS[b.status], color: 'white' }}>
                  {STATUS_LABELS[b.status] || b.status}
                </span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--text-muted)', fontSize: '0.9rem' }}>
                <span>{formatDateTime(b.bookingDate)} • {b.totalTickets} vé</span>
                <span style={{ fontWeight: 700, color: 'var(--primary-light)' }}>{formatCurrency(b.totalAmount)}</span>
              </div>
            </Link>
          )) : (
            <div className="empty-state">
              <p>{bookings.length === 0 ? 'Bạn chưa có đơn đặt vé nào' : 'Không tìm thấy đơn đặt vé phù hợp'}</p>
              {bookings.length === 0 && <Link to="/events" className="btn btn-primary" style={{ marginTop: 16 }}>Khám phá sự kiện</Link>}
            </div>
          )}

          {totalPages > 1 && (
            <div className="pagination">
              {Array.from({ length: totalPages }, (_, i) => (
                <button key={i} className={i === safePage ? 'active' : ''} onClick={() => setPage(i)}>{i + 1}</button>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
