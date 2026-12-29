import { Link } from 'react-router-dom';

const supportEmail = import.meta.env.VITE_SUPPORT_EMAIL?.trim();
const supportPhone = import.meta.env.VITE_SUPPORT_PHONE?.trim();

export default function Footer() {
  return (
    <footer className="footer">
      <div className="container">
        <div className="footer-grid">
          <div className="footer-brand">
            <h3>🎫 <span>EventHub</span></h3>
            <p>Nền tảng đặt vé sự kiện hàng đầu Việt Nam. Khám phá và đặt vé cho hàng ngàn sự kiện hấp dẫn.</p>
          </div>
          <div className="footer-col">
            <h4>Sự kiện</h4>
            <Link to="/events?category=CONCERT">Hòa nhạc</Link>
            <Link to="/events?category=THEATER">Kịch</Link>
            <Link to="/events?category=FESTIVAL">Lễ hội</Link>
            <Link to="/events?category=CONFERENCE">Hội nghị</Link>
          </div>
          <div className="footer-col">
            <h4>Hỗ trợ</h4>
            <Link to="/help">Trung tâm trợ giúp</Link>
            <Link to="/privacy">Chính sách bảo mật</Link>
            <Link to="/terms">Điều khoản sử dụng</Link>
          </div>
          {(supportEmail || supportPhone) && (
            <div className="footer-col">
              <h4>Liên hệ</h4>
              {supportEmail && <a href={`mailto:${supportEmail}`}>{supportEmail}</a>}
              {supportPhone && <a href={`tel:${supportPhone.replace(/[^\d+]/g, '')}`}>{supportPhone}</a>}
            </div>
          )}
        </div>
        <div className="footer-bottom">
          © 2026 EventHub. All rights reserved.
        </div>
      </div>
    </footer>
  );
}
