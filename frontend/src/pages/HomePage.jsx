import { visibleEvents as cleanEvents } from '../utils/eventVisibility';
import { useState, useEffect, useRef } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { eventApi, getAllPages } from '../services/api';
import EventSlider from '../components/EventSlider';
import EventCard from '../components/EventCard';
import EventArtwork from '../components/EventArtwork';
import { formatCurrency, vietnamCalendarDate, parseVietnamTime } from '../utils/helpers';
import { hasEventEnded } from '../utils/eventFilters';
import useEventListTime from '../hooks/useEventListTime';
import { clearRecentlyViewedEvents, getRecentlyViewedEvents, refreshRecentlyViewedEvents } from '../utils/recentEvents';

export default function HomePage() {
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [featured, setFeatured] = useState([]);
  const [thisWeek, setThisWeek] = useState([]);
  const [thisMonth, setThisMonth] = useState([]);
  const [heroIndex, setHeroIndex] = useState(0);
  const [recentRows, setRecentlyViewed] = useState(getRecentlyViewedEvents);
  const recentlyViewed = cleanEvents(recentRows);
  const navigate = useNavigate();
  const heroRef = useRef(null);
  const trendingRef = useRef(null);
  const [isDragging, setIsDragging] = useState(false);
  const [dragStartX, setDragStartX] = useState(0);
  const [dragScrollLeft, setDragScrollLeft] = useState(0);
  const [wasDragged, setWasDragged] = useState(false);

  const now = useEventListTime();
  const visibleFeatured = featured.filter(event => !hasEventEnded(event, now));
  const visibleRecent = recentlyViewed.filter(event => !hasEventEnded(event, now));
  const featuredCount = visibleFeatured.length;
  const activeHeroIndex = featuredCount > 0 ? heroIndex % featuredCount : 0;

  const handleTrendingMouseDown = (e) => {
    setIsDragging(true);
    setWasDragged(false);
    setDragStartX(e.pageX - trendingRef.current.offsetLeft);
    setDragScrollLeft(trendingRef.current.scrollLeft);
  };
  const handleTrendingMouseMove = (e) => {
    if (!isDragging) return;
    e.preventDefault();
    const x = e.pageX - trendingRef.current.offsetLeft;
    const walk = (x - dragStartX) * 2;
    if (Math.abs(walk) > 5) setWasDragged(true);
    trendingRef.current.scrollLeft = dragScrollLeft - walk;
  };
  const handleTrendingMouseUp = () => setIsDragging(false);
  const handleTrendingMouseLeave = () => setIsDragging(false);

  useEffect(() => {
    const handleRecentUpdate = (event) => setRecentlyViewed(event.detail || getRecentlyViewedEvents());
    const handleStorage = () => setRecentlyViewed(getRecentlyViewedEvents());
    window.addEventListener('recent-events-updated', handleRecentUpdate);
    window.addEventListener('storage', handleStorage);

    let active = true;
    eventApi.getFeatured().then(({ data }) => {
      if (active) setFeatured(cleanEvents(data || []));
    }).catch(() => { });

    getAllPages(eventApi.getAllPublic).then(allEvents => {
      if (!active) return;
      setRecentlyViewed(refreshRecentlyViewedEvents(allEvents));
      const now = new Date();
      const weekAhead = now.getTime() + 7 * 86400000;
      const [year, month] = vietnamCalendarDate(now).split('-').map(Number);
      const nextMonth = Date.UTC(year, month, 1) - 7 * 3600000;
      const activeEvents = cleanEvents(allEvents)
        .filter(event => ['PUBLISHED', 'ONGOING'].includes(event.status) && !hasEventEnded(event, now))
        .sort((first, second) => new Date(first.startTime) - new Date(second.startTime));

      setThisWeek(activeEvents.filter(event => parseVietnamTime(event.startTime) <= weekAhead));
      setThisMonth(activeEvents.filter(event => parseVietnamTime(event.startTime) < nextMonth));
    }).catch(() => { if (active) setLoadError(true); }).finally(() => { if (active) setLoading(false); });
    return () => {
      active = false;
      window.removeEventListener('recent-events-updated', handleRecentUpdate);
      window.removeEventListener('storage', handleStorage);
    };
  }, []);

  const clearRecentEvents = () => {
    clearRecentlyViewedEvents();
    setRecentlyViewed([]);
  };

  // Auto-slide hero
  useEffect(() => {
    if (featuredCount < 2) return;
    const interval = setInterval(() => {
      if (heroRef.current?.matches(':hover, :focus-within') || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      setHeroIndex(prev => (prev + 1) % featuredCount);
    }, 5000);
    return () => clearInterval(interval);
  }, [featuredCount]);

  if (loadError) return (
    <div className="container section empty-state" role="alert">
      <p>Không thể tải danh sách sự kiện.</p>
      <button className="btn btn-outline" onClick={() => window.location.reload()}>Thử lại</button>
    </div>
  );
  if (loading) return <div className="container section"><div className="spinner" /></div>;

  return (
    <div className="fade-in" style={{ paddingBottom: '60px' }}>
      {/* Cinematic Hero Carousel */}
      {featuredCount > 0 && (
        <section className="hero-carousel fade-in" ref={heroRef} aria-label="Sự kiện bán chạy">
          {visibleFeatured.map((ev, idx) => (
            <div
              key={ev.id}
              className={`hero-slide ${idx === activeHeroIndex ? 'active' : ''}`}
              inert={idx !== activeHeroIndex}
            >
              <EventArtwork sources={[ev.bannerUrl, ev.thumbnailUrl, ev.imageUrl]} className="event-artwork-background" />
              <div className="hero-overlay">
                <div className="hero-content-new">
                  <span className="badge" style={{ background: 'var(--accent)', color: 'white', marginBottom: '16px' }}>VÉ BÁN CHẠY</span>
                  <h1>{ev.title}</h1>
                  <p style={{ display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                    {ev.shortDescription || ev.description || 'Sự kiện hấp dẫn đang mở bán vé. Nhanh tay đặt ngay hôm nay!'}
                  </p>
                  <div className="hero-actions">
                    <Link to={`/events/${ev.id}`} className="btn btn-primary btn-lg">Mua Vé Ngay</Link>
                    <span style={{ fontSize: '1.2rem', fontWeight: 800, color: 'var(--success)' }}>
                      {ev.minPrice == null ? 'Xem thông tin vé' : ev.minPrice === 0 ? 'Có vé miễn phí' : `Từ ${formatCurrency(ev.minPrice)}`}
                    </span>
                  </div>
                </div>
              </div>
            </div>
          ))}
          <div className="hero-nav">
            {visibleFeatured.map((_, idx) => (
              <button
                key={idx}
                className={`hero-dot ${idx === activeHeroIndex ? 'active' : ''}`}
                onClick={() => setHeroIndex(idx)}
                aria-label={`Xem sự kiện nổi bật ${idx + 1}`}
                aria-current={idx === activeHeroIndex ? 'true' : undefined}
              />
            ))}
          </div>
        </section>
      )}

      {/* Empty State Fallback */}
      {featuredCount === 0 && (
        <section className="container section" style={{ textAlign: 'center' }}>
          <h2>Chào mừng đến với hệ thống đặt vé</h2>
          <p className="text-muted" style={{ marginTop: '10px' }}>Hiện tại chưa có sự kiện nổi bật nào.</p>
        </section>
      )}

      {/* ═══ Trending Ranking ═══ */}
      {featuredCount > 0 && (
        <section className="trending-section fade-in">
          <div className="container">
            <div className="trending-header">
              <span className="fire-icon">🔥</span>
              <h2>Sự kiện xu hướng</h2>
            </div>
            <div
              className={`trending-scroll ${isDragging ? 'dragging' : ''}`}
              ref={trendingRef}
              onMouseDown={handleTrendingMouseDown}
              onMouseMove={handleTrendingMouseMove}
              onMouseUp={handleTrendingMouseUp}
              onMouseLeave={handleTrendingMouseLeave}
            >
              {visibleFeatured.slice(0, 10).map((ev, idx) => (
                <div
                  key={ev.id}
                  className="trending-card"
                  onClick={() => { if (!wasDragged) navigate(`/events/${ev.id}`); }}
                >
                  <span className="trending-rank">{idx + 1}</span>
                  <div className="trending-card-image">
                    <EventArtwork
                      sources={[ev.bannerUrl, ev.thumbnailUrl, ev.imageUrl]}
                      alt={ev.title}
                      draggable={false}
                    />
                    <div className="trending-card-overlay">
                      <div className="trending-card-title">{ev.title}</div>
                    </div>
                  </div>
                </div>
              ))}
              <div style={{ flex: '0 0 60px' }} />
            </div>
          </div>
        </section>
      )}

      {/* Horizontal Sliders */}
      <EventSlider
        events={visibleFeatured}
        title="Nổi Bật Nhất"
        subtitle="Những sự kiện được quan tâm nhiều nhất hiện tại"
      />

      {visibleRecent.length > 0 && (
        <section className="container section recent-events-section">
          <div className="recent-events-header">
            <h2 className="section-title">Đã xem gần đây</h2>
            <button type="button" className="btn btn-outline btn-sm" onClick={clearRecentEvents}>
              Xóa lịch sử
            </button>
          </div>
          <div className="grid grid-3">
            {visibleRecent.slice(0, 6).map(event => <EventCard key={event.id} event={event} />)}
          </div>
        </section>
      )}

      <EventSlider
        events={thisWeek.filter(event => !hasEventEnded(event, now))}
        title="Hot Trong Tuần"
        subtitle="Sắp diễn ra trong 7 ngày tới, đừng bỏ lỡ!"
      />

      <EventSlider
        events={thisMonth.filter(event => !hasEventEnded(event, now))}
        title="Tháng Này Có Gì Vui"
        subtitle="Khám phá các sự kiện bùng nổ trong tháng này"
      />
    </div>
  );
}
