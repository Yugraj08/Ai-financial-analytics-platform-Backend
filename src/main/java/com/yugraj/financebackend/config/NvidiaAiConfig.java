package com.yugraj.financebackend.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Configuration for NVIDIA NIM AI integration.
 * Reads API credentials from environment variables via application.properties.
 */
@Configuration
@Slf4j
public class NvidiaAiConfig {

    public static final String DEFAULT_BASE_URL = "https://integrate.api.nvidia.com/v1";
    public static final String DEFAULT_MODEL = "nvidia/nemotron-3.5-lightning-30b-a3b";

    @Value("${nvidia.api.key:}")
    private String apiKey;

    @Value("${nvidia.api.base-url:" + DEFAULT_BASE_URL + "}")
    private String baseUrl;

    @Value("${nvidia.api.model:" + DEFAULT_MODEL + "}")
    private String model;

    /**
     * Validate and sanitize config values on startup.
     * Fixes common mistakes like env var name leaking into the value or accidental quotes.
     */
    @PostConstruct
    public void init() {
        baseUrl = sanitizeUrl(baseUrl);
        apiKey = sanitizeValue(apiKey);
        model = sanitizeModel(model);

        log.info("NVIDIA AI Config: baseUrl='{}', model='{}', apiKeySet={}",
                baseUrl, model, (apiKey != null && !apiKey.isBlank()));
    }

    private String sanitizeValue(String raw) {
        if (raw == null) {
            return "";
        }
        String value = stripQuotes(raw.trim());
        int eqIndex = value.indexOf('=');
        if (eqIndex > 0) {
            String prefix = value.substring(0, eqIndex).trim();
            if (prefix.matches("[A-Z0-9_]+")) {
                String afterEq = stripQuotes(value.substring(eqIndex + 1).trim());
                if (!afterEq.isEmpty()) {
                    log.warn("Sanitized NVIDIA config value (removed '{}' prefix)", prefix);
                    value = afterEq;
                }
            }
        }
        return value;
    }

    private String sanitizeUrl(String raw) {
        String value = sanitizeValue(raw);
        if (!value.startsWith("http")) {
            int httpsIndex = value.indexOf("https://");
            int httpIndex = value.indexOf("http://");
            int startIndex = Math.max(httpsIndex, httpIndex);

            if (startIndex >= 0) {
                String original = value;
                value = value.substring(startIndex);
                log.warn("Sanitized NVIDIA base URL: '{}' → '{}'", original, value);
            } else {
                log.warn("NVIDIA base URL doesn't start with http(s)://: '{}'. Using default.", value);
                value = DEFAULT_BASE_URL;
            }
        }
        if (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private String sanitizeModel(String raw) {
        String value = sanitizeValue(raw);
        if (value.isBlank()) {
            log.warn("NVIDIA model is blank. Using default '{}'.", DEFAULT_MODEL);
            return DEFAULT_MODEL;
        }
        return value;
    }

    private String stripQuotes(String value) {
        if (value.length() >= 2 &&
                ((value.startsWith("\"") && value.endsWith("\"")) ||
                 (value.startsWith("'") && value.endsWith("'")))) {
            return value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    /**
     * RestTemplate with explicit timeouts for NVIDIA NIM API calls.
     */
    @Bean(name = "nvidiaRestTemplate")
    public RestTemplate nvidiaRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(30_000);
        factory.setReadTimeout(60_000);
        return new RestTemplate(factory);
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getModel() {
        return model;
    }
}
