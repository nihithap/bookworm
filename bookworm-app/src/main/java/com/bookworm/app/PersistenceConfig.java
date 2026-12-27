package com.bookworm.app;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Entities and repositories live in the domain modules, so they are scanned from the common root package. Kept out of
 * {@link BookwormApplication} so web-layer test slices do not need a database.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan("com.bookworm")
@EnableJpaRepositories("com.bookworm")
@EnableJpaAuditing
class PersistenceConfig {
}
