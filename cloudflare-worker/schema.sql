CREATE TABLE IF NOT EXISTS telegram_channels (
  channel_key TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL,
  name TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('pending', 'approved', 'blocked')),
  suspicion_score REAL NOT NULL,
  reason TEXT NOT NULL,
  suggested_audience TEXT NOT NULL,
  audience TEXT,
  avatar_digest TEXT NOT NULL,
  avatar_url TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS telegram_channels_status
  ON telegram_channels(status);

CREATE TABLE IF NOT EXISTS request_limits (
  subject_key TEXT PRIMARY KEY,
  window_start INTEGER NOT NULL,
  request_count INTEGER NOT NULL
);
