package com.paperx.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class LocalConfigurationTest {
    @Test
    void baseConfigurationDefaultsToLocalProfile() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        MutablePropertySources sources = new MutablePropertySources();
        loader.load("application", new ClassPathResource("application.yml"))
                .forEach(sources::addLast);

        String defaultProfile = new PropertySourcesPropertyResolver(sources)
                .getProperty("spring.profiles.default");

        assertThat(defaultProfile).isEqualTo("local");
    }

    @Test
    void localProfileProvidesDevelopmentInternalToken() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        MutablePropertySources sources = new MutablePropertySources();
        loader.load("application", new ClassPathResource("application.yml"))
                .forEach(sources::addLast);
        loader.load("application-local", new ClassPathResource("application-local.yml"))
                .forEach(sources::addFirst);

        String token = new PropertySourcesPropertyResolver(sources)
                .getRequiredProperty("paperx.internal-token");

        assertThat(token).isEqualTo("paperx-local-development-token");
    }

    @Test
    void localProfileDoesNotOverrideEnvironmentBackedAgentConfiguration() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        MutablePropertySources sources = new MutablePropertySources();
        loader.load("application-local", new ClassPathResource("application-local.yml"))
                .forEach(sources::addFirst);

        PropertySourcesPropertyResolver resolver = new PropertySourcesPropertyResolver(sources);

        assertThat(resolver.getProperty("paperx.ai-service.base-url")).isNull();
        assertThat(resolver.getProperty("paperx.ai-service.timeout")).isNull();
    }
}
