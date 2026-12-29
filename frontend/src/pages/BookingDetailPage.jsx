import { useState, useEffect } from 'react';
import { useParams, Link } from 'react-router-dom';
import { bookingApi, paymentApi } from '../services/api';
import {
  formatCurrency, formatDateTime, formatDate, formatPaymentDeadline, parseVietnamTime, STATUS_LABELS, STATUS_COLORS,
} from '../utils/helpers';
import { describeTicketUsage } from '../utils/checkInStatus';
import { loadTicketQrImages } from '../utils/ticketActions';
import toast from 'react-hot-toast';

export default function BookingDetailPage() {
  const { id } = useParams();
  const [booking, setBooking] = useState(null);
  const [loading, setLoading] = useState(true);
  const [paying, setPaying] = useState(false);
  const [clock, setClock] = useState(Date.now);
  const [qrResult, setQrResult] = useState(null);
  const pending = booking?.status === 'PENDING' && String(booking.id) === id;
  const deadline = pending ? parseVietnamTime(booking.expiresAt) : NaN;
  const hasDeadline = Number.isFinite(deadline);
  const secondsLeft = hasDeadline ? Math.max(0, Math.ceil((deadline - clock) / 1000)) : null;
  const deadlineReached = secondsLeft === 0;
  const currentQr = qrResult?.booking === booking ? qrResult : null;
  const qrImages = currentQr?.images || [];

  useEffect(() => {
    let active = true;
    bookingApi.getById(id)
      .then(res => {
        if (active) {
          setClock(Date.now());
          setBooking(res.data);
        }
      })
      .catch(err => {
        if (active) {
          setBooking(null);
          toast.error(err.response?.data?.message || 'Không thể tải thông tin đơn đặt vé');
        }
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [id]);

  useEffect(() => {
    if (!hasDeadline || deadlineReached) return undefined;
    const tick = () => setClock(Date.now());
    const interval = window.setInterval(tick, 1000);
    window.addEventListener('focus', tick);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener('focus', tick);
    };
  }, [hasDeadline, deadlineReached]);

  useEffect(() => {
    if (!pending || !deadlineReached) return undefined;
    let active = true;
    let retry;
    const refreshStatus = async () => {
      try {
        const { data } = await bookingApi.getById(id);
        if (!active) return;
        setBooking(current => current?.status === 'PENDING' && String(current.id) === id ? data : current);
        if (data.status !== 'PENDING' || parseVietnamTime(data.expiresAt) > Date.now()) return;
      } catch (err) {
        if ([401, 403, 404].includes(err.response?.status)) return;
      }
      if (active) retry = window.setTimeout(refreshStatus, 3000);
    };
    refreshStatus();
    return () => {
      active = false;
      window.clearTimeout(retry);
    };
  }, [id, pending, deadlineReached]);

  useEffect(() => {
    if (booking?.status !== 'CONFIRMED' || !booking.qrSecretToken) {
      return undefined;
    }

    let active = true;
    let objectUrls = [];
    loadTicketQrImages(booking, id, bookingApi.getQrImage)
      .then(images => {
        if (active) {
          objectUrls = images;
          setQrResult({ booking, images });
        } else {
          images.forEach(image => URL.revokeObjectURL(image));
        }
      })
      .catch(() => {
        if (active) setQrResult({ booking, error: true });
      });

    return () => {
      active = false;
      objectUrls.forEach(image => URL.revokeObjectURL(image));
    };
  }, [booking, id]);

  const handlePayment = async () => {
    if (hasDeadline && Date.now() >= deadline) {
      setClock(Date.now());
      return;
    }
    setPaying(true);
    try {
      const res = await paymentApi.createZaloPayOrder(parseInt(id));
      if (res.data && res.data.paymentUrl) {
        let paymentUrl;
        try {
          paymentUrl = new URL(res.data.paymentUrl);
        } catch {
          toast.error('ZaloPay không trả về liên kết thanh toán hợp lệ');
          setPaying(false);
          return;
        }
        const isZaloPayHost = paymentUrl.hostname === 'zalopay.vn'
          || paymentUrl.hostname.endsWith('.zalopay.vn');
        if (paymentUrl.protocol !== 'https:' || !isZaloPayHost) {
          toast.error('ZaloPay không trả về liên kết thanh toán hợp lệ');
          setPaying(false);
          return;
        }
        window.location.assign(paymentUrl.href);
      } else {
        toast.error('Không thể lấy liên kết thanh toán');
        setPaying(false);
      }
    } catch (err) {
      toast.error(err.response?.data?.message || 'Lỗi kết nối Cổng thanh toán');
      setPaying(false);
    }
  };

  const handleCancel = async () => {
    if (!confirm('Bạn chắc chắn muốn hủy đơn đặt vé này?')) return;
    try {
      await bookingApi.cancel(id);
      toast.success('Đã hủy đơn đặt vé');
      const res = await bookingApi.getById(id);
      setBooking(res.data);
    } catch (err) {
      toast.error(err.response?.data?.message || 'Hủy thất bại');
    }
  };

  if (loading || (booking && String(booking.id) !== id)) return <div className="container section"><div className="spinner" /></div>;
  if (!booking) return <div className="container section"><div className="empty-state"><p>Không tìm thấy</p></div></div>;

  return (
    <div className="container section fade-in" style={{ maxWidth: 800, margin: '0 auto', padding: '40px 24px' }}>
      <div className="booking-summary-row" style={{ marginBottom: 32 }}>
        <div>
          <h1 style={{ fontSize: '1.6rem', fontWeight: 800 }}>Chi tiết đặt vé</h1>
          <div className="booking-code" style={{ fontSize: '1.1rem', marginTop: 4 }}>#{booking.bookingCode}</div>
        </div>
        <span className="badge" style={{ background: STATUS_COLORS[booking.status], color: 'white', fontSize: '0.85rem', padding: '6px 16px' }}>
          {STATUS_LABELS[booking.status] || booking.status}
        </span>
      </div>

      {/* Event Info */}
      <div className="card" style={{ padding: 24, marginBottom: 24 }}>
        <h3 style={{ fontWeight: 700, marginBottom: 12 }}>📅 {booking.eventTitle}</h3>
        {booking.eventDate && (
          <p style={{ color: 'var(--success)', fontWeight: 600, marginBottom: 8 }}>
            Ngày tham gia đi xem: {formatDate(booking.eventDate)}
          </p>
        )}
        <p style={{ color: 'var(--text-muted)' }}>Thời gian đặt: {formatDateTime(booking.bookingDate)}</p>
      </div>

      {/* Ticket Details */}
      <div className="card" style={{ padding: 24, marginBottom: 24 }}>
        <h3 style={{ fontWeight: 700, marginBottom: 16 }}>🎫 Chi tiết vé</h3>
        {booking.bookingDetails?.map(d => (
          <div key={d.id} className="booking-summary-row" style={{ padding: '12px 0', borderBottom: '1px solid var(--border)' }}>
            <div>
              <div style={{ fontWeight: 600 }}>{d.ticketCategoryName}</div>
              <div style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>{d.zoneName} × {d.quantity}</div>
            </div>
            <div style={{ fontWeight: 600, color: 'var(--primary-light)' }}>{formatCurrency(d.subtotal)}</div>
          </div>
        ))}
        {booking.serviceFee != null && (
          <div className="booking-summary-row" style={{ padding: '12px 0', borderBottom: '1px solid var(--border)' }}>
            <span>Phí dịch vụ</span>
            <span>{formatCurrency(booking.serviceFee)}</span>
          </div>
        )}
        <div className="booking-summary-row" style={{ paddingTop: 16, fontWeight: 800, fontSize: '1.2rem' }}>
          <span>Tổng cộng</span>
          <span style={{ color: 'var(--accent)' }}>{formatCurrency(booking.totalAmount)}</span>
        </div>
      </div>

      {/* Payment Info */}
      {booking.payment && (
        <div className="card" style={{ padding: 24, marginBottom: 24 }}>
          <h3 style={{ fontWeight: 700, marginBottom: 12 }}>💳 Thanh toán</h3>
          <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--text-secondary)' }}>
            <span>Phương thức: {booking.payment.paymentMethod === 'ZALOPAY' ? 'ZaloPay' : booking.payment.paymentMethod}</span>
            <span className="badge" style={{ background: STATUS_COLORS[booking.payment.status], color: 'white' }}>
              {STATUS_LABELS[booking.payment.status]}
            </span>
          </div>
        </div>
      )}

      {/* Printable electronic ticket */}
      {booking.status === 'CONFIRMED' && (
        <div className="card electronic-ticket">
          <div className="electronic-ticket-header">
            <div>
              <h3>🎫 VÉ ĐIỆN TỬ</h3>
              <div className="booking-code">#{booking.bookingCode}</div>
            </div>
            <button type="button" className="btn btn-primary print-ticket-button" onClick={() => window.print()}>
              🖨️ In / Lưu PDF
            </button>
          </div>
          <div className="electronic-ticket-info">
            <div><span>Sự kiện</span><strong>{booking.eventTitle}</strong></div>
            <div><span>Khách hàng</span><strong>{booking.userFullName}</strong></div>
            <div><span>Email</span><strong>{booking.userEmail}</strong></div>
            <div><span>Ngày tham gia</span><strong>{formatDate(booking.eventDate || booking.bookingDate)}</strong></div>
            <div><span>Số lượng</span><strong>{booking.totalTickets} vé</strong></div>
            {booking.serviceFee != null && <div><span>Phí dịch vụ</span><strong>{formatCurrency(booking.serviceFee)}</strong></div>}
            <div><span>Tổng tiền</span><strong>{formatCurrency(booking.totalAmount)}</strong></div>
          </div>
          <div className="electronic-ticket-categories">
            {booking.bookingDetails?.map(detail => (
              <span key={detail.id}>{detail.ticketCategoryName} – {detail.zoneName} × {detail.quantity}</span>
            ))}
          </div>
          {qrImages.length > 0 ? (
            <div className="electronic-ticket-qr-grid">
              {qrImages.map((image, index) => (
                <div key={image} className="electronic-ticket-qr">
                  <img src={image} alt={`Mã QR vé ${index + 1}`} />
                  <strong>Vé {index + 1}/{qrImages.length}</strong>
                  <span>{describeTicketUsage(booking, index + 1)}</span>
                </div>
              ))}
            </div>
          ) : (
            <p className="electronic-ticket-loading">
              {!booking.qrSecretToken ? 'Đơn này chưa có mã QR.' : currentQr?.error
                ? 'Không tải được mã QR. Hãy thử tải lại trang.' : 'Đang tải mã QR...'}
            </p>
          )}
          <p className="electronic-ticket-note">Mỗi mã QR chỉ được sử dụng một lần khi check-in. Không chia sẻ mã cho người khác.</p>
        </div>
      )}

      {pending && hasDeadline && (
        <div className="card" style={{ padding: 16, marginBottom: 16 }}>
          <p>Hạn thanh toán (giờ Việt Nam) <strong>{formatPaymentDeadline(deadline)}</strong></p>
          {deadlineReached ? (
            <p role="status">Đã hết thời gian giữ vé. Đang cập nhật trạng thái đơn...</p>
          ) : (
            <p>Thời gian còn lại <strong role="timer">
              {String(Math.floor(secondsLeft / 60)).padStart(2, '0')}:{String(secondsLeft % 60).padStart(2, '0')}
            </strong></p>
          )}
        </div>
      )}
      {/* Actions */}
      <div className="inline-actions">
        {booking.status === 'PENDING' && (
          <>
            <button className="btn btn-primary" onClick={handlePayment} disabled={paying || deadlineReached}>
              {paying ? 'Đang xử lý...' : '💳 Thanh toán'}
            </button>
            <button className="btn btn-danger" onClick={handleCancel}>Hủy đơn</button>
          </>
        )}
        {booking.zalopayStarted && booking.status !== 'CONFIRMED' && (
          <Link to={`/payment-result?bookingId=${booking.id}`} className="btn btn-outline">Kiểm tra thanh toán</Link>
        )}
        <Link to="/bookings" className="btn btn-outline">← Quay lại</Link>
      </div>
    </div>
  );
}
