import { useEffect, useRef } from 'react';
import { createPortal } from 'react-dom';

export default function AdminDialog({ titleId, onDismiss, className = '', maxWidth, children }) {
  const dialogRef = useRef(null);
  const opener = useRef(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    opener.current ??= document.activeElement;
    dialog.showModal();
    return () => {
      dialog.close();
      if (!dialog.isConnected && opener.current?.isConnected) {
        opener.current.focus({ preventScroll: true });
      }
    };
  }, []);

  return createPortal(
    <dialog ref={dialogRef} className={`admin-dialog ${className}`} aria-labelledby={titleId}
      style={{ maxWidth }} onCancel={event => {
        event.preventDefault();
        onDismiss();
      }}>
      {children}
    </dialog>,
    document.body,
  );
}
