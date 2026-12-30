import AdminDialog from '../../components/AdminDialog';
import ScrollableTable from '../../components/ScrollableTable';
import { useState, useEffect, useReducer } from 'react';
import api, { getAllPages } from '../../services/api';
import toast from 'react-hot-toast';
import { formatCurrency } from '../../utils/helpers';
import { useAuth } from '../../contexts/AuthContext';

export default function AdminCancellationRequestsPage() {
  const { isAdmin, isManager } = useAuth();
  const [requests, setRequests] = useState([]);
  const [statusFilter, setStatusFilter] = useState('');

  const [revision, refresh] = useReducer(value => value + 1, 0);
  const queryKey = JSON.stringify([statusFilter, revision]);
  const [loadedKey, setLoadedKey] = useState(null);
  const [error, setError] = useState('');
  const loading = loadedKey !== queryKey;

  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    getAllPages(
      (params, signal) => api.get('/event-cancellations', { params, signal }),
      { status: statusFilter || undefined },
      controller.signal,
    )
      .then(rows => {
        if (!active) return;
        setError('');
        setRequests(rows);
      })
      .catch(err => {
        if (active) setError(err.response?.data?.message || 'Không tải được dữ liệu. Vui lòng thử lại.');
      })
      .finally(() => { if (active) setLoadedKey(queryKey); });
    return () => { active = false; controller.abort(); };
  }, [statusFilter, queryKey]);


  const [dialog, setDialog] = useState(null);
  const [saving, setSaving] = useState(false);
  const showDialog = (request, action) => setDialog({ request, action, note: '' });
  const execute = dialog?.action === 'execute';
  const reject = dialog?.action === 'reject';
  const submit = async event => {
    event.preventDefault();
    if (saving || (reject && !dialog.note.trim())) return;
    setSaving(true);
    const path = `/event-cancellations/${dialog.request.id}`;
    try {
      if (execute) {
        const { data } = await api.post(`${path}/execute`);
        toast.success(data.status === 'REFUND_PENDING'
          ? 'Đã hủy sự kiện. Các khoản cần hoàn đang chờ xử lý.' : 'Đã hủy sự kiện.');
      } else {
        await api.put(`${path}/review`, null, { params: { approved: !reject, note: dialog.note.trim() } });
        toast.success(reject ? 'Đã từ chối yêu cầu' : 'Đã duyệt yêu cầu');
      }
      setDialog(null);
      refresh();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Không cập nhật được yêu cầu hủy.');
    } finally {
      setSaving(false);
    }
  };

  const getStatusBadge = (status) => {
    switch (status) {
      case 'PENDING': return <span className="badge" style={{ background: '#f39c12', color: '#fff' }}>Chờ duyệt</span>;
      case 'APPROVED': return <span className="badge" style={{ background: '#27ae60', color: '#fff' }}>Đã duyệt</span>;
      case 'REJECTED': return <span className="badge" style={{ background: '#e74c3c', color: '#fff' }}>Từ chối</span>;
      case 'REFUND_COMPLETED': return <span className="badge" style={{ background: '#8e44ad', color: '#fff' }}>Đã hoàn tiền</span>;
      case 'REFUND_PENDING': return <span className="badge">Chờ hoàn tiền</span>;
      case 'CANCELLED': return <span className="badge">Đã hủy, không có khoản phải hoàn</span>;
      default: return <span className="badge">{status}</span>;
    }
  };

  return (
    <>
      <div className="admin-header">
        <h1>Yêu cầu hủy sự kiện</h1>
        <p style={{ color: 'var(--text-muted)' }}>{isManager ? 'Sau khi yêu cầu được duyệt, chọn “Thực hiện hủy sự kiện” để hoàn tất.' : 'Xét duyệt yêu cầu và theo dõi tiến độ hoàn tiền.'}</p>
      </div>

      <div className="admin-inline-actions" style={{ marginBottom: 20 }}>
        <button className={`btn ${statusFilter === '' ? 'btn-primary' : 'btn-outline'}`} onClick={() => setStatusFilter('')}>Tất cả</button>
        <button className={`btn ${statusFilter === 'PENDING' ? 'btn-primary' : 'btn-outline'}`} onClick={() => setStatusFilter('PENDING')}>Chờ duyệt</button>
        <button className={`btn ${statusFilter === 'APPROVED' ? 'btn-primary' : 'btn-outline'}`} onClick={() => setStatusFilter('APPROVED')}>Đã duyệt</button>
      </div>

      {!loading && error ? <p role="alert">{error}</p> : loading ? <div className="spinner" /> : (
        <div className="card">
          <ScrollableTable label="Yêu cầu hủy">
            <table className="data-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Sự kiện</th>
                  <th>Lý do hủy</th>
                  <th>Số vé / Dự kiến hoàn</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {requests.length === 0 ? (
                  <tr><td colSpan="6" style={{ textAlign: 'center', padding: '30px', color: 'var(--text-muted)' }}>Không có yêu cầu nào</td></tr>
                ) : requests.map(r => (
                  <tr key={r.id}>
                    <td>#{r.id}</td>
                    <td style={{ fontWeight: 600 }}>{r.eventTitle}</td>
                    <td style={{ maxWidth: '250px' }}>{r.reason}{r.adminNote && <p>Phản hồi: {r.adminNote}</p>}</td>
                    <td>
                      <div>{r.totalTicketsSold} vé</div>
                      <div style={{ color: '#e74c3c', fontWeight: 600 }}>{formatCurrency(r.totalRefundAmount)}</div>
                    </td>
                    <td>{getStatusBadge(r.status)}</td>
                    <td>
                      {r.status === 'PENDING' && isAdmin && (
                        <div style={{ display: 'flex', gap: '8px' }}>
                          <button className="btn" style={{ background: '#27ae60', color: '#fff', padding: '6px 12px', fontSize: '0.85rem' }} onClick={() => showDialog(r, 'approve')}>Duyệt</button>
                          <button className="btn" style={{ background: '#e74c3c', color: '#fff', padding: '6px 12px', fontSize: '0.85rem' }} onClick={() => showDialog(r, 'reject')}>Từ chối</button>
                        </div>
                      )}
                      {r.status === 'APPROVED' && (isManager || isAdmin) && (
                        <button className="btn" style={{ background: '#8e44ad', color: '#fff', padding: '6px 12px', fontSize: '0.85rem', width: '100%' }} onClick={() => showDialog(r, 'execute')}>
                          Thực hiện hủy sự kiện
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </ScrollableTable>
        </div>
      )}
      {dialog && <AdminDialog titleId="review-title" maxWidth={480} onDismiss={() => { if (!saving) setDialog(null); }}>
        <form style={{ display: 'grid', gap: 16 }} onSubmit={submit}>
          <h2 id="review-title">{execute ? 'Xác nhận hủy sự kiện' : reject ? 'Từ chối yêu cầu hủy' : 'Duyệt yêu cầu hủy'}</h2>
          <strong>{dialog.request.eventTitle}</strong>
          {execute ? <p>Vé sẽ mất hiệu lực và các giao dịch đã thanh toán sẽ chuyển sang chờ hoàn tiền. Thao tác này không thể hoàn tác.</p> :
            <label>{reject ? 'Lý do từ chối' : 'Ghi chú cho ban tổ chức (tùy chọn)'}
              <textarea className="form-input" maxLength={1000} required={reject} value={dialog.note}
                onChange={e => setDialog({ ...dialog, note: e.target.value })} />
            </label>}
          <div className="inline-actions">
            <button className="btn btn-outline" type="button" disabled={saving} onClick={() => setDialog(null)}>Quay lại</button>
            <button className="btn btn-primary" disabled={saving || (reject && !dialog.note.trim())}>
              {execute ? 'Hủy sự kiện' : reject ? 'Từ chối' : 'Duyệt yêu cầu'}
            </button>
          </div>
        </form>
      </AdminDialog>}
    </>
  );
}
