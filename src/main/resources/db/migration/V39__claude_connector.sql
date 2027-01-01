-- Read-only access for the shop owner from Claude. See docs/CLAUDE-CONNECTOR.md.
create table claude_connector (
  id text primary key check (id = 'default'),
  enabled boolean not null default false,
  share_contacts boolean not null default false,
  updated_at timestamptz not null default now()
);
insert into claude_connector(id) values ('default');

-- One connected Claude. Only hashes of its tokens are kept.
create table claude_connections (
  id text primary key,
  user_id text not null references users(id) on delete cascade,
  client_name text not null,
  session_version integer not null,
  access_token_hash text not null unique,
  access_expires_at timestamptz not null,
  refresh_token_hash text not null unique,
  previous_refresh_token_hash text,
  refreshed_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  last_used_at timestamptz,
  expires_at timestamptz not null,
  revoked_at timestamptz
);
create index claude_connections_user on claude_connections(user_id);
create index claude_connections_previous on claude_connections(previous_refresh_token_hash);

-- A request to connect, until the owner answers it and Claude collects its tokens.
create table claude_requests (
  id text primary key,
  redirect_uri text not null,
  code_challenge text not null,
  state text,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  user_id text references users(id) on delete cascade,
  decided_at timestamptz,
  code_hash text unique,
  code_expires_at timestamptz,
  redeemed_at timestamptz,
  connection_id text references claude_connections(id) on delete set null
);
