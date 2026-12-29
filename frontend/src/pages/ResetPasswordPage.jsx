import { useState, useEffect } from 'react';
import { useLocation, useNavigate, Link } from 'react-router-dom';
import { authApi } from '../services/api';
import { passwordHelp, validOtp, validPassword } from '../utils/accountInput';
import { FiAlertCircle, FiArrowLeft, FiCheckCircle, FiLock } from 'react-icons/fi';

export default function ResetPasswordPage() {
  const [otpCode, setOtpCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const location = useLocation();
  const navigate = useNavigate();

  const email = location.state?.email || '';

  useEffect(() => {
    if (!email) {
      navigate('/login');
    }
  }, [email, navigate]);

  useEffect(() => {
    if (!success) return;
    const timeout = setTimeout(() => navigate('/login'), 2500);
    return () => clearTimeout(timeout);
  }, [success, navigate]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!validOtp(otpCode)) return setError('Mã OTP phải gồm 6 chữ số');
    if (!validPassword(newPassword)) return setError(passwordHelp);
    setError('');
    setLoading(true);

    try {
      const { data } = await authApi.resetPassword({ email, otpCode, newPassword });
      setSuccess(data.message || 'Đặt lại mật khẩu thành công. Đang chuyển hướng...');
    } catch (err) {
      setError(err.response?.data?.message || 'Chưa đặt lại được mật khẩu. Bạn hãy thử lại.');
    } finally {
      setLoading(false);
    }
  };

  if (!email) return null;

  return (
    <main className="auth-page password-recovery">
      <section className="auth-card password-recovery-card" aria-labelledby="reset-password-title">
        <header className="password-recovery-header">
          <span className="password-recovery-icon"><FiLock aria-hidden="true" /></span>
          <h1 id="reset-password-title">Đặt lại mật khẩu</h1>
          <p>Nhập mã OTP đã gửi đến <strong>{email}</strong> và chọn mật khẩu mới.</p>
        </header>

        {error && (
          <div className="password-recovery-notice" role="alert">
            <FiAlertCircle aria-hidden="true" />
            <span>{error}</span>
          </div>
        )}

        {success && (
          <div className="password-recovery-notice password-recovery-success" role="status">
            <FiCheckCircle aria-hidden="true" />
            <span>{success}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} aria-busy={loading}>
          <div className="form-group">
            <label htmlFor="recovery-otp">Mã OTP</label>
            <input
              id="recovery-otp"
              name="otpCode"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              value={otpCode}
              onChange={(e) => setOtpCode(e.target.value)}
              className="form-input password-recovery-otp"
              placeholder="Nhập 6 chữ số"
              maxLength={6}
              required
            />
          </div>

          <div className="form-group">
            <label htmlFor="recovery-password">Mật khẩu mới</label>
            <input
              id="recovery-password"
              name="newPassword"
              type="password"
              autoComplete="new-password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              className="form-input"
              placeholder="Ít nhất 8 ký tự"
              minLength={8}
              required
            />
          </div>

          <button
            type="submit"
            disabled={loading || Boolean(success) || !validOtp(otpCode) || newPassword.length < 8}
            className="btn btn-primary"
          >
            {loading ? 'Đang cập nhật…' : 'Đổi mật khẩu'}
          </button>
        </form>
        <footer className="auth-footer password-recovery-footer">
          <Link to="/forgot-password">
            <FiArrowLeft aria-hidden="true" /> Quay lại bước gửi mã
          </Link>
        </footer>
      </section>
    </main>
  );
}
