import ScrollableTable from '../../components/ScrollableTable';
import { useState, useEffect, useRef } from 'react';
import AdminDialog from '../../components/AdminDialog';
import { uploadApi, venueApi } from '../../services/api';
import toast from 'react-hot-toast';

export default function AdminVenuesPage() {
  const [venues, setVenues] = useState([]);
  const [loading, setLoading] = useState(true);

  // Form states
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isEditMode, setIsEditMode] = useState(false);
  const [currentVenueId, setCurrentVenueId] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [imageFile, setImageFile] = useState(null);
  const [seatMapFile, setSeatMapFile] = useState(null);
  const imageInput = useRef(null);
  const seatMapInput = useRef(null);
  const [formData, setFormData] = useState({
    name: '',
    address: '',
    city: '',
    phone: '',
    totalCapacity: 0,
    imageUrl: '',
    description: ''
  });

  const loadData = () => {
    setLoading(true);
    venueApi.getAll()
      .then(res => setVenues(res.data.content || res.data))
      .catch(() => toast.error('Lỗi tải danh sách địa điểm'))
      .finally(() => setLoading(false));
  };

  useEffect(() => { loadData(); }, []);

  const openModal = (venue = null) => {
    setImageFile(null);
    setSeatMapFile(null);
    if (venue) {
      setIsEditMode(true);
      setCurrentVenueId(venue.id);
      setFormData({
        name: venue.name || '',
        address: venue.address || '',
        city: venue.city || '',
        phone: venue.phone || '',
        totalCapacity: venue.totalCapacity || 0,
        imageUrl: venue.imageUrl || '',
        description: venue.description || ''
      });
    } else {
      setIsEditMode(false);
      setCurrentVenueId(null);
      setFormData({
        name: '',
        address: '',
        city: '',
        phone: '',
        totalCapacity: 0,
        imageUrl: '',
        description: ''
      });
    }
    setIsModalOpen(true);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting) return;
    setSubmitting(true);
    try {
      let venueId = currentVenueId;
      if (isEditMode) {
        await venueApi.update(venueId, formData);
      } else {
        const { data } = await venueApi.create(formData);
        venueId = data.id;
        setCurrentVenueId(venueId);
        setIsEditMode(true);
      }
      if (imageFile) {
        const { data } = await uploadApi.venueImage(venueId, imageFile);
        setFormData(previous => ({ ...previous, imageUrl: data.url }));
        setImageFile(null);
        imageInput.current.value = '';
      }
      if (seatMapFile) {
        await uploadApi.venueSeatMap(venueId, seatMapFile);
        setSeatMapFile(null);
        seatMapInput.current.value = '';
      }
      toast.success(isEditMode ? 'Cập nhật địa điểm thành công' : 'Thêm địa điểm thành công');
      setIsModalOpen(false);
    } catch (err) {
      toast.error(err.response?.data?.message || 'Có lỗi xảy ra');
    } finally {
      setSubmitting(false);
      loadData();
    }
  };

  return (
    <>
      <div className="admin-header" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h1>📍 Quản lý địa điểm</h1>
        <button className="btn btn-primary" onClick={() => openModal()}>+ Thêm địa điểm</button>
      </div>

      {loading ? <div className="spinner" /> : (
        <ScrollableTable label="Địa điểm">
          <table className="data-table">
            <thead>
              <tr>
                <th>ID</th><th>Tên</th><th>Địa chỉ</th><th>Thành phố</th><th>Sức chứa</th><th>Trạng thái</th><th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {venues.map(v => (
                <tr key={v.id}>
                  <td>{v.id}</td>
                  <td style={{ fontWeight: 600 }}>{v.name}</td>
                  <td style={{ color: 'var(--text-muted)' }}>{v.address}</td>
                  <td>{v.city}</td>
                  <td>{v.totalCapacity}</td>
                  <td>
                    <span className="badge" style={{ background: v.isActive ? 'var(--success)' : 'var(--danger)', color: 'white' }}>
                      {v.isActive ? 'Hoạt động' : 'Đã khóa'}
                    </span>
                  </td>
                  <td>
                    <div className="actions" style={{ display: 'flex', gap: '8px' }}>
                      <button className="btn btn-sm" style={{ background: '#0984e3', color: '#fff'}} onClick={() => openModal(v)}>Sửa</button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </ScrollableTable>
      )}

      {isModalOpen && (
          <AdminDialog titleId="admin-dialog-heading" maxWidth={600}
            onDismiss={() => { if (!submitting) setIsModalOpen(false); }}>
            <div className="admin-dialog-header" style={{ borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', position: 'sticky', top: 0, background: 'var(--bg-card)', zIndex: 10 }}>
              <h2 id="admin-dialog-heading" style={{ margin: 0, fontSize: '1.25rem', fontWeight: 600 }}>{isEditMode ? 'Sửa địa điểm' : 'Thêm địa điểm mới'}</h2>
              <button disabled={submitting} style={{ background: 'var(--bg-lighter)', border: 'none', color: 'var(--text-secondary)', fontSize: '1.2rem', cursor: 'pointer', width: '32px', height: '32px', borderRadius: '50%', display: 'flex', alignItems: 'center', justifyContent: 'center' }} onClick={() => setIsModalOpen(false)} aria-label="Đóng hộp thoại">&times;</button>
            </div>
            
            <form className="admin-dialog-body" onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
              <div className="form-group">
                <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Tên địa điểm</label>
                <input type="text" value={formData.name} onChange={e => setFormData({...formData, name: e.target.value})} required className="form-control" style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
              </div>

              <div className="form-group">
                <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Địa chỉ (Số nhà, Phường...)</label>
                <input type="text" value={formData.address} onChange={e => setFormData({...formData, address: e.target.value})} className="form-control" required style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
              </div>

              <div className="form-columns" style={{ gap: '16px' }}>
                <div className="form-group">
                  <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Thành phố / Tỉnh</label>
                  <input type="text" value={formData.city} onChange={e => setFormData({...formData, city: e.target.value})} required maxLength={100} className="form-control" style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
                </div>
                <div className="form-group">
                  <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Sức chứa (Người)</label>
                  <input type="number" value={formData.totalCapacity} onChange={e => setFormData({...formData, totalCapacity: Number(e.target.value)})} min="1" className="form-control" required style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
                </div>
              </div>

              <div className="form-columns" style={{ gap: '16px' }}>
                <div className="form-group">
                  <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Số điện thoại (Tuỳ chọn)</label>
                  <input type="text" value={formData.phone} onChange={e => setFormData({...formData, phone: e.target.value})} className="form-control" style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
                </div>
                <div className="form-group">
                  <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Link Ảnh đại diện tòa nhà</label>
                  <input type="url" value={formData.imageUrl} onChange={e => setFormData({...formData, imageUrl: e.target.value})} className="form-control" style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
                </div>
              </div>

              <div className="form-group">
                <label htmlFor="venue-image-file">Tải ảnh địa điểm</label>
                <input ref={imageInput} id="venue-image-file" className="form-input" type="file" accept="image/jpeg,image/png,image/webp,image/gif" disabled={submitting} onChange={e => setImageFile(e.target.files[0] ?? null)} />
              </div>

              <div className="form-group">
                <label htmlFor="venue-seat-map-file">Tải ảnh sơ đồ chỗ ngồi</label>
                <input ref={seatMapInput} id="venue-seat-map-file" className="form-input" type="file" accept="image/jpeg,image/png,image/webp,image/gif" disabled={submitting} onChange={e => setSeatMapFile(e.target.files[0] ?? null)} />
              </div>

              <div className="form-group">
                <label style={{ display: 'block', marginBottom: '8px', fontSize: '0.9rem', color: 'var(--text-secondary)' }}>Mô tả thêm</label>
                <textarea rows="3" value={formData.description} onChange={e => setFormData({...formData, description: e.target.value})} className="form-control" style={{ width: '100%', padding: '10px 14px', borderRadius: '8px', border: '1px solid var(--border)', background: 'var(--bg-lighter)', color: 'white' }} />
              </div>

              <div className="admin-inline-actions admin-dialog-actions" style={{ paddingTop: 16, borderTop: '1px solid var(--border)' }}>
                <button type="button" className="btn btn-secondary" disabled={submitting} style={{ padding: '10px 20px', background: 'var(--bg-lighter)', borderRadius: '8px', border: 'none', color: '#fff', cursor: 'pointer' }} onClick={() => setIsModalOpen(false)}>Hủy</button>
                <button type="submit" className="btn btn-primary" disabled={submitting} style={{ padding: '10px 24px', background: 'var(--primary)', borderRadius: '8px', border: 'none', color: '#fff', cursor: 'pointer', fontWeight: 600 }}>{submitting ? 'Đang lưu…' : isEditMode ? 'Cập nhật' : 'Thêm địa điểm'}</button>
              </div>
            </form>
          </AdminDialog>
      )}
    </>
  );
}
