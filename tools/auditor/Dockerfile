FROM golang:1.27.5 AS build
WORKDIR /build
COPY go.mod go.sum ./
RUN go mod download
COPY main.go ./
COPY internal internal
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /auditor .

FROM alpine:3.25.1
RUN apk upgrade --no-cache && adduser -S -H app
COPY --from=build /auditor /usr/local/bin/auditor
USER app
ENTRYPOINT ["auditor"]
