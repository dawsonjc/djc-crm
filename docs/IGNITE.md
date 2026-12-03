# Run disk-backed Ignite alongside Cassandra

The Compose overlay runs one Apache Ignite 2.18.0 server with Native Persistence
in its default data region and an FSYNC write-ahead log. The persisted page
store, indexes, and WAL live on the external volume mounted at `/storage`.
Ignite still keeps hot pages in RAM. The external volume and fixed consistent
node ID make container recreation safe for Ignite data; neither is a backup.

The app uses Ignite's thin client from a private Compose network, with no
published Ignite ports. Cassandra is still the source of truth for all
existing CRM data. This overlay creates no CRM caches/tables in Ignite, and
there is no migration or dual write.

## First boot, on a new empty Ignite volume only

1. Create a Docker volume: `docker volume create djc-crm-ignite-data`. If you
   choose another name, set `CRM_IGNITE_VOLUME` to match. Keep it separate from
   Cassandra's volume.
2. Put a generated app password in a restricted, single-line file **outside**
   the checkout. Set `CRM_IGNITE_PASSWORD_SOURCE` to that file's path. Compose
   mounts it only into Spring; don't put the password itself in `.env`.
3. Start **only Ignite**, so no other application shares its private network
   while the default administrator still has its bootstrap password:

   ```sh
   docker compose -f docker-compose.yml -f docker-compose.ignite.yml up -d ignite
   docker compose -f docker-compose.yml -f docker-compose.ignite.yml exec ignite      /opt/ignite/apache-ignite/bin/control.sh --host 127.0.0.1 --user ignite --set-state ACTIVE
   ```

   The second command prompts for the bootstrap password on a brand-new node
   (Apache's built-in password is `ignite`). Do not reset a pre-existing cluster.
4. From inside that container, open SQLLine against loopback as the bootstrap
   administrator; disable SQLLine history during setup.

   ```sh
   docker compose -f docker-compose.yml -f docker-compose.ignite.yml exec ignite      /opt/ignite/apache-ignite/bin/sqlline.sh --historyFile=/dev/null      -u 'jdbc:ignite:thin://127.0.0.1:10800;user=ignite;password=ignite'
   ```

   In that SQL session, rotate the bootstrap password and create the app user
   with the same password as the secret file. Replace both placeholders with
   distinct generated credentials (use URL-safe passwords to avoid SQL quoting
   issues). Do not record the session or paste credentials into shell arguments.

   ```sql
   ALTER USER "ignite" WITH PASSWORD '<new-admin-password>';
   CREATE USER "crm_app" WITH PASSWORD '<contents-of-the-app-password-file>';
   ```

   Verify the rotated admin login before proceeding. Keep the new admin
   credential separately. `crm_app` is an application identity, not
   fine-grained database authorization in open-source Ignite.
5. Start the application with the overlay:

   ```sh
   docker compose -f docker-compose.yml -f docker-compose.ignite.yml up -d --build
   docker compose -f docker-compose.yml -f docker-compose.ignite.yml logs app
   ```

   Spring logs `Apache Ignite thin client connected to active cluster at
   ignite:10800` after authenticating and reading the cluster state. It fails
   startup if the explicitly enabled node isn't accessible and ACTIVE. The
   container health check covers only the listener; it does not activate
   Ignite. The ordinary Compose setup without this overlay is unchanged.

## Operational boundaries

- This is a durable single-host configuration, **not HA**. It does not make the
  rest of the CRM production-ready. Before accepting production data, configure
  and test encrypted transport where required (this overlay does not enable
  TLS), confirm firewall/network isolation, set resource and disk alerts, and
  test backup and restoration on another volume. Keep the bootstrap user
  rotated and the app password in managed secret storage.
- Don't put a second Ignite node on this volume or scale this service in place.
  For HA, plan separate disks and consistent IDs per node, discovery,
  backups/replication, rolling upgrades, and TLS before cutover.
- After an ordinary recreation, verify cluster state and data before using it.
  Never drop Cassandra or remove the Ignite volume to fix startup.
- To run the optional read-only Spring smoke test against a reachable node,
  set `CRM_IGNITE_TEST_ADDRESS`, `CRM_IGNITE_TEST_USERNAME`, and
  `CRM_IGNITE_TEST_PASSWORD_FILE`, then run
  `./gradlew :backend:test --tests '*IgniteClientConfigTest'`. By default the
  test suite does not require a running Ignite node. For a host-run app use
  `CRM_IGNITE_ENABLED=true`, `CRM_IGNITE_ADDRESS`, `CRM_IGNITE_USERNAME`,
  `CRM_IGNITE_PASSWORD_FILE`, and the module-opening JVM flags from the overlay.

See Apache's [Native Persistence](https://ignite.apache.org/docs/ignite2/latest/persistence/native-persistence)
and [authentication](https://ignite.apache.org/docs/ignite2/latest/security/authentication) docs.
