# Start disk-backed Ignite alongside Cassandra

From the repository root, with Docker running:

| Platform | Command |
| --- | --- |
| Windows (PowerShell or Command Prompt) | `.\ignite\up.cmd` |
| Linux/macOS | `bash ignite/up.sh` |

Use the same command the first time and on later starts. The launcher creates
missing named volumes and runs Compose. The `ignite-init` service activates a
new cluster, generates distinct administrator and application passwords, rotates
the built-in credential, and verifies the app connection before Spring starts.
It does not echo passwords or require typing SQL on a new installation. On a
restart it reuses existing credentials. The base Compose stack without the
overlay is unchanged.

```sh
docker compose -f docker-compose.yml -f docker-compose.ignite.yml logs ignite-init app
```

Look for `Ignite initialization complete; authenticated app access is ready`
and `Apache Ignite thin client connected to active cluster at ignite:10800`.

## What persists

The Ignite node has Native Persistence enabled in its default data region and
uses an FSYNC write-ahead log. Data, indexes, and the WAL live in the external
`djc-crm-ignite-data` volume. Only the initializer sees the administrator
credential volume (`djc-crm-ignite-data-admin`); Spring mounts just the
application credential volume (`djc-crm-ignite-data-app`) read-only. Stop or
recreate containers without removing those volumes. Back up and restore all
three as a matched set. To use a different set, export `CRM_IGNITE_VOLUME`
in your shell before running the launcher; the two credential names are
derived from it.

Ignite has a private Compose network and no host port. Cassandra is still the
source of truth for all existing CRM records. The Ignite overlay does not
create CRM tables, migrate data, or change Cassandra's volume.

## Existing manually configured node

If you already initialized Ignite using the previous manual setup, the
launcher won't guess or reset a changed administrator password. It will stop
if the matching credentials aren't available. Keep using the same data volume,
and securely seed the two credential volumes with the **existing** passwords
for the `ignite` and `crm_app` accounts before starting the upgraded stack.
Use a restricted single-line file named `password` at the root of each
volume. Don't remove the data volume, re-enable the factory password, or copy
either secret into the repo, shell arguments, or logs.

## Operational boundaries

- This is a durable, authenticated **single-host** setup, not HA. Use a private
  host, configure TLS where the connection crosses an untrusted boundary, and
  test backups and restores before accepting production data. This overlay
  does not enable TLS. Record where the volume backups and credentials are
  managed. A durable volume alone is not a backup.
- Don't scale this service in place. HA needs separate disks and consistent IDs
  per node, cluster discovery, replication, and a tested upgrade plan.
- For a read-only Spring smoke test against an accessible cluster, set
  `CRM_IGNITE_TEST_ADDRESS`, `CRM_IGNITE_TEST_USERNAME`, and
  `CRM_IGNITE_TEST_PASSWORD_FILE`. Run
  `./gradlew :backend:test --tests '*IgniteClientConfigTest'`.
  The ordinary test suite does not require Ignite.

See Apache's [Ignite Native Persistence documentation](https://ignite.apache.org/docs/ignite2/latest/persistence/native-persistence).
