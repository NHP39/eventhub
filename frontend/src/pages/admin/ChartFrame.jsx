import { cloneElement, useEffect, useRef, useState } from 'react';

export default function ChartFrame({ children, height }) {
  const frame = useRef(null);
  const [width, setWidth] = useState(0);

  useEffect(() => {
    const observer = new ResizeObserver(([entry]) => {
      setWidth(Math.floor(entry.contentRect.width));
    });
    observer.observe(frame.current);
    return () => observer.disconnect();
  }, []);

  return (
    <div ref={frame} style={{ width: '100%', minWidth: 0, height }}>
      {width > 0 && cloneElement(children, { width, height })}
    </div>
  );
}
