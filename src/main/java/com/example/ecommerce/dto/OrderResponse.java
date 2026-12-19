package com.example.ecommerce.dto;

import com.example.ecommerce.entity.OrderStatus;
import com.example.ecommerce.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(
        Long id,
        OrderStatus status,
        PaymentStatus paymentStatus,
        List<OrderItemResponse> items,
        ShippingAddressResponse shippingAddress,
        BigDecimal totalAmount,
        Instant createdAt
) {
}
