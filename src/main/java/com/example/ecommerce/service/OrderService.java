package com.example.ecommerce.service;

import com.example.ecommerce.dto.OrderItemResponse;
import com.example.ecommerce.dto.PaymentInitiationResponse;
import com.example.ecommerce.dto.PaymentVerificationRequest;
import com.example.ecommerce.dto.OrderResponse;
import com.example.ecommerce.dto.ShippingAddressRequest;
import com.example.ecommerce.dto.ShippingAddressResponse;
import com.example.ecommerce.entity.*;
import com.example.ecommerce.repository.CartRepository;
import com.example.ecommerce.repository.OrderRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.List;

@Service
public class OrderService {

    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final RazorpayClient razorpayClient;

    public OrderService(CartRepository cartRepository, OrderRepository orderRepository,
                        ProductRepository productRepository, UserRepository userRepository,
                        RazorpayClient razorpayClient) {
        this.cartRepository = cartRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.razorpayClient = razorpayClient;
    }

    @Transactional
    public OrderResponse checkout(String email, ShippingAddressRequest shippingAddress) {
        Cart cart = cartRepository.findByUserEmailForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Cart is empty"));
        if (cart.getItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart is empty");
        }
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        CustomerOrder order = new CustomerOrder();
        order.setUser(user);
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setRecipientName(shippingAddress.recipientName().trim());
        order.setPhoneNumber(shippingAddress.phoneNumber().trim());
        order.setAddressLine1(shippingAddress.addressLine1().trim());
        order.setAddressLine2(cleanOptional(shippingAddress.addressLine2()));
        order.setCity(shippingAddress.city().trim());
        order.setStateOrProvince(shippingAddress.stateOrProvince().trim());
        order.setPostalCode(shippingAddress.postalCode().trim());
        order.setCountry(shippingAddress.country().trim());
        BigDecimal total = BigDecimal.ZERO;

        // Lock product rows in ID order so concurrent checkouts cannot oversell stock.
        List<CartItem> cartItems = cart.getItems().stream()
                .sorted((left, right) -> left.getProduct().getId().compareTo(right.getProduct().getId()))
                .toList();
        for (CartItem cartItem : cartItems) {
            Product product = productRepository.findByIdForUpdate(cartItem.getProduct().getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                            "A product in the cart is no longer available"));
            int quantity = cartItem.getQuantity();
            if (!product.isActive()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        product.getName() + " is no longer available");
            }
            if (product.getStockQuantity() < quantity) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Only " + product.getStockQuantity() + " in stock for " + product.getName());
            }

            BigDecimal unitPrice = product.getPrice();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
            OrderItem orderItem = new OrderItem();
            orderItem.setOrder(order);
            orderItem.setProduct(product);
            orderItem.setProductName(product.getName());
            orderItem.setUnitPrice(unitPrice);
            orderItem.setQuantity(quantity);
            order.getItems().add(orderItem);
            total = total.add(lineTotal);
            product.setStockQuantity(product.getStockQuantity() - quantity);
        }

        order.setTotalAmount(total);
        CustomerOrder saved = orderRepository.save(order);
        cart.getItems().clear();
        cartRepository.save(cart);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findAll(String email) {
        return orderRepository.findAllByUserEmailOrderByCreatedAtDesc(email).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse findById(String email, Long id) {
        CustomerOrder order = orderRepository.findByIdAndUserEmail(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        return toResponse(order);
    }

    @Transactional
    public OrderResponse cancel(String email, Long id) {
        CustomerOrder order = orderRepository.findByIdAndUserEmailForUpdate(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT
                && order.getStatus() != OrderStatus.PLACED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This order can no longer be cancelled");
        }
        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Paid orders cannot be cancelled");
        }
        if (order.getGatewayOrderId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cancel the order before starting payment");
        }

        List<OrderItem> items = order.getItems().stream()
                .filter(item -> item.getProduct() != null)
                .sorted((left, right) -> left.getProduct().getId().compareTo(right.getProduct().getId()))
                .toList();
        for (OrderItem item : items) {
            Product product = productRepository.findByIdForUpdate(item.getProduct().getId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                            "A product from this order no longer exists"));
            product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
        }

        order.setStatus(OrderStatus.CANCELLED);
        order.setPaymentStatus(PaymentStatus.CANCELLED);
        return toResponse(orderRepository.save(order));
    }

    @Transactional
    public PaymentInitiationResponse initiatePayment(String email, Long id) {
        CustomerOrder order = orderRepository.findByIdAndUserEmailForUpdate(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT
                || order.getPaymentStatus() != PaymentStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This order is not awaiting payment");
        }

        if (order.getGatewayOrderId() == null) {
            long amount = order.getTotalAmount().movePointRight(2).longValueExact();
            RazorpayClient.GatewayOrder gatewayOrder = razorpayClient.createOrder(amount, "ord_" + order.getId());
            order.setGatewayOrderId(gatewayOrder.id());
            orderRepository.save(order);
        }
        return new PaymentInitiationResponse(order.getId(), razorpayClient.getKeyId(),
                order.getGatewayOrderId(), order.getTotalAmount().movePointRight(2).longValueExact(), "INR");
    }

    @Transactional
    public OrderResponse verifyPayment(String email, Long id, PaymentVerificationRequest request) {
        CustomerOrder order = orderRepository.findByIdAndUserEmailForUpdate(id, email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT
                || order.getPaymentStatus() != PaymentStatus.PENDING
                || order.getGatewayOrderId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This order is not awaiting payment");
        }
        if (!order.getGatewayOrderId().equals(request.razorpayOrderId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Payment order does not match this order");
        }
        if (!verifySignature(order.getGatewayOrderId(), request.razorpayPaymentId(),
                request.razorpaySignature(), razorpayClient.getKeySecret())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment signature");
        }

        RazorpayClient.GatewayPayment payment = razorpayClient.fetchPayment(request.razorpayPaymentId());
        long expectedAmount = order.getTotalAmount().movePointRight(2).longValueExact();
        if (!order.getGatewayOrderId().equals(payment.orderId())
                || payment.amount() != expectedAmount
                || !"INR".equals(payment.currency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Payment details do not match this order");
        }
        if (!"captured".equals(payment.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Payment has not been captured yet");
        }

        order.setGatewayPaymentId(payment.id());
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setStatus(OrderStatus.PLACED);
        return toResponse(orderRepository.save(order));
    }

    private boolean verifySignature(String gatewayOrderId, String paymentId,
                                    String suppliedSignature, String secret) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = hmac.doFinal((gatewayOrderId + "|" + paymentId)
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder expected = new StringBuilder();
            for (byte value : digest) {
                expected.append(String.format("%02x", value));
            }
            return MessageDigest.isEqual(expected.toString().getBytes(StandardCharsets.US_ASCII),
                    suppliedSignature.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not verify payment signature", ex);
        }
    }

    private OrderResponse toResponse(CustomerOrder order) {
        List<OrderItemResponse> items = order.getItems().stream().map(item -> new OrderItemResponse(
                item.getProduct() == null ? null : item.getProduct().getId(),
                item.getProductName(), item.getUnitPrice(), item.getQuantity(),
                item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()))
        )).toList();
        ShippingAddressResponse shippingAddress = new ShippingAddressResponse(
                order.getRecipientName(), order.getPhoneNumber(), order.getAddressLine1(),
                order.getAddressLine2(), order.getCity(), order.getStateOrProvince(),
                order.getPostalCode(), order.getCountry());
        return new OrderResponse(order.getId(), order.getStatus(), order.getPaymentStatus(), items, shippingAddress,
                order.getTotalAmount(), order.getCreatedAt());
    }

    private String cleanOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
