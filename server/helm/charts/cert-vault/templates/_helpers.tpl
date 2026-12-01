{{/*
Expand the name of the chart.
*/}}
{{- define "cert-vault.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Create a default fully qualified app name.
We truncate at 63 chars because some Kubernetes name fields are limited to this (by the DNS naming spec).
If release name contains chart name it will be used as a full name.
*/}}
{{- define "cert-vault.fullname" -}}
{{- if .Values.fullnameOverride -}}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else -}}
{{- $name := default .Chart.Name .Values.nameOverride -}}
{{- if contains $name .Release.Name -}}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else -}}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{/*
Create chart name and version as used by the chart label.
*/}}
{{- define "cert-vault.chart" -}}
{{- printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/*
Common labels
*/}}
{{- define "cert-vault.labels" -}}
{{ include "cert-vault.selectorLabels" . }}
helm.sh/chart: {{ include "cert-vault.chart" . }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end }}

{{/*
Selector labels (immutable on Deployments, keep them stable)
*/}}
{{- define "cert-vault.selectorLabels" -}}
app.kubernetes.io/name: {{ include "cert-vault.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{/*
Whether the ConfigMap (GeoIP database) is rendered
*/}}
{{- define "cert-vault.geoipConfigMap" -}}
{{- if and (eq .Values.geoip.type "mmdb") (eq .Values.geoip.mmdb.mountType "configMap") }}true{{- end }}
{{- end }}

{{/*
Enabled OIDC providers only, so that removed or disabled providers leave nothing behind
*/}}
{{- define "cert-vault.oidcProviders" -}}
{{- $enabled := dict }}
{{- if .Values.oidc.enabled }}
{{- range $id, $provider := .Values.oidc.providers }}
{{- if and $provider $provider.enabled }}
{{- $_ := set $enabled $id $provider }}
{{- end }}
{{- end }}
{{- end }}
{{- toYaml $enabled }}
{{- end }}

{{/*
Spring configuration with the OIDC client registrations, mounted as an additional config file
*/}}
{{- define "cert-vault.oidcConfig" -}}
{{- $registrations := dict }}
{{- $providers := dict }}
{{- $display := dict }}
{{- range $id, $p := (include "cert-vault.oidcProviders" . | fromYaml) }}
{{- $scopes := list }}
{{- range splitList "," ($p.scope | default "openid") }}
{{- if trim . }}
{{- $scopes = append $scopes (trim .) }}
{{- end }}
{{- end }}
{{- $_ := set $registrations $id (dict
      "client-id" (required (printf "oidc.providers.%s.clientId is required" $id) $p.clientId)
      "client-secret" ($p.clientSecret | default "")
      "scope" $scopes
      "redirect-uri" (printf "%s/api/v1/auth/oauth/callback/%s" (trimSuffix "/" $.Values.server.baseUrl) $id)
      "authorization-grant-type" "authorization_code"
      "client-authentication-method" "client_secret_basic") }}
{{- $provider := dict
      "authorization-uri" (required (printf "oidc.providers.%s.authorizationUri is required" $id) $p.authorizationUri)
      "token-uri" (required (printf "oidc.providers.%s.tokenUri is required" $id) $p.tokenUri)
      "user-info-uri" (required (printf "oidc.providers.%s.userInfoUri is required" $id) $p.userInfoUri) }}
{{- with $p.jwkSetUri }}
{{- $_ := set $provider "jwk-set-uri" . }}
{{- end }}
{{- with $p.usernameAttributes }}
{{- $_ := set $provider "user-name-attribute" . }}
{{- end }}
{{- $_ := set $providers $id $provider }}
{{- $_ := set $display $id (dict "name" ($p.name | default (title $id)) "logo" ($p.logo | default "")) }}
{{- end }}
{{- $config := dict "oidc" (dict "enabled" (not (empty $registrations)) "providers" $display) }}
{{- if $registrations }}
{{- $_ := set $config "spring" (dict "security" (dict "oauth2" (dict "client" (dict "registration" $registrations "provider" $providers)))) }}
{{- end }}
{{- toYaml $config }}
{{- end }}

{{/*
Sensitive environment variables, stored in the Secret
*/}}
{{- define "cert-vault.secretEnv" -}}
{{- $env := dict }}
{{- if eq .Values.database.type "postgresql" }}
{{- $_ := set $env "SPRING_DATASOURCE_PASSWORD" (ternary .Values.postgresql.auth.password .Values.postgresql.external.password .Values.postgresql.internal) }}
{{- else if eq .Values.database.type "mysql" }}
{{- $_ := set $env "SPRING_DATASOURCE_PASSWORD" (ternary .Values.mysql.auth.password .Values.mysql.external.password .Values.mysql.internal) }}
{{- end }}
{{- if .Values.redis.internal }}
{{- if .Values.redis.auth.enabled }}
{{- $_ := set $env "SPRING_REDIS_PASSWORD" .Values.redis.auth.password }}
{{- end }}
{{- else if .Values.redis.external.auth.enabled }}
{{- $_ := set $env "SPRING_REDIS_PASSWORD" .Values.redis.external.auth.password }}
{{- end }}
{{- with .Values.init.superadmin.password }}
{{- $_ := set $env "SUPERADMIN_PASSWORD" . }}
{{- end }}
{{- with .Values.encrypt.rsa.key.publicKey }}
{{- $_ := set $env "SPRING_RSA_PUBLIC_KEY" . }}
{{- end }}
{{- with .Values.encrypt.rsa.key.privateKey }}
{{- $_ := set $env "SPRING_RSA_PRIVATE_KEY" . }}
{{- end }}
{{- with .Values.auth.jwt.publicKey }}
{{- $_ := set $env "AUTH_JWT_PUBLIC_KEY" . }}
{{- end }}
{{- with .Values.auth.jwt.privateKey }}
{{- $_ := set $env "AUTH_JWT_PRIVATE_KEY" . }}
{{- end }}
{{- toYaml $env }}
{{- end }}

{{/*
Redis host and port
*/}}
{{- define "cert-vault.redisHost" -}}
{{- if .Values.redis.internal }}{{ printf "%s-redis-master" .Release.Name }}{{ else }}{{ .Values.redis.external.host }}{{ end }}
{{- end }}

{{- define "cert-vault.redisPort" -}}
{{- if .Values.redis.internal }}6379{{ else }}{{ .Values.redis.external.port }}{{ end }}
{{- end }}
