import AdminDialog from '../../components/AdminDialog';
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

  const [refund, setRefund] = useState(null);
  const confirmRefund = async event => {
    event.preventDefault();
    if (confirming !== null) return;
    const { payment, mode, evidence } = refund;
    if (!mode || !evidence.trim()) return;
    setConfirming(payment.id);
    try {
      await api.post(`/payment/${payment.id}/confirm-refund`, { evidence: evidence.trim(), simulated: mode === 'test' });
      setRefund(null);
      toast.success('Đã ghi nhận hoàn tiền');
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
      case 'PENDING': return <span className="badge" style={{ background: '#f39c12', color: '#fff' }}>Chờ thanh toán</span>;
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
        <Link to="/admin/finance">Xem doanh thu và quyết toán</Link>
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
                      {p.status === 'REFUND_PENDING' && <button type="button" className="btn btn-sm btn-outline" onClick={() => setRefund({ payment: p, mode: '', evidence: '' })} disabled={confirming !== null}>Xác nhận hoàn tiền</button>}
                      {p.status === 'REFUNDED' && p.refundSimulated != null && <div>{p.refundSimulated ? 'Thử nghiệm' : 'Thực tế'}</div>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </ScrollableTable>
        </div>
      )}
      {refund && <AdminDialog titleId="refund-title" maxWidth={480} onDismiss={() => { if (!confirming) setRefund(null); }}>
        <form onSubmit={confirmRefund} style={{ display: 'grid', gap: 16 }}>
          <h2 id="refund-title">Xác nhận hoàn tiền</h2>
          <p>Giao dịch #{refund.payment.id} · {formatCurrency(refund.payment.amount)}</p>
          <label>Loại giao dịch
            <select required className="form-input" value={refund.mode}
              onChange={e => setRefund({ ...refund, mode: e.target.value })}>
              <option value="">Chọn loại giao dịch</option>
              <option value="test">Thử nghiệm</option>
              <option value="real">Thực tế</option>
            </select>
          </label>
          <label>Mã tham chiếu hoặc chứng từ hoàn tiền
            <textarea required className="form-input" maxLength={1000} value={refund.evidence}
              onChange={e => setRefund({ ...refund, evidence: e.target.value })} />
          </label>
          <div className="inline-actions">
            <button type="button" className="btn btn-outline" disabled={!!confirming} onClick={() => setRefund(null)}>Quay lại</button>
            <button className="btn btn-primary" disabled={!!confirming || !refund.mode || !refund.evidence.trim()}>Ghi nhận</button>
          </div>
        </form>
      </AdminDialog>}
    </>
  );
}
