package com.portfolio.cepfx.service;

import com.portfolio.cepfx.client.FrankfurterFxClient;
import com.portfolio.cepfx.client.ViaCepClient;
import com.portfolio.cepfx.dto.AddressResponse;
import com.portfolio.cepfx.dto.FxConversionResponse;
import com.portfolio.cepfx.dto.FxRateResponse;
import com.portfolio.cepfx.exception.InvalidInputException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CepFxServiceTest {

    @Mock
    private ViaCepClient viaCepClient;

    @Mock
    private FrankfurterFxClient fxClient;

    @InjectMocks
    private CepService cepService;

    @InjectMocks
    private FxRateService fxRateService;

    @Test
    void shouldNormalizeCepWithHyphen() {
        assertThat(cepService.normalizeAndValidate("01001-000")).isEqualTo("01001000");
    }

    @Test
    void shouldRejectInvalidCep() {
        assertThatThrownBy(() -> cepService.normalizeAndValidate("1234"))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageContaining("8 digits");
    }

    @Test
    void shouldDelegateCepLookupToClient() {
        AddressResponse expected = new AddressResponse("01001-000", "Praca da Se", "Se", "Sao Paulo", "SP");
        when(viaCepClient.fetchByCep("01001000")).thenReturn(expected);

        AddressResponse actual = cepService.lookupByNormalizedCep("01001000");

        assertThat(actual).isEqualTo(expected);
        verify(viaCepClient).fetchByCep("01001000");
    }

    @Test
    void shouldReturnRateOneWithoutCallingUpstreamWhenCurrenciesAreEqual() {
        FxRateResponse response = fxRateService.getRate("BRL", "BRL");

        assertThat(response.rate()).isEqualByComparingTo("1");
        verifyNoInteractions(fxClient);
    }

    @Test
    void shouldConvertAmountWithHalfUpRounding() {
        FxRateResponse rate = new FxRateResponse("USD", "BRL", new BigDecimal("5.4321"), LocalDate.of(2026, 12, 1));

        FxConversionResponse conversion = fxRateService.convertWithRate(rate, new BigDecimal("100"));

        assertThat(conversion.convertedAmount()).isEqualByComparingTo("543.21");
    }

    @Test
    void shouldRejectNonPositiveAmountAndBadCurrencyCode() {
        FxRateResponse rate = new FxRateResponse("USD", "BRL", new BigDecimal("5.00"), LocalDate.of(2026, 12, 1));

        assertThatThrownBy(() -> fxRateService.convertWithRate(rate, BigDecimal.ZERO))
                .isInstanceOf(InvalidInputException.class);

        assertThatThrownBy(() -> fxRateService.normalizeCurrency("US", "from"))
                .isInstanceOf(InvalidInputException.class);
    }
}
