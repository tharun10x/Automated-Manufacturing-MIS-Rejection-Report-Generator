-- SHA-256 of the report figures at generation time; approval is refused if the data has changed since.
ALTER TABLE report_run ADD COLUMN content_hash VARCHAR(64);
