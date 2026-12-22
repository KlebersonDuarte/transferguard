FROM bufbuild/buf:1.76.0 AS buf

FROM golang:1.27.5 AS generate
COPY --from=buf /usr/local/bin/buf /usr/local/bin/buf
RUN go install google.golang.org/protobuf/cmd/protoc-gen-go@v1.36.12
WORKDIR /contracts
COPY buf.yaml buf.gen.yaml ./
COPY src/main/proto src/main/proto
RUN buf generate

FROM scratch
COPY --from=generate /contracts/generated /
