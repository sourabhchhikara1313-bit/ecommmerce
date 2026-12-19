package com.example.ecommerce.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductRequestValidationTest {

    private static Validator validator;
    private static AutoCloseable validatorFactory;

    @BeforeAll
    static void setUpValidator() {
        var factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
        validatorFactory = factory::close;
    }

    @AfterAll
    static void closeValidatorFactory() throws Exception {
        validatorFactory.close();
    }

    @Test
    void acceptsValidProductRequest() {
        ProductRequest request = new ProductRequest(
                "Desk lamp", "Adjustable LED lamp", new BigDecimal("29.99"), 12,
                "https://example.com/lamp.jpg", 3L);

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsPriceWithMoreThanTwoDecimalPlaces() {
        ProductRequest request = new ProductRequest(
                "Desk lamp", null, new BigDecimal("29.999"), 12, null, 3L);

        var violations = validator.validate(request);

        assertEquals(1, violations.size());
        assertEquals("price", violations.iterator().next().getPropertyPath().toString());
    }

    @Test
    void rejectsNonPositiveCategoryId() {
        ProductRequest request = new ProductRequest(
                "Desk lamp", null, new BigDecimal("29.99"), 12, null, 0L);

        var violations = validator.validate(request);

        assertEquals(1, violations.size());
        assertEquals("categoryId", violations.iterator().next().getPropertyPath().toString());
    }
}
