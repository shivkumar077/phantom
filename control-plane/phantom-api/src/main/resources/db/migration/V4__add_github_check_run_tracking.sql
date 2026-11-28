-- PHANTOM GitHub Check Run Tracking (Milestone 7)

ALTER TABLE execution_jobs
    ADD COLUMN github_check_run_id BIGINT NULL;
