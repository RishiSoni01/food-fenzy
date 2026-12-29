package com.foodfenzy.restaurants;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ProductInput(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Size(max = 3000) String description,
    @NotNull @Digits(integer = 6, fraction = 2) @DecimalMin("0.01") @DecimalMax("999999.99")
        BigDecimal price,
    @Positive long categoryId,
    @NotBlank @Pattern(regexp = "(/images/[^\\s]+|https://[^\\s]+)") String imageUrl,
    boolean vegetarian,
    @Min(0) int stock,
    boolean archived) {}
