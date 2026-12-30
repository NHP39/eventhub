const normalize = value => (value || '').trim().replace(/\s+/g, ' ').toLowerCase();
const testTag = /^(?:\[(?:test|demo|seed)\]|(?:test|demo|seed)(?::|_|$))/;

function rank(event) {
  if (event.isSoldOut) return 0;
  return event.onSale ? 2 : 1;
}

// Pick a representative only within the current list. Keep every order and event ID intact.
export function visibleEvents(events) {
  const groups = new Map();
  const visible = [];
  for (const event of events) {
    const title = normalize(event.title);
    if (testTag.test(title)) continue;
    const fields = [title, event.managerId, event.venueId, event.startTime, event.endTime, event.status];
    if (fields.some(value => !value)) {
      visible.push(event);
      continue;
    }
    const key = JSON.stringify(fields);
    if (!groups.has(key)) {
      groups.set(key, visible.length);
      visible.push(event);
    } else {
      const index = groups.get(key);
      if (rank(event) > rank(visible[index])) visible[index] = event;
    }
  }
  return visible;
}
