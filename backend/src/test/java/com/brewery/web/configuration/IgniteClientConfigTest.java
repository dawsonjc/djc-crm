package com.brewery.web.configuration;

import org.apache.ignite.client.IgniteClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class IgniteClientConfigTest {
    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(IgniteClientConfig.class);

    @Test
    void clientIsNotCreatedByDefault() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(IgniteClient.class));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CRM_IGNITE_TEST_ADDRESS", matches = ".+")
    void enabledClientCanReachLiveNode() {
        contextRunner.withPropertyValues(
                        "crm.ignite.enabled=true",
                        "crm.ignite.address=" + System.getenv("CRM_IGNITE_TEST_ADDRESS"))
                .run(context -> {
                    assertThat(context).hasSingleBean(IgniteClient.class);
                    // Read-only request over the Ignite protocol, not merely an open socket.
                    assertThat(context.getBean(IgniteClient.class).cacheNames()).isNotNull();
                });
    }
}
