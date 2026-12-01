package com.portfolio.cepfx.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FxConversionResponse(
        String from,
        String to,
        BigDecimal amount,
        BigDecimal rate,
        BigDecimal convertedAmount,
        LocalDate date
) {
}
