# Nâng cấp database InstrumentStore

Flyway quản lý thay đổi schema. Hibernate chỉ kiểm tra bằng `validate`. Không sửa migration đã triển khai. Thay đổi tiếp theo dùng V12.

## Thông báo khóa học (V11 và V11.1)

Chạy cả hai vị trí Flyway từ V10.1 trong cùng giao dịch trước khi triển khai ứng dụng. V11 tạo bảng academy_notifications. V11.1 bật RLS, thu hồi quyền trực tiếp của PUBLIC, anon và authenticated, giới hạn một lời nhắc còn hiệu lực cho mỗi buổi và tạo lời nhắc cho các buổi tương lai chưa hủy. Với lịch cũ còn dưới 24 giờ, lời nhắc hiện ngay sau khi nâng cấp.

- Học viên nhận tin xếp, đổi, hủy, xếp bù và kết quả duyệt đổi lịch. Một chuỗi nhiều tuần có một thông báo xếp lịch và lời nhắc riêng cho từng buổi.
- Admin đang hoạt động nhận tin đăng ký, yêu cầu đổi lịch và buổi bị hủy cần xếp bù. Email gửi đến địa chỉ từng tài khoản admin. STORE_ADMIN_EMAIL vẫn dành cho quy trình hủy đơn hàng.
- Lời nhắc hiện trước 24 giờ theo giờ Việt Nam, hết hiệu lực khi buổi học bắt đầu. Khi xếp hoặc đổi lịch mới trong vòng 24 giờ, chỉ gửi tin cập nhật ngay. Hủy hoặc đổi buổi sẽ loại bỏ lời nhắc cũ.
- Chuông kiểm tra mỗi phút khi trang đang hiển thị và khi mở danh sách. Mỗi trang có 15 thông báo. Đánh dấu tất cả chỉ tác động đến thông báo hiện có của chính người đăng nhập.

Email dùng SMTP_HOST, SMTP_PORT (mặc định 587), SMTP_USERNAME, SMTP_PASSWORD, SMTP_FROM (mặc định SMTP_USERNAME) và FRONTEND_BASE_URL. Bật STARTTLS trên máy chủ SMTP. Cấu hình store.mail.enabled=false tạm dừng gửi thư cho cả khóa học và đơn hàng. Hộp thông báo vẫn hoạt động khi SMTP chưa cấu hình. Khi bật lại, các thư còn hiệu lực sẽ được gửi, kể cả thư tồn đọng. Kiểm tra hàng đợi trước khi bật trên môi trường thật.

Tác vụ xử lý tối đa 20 thư mỗi lượt, chờ 30 giây giữa các lượt và thử lại sau 5 phút nếu SMTP lỗi. Nếu tiến trình dừng sau khi SMTP đã nhận thư nhưng trước khi lưu sent_at, thư đó có thể được gửi lại.

## Học bù (V10 và V10.1)

V10 thêm liên kết makeup_for trên music_lessons. V10.1 giới hạn một lịch bù chưa hủy cho mỗi buổi gốc trên PostgreSQL. Chạy cả hai vị trí Flyway từ V9.1. Không có thay đổi cho các buổi đã xếp.

Admin chọn một buổi gốc đã kết thúc hoặc đã hủy và xếp một buổi thay thế cho cùng đăng ký. Nếu cần bù lại, hủy lịch bù sắp tới rồi xếp từ buổi gốc. Số buổi dự kiến của tháng là số buổi gốc đã xếp trong tháng đó, tính cả buổi đã hủy. Một buổi bù thay cho một buổi gốc, kể cả khi sang tháng sau. Đây là thống kê lịch, không xác nhận việc đi học.

## Hồ sơ giáo viên và phòng học (V9 và V9.1)

Từ V8.1, sao lưu và thử phục hồi trước khi nâng cấp. Tạm dừng ghi lịch, chạy cả hai vị trí Flyway trong cùng giao dịch (group=true) bằng tài khoản chủ bảng rồi triển khai backend và frontend cùng phiên bản. Backend cũ chưa gửi teacher_id và room_id bắt buộc nên không dùng để tạo buổi sau V9.

V9 gom tên cũ không phân biệt hoa thường, gắn mã giáo viên và phòng vào từng buổi. Kiểm tra số buổi trước và sau khi nâng cấp. Nếu trước đây có nhiều người cùng tên, admin cần tạo tên hiển thị phân biệt và phân công lại các buổi tương lai. Phòng nhập từ lịch cũ chưa có sức chứa. Sức chứa chỉ để tham khảo, mỗi phòng vẫn chỉ có một buổi tại một thời điểm.

V9.1 bật RLS và thu hồi quyền trực tiếp của PUBLIC, anon và authenticated. Hồ sơ nhập từ lịch luôn ẩn trên trang chủ. Admin bổ sung chuyên môn và chọn hiển thị trong mục Giáo viên. GET /teachers chỉ trả hồ sơ đang dạy đã công khai. Không cần tài khoản giáo viên.

Ngừng sử dụng phòng hoặc ngừng dạy giữ nguyên các buổi cũ. Trước khi đổi giờ hoặc duyệt yêu cầu liên quan, admin cần chọn lại nguồn lực đang hoạt động hoặc kích hoạt lại hồ sơ. Học viên chỉ cập nhật giờ rảnh và gửi yêu cầu đổi lịch. Chỉ admin quyết định thời khóa biểu.

## Yêu cầu đổi lịch học (V8 và V8.1)

V8 thêm bảng music_lesson_changes. V8.1 bật RLS trên PostgreSQL, thu hồi quyền truy cập trực tiếp của PUBLIC, anon, authenticated và giới hạn mỗi buổi có một yêu cầu đang chờ. Từ V7.1 chạy cả hai vị trí Flyway trong cùng giao dịch (group=true) bằng tài khoản chủ bảng. Sao lưu và thử phục hồi trước khi nâng cấp.

Giờ đề xuất dùng giờ Việt Nam. Duyệt chỉ thay đổi một buổi, giữ nguyên giáo viên, phòng và thời lượng. Buổi gốc vẫn có hiệu lực trong lúc chờ. Nếu một trong hai giờ đã đến, yêu cầu hết hiệu lực. Sửa hoặc hủy buổi trực tiếp sẽ đóng yêu cầu đang chờ.

## Khóa học và lịch cá nhân (V7 và V7.1)

V7 tạo các bảng music_courses, music_enrollments, music_lessons và music_schedule_lock. Giữ nguyên dòng khóa id 1 để các phiên quản trị không xếp trùng giờ. Ba khóa mở ban đầu là Guitar, Piano và Violin.

Trên PostgreSQL, V7.1 bật RLS và thu hồi quyền trực tiếp của PUBLIC, anon và authenticated cho cả bốn bảng. Khi nâng cấp từ V6, chạy cả hai vị trí migration trong cùng giao dịch Flyway (group=true), bằng tài khoản sở hữu bảng. Dùng session pooler hoặc kết nối trực tiếp.

Học viên đăng ký ở /courses rồi xem /schedule. Quản trị viên vào /admin/academy để tạo khóa, đóng đăng ký mới, xếp lịch hoặc đổi và hủy từng buổi. Các giờ học trong database và API là giờ Việt Nam (Asia/Ho_Chi_Minh). Khi nhập tên giáo viên và phòng, dùng cùng một tên cho cùng một người hoặc địa điểm. Hệ thống bỏ qua khác biệt về chữ hoa và khoảng trắng. Việc đóng đăng ký không ảnh hưởng lịch đã xếp.

## Xác thực và phân quyền (V6)

V6 thêm hai cột số vào users. session_version thay đổi khi đổi vai trò hoặc khóa và mở khóa tài khoản. row_version ngăn bản ghi hồ sơ cũ ghi đè thay đổi mới. Không sửa mật khẩu hay trạng thái tài khoản hiện có.

1. Sao lưu và chạy thử trên bản phục hồi trước khi nâng cấp. Từ V5.1 chạy Flyway với cả hai vị trí như cấu hình backend, không baseline lại. Dừng backend cũ trước khi mở bản mới. Hai phiên bản không dùng chung định dạng JWT.
2. Đặt JWT_SECRET riêng cho từng môi trường bằng chuỗi ngẫu nhiên mạnh từ trình quản lý bí mật, ít nhất 32 byte. Giữ cùng khóa giữa các instance cùng môi trường. JWT_EXPIRES_IN tính bằng mili giây, mặc định 7200000, từ 1000 đến 86400000. Mọi phiên cũ cần đăng nhập lại sau nâng cấp. Đăng xuất trên trình duyệt chỉ xóa token ở máy đó.
3. Đặt CORS_ALLOWED_ORIGINS ở production thành danh sách origin frontend chính xác, phân tách bằng dấu phẩy, không thêm dấu gạch chéo cuối hoặc ký tự đại diện. Mặc định dành cho phát triển và tên miền Render của dự án. Frontend gửi Bearer token qua Authorization.
4. Triển khai frontend cùng đợt vì đã bỏ GET /auth/check-email. Đăng ký mới yêu cầu ít nhất 8 ký tự, có chữ hoa và ký tự đặc biệt, tối đa 72 byte UTF-8. Tài khoản cũ tiếp tục dùng mật khẩu cũ. Đăng ký trùng email trả 409, không nên coi việc một địa chỉ đã đăng ký là thông tin được ẩn hoàn toàn.
5. Kiểm tra khách chưa đăng nhập nhận 401 khi xem giỏ hàng, khách thường nhận 403 ở API quản trị, admin truy cập được. Sau khi đổi vai trò hoặc khóa và mở lại tài khoản, JWT đã cấp trước đó phải trả 401.

### Giới hạn yêu cầu

| Biến môi trường | Mặc định | Phạm vi |
| --- | --- | --- |
| STORE_LIMITS_API | 600 | mỗi IP trong 60 giây |
| STORE_LIMITS_LOGIN | 30 | mỗi IP trong 60 giây |
| STORE_LIMITS_REGISTER | 10 | mỗi IP trong 10 phút |
| STORE_LIMITS_ACCOUNT | 8 | mỗi email trong 5 phút, xóa bộ đếm khi đăng nhập thành công |

Áp dụng cửa sổ cố định từ yêu cầu đầu tiên. HTTP 429 trả Retry-After theo giây. POST /payments/payos/webhook dùng cơ chế xác thực riêng, không dùng bộ đếm của khách. Giới hạn lưu trong bộ nhớ từng tiến trình và mất khi khởi động lại. Tối đa 20000 khóa đang theo dõi. Khi đạt trần, khóa mới phải chờ lượt dọn tiếp theo.

Mặc định dùng địa chỉ kết nối do servlet cung cấp và bỏ qua header chuyển tiếp. Nếu đặt sau reverse proxy, nhiều người có thể chung hạn mức. Trước khi chạy thật, xác minh địa chỉ client tại proxy, áp dụng giới hạn ở gateway hoặc bộ đếm chung nếu chạy nhiều instance. Chỉ cấu hình xử lý header chuyển tiếp khi backend chỉ nhận lưu lượng từ proxy tin cậy và proxy thay thế header của client.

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
