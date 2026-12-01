package com.portfolio.cepfx.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.portfolio.cepfx.dto.FxRateResponse;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

@Component
public class FrankfurterFxClient {

    private final RestClient fxRestClient;

    public FrankfurterFxClient(@Qualifier("fxRestClient") RestClient fxRestClient) {
        this.fxRestClient = fxRestClient;
    }

    @Retryable(
            retryFor = UpstreamServiceException.class,
            maxAttemptsExpression = "${integrations.retry.max-attempts:3}",
            backoff = @Backoff(delayExpression = "${integrations.retry.backoff-ms:250}", multiplier = 2.0)
    )
    public FxRateResponse fetchRate(String from, String to) {
        try {
            FrankfurterPayload payload = fxRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/latest")
                            .queryParam("from", from)
                            .queryParam("to", to)
                            .build())
                    .retrieve()
                    .body(FrankfurterPayload.class);

            if (payload == null || payload.rates() == null || !payload.rates().containsKey(to)) {
                throw new ResourceNotFoundException("Exchange rate not available for " + from + " -> " + to);
            }

            return new FxRateResponse(from, to, payload.rates().get(to), payload.date());
        } catch (ResourceAccessException ex) {
            if (ClientExceptions.isTimeout(ex)) {
                throw new UpstreamTimeoutException("Timed out calling FX API for " + from + " -> " + to, ex);
            }
            throw new UpstreamServiceException("Connection error calling FX API", ex);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 404) {
                throw new ResourceNotFoundException("Currency pair not supported: " + from + " -> " + to);
            }
            if (status == 429) {
                throw new UpstreamServiceException("FX API rate-limited request (HTTP 429)", ex);
            }
            if (ex.getStatusCode().is4xxClientError()) {
                throw new InvalidInputException("FX API rejected currency pair: " + from + " -> " + to);
            }
            throw new UpstreamServiceException("FX API returned HTTP " + status, ex);
        } catch (RestClientException ex) {
            throw new UpstreamServiceException("Invalid or unreadable response from FX API", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record FrankfurterPayload(
            String base,
            LocalDate date,
            Map<String, BigDecimal> rates
    ) {
    }
}
