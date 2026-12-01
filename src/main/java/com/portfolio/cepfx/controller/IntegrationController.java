package com.portfolio.cepfx.controller;

import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.dto.FxConversionResponse;
import com.portfolio.cepfx.dto.FxRateResponse;
import com.portfolio.cepfx.service.CepService;
import com.portfolio.cepfx.service.FxRateService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
public class IntegrationController {

    private final CepService cepService;
    private final FxRateService fxRateService;

    public IntegrationController(CepService cepService, FxRateService fxRateService) {
        this.cepService = cepService;
        this.fxRateService = fxRateService;
    }

    @GetMapping("/cep/{cep}")
    public ResponseEntity<AddressResponse> lookupCep(@PathVariable String cep) {
        String normalized = cepService.normalizeAndValidate(cep);
        return ResponseEntity.ok(cepService.lookupByNormalizedCep(normalized));
    }

    @GetMapping("/fx/rate")
    public ResponseEntity<FxRateResponse> getRate(
            @RequestParam String from,
            @RequestParam String to
    ) {
        String normalizedFrom = fxRateService.normalizeCurrency(from, "from");
        String normalizedTo = fxRateService.normalizeCurrency(to, "to");
        if (normalizedFrom.equals(normalizedTo)) {
            return ResponseEntity.ok(new FxRateResponse(normalizedFrom, normalizedTo, BigDecimal.ONE, LocalDate.now()));
        }
        return ResponseEntity.ok(fxRateService.getRate(normalizedFrom, normalizedTo));
    }

    @GetMapping("/fx/convert")
    public ResponseEntity<FxConversionResponse> convert(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam BigDecimal amount
    ) {
        String normalizedFrom = fxRateService.normalizeCurrency(from, "from");
        String normalizedTo = fxRateService.normalizeCurrency(to, "to");
        fxRateService.validateAmount(amount);
        FxRateResponse rate = normalizedFrom.equals(normalizedTo)
                ? new FxRateResponse(normalizedFrom, normalizedTo, BigDecimal.ONE, LocalDate.now())
                : fxRateService.getRate(normalizedFrom, normalizedTo);
        return ResponseEntity.ok(fxRateService.convertWithRate(rate, amount));
    }
}
