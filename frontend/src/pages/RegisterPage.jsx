import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import { passwordHelp, validName, validPassword, validPhone } from '../utils/accountInput';
import toast from 'react-hot-toast';
import PasswordInput from '../components/PasswordInput';

export default function RegisterPage() {
  const [form, setForm] = useState({ fullName: '', email: '', password: '', phone: '' });
  const [loading, setLoading] = useState(false);
  const { register } = useAuth();
  const navigate = useNavigate();

  const handleChange = (e) => setForm(prev => ({ ...prev, [e.target.name]: e.target.value }));

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!validName(form.fullName)) return toast.error('Họ tên phải từ 1 đến 100 ký tự');
    if (!validPhone(form.phone)) return toast.error('Số điện thoại Việt Nam không hợp lệ');
    if (!validPassword(form.password)) return toast.error(passwordHelp);
    setLoading(true);
    try {
      const data = await register(form);
      toast.success(data?.message || 'Đăng ký thành công! Vui lòng xác thực email.');
      navigate('/verify-email', { state: { email: data?.email || form.email.trim() } });
    } catch (err) {
      toast.error(err.response?.data?.message || 'Đăng ký thất bại');
    } finally { setLoading(false); }
  };

  return (
    <div className="auth-page">
      <div className="auth-card slide-up">
        <h1>🎫 Đăng ký</h1>
        <p>Tạo tài khoản để đặt vé sự kiện</p>
        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <label htmlFor="register-name">Họ và tên</label>
            <input id="register-name" className="form-input" name="fullName" autoComplete="name" required value={form.fullName} onChange={handleChange} placeholder="Nguyễn Văn A" />
          </div>
          <div className="form-group">
            <label htmlFor="register-email">Email</label>
            <input id="register-email" className="form-input" type="email" name="email" autoComplete="email" required value={form.email} onChange={handleChange} placeholder="your@email.com" />
          </div>
          <div className="form-group">
            <label htmlFor="register-phone">Số điện thoại</label>
            <input id="register-phone" className="form-input" type="tel" name="phone" autoComplete="tel" value={form.phone} onChange={handleChange} placeholder="0912345678" />
          </div>
          <div className="form-group">
            <label htmlFor="register-password">Mật khẩu</label>
            <PasswordInput id="register-password" name="password" required minLength={8} autoComplete="new-password"
              value={form.password} onChange={handleChange} placeholder="Ít nhất 8 ký tự" />
          </div>
          <button type="submit" className="btn btn-primary" disabled={loading}>
            {loading ? 'Đang đăng ký...' : 'Đăng ký'}
          </button>
        </form>
        <div className="auth-footer">
          Đã có tài khoản? <Link to="/login">Đăng nhập</Link>
        </div>
      </div>
    </div>
  );
}
