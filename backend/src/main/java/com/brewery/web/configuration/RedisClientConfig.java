package com.brewery.web.configuration;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "crm.redis", name = "enabled", havingValue = "true")
public class RedisClientConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisClientConfig.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    @Bean(destroyMethod = "shutdown")
    RedisClient redisClient(
            @Value("${crm.redis.host:127.0.0.1}") String host,
            @Value("${crm.redis.port:6379}") int port,
            @Value("${crm.redis.username:crm}") String username,
            @Value("${crm.redis.password-file:}") String passwordFile,
            @Value("${crm.redis.tls:false}") boolean tls) throws IOException {
        if (passwordFile.isBlank()) {
            throw new IllegalArgumentException("crm.redis.password-file is required when Redis is enabled");
        }
        String password = Files.readString(Path.of(passwordFile)).stripTrailing();
        if (password.isBlank()) {
            throw new IllegalArgumentException("The Redis password file must not be empty");
        }
        RedisURI uri = RedisURI.Builder.redis(host, port)
                .withAuthentication(username, password.toCharArray())
                .withSsl(tls)
                .withTimeout(TIMEOUT)
                .build();
        RedisClient client = RedisClient.create(uri);
        client.setOptions(ClientOptions.builder()
                .socketOptions(SocketOptions.builder().connectTimeout(TIMEOUT).build())
                .build());
        return client;
    }

    @Bean(destroyMethod = "close")
    StatefulRedisConnection<String, String> redisConnection(RedisClient redisClient) {
        StatefulRedisConnection<String, String> connection = redisClient.connect();
        try {
            if (!"PONG".equals(connection.sync().ping())) {
                throw new IllegalStateException("Redis connectivity check did not return PONG");
            }
            LOGGER.info("Redis authenticated connectivity check passed");
            return connection;
        } catch (RuntimeException failure) {
            connection.close();
            throw failure;
        }
    }
}
