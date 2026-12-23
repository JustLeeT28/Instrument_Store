# Chuyển backend sang Northflank

## Triển khai tự động

Push lên `deploy/northflank` để Northflank build API. Workflow `Publish production branch` cập nhật `main` đến cùng commit để Vercel triển khai frontend. Hai dịch vụ triển khai độc lập.

Không push trực tiếp lên `main`. Nếu `main` có commit riêng, hợp nhất các thay đổi đó vào `deploy/northflank` rồi push lại. Workflow chỉ cho phép fast-forward. Có thể chạy lại từ GitHub Actions bằng cách chọn nhánh `deploy/northflank`.

## Chạy thử trong mạng riêng

1. Chọn Sandbox, tạo một Combined Service từ repository Instrument_Store với nhánh chứa cấu hình triển khai này. Chọn Dockerfile `/be/be-api/Dockerfile`, build context `/be/be-api` và cổng HTTP nội bộ 8080. Dùng một instance.
2. Nhập các biến trong `.env.example` vào Runtime Environment. Không lưu giá trị thật vào Git hay Docker build arguments. Giữ lại các giá trị tùy chỉnh trên Render như JWT_EXPIRES_IN nếu có.
3. Lấy thông tin Session pooler từ Supabase Connect. Dùng URL dạng `jdbc:postgresql://HOST:5432/postgres?sslmode=require&preferQueryMode=simple`. Đặt tên người dùng pooler và mật khẩu trong DB_USER và DB_PASS. Giữ nguyên JWT_SECRET. Dùng địa chỉ frontend thật cho FRONTEND_BASE_URL và CORS_ALLOWED_ORIGINS.
4. Giữ Hikari chỉ đọc, Flyway, email và tác vụ nền tắt theo mẫu. Kiểm tra log khởi động, gọi GET /courses từ trong container hoặc qua cổng riêng và kiểm tra GET /admin/revenue trả 401 khi chưa đăng nhập. Kiểm tra mức dùng RAM sau khi khởi động và khi có truy vấn.

## Chuyển lưu lượng

- Trước khi mở ghi, kiểm tra các biến PayOS, SMTP và email quản trị. Giữ nguyên schema khi chuyển host. Chỉ bật lại Flyway sau khi kiểm tra phiên bản migration.
- Đặt SPRING_DATASOURCE_HIKARI_READ_ONLY=false và triển khai lại. Mở cổng HTTP 8080 qua HTTPS của Northflank. Kiểm tra đăng nhập, CORS và danh sách khóa học từ tên miền frontend.
- Chuyển webhook PayOS sang đường dẫn `/payments/payos/webhook` trên host mới, đổi VITE_API_URL của frontend sang URL HTTPS mới không có dấu / cuối và build lại frontend. Kiểm tra các URL cũ còn được dùng ở ứng dụng khác.
- Sau khi chuyển hết lưu lượng, dừng Render rồi đặt STORE_SCHEDULING_ENABLED=true và STORE_MAIL_ENABLED=true trên host mới. Kiểm tra hàng đợi email và đối soát thanh toán. Giữ cấu hình Render để có thể quay lại.
- Nếu cần quay lại, tắt tác vụ nền trên host mới, khởi động Render, kiểm tra API rồi trả webhook và VITE_API_URL về địa chỉ cũ và build lại frontend.
