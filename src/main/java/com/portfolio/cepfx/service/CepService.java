package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.ViaCepClient;
import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class CepService {

    private static final Pattern VALID_CEP_FORMAT = Pattern.compile("^\\d{5}-?\\d{3}$");
    private final ViaCepClient viaCepClient;
    private final CacheManager cacheManager;
    private final SingleFlight<String, AddressResponse> singleFlight = new SingleFlight<>();

    @Autowired
    public CepService(ViaCepClient viaCepClient, CacheManager cacheManager) {
        this.viaCepClient = viaCepClient;
        this.cacheManager = cacheManager != null ? cacheManager : new NoOpCacheManager();
    }

    CepService(ViaCepClient viaCepClient) {
        this(viaCepClient, new NoOpCacheManager());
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

    public AddressResponse lookupByNormalizedCep(String normalizedCep) {
        Cache cache = cacheManager.getCache("cep");
        if (cache != null) {
            AddressResponse cached = cache.get(normalizedCep, AddressResponse.class);
            if (cached != null) {
                return cached;
            }
        }
        return singleFlight.execute(normalizedCep, () -> {
            if (cache != null) {
                AddressResponse cached = cache.get(normalizedCep, AddressResponse.class);
                if (cached != null) {
                    return cached;
                }
            }
            AddressResponse fetched = viaCepClient.fetchByCep(normalizedCep);
            if (cache != null && fetched != null) {
                cache.put(normalizedCep, fetched);
            }
            return fetched;
        });
    }
}
