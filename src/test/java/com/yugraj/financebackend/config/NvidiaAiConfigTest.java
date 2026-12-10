package com.yugraj.financebackend.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NvidiaAiConfigTest {

    @Test
    void initSanitizesLeakedPrefixesQuotesTrailingSlashAndBlankModel() {
        NvidiaAiConfig config = new NvidiaAiConfig();
        ReflectionTestUtils.setField(config, "apiKey", "\"NVIDIA_API_KEY=nvapi-secret-123\"");
        ReflectionTestUtils.setField(config, "baseUrl", "NVIDIA_BASE_URL=https://integrate.api.nvidia.com/v1/");
        ReflectionTestUtils.setField(config, "model", "   ");

        config.init();

        assertEquals("nvapi-secret-123", config.getApiKey());
        assertEquals("https://integrate.api.nvidia.com/v1", config.getBaseUrl());
        assertEquals(NvidiaAiConfig.DEFAULT_MODEL, config.getModel());
    }

    @Test
    void initSanitizesModelPrefix() {
        NvidiaAiConfig config = new NvidiaAiConfig();
        ReflectionTestUtils.setField(config, "apiKey", "nvapi-abc");
        ReflectionTestUtils.setField(config, "baseUrl", "https://integrate.api.nvidia.com/v1");
        ReflectionTestUtils.setField(config, "model", "NVIDIA_MODEL=google/gemma-3-12b-it");

        config.init();

        assertEquals("google/gemma-3-12b-it", config.getModel());
    }
}
