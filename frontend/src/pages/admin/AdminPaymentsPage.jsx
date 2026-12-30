import ScrollableTable from '../../components/ScrollableTable';
import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import api, { getAllPages } from '../../services/api';
import toast from 'react-hot-toast';
import { formatCurrency, formatDateTime } from '../../utils/helpers';

export default function AdminPaymentsPage() {
  const [payments, setPayments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [confirming, setConfirming] = useState(null);

  const loadPayments = (signal) => {
    setLoading(true);
    getAllPages(params => api.get('/payment/all', { params, signal }), {}, signal)
      .then(setPayments)
      .catch(() => { if (!signal?.aborted) toast.error('Lỗi tải danh sách thanh toán'); })
      .finally(() => { if (!signal?.aborted) setLoading(false); });
  };

  const confirmRefund = async payment => {
    const mode = window.prompt('Nhập “mô phỏng” hoặc “thực tế” để phân loại hoàn tiền.');
    if (mode === null) return;
    const normalized = mode.trim().toLowerCase();
    if (normalized !== 'mô phỏng' && normalized !== 'thực tế') return toast.error('Chọn “mô phỏng” hoặc “thực tế”');
    const evidence = window.prompt('Nhập bằng chứng hoặc mã tham chiếu hoàn tiền đã thực hiện.');
    if (evidence === null) return;
    if (!evidence.trim() || evidence.trim().length > 1000) return toast.error('Bằng chứng phải từ 1 đến 1.000 ký tự');
    setConfirming(payment.id);
    try {
      await api.post(`/payment/${payment.id}/confirm-refund`, { evidence: evidence.trim(), simulated: normalized === 'mô phỏng' });
      toast.success('Đã ghi nhận xác nhận hoàn tiền');
      loadPayments();
    } catch (error) {
      toast.error(error.response?.data?.message || 'Không xác nhận được hoàn tiền');
    } finally { setConfirming(null); }
  };

  useEffect(() => {
    const controller = new AbortController();
    loadPayments(controller.signal);
    return () => controller.abort();
  }, []);

  const getStatusBadge = (status) => {
    switch (status) {
      case 'SUCCESS': return <span className="badge" style={{ background: '#27ae60', color: '#fff' }}>Thành công</span>;
      case 'PENDING': return <span className="badge" style={{ background: '#f39c12', color: '#fff' }}>Chờ TT</span>;
      case 'FAILED': return <span className="badge" style={{ background: '#e74c3c', color: '#fff' }}>Thất bại</span>;
      case 'REFUNDED': return <span className="badge" style={{ background: '#8e44ad', color: '#fff' }}>Đã hoàn tiền</span>;
      default: return <span className="badge">{status}</span>;
    }
  };

  return (
    <>
      <div className="admin-header">
        <h1>💳 Quản lý Thanh toán & Giao dịch</h1>
        <p style={{ color: 'var(--text-muted)' }}>Xem lịch sử giao dịch và dòng tiền hệ thống</p>
        <Link to="/admin/finance">Đối chiếu hoa hồng và quyết toán</Link>
      </div>

      {loading ? <div className="spinner" /> : (
        <div className="card">
          <ScrollableTable label="Giao dịch thanh toán">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Mã Giao dịch</th>
                  <th>Mã Đơn vé</th>
                  <th>Phương thức</th>
                  <th>Số tiền</th>
                  <th>Thời gian</th>
                  <th>Trạng thái</th>
                </tr>
              </thead>
              <tbody>
                {payments.length === 0 ? (
                  <tr><td colSpan="6" style={{ textAlign: 'center', padding: '30px', color: 'var(--text-muted)' }}>Chưa có giao dịch nào</td></tr>
                ) : payments.map(p => (
                  <tr key={p.id}>
                    <td style={{ fontWeight: 600, fontFamily: 'monospace' }}>{p.transactionId || 'N/A'}</td>
                    <td>{p.bookingCode}</td>
                    <td>
                      <span style={{ padding: '4px 8px', background: 'var(--bg-lighter)', borderRadius: '4px', fontSize: '0.85rem', fontWeight: 600 }}>
                        {p.paymentMethod === 'ZALOPAY' ? 'ZaloPay' : p.paymentMethod}
                      </span>
                    </td>
                    <td style={{ color: 'var(--primary-light)', fontWeight: 600 }}>{formatCurrency(p.amount)}</td>
                    <td>{formatDateTime(p.paymentDate)}</td>
                    <td>
                      {p.status === 'REFUND_PENDING' ? <span className="badge">Chờ hoàn tiền</span> : getStatusBadge(p.status)}
                      {p.status === 'REFUND_PENDING' && <button type="button" className="btn btn-sm btn-outline" onClick={() => confirmRefund(p)} disabled={confirming !== null}>Xác nhận hoàn tiền</button>}
                      {p.status === 'REFUNDED' && p.refundSimulated != null && <div>{p.refundSimulated ? 'Mô phỏng' : 'Thực tế'}</div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </ScrollableTable>
        </div>
      )}
    </>
  );
}
