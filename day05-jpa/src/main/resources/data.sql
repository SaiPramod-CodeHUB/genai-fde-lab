-- Seed data: the Day 3 StreamsLab dataset, now as database rows.
-- 3 customers, 8 payments. Expected fee totals (Day 3 formula):
-- CARD domestic 2%: 100->2, 250->5, 400->8 = 15.0
-- CARD international 3%: 500->15, 1000->30 = 45.0
-- UPI 1%: 60->0.6, 90->0.9 = 1.5 ; CASH 0.0
-- Totals: CARD 60.0, UPI 1.5, CASH 0.0, all payments 8.
--
-- NOTE: ids are deliberately NOT set here. data.sql inserts explicit
-- ids would leave H2's identity sequence at 1, so the first
-- Hibernate save would collide with a seeded row (PK violation on
-- id 1/2 — verified the hard way during the lab build). Letting the
-- identity column assign ids keeps the sequence in step, and the
-- rows still come out 1..8 in insertion order.
INSERT INTO customer (name) VALUES ('Asha');
INSERT INTO customer (name) VALUES ('Ravi');
INSERT INTO customer (name) VALUES ('Meera');

INSERT INTO payment (type, amount, international, customer_id) VALUES ('CARD', 100, false, 1);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('CARD', 250, false, 1);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('CARD', 400, false, 2);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('CARD', 500, true, 2);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('CARD', 1000, true, 3);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('UPI', 60, false, 1);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('UPI', 90, false, 3);
INSERT INTO payment (type, amount, international, customer_id) VALUES ('CASH', 30, false, 2);
