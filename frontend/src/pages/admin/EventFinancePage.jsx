import { hasFinancialActivity, settlementLabels as STATUSES, settlementStatus, activeRequest, matchingRequests, processingAmount } from '../../utils/financeSummary';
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

const READ_ONLY = import.meta.env.VITE_READ_ONLY === 'true';
const FILTERS = { eventId: '', managerId: '', from: '', to: '' };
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
          <th>Tỷ lệ</th><th>Hoa hồng</th><th>Doanh thu ban tổ chức</th><th>Trạng thái</th>
        </tr></thead>
        <tbody>{visible.length ? visible.map(line => (
          <tr key={line.bookingId}>
            <td>{line.bookingCode}</td><td>{line.transactionId || '—'}</td><td>{line.tickets}</td>
            <td>{money(line.gross)}</td><td>{money(line.ticketAmount)}</td><td>{money(line.fees)}</td>
            <td>{line.rate == null ? '—' : `${line.rate}%`}</td><td>{money(line.commission)}</td>
            <td>{line.needsReview || line.state === 'REFUNDED' ? '—' : money(line.organizer)}</td><td>
              {PAYMENT_STATUSES[line.state] || line.state}
              {line.needsReview && <small className="finance-issue">
                {line.commission == null ? 'Thiếu thông tin hoa hồng' : 'Cần kiểm tra giao dịch'}
              </small>}
            </td>
          </tr>
        )) : <tr><td colSpan={10}>{keyword ? 'Không tìm thấy giao dịch phù hợp.' : 'Chưa có giao dịch.'}</td></tr>}</tbody>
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
  const [showAllEvents, setShowAllEvents] = useState(false);
  const [historyFilter, setHistoryFilter] = useState({ status: '', code: '' });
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
    if (eventId) return;
    const controller = new AbortController();
    const args = Object.fromEntries(Object.entries(filters).filter(([, value]) => value));
    financeApi.overview(args,controller.signal).then(({ data }) => setResult({ key: resultKey, data })).catch(error => {
      if (!controller.signal.aborted) setResult({ key: resultKey, error: errorMessage(error) });
    });
    return () => controller.abort();
  }, [filters,resultKey,eventId]);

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
  const active = activeRequest(detail?.history || []);
  const requests = matchingRequests(overview?.requests || [], historyFilter);
  const withActivity = overview?.events.filter(item => hasFinancialActivity(item, overview.requests)) || [];
  const displayed = isAdmin || showAllEvents ? overview?.events : withActivity;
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
      toast.success(action === 'PAY' ? `Đã tạo biên nhận ${data.request.receipt}` : 'Đã cập nhật yêu cầu');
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
      </div>
      {eventId ? <button type="button" className="btn btn-outline" onClick={() => select(null)}>
        ← Quay lại tổng quan tài chính
      </button> : <>
      <details open={Object.values(filters).some(Boolean)}>
        <summary>Lọc doanh thu</summary>
        <p>Tổng quan tính theo ngày thanh toán. Chi tiết sự kiện hiển thị toàn bộ giao dịch.</p>
      <form className="card finance-filters" onSubmit={e => { e.preventDefault(); setFilters(draft); setVersion(v => v+1); }}>
        {isAdmin && <label>Mã sự kiện <input type="number" min="1" className="form-input" value={draft.eventId}
          onChange={e => setDraft({ ...draft, eventId:e.target.value })} /></label>}
        {isAdmin && <label>Mã ban tổ chức <input type="number" min="1" className="form-input" value={draft.managerId}
          onChange={e => setDraft({ ...draft, managerId:e.target.value })} /></label>}
        <label>Từ ngày thanh toán <input aria-label="Từ ngày thanh toán" type="date" className="form-input" value={draft.from}
          onChange={e => setDraft({ ...draft, from:e.target.value })} /></label>
        <label>Đến ngày thanh toán <input aria-label="Đến ngày thanh toán" type="date" className="form-input" value={draft.to} min={draft.from}
          onChange={e => setDraft({ ...draft, to:e.target.value })} /></label>
        <button className="btn btn-primary" type="submit">Áp dụng bộ lọc</button>
        <button type="button" className="btn btn-outline" onClick={() => { setDraft(FILTERS); setFilters(FILTERS); }}>Xóa bộ lọc</button>
      </form>
      </details>
      {overviewError ? <p role="alert">{overviewError} <button className="btn btn-outline" onClick={() => setVersion(v => v+1)}>Thử lại</button></p>
        : overview ? <>
          <FinanceTotals compact={!isAdmin} totals={overview.totals}
            processing={processingAmount(overview.events, overview.requests)} />
          <section className="card">
            <div className="finance-heading">
              <h2>Doanh thu theo sự kiện</h2>
              {!isAdmin && withActivity.length < overview.events.length &&
                <label><input type="checkbox" checked={showAllEvents} onChange={e => setShowAllEvents(e.target.checked)} />
                  {' '}Hiện cả sự kiện chưa có giao dịch ({overview.events.length - withActivity.length})</label>}
            </div>
            <ScrollableTable label="Bảng kê theo sự kiện">
              <table className="data-table">
                <thead><tr><th>Sự kiện</th>{isAdmin && <th>Ban tổ chức</th>}<th>Doanh thu ban tổ chức</th><th>Quyết toán</th><th>Chi tiết</th></tr></thead>
                <tbody>{displayed.map(item => <tr key={item.eventId}>
                  <td>{item.title} (#{item.eventId})
                    {Number(item.totals.unmatched) > 0 && <small className="finance-issue">
                      {money(item.totals.unmatched)} chưa đủ thông tin
                    </small>}
                  </td>
                  {isAdmin && <td>{item.manager || 'Chưa có ban tổ chức'}</td>}
                  <td>{money(item.totals.organizer)}</td>
                  <td>{settlementStatus(item, activeRequest(overview.requests.filter(r => r.eventId === item.eventId)))}</td>
                  <td><Link to={`?eventId=${item.eventId}#finance-detail`}>Xem chi tiết</Link></td>
                </tr>)}</tbody>
              </table>
            </ScrollableTable>
            {!displayed.length && <p>Chưa có giao dịch phù hợp.</p>}
          </section>
          <section className="card">
            <h2>Yêu cầu quyết toán</h2>
            {overview.requests.length > 0 && <div className="finance-request-filters">
              <select aria-label="Trạng thái yêu cầu" className="form-input" value={historyFilter.status}
                onChange={e => setHistoryFilter({ ...historyFilter, status: e.target.value })}>
                <option value="">Tất cả trạng thái</option>
                {Object.entries(STATUSES).map(([key,label]) => <option value={key} key={key}>{label}</option>)}
              </select>
              <input type="search" className="form-input" aria-label="Mã yêu cầu hoặc biên nhận"
                placeholder="Mã yêu cầu hoặc biên nhận" value={historyFilter.code}
                onChange={e => setHistoryFilter({ ...historyFilter, code: e.target.value })} />
            </div>}
            <ScrollableTable label="Yêu cầu quyết toán">
              <table className="data-table"><thead><tr><th>Mã</th><th>Sự kiện</th><th>Trạng thái</th><th>Số tiền</th><th>Biên nhận</th></tr></thead>
                <tbody>{requests.length ? requests.map(item => <tr key={item.id}>
                  <td><Link to={`?eventId=${item.eventId}&requestId=${item.id}#finance-detail`}>{item.code}</Link></td>
                  <td>{item.eventTitle}</td><td>{STATUSES[item.status]}</td><td>{money(item.amount)}</td><td>{item.receipt || '—'}</td>
                </tr>) : <tr><td colSpan={5}>Chưa có yêu cầu phù hợp.</td></tr>}</tbody>
              </table>
            </ScrollableTable>
          </section>
        </> : <p role="status">Đang tải dữ liệu tài chính…</p>}
      </>}
      {eventId && <section id="finance-detail" className="card finance-detail">
        {detailError ? <p role="alert">{detailError}</p> : detail ? <>
          <h2>{detail.event.title}</h2>
          <p>Ban tổ chức: {detail.event.manager || 'Chưa có người phụ trách'} · Kết thúc: {date(detail.event.endsAt)}</p>
          <FinanceTotals compact={!isAdmin} totals={detail.event.totals} processing={active?.amount} />
          <p>Quyết toán · {settlementStatus(detail.event, active)}</p>
          <details key={eventId} open={detail.orders.some(line => line.needsReview)}>
            <summary>Xem giao dịch ({detail.orders.length})</summary>
            <Orders lines={detail.orders} />
          </details>
          {!READ_ONLY && !isAdmin && !active && !detail.event.blockReason && Number(detail.event.totals.eligible) > 0 && <form onSubmit={e => { e.preventDefault(); mutate('SUBMIT'); }}>
            <label>Ghi chú cho yêu cầu (tùy chọn) <textarea className="form-input" maxLength={1000} value={note}
              disabled={busy} onChange={e => setNote(e.target.value)} /></label>
            <button className="btn btn-primary" disabled={busy}>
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
              <strong>Biên nhận thử nghiệm</strong><p>{request.receipt} · {money(request.amount)} · {date(request.paidAt)}</p>
            </div>}
            <details key={request.id}>
              <summary>Bảng kê khi gửi yêu cầu ({request.statement.length})</summary>
              <Orders label={`Bảng kê chốt của ${request.code}`} lines={request.statement} />
            </details>
            <ul className="finance-history">{request.history.map((item,index) => <li key={`${item.at}-${index}`}>
              {date(item.at)} · Người thao tác #{item.actorId} · {item.from ? `${STATUSES[item.from]} → ` : ''}{STATUSES[item.to]}
              {' · '}{money(item.amount)}{item.reference && ` · ${item.reference}`}{item.reason && ` · ${item.reason}`}
            </li>)}</ul>
            {!READ_ONLY && isAdmin && request.status === 'PENDING' && <div className="inline-actions">
              <button className="btn btn-primary" disabled={busy || Boolean(detail.event.blockReason)} onClick={() => mutate('APPROVE')}>Duyệt</button>
              <button className="btn btn-outline" disabled={busy} onClick={() => openDialog('REJECT')}>Từ chối</button>
            </div>}
            {!READ_ONLY && isAdmin && request.status === 'APPROVED' && <button className="btn btn-primary" disabled={busy || Boolean(detail.event.blockReason)}
              onClick={() => openDialog('PAY')}>Ghi nhận quyết toán</button>}
          </section>}
        </> : <p role="status">Đang tải bảng kê…</p>}
      </section>}
      {dialog && request && <AdminDialog titleId="finance-dialog-title" maxWidth={520} onDismiss={() => { if (!busy) setDialog(null); }}>
        <form onSubmit={e => { e.preventDefault(); mutate(dialog); }}>
          <h2 id="finance-dialog-title">{dialog === 'PAY' ? 'Ghi nhận quyết toán' : 'Từ chối quyết toán'}</h2>
          {dialog === 'PAY' && <p>Hệ thống sẽ tạo biên nhận quyết toán trong môi trường thử nghiệm.</p>}
          <p>{detail.event.title} · {detail.event.manager} · {money(request.amount)}</p>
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
