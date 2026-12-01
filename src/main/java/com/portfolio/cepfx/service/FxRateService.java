package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.FrankfurterFxClient;
import com.portfolio.cepfx.dto.FxConversionResponse;
import com.portfolio.cepfx.dto.FxRateResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class FxRateService {

    private static final Pattern ISO_CURRENCY = Pattern.compile("[A-Z]{3}");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000.00");
    private static final int MAX_INTEGER_DIGITS = 10;
    private static final int MAX_FRACTION_DIGITS = 6;

    private final FrankfurterFxClient fxClient;
    private final CacheManager cacheManager;
    private final SingleFlight<String, FxRateResponse> singleFlight = new SingleFlight<>();

    @Autowired
    public FxRateService(FrankfurterFxClient fxClient, CacheManager cacheManager) {
        this.fxClient = fxClient;
        this.cacheManager = cacheManager != null ? cacheManager : new NoOpCacheManager();
    }

    FxRateService(FrankfurterFxClient fxClient) {
        this(fxClient, new NoOpCacheManager());
    }

    public String normalizeCurrency(String code, String fieldName) {
        if (code == null || code.isBlank()) {
            throw new InvalidInputException(fieldName + " currency is required");
        }
        String upper = code.trim().toUpperCase(Locale.ROOT);
        if (!ISO_CURRENCY.matcher(upper).matches()) {
            throw new InvalidInputException(fieldName + " currency must be a 3-letter ISO code");
        }
        try {
            Currency.getInstance(upper);
        } catch (IllegalArgumentException ex) {
            throw new InvalidInputException(fieldName + " currency is not a valid ISO-4217 code: " + upper);
        }
        return upper;
    }

    public FxRateResponse getRate(String from, String to) {
        if (from.equals(to)) {
            return new FxRateResponse(from, to, BigDecimal.ONE, LocalDate.now());
        }
        String cacheKey = from + "->" + to;
        Cache cache = cacheManager.getCache("fx");
        if (cache != null) {
            FxRateResponse cached = cache.get(cacheKey, FxRateResponse.class);
            if (cached != null) {
                return cached;
            }
        }
        return singleFlight.execute(cacheKey, () -> {
            if (cache != null) {
                FxRateResponse cached = cache.get(cacheKey, FxRateResponse.class);
                if (cached != null) {
                    return cached;
                }
            }
            FxRateResponse fetched = fxClient.fetchRate(from, to);
            if (cache != null && fetched != null) {
                cache.put(cacheKey, fetched);
            }
            return fetched;
        });
    }

    public void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidInputException("Amount must be greater than zero");
        }
        int integerDigits = amount.precision() - amount.scale();
        if (integerDigits > MAX_INTEGER_DIGITS || amount.scale() > MAX_FRACTION_DIGITS
                || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidInputException("Amount must be at most 1000000000.00 with up to 6 decimal places");
        }
        if (amount.setScale(2, RoundingMode.HALF_UP).signum() <= 0) {
            throw new InvalidInputException("Amount must be at least 0.01 after rounding");
        }
    }

    public FxConversionResponse convertWithRate(FxRateResponse rateResponse, BigDecimal amount) {
        validateAmount(amount);
        BigDecimal normalizedAmount = amount.setScale(2, RoundingMode.HALF_UP);
        BigDecimal converted = normalizedAmount.multiply(rateResponse.rate()).setScale(2, RoundingMode.HALF_UP);
        return new FxConversionResponse(
                rateResponse.from(),
                rateResponse.to(),
                normalizedAmount,
                rateResponse.rate(),
                converted,
                rateResponse.date()
        );
    }
}
