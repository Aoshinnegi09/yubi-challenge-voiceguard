# Design notes
## Scaling (design only, not built)
- Services: ingest API, rule workers, judge workers, reviewer API.
- Kafka keyed by call_id; consumers stay idempotent. PostgreSQL with `primary key (call_id, policy_version)` on verdicts and a unique content hash on calls gives exactly-one verdict across nodes.
- Redis only as a cache for duplicates and call counts; the database constraint stays authoritative, so losing Redis costs speed, not correctness.
- Kubernetes: scale judge workers on queue lag; secrets from a secret manager; recordings in object storage with a lifecycle rule of at least six months plus legal hold.
## Suggested schema (never executed)
    create table calls(call_id text primary key, content_hash char(64) not null, body jsonb not null, accepted_at timestamptz not null default now());
    create table verdicts(call_id text references calls, policy_version text, verdict text not null, agent_version text not null, body jsonb not null, primary key(call_id, policy_version));
    create index verdicts_review on verdicts(policy_version, verdict);
    create index verdicts_agent on verdicts(agent_version, verdict);
