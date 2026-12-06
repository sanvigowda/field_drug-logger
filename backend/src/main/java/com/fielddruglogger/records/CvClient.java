package com.fielddruglogger.records;

import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fielddruglogger.profiles.Profile;

import tools.jackson.databind.JsonNode;

/** Calls the internal CV service's POST /analyze (contract: docs/step-5.md). */
@Component
public class CvClient {

    /** The CV service couldn't be reached or failed: the test is queued (PENDING). */
    public static class CvUnavailableException extends RuntimeException {
        public CvUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** The CV service refused this request (422): it's the input's fault, not the service's. */
    public static class CvRejectedException extends RuntimeException {
        public CvRejectedException(String message) {
            super(message);
        }
    }

    private final RestClient http;

    public CvClient(@Value("${app.cv-service.url}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public JsonNode analyze(Profile profile, byte[] photo, Double elapsedS, JsonNode roiHint) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("profile", Map.of("profile_id", profile.profileId(), "version", profile.version(),
                "mode", profile.mode().name(), "definition", profile.definition()));
        body.put("image_b64", Base64.getEncoder().encodeToString(photo));
        body.put("elapsed_s", elapsedS);
        body.put("roi_hint", roiHint);
        try {
            return http.post().uri("/analyze").body(body).retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 422 || e.getStatusCode().value() == 413) {
                throw new CvRejectedException(detail(e));
            }
            throw new CvUnavailableException("CV service answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            // Connection refused, timeout, or a 5xx answer.
            throw new CvUnavailableException(e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    private static String detail(HttpClientErrorException e) {
        String body = e.getResponseBodyAsString();
        return body.isBlank() ? e.getStatusText() : body;
    }
}
