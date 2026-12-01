package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.FrankfurterFxClient;
import com.portfolio.cepfx.dto.FxConversionResponse;
import com.portfolio.cepfx.dto.FxRateResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Pattern;

@Service
public class FxRateService {

    private static final Pattern ISO_CURRENCY = Pattern.compile("[A-Z]{3}");
    private final FrankfurterFxClient fxClient;

    public FxRateService(FrankfurterFxClient fxClient) {
        this.fxClient = fxClient;
    }

    public String normalizeCurrency(String code, String fieldName) {
        if (code == null || code.isBlank()) {
            throw new InvalidInputException(fieldName + " currency is required");
        }
        String upper = code.trim().toUpperCase();
        if (!ISO_CURRENCY.matcher(upper).matches()) {
            throw new InvalidInputException(fieldName + " currency must be a 3-letter ISO code");
        }
        return upper;
    }

    @Cacheable(cacheNames = "fx", key = "#from + '->' + #to")
    public FxRateResponse getRate(String from, String to) {
        if (from.equals(to)) {
            return new FxRateResponse(from, to, BigDecimal.ONE, LocalDate.now());
        }
        return fxClient.fetchRate(from, to);
    }

    public FxConversionResponse convertWithRate(FxRateResponse rateResponse, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidInputException("Amount must be greater than zero");
        }
        BigDecimal converted = amount.multiply(rateResponse.rate()).setScale(2, RoundingMode.HALF_UP);
        return new FxConversionResponse(
                rateResponse.from(),
                rateResponse.to(),
                amount.setScale(2, RoundingMode.HALF_UP),
                rateResponse.rate(),
                converted,
                rateResponse.date()
        );
    }
}
