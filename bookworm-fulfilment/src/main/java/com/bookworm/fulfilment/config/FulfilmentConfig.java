package com.bookworm.fulfilment.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(FulfilmentProperties.class)
public class FulfilmentConfig {
}
