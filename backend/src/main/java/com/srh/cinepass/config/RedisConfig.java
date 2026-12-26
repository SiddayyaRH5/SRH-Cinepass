package com.srh.cinepass.config;

import com.srh.cinepass.cache.CacheInvalidationMessage;
import com.srh.cinepass.cache.CacheInvalidationService;
import com.srh.cinepass.cache.CacheMetrics;
import com.srh.cinepass.cache.JsonRedisCacheBackend;
import com.srh.cinepass.cache.RedisCacheBackend;
import com.srh.cinepass.cache.RedisCircuitBreaker;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Optional L2 Redis configuration activated only when
 * {@code app.cache.redis.enabled=true} ({@code REDIS_ENABLED=true}).
 *
 * <p>Uses Lettuce (connection-multiplexed, non-blocking, thread-safe) with
 * bounded connect/command timeouts, optional TLS, strict JSON envelope
 * serialization (never Java native deserialization), and Redis Pub/Sub for
 * cross-instance L1 Caffeine cache invalidation.</p>
 *
 * <p>All connection details come from environment variables bound into
 * {@link CacheProperties.Redis}. No credentials or hostnames are hardcoded.</p>
 */
@Configuration
@ConditionalOnProperty(prefix = "app.cache.redis", name = "enabled", havingValue = "true")
public class RedisConfig {

    private static final Logger log = LoggerFactory.getLogger(RedisConfig.class);

    @Bean
    public LettuceConnectionFactory redisConnectionFactory(CacheProperties properties) {
        CacheProperties.Redis redis = properties.getRedis();

        RedisStandaloneConfiguration standalone = new RedisStandaloneConfiguration();
        standalone.setHostName(redis.getHost());
        standalone.setPort(redis.getPort());
        standalone.setDatabase(redis.getDatabase());
        if (redis.getPassword() != null && !redis.getPassword().isBlank()) {
            standalone.setPassword(RedisPassword.of(redis.getPassword()));
        }

        Duration connectTimeout = safeDuration(redis.getConnectTimeout(), Duration.ofSeconds(2));
        Duration commandTimeout = safeDuration(redis.getCommandTimeout(), Duration.ofMillis(1500));

        SocketOptions socketOptions = SocketOptions.builder()
                .connectTimeout(connectTimeout)
                .keepAlive(true)
                .build();

        ClientOptions clientOptions = ClientOptions.builder()
                .socketOptions(socketOptions)
                .autoReconnect(true)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .build();

        LettuceClientConfiguration.LettuceClientConfigurationBuilder builder =
                LettuceClientConfiguration.builder()
                        .commandTimeout(commandTimeout)
                        .clientOptions(clientOptions);

        if (redis.isSslEnabled()) {
            builder.useSsl();
        }

        log.info("Configured Redis L2 cache connection (host={}, port={}, db={}, ssl={}, connectTimeout={}, commandTimeout={})",
                redis.getHost(), redis.getPort(), redis.getDatabase(),
                redis.isSslEnabled(), connectTimeout, commandTimeout);

        return new LettuceConnectionFactory(standalone, builder.build());
    }

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    @Bean
    public RedisCacheBackend redisCacheBackend(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            CacheProperties cacheProperties,
            RedisCircuitBreaker redisCircuitBreaker,
            CacheMetrics cacheMetrics) {
        return new JsonRedisCacheBackend(
                stringRedisTemplate,
                objectMapper,
                cacheProperties,
                redisCircuitBreaker,
                cacheMetrics);
    }

    @Bean
    public RedisMessageListenerContainer redisCacheInvalidationListenerContainer(
            RedisConnectionFactory connectionFactory,
            CacheProperties cacheProperties,
            CacheInvalidationService cacheInvalidationService,
            ObjectMapper objectMapper,
            CacheMetrics cacheMetrics) {

        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.setErrorHandler(ex ->
                log.warn("Redis Pub/Sub invalidation listener error: {}", ex.getMessage()));

        String channel = cacheProperties.getRedis().getInvalidationChannel();
        MessageListener listener = (message, pattern) -> {
            try {
                String payload = new String(message.getBody(), StandardCharsets.UTF_8);
                CacheInvalidationMessage parsed =
                        objectMapper.readValue(payload, CacheInvalidationMessage.class);
                cacheInvalidationService.onRemoteInvalidation(parsed);
            } catch (Exception ex) {
                cacheMetrics.recordError("pubsub", "l2_invalidation_listener");
                log.warn("Failed to process Redis cache invalidation message: {}", ex.getMessage());
            }
        };

        container.addMessageListener(listener, new ChannelTopic(channel));
        log.info("Subscribed to Redis cache invalidation channel '{}' (instanceId={})",
                channel, cacheInvalidationService.getInstanceId());
        return container;
    }

    private static Duration safeDuration(Duration value, Duration fallback) {
        return (value == null || value.isZero() || value.isNegative()) ? fallback : value;
    }
}
