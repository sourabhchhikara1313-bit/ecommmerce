package com.example.ecommerce.service;

import com.example.ecommerce.dto.ShippingAddressRequest;
import com.example.ecommerce.entity.Cart;
import com.example.ecommerce.entity.CartItem;
import com.example.ecommerce.entity.OrderStatus;
import com.example.ecommerce.entity.PaymentStatus;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.repository.CartRepository;
import com.example.ecommerce.repository.OrderRepository;
import com.example.ecommerce.repository.ProductRepository;
import com.example.ecommerce.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceTest {

    @Test
    void checkoutPlacesCashOnDeliveryOrderWithoutStartingOnlinePayment() {
        String email = "customer@example.com";
        User user = new User();
        user.setEmail(email);

        Product product = new Product();
        product.setId(1L);
        product.setName("Desk lamp");
        product.setPrice(new BigDecimal("499.90"));
        product.setStockQuantity(2);

        CartItem cartItem = new CartItem();
        cartItem.setProduct(product);
        cartItem.setQuantity(1);
        Cart cart = new Cart();
        cart.getItems().add(cartItem);

        CartRepository cartRepository = mock(CartRepository.class);
        OrderRepository orderRepository = mock(OrderRepository.class);
        ProductRepository productRepository = mock(ProductRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        RazorpayClient razorpayClient = mock(RazorpayClient.class);

        when(cartRepository.findByUserEmailForUpdate(email)).thenReturn(Optional.of(cart));
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));
        when(productRepository.findByIdForUpdate(product.getId())).thenReturn(Optional.of(product));
        when(orderRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OrderService orderService = new OrderService(cartRepository, orderRepository, productRepository,
                userRepository, razorpayClient);
        var response = orderService.checkout(email, new ShippingAddressRequest(
                "Customer", "1234567890", "1 Main Street", null,
                "City", "State", "12345", "Country"));

        assertEquals(OrderStatus.PLACED, response.status());
        assertEquals(PaymentStatus.PENDING, response.paymentStatus());
        assertEquals(new BigDecimal("499.90"), response.totalAmount());
        verify(razorpayClient, never()).createOrder(anyLong(), anyString());
    }
}
