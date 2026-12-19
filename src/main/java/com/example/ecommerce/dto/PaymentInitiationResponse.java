package com.example.ecommerce.dto;

public record PaymentInitiationResponse(
        Long orderId,
        String keyId,
        String gatewayOrderId,
        long amount,
        String currency
) {
}
