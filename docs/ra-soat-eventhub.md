# Rà soát EventHub

Bản rà soát dựa trên mã nguồn sau khi đồng bộ `4b2e848`. Trọng tâm là quyền của ban tổ chức, sự kiện, đặt vé, soát vé, hủy và quyết toán.

## Các luồng đã chỉnh

| Luồng | Kết quả mong đợi |
| --- | --- |
| Sự kiện | Ban tổ chức tạo bản nháp, cấu hình hạng vé rồi gửi duyệt. Chỉ quản trị viên có thể đánh dấu nổi bật. Đã xuất bản và đang mở bán là hai trạng thái khác nhau. |
| Tra cứu đơn | Tìm theo mã đơn hoặc tên sự kiện và lọc trạng thái trước khi phân trang. Ban tổ chức chỉ xem đơn của mình. |
| Soát vé | Đơn ba vé có một vé đã quét hiển thị “Đã vào một phần (1/3)”. Đơn cũ chỉ ghi nhận theo đơn không suy diễn số vé thực tế. |
| Hủy sự kiện | Sự kiện đã công khai hoặc đang diễn ra cần qua yêu cầu hủy của ban tổ chức. Không hủy khi đã có lượt soát vé. Quản trị viên phải ghi lý do từ chối. Sau khi duyệt vẫn phải xác nhận hủy. |
| Hoàn tiền | Tính dự kiến từ số tiền giao dịch thành công. Khi thực hiện hủy, hệ thống tính lại và chuyển các khoản đủ điều kiện sang chờ hoàn. Email không yêu cầu gửi thông tin ngân hàng. |
| Tổng quan | Biểu đồ bao gồm chờ thanh toán, đã xác nhận, đã hủy và hết hạn. Tổng thu trước hoàn không đồng nghĩa với phần ban tổ chức được nhận. |
| Quyết toán | Tách tổng quan và bảng kê từng sự kiện. Ẩn biểu mẫu khi đang xử lý, bị chặn hoặc số tiền đủ điều kiện bằng 0. Ghi nhận quyết toán tạo biên nhận thử nghiệm trong hệ thống. |
| Mua vé | Lịch cho phép chuyển giữa các tháng có sự kiện. Chọn ngày tham dự không làm thay đổi thời hạn mở bán. |

## Quy tắc lọc dữ liệu

- Trang chủ và danh sách sự kiện công khai ẩn sự kiện đã kết thúc. Ban tổ chức vẫn xem được các sự kiện này để thống kê và quyết toán.

- Trang chủ, danh sách công khai, sự kiện liên quan và danh sách của ban tổ chức lọc nhãn rõ ràng như `[TEST]`, `DEMO:`, `seed_` hoặc tên chỉ gồm một trong ba từ khóa. “Demo Day” và “Test Drive” vẫn hiển thị.
- Chỉ gom khi cùng tên sau chuẩn hóa, mã ban tổ chức, mã địa điểm, giờ bắt đầu, giờ kết thúc và trạng thái. Thiếu trường nhận diện thì giữ riêng. Ưu tiên bản còn mở bán. Các sự kiện khác ID có thể có hạng vé khác nhau nên cần xem từng ID trước khi kết luận trùng.
- Ban tổ chức có thể hiện lại toàn bộ trong danh sách sự kiện. Quản trị viên mặc định thấy tất cả. Vé đã mua, yêu thích, đơn, thanh toán và số liệu tổng hợp vẫn giữ nguyên nên số lượng ở tổng quan có thể cao hơn danh sách đã lọc.
- Gợi ý tìm kiếm giữ cửa sổ 7 ngày đã có, chuẩn hóa chữ hoa và khoảng trắng, bỏ từ trống và nhãn thử. Lượt lặp vẫn được tính để xếp hạng.
- [SQL xem trước](../backend/scripts/preview-data-quality.sql) chạy trong giao dịch chỉ đọc, ngoài Flyway. Kết quả đầu liệt kê các ID cần xem xét và số bản ghi liên quan. Kết quả sau tổng hợp lịch sử tìm kiếm. Mốc thời gian SQL giả định máy chủ ứng dụng ghi giờ Việt Nam. Cần đối chiếu múi giờ JVM khi so sánh với môi trường triển khai.

## SQL vận hành

Các tệp trong `backend/scripts` nằm ngoài Flyway. Không chạy lại khi triển khai. Tệp 01 xem trước dữ liệu cũ. Tệp 02 và 03 chỉ dùng để diễn tập trên bản sao, có lệnh ghi và kết thúc bằng `ROLLBACK`. Bộ mẫu đã được thêm một lần trên Render. Mã đơn và mã giao dịch bắt đầu bằng `EH-QT-261230-`. Các khoản mẫu được tính vào tổng doanh thu.

## Kiểm chứng và giới hạn

- Maven đã chạy 166 bài kiểm thử. Node đã chạy 48 bài. ESLint và bản dựng Vite đều đạt.
- Edge với API giả đã kiểm tra bộ lọc sự kiện, đơn quét một phần, tổng quan và chi tiết tài chính, hộp xác nhận hủy, lịch qua tháng và biểu mẫu hoàn tiền. Chưa thực hiện giao dịch thật.
- PostgreSQL nhúng đã chạy V1–V8, truy vấn gợi ý và SQL xem trước với dữ liệu giả. Trên Render, nhóm đã dọn các bản ghi thử cũ, bổ sung hoa hồng 5% cho 31 đơn và thêm 3 sự kiện hoàn thành để minh họa quyết toán. Đã kiểm tra trên Edge các trạng thái chưa gửi, chờ duyệt và đã quyết toán.
- Bộ kiểm thử hiện có cũng bao phủ một số tình huống tài khoản, phân quyền, thanh toán, yêu thích và chatbot. Chưa kiểm thử toàn bộ hành trình với dịch vụ ZaloPay, email hoặc Gemini đang triển khai.

## Điểm còn cần theo dõi

1. Khi xem chi tiết quyết toán, hệ thống chỉ tính trạng thái hiển thị. Nếu bảng kê đã thay đổi, yêu cầu cũ được hiển thị là hết hiệu lực. Lịch sử được cập nhật khi gửi yêu cầu hoặc xử lý quyết toán.
2. Bộ lọc sự kiện chạy trên danh sách đã tải về. Các API khác và chatbot vẫn có thể trả dữ liệu có nhãn thử. Khi dữ liệu tăng, nên thống nhất nhãn dữ liệu thử ở phía máy chủ và lọc trước khi phân trang.
3. Số tiền dự kiến hoàn ở thời điểm gửi yêu cầu có thể khác thời điểm thực hiện hủy nếu phát sinh giao dịch trong lúc chờ duyệt. Khi đối chiếu, dùng danh sách thanh toán sau khi hủy.
