# search-service

![Version: 0.1.0](https://img.shields.io/badge/Version-0.1.0-informational?style=flat-square) ![Type: application](https://img.shields.io/badge/Type-application-informational?style=flat-square) ![AppVersion: 0.1.0](https://img.shields.io/badge/AppVersion-0.1.0-informational?style=flat-square)

A Helm chart for Kubernetes

**Homepage:** <https://github.com/epam/dsdp-search-service>

## Maintainers

| Name | Email | Url |
| ---- | ------ | --- |
| DEV Team |  |  |

## Source Code

* <https://github.com/epam/dsdp-search-service>

## Values

| Key | Type | Default | Description |
|-----|------|---------|-------------|
| affinity | object | `{}` |  |
| automountServiceAccountToken | bool | `true` |  |
| certificate.elasticsearch.enabled | bool | `false` |  |
| certificate.issuerName | string | `""` |  |
| clusterName | string | `""` |  |
| config.spring.threads.virtual.enabled | bool | `true` |  |
| container.extraEnvVars | string | `""` |  |
| container.extraVolumeMounts | string | `""` |  |
| container.extraVolumes | string | `""` |  |
| container.livenessProbe | string | `"httpGet:\n  path: /actuator/health/liveness\n  port: {{ .Values.container.port }}\n  httpHeaders:\n    - name: X-B3-Sampled\n      value: \"0\"\nfailureThreshold: 1\ninitialDelaySeconds: 180\nperiodSeconds: 20\nsuccessThreshold: 1\ntimeoutSeconds: 5\n"` |  |
| container.port | int | `8080` |  |
| container.readinessProbe | string | `"httpGet:\n  path: /actuator/health/readiness\n  port: {{ .Values.container.port }}\n  httpHeaders:\n    - name: X-B3-Sampled\n      value: \"0\"\nfailureThreshold: 30\ninitialDelaySeconds: 30\nperiodSeconds: 10\nsuccessThreshold: 1\ntimeoutSeconds: 1\n"` |  |
| container.resources.limits | object | `{}` |  |
| container.resources.requests | object | `{}` |  |
| container.securityContext.runAsUser | int | `1001` |  |
| container.startupProbe | string | `""` |  |
| dnsPolicy | string | `"ClusterFirst"` |  |
| elasticsearch.configurationSecretName | string | `"elasticsearch-bsn-connection-details"` |  |
| elasticsearch.credentialsSecretName | string | `"elasticsearch-search-service-connection-details"` |  |
| elasticsearch.ssl.verifyCerts | bool | `true` |  |
| extraInitContainers | string | `""` |  |
| fullnameOverride | string | `""` |  |
| global.deploymentMode | string | `nil` |  |
| global.deploymentStrategy | string | `"Recreate"` |  |
| global.imagePullSecrets | list | `[]` |  |
| image.digest | string | `""` |  |
| image.pullPolicy | string | `"IfNotPresent"` |  |
| image.pullSecrets[0] | string | `"regcred"` |  |
| image.repository | string | `"search-service"` |  |
| image.tag | string | `"latest"` |  |
| indexer.enabled | bool | `true` |  |
| indexer.reindex.batchSize | int | `100` |  |
| indexer.reindex.bulkSize | int | `500` |  |
| indexer.reindex.fetchConcurrency | int | `4` |  |
| indexer.reindex.locales[0] | string | `"en"` |  |
| indexer.reindex.locales[1] | string | `"az"` |  |
| indexer.reindex.types.guide.collection | string | `"guides"` |  |
| indexer.reindex.types.guide.contentField | string | `"aboutContent"` |  |
| indexer.reindex.types.guide.idPrefix | string | `"gd"` |  |
| indexer.reindex.types.news.collection | string | `"articles"` |  |
| indexer.reindex.types.news.contentField | string | `"content"` |  |
| indexer.reindex.types.news.idPrefix | string | `"nws"` |  |
| indexer.reindex.types.service.collection | string | `"services"` |  |
| indexer.reindex.types.service.contentField | string | `"serviceExplanation.description"` |  |
| indexer.reindex.types.service.idPrefix | string | `"svc"` |  |
| indexer.webhook.secretName | string | `"strapi-search-webhook-token"` |  |
| istio.sidecar.enabled | bool | `false` |  |
| jaegerTracing.enabled | bool | `false` |  |
| lifecycleHooks | object | `{}` |  |
| logLevel | string | `"info"` |  |
| nameOverride | string | `""` |  |
| networkPolicy.enabled | bool | `true` |  |
| networkPolicy.extraIngressFrom | list | `[]` |  |
| networkPolicy.ingressFrom[0].podSelector.matchLabels."app.kubernetes.io/name" | string | `"kong"` |  |
| networkPolicy.ingressFrom[1].podSelector.matchLabels."app.kubernetes.io/name" | string | `"strapi-cms"` |  |
| networkPolicy.ingressFrom[2].podSelector.matchLabels."tekton.dev/task" | string | `"strapi-import"` |  |
| nodeSelector | object | `{}` |  |
| otelExporter.endpoint | string | `"http://jaeger-collector.opentelemetry-operator:4318/v1/traces"` |  |
| podAnnotations | object | `{}` |  |
| podSecurityContext.fsGroup | int | `1001` |  |
| replicas | int | `1` |  |
| schedulerName | string | `"default-scheduler"` |  |
| service.nodePort | string | `""` |  |
| service.port | int | `8080` |  |
| service.type | string | `"ClusterIP"` |  |
| serviceAccount.create | bool | `true` |  |
| serviceAccount.name | string | `"search-service"` |  |
| serviceMonitor.enabled | bool | `false` |  |
| serviceMonitor.interval | string | `"15s"` |  |
| serviceMonitor.scrapePath | string | `"/actuator/prometheus"` |  |
| strapi.baseUrl | string | `"http://strapi-cms:1337"` |  |
| terminationGracePeriodSeconds | int | `30` |  |
| tolerations | list | `[]` |  |
