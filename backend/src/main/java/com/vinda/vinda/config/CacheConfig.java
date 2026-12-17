package com.vinda.vinda.config;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Configuración de caché para la aplicación.
 * 
 * Aplica Repository Pattern con Caching para mejorar el rendimiento
 * de consultas frecuentes, especialmente roles de usuario.
 * 
 * Usa Redis si está configurado, sino usa ConcurrentMapCacheManager (en memoria).
 * Para producción, se recomienda usar Redis para cache distribuido.
 * 
 * Características:
 * - Serialización JSON optimizada con Jackson
 * - TTLs específicos por tipo de cache
 * - Manejo de errores graceful (no falla si Redis está caído)
 * - Connection pooling configurado
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {
    
    private static final Logger logger = LoggerFactory.getLogger(CacheConfig.class);

    @Value("${spring.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.redis.port:6379}")
    private int redisPort;

    @Value("${spring.redis.password:}")
    private String redisPassword;

    @Value("${spring.cache.type:simple}")
    private String cacheType;

    /**
     * Configuración de Redis Connection Factory.
     * Solo se crea si Redis está habilitado.
     */
    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
    public RedisConnectionFactory redisConnectionFactory() {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration();
        config.setHostName(redisHost);
        config.setPort(redisPort);
        if (redisPassword != null && !redisPassword.isEmpty()) {
            config.setPassword(redisPassword);
        }
        return new LettuceConnectionFactory(config);
    }

    /**
     * ObjectMapper personalizado para serialización Redis.
     * Incluye soporte para Java 8 Time API y type information.
     */
    private ObjectMapper redisObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        
        // Soporte para Java 8 Time API (LocalDateTime, etc.)
        mapper.registerModule(new JavaTimeModule());
        
        // Habilitar type information para deserialización correcta de polimorfismo
        mapper.activateDefaultTyping(
            BasicPolymorphicTypeValidator.builder()
                .allowIfBaseType(Object.class)
                .build(),
            ObjectMapper.DefaultTyping.NON_FINAL,
            JsonTypeInfo.As.PROPERTY
        );
        
        return mapper;
    }

    /**
     * Configuración de Redis Cache Manager con fallback automático.
     * Intenta usar Redis, si falla crea CacheManager in-memory.
     */
    @Bean
    @Primary
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis")
    public CacheManager redisCacheManager(RedisConnectionFactory redisConnectionFactory) {
        try {
            logger.info("Configurando Redis Cache Manager con TTLs personalizados");
            
            // Test connection
            redisConnectionFactory.getConnection().ping();
            logger.info("✓ Redis disponible en {}:{}", redisHost, redisPort);
            
            // Serializer con ObjectMapper personalizado
            GenericJackson2JsonRedisSerializer jsonSerializer = 
                new GenericJackson2JsonRedisSerializer(redisObjectMapper());
            
            // Default cache configuration
            RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                    .entryTtl(Duration.ofMinutes(5))
                    .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                    .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer))
                    .disableCachingNullValues();

            // Specific cache configurations with different TTLs
            Map<String, RedisCacheConfiguration> cacheConfigurations = new HashMap<>();
            
            // User accounts: 30 minutes (user data)
            cacheConfigurations.put("userAccounts", defaultConfig.entryTtl(Duration.ofMinutes(30)));
            
            // User active status: 5 minutes (frequently checked)
            cacheConfigurations.put("userActiveStatus", defaultConfig.entryTtl(Duration.ofMinutes(5)));
            
            // User roles: 1 hour (less frequently changed)
            cacheConfigurations.put("userRoles", defaultConfig.entryTtl(Duration.ofHours(1)));
            
            // User role assignments: 1 hour
            cacheConfigurations.put("userRoleAssignments", defaultConfig.entryTtl(Duration.ofHours(1)));
            
            // Professional profiles: 30 minutes
            cacheConfigurations.put("professionalProfiles", defaultConfig.entryTtl(Duration.ofMinutes(30)));
            
            // Company configurations: 1 hour (rarely changed)
            cacheConfigurations.put("companyConfigurations", defaultConfig.entryTtl(Duration.ofHours(1)));
            
            // Token blacklist: Until token expiration (handled by TokenBlacklistService)
            cacheConfigurations.put("tokenBlacklist", defaultConfig.entryTtl(Duration.ofDays(7)));

            // Holidays: 30 days (feriados no cambian; se invalida al cambiar país/año)
            cacheConfigurations.put("holidays", defaultConfig.entryTtl(Duration.ofDays(30)));

            // Plan capacities (Pricing V4 — D6.1): 1h TTL.
            // Valores estáticos derivados de SubscriptionPlan enum; cambian solo con redeploy.
            cacheConfigurations.put("planCapacities", defaultConfig.entryTtl(Duration.ofHours(1)));

            RedisCacheManager cacheManager = RedisCacheManager.builder(redisConnectionFactory)
                    .cacheDefaults(defaultConfig)
                    .withInitialCacheConfigurations(cacheConfigurations)
                    .transactionAware()
                    .build();
            
            logger.info("✓ Redis Cache Manager configurado exitosamente con {} caches personalizados", 
                        cacheConfigurations.size());
            
            return cacheManager;
            
        } catch (Exception e) {
            logger.error("⚠️ Redis no disponible: {}. Fallback a cache in-memory", e.getMessage());
            logger.warn("⚠️ PRODUCCIÓN: Cache distribuido NO activo, escalabilidad horizontal limitada");
            return simpleCacheManager();
        }
    }
    
    /**
     * Manejo de errores de cache.
     * Si Redis falla, la aplicación continúa funcionando (sin cache).
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, org.springframework.cache.Cache cache, Object key) {
                logger.error("Error al obtener del cache '{}' con key '{}': {}", 
                            cache.getName(), key, exception.getMessage());
                // No propagar la excepción - la aplicación continúa sin cache
            }

            @Override
            public void handleCachePutError(RuntimeException exception, org.springframework.cache.Cache cache, Object key, Object value) {
                logger.error("Error al guardar en cache '{}' con key '{}': {}", 
                            cache.getName(), key, exception.getMessage());
                // No propagar la excepción
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, org.springframework.cache.Cache cache, Object key) {
                logger.error("Error al evict del cache '{}' con key '{}': {}", 
                            cache.getName(), key, exception.getMessage());
                // No propagar la excepción
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, org.springframework.cache.Cache cache) {
                logger.error("Error al limpiar cache '{}': {}", 
                            cache.getName(), exception.getMessage());
                // No propagar la excepción
            }
        };
    }

    /**
     * Fallback CacheManager usando memoria (ConcurrentMapCacheManager).
     * Se usa cuando Redis no está configurado o disponible.
     * ⚠️ LIMITACIÓN: No compartido entre instancias, sin TTL automático.
     *
     * WAVE-B4 fix CAT09-P-009 (audit 2026-04-25): added "userAccounts" + "holidays" explicitly
     * (they were previously created on-the-fly via @Cacheable annotations on services, which works
     * by coincidence but isn't reflected in the configured names list — caused TTL config drift).
     */
    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "simple", matchIfMissing = true)
    public CacheManager simpleCacheManager() {
        logger.info("✓ Usando cache in-memory (simple) - OK para dev/test, NO para prod multi-instancia");
        return new ConcurrentMapCacheManager(
                "userAccounts",
                "userRoles",
                "userRoleAssignments",
                "professionalProfiles",
                "companyConfigurations",
                "tokenBlacklist",
                "userActiveStatus",
                "holidays",
                // Pricing V4 (D6.1 2026-04-28): cache de PlanCapacityLimits por SubscriptionPlan.
                // Valores estáticos (cambian solo con redeploy); TTL emulada via sweep 30min.
                "planCapacities"
        );
    }

    /**
     * WAVE-B4 fix CAT09-P-009 (audit 2026-04-25): scheduled eviction for in-memory simple-cache mode.
     * ConcurrentMapCacheManager has NO TTL — keys live forever, leaking memory under churn.
     * This sweeper clears all caches every 30 minutes, matching the most aggressive TTL of the
     * Redis profile (userActiveStatus = 5min would be ideal but a 30-min sweep balances cache
     * effectiveness vs memory bound; tighter intervals defeat the cache).
     *
     * Conditional on simple-cache mode: when Redis is active, native TTL handles eviction so this
     * scheduler is not registered.
     */
    @org.springframework.context.annotation.Configuration
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            name = "spring.cache.type", havingValue = "simple", matchIfMissing = true)
    public static class SimpleCacheEvictionScheduler {

        private static final Logger schedLogger = LoggerFactory.getLogger(SimpleCacheEvictionScheduler.class);
        private final CacheManager cacheManager;

        public SimpleCacheEvictionScheduler(CacheManager cacheManager) {
            this.cacheManager = cacheManager;
        }

        // Every 30 min — bounded memory growth without nuking the cache too often.
        @org.springframework.scheduling.annotation.Scheduled(fixedRate = 30L * 60L * 1000L)
        public void sweepSimpleCaches() {
            int cleared = 0;
            for (String cacheName : cacheManager.getCacheNames()) {
                org.springframework.cache.Cache c = cacheManager.getCache(cacheName);
                if (c != null) {
                    c.clear();
                    cleared++;
                }
            }
            schedLogger.debug("[CacheSweeper] Cleared {} simple caches (TTL emulation)", cleared);
        }
    }
}

