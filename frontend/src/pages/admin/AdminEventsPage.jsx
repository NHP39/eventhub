import { visibleEvents as cleanEvents } from '../../utils/eventVisibility';
import ScrollableTable from '../../components/ScrollableTable';
import { useState, useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import AdminDialog from '../../components/AdminDialog';
import { eventApi, venueApi, uploadApi, getAllPages } from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { formatCurrency, formatDateTime, CATEGORY_LABELS, STATUS_LABELS, STATUS_COLORS } from '../../utils/helpers';
import toast from 'react-hot-toast';
import api from '../../services/api';
import EventConfigView from './EventConfigModal';

const eventStatusLabel = status => status === 'PUBLISHED' ? 'Đã xuất bản' : STATUS_LABELS[status] || status;

export default function AdminEventsPage() {
  const { isAdmin, isManager } = useAuth();
  const [events, setEvents] = useState([]);
  const [showAll, setShowAll] = useState(isAdmin);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const matches = events.filter(e => (!statusFilter || e.status === statusFilter)
    && e.title.toLowerCase().includes(search.trim().toLowerCase()));
  const cleaned = cleanEvents(matches);
  const rows = showAll ? matches : cleaned;
  const hiddenCount = matches.length - cleaned.length;
  const [venues, setVenues] = useState([]);
  const [loading, setLoading] = useState(true);

  const [isModalOpen, setIsModalOpen] = useState(false);
  const [modalStep, setModalStep] = useState(1);
  const [configEvent, setConfigEvent] = useState(null);

  // Quick Venue creation states
  const [showVenueForm, setShowVenueForm] = useState(false);
  const [newVenue, setNewVenue] = useState({ name: '', address: '', city: '', totalCapacity: 1000 });
  const [venueSubmitting, setVenueSubmitting] = useState(false);

  const [isEditMode, setIsEditMode] = useState(false);
  const [currentEventId, setCurrentEventId] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [formData, setFormData] = useState({
    venueId: '',
    title: '',
    shortDescription: '',
    description: '',
    category: 'CONCERT',
    startTime: '',
    endTime: '',
    saleStartTime: '',
    saleEndTime: '',
    bannerUrl: '',
    thumbnailUrl: '',
    imageUrl: '',
    mapUrl: '',
    organizerName: '',
    organizerDescription: '',
    organizerLogoUrl: '',
    eventAddress: '',
    isFeatured: false
  });

  // File states for upload
  const [bannerFile, setBannerFile] = useState(null);
  const [thumbnailFile, setThumbnailFile] = useState(null);
  const [mapFile, setMapFile] = useState(null);
  const [organizerLogoFile, setOrganizerLogoFile] = useState(null);

  // Preview URLs
  const [bannerPreview, setBannerPreview] = useState('');
  const [thumbnailPreview, setThumbnailPreview] = useState('');
  const [mapPreview, setMapPreview] = useState('');
  const [organizerLogoPreview, setOrganizerLogoPreview] = useState('');

  // Cancellation Modal States
  const [cancelModalOpen, setCancelModalOpen] = useState(false);
  const [cancelingEvent, setCancelingEvent] = useState(null);
  const [cancelStats, setCancelStats] = useState(null);
  const [cancelReason, setCancelReason] = useState('');
  const [isSubmittingCancel, setIsSubmittingCancel] = useState(false);

  const loadData = async (signal) => {
    setLoading(true);
    try {
      const [evRes, vnRes] = await Promise.all([
        getAllPages(eventApi.getAll, {}, signal),
        venueApi.getAll()
      ]);
      setEvents(evRes);
      setVenues(vnRes.data.content || vnRes.data);
    } catch {
      if (!signal?.aborted) toast.error('Tải dữ liệu thất bại');
    } finally {
      if (!signal?.aborted) setLoading(false);
    }
  };

  useEffect(() => {
    const controller = new AbortController();
    loadData(controller.signal);
    return () => controller.abort();
  }, []);

  const formatForInput = (dateString) => {
    if (!dateString) return '';
    const date = new Date(dateString);
    const offset = date.getTimezoneOffset() * 60000;
    return (new Date(date - offset)).toISOString().slice(0, 16);
  };

  const resetFileStates = () => {
    setBannerFile(null); setThumbnailFile(null); setMapFile(null); setOrganizerLogoFile(null);
    setBannerPreview(''); setThumbnailPreview(''); setMapPreview(''); setOrganizerLogoPreview('');
  };

  const [opening, setOpening] = useState(false);
  const openModal = async (summary = null) => {
    let event = null;
    if (summary) {
      setOpening(true);
      try {
        const response = await eventApi.getById(summary.id);
        event = response.data;
      } catch (err) {
        toast.error(err.response?.data?.message || 'Không tải được thông tin chi tiết sự kiện');
        return;
      } finally {
        setOpening(false);
      }
    }
    resetFileStates();
    setModalStep(1);
    if (event) {
      setIsEditMode(true);
      setCurrentEventId(event.id);
      setFormData({
        venueId: event.venueId || event.venue?.id || '',
        title: event.title || '',
        shortDescription: event.shortDescription || '',
        description: event.description || '',
        category: event.category || 'CONCERT',
        startTime: formatForInput(event.startTime),
        endTime: formatForInput(event.endTime),
        saleStartTime: formatForInput(event.saleStartTime),
        saleEndTime: formatForInput(event.saleEndTime),
        bannerUrl: event.bannerUrl || '',
        thumbnailUrl: event.thumbnailUrl || '',
        imageUrl: event.imageUrl || '',
        mapUrl: event.mapUrl || '',
        organizerName: event.organizerName || '',
        organizerDescription: event.organizerDescription || '',
        organizerLogoUrl: event.organizerLogoUrl || '',
        eventAddress: event.eventAddress || '',
        isFeatured: event.isFeatured || false
      });
      // Set existing image previews
      if (event.bannerUrl) setBannerPreview(event.bannerUrl);
      if (event.thumbnailUrl) setThumbnailPreview(event.thumbnailUrl);
      if (event.mapUrl) setMapPreview(event.mapUrl);
      if (event.organizerLogoUrl) setOrganizerLogoPreview(event.organizerLogoUrl);
    } else {
      setIsEditMode(false);
      setCurrentEventId(null);
      setFormData({
        venueId: '',
        title: '',
        shortDescription: '',
        description: '',
        category: 'CONCERT',
        startTime: '',
        endTime: '',
    saleStartTime: '',
    saleEndTime: '',
        bannerUrl: '',
        thumbnailUrl: '',
        imageUrl: '',
        mapUrl: '',
        organizerName: '',
        organizerDescription: '',
        organizerLogoUrl: '',
        eventAddress: '',
        isFeatured: false
      });
    }
    setIsModalOpen(true);
  };

  const handleFileSelect = (e, type) => {
    const file = e.target.files[0];
    if (!file) return;
    const previewUrl = URL.createObjectURL(file);
    switch (type) {
      case 'banner':
        setBannerFile(file); setBannerPreview(previewUrl);
        break;
      case 'thumbnail':
        setThumbnailFile(file); setThumbnailPreview(previewUrl);
        break;
      case 'map':
        setMapFile(file); setMapPreview(previewUrl);
        break;
      case 'organizerLogo':
        setOrganizerLogoFile(file); setOrganizerLogoPreview(previewUrl);
        break;
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (formData.saleStartTime >= formData.saleEndTime || formData.saleEndTime > formData.startTime) {
      toast.error("Khung giờ bán vé không hợp lệ");
      return;
    }
    setSubmitting(true);
    try {
      let eventId = currentEventId;
      let savedEvent;

      if (isEditMode) {
        ({ data: savedEvent } = await eventApi.update(currentEventId, formData));
        toast.success('Cập nhật sự kiện thành công');
      } else {
        const res = await eventApi.create(formData);
        eventId = res.data.id;
        savedEvent = res.data;
        setCurrentEventId(eventId);
        setIsEditMode(true);
        toast.success('Đã lưu thông tin cơ bản. Vui lòng thiết lập Khu vực & Vé để hoàn tất!');
      }

      const uploads = [
        [bannerFile, uploadApi.eventBanner],
        [thumbnailFile, uploadApi.eventThumbnail],
        [mapFile, uploadApi.eventMap],
        [organizerLogoFile, uploadApi.eventOrganizerLogo],
      ];
      try {
        for (const [file, upload] of uploads) {
          if (file) await upload(eventId, file);
        }
      } catch (error) {
        setIsModalOpen(false);
        loadData();
        toast.error(error.response?.data?.message || 'Đã lưu sự kiện. Hãy mở Sửa để tải lại ảnh bị lỗi.');
        return;
      }

      const loadedEvent = { ...savedEvent, id: eventId };

      // Gắn tên venue vào để hiển thị mượt mà hơn
      const selectedVenue = venues.find(v => v.id == loadedEvent.venueId);
      if (selectedVenue) {
        loadedEvent.venueName = selectedVenue.name;
      }

      setConfigEvent(loadedEvent);
      setModalStep(2);

    } catch (err) {
      toast.error(err.response?.data?.message || 'Có lỗi xảy ra');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateVenue = async (e) => {
    e.preventDefault();
    setVenueSubmitting(true);
    try {
      const payload = { ...newVenue, totalCapacity: parseInt(newVenue.totalCapacity) || 1000 };
      const res = await venueApi.create(payload);
      toast.success('Tạo địa điểm mới thành công!');

      // Add to local venues array so it appears in dropdown immediately
      setVenues([res.data, ...venues]);
      // Auto select it
      setFormData({ ...formData, venueId: res.data.id });

      setShowVenueForm(false);
      setNewVenue({ name: '', address: '', city: '', totalCapacity: 1000 });
    } catch (err) {
      toast.error(err.response?.data?.message || 'Có lỗi khi tạo địa điểm');
    } finally {
      setVenueSubmitting(false);
    }
  };

  const handleStatusChange = async (id, status) => {
    const messages = {
      PENDING_REVIEW: 'Gửi sự kiện này cho quản trị viên duyệt?',
      PUBLISHED: 'Bạn có chắc chắn xuất bản sự kiện này?',
      CANCELLED: 'Hủy sự kiện này? Bạn không thể hoàn tác sau khi xác nhận.',
      DRAFT: 'Chuyển sự kiện về trạng thái nháp?',
    };
    try {
      if (window.confirm(messages[status] || 'Bạn có chắc chắn?')) {
        await eventApi.updateStatus(id, status);
        toast.success('Cập nhật trạng thái thành công');
        loadData();
      }
    } catch (err) {
      toast.error(err.response?.data?.message || 'Cập nhật thất bại');
    }
  };

  const statsRequest = useRef(0);
  const handleOpenCancelModal = async (event) => {
    const request = ++statsRequest.current;
    setCancelingEvent(event);
    setCancelReason('');
    setCancelStats(null);
    setCancelModalOpen(true);
    try {
      const res = await api.get(`/event-cancellations/stats/${event.id}`);
      if (request === statsRequest.current) setCancelStats(res.data);
    } catch {
      if (request === statsRequest.current) toast.error('Không tải được số liệu hủy sự kiện.');
    }
  };

  const submitCancellationReq = async () => {
    if (!cancelReason.trim()) {
      toast.error('Vui lòng nhập lý do hủy sự kiện');
      return;
    }
    setIsSubmittingCancel(true);
    try {
      const { data } = await api.post('/event-cancellations', {
        eventId: cancelingEvent.id,
        reason: cancelReason
      });
      toast.success(data.status === 'APPROVED' ? 'Yêu cầu đã được duyệt. Vào mục Yêu cầu hủy để hoàn tất.' : 'Yêu cầu hủy đang chờ duyệt.');
      setCancelModalOpen(false);
      loadData();
    } catch (err) {
      toast.error(err.response?.data?.message || 'Có lỗi xảy ra');
    } finally {
      setIsSubmittingCancel(false);
    }
  };

  // Determine which status actions are available based on role and current status
  const getStatusActions = (event) => {
    const actions = [];

    if (isAdmin) {
      if (event.status === 'PENDING_REVIEW' && event.readyForApproval) {
        actions.push({ label: '✅ Duyệt & Xuất bản', status: 'PUBLISHED', color: '#27ae60' });
      }
      if (event.status === 'DRAFT' && event.managerId == null) {
        actions.push({ label: 'Xuất bản', status: 'PUBLISHED', color: '#27ae60' });
      }
      if (event.status === 'PUBLISHED') {
        actions.push({ label: 'Hủy trực tiếp', status: 'CANCELLED', color: '#e74c3c' });
      }
      if (event.status === 'PENDING_REVIEW') {
        actions.push({ label: '↩ Trả về nháp', status: 'DRAFT', color: '#95a5a6' });
      }
    }

    if (isManager) {
      if (event.status === 'DRAFT') {
        actions.push({ label: 'Gửi duyệt', status: 'PENDING_REVIEW', color: '#27ae60' });
      }
      if (event.status === 'DRAFT' || event.status === 'PENDING_REVIEW') {
        actions.push({ label: event.status === 'DRAFT' ? 'Hủy bản nháp' : 'Hủy sự kiện', status: 'CANCELLED', color: '#e74c3c' });
      }
    }

    return actions;
  };

  const renderManagerActions = (event) => {
    if (!isManager && !isAdmin) return null;
    if (['PUBLISHED', 'ONGOING'].includes(event.status)) {
      return (
        <button className="btn btn-sm" style={{ background: '#e74c3c', color: '#fff' }} onClick={() => handleOpenCancelModal(event)}>
          Yêu cầu hủy
        </button>
      );
    }
    return null;
  };

  // Shared input styles
  const inputStyle = { width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white', fontSize: '0.9rem' };
  const textareaStyle = { ...inputStyle, resize: 'vertical', fontFamily: 'inherit' };
  const labelStyle = { display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)', fontWeight: 500 };
  const selectStyle = { ...inputStyle, background: 'var(--bg-card)' };

  const ImageUploadField = ({ label, preview, onChange, hint }) => (
    <div style={{ flex: 1 }}>
      <label style={labelStyle}>{label}</label>
      <div style={{
        border: '2px dashed var(--border)', borderRadius: '12px', padding: '12px',
        textAlign: 'center', cursor: 'pointer', transition: 'all 0.2s',
        background: preview ? 'rgba(216, 27, 46, 0.05)' : 'transparent',
        position: 'relative', minHeight: 100, display: 'flex', flexDirection: 'column',
        alignItems: 'center', justifyContent: 'center', gap: 8,
      }}
        onClick={() => document.getElementById(`file-${label}`)?.click()}
        onDragOver={e => e.preventDefault()}
        onDrop={e => { e.preventDefault(); const f = e.dataTransfer.files[0]; if (f) onChange({ target: { files: [f] } }); }}
      >
        <input id={`file-${label}`} type="file" accept="image/*" onChange={onChange} style={{ display: 'none' }} />
        {preview ? (
          <img src={preview} alt="Preview" style={{ maxHeight: 80, maxWidth: '100%', borderRadius: 8, objectFit: 'cover' }} />
        ) : (
          <>
            <span style={{ fontSize: '1.8rem', opacity: 0.5 }}>📷</span>
            <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>Kéo thả hoặc click để chọn ảnh</span>
          </>
        )}
        {hint && <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{hint}</span>}
      </div>
    </div>
  );

  return (
    <>
      <div className="admin-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div>
          <h1>📅 {isManager ? 'Sự kiện của tôi' : 'Quản lý sự kiện'}</h1>
          {isManager && <p style={{ color: 'var(--text-muted)', margin: '4px 0 0', fontSize: '0.9rem' }}>Tạo bản nháp, thiết lập hạng vé rồi gửi duyệt để xuất bản.</p>}
        </div>
        <button className="btn btn-primary" disabled={opening} onClick={() => openModal()}>+ Tạo sự kiện</button>
      </div>

      <div style={{ display: 'flex', gap: 12, alignItems: 'center', flexWrap: 'wrap', marginBottom: 16 }}>
        <input className="form-input" style={{ maxWidth: 320 }} type="search" aria-label="Tên sự kiện"
          placeholder="Tìm theo tên sự kiện" value={search} onChange={e => setSearch(e.target.value)} />
        <select className="form-input" style={{ maxWidth: 220 }} aria-label="Trạng thái sự kiện"
          value={statusFilter} onChange={e => setStatusFilter(e.target.value)}>
          <option value="">Tất cả trạng thái</option>
          {[...new Set(events.map(e => e.status))].map(status =>
            <option key={status} value={status}>{eventStatusLabel(status)}</option>)}
        </select>
        {hiddenCount > 0 && <label><input type="checkbox" checked={showAll} onChange={e => setShowAll(e.target.checked)} />
          {' '}Hiện cả dữ liệu thử và nghi trùng ({hiddenCount})</label>}
      </div>
      {loading ? <div className="spinner" /> : (
        <ScrollableTable label="Sự kiện">
          <table className="data-table">
            <thead>
              <tr>
                <th>ID</th><th>Tên sự kiện</th><th>Thể loại</th>
                {isAdmin && <th>Ban tổ chức</th>}
                <th>Thời gian</th><th>Trạng thái</th><th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 ? (
                <tr><td colSpan={isAdmin ? 7 : 6} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  {events.length ? 'Không có sự kiện phù hợp với bộ lọc' : isManager ? 'Bạn chưa tạo sự kiện nào' : 'Chưa có sự kiện nào'}
                </td></tr>
              ) : rows.map(e => (
                <tr key={e.id}>
                  <td>{e.id}</td>
                  <td style={{ fontWeight: 600, maxWidth: 250, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{e.title}</td>
                  <td>{CATEGORY_LABELS[e.category] || e.category}</td>
                  {isAdmin && (
                    <td>
                      {e.organizerName ? (
                        <span style={{ fontSize: '0.85rem', color: 'var(--text-secondary)' }}>🏢 {e.organizerName}</span>
                      ) : e.managerName ? (
                        <span style={{ fontSize: '0.85rem', color: 'var(--text-secondary)' }}>👤 {e.managerName}</span>
                      ) : (
                        <span style={{ fontSize: '0.85rem', color: 'var(--text-muted)' }}>— Admin</span>
                      )}
                    </td>
                  )}
                  <td style={{ fontSize: '0.85rem' }}>{formatDateTime(e.startTime)}</td>
                  <td>
                    <span className="badge" style={{ background: STATUS_COLORS[e.status] || '#95a5a6', color: 'white' }}>
                      {eventStatusLabel(e.status)}
                    </span>
                  </td>
                  <td>
                    <div className="actions" style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                      {/* Edit: only for DRAFT/PENDING_REVIEW */}
                      {(e.status === 'DRAFT' || e.status === 'PENDING_REVIEW') && (
                        <>
                          <button className="btn btn-sm" style={{ background: '#0984e3', color: '#fff' }} disabled={opening} onClick={() => openModal(e)}>Sửa</button>
                          <button className="btn btn-sm" style={{ background: '#fdcb6e', color: '#000' }} disabled={opening} onClick={() => { setConfigEvent(e); setModalStep(2); setIsModalOpen(true); }}>Hạng vé</button>
                        </>
                      )}

                      {['PUBLISHED', 'ONGOING', 'COMPLETED'].includes(e.status) && (
                        <Link to={`/admin/events/${e.id}/stats`} className="btn btn-sm" style={{ background: '#6c5ce7', color: '#fff', textDecoration: 'none', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                          📊 Thống kê
                        </Link>
                      )}

                      {getStatusActions(e).map((action, idx) => (
                        <button key={idx} className="btn btn-sm" style={{ background: action.color, color: '#fff' }} onClick={() => handleStatusChange(e.id, action.status)}>
                          {action.label}
                        </button>
                      ))}

                      {renderManagerActions(e)}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </ScrollableTable>
      )}

      {isModalOpen && (
          <AdminDialog titleId="admin-dialog-heading" maxWidth={780} onDismiss={() => { setIsModalOpen(false); loadData(); }}>
            <div className="admin-dialog-header" style={{ borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', position: 'sticky', top: 0, background: 'var(--bg-card)', zIndex: 10, borderRadius: '16px 16px 0 0' }}>
              <div>
                <h2 id="admin-dialog-heading" style={{ margin: 0, fontSize: '1.25rem', fontWeight: 600 }}>{modalStep === 2 ? '⚙️ Thiết lập chi tiết sự kiện' : (isEditMode ? '✏️ Sửa sự kiện' : '🎉 Tạo sự kiện mới')}</h2>
                {modalStep === 1 && isManager && !isEditMode && <p style={{ margin: '4px 0 0', fontSize: '0.8rem', color: '#e67e22' }}>Sự kiện được lưu nháp. Hãy cấu hình lịch và hạng vé trước khi gửi duyệt.</p>}
                {modalStep === 2 && <p style={{ margin: '4px 0 0', fontSize: '0.9rem', color: 'var(--primary)' }}>{configEvent?.title}</p>}
              </div>
              <button style={{ background: 'var(--bg-lighter)', border: 'none', color: 'var(--text-secondary)', fontSize: '1.2rem', cursor: 'pointer', width: '32px', height: '32px', borderRadius: '50%', display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => { setIsModalOpen(false); loadData(); }} aria-label="Đóng hộp thoại">&times;</button>
            </div>

            {modalStep === 1 ? (
              <form className="admin-dialog-body" onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>

                {/* ── Section 1: Thông tin cơ bản ── */}
                <div style={{ padding: '16px', background: 'rgba(216, 27, 46, 0.06)', borderRadius: '12px', border: '1px solid rgba(216, 27, 46, 0.15)' }}>
                  <h3 style={{ margin: '0 0 16px', fontSize: '0.95rem', color: 'var(--primary-light)', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>📋 Thông tin cơ bản</h3>

                  <div className="form-group" style={{ marginBottom: 16 }}>
                    <label style={labelStyle}>Tên sự kiện <span style={{ color: '#e74c3c' }}>*</span></label>
                    <input type="text" value={formData.title} onChange={e => setFormData({ ...formData, title: e.target.value })} required style={inputStyle} placeholder="Nhập tên sự kiện..." />
                  </div>

                  <div className="form-columns" style={{ gap: '16px', marginBottom: 16 }}>
                    <div className="form-group">
                      <label style={labelStyle}>Thể loại <span style={{ color: '#e74c3c' }}>*</span></label>
                      <select value={formData.category} onChange={e => setFormData({ ...formData, category: e.target.value })} required style={selectStyle}>
                        {Object.entries(CATEGORY_LABELS).map(([key, val]) => <option key={key} value={key} style={{ background: 'var(--bg-card)', color: 'white' }}>{val}</option>)}
                      </select>
                    </div>
                    <div className="form-group">
                      <div className="form-field-heading">
                        <label htmlFor="event-editor-venue" style={labelStyle}>Địa điểm tổ chức <span style={{ color: '#e74c3c' }}>*</span></label>
                        {isAdmin && <button type="button" className="form-field-action" onClick={() => setShowVenueForm(true)}>+ Tự tạo mới</button>}
                      </div>
                      <select id="event-editor-venue" value={formData.venueId} onChange={e => setFormData({ ...formData, venueId: e.target.value })} required style={selectStyle}>
                        <option value="">-- Chọn Địa điểm --</option>
                        {venues.map(v => <option key={v.id} value={v.id} style={{ background: 'var(--bg-card)', color: 'white' }}>{v.name}</option>)}
                      </select>
                    </div>
                  </div>

                  <div className="form-group" style={{ marginBottom: 16 }}>
                    <label style={labelStyle}>📍 Địa chỉ sự kiện chi tiết</label>
                    <input type="text" value={formData.eventAddress} onChange={e => setFormData({ ...formData, eventAddress: e.target.value })} style={inputStyle} placeholder="VD: Sảnh A, Tầng 3 - Nhà Văn Hóa Thanh Niên, Quận 1, TP.HCM" />
                  </div>

                  <div className="form-columns" style={{ gap: '16px' }}>
                    <div className="form-group">
                      <label style={labelStyle}>Thời gian bắt đầu <span style={{ color: '#e74c3c' }}>*</span></label>
                      <input type="datetime-local" value={formData.startTime} onChange={e => setFormData({ ...formData, startTime: e.target.value })} required style={inputStyle} />
                    </div>
                    <div className="form-group">
                      <label style={labelStyle}>Thời gian kết thúc <span style={{ color: '#e74c3c' }}>*</span></label>
                      <input type="datetime-local" value={formData.endTime} onChange={e => setFormData({ ...formData, endTime: e.target.value })} required style={inputStyle} />
                    </div>
                  </div>
                </div>

                {/* ── Section 2: Mô tả sự kiện ── */}
                <div style={{ padding: '16px', background: 'rgba(0, 184, 148, 0.06)', borderRadius: '12px', border: '1px solid rgba(0, 184, 148, 0.15)' }}>
                  <h3 style={{ margin: '0 0 16px', fontSize: '0.95rem', color: '#00b894', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>📝 Thông tin sự kiện</h3>

                  <div className="form-group" style={{ marginBottom: 16 }}>
                    <label style={labelStyle}>Mô tả ngắn gọn</label>
                    <textarea rows="2" value={formData.shortDescription} onChange={e => setFormData({ ...formData, shortDescription: e.target.value })} style={textareaStyle} placeholder="Mô tả ngắn hiển thị trên card sự kiện..." />
                  </div>

                  <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: 12 }}>
                    <div className="form-group">
                      <label htmlFor="sale-start" style={labelStyle}>Mở bán vé</label>
                      <input id="sale-start" type="datetime-local" value={formData.saleStartTime} onChange={e => setFormData({ ...formData, saleStartTime: e.target.value })} required style={inputStyle} />
                    </div>
                    <div className="form-group">
                      <label htmlFor="sale-end" style={labelStyle}>Đóng bán vé</label>
                      <input id="sale-end" type="datetime-local" value={formData.saleEndTime} max={formData.startTime || undefined} onChange={e => setFormData({ ...formData, saleEndTime: e.target.value })} required style={inputStyle} />
                    </div>
                  </div>
                  <div className="form-group">
                    <label style={labelStyle}>Mô tả chi tiết</label>
                    <textarea rows="4" value={formData.description} onChange={e => setFormData({ ...formData, description: e.target.value })} style={textareaStyle} placeholder="Nội dung chi tiết về sự kiện, chương trình, đối tượng..." />
                  </div>
                </div>

                {/* ── Section 3: Hình ảnh sự kiện ── */}
                <div style={{ padding: '16px', background: 'rgba(9, 132, 227, 0.06)', borderRadius: '12px', border: '1px solid rgba(9, 132, 227, 0.15)' }}>
                  <h3 style={{ margin: '0 0 16px', fontSize: '0.95rem', color: '#0984e3', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>🖼️ Hình ảnh sự kiện</h3>

                  <div className="form-columns" style={{ gap: '16px', marginBottom: 16 }}>
                    <ImageUploadField
                      label="Ảnh Banner (Lớn)"
                      preview={bannerPreview}
                      onChange={e => handleFileSelect(e, 'banner')}
                      hint="1200×400px khuyến nghị"
                    />
                    <ImageUploadField
                      label="Ảnh Thumbnail (Nhỏ)"
                      preview={thumbnailPreview}
                      onChange={e => handleFileSelect(e, 'thumbnail')}
                      hint="400×300px khuyến nghị"
                    />
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr', gap: '16px' }}>
                    <ImageUploadField
                      label="Sơ đồ chỗ ngồi / Map"
                      preview={mapPreview}
                      onChange={e => handleFileSelect(e, 'map')}
                      hint="Ảnh sơ đồ venue/chỗ ngồi (tuỳ chọn)"
                    />
                  </div>
                </div>

                {/* ── Section 4: Thông tin Ban tổ chức ── */}
                <div style={{ padding: '16px', background: 'rgba(253, 203, 110, 0.08)', borderRadius: '12px', border: '1px solid rgba(253, 203, 110, 0.2)' }}>
                  <h3 style={{ margin: '0 0 16px', fontSize: '0.95rem', color: '#fdcb6e', fontWeight: 600, display: 'flex', alignItems: 'center', gap: 6 }}>🏢 Thông tin Ban tổ chức</h3>

                  <div className="form-columns" style={{ gap: '16px', marginBottom: 16 }}>
                    <div className="form-group">
                      <label style={labelStyle}>Tên Ban tổ chức</label>
                      <input type="text" value={formData.organizerName} onChange={e => setFormData({ ...formData, organizerName: e.target.value })} style={inputStyle} placeholder="VD: Công ty ABC Entertainment" />
                    </div>
                    <ImageUploadField
                      label="Logo Ban tổ chức"
                      preview={organizerLogoPreview}
                      onChange={e => handleFileSelect(e, 'organizerLogo')}
                      hint="Logo 200×200px"
                    />
                  </div>

                  <div className="form-group">
                    <label style={labelStyle}>Thông tin Ban tổ chức</label>
                    <textarea rows="3" value={formData.organizerDescription} onChange={e => setFormData({ ...formData, organizerDescription: e.target.value })} style={textareaStyle} placeholder="Giới thiệu về ban tổ chức, kinh nghiệm, liên hệ..." />
                  </div>
                </div>

                {/* Featured checkbox: Admin only */}
                {isAdmin && (
                  <div className="form-group" style={{ display: 'flex', alignItems: 'center', gap: '10px', marginTop: '4px' }}>
                    <input type="checkbox" id="isFeatured" checked={formData.isFeatured} onChange={e => setFormData({ ...formData, isFeatured: e.target.checked })} style={{ width: '18px', height: '18px', cursor: 'pointer' }} />
                    <label htmlFor="isFeatured" style={{ margin: 0, fontSize: '0.9rem', color: 'var(--text-secondary)', cursor: 'pointer' }}>Đánh dấu là "Sự kiện nổi bật" (🔥 Hot)</label>
                  </div>
                )}

                <div className="admin-inline-actions admin-dialog-actions" style={{ paddingTop: 16, borderTop: '1px solid var(--border)' }}>
                  <button type="button" className="btn btn-secondary" style={{ padding: '10px 20px', background: 'var(--bg-lighter)', borderRadius: '8px', border: 'none', color: '#fff', cursor: 'pointer' }} onClick={() => setIsModalOpen(false)} disabled={submitting}>Hủy</button>
                  <button type="submit" className="btn btn-primary" style={{ padding: '10px 24px', background: 'var(--primary)', borderRadius: '8px', border: 'none', color: '#fff', cursor: 'pointer', fontWeight: 600, opacity: submitting ? 0.7 : 1 }} disabled={submitting}>
                    {submitting ? '⏳ Đang xử lý...' : isEditMode ? '💾 Lưu thay đổi & Tiếp tục ➡️' : 'Tiếp theo ➡️'}
                  </button>
                </div>
              </form>
            ) : (
              <EventConfigView
                event={configEvent}
                onComplete={() => { setIsModalOpen(false); loadData(); }}
              />
            )}
          </AdminDialog>
      )}

      {/* Mini Modal for quick Venue Creation */}
      {showVenueForm && (
          <AdminDialog className="admin-dialog-body" titleId="venue-dialog-heading" maxWidth={400}
            onDismiss={() => { if (!venueSubmitting) setShowVenueForm(false); }}>
            <h3 id="venue-dialog-heading" style={{ margin: '0 0 16px', fontSize: '1.1rem', color: '#0984e3' }}>📍 Tạo Địa điểm (Venue) mới</h3>
            <form onSubmit={handleCreateVenue} style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
              <div>
                <label style={labelStyle}>Tên địa điểm <span style={{ color: '#e74c3c' }}>*</span></label>
                <input type="text" value={newVenue.name} onChange={e => setNewVenue({ ...newVenue, name: e.target.value })} required style={inputStyle} placeholder="Cung Thể Thao Quần Ngựa..." />
                <label htmlFor="quick-venue-address" style={labelStyle}>Địa chỉ</label>
                <input id="quick-venue-address" type="text" value={newVenue.address} onChange={e => setNewVenue({ ...newVenue, address: e.target.value })} required style={inputStyle} />
              </div>
              <div>
                <label style={labelStyle}>Thành phố</label>
                <input type="text" value={newVenue.city} onChange={e => setNewVenue({ ...newVenue, city: e.target.value })} required maxLength={100} style={inputStyle} placeholder="Hà Nội" />
              </div>
              <div>
                <label style={labelStyle}>Sức chứa mặc định <span style={{ color: '#e74c3c' }}>*</span></label>
                <input type="number" min="1" value={newVenue.totalCapacity} onChange={e => setNewVenue({ ...newVenue, totalCapacity: e.target.value })} required style={inputStyle} />
              </div>
              <div className="admin-inline-actions admin-dialog-actions" style={{ marginTop: 12 }}>
                <button type="button" className="btn btn-secondary" onClick={() => setShowVenueForm(false)} disabled={venueSubmitting}>Hủy</button>
                <button type="submit" className="btn btn-primary" style={{ background: '#0984e3' }} disabled={venueSubmitting}>{venueSubmitting ? 'Đang tạo...' : 'Tạo Địa điểm'}</button>
              </div>
            </form>
          </AdminDialog>
      )}

      {/* Cancellation Request Modal */}
      {cancelModalOpen && (
          <AdminDialog className="admin-dialog-body" titleId="cancel-dialog-heading" maxWidth={500}
            onDismiss={() => { if (!isSubmittingCancel) setCancelModalOpen(false); }}>
            <h2 id="cancel-dialog-heading" style={{ margin: '0 0 16px', fontSize: '1.4rem', color: '#e74c3c', fontWeight: 700, display: 'flex', alignItems: 'center', gap: 10 }}>Yêu cầu hủy sự kiện</h2>
            
            <p style={{ margin: '0 0 20px', color: 'var(--text-muted)', lineHeight: 1.5 }}>
              Sự kiện <strong style={{ color: '#fff' }}>{cancelingEvent?.title}</strong> chỉ được hủy sau khi quản trị viên duyệt và bạn xác nhận thực hiện hủy. Các giao dịch thành công sẽ chuyển sang chờ hoàn tiền thủ công.
            </p>

            <div style={{ background: 'var(--bg-lighter)', padding: '16px', borderRadius: '12px', marginBottom: '20px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '8px' }}>
                <span style={{ color: 'var(--text-secondary)' }}>Số lượng vé đã bán:</span>
                <span style={{ fontWeight: 600, color: '#fff' }}>{cancelStats ? cancelStats.totalTicketsSold : '...'}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ color: 'var(--text-secondary)' }}>Dự kiến hoàn:</span>
                <span style={{ fontWeight: 700, color: '#e74c3c', fontSize: '1.1rem' }}>{cancelStats ? formatCurrency(cancelStats.totalRefundAmount) : '...'}</span>
              </div>
            </div>

            <div className="form-group" style={{ marginBottom: '24px' }}>
              <label style={labelStyle}>Lý do hủy sự kiện <span style={{ color: '#e74c3c' }}>*</span></label>
              <textarea 
                rows="4" 
                value={cancelReason} 
                onChange={e => setCancelReason(e.target.value)} 
                style={textareaStyle} 
                placeholder="Ví dụ: Nghệ sĩ hủy show, Thời tiết xấu..." 
                disabled={!cancelStats}
              />
            </div>

            <div className="admin-inline-actions admin-dialog-actions">
              <button className="btn btn-secondary" onClick={() => setCancelModalOpen(false)} disabled={isSubmittingCancel}>Đóng</button>
              <button className="btn btn-primary" style={{ background: '#e74c3c' }} onClick={submitCancellationReq} disabled={isSubmittingCancel || !cancelStats}>
                {isSubmittingCancel ? 'Đang gửi...' : 'Gửi yêu cầu'}
              </button>
            </div>
          </AdminDialog>
      )}
    </>
  );
}
