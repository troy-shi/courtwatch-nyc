-- One-time on-site codes. A player standing inside the venue area asks for a code, writes it next to
-- their entry on the paper sheet, and photographs both. The code expires after a few minutes and
-- belongs to one report, so an old or prepared photo cannot be reused.
CREATE TABLE site_codes (
    id BIGSERIAL PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES accounts(id),
    schedule_id BIGINT NOT NULL REFERENCES published_schedules(id),
    court_number SMALLINT NOT NULL,
    start_time TIME NOT NULL,
    code VARCHAR(8) NOT NULL,
    latitude DECIMAL(9, 6) NOT NULL,
    longitude DECIMAL(9, 6) NOT NULL,
    issued_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    report_id BIGINT UNIQUE REFERENCES reports(id)
);
CREATE INDEX site_codes_account_issued_idx ON site_codes(account_id, issued_at);

-- What text recognition read in the code position, shown to administrators next to the expected code.
ALTER TABLE ocr_results ADD COLUMN extracted_code VARCHAR(8);
