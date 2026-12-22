package messaging

import (
	"context"

	"github.com/twmb/franz-go/pkg/kgo"
	"go.opentelemetry.io/otel"
	"go.opentelemetry.io/otel/attribute"
	"go.opentelemetry.io/otel/codes"
	"go.opentelemetry.io/otel/propagation"
	"go.opentelemetry.io/otel/trace"
)

var propagator = propagation.TraceContext{}

type headerCarrier struct {
	record *kgo.Record
}

func (c headerCarrier) Get(key string) string {
	for _, header := range c.record.Headers {
		if header.Key == key {
			return string(header.Value)
		}
	}
	return ""
}

func (c headerCarrier) Set(key, value string) {
	c.record.Headers = append(c.record.Headers, kgo.RecordHeader{Key: key, Value: []byte(value)})
}

func (c headerCarrier) Keys() []string {
	keys := make([]string, len(c.record.Headers))
	for i, header := range c.record.Headers {
		keys[i] = header.Key
	}
	return keys
}

func startSpan(ctx context.Context, name string, kind trace.SpanKind, topic string) (context.Context, trace.Span) {
	return otel.Tracer("risk-service/messaging").Start(ctx, name,
		trace.WithSpanKind(kind),
		trace.WithAttributes(
			attribute.String("messaging.system", "kafka"),
			attribute.String("messaging.destination.name", topic)))
}

func startReceive(ctx context.Context, record *kgo.Record) (context.Context, trace.Span) {
	parent := propagator.Extract(ctx, headerCarrier{record})
	return startSpan(parent, record.Topic+" process", trace.SpanKindConsumer, record.Topic)
}

func startSend(ctx context.Context, record *kgo.Record) (context.Context, trace.Span) {
	ctx, span := startSpan(ctx, record.Topic+" send", trace.SpanKindProducer, record.Topic)
	propagator.Inject(ctx, headerCarrier{record})
	return ctx, span
}

func markFailed(ctx context.Context, cause error) {
	span := trace.SpanFromContext(ctx)
	span.RecordError(cause)
	span.SetStatus(codes.Error, "message moved to the dead letter topic")
}
