import { useState } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { authApi } from '../services/api';
import { FiAlertCircle, FiArrowLeft, FiArrowRight, FiMail } from 'react-icons/fi';

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);

    try {
      await authApi.forgotPassword({ email });
      navigate('/reset-password', { state: { email } });
    } catch (err) {
      setError(err.response?.data?.message || 'Chưa gửi được mã xác nhận. Bạn hãy thử lại.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="auth-page password-recovery">
      <section className="auth-card password-recovery-card" aria-labelledby="forgot-password-title">
        <header className="password-recovery-header">
          <span className="password-recovery-icon"><FiMail aria-hidden="true" /></span>
          <h1 id="forgot-password-title">Quên mật khẩu</h1>
          <p>Nhập email đã đăng ký để nhận mã OTP đặt lại mật khẩu.</p>
        </header>

        {error && (
          <div className="password-recovery-notice" role="alert">
            <FiAlertCircle aria-hidden="true" />
            <span>{error}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} aria-busy={loading}>
          <div className="form-group">
            <label htmlFor="recovery-email">Email</label>
            <input
              id="recovery-email"
              name="email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="form-input"
              placeholder="ban@example.com"
              required
            />
          </div>

          <button
            type="submit"
            disabled={loading || !email}
            className="btn btn-primary"
          >
            {loading ? 'Đang gửi mã…' : 'Gửi mã xác nhận'}
            {!loading && <FiArrowRight aria-hidden="true" />}
          </button>
        </form>

        <footer className="auth-footer password-recovery-footer">
          <Link to="/login">
            <FiArrowLeft aria-hidden="true" /> Quay lại đăng nhập
          </Link>
        </footer>
      </section>
    </main>
  );
}
