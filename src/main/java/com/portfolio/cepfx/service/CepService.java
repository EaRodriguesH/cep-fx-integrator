package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.ViaCepClient;
import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class CepService {

    private static final Pattern VALID_CEP_FORMAT = Pattern.compile("^\\d{5}-?\\d{3}$");
    private final ViaCepClient viaCepClient;

    public CepService(ViaCepClient viaCepClient) {
        this.viaCepClient = viaCepClient;
    }

    public String normalizeAndValidate(String rawCep) {
        if (rawCep == null) {
            throw new InvalidInputException("CEP is required");
        }
        String trimmed = rawCep.trim();
        if (!VALID_CEP_FORMAT.matcher(trimmed).matches()) {
            throw new InvalidInputException("CEP must match 8 digits (e.g. 01001000 or 01001-000)");
        }
        return trimmed.replace("-", "");
    }

    @Cacheable(cacheNames = "cep", key = "#normalizedCep", sync = true)
    public AddressResponse lookupByNormalizedCep(String normalizedCep) {
        return viaCepClient.fetchByCep(normalizedCep);
    }
}
