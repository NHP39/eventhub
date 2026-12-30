# EventHub | Chạy thử trên Windows 10/11

## Khởi động

1. Cài JDK 21 trở lên, Maven 3.9 và Node.js 24 LTS kèm npm.
2. Chuẩn bị `backend/.env` theo `backend/.env.example`. Điền thông tin PostgreSQL, khóa JWT và tài khoản gửi thư SMTP. Với PostgreSQL Render, URL JDBC dùng máy chủ bên ngoài và `?sslmode=require`.
3. Mở PowerShell từ thư mục dự án, build và chạy backend.

   ```powershell
   Set-Location backend
   mvn clean package
   if ($LASTEXITCODE -eq 0) {
     java -jar target/event-booking-backend-1.0.0.jar '--server.address=127.0.0.1' '--server.port=8081' '--eventhub.web.port=5174' '--spring.jpa.hibernate.ddl-auto=validate' '--zalopay.redirect-url=http://localhost:5174/payment-result?provider=zalopay'
   }
   ```

4. Mở PowerShell thứ hai từ thư mục dự án và chạy frontend.

   ```powershell
   Set-Location frontend
   npm ci
   $env:EVENTHUB_API_PORT='8081'
   npm run dev -- --host 127.0.0.1 --port 5174 --strictPort
   ```

5. Mở [EventHub](http://localhost:5174/) và kiểm tra [API sự kiện](http://127.0.0.1:8081/api/events). Thư OTP gửi qua Gmail SMTP tới địa chỉ của người dùng. Dùng `Ctrl+C` trong mỗi cửa sổ để dừng.

## Tài khoản mẫu

Mật khẩu **EventHub@123** áp dụng cho tài khoản được tạo từ seed. Tài khoản có sẵn trên Render giữ mật khẩu hiện tại.

| Vai trò | Email | Gợi ý kiểm thử |
|---|---|---|
| Khách hàng | user01@test.com | Tìm sự kiện, hỏi chatbot, yêu thích, đặt vé |
| Nhà tổ chức | manager@test.com | Quản lý sự kiện, hạng vé, ảnh |
| Quản trị viên | admin@test.com | Quản trị tài khoản và sự kiện |

Dữ liệu mẫu gồm 20 sự kiện có ngày cố định. Danh sách đang bán thay đổi theo thời điểm. Nếu hết lịch, hãy tạo sự kiện mới với ngày trong tương lai. Giá vé và đơn hàng chỉ để minh họa.

## Tích hợp tùy chọn

Muốn đổi cấu hình, cập nhật `backend/.env` rồi khởi động lại backend. Giữ thông tin kết nối và khóa trong cấu hình backend.

- Gmail SMTP dùng `MAIL_USERNAME` và `MAIL_PASSWORD` của tài khoản gửi. Khi cần kiểm tra kết nối SMTP lúc khởi động, thêm `--spring.mail.test-connection=true` vào lệnh Java.
- Ảnh mẫu tải từ Cloudinary qua Internet, phụ thuộc vào tài nguyên còn công khai. Ảnh mới mặc định lưu tại backend/uploads khi chưa có khóa. Muốn tải lên Cloudinary, điền CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, CLOUDINARY_API_SECRET của cùng môi trường với quyền tạo ảnh trong eventhub, đặt IMAGE_STORAGE=cloudinary.
- Chatbot tra cứu dữ liệu và hỗ trợ cơ bản khi không có khóa. Điền GEMINI_API_KEY để dùng Gemini. Có thể đặt GEMINI_MODEL theo model tài khoản hỗ trợ.
- ZaloPay chỉ kết nối Sandbox. Cần ZALOPAY_APP_ID, ZALOPAY_KEY1 và ZALOPAY_KEY2 của cùng ứng dụng thử nghiệm để tạo giao dịch. Không dùng thông tin thật. Để nhận callback, cấu hình ZALOPAY_CALLBACK_URL là địa chỉ HTTPS công khai trỏ tới /api/payment/zalopay-callback của backend này. Chỉ chuyển tiếp đường dẫn callback. Nếu bỏ trống, callback không tới máy, ứng dụng kiểm tra trạng thái khi quay về trang kết quả. Dùng localhost khi mở web để giữ phiên đăng nhập.

## Deploy lên Azure và Vercel

### Backend trên Azure App Service

1. Chọn **Linux**, **Java 21** và **Java SE** cho App Service. Bật **HTTPS Only** và để phần CORS của App Service trống. Sao chép **Default domain** từ Azure để thay các URL ví dụ bên dưới bằng địa chỉ thực tế.
2. Trong **Environment variables → App settings**, đặt các biến sau trước khi tải JAR. Giá trị bảo mật chỉ điền trên Azure. Dùng máy chủ Render bên ngoài trong URL JDBC và thêm `?sslmode=require`.

   | Biến | Giá trị |
   | --- | --- |
   | `SPRING_PROFILES_ACTIVE` | `azure` |
   | `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<render-external-host>:5432/dbeventhub?sslmode=require` |
   | `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET` | Giá trị riêng của backend |
   | `MAIL_USERNAME`, `MAIL_PASSWORD` | Tài khoản gửi và mật khẩu ứng dụng Gmail |
   | `IMAGE_STORAGE` | `cloudinary` |
   | `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | Cấu hình Cloudinary |
   | `GEMINI_API_KEY`, `GEMINI_MODEL` | Khóa Gemini, model nếu cần ghi đè mặc định |
   | `ZALOPAY_APP_ID`, `ZALOPAY_KEY1`, `ZALOPAY_KEY2` | Cấu hình cùng ứng dụng ZaloPay Sandbox |
   | `ZALOPAY_CALLBACK_URL` | `https://<azure-app>.azurewebsites.net/api/payment/zalopay-callback` |
   | `ZALOPAY_REDIRECT_URL` | `https://<vercel-app>.vercel.app/payment-result?provider=zalopay` |

3. Chạy `mvn clean package` trong `backend/`. Tải `backend/target/event-booking-backend-1.0.0.jar` lên App Service. Có thể dùng Azure CLI từ thư mục gốc dự án.

   ```powershell
   az webapp deploy --resource-group "<resource-group>" --name "<azure-app>" --src-path backend/target/event-booking-backend-1.0.0.jar --type jar
   ```

4. Kiểm tra `https://<azure-app>.azurewebsites.net/api/events?size=1` trả JSON. Profile `azure` tắt bộ lọc CORS của Spring và kiểm tra schema bằng Flyway và Hibernate. Khi cập nhật từ V7, lần khởi động đầu tiên áp dụng migration V8 cho bảng kê hoa hồng và quyết toán. Các đơn cũ chưa có bảng kê được đánh dấu để đối soát. Seed chỉ dùng trong môi trường dữ liệu mẫu.

### Frontend trên Vercel

1. Import repo và đặt **Root Directory** là `frontend`, framework **Vite**, Node.js **24.x**. Cấu hình trong repo dùng thư mục đầu ra `dist`.
2. Đặt `EVENTHUB_BACKEND_ORIGIN=https://<azure-app>.azurewebsites.net` cho môi trường cần deploy. Giữ `VITE_API_BASE_URL` trống hoặc đặt `/api`. Vercel chuyển tiếp `/api/*` sang Azure và phục vụ `index.html` cho các route của React.
   Có thể đặt `VITE_SUPPORT_EMAIL` và `VITE_SUPPORT_PHONE` để hiển thị email và số điện thoại công khai ở chân trang.
3. Khi có URL Vercel chính thức, đối chiếu lại `ZALOPAY_REDIRECT_URL` trên Azure. Mở `/api/events?size=1` trên domain Vercel để kiểm tra proxy rồi tải lại trực tiếp `/login`. Kiểm tra tiếp đăng nhập, lịch sử đơn, OTP, tải ảnh, chatbot, thanh toán Sandbox và check-in bằng camera qua HTTPS.

Tài liệu nền tảng [Azure App Service cho Java](https://learn.microsoft.com/en-us/azure/app-service/configure-language-java-deploy-run) và [Vercel external rewrites](https://vercel.com/docs/routing/rewrites#rewrites-to-external-origins).

## Cấu trúc và xử lý lỗi

- Flyway chạy các migration trong `backend/src/main/resources/db/migration/` khi backend khởi động. V1 khởi tạo database trống. Flyway chỉ áp dụng các phiên bản còn thiếu trên database hiện có. Hibernate kiểm tra cấu trúc sau khi Flyway hoàn tất.
- Seed riêng `database/eventhub-data.postgresql.sql` yêu cầu Flyway V7 và chỉ được nạp thủ công vào database dành cho dữ liệu mẫu. Giữ file này ngoài GitHub. Khi nâng cấp database Render đã có dữ liệu, sao lưu trước khi khởi động backend mới.
- Nếu đổi cổng frontend hoặc backend, cập nhật cùng lúc tham số `--server.port`, `--eventhub.web.port`, `EVENTHUB_API_PORT` và URL quay lại sau thanh toán tương ứng.
- Sau khi sửa Java, dừng backend và chạy lại bước build backend để cập nhật JAR trong `backend/target/`.
- Kiểm thử frontend sau khi đã cài thư viện trong lần khởi động đầu.
  ~~~bat
  cd frontend
  node --test tests/*.test.mjs
  npm run build
  ~~~
- Đây là bản phát triển cục bộ. Chỉ chuyển tiếp ZIP gốc sạch. Không gửi thư mục đã chạy chứa .runtime, backend/.env, ảnh mới, nhật ký hoặc node_modules.
