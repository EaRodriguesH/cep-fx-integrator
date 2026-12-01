package com.portfolio.cepfx.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import com.portfolio.cepfx.exception.ResourceNotFoundException;
import com.portfolio.cepfx.exception.UpstreamServiceException;
import com.portfolio.cepfx.exception.UpstreamTimeoutException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class ViaCepClient {

    private final RestClient cepRestClient;

    public ViaCepClient(@Qualifier("cepRestClient") RestClient cepRestClient) {
        this.cepRestClient = cepRestClient;
    }

    @Retryable(
            retryFor = UpstreamServiceException.class,
            maxAttemptsExpression = "${integrations.retry.max-attempts:3}",
            backoff = @Backoff(delayExpression = "${integrations.retry.backoff-ms:250}", multiplier = 2.0)
    )
    public AddressResponse fetchByCep(String normalizedCep) {
        try {
            ViaCepPayload payload = cepRestClient.get()
                    .uri("/ws/{cep}/json/", normalizedCep)
                    .retrieve()
                    .body(ViaCepPayload.class);

            if (payload == null) {
                throw new UpstreamServiceException("Empty response from ViaCEP");
            }
            if (Boolean.TRUE.equals(payload.erro())) {
                throw new ResourceNotFoundException("CEP not found: " + normalizedCep);
            }
            if (payload.cep() == null || payload.cep().isBlank()
                    || payload.localidade() == null || payload.localidade().isBlank()) {
                throw new UpstreamServiceException("Incomplete address payload from ViaCEP");
            }
            return new AddressResponse(
                    payload.cep(),
                    payload.logradouro(),
                    payload.bairro(),
                    payload.localidade(),
                    payload.uf()
            );
        } catch (ResourceAccessException ex) {
            if (ClientExceptions.isTimeout(ex)) {
                throw new UpstreamTimeoutException("Timed out calling ViaCEP for CEP " + normalizedCep, ex);
            }
            throw new UpstreamServiceException("Connection error calling ViaCEP", ex);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 404) {
                throw new ResourceNotFoundException("CEP not found: " + normalizedCep);
            }
            if (status == 429) {
                throw new UpstreamServiceException("ViaCEP rate-limited request (HTTP 429)", ex);
            }
            if (ex.getStatusCode().is4xxClientError()) {
                throw new InvalidInputException("ViaCEP rejected CEP request: " + normalizedCep);
            }
            throw new UpstreamServiceException("ViaCEP returned HTTP " + status, ex);
        } catch (RestClientException ex) {
            throw new UpstreamServiceException("Invalid or unreadable response from ViaCEP", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ViaCepPayload(
            String cep,
            String logradouro,
            String bairro,
            String localidade,
            String uf,
            Boolean erro
    ) {
    }
}
