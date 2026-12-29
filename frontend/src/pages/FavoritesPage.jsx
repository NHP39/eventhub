import { useEffect, useState } from 'react';
import { HiHeart } from 'react-icons/hi';
import toast from 'react-hot-toast';
import EventCard from '../components/EventCard';
import { favoriteApi } from '../services/api';

export default function FavoritesPage() {
  const [events, setEvents] = useState([]);
  const [loading, setLoading] = useState(true);
  const [removingId, setRemovingId] = useState(null);

  useEffect(() => {
    favoriteApi.getAll()
      .then(res => setEvents(res.data || []))
      .catch(() => toast.error('Không thể tải danh sách yêu thích'))
      .finally(() => setLoading(false));
  }, []);

  const removeFavorite = async (eventId) => {
    setRemovingId(eventId);
    try {
      await favoriteApi.remove(eventId);
      setEvents(current => current.filter(event => event.id !== eventId));
      toast.success('Đã bỏ khỏi danh sách yêu thích');
    } catch (error) {
      toast.error(error.response?.data?.message || 'Không thể bỏ yêu thích');
    } finally {
      setRemovingId(null);
    }
  };

  return (
    <div className="container section fade-in">
      <h1 className="section-title"><HiHeart color="#e84393" /> Sự kiện yêu thích</h1>
      <p className="section-subtitle">Các sự kiện bạn đã lưu để xem lại sau</p>

      {loading ? <div className="spinner" /> : events.length > 0 ? (
        <div className="grid grid-3">
          {events.map(event => (
            <div key={event.id} className="favorite-card-wrapper">
              <EventCard event={event} />
              <button
                type="button"
                className="btn btn-outline favorite-remove-btn"
                disabled={removingId === event.id}
                onClick={() => removeFavorite(event.id)}
              >
                {removingId === event.id ? 'Đang xử lý...' : '♥ Bỏ yêu thích'}
              </button>
            </div>
          ))}
        </div>
      ) : (
        <div className="empty-state">
          <HiHeart size={48} color="var(--text-muted)" />
          <p>Bạn chưa lưu sự kiện yêu thích nào.</p>
          <small>Hãy mở một sự kiện và nhấn “Lưu yêu thích”.</small>
        </div>
      )}
    </div>
  );
}
