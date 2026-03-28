# DDM Search Service

## Overview

DDM Search Service is a Spring Boot microservice that provides search functionality for the EPAM Digital Data Management (DDM) platform. The service acts as a proxy layer between clients and Strapi CMS, enabling full-text search capabilities across content with support for localization.

## Key Features

- **Full-text search** - Search across entities with customizable query parameters
- **Localization support** - Multi-language search with locale filtering
- **Strapi CMS integration** - Seamless proxy to Strapi search API
- **OpenAPI documentation** - Interactive API documentation via Swagger UI
- **Observability** - Built-in monitoring, tracing, and health checks
- **Security** - Integration with DDM security starter for authentication/authorization
- **Kubernetes-ready** - Native support for Kubernetes configuration

## Technology Stack

- **Java 17** - Modern Java runtime
- **Spring Boot 3.2.0** - Application framework
- **Spring Cloud Kubernetes** - Cloud-native configuration management
- **OpenTelemetry** - Distributed tracing with Jaeger integration
- **Prometheus** - Metrics collection and monitoring
- **Lombok** - Code generation for reduced boilerplate
- **OpenAPI 3.0** - API specification and documentation
- **Docker** - Containerization support

## Prerequisites

- Java 17 or higher
- Maven 3.6+
- Docker and Docker Compose (for local deployment)
- Strapi CMS instance (or mock service)

## Quick Start

### Build the Service

```shell
mvn clean package
```

### Local Development with Docker Compose

1. Create a Docker network for inter-service communication:
   ```shell
   docker network create cms-network
   ```

2. Start the service and dependencies:
   ```shell
   docker-compose up -d
   ```

3. Access container logs:
   ```shell
   docker logs search-service -f
   ```

4. Access the service:
   - **Swagger UI**: http://localhost:8080/openapi
   - **Health check**: http://localhost:8080/actuator/health
   - **Metrics**: http://localhost:8080/actuator/prometheus
   - **Remote debugging**: Connect to port 5005

### Rebuild and Redeploy

If you need to rebuild the service after code changes:

```shell
docker rmi search-service-search-service -f
docker-compose up -d --build
```

## API Endpoints

### Search Endpoint

**GET** `/api/search`

Search for entities matching the query string.

**Parameters:**
- `query` (required) - Search query string (3-255 characters)
- `locale` (optional) - Locale code for localized search (e.g., `en`, `uk`)

**Example Request:**
```bash
curl -X GET "http://localhost:8080/api/search?query=service&locale=en"
```

**Response:**
```json
{
  "results": [
    {
      "id": "123",
      "title": "Service Title",
      "description": "Service description",
      "locale": "en"
    }
  ]
}
```

### Environment-Specific Configuration

The service supports Spring Cloud Kubernetes for dynamic configuration management in Kubernetes environments.

## Health Checks

The service exposes the following health check endpoints:

- **Liveness**: `/actuator/health/liveness`
- **Readiness**: `/actuator/health/readiness`

## Monitoring and Observability

- **Metrics**: Prometheus-compatible metrics at `/actuator/prometheus`
- **Distributed Tracing**: OpenTelemetry traces exported to Jaeger
- **Structured Logging**: JSON-formatted logs with correlation IDs

## Development

### Running Tests

```shell
mvn test
```

### Code Style

This project follows:
- Google Java Style Guide
- 100 character line length limit
- 2 spaces for indentation
- Lombok annotations for boilerplate reduction

## Deployment

### Kubernetes Deployment

The service includes Kubernetes deployment templates in the `deploy-templates/` directory with:
- ConfigMaps for configuration
- Liveness and readiness probes
- Resource limits and requests
- Service definitions

### Docker Image

Build Docker image:
```shell
docker build -t ddm-search-service:latest .
```

## Dependencies

### Key EPAM DDM Starters

- `ddm-starter-actuator` - Enhanced actuator endpoints
- `ddm-starter-error-handler` - Standardized error handling
- `ddm-starter-security` - Security and authentication
- `ddm-starter-logger` - Structured logging

## License

The DDM Search Service is Open Source software released under the [Apache 2.0 license](https://www.apache.org/licenses/LICENSE-2.0).
