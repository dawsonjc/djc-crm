import java.io.IOException;
import java.math.BigInteger;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Locale;

import org.apache.ignite.Ignition;
import org.apache.ignite.cache.query.SqlFieldsQuery;
import org.apache.ignite.client.ClientAuthenticationException;
import org.apache.ignite.client.IgniteClient;
import org.apache.ignite.cluster.ClusterState;
import org.apache.ignite.configuration.ClientConfiguration;

public final class BootstrapIgnite {
    private static final String ADMIN = "ignite";
    private static final String APP = "crm_app";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static void main(String[] args) {
        try {
            String address = System.getenv().getOrDefault("CRM_IGNITE_ADDRESS", "ignite:10800");
            Path adminFile = Path.of(System.getenv().getOrDefault("IGNITE_ADMIN_FILE", "/credentials/admin/password"));
            Path appFile = Path.of(System.getenv().getOrDefault("IGNITE_APP_FILE", "/credentials/app/password"));
            Files.createDirectories(adminFile.getParent());
            Files.createDirectories(appFile.getParent());
            try (var lockFile = FileChannel.open(adminFile.resolveSibling(".bootstrap-lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = lockFile.tryLock()) {
                if (lock == null) {
                    throw new BootstrapFailure("Another Ignite initializer is already running.");
                }
                initialize(address, adminFile, appFile);
            }
            System.out.println("Ignite initialization complete; authenticated app access is ready.");
        } catch (BootstrapFailure expected) {
            System.err.println(expected.getMessage());
            System.exit(1);
        } catch (Exception unexpected) {
            // Don't print remote SQL, Java properties or credential file contents.
            System.err.println("Ignite initialization failed (" + unexpected.getClass().getSimpleName()
                    + "). Check Ignite logs and the bootstrap runbook.");
            System.exit(1);
        }
    }

    private static void initialize(String address, Path adminFile, Path appFile) throws IOException {
        if (Files.exists(adminFile)) {
            String storedAdminPassword = readPassword(adminFile);
            try (IgniteClient configuredAdmin = authenticate(address, ADMIN, storedAdminPassword)) {
                if (configuredAdmin != null) {
                    requireActive(configuredAdmin);
                    if (!Files.exists(appFile)) {
                        throw new BootstrapFailure("Ignite is already configured. Restore its app credential file.");
                    }
                    verifyApp(address, readPassword(appFile));
                    return;
                }
            }
        }

        // Apache ships this bootstrap identity. Try it only when the stored
        // admin credentials were rejected, never after a transport failure.
        String adminPassword;
        try (IgniteClient factoryAdmin = authenticate(address, ADMIN, "ignite")) {
            if (factoryAdmin == null) {
                throw new BootstrapFailure("Existing Ignite credentials do not match. Restore the matching "
                        + "credential volumes; the initializer will not reset database users.");
            }
            adminPassword = generatedPassword(loadOrCreate(adminFile));
            String appPassword = loadOrCreate(appFile);
            ClusterState state = factoryAdmin.cluster().state();
            if (state == ClusterState.INACTIVE) {
                factoryAdmin.cluster().state(ClusterState.ACTIVE);
            } else if (state != ClusterState.ACTIVE) {
                throw new BootstrapFailure("Ignite is read-only. Return it to ACTIVE deliberately before setup.");
            }
            try (IgniteClient existingApp = authenticate(address, APP, appPassword)) {
                if (existingApp == null) {
                    generatedPassword(appPassword);
                    // CREATE, not ALTER: do not reset an already configured app account.
                    try {
                        sql(factoryAdmin, "CREATE USER \"crm_app\" WITH PASSWORD '" + appPassword + "'");
                    } catch (RuntimeException rejected) {
                        throw new BootstrapFailure("Could not create the Ignite app identity. An existing account "
                                + "may need its original credential file; nothing was reset.");
                    }
                }
            }
            verifyApp(address, appPassword);
            sql(factoryAdmin, "ALTER USER \"ignite\" WITH PASSWORD '" + adminPassword + "'");
        }
        try (IgniteClient rotatedAdmin = authenticate(address, ADMIN, adminPassword)) {
            if (rotatedAdmin == null) {
                throw new BootstrapFailure("Could not verify the rotated Ignite administrator.");
            }
            requireActive(rotatedAdmin);
        }
    }

    private static IgniteClient authenticate(String address, String user, String password) {
        try {
            return Ignition.startClient(new ClientConfiguration().setAddresses(address)
                    .setUserName(user).setUserPassword(password)
                    .setHandshakeTimeout(5000).setRequestTimeout(5000)
                    .setClusterDiscoveryEnabled(false).setPartitionAwarenessEnabled(false));
        } catch (ClientAuthenticationException rejected) {
            return null;
        }
    }

    private static void requireActive(IgniteClient client) {
        if (client.cluster().state() != ClusterState.ACTIVE) {
            throw new BootstrapFailure("Existing Ignite is not ACTIVE. The initializer will not change the "
                    + "state of an already configured cluster.");
        }
    }

    private static void verifyApp(String address, String appPassword) {
        try (IgniteClient app = authenticate(address, APP, appPassword)) {
            if (app == null) {
                throw new BootstrapFailure("Ignite rejected the app credentials. Restore the matching app "
                        + "credential volume rather than resetting the user.");
            }
            app.cacheNames(); // Real, read-only protocol operation before Spring starts.
        }
    }

    private static void sql(IgniteClient client, String statement) {
        try (var cursor = client.query(new SqlFieldsQuery(statement))) {
            cursor.getAll();
        }
    }

    private static String loadOrCreate(Path path) throws IOException {
        if (!Files.exists(path)) {
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            Path candidate = Files.createTempFile(path.getParent(), ".password-", ".tmp",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                Files.writeString(candidate, String.format(Locale.ROOT, "%064x", new BigInteger(1, bytes)) + "\n",
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.SYNC);
                Files.move(candidate, path, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(candidate);
            }
        }
        return readPassword(path);
    }

    private static String readPassword(Path path) throws IOException {
        String password = Files.readString(path).replaceFirst("[\\r\\n]+$", "");
        if (password.isBlank() || password.contains("\r") || password.contains("\n")) {
            throw new BootstrapFailure("Invalid Ignite credential file. Use a single non-blank line.");
        }
        return password;
    }

    private static String generatedPassword(String password) {
        // Only generated hex is interpolated in bootstrap DDL; existing
        // credentials are passed directly to the client for authentication.
        if (!password.matches("[a-f0-9]{64}")) {
            throw new BootstrapFailure("Expected a generated hex password for first-time Ignite setup.");
        }
        return password;
    }

    private static final class BootstrapFailure extends RuntimeException {
        BootstrapFailure(String message) {
            super(message);
        }
    }
}
