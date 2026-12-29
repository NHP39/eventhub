import { useState } from 'react';
import { HiOutlinePhotograph } from 'react-icons/hi';

export default function EventArtwork({ sources, alt = '', className = '', ...props }) {
  const [failedSources, setFailedSources] = useState([]);
  const src = sources.find(url => typeof url === 'string' && url.trim()
    && url !== 'image_url' && !failedSources.includes(url));
  const classes = `event-artwork ${className}`;

  if (!src) {
    return (
      <span className={`${classes} event-artwork-placeholder`} role={alt ? 'img' : undefined}
        aria-label={alt || undefined} aria-hidden={alt ? undefined : true} {...props}>
        <HiOutlinePhotograph aria-hidden="true" />
      </span>
    );
  }

  return <img className={classes} src={src} alt={alt}
    onError={() => setFailedSources(previous => [...previous, src])} {...props} />;
}
