-- Permit numbers are assigned by the server as TEST-1001 ... TEST-9999 (four digits, matching the
-- synthetic demo permits). A sequence never hands out the same value twice, even under concurrency.
CREATE SEQUENCE permit_number_seq AS INTEGER START WITH 1001 MINVALUE 1001 MAXVALUE 9999 NO CYCLE;
