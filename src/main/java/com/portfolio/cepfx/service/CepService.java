package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.ViaCepClient;
import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class CepService {

    private static final Pattern EIGHT_DIGITS = Pattern.compile("\\d{8}");
    private final ViaCepClient viaCepClient;

    public CepService(ViaCepClient viaCepClient) {
        this.viaCepClient = viaCepClient;
    }

    public String normalizeAndValidate(String rawCep) {
        if (rawCep == null) {
            throw new InvalidInputException("CEP is required");
        }
        String digitsOnly = rawCep.replaceAll("[^0-9]", "");
        if (!EIGHT_DIGITS.matcher(digitsOnly).matches()) {
            throw new InvalidInputException("CEP must contain exactly 8 digits");
        }
        return digitsOnly;
    }

    @Cacheable(cacheNames = "cep", key = "#normalizedCep")
    public AddressResponse lookupByNormalizedCep(String normalizedCep) {
        return viaCepClient.fetchByCep(normalizedCep);
    }
}
