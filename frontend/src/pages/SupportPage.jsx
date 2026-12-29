import { Link } from 'react-router-dom';

const topics = {
  help: {
    title: 'Trung tâm trợ giúp',
    sections: [
      ['Đặt vé', <>Đăng nhập, mở <Link to="/events">danh sách sự kiện</Link> rồi chọn ngày, hạng vé và số lượng. Kiểm tra tổng tiền và phí dịch vụ trước khi thanh toán đơn.</>],
      ['Thanh toán và vé điện tử', <>Đơn cần thanh toán giữ vé tối đa 15 phút và hết hạn sớm hơn nếu sự kiện bắt đầu trước. Hãy thanh toán trước thời hạn hiển thị trên đơn. Vào <Link to="/bookings">Vé của tôi</Link> để xem trạng thái, kiểm tra giao dịch ZaloPay hoặc mở mã QR của đơn đã xác nhận.</>],
      ['Tài khoản và đơn bị hủy', <>Dùng <Link to="/forgot-password">Quên mật khẩu</Link> để nhận mã xác minh qua email. Nếu sự kiện bị hủy, hãy kiểm tra email và trạng thái đơn để theo dõi việc hoàn tiền.</>],
    ],
  },
  privacy: {
    title: 'Chính sách bảo mật',
    sections: [
      ['Thông tin tài khoản và đặt vé', 'EventHub dùng thông tin tài khoản để xác minh email, quản lý hồ sơ, lưu đơn đặt vé và gửi thông báo liên quan đến đơn. Bạn có thể xem và cập nhật thông tin trong Hồ sơ.'],
      ['Trình duyệt và dịch vụ tích hợp', 'Lịch sử sự kiện đã xem được lưu trên trình duyệt. ZaloPay xử lý thanh toán. Nội dung hỏi trợ lý có thể được gửi đến Google để tạo phản hồi.'],
      ['Bảo vệ thông tin của bạn', 'Giữ kín mật khẩu, mã xác minh và mã QR vé. Tránh gửi thông tin cá nhân hoặc thông tin giao dịch vào trợ lý.'],
    ],
  },
  terms: {
    title: 'Điều khoản sử dụng',
    sections: [
      ['Đặt vé và thanh toán', 'Hãy kiểm tra lịch, địa điểm, hạng vé và tổng tiền trước khi đặt. Đơn chờ thanh toán giữ vé tối đa 15 phút và không quá giờ bắt đầu sự kiện. Hãy thanh toán trước thời hạn hiển thị trên đơn. Khi hết hạn, hệ thống giải phóng số vé đang giữ.'],
      ['Sử dụng vé', 'Vé hợp lệ được kiểm tra theo sự kiện và khung giờ check-in. Mỗi mã QR được sử dụng một lần. Các vé được ghi là mô phỏng chỉ dùng để trình diễn hệ thống.'],
      ['Hủy đơn và hoàn tiền', 'Bạn có thể hủy đơn đang chờ thanh toán trong Vé của tôi. Khi sự kiện bị hủy, EventHub xử lý hoàn tiền cho các đơn đủ điều kiện và hiển thị trạng thái trong đơn.'],
    ],
  },
};

export default function SupportPage({ topic }) {
  const { title, sections } = topics[topic];

  return (
    <article className="container section" style={{ maxWidth: 800 }}>
      <h1 style={{ marginBottom: 24 }}>{title}</h1>
      {sections.map(([heading, content]) => (
        <section className="card" key={heading} style={{ padding: 20, marginBottom: 16 }}>
          <h2 style={{ fontSize: '1.2rem', marginBottom: 8 }}>{heading}</h2>
          <p>{content}</p>
        </section>
      ))}
    </article>
  );
}
