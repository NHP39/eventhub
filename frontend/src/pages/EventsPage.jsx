import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { eventApi, getAllPages } from '../services/api';
import EventCard from '../components/EventCard';
import { CATEGORY_LABELS } from '../utils/helpers';
import { filterAndSortEvents } from '../utils/eventFilters';

const PAGE_SIZE = 12;

export default function EventsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [events, setEvents] = useState([]);
  const [loadedKey, setLoadedKey] = useState(null);
  const [loadError, setLoadError] = useState('');
  const keyword = searchParams.get('keyword') || '';
  const category = searchParams.get('category') || '';
  const queryKey = JSON.stringify([category, keyword]);
  const loading = queryKey !== loadedKey;
  const page = Math.max(0, Number.parseInt(searchParams.get('page') || '0', 10) || 0);
  const filters = {
    fromDate: searchParams.get('fromDate') || '',
    toDate: searchParams.get('toDate') || '',
    minPrice: searchParams.get('minPrice') || '',
    maxPrice: searchParams.get('maxPrice') || '',
    availability: searchParams.get('availability') || '',
    sort: searchParams.get('sort') || 'dateAsc',
  };

  useEffect(() => {
    let active = true;
    const params = {};
    if (category) params.category = category;
    if (keyword) params.keyword = keyword;
    getAllPages(eventApi.getAllPublic, params)
      .then(rows => { if (active) { setEvents(rows); setLoadError(''); } })
      .catch(error => { if (active) { setEvents([]); setLoadError(error.response?.data?.message || 'Không tải được sự kiện'); } })
      .finally(() => { if (active) setLoadedKey(queryKey); });
    return () => { active = false; };
  }, [category, keyword, queryKey]);

  const priceFields = [filters.minPrice, filters.maxPrice].filter(Boolean).map(Number);
  const filterError = (filters.fromDate && filters.toDate && filters.fromDate > filters.toDate)
    ? 'Từ ngày phải trước hoặc bằng đến ngày.'
    : priceFields.some(price => !Number.isSafeInteger(price) || price < 0)
      || (priceFields.length === 2 && priceFields[0] > priceFields[1]) ? 'Khoảng giá vé không hợp lệ.' : '';
  const filteredEvents = filterError ? [] : filterAndSortEvents(events, filters);
  const totalPages = Math.ceil(filteredEvents.length / PAGE_SIZE);
  const safePage = totalPages === 0 ? 0 : Math.min(page, totalPages - 1);
  const visibleEvents = filteredEvents.slice(safePage * PAGE_SIZE, (safePage + 1) * PAGE_SIZE);

  const updateParam = (name, value) => {
    setSearchParams(previous => {
      const next = new URLSearchParams(previous);
      if (value) next.set(name, value); else next.delete(name);
      next.set('page', '0');
      return next;
    });
  };

  const clearAdvancedFilters = () => {
    setSearchParams(previous => {
      const next = new URLSearchParams(previous);
      ['fromDate', 'toDate', 'minPrice', 'maxPrice', 'availability', 'sort'].forEach(key => next.delete(key));
      next.set('page', '0');
      return next;
    });
  };

  return (
    <div className="container section fade-in">
      <h1 className="section-title">🎪 Tất cả sự kiện</h1>
      <p className="section-subtitle">
        {keyword ? `Kết quả tìm kiếm cho "${keyword}"` : 'Khám phá và tìm sự kiện phù hợp với bạn'}
      </p>

      <div className="event-category-pills">
        <button className={`btn btn-sm ${!category ? 'btn-primary' : 'btn-outline'}`}
          onClick={() => updateParam('category', '')}>Tất cả</button>
        {Object.entries(CATEGORY_LABELS).map(([key, label]) => (
          <button key={key} className={`btn btn-sm ${category === key ? 'btn-primary' : 'btn-outline'}`}
            onClick={() => updateParam('category', key)}>{label}</button>
        ))}
      </div>

      <div className="advanced-filter-panel">
        <div className="filter-field">
          <label htmlFor="event-from-date">Từ ngày</label>
          <input id="event-from-date" type="date" value={filters.fromDate}
            onChange={event => updateParam('fromDate', event.target.value)} />
        </div>
        <div className="filter-field">
          <label htmlFor="event-to-date">Đến ngày</label>
          <input id="event-to-date" type="date" value={filters.toDate}
            onChange={event => updateParam('toDate', event.target.value)} />
        </div>
        <div className="filter-field">
          <label htmlFor="event-min-price">Giá từ</label>
          <input id="event-min-price" type="number" min="0" step="1000" placeholder="0"
            value={filters.minPrice} onChange={event => updateParam('minPrice', event.target.value)} />
        </div>
        <div className="filter-field">
          <label htmlFor="event-max-price">Giá đến</label>
          <input id="event-max-price" type="number" min="0" step="1000" placeholder="Không giới hạn"
            value={filters.maxPrice} onChange={event => updateParam('maxPrice', event.target.value)} />
        </div>
        <div className="filter-field">
          <label htmlFor="event-availability">Tình trạng vé</label>
          <select id="event-availability" value={filters.availability}
            onChange={event => updateParam('availability', event.target.value)}>
            <option value="">Tất cả</option>
            <option value="available">Còn vé</option>
            <option value="soldout">Hết vé</option>
          </select>
        </div>
        <div className="filter-field">
          <label htmlFor="event-sort">Sắp xếp</label>
          <select id="event-sort" value={filters.sort}
            onChange={event => updateParam('sort', event.target.value)}>
            <option value="dateAsc">Ngày gần nhất</option>
            <option value="dateDesc">Ngày xa nhất</option>
            <option value="priceAsc">Giá thấp nhất</option>
            <option value="priceDesc">Giá cao nhất</option>
            <option value="titleAsc">Tên A–Z</option>
          </select>
        </div>
        <button type="button" className="btn btn-sm btn-outline filter-clear" onClick={clearAdvancedFilters}>
          Xóa bộ lọc
        </button>
      </div>

      <div className="filter-result-summary">Giá lọc là giá vé thấp nhất đang mở bán, chưa gồm phí dịch vụ.</div>
      {(loadError || filterError) && <p role="alert">{loadError || filterError}</p>}
      <div className="filter-result-summary">Tìm thấy <strong>{filteredEvents.length}</strong> sự kiện</div>

      {loading ? <div className="spinner" /> : (
        <>
          {visibleEvents.length > 0 ? (
            <div className="grid grid-3">{visibleEvents.map(event => <EventCard key={event.id} event={event} />)}</div>
          ) : (
            <div className="empty-state"><p>Không tìm thấy sự kiện nào phù hợp</p></div>
          )}

          {totalPages > 1 && (
            <div className="pagination">
              {Array.from({ length: totalPages }, (_, i) => (
                <button key={i} className={i === safePage ? 'active' : ''}
                  onClick={() => setSearchParams(previous => {
                    const next = new URLSearchParams(previous);
                    next.set('page', i.toString());
                    return next;
                  })}>{i + 1}</button>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
