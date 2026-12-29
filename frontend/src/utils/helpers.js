export const formatCurrency = (amount) => {
  return new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount);
};

export const vietnamCalendarDate = (instant) =>
  new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }).format(instant);

export const formatDate = (dateStr) => {
  if (!dateStr || !Number.isFinite(new Date(dateStr).getTime())) return '—';
  return new Date(dateStr).toLocaleDateString('vi-VN', {
    year: 'numeric', month: 'long', day: 'numeric',
  });
};

export const formatDateTime = (dateStr) => {
  if (!dateStr || !Number.isFinite(new Date(dateStr).getTime())) return '—';
  return new Date(dateStr).toLocaleString('vi-VN', {
    year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit',
  });
};

export const parseVietnamTime = (value) => {
  if (!value) return NaN;
  if (typeof value !== 'string') return new Date(value).getTime();
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return Date.parse(value + 'T00:00:00+07:00');
  return Date.parse(/(?:Z|[+-]\d{2}:?\d{2})$/i.test(value) ? value : `${value}+07:00`);
};

export const formatPaymentDeadline = (timestamp) => new Intl.DateTimeFormat('vi-VN', {
  dateStyle: 'short', timeStyle: 'medium', timeZone: 'Asia/Ho_Chi_Minh',
}).format(timestamp);

export const CATEGORY_LABELS = {
  CONCERT: 'Hòa nhạc', THEATER: 'Kịch', MUSICAL: 'Nhạc kịch',
  FESTIVAL: 'Lễ hội', CONFERENCE: 'Hội nghị', SPORTS: 'Thể thao',
  WORKSHOP: 'Workshop', OTHER: 'Khác',
};

export const CATEGORY_COLORS = {
  CONCERT: '#e74c3c', THEATER: '#9b59b6', MUSICAL: '#e91e63',
  FESTIVAL: '#f39c12', CONFERENCE: '#3498db', SPORTS: '#2ecc71',
  WORKSHOP: '#1abc9c', OTHER: '#95a5a6',
};

export const STATUS_LABELS = {
  DRAFT: 'Nháp', PENDING_REVIEW: 'Chờ duyệt', PUBLISHED: 'Đang bán', 
  CANCELLED: 'Đã hủy', COMPLETED: 'Hoàn thành', ONGOING: 'Đang diễn ra',
  PENDING: 'Chờ xử lý', CONFIRMED: 'Đã xác nhận', EXPIRED: 'Đã hết hạn',
  SUCCESS: 'Thành công', FAILED: 'Thất bại', REFUND_PENDING: 'Chờ hoàn tiền', REFUNDED: 'Đã hoàn tiền',
};

export const STATUS_COLORS = {
  DRAFT: '#95a5a6', PENDING_REVIEW: '#e67e22', PUBLISHED: '#27ae60', 
  CANCELLED: '#e74c3c', COMPLETED: '#3498db', ONGOING: '#2ecc71',
  PENDING: '#f39c12', CONFIRMED: '#27ae60', EXPIRED: '#64748b',
  SUCCESS: '#27ae60', FAILED: '#e74c3c', REFUND_PENDING: '#b45309', REFUNDED: '#8e44ad',
};

export const ROLE_LABELS = {
  ADMIN: 'Quản trị viên', MANAGER: 'Ban tổ chức', USER: 'Người dùng',
};

export const ROLE_COLORS = {
  ADMIN: '#e74c3c', MANAGER: '#2980b9', USER: '#95a5a6',
};
