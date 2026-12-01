package com.portfolio.cepfx.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FxRateResponse(
        String from,
        String to,
        BigDecimal rate,
        LocalDate date
) {
}
