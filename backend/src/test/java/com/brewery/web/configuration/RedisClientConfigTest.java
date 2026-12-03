package com.brewery.web.configuration;

import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class RedisClientConfigTest {
    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(RedisClientConfig.class);

    @Test
    void redisIsOffByDefault() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(RedisClient.class));
    }

    @Test
    void enablingRedisRequiresAPasswordFile() {
        contextRunner.withPropertyValues("crm.redis.enabled=true", "crm.redis.password-file=")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasRootCauseMessage("crm.redis.password-file is required when Redis is enabled"));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CRM_REDIS_TEST_PASSWORD_FILE", matches = ".+")
    void configuredClientAuthenticatesAndPingsLiveRedis() {
        String port = System.getenv().getOrDefault("CRM_REDIS_TEST_PORT", "6379");
        contextRunner.withPropertyValues("crm.redis.enabled=true", "crm.redis.port=" + port,
                        "crm.redis.password-file=" + System.getenv("CRM_REDIS_TEST_PASSWORD_FILE"))
                .run(context -> {
                    assertThat(context).hasSingleBean(StatefulRedisConnection.class);
                    assertThat(context.getBean(StatefulRedisConnection.class).sync().ping()).isEqualTo("PONG");
                });
    }
}
