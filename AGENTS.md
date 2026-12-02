# AGENTS.md

This file provides guidance to agentic coding assistants working in this repository.

> Global code style, Javadoc rules, environment config policy, Git conventions,
> and prohibited operations are defined in the Global CLAUDE.md.
> This file covers only what is specific to this service.

## Build & Test Commands

All Maven commands must be run from the `search-service/` directory.

```shell
# Full build: compile + unit tests + package
mvn clean package

# Build without tests
mvn clean package -DskipTests

# Quick compile only
mvn clean compile

# Run all tests
mvn test

# Run a single unit test class
mvn test -Dtest=ElasticSearchServiceTest

# Run a single unit test method
mvn test -Dtest=ElasticSearchServiceTest#shouldGroupResultsByType

# Run a specific integration-style test class
mvn test -Dtest=SearchControllerTest

# Local Docker run (requires docker network 'cms-network')
docker network create cms-network
docker-compose up -d

# Rebuild and redeploy after code changes
docker rmi search-service-search-service -f
docker-compose up -d --build

# Remote debug on port 5005 (JDWP enabled by docker-compose)
```

## Module Structure

Single-module Maven project (no parent aggregator, no sub-modules).

- `src/main/java/com/epam/digital/data/platform/search/` — application source
- `src/test/java/` — unit and integration tests
- `deploy-templates/` — Helm chart (ConfigMap, Deployment, Service, values)

## Architecture

### Two API Surfaces

The service exposes two independent API surfaces:

**Search API** (`/api/search`) — public-facing, always active:
- `SearchController` → `GET /api/search?query={query}&contentType=&category=&date=&searchAfter=`
- Input validation: `query` must be 3–255 characters (Hibernate Validator)
- Locale extracted from `Accept-Language` header
- Returns `SearchResultHolder` → `SearchResult` (services, guides, news, searchAfter cursor)

**Indexer Webhook API** (`/_webhook/strapi`) — service-to-service, gated by
`search.indexer.enabled=true`:
- `SearchIndexerController` → `POST /_webhook/strapi`
- Hidden from OpenAPI (`@Hidden`); accepts `ContentEvent` payloads
- Authenticated via `X-Search-Indexer-Token` header (`WebhookTokenInterceptor`,
  constant-time compare)
- Routes UPSERT/DELETE events to `IndexerService` → Elasticsearch write alias
- `POST /_webhook/reindex-all` rebuilds the index from Strapi's
  `GET /api/search-indexer/export/{type}` (`CmsContentClient` → `CmsContentLoader`). The export
  serves the same payload as the webhook, and both paths build documents with
  `ContentDocument.from`. Never read the public collection routes (`/api/guides`, …) instead:
  their populate middlewares are shaped for the frontend and drop `content` sources and tags.

### Search Backend (Critical)

`ISearchService` has a single implementation, `ElasticSearchService` (Elasticsearch via
`ElasticsearchOperations` + stored search template), gated by
`@ConditionalOnProperty(value = "data-platform.search.proxy.type", havingValue = "elastic")`.

Set in `application.yaml`:
```yaml
data-platform:
  search:
    proxy:
      type: elastic
```

`elastic` is the only supported value. The former Strapi search proxy (`strapi`) was removed;
any other value leaves no `ISearchService` bean and the application fails to start.

### Request Flow (Elasticsearch mode)

Search: `SearchController` → `ElasticSearchService.search()` →
`SearchFilterValidator.validate()` → build `SearchTemplateQuery` with params
(query, locale, type, category, date, search_after) → `ElasticsearchOperations.search()` →
group `ContentDocument` hits by `type` into services/guides/news → strip locale suffix from
highlight field names → return `SearchResultHolder` with pagination cursor (`sortValues`)

Index: `SearchIndexerController` → validate `ContentEvent` (schemaVersion, eventType,
documentId, type) → `IndexerService.upsert()` or `.delete()` → `ElasticsearchClient` direct
API → external versioning on `occurredAtMillis` (stale replays are no-op 409s)

### External Integrations

| Dependency                  | How                                                 | Used by                |
|-----------------------------|-----------------------------------------------------|------------------------|
| Elasticsearch               | Spring Data ES (`ElasticsearchOperations`) + low-level `ElasticsearchClient` | Search + Indexer |
| Strapi search-indexer export | Feign `CmsContentClient` (`X-Search-Indexer-Token` via `spring.cloud.openfeign.client.config.cms-client`) | `reindex-all` |
| Jaeger/OTLP                 | OpenTelemetry exporter                              | Distributed tracing    |

### Search Filters

`SearchFilter` carries: `query`, `locale`, `type` (contentType), `category`, `date`,
`searchAfter` (pagination cursor).

`SearchFilterValidator` validates the `date` field against `TimeRange` enum values:
`now-7d`, `now-1m`, `now-1y`. Invalid values throw `RequestValidationException`.

### Elasticsearch Index Configuration

- **Read alias**: `elasticsearch.read-alias` (default: `content-read-idx`)
- **Write alias**: `elasticsearch.write-alias` (default: `content-write-idx`)
- **Search template**: `elasticsearch.template-id` (default: `content-search`)
- **SSL bypass**: `elasticsearch.ssl.verify-certs=false` activates `ElasticsearchSslConfig`
  (trust-all + NoopHostnameVerifier — local/dev only, never against a real cluster)
- **SSL trust (production)**: keep `verify-certs=true` and give the client the CA that signed the
  Elasticsearch HTTP certificate. Done via a Spring Boot SSL bundle, no Java code involved:
  ```yaml
  spring:
    ssl:
      bundle:
        pem:
          elasticsearch-ca:
            truststore:
              certificate: "${ELASTICSEARCH_CACERT}"
    elasticsearch:
      restclient:
        ssl:
          bundle: elasticsearch-ca
  ```
  `truststore.certificate` accepts **either** a resource path **or** the PEM text itself —
  `PemContent.load` calls `isPresentInText` and only falls back to the `ResourceLoader` when no
  `-----BEGIN/END-----` markers are found. So the CA is injected as an env var straight from the
  `elasticsearch-connection-details` secret (key `cacert`) and never touches the pod filesystem.
  The Helm chart renders this block, and the matching `ELASTICSEARCH_CACERT` env var, whenever
  `elasticsearch.ssl.verifyCerts` is `true`. Without it the client uses only the JVM default
  truststore and a private CA fails with `PKIX path building failed`.

### Security Configuration

JWT is passed via `X-Access-Token` header through `ddm-starter-security`.
Disable for local/test: `platform.security.enabled: false`.

The webhook endpoint (`/_webhook/**`) is whitelisted from JWT auth and instead protected by
the `X-Search-Indexer-Token` shared secret.

## Error Handling

- `ApplicationExceptionHandler` (extends `BaseRestExceptionHandler`) is the single
  `@RestControllerAdvice`.
- `ProxyException` → 500 (Elasticsearch and CMS content-loading errors)
- `RequestValidationException` → 400 (invalid filter values)
- `HandlerMethodValidationException` → 400 (bean validation failures)
- Add new exception mappings to `ApplicationExceptionHandler`; do not swallow exceptions in
  services.

## Code Style

### General (Java 21, Spring Boot 4)

- **Indentation**: 2 spaces. No tabs.
- **Line length**: 100 characters maximum.
- **Lombok annotations** for boilerplate reduction (`@RequiredArgsConstructor`, `@Slf4j`,
  `@Data`, `@Builder`).
- **Records** for immutable data carriers (`SearchResultHolder`, `SearchResult`,
  `SearchableEntity`, `ElasticsearchProperties`, `WebhookSecurityProperties`).

### Constructor Injection

**Always** use constructor injection (`@RequiredArgsConstructor`). Never use `@Autowired` on
fields.

## Testing Conventions

### Unit Tests (`src/test/java/`, `*Test.java`)

Four test classes:

- **`SearchControllerTest`** — `@SpringBootTest` + `@AutoConfigureMockMvc`,
  `@ActiveProfiles("test")`. Replaces `ISearchService` with a `@MockitoBean`. Covers happy
  path, error handling, locale forwarding.
- **`ElasticSearchServiceTest`** — pure Mockito (`@ExtendWith(MockitoExtension.class)`),
  mocks `ElasticsearchOperations`. Covers hit grouping, empty results, highlight truncation,
  null highlights, exception wrapping, filter parameters, pagination.
- **`IndexerServiceTest`** — pure Mockito, mocks `ElasticsearchClient`. Covers upsert with
  external versioning, delete, version conflict handling, error wrapping.
- **`SearchIndexerControllerTest`** — unit test for webhook validation logic (schema version,
  event type, document ID, content type).
- **`WebhookTokenInterceptorTest`** — unit test for token authentication.
- **`SearchFilterValidatorTest`** — unit test for date filter validation.

### Test Profile Override (Critical)

`application-test.yaml` sets `data-platform.search.proxy.type: elastic`, the only supported
value. `SearchControllerTest` mocks `ISearchService` with `@MockitoBean`, so it does not need
a running Elasticsearch.

If you add tests for `ElasticSearchService`, use `@ExtendWith(MockitoExtension.class)` with
mocked `ElasticsearchOperations` directly — not `@SpringBootTest`.

### Test Method Naming

```
methodName_shouldDoSomething
methodName_shouldDoSomething_whenCondition
```

### Coverage Exclusions

`config/**`, `SearchApplication*`.

## Deployment Templates

When adding or changing `application.yaml` properties, update **all three** simultaneously:

1. **`deploy-templates/values.yaml`** — declare the new Helm value with its default.
2. **`deploy-templates/templates/configmap.yaml`** — wire the Helm value into the
   `application.yaml` block rendered inside the ConfigMap.
3. **`deploy-templates/templates/deployment.yaml`** — add `secretKeyRef` entries for any
   new secrets.

### Existing Secrets

| Secret (K8s)                            | Env vars                                               | Used for                     |
|-----------------------------------------|--------------------------------------------------------|------------------------------|
| `elasticsearch.secretName`              | `ELASTICSEARCH_ADDRESS{1,2,3}`, `ELASTICSEARCH_PORT`, `ELASTICSEARCH_USER`, `ELASTICSEARCH_PASSWORD` | Elasticsearch connection |
| `indexer.webhook.secretName`            | `SEARCH_INDEXER_WEBHOOK_TOKEN`                          | Webhook shared secret        |

## Common Development Tasks

### Adding a New Search Filter

1. Add the parameter to `SearchController.getServicesByQuery()` with `@RequestParam`
2. Add the field to `SearchFilter`
3. Pass the parameter in `ElasticSearchService.search()` params map
4. If the parameter needs validation, extend `SearchFilterValidator`
5. Update the Elasticsearch stored search template (`content-search`) to use the new param
6. Add test cases to `ElasticSearchServiceTest` and `SearchControllerTest`

### Adding a New Content Type

1. Add the type string to `SearchIndexerController.SUPPORTED_TYPES`
2. Add a new list field to `SearchResult` record
3. Update `ElasticSearchService.search()` to extract the new type from `byType` map
4. Add test cases

### Tuning Performance

- **HTTP timeouts**: `http.client.connect-timeout` / `http.client.read-timeout` in
  `application.yaml`
- **Virtual threads**: `spring.threads.virtual.enabled: true` (default)
- **Tracing overhead**: Reduce `management.tracing.sampling.probability` from 1.0
