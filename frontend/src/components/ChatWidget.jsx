import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Link, useMatch } from 'react-router-dom';
import {
  FiArrowDown, FiArrowUp, FiArrowUpRight, FiCalendar, FiChevronDown, FiChevronRight,
  FiClock, FiHelpCircle, FiMapPin, FiMessageCircle, FiMusic, FiPlus, FiRefreshCw,
  FiShield, FiSquare, FiX,
} from 'react-icons/fi';
import { HiOutlineTicket, HiOutlineQrcode } from 'react-icons/hi';
import api from '../services/api';
import { formatCurrency as money, formatDateTime } from '../utils/helpers';
import { getRecentlyViewedEvents } from '../utils/recentEvents';
import EventArtwork from './EventArtwork';
import './ChatWidget.css';

const discover = [
  [<FiCalendar aria-hidden="true"/>, 'Cuối tuần này có sự kiện gì?'],
  [<FiMusic aria-hidden="true"/>, 'Tìm đêm nhạc ở TP.HCM'],
  [<HiOutlineTicket aria-hidden="true"/>, 'Cách đặt vé'],
  [<HiOutlineQrcode aria-hidden="true"/>, 'Xem mã QR của vé ở đâu?'],
];
const eventQuestions = [
  [<HiOutlineTicket aria-hidden="true"/>, 'Giá vé sự kiện này bao nhiêu?'],
  [<FiMapPin aria-hidden="true"/>, 'Sự kiện này tổ chức ở đâu?'],
  [<FiClock aria-hidden="true"/>, 'Sự kiện bắt đầu lúc mấy giờ?'],
  [<FiHelpCircle aria-hidden="true"/>, 'Cách đặt vé'],
];

function TicketArt() {
  return <svg className="eh-art" viewBox="0 0 150 88" aria-hidden="true">
    <g transform="rotate(13 84 42)" fill="#682638" stroke="#e16b7b">
      <rect x="50" y="14" width="72" height="45" rx="8"/>
      <path d="M103 14v45" strokeDasharray="3 3"/>
    </g>
    <g transform="rotate(-13 68 49)">
      <path fill="#f03650" stroke="#ff8090" d="M34 23h68q8 0 8 8v10a7 7 0 0 0 0 14v10q0 8-8 8H34q-8 0-8-8V55a7 7 0 0 0 0-14V31q0-8 8-8Z"/>
      <path d="M86 24v48" stroke="white" strokeDasharray="4 4" opacity=".7"/>
      <path fill="#fff3dc" d="m56 32 5 11 12 1-9 8 3 12-11-6-11 6 3-12-9-8 12-1Z"/>
    </g>
    <path fill="#ffcf84" d="m22 9 2 7 7 2-7 2-2 7-2-7-7-2 7-2Zm108 48 2 6 6 2-6 2-2 6-2-6-6-2 6-2Z"/>
    <circle cx="123" cy="10" r="2" fill="#ff8292"/><circle cx="12" cy="56" r="2" fill="#f65b73"/>
  </svg>;
}

function useEventTitle(eventId, open) {
  const [recent, setRecent] = useState(getRecentlyViewedEvents);
  useEffect(() => {
    if (!eventId) return;
    const refresh = e => setRecent(e.detail);
    window.addEventListener('recent-events-updated', refresh);
    return () => window.removeEventListener('recent-events-updated', refresh);
  }, [eventId]);
  return open && recent.find(e => Number(e.id) === eventId)?.title;
}

function Welcome({ eventId, title, send, close }) {
  return <div className="eh-welcome">
    <TicketArt/>
    <h2>{eventId ? 'Bạn muốn biết thêm gì?' : 'Bạn muốn đi đâu?'}</h2>
    <p>{eventId ? title || 'Hỏi mình về sự kiện bạn đang xem.' :
      'Cho mình biết thành phố, ngày đi và ngân sách để tìm sự kiện phù hợp nhé.'}</p>
    <div className="eh-starters">
      {(eventId ? eventQuestions : discover).map(([icon, question]) =>
        <button key={question} onClick={() => send(question)}>
          {icon}{question}<FiChevronRight aria-hidden="true"/>
        </button>)}
    </div>
    <Link to="/events" onClick={close}>Khám phá tất cả sự kiện <FiArrowUpRight/></Link>
  </div>;
}

function Result({ card, close, position }) {
  const quotes = card.quotes ?? [];
  return <article className="eh-result">
    <Link className="eh-open" onClick={close} to={'/events/' + card.id} aria-label={'Xem sự kiện ' + card.title}>
      <EventArtwork sources={[card.image]} className="eh-cover"/>
      <span><strong>{position && position + '. '}{card.title}</strong>
        <small><FiCalendar/>{formatDateTime(card.start)}</small>
        {card.city && <small><FiMapPin/>{card.city}</small>}
      </span><FiArrowUpRight/>
    </Link>
    {card.status && <p className="eh-status">{card.status}</p>}
    {!quotes.length && !card.status && <p>Không có hạng vé phù hợp.</p>}
    {quotes.map((q, i) => <div className="eh-quote" key={i}>
      <span>{q.name}{!q.reason && <small>{q.quantity} vé · Phí {money(q.fees)}</small>}</span>
      <strong className={q.reason ? 'eh-status' : ''}>{q.reason || money(q.total)}</strong>
    </div>)}
    <details><summary>Địa điểm và chi tiết vé <FiChevronDown/></summary>
      <p>{card.venue}</p>
      <p>Kết thúc lúc {formatDateTime(card.end)}</p>
      {card.description && <p>{card.description}</p>}
      {quotes.map((q,i) => <p key={i}>{q.name} · {money(q.price)}/vé · Còn {q.remaining} · Tối đa {q.limit} vé/đơn
        {!q.reason && <><br/>Phí dịch vụ cho {q.quantity} vé là {money(q.fees)}</>}</p>)}
    </details>
  </article>;
}

function Answer({ item, previous, close, retry }) {
  const cards = item.cards ?? [];
  const repeated = cards.length > 0 && previous?.cards?.length === cards.length &&
    cards.every((card, i) => {
      const prior = previous.cards[i];
      return card.id === prior.id && card.status === prior.status &&
        card.start === prior.start && card.venue === prior.venue &&
        JSON.stringify(card.quotes) === JSON.stringify(prior.quotes);
    });
  const offers = cards.some(card => card.quotes?.some(quote => !quote.reason));
  const content = cards.length > 0 && <>
    {offers && <small className="eh-fees">Tổng đã gồm phí · Chưa giữ vé</small>}
    {cards.map((card, index) => <Result position={cards.length > 1 ? index + 1 : null} key={card.id} card={card} close={close}/>)}
  </>;
  return <div className="eh-reply">
    <div className="eh-answer">{item.answer}</div>
    {item.failed && <div className="eh-options">
      {retry && <button onClick={retry}><FiRefreshCw/>Thử lại</button>}
      <Link to="/events" onClick={close}>Xem sự kiện <FiArrowUpRight/></Link>
    </div>}
    {repeated ? <details className="eh-repeat">
      <summary>{cards.length === 1 ? 'Xem lại sự kiện và giá vé' : 'Xem lại ' + cards.length + ' lựa chọn'} <FiChevronDown/></summary>
      {content}
    </details> : content}
    {/Vé của tôi/i.test(item.answer) && <Link className="eh-bookings" to="/bookings" onClick={close}><HiOutlineTicket/>Vé của tôi <FiChevronRight/></Link>}
  </div>;
}

export default function ChatWidget() {
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [turns, setTurns] = useState([]);
  const [confirmReset, setConfirmReset] = useState(false);
  const [showDown, setShowDown] = useState(false);
  const request = useRef(null);
  const list = useRef(null);
  const editor = useRef(null);
  const toggle = useRef(null);
  const panel = useRef(null);
  const eventId = Number(useMatch('/events/:id')?.params.id) || null;
  const title = useEventTitle(eventId, open);
  const last = turns.at(-1);
  const busy = Boolean(last && !last.reply);
  const suggestions = last?.page === eventId && last.reply?.suggestions?.length
    ? last.reply.suggestions
    : (eventId ? eventQuestions : discover).map(([, question]) => question)
        .filter(q => q !== last?.message).slice(0, 2);

  useEffect(() => () => request.current?.abort(), []);
  useLayoutEffect(() => {
    if (!open) return;
    const dialog = panel.current;
    const mobile = window.matchMedia('(max-width: 540px), (max-height: 480px)');
    const show = () => {
      if (dialog.open) dialog.close();
      if (mobile.matches) dialog.showModal();
      else {
        dialog.show();
        editor.current?.focus({ preventScroll: true });
      }
    };
    show();
    mobile.addEventListener('change', show);
    return () => mobile.removeEventListener('change', show);
  }, [open]);

  useLayoutEffect(() => {
    const input = editor.current;
    if (!input) return;
    input.style.height = 'auto';
    input.style.height = Math.min(100, input.scrollHeight) + 'px';
  }, [open, text, confirmReset]);

  useLayoutEffect(() => {
    const log = list.current;
    if (!log) return;
    const turn = log.querySelector('.eh-turn:last-child');
    const reply = turn?.querySelector('.eh-reply');
    const target = reply && reply.offsetTop - turn.offsetTop > log.clientHeight / 3 ? reply : turn;
    log.scrollTop = target ? target.offsetTop - 16 : 0;
    const observer = new ResizeObserver(() => trackScroll(log));
    observer.observe(log);
    if (turn) observer.observe(turn);
    return () => observer.disconnect();
  }, [open, last]);

  function close() {
    panel.current?.close();
    setOpen(false);
    setConfirmReset(false);
    toggle.current?.focus();
  }

  function reset() {
    request.current?.abort();
    request.current = null;
    setTurns([]);
    setText('');
    setConfirmReset(false);
    editor.current?.focus();
  }

  async function send(value, retry = false) {
    const message = value.trim();
    if (!message || request.current) return;
    setConfirmReset(false);
    if (panel.current?.matches(':modal')) editor.current?.blur();
    else editor.current?.focus({ preventScroll: true });
    const controller = new AbortController();
    request.current = controller;
    const history = retry ? turns.slice(0, -1) : turns;
    const conversationId = history.at(-1)?.reply?.conversationId;
    const turn = { message, page: eventId, id: (last?.id ?? 0) + 1 };
    if (!retry && value === text) setText('');
    setTurns([...history.slice(-19), turn]);
    let reply;
    try {
      const { data } = await api.post('/chat/messages', {
        message, eventId, conversationId, snapshot: true
      }, { timeout: 30000, signal: controller.signal, skipAuthRedirect: true });
      if (!data.answer) throw new Error();
      reply = ['busy', 'rate_limit'].includes(data.mode)
        ? { ...data, failed: true, conversationId }
        : data;
    } catch (error) {
      let answer = 'Chưa nhận được phản hồi. Bạn có thể thử lại hoặc xem danh sách sự kiện.';
      if (controller.signal.aborted) answer = 'Đã dừng trả lời.';
      else if (error.response?.status === 429) answer = 'Bạn nhắn hơi nhanh. Thử lại sau một phút nhé.';
      else if (['ECONNABORTED', 'ETIMEDOUT'].includes(error.code)) answer = 'Tra cứu quá thời gian chờ. Bạn thử lại nhé.';
      else if (error.code === 'ERR_NETWORK' || !navigator.onLine) answer = 'Mất kết nối. Kiểm tra mạng rồi thử lại nhé.';
      reply = { failed: true, conversationId, answer };
    }
    if (request.current !== controller) return;
    request.current = null;
    setTurns(old => [...old.slice(0, -1), { ...turn, reply }]);
  }

  function trackScroll(log) {
    setShowDown(log.scrollHeight - log.scrollTop - log.clientHeight > 64);
  }

  return <aside className="eh-chat">
    <button ref={toggle} aria-expanded={open} aria-label="Trợ lý EventHub" title="Trợ lý EventHub"
      className="eh-toggle" onClick={() => open ? close() : setOpen(true)}>
      {open ? <FiChevronDown/> : <FiMessageCircle/>}
    </button>
    {open && <dialog ref={panel} aria-label="Trợ lý EventHub" className="eh-panel"
      onCancel={e => { e.preventDefault(); close(); }} onKeyDown={e => {
        if (e.key !== 'Escape' || e.nativeEvent.isComposing) return;
        e.preventDefault();
        if (confirmReset) setConfirmReset(false);
        else close();
      }}>
      <header>
        <span className="eh-avatar"><HiOutlineTicket/></span>
        <div><strong>Trợ lý EventHub</strong>
          <small title={title || undefined}>{busy ? 'Đang tra cứu…' : last && title ? title :
            last?.reply?.mode === 'local' ? 'Chế độ hỗ trợ cơ bản' : 'Tìm sự kiện và tư vấn vé'}</small>
        </div>
        <button disabled={!last && !text} aria-label="Cuộc trò chuyện mới" title="Cuộc trò chuyện mới"
          onClick={() => setConfirmReset(!confirmReset)}><FiPlus/></button>
        <button aria-label="Đóng" title="Đóng (Esc)" onClick={close}><FiX/></button>
      </header>
      {confirmReset && <div className="eh-confirm" role="group" aria-label="Xác nhận cuộc trò chuyện mới">
        <span>Xóa cuộc trò chuyện này?</span>
        <button autoFocus onClick={() => { setConfirmReset(false); editor.current?.focus(); }}>Giữ lại</button>
        <button onClick={reset}>Xóa</button>
      </div>}
      <div className="eh-history">
        <div ref={list} role="log" aria-label="Tin nhắn" className="eh-log" onScroll={e => trackScroll(e.currentTarget)}>
          {!last && <Welcome eventId={eventId} title={title} send={send} close={close}/>}
          {turns.map((turn, index) => <div className="eh-turn" key={turn.id}>
            <div className="eh-question">{turn.message}</div>
            {turn.reply ? <Answer item={turn.reply} previous={turns[index-1]?.reply} close={close}
              retry={turn === last && turn.page === eventId ? () => send(turn.message, true) : null}/> :
              <span role="status" className="eh-typing" aria-label="Đang tra cứu"><i/><i/><i/></span>}
            {turn === last && !busy && !turn.reply.failed && suggestions.length > 0 && <div className="eh-options">
              {suggestions.map(q => <button key={q} onClick={() => q === 'Bắt đầu lại' ? setConfirmReset(true) : send(q)}>{q}</button>)}
            </div>}
          </div>)}
        </div>
        {last && showDown && <button className="eh-down" aria-label="Đến tin nhắn cuối"
          onClick={() => { list.current.scrollTop = list.current.scrollHeight; }}><FiArrowDown/></button>}
      </div>
      <form onSubmit={e => { e.preventDefault(); send(text); }}>
        <textarea ref={editor} rows={1} onKeyDown={e => {
          if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); send(text); }
        }} maxLength={1000} aria-label="Câu hỏi" placeholder="Nhập câu hỏi của bạn…" value={text} onChange={e => setText(e.target.value)}/>
        {text.length >= 900 && <small>{text.length}/1000</small>}
        {busy ? <button type="button" key="stop" aria-label="Dừng trả lời" title="Dừng trả lời" onClick={() => request.current?.abort()}><FiSquare/></button> :
          <button type="submit" key="send" aria-label="Gửi" title="Gửi (Enter)" disabled={!text.trim()}><FiArrowUp/></button>}
      </form>
      <small className="eh-privacy"><FiShield/>Chat có thể gửi dữ liệu tới Google. Tránh gửi thông tin riêng tư.</small>
    </dialog>}
  </aside>;
}
