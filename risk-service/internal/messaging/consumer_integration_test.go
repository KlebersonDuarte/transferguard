//go:build integration

package messaging

import (
	"bytes"
	"context"
	"encoding/binary"
	"errors"
	"slices"
	"strings"
	"sync"
	"testing"
	"time"
	_ "time/tzdata"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/twmb/franz-go/pkg/kadm"
	"github.com/twmb/franz-go/pkg/kgo"
	"google.golang.org/protobuf/proto"
	"google.golang.org/protobuf/types/known/timestamppb"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/config"
	contracts "github.com/KlebersonDuarte/transferguard/risk-service/internal/contracts/transferguard/v1"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/store"
)

type failingAssessor struct {
	*store.Store
	mutex    sync.Mutex
	failures map[uuid.UUID][]error
}

func (f *failingAssessor) Assess(ctx context.Context, transfer risk.Transfer) (risk.Decision, error) {
	f.mutex.Lock()
	pending := f.failures[transfer.ID]
	if len(pending) > 0 {
		f.failures[transfer.ID] = pending[1:]
	}
	f.mutex.Unlock()
	if len(pending) > 0 {
		return risk.Decision{}, pending[0]
	}
	return f.Store.Assess(ctx, transfer)
}

func (f *failingAssessor) failFor(id string, failures ...error) {
	f.mutex.Lock()
	defer f.mutex.Unlock()
	f.failures[uuid.MustParse(id)] = failures
}

type fixture struct {
	t        *testing.T
	kafka    *kgo.Client
	assessor *failingAssessor
	stopped  chan error
}

func start(t *testing.T) fixture {
	t.Helper()
	settings, err := config.Load()
	if err != nil {
		t.Fatal(err)
	}
	if err := store.Migrate(t.Context(), settings.OwnerURL); err != nil {
		t.Fatal(err)
	}
	pool, err := pgxpool.New(context.Background(), settings.AppURL)
	if err != nil {
		t.Fatal(err)
	}
	assessor := &failingAssessor{Store: store.New(pool, settings.Policy), failures: map[uuid.UUID][]error{}}
	consumer, err := NewConsumer(settings.Brokers, assessor)
	if err != nil {
		t.Fatal(err)
	}
	if err := consumer.CreateTopics(t.Context()); err != nil {
		t.Fatal(err)
	}
	kafka, err := kgo.NewClient(
		kgo.SeedBrokers(settings.Brokers...),
		kgo.ConsumeTopics(EventsTopic, CommandsTopic+deadLetterSuffix),
		kgo.ProducerBatchMaxBytes(1<<20),
		kgo.ConsumeResetOffset(kgo.NewOffset().AtStart()),
	)
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	stopped := make(chan error, 1)
	go func() {
		defer close(stopped)
		stopped <- consumer.Run(ctx)
	}()
	t.Cleanup(func() {
		cancel()
		for err := range stopped {
			if err != nil {
				t.Errorf("consumer stopped: %v", err)
			}
		}
		kafka.Close()
		pool.Close()
	})
	return fixture{t, kafka, assessor, stopped}
}

func command(id string, amountCents int64) *contracts.RiskCommand {
	return &contracts.RiskCommand{
		Metadata: &contracts.Metadata{MessageId: uuid.NewString(), TransferId: id},
		Command: &contracts.RiskCommand_AssessTransfer{AssessTransfer: &contracts.AssessTransfer{
			SourceAccountNumber: uuid.NewString()[:18],
			AmountCents:         amountCents,
			RequestedAt:         timestamppb.New(time.Date(2026, 12, 22, 15, 0, 0, 0, time.UTC)),
		}},
	}
}

func encode(t *testing.T, message proto.Message) []byte {
	t.Helper()
	payload, err := proto.Marshal(message)
	if err != nil {
		t.Fatal(err)
	}
	return payload
}

func (f fixture) send(key string, payload []byte) *kgo.Record {
	f.t.Helper()
	record := &kgo.Record{Topic: CommandsTopic, Key: []byte(key), Value: payload}
	if err := f.kafka.ProduceSync(f.t.Context(), record).FirstErr(); err != nil {
		f.t.Fatal(err)
	}
	return record
}

func (f fixture) receive(topic, key string) *kgo.Record {
	f.t.Helper()
	ctx, cancel := context.WithTimeout(f.t.Context(), 20*time.Second)
	defer cancel()
	for ctx.Err() == nil {
		for _, record := range f.kafka.PollRecords(ctx, 1).Records() {
			if record.Topic == topic && string(record.Key) == key {
				return record
			}
		}
	}
	f.t.Fatalf("nothing arrived in %s for %s", topic, key)
	return nil
}

func (f fixture) receiveAnswer(id string) *contracts.RiskEvent {
	f.t.Helper()
	var event contracts.RiskEvent
	if err := proto.Unmarshal(f.receive(EventsTopic, id).Value, &event); err != nil {
		f.t.Fatal(err)
	}
	if event.GetMetadata().GetTransferId() != id {
		f.t.Fatalf("answer for %s, want %s", event.GetMetadata().GetTransferId(), id)
	}
	return &event
}

func header(record *kgo.Record, name string) []byte {
	for _, header := range record.Headers {
		if header.Key == name {
			return header.Value
		}
	}
	return nil
}

func TestConsumer(t *testing.T) {
	kafka := start(t)

	t.Run("approves", func(t *testing.T) {
		id := uuid.NewString()
		kafka.send(id, encode(t, command(id, 500_000)))
		if kafka.receiveAnswer(id).GetRiskApproved() == nil {
			t.Error("transfer was not approved")
		}
	})

	t.Run("continues the trace of the command", func(t *testing.T) {
		const traceID = "4bf92f3577b34da6a3ce929d0e0e4736"
		id := uuid.NewString()
		record := &kgo.Record{
			Topic: CommandsTopic,
			Key:   []byte(id),
			Value: encode(t, command(id, 1)),
			Headers: []kgo.RecordHeader{
				{Key: "traceparent", Value: []byte("00-" + traceID + "-00f067aa0ba902b7-01")},
			},
		}
		if err := kafka.kafka.ProduceSync(t.Context(), record).FirstErr(); err != nil {
			t.Fatal(err)
		}
		if got := string(header(kafka.receive(EventsTopic, id), "traceparent")); !strings.Contains(got, traceID) {
			t.Errorf("traceparent = %q, want trace %s", got, traceID)
		}
	})

	t.Run("repeats the same decision", func(t *testing.T) {
		id := uuid.NewString()
		payload := encode(t, command(id, 500_001))
		kafka.send(id, payload)
		kafka.send(id, payload)
		for range 2 {
			reasons := kafka.receiveAnswer(id).GetRiskDeclined().GetReasonCodes()
			if !slices.Equal(reasons, []string{risk.AmountLimitExceeded}) {
				t.Errorf("reasons = %v", reasons)
			}
		}
	})

	t.Run("moves unusable messages aside and continues", func(t *testing.T) {
		id := uuid.NewString()
		withoutAmount := encode(t, command(id, 0))
		for _, payload := range [][]byte{[]byte("garbage"), withoutAmount} {
			sent := kafka.send(id, payload)
			received := kafka.receive(CommandsTopic+deadLetterSuffix, id)
			if !bytes.Equal(received.Value, payload) {
				t.Errorf("payload changed to %q", received.Value)
			}
			if got := string(header(received, "kafka_dlt-original-topic")); got != CommandsTopic {
				t.Errorf("original topic = %q", got)
			}
			if got := binary.BigEndian.Uint32(header(received, "kafka_dlt-original-partition")); got != uint32(sent.Partition) {
				t.Errorf("original partition = %d, want %d", got, sent.Partition)
			}
			if got := binary.BigEndian.Uint64(header(received, "kafka_dlt-original-offset")); got != uint64(sent.Offset) {
				t.Errorf("original offset = %d, want %d", got, sent.Offset)
			}
		}
		kafka.send(id, encode(t, command(id, 1)))
		if kafka.receiveAnswer(id).GetRiskApproved() == nil {
			t.Error("the next transfer was not approved")
		}
	})

	t.Run("moves oversized garbage aside without its payload", func(t *testing.T) {
		id := uuid.NewString()
		kafka.send(id, make([]byte, 1_020_000))
		if received := kafka.receive(CommandsTopic+deadLetterSuffix, id); received.Value != nil {
			t.Errorf("payload has %d bytes", len(received.Value))
		}
		kafka.send(id, encode(t, command(id, 1)))
		if kafka.receiveAnswer(id).GetRiskApproved() == nil {
			t.Error("the next transfer was not approved")
		}
	})

	t.Run("waits for the database", func(t *testing.T) {
		id := uuid.NewString()
		down := errors.New("connection refused")
		kafka.assessor.failFor(id, down, down, &pgconn.PgError{Code: "57P01"}, down)
		kafka.send(id, encode(t, command(id, 1)))
		if kafka.receiveAnswer(id).GetRiskApproved() == nil {
			t.Error("transfer was not approved after the outage")
		}
	})

	t.Run("gives up on permanent failures", func(t *testing.T) {
		id := uuid.NewString()
		broken := &pgconn.PgError{Code: "42703"}
		kafka.assessor.failFor(id, broken, broken, broken)
		kafka.send(id, encode(t, command(id, 1)))
		received := kafka.receive(CommandsTopic+deadLetterSuffix, id)
		if got := string(header(received, "kafka_dlt-exception-fqcn")); got != "AssessmentException" {
			t.Errorf("error type = %q", got)
		}
	})
}

func TestDeletedTopicStopsTheConsumer(t *testing.T) {
	for _, topic := range []string{CommandsTopic, EventsTopic} {
		t.Run(topic, func(t *testing.T) {
			kafka := start(t)
			id := uuid.NewString()
			kafka.send(id, encode(t, command(id, 1)))
			kafka.receiveAnswer(id)

			if _, err := kadm.NewClient(kafka.kafka).DeleteTopic(t.Context(), topic); err != nil {
				t.Fatal(err)
			}
			if topic == EventsTopic {
				kafka.send(id, encode(t, command(id, 1)))
			}

			select {
			case err := <-kafka.stopped:
				if err == nil {
					t.Error("stopped without an error")
				}
			case <-time.After(30 * time.Second):
				t.Error("the consumer did not notice the deleted topic")
			}
		})
	}
}
