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
    void usernameWithoutPasswordFileDoesNotStart() {
        contextRunner.withPropertyValues("crm.ignite.enabled=true", "crm.ignite.username=crm_app")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("Set both crm.ignite.username and crm.ignite.password-file"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CRM_IGNITE_TEST_ADDRESS", matches = ".+")
    void enabledClientCanReachLiveNode() {
        contextRunner.withPropertyValues(
                        "crm.ignite.enabled=true",
                        "crm.ignite.address=" + System.getenv("CRM_IGNITE_TEST_ADDRESS"),
                        "crm.ignite.username=" + System.getenv().getOrDefault("CRM_IGNITE_TEST_USERNAME", ""),
                        "crm.ignite.password-file=" + System.getenv().getOrDefault("CRM_IGNITE_TEST_PASSWORD_FILE", ""))
                .run(context -> {
                    assertThat(context).hasSingleBean(IgniteClient.class);
                    // Read-only request over the Ignite protocol, not merely an open socket.
                    assertThat(context.getBean(IgniteClient.class).cacheNames()).isNotNull();
                });
    }
}
