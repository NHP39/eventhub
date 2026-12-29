import { useState } from 'react';
import { HiOutlineEye, HiOutlineEyeOff } from 'react-icons/hi';

export default function PasswordInput({ id, ...props }) {
  const [visible, setVisible] = useState(false);
  const label = visible ? 'Ẩn mật khẩu' : 'Hiện mật khẩu';
  const Icon = visible ? HiOutlineEyeOff : HiOutlineEye;

  return (
    <div className="password-input">
      <input {...props} id={id} className="form-input" type={visible ? 'text' : 'password'} />
      <button type="button" className="password-input-toggle" aria-label={label} title={label}
        aria-controls={id} onClick={() => setVisible(current => !current)}>
        <Icon size={21} aria-hidden="true" />
      </button>
    </div>
  );
}
