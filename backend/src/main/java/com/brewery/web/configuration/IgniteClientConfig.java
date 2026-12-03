package com.brewery.web.configuration;

import org.apache.ignite.Ignition;
import org.apache.ignite.client.IgniteClient;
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
    IgniteClient igniteClient(@Value("${crm.ignite.address:127.0.0.1:10800}") String address) {
        IgniteClient client = Ignition.startClient(new ClientConfiguration()
                .setAddresses(address)
                .setHandshakeTimeout(5_000)
                .setRequestTimeout(5_000)
                .setClusterDiscoveryEnabled(false)
                .setPartitionAwarenessEnabled(false));
        LOGGER.info("Apache Ignite thin client connected to {}", address);
        return client;
    }
}
