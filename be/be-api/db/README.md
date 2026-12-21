# Nâng cấp database InstrumentStore

Flyway quản lý thay đổi schema. Hibernate chỉ kiểm tra bằng `validate`. Không sửa migration đã triển khai. Thay đổi tiếp theo dùng V6.

## Bàn giao và tra cứu vận đơn

Đợt 6 sử dụng shipping_carrier, tracking_number và order_status_history đã có từ V1 và V2. Không cần migration mới sau V5.1. Cập nhật cả trang admin và backend vì thao tác bàn giao cần thêm thông tin.

- Trong Quản lý đơn hàng, tìm theo mã đơn, vận đơn, đơn vị giao, người nhận, điện thoại, tên khách hoặc email. Bộ lọc áp dụng trước khi phân trang. Các ô thống kê đếm toàn bộ đơn theo trạng thái.
- Chọn Bàn giao cho đơn đang chuẩn bị. Kiểm tra địa chỉ và số tiền cần thu, nhập đơn vị vận chuyển và mã vận đơn hoặc chọn cửa hàng tự giao. Khi đang chờ duyệt hủy, cần xử lý yêu cầu trước.
- PATCH /orders/admin/{orderId}/status với status bằng shipping nhận shippingCarrier và trackingNumber hoặc selfDelivery bằng true. Gửi lại cùng thông tin không tạo thêm lịch sử. Yêu cầu khác thông tin khi đã bàn giao trả về HTTP 409. Hiện chưa hỗ trợ sửa vận đơn sau bàn giao.
- Chi tiết đơn của khách hiển thị thông tin giao hàng và các mốc đã ghi nhận. Trạng thái do cửa hàng cập nhật thủ công. Mốc nhập dữ liệu cũ là thời điểm nâng cấp hệ thống, có thể khác thời điểm giao thực tế.
- Khi nhận xác nhận giao thành công, chọn Xác nhận đã giao. Với COD chỉ xác nhận sau khi thu đủ tiền.

## Địa chỉ nhận hàng và COD (V5 và V5.1)

Sao lưu trước khi nâng cấp. Nếu đang ở V2, áp dụng các bước V3 và V4 bên dưới. Triển khai frontend và backend cùng đợt vì checkout yêu cầu thông tin người nhận và tổng tiền đã xem. Kiểm tra các phiên PayOS còn mở. Đơn và phiên cũ giữ nguyên, không tự lấy địa chỉ hiện tại của khách để điền vào đơn cũ.

V5 lưu bản sao tên, điện thoại, địa chỉ và ghi chú giao hàng trong orders và payment_sessions. V5.1 trên PostgreSQL bật RLS và thu hồi quyền truy cập trực tiếp hai bảng này từ PUBLIC, anon và authenticated. Kiểm tra vai trò kết nối backend có quyền đọc và ghi qua RLS trước khi triển khai. Không ghi nội dung yêu cầu checkout vào log.

- POST /orders/checkout/preview tính tổng theo giỏ hàng và voucher, chưa giữ hàng. Phí giao hàng hiện bằng 0.
- POST /orders/checkout nhận productIds, couponCode nếu có, expectedTotal, paymentMethod (PAYOS hoặc COD) và delivery gồm recipient, phone, line1, ward, city, note tùy chọn.
- Với COD, kiểm tra tồn kho và lượt voucher giảm ngay khi đặt. Đơn đang chuẩn bị cho phép khách yêu cầu hủy. Duyệt hủy sẽ trả hàng và lượt voucher, không phát sinh hoàn tiền.
- Chuyển đơn COD sang đang giao vẫn chưa ghi doanh thu. Chỉ xác nhận đã giao với codCollected bằng true khi đã thu đủ tiền. Kiểm tra lịch sử và doanh thu sau thao tác này.

## Hủy đơn và chuyển khoản thủ công (V4 và V4.1)

Sao lưu và kiểm tra trên bản sao trước khi nâng cấp. Nếu database ở V2, làm theo phần nâng cấp V3 bên dưới. Chạy Flyway với cả hai vị trí `classpath:db/migration` và `classpath:db/{vendor}` như cấu hình backend. V4 tạo bảng yêu cầu và hàng đợi email. V4.1 trên PostgreSQL bật RLS và thu hồi quyền của các vai trò truy cập công khai. Backend cần kết nối bằng vai trò sở hữu bảng hoặc vai trò có quyền phù hợp. Không dùng tài khoản trình duyệt để truy cập trực tiếp.

Đặt các biến sau trong môi trường backend hoặc file `be/be-api/.env` cục bộ được Git bỏ qua. Khởi động lại backend sau khi thay đổi.

| Biến | Mục đích |
|---|---|
| REFUND_DATA_KEY | Khóa ngẫu nhiên 32 byte mã hóa Base64, dùng chung cho mọi instance cùng database. Lưu bản sao trong kho bí mật tách biệt với bản sao database. |
| STORE_ADMIN_EMAIL | Hộp thư nhận yêu cầu hủy |
| SMTP_HOST, SMTP_PORT | Máy chủ SMTP hỗ trợ STARTTLS, mặc định cổng 587 |
| SMTP_USERNAME, SMTP_PASSWORD | Tài khoản và mật khẩu ứng dụng SMTP |
| SMTP_FROM | Địa chỉ gửi đã xác minh, mặc định dùng SMTP_USERNAME |
| FRONTEND_BASE_URL | URL công khai của website để tạo đường dẫn đến yêu cầu |

Không thay khóa khi còn thông tin ngân hàng hoặc biên lai đã mã hóa trừ khi có kế hoạch mã hóa lại. Thiếu khóa hợp lệ sẽ chặn việc lưu thông tin nhận tiền. Thiếu cấu hình mail sẽ giữ thư trong bảng cancellation_mail. Worker quét mỗi 30 giây, thử lại sau 5 phút nếu gửi lỗi. Đặt STORE_MAIL_ENABLED=false để tạm dừng gửi khi thử nghiệm trên bản sao. Kiểm tra hàng đợi trước khi bật lại để tránh gửi thông báo thử nghiệm hoặc thư cũ.

```sql
SELECT event, count(*) AS pending, max(attempts) AS most_attempts, min(next_attempt) AS next_attempt
FROM cancellation_mail WHERE sent_at IS NULL GROUP BY event;
```

Các đơn REVIEW_REQUIRED vẫn cần đối soát riêng. Chỉ duyệt đơn đang chuẩn bị có yêu cầu hợp lệ. Khi duyệt, hệ thống hoàn kho và lượt voucher một lần. Nếu đã thu tiền, nhân viên đối chiếu người nhận với giao dịch gốc, kiểm tra chưa có người khác chuyển tiền, rồi chuyển khoản ngoài website. Ghi mã giao dịch và tùy chọn tải ảnh biên lai PNG hoặc JPEG tối đa 2 MB. Chỉ xác nhận sau khi kiểm tra ngân hàng đã chuyển thành công. Hệ thống xóa thông tin tài khoản nhận khi từ chối hoặc ghi nhận hoàn tiền. Biên lai được lưu mã hóa và chỉ admin có thể tải.

## Database PostgreSQL mới

Trỏ `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` và `SPRING_DATASOURCE_PASSWORD` vào database trống dành riêng cho ứng dụng. Kiểm tra cả biến môi trường Flyway nếu đã thiết lập. Khi backend khởi động, Flyway chạy tất cả migration tương ứng với database. Giữ chế độ tự nhận baseline tắt.

## Từ V2 lên V3

Sao lưu và kiểm tra các link PayOS còn mở trước khi nâng cấp. Dừng các instance backend cũ trước khi nhận checkout mới. Flyway tự chạy V3 khi backend mới khởi động nếu tài khoản migration được phép sửa schema. Không chạy baseline lần nữa. Tránh chạy đồng thời hai phiên bản vì backend cũ không tính lượng đang giữ.

V3 thêm bộ đếm reserved_qty và inventory_version vào products và coupons. Số có thể bán bằng stock_qty trừ reserved_qty. Số lượt voucher có thể dùng bằng quantity trừ reserved_qty. Phiên PENDING có expires_at giữ các dòng hàng trong items_json và một lượt voucher nếu có coupon_id. Phiên cũ không có expires_at không tự giữ hàng và không bị tác vụ hết hạn hủy.

Hạn thanh toán là 15 phút. Backend kiểm tra tối đa 50 phiên mỗi đợt, cách nhau 30 giây sau khi đợt trước hoàn tất. Khi PayOS chưa trả kết quả rõ ràng, hệ thống giữ nguyên hàng và thử lại sau ít nhất 2 phút. Dùng truy vấn sau để tìm các phiên cần đối soát nếu dịch vụ PayOS lỗi kéo dài hoặc khách trả thiếu.

```sql
SELECT payos_order_code, expires_at, next_check_at, total, checkout_url IS NULL AS missing_link
FROM payment_sessions
WHERE status = 'PENDING' AND expires_at < CURRENT_TIMESTAMP - INTERVAL '10 minutes'
ORDER BY expires_at;
```

Kiểm tra giao dịch trên PayOS trước khi can thiệp. Không tự giảm bộ đếm hoặc đổi trạng thái riêng lẻ. Phiên đã thanh toán cần được xác minh qua luồng thanh toán để ghi nhận đơn, trừ kho và lượt voucher cùng lúc.

## Database đã có dữ liệu, chưa dùng Flyway

1. Sao lưu và thử phục hồi sang database riêng. Tạm ngừng ghi khi chuyển đổi chính thức. Dùng kết nối PostgreSQL trực tiếp hoặc session pooler cho Flyway. Nếu ứng dụng dùng transaction pooler, cấu hình riêng `SPRING_FLYWAY_URL`, `SPRING_FLYWAY_USER`, `SPRING_FLYWAY_PASSWORD` tới cùng database và schema. Không lưu thông tin đăng nhập vào Git.
2. Chạy [preflight.sql](preflight.sql) trên bản sao. Kiểm tra đúng database, schema, bảng, cột và ràng buộc so với [V1](../src/main/resources/db/migration/V1__initial_store.sql). Hai cột JSON của payment_sessions tương ứng với kiểu oid do JPA dùng @Lob. Không tiếp tục nếu đã có lịch sử Flyway, cột payment_status, bảng order_status_history, thiếu bảng, sai kiểu, dữ liệu trùng hoặc các truy vấn tìm lỗi trả về dòng. Đối soát trước khi sửa dữ liệu.
3. Chỉ sau khi xác nhận schema tương đương V1, truyền đối số `--spring.flyway.baseline-on-migrate=true` cho **một lần khởi động** backend. Flyway đánh dấu V1 và chạy các bản nâng cấp tiếp theo. Không bật cờ này thường trực. Kiểm tra log và bảng flyway_schema_history, rồi khởi động lại không kèm cờ. Nếu kiểm tra thất bại, dừng triển khai, xác định nguyên nhân và phục hồi bản sao khi cần. Không dùng clean hoặc đổi Hibernate về update.
4. So sánh số đơn, tổng tiền, số dòng lịch sử MIGRATION và trạng thái với bản sao trước nâng cấp. Kiểm tra luồng thanh toán, phân quyền và doanh thu. Lặp lại trên môi trường đích sau khi bản sao đạt kiểm thử.

## Đơn cũ và đối soát

V2 giữ đơn chờ thanh toán ở PENDING. Các đơn cũ khác nhận REVIEW_REQUIRED vì dữ liệu cũ chưa chứng minh đã thu tiền. Các đơn này bị khóa chuyển trạng thái và chưa tính vào doanh thu. Đối chiếu từng giao dịch bằng chứng từ, mã PayOS, số tiền và chủ đơn trước khi cập nhật có kiểm soát và ghi lịch sử. Không đổi hàng loạt sang PAID. Hiện chưa có màn hình xử lý đối soát thủ công.

Đơn PayOS mới đã xác minh có trạng thái PAID. Quản trị viên được chuyển preparing → shipping → delivered khi chưa có yêu cầu hủy chờ duyệt. Xử lý hủy đơn qua mục Hủy đơn & Hoàn tiền.

## Kiểm thử

Chạy `mvn test` trong thư mục be/be-api. Test mặc định sử dụng H2 tách biệt. Để kiểm tra PostgreSQL, chỉ dùng instance cục bộ trống dành riêng cho test, user storetest, database postgres. Chạy `mvn "-Dstore.test.postgresPort=55761" "-Dtest=OrderLifecycleTest" test` với cổng của instance đó. Flyway tạo bảng và ứng dụng có thể nạp danh mục mẫu.
