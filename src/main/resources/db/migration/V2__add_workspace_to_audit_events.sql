ALTER TABLE audit_events ADD COLUMN workspace_id UUID;

UPDATE audit_events
SET workspace_id = (payload ->> 'workspaceId')::uuid
WHERE payload ->> 'workspaceId' ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$';

CREATE INDEX idx_audit_events_workspace ON audit_events (workspace_id, occurred_at DESC);
