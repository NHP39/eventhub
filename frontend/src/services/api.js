import axios from 'axios';

const API_BASE_URL = import.meta.env?.VITE_API_BASE_URL || '/api';

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: { 'Content-Type': 'application/json' },
});

// Attach JWT token to every request
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

// Handle 401 responses by clearing token
api.interceptors.response.use(
  (res) => res,
  (err) => {
    if (err.response?.status === 401 && localStorage.getItem('token')) {
      localStorage.removeItem('token');
      localStorage.removeItem('user');
      if (!err.config?.skipAuthRedirect && !window.location.pathname.includes('/login')) {
        window.location.href = '/login';
      }
    }
    return Promise.reject(err);
  }
);

// ── Auth ───────────────────────────────────────
export const authApi = {
  login: (data) => api.post('/auth/login', data),
  register: (data) => api.post('/auth/register', data),
  verifyEmail: (data) => api.post('/auth/verify-email', data),
  resendOtp: (data) => api.post('/auth/resend-otp', data),
  forgotPassword: (data) => api.post('/auth/forgot-password', data),
  resetPassword: (data) => api.post('/auth/reset-password', data),
};

// ── Events ─────────────────────────────────────
export const eventApi = {
  getPublished: (params) => api.get('/events', { params }),
  getAllPublic: (params) => api.get('/events/all', { params }),
  getFeatured: () => api.get('/events/featured'),
  getSearchSuggestions: () => api.get('/events/search-suggestions'),
  getById: (id) => api.get(`/events/${id}`),
  create: (data) => api.post('/events', data),
  update: (id, data) => api.put(`/events/${id}`, data),
  updateStatus: (id, status) => api.patch(`/events/${id}/status`, null, { params: { status } }),
  delete: (id) => api.delete(`/events/${id}`),
  getAll: (params) => api.get('/events/admin/all', { params }),
  getStats: (id) => api.get(`/events/${id}/stats`),
};

// ── Favorite Events ────────────────────────────
export const favoriteApi = {
  getAll: () => api.get('/favorites'),
  getStatus: (eventId) => api.get(`/favorites/${eventId}/status`),
  add: (eventId) => api.post(`/favorites/${eventId}`),
  remove: (eventId) => api.delete(`/favorites/${eventId}`),
};

// ── Venues ─────────────────────────────────────
export const venueApi = {
  getAll: () => api.get('/venues'),
  getById: (id) => api.get(`/venues/${id}`),
  create: (data) => api.post('/venues', data),
  update: (id, data) => api.put(`/venues/${id}`, data),
  delete: (id) => api.delete(`/venues/${id}`),
};

// ── Zones ──────────────────────────────────────
export const zoneApi = {
  getByVenue: (venueId) => api.get(`/zones/venue/${venueId}`),
  create: (data) => api.post('/zones', data),
  update: (id, data) => api.put(`/zones/${id}`, data),
  delete: (id) => api.delete(`/zones/${id}`),
};

// ── Ticket Categories ──────────────────────────
export const ticketApi = {
  getByEvent: (eventId) => api.get(`/ticket-categories/event/${eventId}`),
  create: (data) => api.post('/ticket-categories', data),
  update: (id, data) => api.put(`/ticket-categories/${id}`, data),
  delete: (id) => api.delete(`/ticket-categories/${id}`),
};

// ── Bookings ───────────────────────────────────
export const bookingApi = {
  create: (data) => api.post('/bookings', data),
  getById: (id) => api.get(`/bookings/${id}`),
  getMy: (params) => api.get('/bookings/my', { params }),
  cancel: (id) => api.patch(`/bookings/${id}/cancel`),
  getQrCode: (id) => api.get(`/bookings/${id}/qrcode`),
  getQrImage: (id, ticketIndex) => api.get(`/bookings/${id}/qrcode-image/${ticketIndex}`, { responseType: 'blob' }),
  getAll: (params) => api.get('/bookings/admin/all', { params }),
};

// ── Payments ───────────────────────────────────
export const paymentApi = {
  process: (data) => api.post('/payment', data),
  getByBooking: (bookingId) => api.get(`/payment/booking/${bookingId}`),
  createZaloPayOrder: (bookingId) => api.post('/payment/create-zalopay-order', { bookingId }),
  verifyZaloPayReturn: (params) => api.get('/payment/zalopay-return', { params }),
  getResultByBookingId: (bookingId) => api.get('/payment/result', { params: { bookingId } }),
};

// ── Users ──────────────────────────────────────
export const userApi = {
  getMe: (config) => api.get('/users/me', config),
  updateProfile: (data) => api.put('/users/me', data),
  getAll: (params) => api.get('/admin/users', { params }),
  getById: (id) => api.get(`/admin/users/${id}`),
  changeRole: (id, role) => api.patch(`/admin/users/${id}/role`, null, { params: { role } }),
  toggleStatus: (id, active) => api.patch(`/admin/users/${id}/toggle-status`, null, { params: { active } }),
  delete: (id) => api.delete(`/admin/users/${id}`),
};

// ── Organizer Registration ─────────────────────
export const organizerApi = {
  register: (data) => api.post('/users/register-organizer', data),
  getMyStatus: () => api.get('/users/organizer-status'),
  getRequests: (params) => api.get('/admin/organizer-requests', { params }),
  getPendingCount: () => api.get('/admin/organizer-requests/pending-count'),
  approve: (id) => api.patch(`/admin/organizer-requests/${id}/approve`),
  reject: (id, note) => api.patch(`/admin/organizer-requests/${id}/reject`, null, { params: { note } }),
};

// ── Dashboard ──────────────────────────────────
export const dashboardApi = {
  getStats: () => api.get('/dashboard'),
};

// ── File Uploads ───────────────────────────────
const uploadFile = (url, file) => {
  const formData = new FormData();
  formData.append('file', file);
  return api.post(url, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
};

export const uploadApi = {
  eventBanner: (eventId, file) => uploadFile(`/upload/events/${eventId}/banner`, file),
  eventThumbnail: (eventId, file) => uploadFile(`/upload/events/${eventId}/thumbnail`, file),
  eventMap: (eventId, file) => uploadFile(`/upload/events/${eventId}/map`, file),
  eventImage: (eventId, file) => uploadFile(`/upload/events/${eventId}/image`, file),
  eventOrganizerLogo: (eventId, file) => uploadFile(`/upload/events/${eventId}/organizer-logo`, file),
  venueImage: (venueId, file) => uploadFile(`/upload/venues/${venueId}/image`, file),
  venueSeatMap: (venueId, file) => uploadFile(`/upload/venues/${venueId}/seat-map`, file),
  userAvatar: (file) => uploadFile('/upload/users/avatar', file),
};

export const checkInApi = {
  events: () => api.get('/checkin/events'),
  verify: (eventId, token) => api.post(`/checkin/events/${eventId}`, { token }),
};

export async function getAllPages(request, params = {}) {
  const rows = [];
  let page = 0;
  let last = false;
  while (!last) {
    const { data } = await request({ ...params, page, size: 100 });
    rows.push(...data.content);
    page += 1;
    last = data.last === true || page >= data.totalPages || data.content.length === 0;
  }
  return rows;
}

export default api;
