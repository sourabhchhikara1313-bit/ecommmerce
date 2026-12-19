package com.example.ecommerce.controller;

import com.example.ecommerce.dto.OrderResponse;
import com.example.ecommerce.dto.PaymentInitiationResponse;
import com.example.ecommerce.dto.PaymentVerificationRequest;
import com.example.ecommerce.dto.ShippingAddressRequest;
import com.example.ecommerce.service.OrderService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Orders")
@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse checkout(Authentication authentication,
                                  @Valid @RequestBody ShippingAddressRequest shippingAddress) {
        return orderService.checkout(authentication.getName(), shippingAddress);
    }

    @GetMapping
    public List<OrderResponse> getOrders(Authentication authentication) {
        return orderService.findAll(authentication.getName());
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(Authentication authentication, @PathVariable Long id) {
        return orderService.findById(authentication.getName(), id);
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancelOrder(Authentication authentication, @PathVariable Long id) {
        return orderService.cancel(authentication.getName(), id);
    }

    @PostMapping("/{id}/payment")
    public PaymentInitiationResponse initiatePayment(Authentication authentication, @PathVariable Long id) {
        return orderService.initiatePayment(authentication.getName(), id);
    }

    @PostMapping("/{id}/payment/verify")
    public OrderResponse verifyPayment(Authentication authentication, @PathVariable Long id,
                                       @Valid @RequestBody PaymentVerificationRequest request) {
        return orderService.verifyPayment(authentication.getName(), id, request);
    }
}
