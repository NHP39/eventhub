package com.eventbooking.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.filter.CorsFilter;

import static org.assertj.core.api.Assertions.assertThat;

class CorsConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(CorsConfig.class);

    @Test
    void keepsLocalCorsFilter() {
        context.run(application -> assertThat(application).hasSingleBean(CorsFilter.class));
    }

    @Test
    void disablesCorsFilterForAzureProfile() {
        context.withPropertyValues("spring.profiles.active=azure")
                .run(application -> assertThat(application).doesNotHaveBean(CorsFilter.class));
    }
}
