import { useEffect, useId, useRef, useState } from 'react';

export default function ScrollableTable({ label, children }) {
  const region = useRef(null);
  const hintId = useId();
  const [scrollable, setScrollable] = useState(false);

  useEffect(() => {
    const container = region.current;
    const update = () => setScrollable(container.scrollWidth > container.clientWidth + 1);
    const observer = new ResizeObserver(update);
    observer.observe(container);
    observer.observe(container.querySelector('table'));
    update();
    return () => observer.disconnect();
  }, []);

  return (
    <div className="table-layout">
      {scrollable && <p id={hintId} className="table-scroll-hint">Cuộn ngang để xem đủ cột.</p>}
      <div ref={region} className="table-container" role="region" aria-label={label}
        tabIndex={scrollable ? 0 : undefined} aria-describedby={scrollable ? hintId : undefined}>
        {children}
      </div>
    </div>
  );
}
