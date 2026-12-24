package com.oneseat.booking;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class InfrastructureIntegrationTest extends PostgresRedisIntegrationTest {

    static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.1.1");

    static {
        kafka.start();
    }

    @DynamicPropertySource
    static void registerKafkaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Test
    void shouldConnectToPostgreSQL() {
        Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        assertEquals(1, result);
    }

    @Test
    void shouldConnectToRedis() {
        String key = "day9:test:" + UUID.randomUUID();
        redisTemplate.opsForValue().set(key, "connected");
        String actualValue = redisTemplate.opsForValue().get(key);
        assertEquals("connected", actualValue);
        redisTemplate.delete(key);
    }

    @Test
    void shouldConnectToKafka() throws Exception {
        try (AdminClient adminClient = AdminClient.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers))) {
            var nodes = adminClient.describeCluster().nodes().get(15, TimeUnit.SECONDS);
            assertFalse(nodes.isEmpty());
        }
    }
}
