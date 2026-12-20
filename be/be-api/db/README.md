# Nâng cấp database InstrumentStore

Flyway quản lý thay đổi schema. Hibernate chỉ kiểm tra bằng `validate`. Không sửa migration đã triển khai. Thay đổi tiếp theo dùng V4.

## Database PostgreSQL mới

Trỏ `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` và `SPRING_DATASOURCE_PASSWORD` vào database trống dành riêng cho ứng dụng. Kiểm tra cả biến môi trường Flyway nếu đã thiết lập. Khi backend khởi động, Flyway chạy V1 đến V3. Giữ chế độ tự nhận baseline tắt.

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
3. Chỉ sau khi xác nhận schema tương đương V1, truyền đối số `--spring.flyway.baseline-on-migrate=true` cho **một lần khởi động** backend. Flyway đánh dấu V1 và áp dụng V2, V3. Không bật cờ này thường trực. Kiểm tra log và bảng flyway_schema_history, rồi khởi động lại không kèm cờ. Nếu kiểm tra thất bại, dừng triển khai, xác định nguyên nhân và phục hồi bản sao khi cần. Không dùng clean hoặc đổi Hibernate về update.
4. So sánh số đơn, tổng tiền, số dòng lịch sử MIGRATION và trạng thái với bản sao trước nâng cấp. Kiểm tra luồng thanh toán, phân quyền và doanh thu. Lặp lại trên môi trường đích sau khi bản sao đạt kiểm thử.

## Đơn cũ và đối soát

V2 giữ đơn chờ thanh toán ở PENDING. Các đơn cũ khác nhận REVIEW_REQUIRED vì dữ liệu cũ chưa chứng minh đã thu tiền. Các đơn này bị khóa chuyển trạng thái và chưa tính vào doanh thu. Đối chiếu từng giao dịch bằng chứng từ, mã PayOS, số tiền và chủ đơn trước khi cập nhật có kiểm soát và ghi lịch sử. Không đổi hàng loạt sang PAID. Hiện chưa có màn hình xử lý đối soát thủ công.

Đơn PayOS mới đã xác minh có trạng thái PAID. Quản trị viên được chuyển preparing → shipping → delivered hoặc preparing → cancelled. Hủy đơn ghi REFUND_PENDING. Việc hoàn tiền, hoàn kho và kiểm tra lượt voucher vẫn cần xử lý riêng.

## Kiểm thử

Chạy `mvn test` trong thư mục be/be-api. Test mặc định sử dụng H2 tách biệt. Để kiểm tra PostgreSQL, chỉ dùng instance cục bộ trống dành riêng cho test, user storetest, database postgres. Chạy `mvn "-Dstore.test.postgresPort=55761" "-Dtest=OrderLifecycleTest" test` với cổng của instance đó. Flyway tạo bảng và ứng dụng có thể nạp danh mục mẫu.
