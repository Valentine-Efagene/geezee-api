{{- define "geezee.labels" -}}
app.kubernetes.io/part-of: geezee-test
app.kubernetes.io/name: {{ . }}
{{- end }}

{{- /* The database of one slot: geezee_uat, geezee_uat_1, ... */ -}}
{{- define "geezee.database" -}}
geezee_uat{{ if . }}_{{ . }}{{ end }}
{{- end }}

{{- /* Docker Desktop and k3s open a LoadBalancer's port on the machine itself. */ -}}
{{- define "geezee.hostService" -}}
apiVersion: v1
kind: Service
metadata:
  name: {{ .name }}
  labels: {{- include "geezee.labels" .name | nindent 4 }}
spec:
  type: LoadBalancer
  selector:
    app.kubernetes.io/name: {{ .name }}
  ports:
    - port: {{ .port }}
      targetPort: {{ .targetPort }}
{{- end }}
