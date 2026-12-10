package com.yugraj.financebackend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugraj.financebackend.config.NvidiaAiConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.*;

/**
 * Client for communicating with NVIDIA NIM API.
 * Uses the OpenAI-compatible chat completions endpoint.
 */
@Component
@Slf4j
public class NvidiaAiClient {

    private final RestTemplate restTemplate;
    private final NvidiaAiConfig config;
    private final ObjectMapper objectMapper;

    /** Constructor uses @Qualifier to inject the NVIDIA-specific RestTemplate (incompatible with @RequiredArgsConstructor). */
    public NvidiaAiClient(
            @Qualifier("nvidiaRestTemplate") RestTemplate restTemplate,
            NvidiaAiConfig config) {
        this.restTemplate = restTemplate;
        this.config = config;
        this.objectMapper = new ObjectMapper();
    }

    public String chat(String systemPrompt, String userMessage) {
        String apiKey = config.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            log.error("NVIDIA API key is NOT configured! Set the NVIDIA_API_KEY environment variable.");
            return "The AI service is not configured yet. Please ask the administrator to set the NVIDIA_API_KEY environment variable.";
        }

        String url = config.getBaseUrl() + "/chat/completions";
        String model = config.getModel();
        log.info("NVIDIA NIM request: url={}, model={}, apiKeyLength={}",
                url, model, apiKey.length());

        try {
            return executeWithModelFallback(url, apiKey, model, systemPrompt, userMessage);

        } catch (HttpClientErrorException e) {
            log.error("NVIDIA NIM 4xx error: status={}, body={}",
                    e.getStatusCode(), e.getResponseBodyAsString());
            return handleHttpError(e.getStatusCode().value(), e.getResponseBodyAsString());

        } catch (HttpServerErrorException e) {
            log.error("NVIDIA NIM 5xx error: status={}, body={}",
                    e.getStatusCode(), e.getResponseBodyAsString());
            return "The AI service is experiencing server issues. Please try again in a few minutes.";

        } catch (ResourceAccessException e) {
            log.error("NVIDIA NIM connection failed: {}", e.getMessage());
            return "Could not connect to the AI service. The server may be starting up — please try again in 30 seconds.";

        } catch (Exception e) {
            log.error("Unexpected error during AI chat: class={}, message={}",
                    e.getClass().getSimpleName(), e.getMessage(), e);
            return "AI error: [" + e.getClass().getSimpleName() + "] " + e.getMessage();
        }
    }

    private String executeWithModelFallback(
            String url, String apiKey, String model, String systemPrompt, String userMessage) throws Exception {
        try {
            return sendChatRequest(url, apiKey, model, systemPrompt, userMessage);
        } catch (HttpClientErrorException e) {
            int status = e.getStatusCode().value();
            if ((status == 404 || status == 410) && !NvidiaAiConfig.DEFAULT_MODEL.equals(model)) {
                log.warn("NVIDIA model '{}' returned HTTP {}; retrying with fallback model '{}'",
                        model, status, NvidiaAiConfig.DEFAULT_MODEL);
                return sendChatRequest(url, apiKey, NvidiaAiConfig.DEFAULT_MODEL, systemPrompt, userMessage);
            }
            throw e;
        }
    }

    private String sendChatRequest(
            String url, String apiKey, String model, String systemPrompt, String userMessage) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userMessage)
        ));
        body.put("temperature", 0.3);
        body.put("max_tokens", 2048);
        body.put("top_p", 0.9);

        String jsonBody = objectMapper.writeValueAsString(body);
        HttpEntity<String> request = new HttpEntity<>(jsonBody, headers);

        log.info("Sending request to NVIDIA NIM (model={})...", model);
        ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, request, String.class
        );
        log.info("NVIDIA NIM response status: {}", response.getStatusCode());

        return extractResponseText(response.getBody());
    }

    private String handleHttpError(int status, String responseBody) {
        return switch (status) {
            case 401 -> "AI service authentication failed. The API key may be invalid or expired. " +
                    "Please check the NVIDIA_API_KEY environment variable.";
            case 403 -> "Access denied by the AI service. The API key may not have permission for this model.";
            case 404, 410 -> {
                String model = config.getModel();
                yield "AI model '" + model + "' is unavailable or deprecated. Please update the NVIDIA_MODEL environment variable. " +
                        "Check available models at build.nvidia.com.";
            }
            case 422 -> "The AI request was invalid. Details: " + extractErrorMessage(responseBody);
            case 429 -> "AI service rate limit reached. Please wait a moment and try again.";
            default -> "AI service error (HTTP " + status + "): " + extractErrorMessage(responseBody);
        };
    }

    private String extractErrorMessage(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            if (root.has("detail")) {
                return root.get("detail").asText();
            }
            if (root.has("error") && root.get("error").has("message")) {
                return root.get("error").get("message").asText();
            }
            return responseBody.length() > 200 ? responseBody.substring(0, 200) : responseBody;
        } catch (Exception e) {
            return responseBody != null && responseBody.length() > 200
                    ? responseBody.substring(0, 200) : String.valueOf(responseBody);
        }
    }

    private String extractResponseText(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode choices = root.path("choices");

            if (choices.isArray() && !choices.isEmpty()) {
                JsonNode firstChoice = choices.get(0);
                JsonNode contentNode = firstChoice.path("message").path("content");

                if (contentNode.isTextual()) {
                    String content = contentNode.asText().trim();
                    if (!content.isEmpty()) {
                        log.info("Successfully extracted AI response ({} chars)", content.length());
                        return content;
                    }
                }

                String finishReason = firstChoice.path("finish_reason").asText("");
                log.warn("NVIDIA response contained empty/null content (finish_reason='{}'): {}",
                        finishReason, responseBody);
                if ("length".equalsIgnoreCase(finishReason)) {
                    return "The AI response was cut off before completing. Please ask a shorter or more specific question.";
                }
                return "Received an empty response from the AI. Please try again.";
            }

            log.warn("Unexpected NVIDIA response format: {}", responseBody);
            return "Received an unexpected response from the AI. Please try again.";

        } catch (Exception e) {
            log.error("Failed to parse NVIDIA response: {}", e.getMessage());
            return "Failed to process the AI response. Please try again.";
        }
    }
}
