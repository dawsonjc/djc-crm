# Optional Redis connection

Redis is not the CRM database. Cassandra and Ignite configuration are unchanged.
The first integration only authenticates and runs a read-only `PING`; it does not
change where CRM records, login sessions, or rate limits live. If a shared cache
becomes useful across Spring replicas, start with one measured, non-authoritative
read with a short TTL and a fallback to the database. Avoid caching permissions,
credentials, or sessions as part of that experiment.

Redis is disabled unless explicitly enabled. To add its single-node overlay,
create a random, 32-byte hex secret file **outside the repo**, then point
`CRM_REDIS_PASSWORD_FILE` at the file's absolute path. On a POSIX host, for example:

```sh
umask 077
openssl rand -hex 32 > "$HOME/.djc-crm-redis-password"
export CRM_REDIS_PASSWORD_FILE="$HOME/.djc-crm-redis-password"
docker compose -f docker-compose.yml -f docker-compose.redis.yml up -d --build
```

Include the Ignite overlay too if wanted. Check the app log for
`Redis authenticated connectivity check passed`. The Redis overlay does not publish
a host port. Redis shares an internal network with the app, disables the default
user, limits the named app account to connectivity commands, and keeps cache
contents ephemeral by design. It is not an HA service. The overlay does not
encrypt its private network traffic; for production, use a private, TLS-enabled
Redis service, secret-manager mounts, and an application-specific ACL.

For an external Redis service, do not load the overlay. Configure the backend
process with `CRM_REDIS_ENABLED=true`, `CRM_REDIS_HOST` (default `127.0.0.1`),
`CRM_REDIS_PORT` (default `6379`), `CRM_REDIS_USERNAME` (default `crm`),
`CRM_REDIS_PASSWORD_FILE` (path inside the process/container), and
`CRM_REDIS_TLS=true` for TLS with hostname verification. The named account must
be able to authenticate and run `PING`. Enabling the connection intentionally
verifies it on startup; an unreachable or unauthorized Redis host prevents the
enabled app from starting. Leaving Redis disabled does not affect ordinary startup.

For a local live-node test, set `CRM_REDIS_TEST_PASSWORD_FILE` and optionally
`CRM_REDIS_TEST_PORT` (default `6379`) for a fixture accepting user `crm`, then run
`./gradlew :backend:test --tests '*RedisClientConfigTest'`. Without that optional
fixture, the suite still checks that Redis is off by default and requires a
password file when enabled.
