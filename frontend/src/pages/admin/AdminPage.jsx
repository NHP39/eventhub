import { Suspense, useState, useEffect } from 'react';
import { Link, Outlet, useLocation, Navigate } from 'react-router-dom';
import { organizerApi } from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { HiOutlineChartBar, HiOutlineCalendar, HiOutlineUsers, HiOutlineTicket, HiOutlineLocationMarker, HiOutlineClipboardCheck, HiOutlineXCircle, HiOutlineCreditCard, HiOutlineCog, HiMenu, HiX } from 'react-icons/hi';

function AdminSidebar() {
  const { isAdmin, isManager, user } = useAuth();
  const location = useLocation();
  const isActive = (path) => location.pathname.startsWith(path) ? 'active' : '';
  const [pendingCount, setPendingCount] = useState(0);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (isAdmin) {
      organizerApi.getPendingCount().then(res => setPendingCount(res.data.count)).catch(() => {});
    }
  }, [isAdmin]);

  return (
    <aside className="admin-sidebar" onKeyDown={event => {
      if (event.key === 'Escape' && open) {
        setOpen(false);
        event.currentTarget.querySelector('.admin-nav-toggle')?.focus();
      }
    }}>
      <button className="btn btn-outline admin-nav-toggle" type="button" aria-expanded={open}
        aria-controls="admin-navigation" onClick={() => setOpen(!open)}>
        {open ? <HiX size={22} /> : <HiMenu size={22} />} Menu quản lý
      </button>
      <nav id="admin-navigation" aria-label="Điều hướng quản lý" className={open ? 'is-open' : ''}
        onClick={event => { if (event.target.closest('a')) setOpen(false); }}>
      {/* Role Badge */}
      <div style={{ padding: '0 16px', marginBottom: 20 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 8 }}>
          <div style={{ width: 36, height: 36, borderRadius: '50%', background: isAdmin ? '#d81b2e' : '#181818', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: '1rem', fontWeight: 700, color: '#fff' }}>
            {user?.fullName?.charAt(0)}
          </div>
          <div>
            <div style={{ fontWeight: 600, fontSize: '0.9rem', color: '#fff' }}>{user?.fullName}</div>
            <div style={{ fontSize: '0.75rem', color: isAdmin ? '#e74c3c' : '#3498db', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.5px' }}>
              {isAdmin ? 'Quản trị viên' : '🏢 Ban tổ chức'}
            </div>
          </div>
        </div>
      </div>

      <div style={{ height: 1, background: 'var(--border)', margin: '0 16px 16px' }} />

      <Link to="/" style={{ opacity: 0.7, marginBottom: 12, fontSize: '0.9rem' }}>
        ← Trở về Trang chủ
      </Link>

      <Link to="/admin" className={location.pathname === '/admin' ? 'active' : ''}>
        <HiOutlineChartBar /> Tổng quan
      </Link>
      <Link to="/admin/events" className={isActive('/admin/events')}>
        <HiOutlineCalendar /> {isManager ? 'Sự kiện của tôi' : 'Quản lý sự kiện'}
      </Link>
      <Link to="/admin/bookings" className={isActive('/admin/bookings')}>
        <HiOutlineTicket /> {isManager ? 'Đơn đặt vé' : 'Quản lý đặt vé'}
      </Link>
      <Link to="/admin/check-in" className={isActive('/admin/check-in')}>
        <HiOutlineTicket /> Soát vé QR
      </Link>
      <Link to="/admin/cancellation-requests" className={isActive('/admin/cancellation-requests')}>
        <HiOutlineXCircle /> Yêu cầu hủy
      </Link>
      <Link to="/admin/finance" className={isActive('/admin/finance')}>
        <HiOutlineCreditCard /> {isAdmin ? 'Quản lý tài chính' : 'Doanh thu và quyết toán'}
      </Link>

      {isAdmin && (
        <>
          <div style={{ height: 1, background: 'var(--border)', margin: '12px 16px' }} />
          <div style={{ padding: '0 16px', fontSize: '0.7rem', color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '1px', marginBottom: 8, fontWeight: 600 }}>Nghiệp vụ / Hệ thống</div>
          <Link to="/admin/payments" className={isActive('/admin/payments')}>
            <HiOutlineCreditCard /> Giao dịch & Thanh toán
          </Link>
          <Link to="/admin/venues" className={isActive('/admin/venues')}>
            <HiOutlineLocationMarker /> Địa điểm
          </Link>
          <Link to="/admin/users" className={isActive('/admin/users')}>
            <HiOutlineUsers /> Người dùng
          </Link>
          <Link to="/admin/settings" className={isActive('/admin/settings')}>
            <HiOutlineCog /> Cấu hình hệ thống
          </Link>
          <Link to="/admin/organizer-requests" className={isActive('/admin/organizer-requests')} style={{ position: 'relative' }}>
            <HiOutlineClipboardCheck /> Duyệt BTC
            {pendingCount > 0 && (
              <span style={{ position: 'absolute', right: 16, background: '#e74c3c', color: '#fff', borderRadius: '10px', padding: '1px 8px', fontSize: '0.7rem', fontWeight: 700, minWidth: 20, textAlign: 'center' }}>
                {pendingCount}
              </span>
            )}
          </Link>
        </>
      )}
      </nav>
    </aside>
  );
}

export default function AdminPage() {
  const { isAdmin, isManager, loading } = useAuth();
  if (loading) return <div className="spinner" />;
  if (!isAdmin && !isManager) return <Navigate to="/" />;

  return (
    <div className="admin-layout">
      <AdminSidebar />
      <div className="admin-content">
        <Suspense fallback={<div className="spinner" role="status" aria-label="Đang tải" />}>
          <Outlet />
        </Suspense>
      </div>
    </div>
  );
}
