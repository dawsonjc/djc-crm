package com.brewery.web.configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.ignite.Ignition;
import org.apache.ignite.client.IgniteClient;
import org.apache.ignite.cluster.ClusterState;
import org.apache.ignite.configuration.ClientConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "crm.ignite", name = "enabled", havingValue = "true")
public class IgniteClientConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(IgniteClientConfig.class);

    @Bean(destroyMethod = "close")
    IgniteClient igniteClient(@Value("${crm.ignite.address:127.0.0.1:10800}") String address,
                              @Value("${crm.ignite.username:}") String username,
                              @Value("${crm.ignite.password-file:}") String passwordFile) throws IOException {
        ClientConfiguration configuration = new ClientConfiguration()
                .setAddresses(address)
                .setHandshakeTimeout(5_000)
                .setRequestTimeout(5_000)
                .setClusterDiscoveryEnabled(false)
                .setPartitionAwarenessEnabled(false);

        if (username.isBlank() != passwordFile.isBlank()) {
            throw new IllegalArgumentException("Set both crm.ignite.username and crm.ignite.password-file");
        }
        if (!username.isBlank()) {
            String password = Files.readString(Path.of(passwordFile)).replaceFirst("[\\r\\n]+$", "");
            if (password.isBlank() || password.contains("\n") || password.contains("\r")) {
                throw new IllegalArgumentException("Ignite password file must contain a single non-blank line");
            }
            configuration.setUserName(username).setUserPassword(password);
        }

        IgniteClient client = Ignition.startClient(configuration);
        try {
            if (client.cluster().state() != ClusterState.ACTIVE) {
                throw new IllegalStateException("Ignite must be ACTIVE before the enabled Spring client can start");
            }
            LOGGER.info("Apache Ignite thin client connected to active cluster at {}", address);
            return client;
        } catch (RuntimeException | Error failure) {
            client.close();
            throw failure;
        }
    }
}
