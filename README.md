# CEP & FX Integrator — Resilience, Caching & Offline Tests

> **Português** | **English** (below)

---

## Português

### Objetivo
Serviço REST em **Java 21** e **Spring Boot 3** que integra duas APIs públicas gratuitas — **ViaCEP** (consulta de endereço por CEP) e **Frankfurter** (cotações de câmbio) — aplicando:
- **Timeouts explícitos** de conexão e leitura no `RestClient`;
- **Retentativas automáticas** (`Spring Retry`) para falhas transitórias (`5xx` e timeouts);
- **Cache em memória com TTL por domínio** (`Spring Cache` + `Caffeine`);
- **Testes 100% offline** sem acessar a internet, usando um servidor HTTP local (`HttpServer`) e **REST Assured** para validar cache, retries e timeout real.

### Como rodar
Pré-requisito: **Java 21** (Maven Wrapper incluído).

```bash
# Subir a aplicação
./mvnw spring-boot:run
# Windows:
.\mvnw.cmd spring-boot:run

# Rodar todos os testes (100% offline)
./mvnw clean verify
# Windows:
.\mvnw.cmd clean verify
```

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

### Decisões técnicas
- **Separação entre cache e retry**: `@Cacheable` fica na camada de serviço (`CepService`, `FxRateService`) e `@Retryable` na camada de cliente HTTP (`ViaCepClient`, `FrankfurterFxClient`). Isso evita auto-invocação de proxy AOP e garante que retentativas só ocorram em *cache miss*.
- **Normalização antes da chave de cache**: `01001-000` e `01001000` (ou `usd` e `USD`) compartilham a mesma entrada no Caffeine.
- **Mapeamento semântico de erros (RFC 7807)**: entradas inválidas retornam `400`, CEP/moeda inexistente `404`, erro de upstream `502` e timeout `504`.
- **Testes offline determinísticos**: `CepFxIntegrationTest` sobe um `HttpServer` local em porta aleatória e injeta a URL via `@DynamicPropertySource`, testando retries, timeouts e contagem de chamadas sem depender de internet.

---

## English

### Objective
A **Java 21** / **Spring Boot 3** REST service integrating two free public APIs — **ViaCEP** (Brazilian postal code lookup) and **Frankfurter** (foreign exchange rates) — with:
- Explicit connect/read **timeouts** on Spring `RestClient`;
- Automatic **retries** (`Spring Retry`) for transient errors (`5xx` and timeouts);
- Per-domain TTL **caching** (`Spring Cache` + `Caffeine`);
- **100% offline tests** using a local JDK `HttpServer` stub and **REST Assured** (no external network calls).

### How to run
Requirement: **Java 21** (Maven Wrapper included).

```bash
./mvnw spring-boot:run
# Run full offline test suite:
./mvnw clean verify
```

### Endpoints
| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/cep/{cep}` | Lookup address by 8-digit CEP (cached) |
| `GET` | `/api/v1/fx/rate?from=USD&to=BRL` | Fetch latest FX rate (cached) |
| `GET` | `/api/v1/fx/convert?from=USD&to=BRL&amount=100.00` | Convert amount using cached FX rate |

### Technical decisions
- **Layered cache + retry**: `@Cacheable` wraps `@Retryable` via separate service and client beans, avoiding AOP self-invocation and ensuring retries only fire on cache misses.
- **Normalized cache keys**: formatted/unformatted CEPs and mixed-case currency codes hit the same cache entry.
- **RFC 7807 error mapping**: `400` for invalid input, `404` for unknown CEP/currency, `502` for upstream errors, `504` for upstream timeouts.
- **Deterministic offline integration tests**: a local `HttpServer` simulates 503 retries, read timeouts, and counts upstream invocations to prove cache hits.
