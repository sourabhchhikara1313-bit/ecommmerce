package com.example.ecommerce.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@Component
public class RazorpayClient {

    private final RestClient restClient = RestClient.builder()
            .baseUrl("https://api.razorpay.com/v1")
            .build();

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    public String getKeyId() {
        ensureConfigured();
        return keyId;
    }

    public String getKeySecret() {
        ensureConfigured();
        return keySecret;
    }

    public GatewayOrder createOrder(long amount, String receipt) {
        ensureConfigured();
        try {
            GatewayOrder response = restClient.post()
                    .uri("/orders")
                    .headers(headers -> headers.setBasicAuth(keyId, keySecret))
                    .body(Map.of("amount", amount, "currency", "INR", "receipt", receipt))
                    .retrieve()
                    .body(GatewayOrder.class);
            if (response == null || response.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Payment provider returned an invalid order response");
            }
            return response;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not create payment with provider", ex);
        }
    }

    public GatewayPayment fetchPayment(String paymentId) {
        ensureConfigured();
        try {
            GatewayPayment response = restClient.get()
                    .uri("/payments/{paymentId}", paymentId)
                    .retrieve()
                    .body(GatewayPayment.class);
            if (response == null || response.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Payment provider returned an invalid payment response");
            }
            return response;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not verify payment with provider", ex);
        }
    }

    private void ensureConfigured() {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment provider is not configured");
        }
    }

    public record GatewayOrder(String id) {
    }

    public record GatewayPayment(
            String id,
            @JsonProperty("order_id") String orderId,
            long amount,
            String currency,
            String status
    ) {
    }
}
