ALTER TABLE orders ADD COLUMN delivery_name varchar(100);
ALTER TABLE orders ADD COLUMN delivery_phone varchar(12);
ALTER TABLE orders ADD COLUMN delivery_line varchar(255);
ALTER TABLE orders ADD COLUMN delivery_ward varchar(100);
ALTER TABLE orders ADD COLUMN delivery_city varchar(100);
ALTER TABLE orders ADD COLUMN delivery_note varchar(300);

ALTER TABLE payment_sessions ADD COLUMN delivery_name varchar(100);
ALTER TABLE payment_sessions ADD COLUMN delivery_phone varchar(12);
ALTER TABLE payment_sessions ADD COLUMN delivery_line varchar(255);
ALTER TABLE payment_sessions ADD COLUMN delivery_ward varchar(100);
ALTER TABLE payment_sessions ADD COLUMN delivery_city varchar(100);
ALTER TABLE payment_sessions ADD COLUMN delivery_note varchar(300);
