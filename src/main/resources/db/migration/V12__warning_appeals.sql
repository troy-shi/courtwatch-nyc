-- Formal appeals, an optional item of the proposal: a player may appeal a confirmed warning once, with a reason
-- (stored with the other explanations). While the appeal is open the warning still counts. The administrator's
-- appeal decision is final and is stored apart from the original confirmation, so upholding a warning does not
-- move the start of a reporting pause.
ALTER TABLE warnings DROP CONSTRAINT warnings_status_check;
ALTER TABLE warnings ADD CONSTRAINT warnings_status_check
    CHECK (status IN ('PENDING', 'EXPLAINED', 'CONFIRMED', 'APPEALED', 'DISMISSED'));

ALTER TABLE warnings
    ADD COLUMN appealed_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN appeal_decided_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN appeal_decided_by BIGINT REFERENCES accounts(id),
    ADD CONSTRAINT warnings_appeal_chk CHECK (status <> 'APPEALED' OR appealed_at IS NOT NULL);
