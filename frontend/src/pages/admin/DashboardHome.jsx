import ChartFrame from './ChartFrame';
import ScrollableTable from '../../components/ScrollableTable';
import EventArtwork from '../../components/EventArtwork';
import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { dashboardApi } from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { formatCurrency, STATUS_COLORS, STATUS_LABELS } from '../../utils/helpers';
import { HiOutlineChartBar, HiOutlineCalendar, HiOutlineUsers, HiOutlineTicket, HiOutlineClock, HiOutlineShieldCheck } from 'react-icons/hi';
import { AreaChart, Area, XAxis, YAxis, CartesianGrid, Tooltip as RechartsTooltip, PieChart, Pie, Cell, Legend } from 'recharts';

export default function DashboardHome() {
  const { isAdmin } = useAuth();
  const [stats, setStats] = useState(null);
  const [loading, setLoading] = useState(true);
  const [daysFilter, setDaysFilter] = useState(7);

  useEffect(() => {
    dashboardApi.getStats()
      .then(res => setStats(res.data))
      .catch(() => setStats(null))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <div className="spinner" />;

  if (!stats) return (
    <div className="empty-state" role="alert">
      <p>Không thể tải số liệu thống kê.</p>
      <button className="btn btn-outline" onClick={() => window.location.reload()}>Thử lại</button>
    </div>
  );

  let cards = [
    { icon: <HiOutlineCalendar />, label: 'Sự kiện', value: stats?.totalEvents || 0, color: '#d81b2e' },
    { icon: <HiOutlineTicket />, label: 'Đơn đặt vé', value: stats?.totalBookings || 0, color: '#e0e0e0' },
    { icon: <HiOutlineChartBar />, label: 'Tổng thu trước khi hoàn tiền', value: formatCurrency(stats?.totalRevenue || 0), color: '#ffeaa7' },
  ];

  if (isAdmin) {
    cards.splice(2, 0, { icon: <HiOutlineUsers />, label: 'Người dùng', value: stats?.totalUsers || 0, color: '#b01525' });
    if (stats?.pendingEvents > 0) {
      cards.push({ icon: <HiOutlineClock />, label: 'Chờ duyệt', value: stats.pendingEvents, color: '#e67e22' });
    }
    if (stats?.pendingOrganizerRequests > 0) {
      cards.push({ icon: <HiOutlineShieldCheck />, label: 'Duyệt BTC', value: stats.pendingOrganizerRequests, color: '#e74c3c' });
    }
  }

  // Chart data manipulations
  const chartData = stats?.dailyRevenues ? stats.dailyRevenues.slice(-daysFilter) : [];

  const pieData = [
    { name: 'Đã xác nhận', value: stats?.confirmedBookings || 0, color: '#00b894' },
    { name: 'Chờ thanh toán', value: stats?.pendingBookings || 0, color: '#e6a23c' },
    { name: 'Hết hạn', value: stats?.expiredBookings || 0, color: '#8395a7' },
    { name: 'Đã huỷ', value: stats?.cancelledBookings || 0, color: '#d63031' }
  ];

  return (
    <>
      <div className="admin-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h1>📊 {isAdmin ? 'Tổng quan' : 'Tổng quan sự kiện của tôi'}</h1>
      </div>

      <div className="dashboard-stats">
        {cards.map((c, i) => (
          <div key={i} className="card dashboard-stat">
            <div className="dashboard-stat-icon" style={{ background: `${c.color}20`, color: c.color }}>
              {c.icon}
            </div>
            <div>
              <div className="dashboard-stat-value">{c.value}</div>
              <div style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', fontWeight: 500 }}>{c.label}</div>
            </div>
          </div>
        ))}
      </div>

      {stats?.totalTicketRevenue != null && (
        <div className="card" style={{ padding: 16, marginBottom: 24, display: 'flex', gap: 24, flexWrap: 'wrap' }}>
          {isAdmin && <>
            <span>Tiền vé <strong>{formatCurrency(stats.totalTicketRevenue)}</strong></span>
            <span>Phí dịch vụ <strong>{formatCurrency(stats.totalServiceFees)}</strong></span>
            <span>Đã hoàn thực tế <strong>{formatCurrency(stats.totalRefunds)}</strong></span>
            {stats.totalSimulatedRefunds > 0 && <span>Hoàn tiền thử nghiệm <strong>{formatCurrency(stats.totalSimulatedRefunds)}</strong></span>}
            {stats.totalCommission != null && <span>Hoa hồng <strong>{formatCurrency(stats.totalCommission)}</strong></span>}
          </>}
          {stats.totalOrganizerRevenue != null && <span>Doanh thu ban tổ chức <strong>{formatCurrency(stats.totalOrganizerRevenue)}</strong></span>}
          {stats.ordersNeedingReview > 0 && <span>{stats.ordersNeedingReview} đơn cần kiểm tra giao dịch</span>}
          <Link to="/admin/finance">Xem doanh thu và quyết toán</Link>
        </div>
      )}

      <div className="dashboard-charts">

        {/* Doanh thu Area Chart */}
        <div className="card" style={{ padding: '24px' }}>
          <div className="dashboard-chart-header">
            <div>
               <h3 style={{ fontWeight: 700, margin: 0 }}>📈 Phân tích Doanh thu</h3>
               <div style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', marginTop: '4px' }}>Theo ngày thanh toán thành công</div>
            </div>
            <select className="form-control" style={{ width: 'auto', padding: '8px 16px', border: 'none', background: 'var(--bg-input)', color: '#e2e8f0', cursor: 'pointer' }} value={daysFilter} onChange={e => setDaysFilter(Number(e.target.value))}>
              <option value={7} style={{ background: 'var(--bg-card)', color: '#fff' }}>7 Ngày qua</option>
              <option value={15} style={{ background: 'var(--bg-card)', color: '#fff' }}>15 Ngày qua</option>
              <option value={30} style={{ background: 'var(--bg-card)', color: '#fff' }}>30 Ngày qua</option>
            </select>
          </div>

          <div style={{ width: '100%', height: 350 }}>
            {chartData.length > 0 ? (
              <ChartFrame height={350}>
                <AreaChart data={chartData} margin={{ top: 10, right: 10, left: 10, bottom: 0 }}>
                  <defs>
                    <linearGradient id="colorRevenue" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="5%" stopColor="var(--primary)" stopOpacity={0.8}/>
                      <stop offset="95%" stopColor="var(--primary)" stopOpacity={0}/>
                    </linearGradient>
                  </defs>
                  <XAxis dataKey="date" stroke="#94a3b8" fontSize={12} tickLine={false} axisLine={false} style={{ fill: '#94a3b8' }} />
                  <YAxis stroke="#94a3b8" fontSize={12} tickLine={false} axisLine={false} tickFormatter={(val) => `${val / 1000}k`} style={{ fill: '#94a3b8' }} />
                  <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="var(--border)" />
                  <RechartsTooltip
                    contentStyle={{ backgroundColor: 'var(--bg-card)', borderColor: 'var(--border)', borderRadius: '8px', color: '#fff' }}
                    itemStyle={{ color: 'var(--primary-light)' }}
                    formatter={(value) => [formatCurrency(value), 'Thực thu']}
                  />
                  <Area type="monotone" dataKey="revenue" stroke="var(--primary)" strokeWidth={3} fillOpacity={1} fill="url(#colorRevenue)" />
                </AreaChart>
              </ChartFrame>
            ) : (
              <div style={{ height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--text-muted)' }}>
                Chưa có dữ liệu giao dịch
              </div>
            )}
          </div>
        </div>

        {/* Trạng thái Booking Pie Chart */}
        <div className="card" style={{ padding: '24px', display: 'flex', flexDirection: 'column' }}>
          <h3 style={{ fontWeight: 700, margin: 0 }}>🎯 Trạng thái đơn vé</h3>
          <div style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', marginTop: '4px' }}>Tỷ lệ theo tổng số đơn đặt vé</div>

          <div style={{ flex: 1, width: '100%', minHeight: 250, display: 'flex', alignItems: 'center', justifyContent: 'center', marginTop: '20px' }}>
            {pieData.some(item => item.value > 0) ? (
              <ChartFrame height={250}>
                <PieChart>
                  <Pie data={pieData} cx="50%" cy="50%" innerRadius={70} outerRadius={90} paddingAngle={5} dataKey="value">
                    {pieData.map((entry, index) => <Cell key={`cell-${index}`} fill={entry.color} />)}
                  </Pie>
                  <RechartsTooltip
                    contentStyle={{ backgroundColor: 'var(--bg-dark)', borderColor: 'var(--border)', borderRadius: '8px', color: '#fff' }}
                  />
                  <Legend verticalAlign="bottom" height={36}/>
                </PieChart>
              </ChartFrame>
            ) : <p>Chưa có vé xác nhận hoặc đã hủy</p>}
          </div>
        </div>

      </div>

      {/* Recent Bookings Table */}
      {stats?.recentBookings && stats.recentBookings.length > 0 && (
        <div className="card" style={{ padding: '24px', marginTop: '24px' }}>
          <h3 style={{ fontWeight: 700, margin: '0 0 16px 0' }}>🕐 Đơn đặt vé gần đây</h3>
          <ScrollableTable label="Đơn đặt vé gần đây">
            <table className="data-table">
              <thead>
                <tr><th>Mã</th><th>Khách hàng</th><th>Sự kiện</th><th>Tổng tiền</th><th>Trạng thái</th></tr>
              </thead>
              <tbody>
                {stats.recentBookings.slice(0, 5).map(b => (
                  <tr key={b.id}>
                    <td className="booking-code">{b.bookingCode}</td>
                    <td>{b.userFullName || 'Khách'}</td>
                    <td style={{ maxWidth: 200, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{b.eventTitle}</td>
                    <td style={{ fontWeight: 600, color: 'var(--primary-light)' }}>{formatCurrency(b.totalAmount)}</td>
                    <td>
                      <span className="badge" style={{ background: STATUS_COLORS[b.status], color: 'white' }}>
                        {STATUS_LABELS[b.status] || b.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </ScrollableTable>
        </div>
      )}

      {/* Top Events - visible to both Admin and Manager */}
      {stats?.topEvents && stats.topEvents.length > 0 && (
        <div className={isAdmin ? 'dashboard-rankings dashboard-rankings-admin' : 'dashboard-rankings'}>
          <div className="card" style={{ padding: '24px' }}>
            <h3 style={{ fontWeight: 700, margin: '0 0 16px 0', color: '#0984e3' }}>🔥 Top Sự kiện Doanh thu</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
              {stats.topEvents.map((e, idx) => (
                <div key={e.id} className="dashboard-ranking-row">
                  <div style={{ fontSize: '1.2rem', fontWeight: 800, color: idx < 3 ? '#e74c3c' : 'var(--text-muted)', width: '24px' }}>#{idx + 1}</div>
                  <EventArtwork sources={[e.imageUrl]} className="dashboard-ranking-artwork" />
                  <div style={{ flex: 1, overflow: 'hidden' }}>
                    <div style={{ fontWeight: 600, fontSize: '0.95rem', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{e.title}</div>
                    <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{e.totalTickets} vé bán ra</div>
                  </div>
                  <div style={{ fontWeight: 700, color: 'var(--primary-light)' }}>
                    {formatCurrency(e.totalRevenue)}
                  </div>
                </div>
              ))}
            </div>
          </div>

          {/* Top Organizers - Admin only */}
          {isAdmin && (
            <div className="card" style={{ padding: '24px' }}>
              <h3 style={{ fontWeight: 700, margin: '0 0 16px 0', color: '#00b894' }}>👑 Top Ban tổ chức</h3>
              {stats?.topOrganizers && stats.topOrganizers.length > 0 ? (
                <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
                  {stats.topOrganizers.map((o, idx) => (
                    <div key={o.id} className="dashboard-ranking-row">
                      <div style={{ fontSize: '1.2rem', fontWeight: 800, color: idx < 3 ? '#f1c40f' : 'var(--text-muted)', width: '24px' }}>#{idx + 1}</div>
                      <div style={{ width: '44px', height: '44px', borderRadius: '50%', background: '#181818', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', fontWeight: 'bold' }}>
                        {o.fullName?.charAt(0)}
                      </div>
                      <div style={{ flex: 1, overflow: 'hidden' }}>
                        <div style={{ fontWeight: 600, fontSize: '0.95rem', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{o.fullName}</div>
                        <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{o.totalEvents} sự kiện | {o.totalTickets} vé</div>
                      </div>
                      <div style={{ fontWeight: 700, color: 'var(--primary-light)' }}>
                        {formatCurrency(o.totalRevenue)}
                      </div>
                    </div>
                  ))}
                </div>
              ) : (
                <div style={{ color: 'var(--text-muted)', textAlign: 'center', padding: '20px' }}>Chưa có dữ liệu</div>
              )}
            </div>
          )}
        </div>
      )}
    </>
  );
}
