package com.example.ecommerce.dto;

public record ShippingAddressResponse(
        String recipientName,
        String phoneNumber,
        String addressLine1,
        String addressLine2,
        String city,
        String stateOrProvince,
        String postalCode,
        String country
) {
}
