# CEP & FX Integrator — Resilience, Caching & Offline Tests

> **Português** | **English** (below)

---

## Português

### Objetivo
Serviço REST em **Java 21** e **Spring Boot 3.5** que integra duas APIs públicas gratuitas — **ViaCEP** (consulta de endereço por CEP) e **Frankfurter** (cotações de câmbio) — aplicando:
- **Timeouts explícitos** de conexão e leitura no `RestClient`;
- **Retentativas automáticas com backoff exponencial** (`Spring Retry`) para falhas transitórias (`5xx`, `429` e timeouts), sem retentar erros `4xx` definitivos;
- **Cache em memória com TTL por domínio + coalescência single-flight** (`Spring Cache` + `Caffeine` + `SingleFlight`), compartilhando resultados e falhas entre chamadas simultâneas da mesma chave sem bloquear outras chaves;
- **Validação rigorosa de entrada** (formato de CEP `00000000` ou `00000-000`, moedas ISO-4217 válidas e teto de valor de conversão até `1.000.000.000,00`);
- **Testes 100% offline** usando um servidor HTTP local (`HttpServer`) e **REST Assured** para validar cache, retries, `429`, respostas malformadas (`502`) e timeout real (`504`).

### Como rodar
Pré-requisito: **Java 21** (Maven Wrapper incluído).

```bash
# Linux / macOS — subir a aplicação
./mvnw spring-boot:run

# Windows (PowerShell / CMD) — subir a aplicação
.\mvnw.cmd spring-boot:run

# Linux / macOS — rodar todos os testes (100% offline)
./mvnw clean verify

# Windows (PowerShell / CMD) — rodar todos os testes (100% offline)
.\mvnw.cmd clean verify
```

### Endpoints
| Método | Caminho | Descrição |
|--------|---------|-----------|
| `GET` | `/api/v1/cep/{cep}` | Consulta endereço por CEP de 8 dígitos (`01001000` ou `01001-000`, com cache) |
| `GET` | `/api/v1/fx/rate?from=USD&to=BRL` | Consulta última cotação entre moedas ISO-4217 (com cache) |
| `GET` | `/api/v1/fx/convert?from=USD&to=BRL&amount=100.00` | Converte valor (`> 0` e `<= 1000000000.00`, até 6 casas decimais) usando a cotação |

### Exemplos de uso

**Consultar CEP**
```bash
curl http://localhost:8080/api/v1/cep/01001-000
```

**Consultar taxa de câmbio**
```bash
curl "http://localhost:8080/api/v1/fx/rate?from=USD&to=BRL"
```

**Converter valor usando a taxa em cache**
```bash
curl "http://localhost:8080/api/v1/fx/convert?from=USD&to=BRL&amount=100.00"
```

### Decisões técnicas e limitações assumidas
- **Separação entre cache/single-flight e retry**: cache Caffeine e coalescência `SingleFlight` ficam na camada de serviço (`CepService`, `FxRateService`) e `@Retryable` na camada de cliente HTTP (`ViaCepClient`, `FrankfurterFxClient`), evitando fila de tentativas repetidas em caso de timeout e impedindo bloqueio entre chaves distintas.
- **Normalização antes da chave de cache**: `01001-000` e `01001000` (ou `usd` e `USD`) compartilham a mesma entrada no Caffeine; pares de mesma moeda (`USD -> USD`) retornam taxa `1` sem poluir o cache com `LocalDate.now()`.
- **Mapeamento semântico de erros (RFC 7807)**: entradas inválidas retornam `400`, CEP/moeda inexistente `404`, erro/HTML malformado/rate-limit (`429`) de upstream `502` e timeout `504`.
- **Limitações assumidas**: cache local em memória por instância (Caffeine, não distribuído) e sem autenticação ou rate limiting próprio na API exposta.

---

## English

### Objective
A **Java 21** / **Spring Boot 3.5** REST service integrating two free public APIs — **ViaCEP** (Brazilian postal code lookup) and **Frankfurter** (foreign exchange rates) — with:
- Explicit connect/read **timeouts** on Spring `RestClient`;
- Automatic **retries with exponential backoff** (`Spring Retry`) for transient errors (`5xx`, `429`, and timeouts), while skipping retries on permanent `4xx` errors;
- Per-domain TTL **caching + single-flight coalescing** (`Spring Cache` + `Caffeine` + `SingleFlight`), sharing both successes and failures among concurrent requests for the same key without blocking other keys;
- **Strict input validation** (`00000000` / `00000-000` CEP format, valid ISO-4217 currency codes, and bounded conversion amounts up to `1,000,000,000.00`);
- **100% offline tests** using a local JDK `HttpServer` stub and **REST Assured** covering cache hits, retries, `429`, malformed upstream responses (`502`), and real read timeouts (`504`).

### How to run
Requirement: **Java 21** (Maven Wrapper included).

```bash
# Linux / macOS — start application
./mvnw spring-boot:run

# Windows (PowerShell / CMD) — start application
.\mvnw.cmd spring-boot:run

# Linux / macOS — run full offline test suite
./mvnw clean verify

# Windows (PowerShell / CMD) — run full offline test suite
.\mvnw.cmd clean verify
```

### Endpoints
| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/cep/{cep}` | Lookup address by 8-digit CEP (`01001000` or `01001-000`, cached) |
| `GET` | `/api/v1/fx/rate?from=USD&to=BRL` | Fetch latest FX rate for valid ISO-4217 currencies (cached) |
| `GET` | `/api/v1/fx/convert?from=USD&to=BRL&amount=100.00` | Convert bounded amount (`> 0` and `<= 1000000000.00`, up to 6 decimals) using FX rate |

### Usage examples

**Lookup CEP**
```bash
curl http://localhost:8080/api/v1/cep/01001-000
```

**Fetch exchange rate**
```bash
curl "http://localhost:8080/api/v1/fx/rate?from=USD&to=BRL"
```

**Convert amount using cached rate**
```bash
curl "http://localhost:8080/api/v1/fx/convert?from=USD&to=BRL&amount=100.00"
```

### Technical decisions and assumed limitations
- **Layered cache/single-flight + retry**: Caffeine caching and `SingleFlight` coalescing live in the service layer (`CepService`, `FxRateService`) while `@Retryable` lives in the HTTP clients (`ViaCepClient`, `FrankfurterFxClient`), preventing serialized retry pileups on upstream timeouts and avoiding cross-key blocking.
- **Normalized cache keys**: formatted/unformatted CEPs and mixed-case currency codes hit the same cache entry; same-currency requests (`USD -> USD`) return rate `1` directly without caching `LocalDate.now()`.
- **RFC 7807 error mapping**: `400` for invalid input, `404` for unknown CEP/currency, `502` for upstream errors / malformed payloads / exhausted `429` rate limits, `504` for upstream timeouts.
- **Assumed limitations**: single-node in-memory cache (Caffeine, not distributed) and no authentication or inbound rate limiting on the exposed API.
