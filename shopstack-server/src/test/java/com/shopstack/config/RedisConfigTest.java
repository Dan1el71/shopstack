package com.shopstack.config;

import com.shopstack.model.Category;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * The cache must not trust polymorphic type metadata from Redis.
 */
class RedisConfigTest {

    @Test
    void categoriesAreStoredAsPlainJsonWithoutDefaultTyping() {
        RedisCacheManager manager = new RedisConfig()
                .cacheManager(mock(RedisConnectionFactory.class));
        manager.initializeCaches();
        RedisCache cache = (RedisCache) manager.getCache("categories");
        RedisCacheConfiguration categories = cache.getCacheConfiguration();

        Category category = new Category();
        category.setName("Books");
        ByteBuffer buffer = categories.getValueSerializationPair().write(List.of(category));
        String json = StandardCharsets.UTF_8.decode(buffer.duplicate()).toString();

        assertFalse(json.contains("@class"), "default typing must not be written to Redis");
        assertFalse(json.contains("java.util"), "type metadata must not be written to Redis");
        assertTrue(json.contains("Books"));

        Object restored = categories.getValueSerializationPair().read(buffer);
        assertInstanceOf(List.class, restored);
        assertInstanceOf(Category.class, ((List<?>) restored).getFirst());
    }

    @Test
    void userEntitiesAreNotCached() {
        RedisCacheManager manager = new RedisConfig()
                .cacheManager(mock(RedisConnectionFactory.class));

        assertFalse(manager.getCacheNames().contains("userPhotos"),
                "User entities carry the BCrypt hash and token version; they must not be cached");
    }
}
