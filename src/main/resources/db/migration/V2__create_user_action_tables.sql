-- V2__create_user_action_tables.sql
-- Replace old document demo schema with user action processing tables

DROP TABLE IF EXISTS processing_logs;
DROP TABLE IF EXISTS documents;

CREATE TABLE user_action_requests (
    id UUID PRIMARY KEY,
    event_id VARCHAR(255) NOT NULL UNIQUE,
    user_id VARCHAR(100) NOT NULL,
    user_name VARCHAR(255) NOT NULL,
    action_type VARCHAR(50) NOT NULL,
    reason TEXT,
    status VARCHAR(50) NOT NULL,
    correlation_id VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_user_action_requests_user_id ON user_action_requests(user_id);
CREATE INDEX idx_user_action_requests_status ON user_action_requests(status);

CREATE TABLE processing_logs (
    id UUID PRIMARY KEY,
    action_request_id UUID NOT NULL,
    message_id VARCHAR(255),
    correlation_id VARCHAR(255),
    status VARCHAR(50) NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0,
    error_message TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_processing_logs_action_request
        FOREIGN KEY (action_request_id) REFERENCES user_action_requests(id) ON DELETE CASCADE
);

CREATE INDEX idx_processing_logs_action_request_id ON processing_logs(action_request_id);
CREATE INDEX idx_processing_logs_correlation_id ON processing_logs(correlation_id);
