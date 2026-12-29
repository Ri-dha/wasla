package iq.wasla.stats;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import iq.wasla.common.security.WaslaSecurityProperties;
import iq.wasla.profiles.Platform;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Which platform has which adapter. A real adapter is a {@link PlatformAdapter} bean; a platform
 * named in {@code wasla.stats.fake-platforms} gets the fake one, which the prod profile refuses
 * (ProdSecretsGuard).
 */
@Configuration(proxyBeanMethods = false)
class StatsConfig {

    private static final Logger log = LoggerFactory.getLogger(StatsConfig.class);

    /** Bean name of the executor that reads a post after its approval, off the request thread. */
    static final String POST_READ_EXECUTOR = "postReadExecutor";

    /** Small and bounded: when it is full {@code execute} throws, and the post is read by the daily run. */
    @Bean(POST_READ_EXECUTOR)
    ThreadPoolTaskExecutor postReadExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("post-read-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(200);
        return executor;
    }

    @Bean
    TokenCipher tokenCipher(StatsProperties properties) {
        return new TokenCipher(properties.tokenKey());
    }

    @Bean
    PlatformAdapters platformAdapters(ObjectProvider<PlatformAdapter> real, StatsProperties properties,
            WaslaSecurityProperties security, Clock clock) {
        List<PlatformAdapter> adapters = new ArrayList<>(real.orderedStream().toList());
        for (String name : properties.fakePlatforms()) {
            Platform platform = Platform.parse(name).orElseThrow(() -> new IllegalStateException(
                    "WASLA_FAKE_PLATFORMS names an unknown platform: " + name));
            adapters.add(new FakePlatformAdapter(platform, security.webBaseUrl(), clock));
        }
        PlatformAdapters registry = new PlatformAdapters(adapters);
        if (!properties.fakePlatforms().isEmpty()) {
            log.warn("The fake platform adapter is on for {}: its numbers are made up", properties.fakePlatforms());
        }
        return registry;
    }
}
