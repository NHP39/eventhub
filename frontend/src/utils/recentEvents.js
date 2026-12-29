const RECENT_EVENTS_KEY = 'eventhub_recent_events';
export const RECENT_EVENTS_LIMIT = 10;

const isValidEventId = (id) => (
  (typeof id === 'number' || (typeof id === 'string' && /^\d+$/.test(id.trim()))) &&
  Number.isSafeInteger(Number(id)) && Number(id) > 0
);

const normalizeEvent = (event) => ({
  id: event.id,
  title: event.title,
  shortDescription: event.shortDescription,
  category: event.category,
  thumbnailUrl: event.thumbnailUrl,
  bannerUrl: event.bannerUrl,
  startTime: event.startTime,
  endTime: event.endTime,
  status: event.status,
  isFeatured: event.isFeatured,
  isSoldOut: event.isSoldOut,
  onSale: event.onSale,
  saleStartTime: event.saleStartTime,
  saleEndTime: event.saleEndTime,
  minPrice: event.minPrice,
  venueName: event.venueName || event.venue?.name,
  venueCity: event.venueCity || event.venue?.city,
  viewedAt: new Date().toISOString(),
});

export const getRecentlyViewedEvents = () => {
  try {
    const value = JSON.parse(localStorage.getItem(RECENT_EVENTS_KEY) || '[]');
    return Array.isArray(value)
      ? value.filter(item => isValidEventId(item?.id)).slice(0, RECENT_EVENTS_LIMIT)
      : [];
  } catch {
    return [];
  }
};

export const refreshRecentlyViewedEvents = (events) => {
  const recent = getRecentlyViewedEvents();
  if (!recent.length) return recent;

  const current = new Map(events.map(event => [Number(event.id), event]));
  const refreshed = recent.flatMap(entry => {
    const event = current.get(Number(entry.id));
    return event ? [{ ...normalizeEvent(event), viewedAt: entry.viewedAt }] : [];
  });
  try {
    localStorage.setItem(RECENT_EVENTS_KEY, JSON.stringify(refreshed));
  } catch {
    // The refreshed entries can still be displayed when storage is unavailable.
  }
  return refreshed;
};

export const saveRecentlyViewedEvent = (event) => {
  if (!isValidEventId(event?.id)) return getRecentlyViewedEvents();

  const normalized = normalizeEvent(event);
  const next = [
    normalized,
    ...getRecentlyViewedEvents().filter(item => Number(item.id) !== Number(event.id)),
  ].slice(0, RECENT_EVENTS_LIMIT);

  try {
    localStorage.setItem(RECENT_EVENTS_KEY, JSON.stringify(next));
    window.dispatchEvent(new CustomEvent('recent-events-updated', { detail: next }));
  } catch {
    // The event detail page should remain usable when browser storage is unavailable.
  }
  return next;
};

export const clearRecentlyViewedEvents = () => {
  try {
    localStorage.removeItem(RECENT_EVENTS_KEY);
    window.dispatchEvent(new CustomEvent('recent-events-updated', { detail: [] }));
  } catch {
    // Ignore unavailable browser storage.
  }
};
