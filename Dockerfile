# The EasyLife API.
FROM golang:1.27-trixie AS build
WORKDIR /api
COPY api/go.mod api/go.sum ./
RUN go mod download
COPY api/ ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/easylife ./cmd/easylife

FROM debian:trixie-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates tzdata \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --uid 10001 --create-home app
ENV TZ=America/Sao_Paulo ADDR=:8080
COPY --from=build /out/easylife /app/easylife
USER app
EXPOSE 8080
CMD ["/app/easylife"]
