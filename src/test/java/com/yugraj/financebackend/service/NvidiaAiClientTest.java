package com.yugraj.financebackend.service;

import com.yugraj.financebackend.config.NvidiaAiConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class NvidiaAiClientTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer mockServer;
    private NvidiaAiConfig config;
    private NvidiaAiClient client;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        mockServer = MockRestServiceServer.createServer(restTemplate);
        config = new NvidiaAiConfig();
        ReflectionTestUtils.setField(config, "apiKey", "nvapi-test-key");
        ReflectionTestUtils.setField(config, "baseUrl", NvidiaAiConfig.DEFAULT_BASE_URL);
        ReflectionTestUtils.setField(config, "model", NvidiaAiConfig.DEFAULT_MODEL);
        config.init();
        client = new NvidiaAiClient(restTemplate, config);
    }

    @Test
    void returnsMissingKeyMessageWithoutCallingApi() {
        ReflectionTestUtils.setField(config, "apiKey", "");

        String reply = client.chat("system", "hello");

        assertEquals(
                "The AI service is not configured yet. Please ask the administrator to set the NVIDIA_API_KEY environment variable.",
                reply
        );
        mockServer.verify();
    }

    @Test
    void extractsTrimmedContentFromValidResponse() {
        mockServer.expect(requestTo("https://integrate.api.nvidia.com/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":"  Your spending is ₹1,200.  "},"finish_reason":"stop"}]}
                        """,
                        MediaType.APPLICATION_JSON
                ));

        String reply = client.chat("system", "How much did I spend?");

        assertEquals("Your spending is ₹1,200.", reply);
        mockServer.verify();
    }

    @Test
    void doesNotReturnLiteralNullStringWhenContentIsJsonNull() {
        mockServer.expect(requestTo("https://integrate.api.nvidia.com/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":null,"reasoning_content":"thinking..."},"finish_reason":"length"}]}
                        """,
                        MediaType.APPLICATION_JSON
                ));

        String reply = client.chat("system", "Analyze my budget");

        assertFalse("null".equalsIgnoreCase(reply));
        assertEquals(
                "The AI response was cut off before completing. Please ask a shorter or more specific question.",
                reply
        );
        mockServer.verify();
    }

    @Test
    void fallsBackToDefaultModelWhenConfiguredModelReturns404() {
        ReflectionTestUtils.setField(config, "model", "nvidia/nemotron-3-super-120b-a12b");
        config.init();

        mockServer.expect(requestTo("https://integrate.api.nvidia.com/v1/chat/completions"))
                .andExpect(content().string(containsString("nvidia/nemotron-3-super-120b-a12b")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"detail\":\"Not found\"}"));

        mockServer.expect(requestTo("https://integrate.api.nvidia.com/v1/chat/completions"))
                .andExpect(content().string(containsString(NvidiaAiConfig.DEFAULT_MODEL)))
                .andRespond(withSuccess(
                        """
                        {"choices":[{"message":{"content":"Fallback model succeeded."},"finish_reason":"stop"}]}
                        """,
                        MediaType.APPLICATION_JSON
                ));

        String reply = client.chat("system", "Summarize my expenses");

        assertEquals("Fallback model succeeded.", reply);
        mockServer.verify();
    }
}
