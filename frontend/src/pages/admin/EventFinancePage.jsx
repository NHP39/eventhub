import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import toast from 'react-hot-toast';
import AdminDialog from '../../components/AdminDialog';
import ScrollableTable from '../../components/ScrollableTable';
import { useAuth } from '../../contexts/AuthContext';
import { financeApi } from '../../services/api';
import { formatCurrency, parseVietnamTime } from '../../utils/helpers';
import FinanceTotals from './FinanceTotals';
import './finance.css';

const NOTICE = 'Mô phỏng – không chuyển tiền thật';
const FILTERS = { eventId: '', managerId: '', from: '', to: '', status: '', code: '' };
const STATUSES = {
  PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', PAID: 'Đã quyết toán',
  REJECTED: 'Đã từ chối', STALE: 'Hết hiệu lực',
};
const PAYMENT_STATUSES = {
  SUCCESS: 'Đã thanh toán', REFUND_PENDING: 'Chờ hoàn', REFUNDED: 'Đã hoàn', MISSING_PAYMENT: 'Thiếu giao dịch',
};
const money = (value) => value == null ? '—' : formatCurrency(value);
const dateFormatter = new Intl.DateTimeFormat('vi-VN', {
  dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh',
});
const date = (value) => value ? dateFormatter.format(parseVietnamTime(value)) : '—';
const errorMessage = (error) => error.response?.data?.message || 'Không thể xử lý yêu cầu. Vui lòng thử lại.';

function Orders({ lines, label = 'Bảng kê giao dịch' }) {
  const [query, setQuery] = useState('');
  const keyword = query.trim().toUpperCase();
  const visible = lines.filter(line => line.bookingCode.toUpperCase().includes(keyword)
    || line.transactionId?.toUpperCase().includes(keyword));
  return (
    <div className="finance-order-list">
    <label>Tìm mã đơn hoặc giao dịch <input className="form-input" value={query}
      onChange={e => setQuery(e.target.value)} /></label>
    <ScrollableTable label={label}>
      <table className="data-table finance-orders">
        <thead><tr>
          <th>Mã đơn</th><th>Mã giao dịch</th><th>Số vé</th><th>Khách trả</th><th>Tiền vé</th><th>Phí</th>
          <th>Tỷ lệ</th><th>Hoa hồng</th><th>Phần BTC</th><th>Đối soát</th>
        </tr></thead>
        <tbody>{visible.length ? visible.map(line => (
          <tr key={line.bookingId}>
            <td>{line.bookingCode}</td><td>{line.transactionId || '—'}</td><td>{line.tickets}</td>
            <td>{money(line.gross)}</td><td>{money(line.ticketAmount)}</td><td>{money(line.fees)}</td>
            <td>{line.rate == null ? '—' : `${line.rate}%`}</td><td>{money(line.commission)}</td>
            <td>{money(line.organizer)}</td><td>
              {PAYMENT_STATUSES[line.state] || line.state}
              {line.needsReview && <><br /><strong>Cần đối soát</strong></>}
              {line.state !== 'SUCCESS' && line.ticketAmount == null && <><br />Đơn chưa có bảng kê hoa hồng</>}
            </td>
          </tr>
        )) : <tr><td colSpan={10}>{keyword ? 'Không tìm thấy giao dịch phù hợp.' : 'Chưa có giao dịch cần đối chiếu.'}</td></tr>}</tbody>
      </table>
    </ScrollableTable>
    </div>
  );
}

export default function EventFinancePage() {
  const { isAdmin } = useAuth();
  const [params, setParams] = useSearchParams();
  const eventId = params.get('eventId');
  const requestId = params.get('requestId');
  const [draft, setDraft] = useState(FILTERS);
  const [filters, setFilters] = useState(FILTERS);
  const [version, setVersion] = useState(0);
  const [result, setResult] = useState(null);
  const [detailResult, setDetailResult] = useState(null);
  const [note, setNote] = useState('');
  const [reason, setReason] = useState('');
  const [dialog, setDialog] = useState(null);
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false);
  const resultKey = JSON.stringify([filters,version]);
  const detailKey = `${eventId}:${version}`;
  const overview = result?.key === resultKey ? result.data : null;
  const overviewError = result?.key === resultKey ? result.error : null;
  const detail = detailResult?.key === detailKey ? detailResult.data : null;
  const detailError = detailResult?.key === detailKey ? detailResult.error : null;

  useEffect(() => {
    const controller = new AbortController();
    const args = Object.fromEntries(Object.entries(filters).filter(([, value]) => value));
    financeApi.overview(args,controller.signal).then(({ data }) => setResult({ key: resultKey, data })).catch(error => {
      if (!controller.signal.aborted) setResult({ key: resultKey, error: errorMessage(error) });
    });
    return () => controller.abort();
  }, [filters,resultKey]);

  useEffect(() => {
    if (!eventId) return;
    const controller = new AbortController();
    financeApi.event(eventId,controller.signal).then(({ data }) => setDetailResult({ key: detailKey, data })).catch(error => {
      if (!controller.signal.aborted) setDetailResult({ key: detailKey, error: errorMessage(error) });
    });
    return () => controller.abort();
  }, [eventId,detailKey]);

  const select = (id, request) => {
    setNote('');
    setParams(id ? { eventId: id, ...(request ? { requestId: request } : {}) } : {});
  };
  const request = detail?.history.find(s => String(s.id) === requestId) || (!requestId ? detail?.history[0] : null);
  const active = detail?.history.some(s => ['PENDING','APPROVED'].includes(s.status));
  const openDialog = (action) => {
    setReason('');
    setDialog(action);
  };
  const mutate = async (action) => {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(true);
    try {
      const { data } = action === 'SUBMIT' ? await financeApi.submit(eventId,note.trim())
        : await financeApi.decide(request.id,action,reason.trim());
      setDialog(null);
      select(eventId,data.request.id);
      toast.success(action === 'PAY' ? `Đã ghi nhận biên nhận ${data.request.receipt}` : 'Đã cập nhật yêu cầu');
    } catch (error) {
      toast.error(errorMessage(error));
      if (error.response?.status === 409) setDialog(null);
    } finally {
      setVersion(v => v+1);
      setBusy(false);
      busyRef.current = false;
    }
  };

  return (
    <div className="finance-page">
      <div className="admin-header">
        <h1>{isAdmin ? 'Quản lý tài chính' : 'Doanh thu và quyết toán'}</h1>
        <p className="finance-notice">{NOTICE}</p>
      </div>
      <form className="card finance-filters" onSubmit={e => { e.preventDefault(); setFilters(draft); setVersion(v => v+1); }}>
        <label>Mã sự kiện <input type="number" min="1" className="form-input" value={draft.eventId}
          onChange={e => setDraft({ ...draft, eventId:e.target.value })} /></label>
        {isAdmin && <label>Mã ban tổ chức <input type="number" min="1" className="form-input" value={draft.managerId}
          onChange={e => setDraft({ ...draft, managerId:e.target.value })} /></label>}
        <label>Từ ngày thanh toán <input aria-label="Từ ngày thanh toán" type="date" className="form-input" value={draft.from}
          onChange={e => setDraft({ ...draft, from:e.target.value })} /></label>
        <label>Đến ngày thanh toán <input aria-label="Đến ngày thanh toán" type="date" className="form-input" value={draft.to} min={draft.from}
          onChange={e => setDraft({ ...draft, to:e.target.value })} /></label>
        <label>Trạng thái yêu cầu <select className="form-input" value={draft.status} onChange={e => setDraft({ ...draft, status:e.target.value })}>
          <option value="">Tất cả</option>{Object.entries(STATUSES).map(([key,label]) => <option value={key} key={key}>{label}</option>)}
        </select></label>
        <label>Mã yêu cầu hoặc biên nhận <input className="form-input" value={draft.code} maxLength={60}
          onChange={e => setDraft({ ...draft, code:e.target.value })} /></label>
        <button className="btn btn-primary" type="submit">Áp dụng bộ lọc</button>
      </form>
      {overviewError ? <p role="alert">{overviewError} <button className="btn btn-outline" onClick={() => setVersion(v => v+1)}>Thử lại</button></p>
        : overview ? <>
          <FinanceTotals totals={overview.totals} />
          <section className="card">
            <h2>Sự kiện</h2>
            <label>Chọn sự kiện <select className="form-input" value={eventId || ''} onChange={e => select(e.target.value)}>
              <option value="">Chọn sự kiện để đối chiếu</option>
              {eventId && !overview.events.some(item => String(item.eventId) === eventId) &&
                <option value={eventId}>{detail?.event.title || `Sự kiện #${eventId}`}</option>}
              {overview.events.map(item => <option key={item.eventId} value={item.eventId}>{item.title}{isAdmin
                ? ` · ${item.manager ? `${item.manager} (#${item.managerId})` : 'Chưa có ban tổ chức'}` : ''}</option>)}
            </select></label>
            {!overview.events.length && <p>Không có sự kiện phù hợp.</p>}
          </section>
          <section className="card">
            <h2>Yêu cầu quyết toán</h2>
            <ScrollableTable label="Yêu cầu quyết toán">
              <table className="data-table"><thead><tr><th>Mã</th><th>Sự kiện</th><th>Trạng thái</th><th>Số tiền</th><th>Biên nhận</th></tr></thead>
                <tbody>{overview.requests.length ? overview.requests.map(item => <tr key={item.id}>
                  <td><Link to={`?eventId=${item.eventId}&requestId=${item.id}#finance-detail`}>{item.code}</Link></td>
                  <td>{item.eventTitle}</td><td>{STATUSES[item.status]}</td><td>{money(item.amount)}</td><td>{item.receipt || '—'}</td>
                </tr>) : <tr><td colSpan={5}>Chưa có yêu cầu phù hợp.</td></tr>}</tbody>
              </table>
            </ScrollableTable>
          </section>
        </> : <p role="status">Đang tải dữ liệu tài chính…</p>}
      {eventId && <section id="finance-detail" className="card finance-detail">
        {detailError ? <p role="alert">{detailError}</p> : detail ? <>
          <h2>{detail.event.title}</h2>
          <p className="finance-notice">{NOTICE}</p>
          <p>Ban tổ chức: {detail.event.manager || 'Chưa có người phụ trách'} · Kết thúc: {date(detail.event.endsAt)}</p>
          <FinanceTotals totals={detail.event.totals} />
          {detail.event.blockReason && <p>{detail.event.blockReason}</p>}
          {Number(detail.event.totals.recovery) > 0 && <p role="status">Cần Admin đối soát khoản thu hồi sau khi hoàn tiền. Biên nhận giữ nguyên.</p>}
          <Orders key={eventId} lines={detail.orders} />
          {!isAdmin && <form onSubmit={e => { e.preventDefault(); mutate('SUBMIT'); }}>
            <label>Ghi chú cho yêu cầu (tùy chọn) <textarea className="form-input" maxLength={1000} value={note}
              disabled={active || Boolean(detail.event.blockReason)} onChange={e => setNote(e.target.value)} /></label>
            {active && <p>Sự kiện đã có yêu cầu đang xử lý.</p>}
            <button className="btn btn-primary" disabled={busy || active || Boolean(detail.event.blockReason)}>
              Gửi yêu cầu quyết toán {money(detail.event.totals.eligible)}
            </button>
          </form>}
          {detail.history.length > 0 && <label>Lịch sử yêu cầu <select className="form-input" value={request?.id || ''}
            onChange={e => select(eventId,e.target.value)}>
            {detail.history.map(item => <option key={item.id} value={item.id}>{item.code} · {STATUSES[item.status]}</option>)}
          </select></label>}
          {request && <section className="finance-request">
            <h3>{request.code} · {STATUSES[request.status]}</h3>
            <p>Số tiền: {money(request.amount)} · Gửi lúc {date(request.createdAt)}</p>
            {request.previousCode && <p>Yêu cầu trước: {request.previousCode}</p>}
            {request.note && <p>Ghi chú: {request.note}</p>}
            {request.receipt && <div className="finance-receipt" aria-label="Biên nhận quyết toán">
              <strong>{NOTICE}</strong><p>Biên nhận {request.receipt} · {money(request.amount)} · {date(request.paidAt)}</p>
            </div>}
            <Orders key={request.id} label={`Bảng kê chốt của ${request.code}`} lines={request.statement} />
            <ul className="finance-history">{request.history.map((item,index) => <li key={`${item.at}-${index}`}>
              {date(item.at)} · Người thao tác #{item.actorId} · {item.from ? `${STATUSES[item.from]} → ` : ''}{STATUSES[item.to]}
              {' · '}{money(item.amount)}{item.reference && ` · ${item.reference}`}{item.reason && ` · ${item.reason}`}
            </li>)}</ul>
            {isAdmin && request.status === 'PENDING' && <div className="inline-actions">
              <button className="btn btn-primary" disabled={busy || Boolean(detail.event.blockReason)} onClick={() => mutate('APPROVE')}>Duyệt</button>
              <button className="btn btn-outline" disabled={busy} onClick={() => openDialog('REJECT')}>Từ chối</button>
            </div>}
            {isAdmin && request.status === 'APPROVED' && <button className="btn btn-primary" disabled={busy || Boolean(detail.event.blockReason)}
              onClick={() => openDialog('PAY')}>Xác nhận chi mô phỏng</button>}
          </section>}
        </> : <p role="status">Đang tải bảng kê…</p>}
      </section>}
      {dialog && request && <AdminDialog titleId="finance-dialog-title" maxWidth={520} onDismiss={() => { if (!busy) setDialog(null); }}>
        <form onSubmit={e => { e.preventDefault(); mutate(dialog); }}>
          <h2 id="finance-dialog-title">{dialog === 'PAY' ? 'Xác nhận chi mô phỏng' : 'Từ chối quyết toán'}</h2>
          <p>{NOTICE}</p><p>{detail.event.title} · {detail.event.manager} · {money(request.amount)}</p>
          {dialog === 'REJECT' && <label>Lý do từ chối <textarea required className="form-input" maxLength={1000}
            value={reason} onChange={e => setReason(e.target.value)} /></label>}
          <div className="inline-actions">
            <button type="button" className="btn btn-outline" disabled={busy} onClick={() => setDialog(null)}>Quay lại</button>
            <button className="btn btn-primary" disabled={busy || dialog === 'REJECT' && !reason.trim()}>Xác nhận</button>
          </div>
        </form>
      </AdminDialog>}
    </div>
  );
}
