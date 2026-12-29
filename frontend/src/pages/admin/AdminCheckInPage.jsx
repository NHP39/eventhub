import { useEffect, useRef, useState } from 'react';
import { checkInApi } from '../../services/api';
import { formatDateTime } from '../../utils/helpers';

function readPixels(source, width, height) {
  const scale = Math.min(1, 800 / Math.max(width, height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  const context = canvas.getContext('2d', { willReadFrequently: true });
  context.drawImage(source, 0, 0, canvas.width, canvas.height);
  return context.getImageData(0, 0, canvas.width, canvas.height);
}

export default function AdminCheckInPage() {
  const [events, setEvents] = useState([]);
  const [eventId, setEventId] = useState('');
  const [token, setToken] = useState('');
  const [working, setWorking] = useState(false);
  const [camera, setCamera] = useState(false);
  const [notice, setNotice] = useState(null);
  const video = useRef(null);
  const stream = useRef(null);
  const timer = useRef(null);
  const busy = useRef(false);

  function stopStream() {
    clearInterval(timer.current);
    stream.current?.getTracks().forEach(track => track.stop());
    stream.current = null;
  }

  useEffect(() => {
    let active = true;
    checkInApi.events().then(({ data }) => { if (active) setEvents(data); })
      .catch(() => { if (active) setNotice({ text: 'Không tải được danh sách sự kiện.' }); });
    return () => { active = false; stopStream(); };
  }, []);

  async function submit(code) {
    const value = code.trim();
    if (busy.current || !eventId || !value) return;
    busy.current = true;
    setWorking(true);
    setNotice(null);
    try {
      const { data } = await checkInApi.verify(eventId, value);
      const ticket = data.ticketNumber ? ' · Vé ' + data.ticketNumber : '';
      setNotice({ ok: true, text: data.user + ' · ' + data.bookingCode + ticket });
      setToken('');
    } catch (error) {
      const result = error.response?.data;
      setNotice({ duplicate: result?.code === 'ALREADY_CHECKED_IN',
        text: (result?.message || 'Không xác nhận được vé. Vui lòng thử lại.')
          + (result?.ticketNumber ? ' · Vé ' + result.ticketNumber : '') });
    } finally {
      busy.current = false;
      setWorking(false);
    }
  }

  async function readFile(event) {
    const file = event.target.files[0];
    event.target.value = '';
    if (!file || !eventId) return;
    try {
      const { default: decode } = await import('jsqr');
      const bitmap = await createImageBitmap(file);
      let image;
      try { image = readPixels(bitmap, bitmap.width, bitmap.height); } finally { bitmap.close(); }
      const result = decode(image.data, image.width, image.height);
      if (!result) return setNotice({ text: 'Không đọc được mã QR trong ảnh.' });
      await submit(result.data);
    } catch {
      setNotice({ text: 'Không mở được ảnh QR.' });
    }
  }

  async function startCamera() {
    setCamera(true);
    setNotice(null);
    try {
      const { default: decode } = await import('jsqr');
      const media = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
      if (!video.current) { media.getTracks().forEach(track => track.stop()); return; }
      stream.current = media;
      video.current.srcObject = media;
      await video.current.play();
      timer.current = setInterval(() => {
        const frame = video.current;
        if (!frame?.videoWidth || !frame.videoHeight) return;
        const image = readPixels(frame, frame.videoWidth, frame.videoHeight);
        const result = decode(image.data, image.width, image.height);
        if (result) {
          stopStream();
          setCamera(false);
          void submit(result.data);
        }
      }, 250);
    } catch {
      stopStream();
      setCamera(false);
      setNotice({ text: 'Không mở được camera. Bạn có thể chọn ảnh QR hoặc nhập mã vé.' });
    }
  }

  return (
    <>
      <div className="admin-header"><h1>Check-in vé QR</h1></div>
      <section className="card" style={{ padding: 24, maxWidth: 640 }}>
        {notice && (
          <div role={notice.ok ? 'status' : 'alert'} style={{
            border: '2px solid ' + (notice.ok ? 'var(--success)' : 'var(--error)'),
            borderRadius: 8, padding: 12, marginBottom: 16, overflowWrap: 'anywhere'
          }}>
            <strong>{notice.ok ? '✓ Cho vào' : notice.duplicate ? '✕ Vé đã dùng' : '✕ Không xác nhận được'}</strong>
            <div>{notice.text}</div>
          </div>
        )}
        <form onSubmit={event => { event.preventDefault(); void submit(token); }}>
          <div className="form-group">
            <label htmlFor="check-in-event">Sự kiện</label>
            <select id="check-in-event" className="form-input" required value={eventId} disabled={camera || working} onChange={event => { setEventId(event.target.value); setNotice(null); setToken(''); }}>
              <option value="">Chọn sự kiện</option>
              {events.map(event => <option key={event.id} value={event.id}>{event.title} · {formatDateTime(event.startTime)}</option>)}
            </select>
          </div>
          <div className="form-group">
            <label htmlFor="check-in-token">Mã vé</label>
            <input id="check-in-token" className="form-input" value={token} maxLength={100} onChange={event => setToken(event.target.value)} autoComplete="off" />
          </div>
          <div className="inline-actions">
            <button className="btn btn-primary" disabled={!eventId || !token.trim() || working || camera} type="submit">Xác nhận vé</button>
            {camera
              ? <button className="btn btn-outline" type="button" onClick={() => { stopStream(); setCamera(false); }}>Tắt camera</button>
              : <button className="btn btn-outline" type="button" disabled={!eventId || working} onClick={startCamera}>Mở camera</button>}
          </div>
        </form>
        {camera && <video ref={video} muted playsInline style={{ width: '100%', marginTop: 16, borderRadius: 12 }} />}
        <div className="form-group" style={{ marginTop: 20 }}>
          <label htmlFor="check-in-file">Chọn ảnh QR</label>
          <input id="check-in-file" type="file" accept="image/*" disabled={!eventId || working || camera} onChange={readFile} className="form-input" />
        </div>
      </section>
    </>
  );
}
