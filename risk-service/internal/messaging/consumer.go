package messaging

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"sync"
	"time"

	"github.com/twmb/franz-go/pkg/kadm"
	"github.com/twmb/franz-go/pkg/kerr"
	"github.com/twmb/franz-go/pkg/kgo"

	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/store"
)

const (
	batchSize         = 100
	partitions        = 3
	permanentAttempts = 3
	attemptTimeout    = 10 * time.Second
	firstRetryDelay   = 500 * time.Millisecond
	maxRetryDelay     = 5 * time.Second
)

type Assessor interface {
	Assess(ctx context.Context, transfer risk.Transfer) (risk.Decision, error)
}

type Consumer struct {
	client   *kgo.Client
	assessor Assessor
	stop     context.CancelCauseFunc
}

func NewConsumer(brokers []string, assessor Assessor) (*Consumer, error) {
	client, err := kgo.NewClient(
		kgo.SeedBrokers(brokers...),
		kgo.ConsumerGroup("risk-service"),
		kgo.ConsumeTopics(CommandsTopic),
		kgo.ConsumeResetOffset(kgo.NewOffset().AtStart()),
		kgo.SessionTimeout(10*time.Second),
		kgo.DisableAutoCommit(),
		kgo.BlockRebalanceOnPoll(),
		kgo.ProducerLinger(0),
		kgo.ProducerBatchCompression(kgo.NoCompression()),
	)
	if err != nil {
		return nil, fmt.Errorf("create Kafka client: %w", err)
	}
	return &Consumer{client: client, assessor: assessor}, nil
}

func (c *Consumer) CreateTopics(ctx context.Context) error {
	results, err := kadm.NewClient(c.client).CreateTopics(ctx, partitions, -1, nil,
		CommandsTopic, CommandsTopic+deadLetterSuffix, EventsTopic, EventsTopic+deadLetterSuffix)
	if err != nil {
		return fmt.Errorf("create topics: %w", err)
	}
	for _, result := range results {
		if result.Err != nil && !errors.Is(result.Err, kerr.TopicAlreadyExists) {
			return fmt.Errorf("create topic %s: %w", result.Topic, result.Err)
		}
	}
	return nil
}

func (c *Consumer) Ping(ctx context.Context) error {
	return c.client.Ping(ctx)
}

// Run returns an error when a topic was deleted, because the Kafka client only accepts its replacement after a restart.
func (c *Consumer) Run(parent context.Context) error {
	defer c.client.CloseAllowingRebalance()
	ctx, stop := context.WithCancelCause(parent)
	defer stop(nil)
	c.stop = stop
	c.consume(ctx)
	if parent.Err() != nil {
		return nil
	}
	return context.Cause(ctx)
}

func (c *Consumer) consume(ctx context.Context) {
	for {
		fetches := c.client.PollRecords(ctx, batchSize)
		if ctx.Err() != nil {
			return
		}
		fetches.EachError(func(topic string, partition int32, err error) {
			slog.Warn("Kafka read failed", "topic", topic, "partition", partition, "error", err)
			c.stopIfDeleted(topic, err)
		})
		c.processBatch(ctx, fetches)
		if ctx.Err() != nil {
			return
		}
		if err := c.client.CommitUncommittedOffsets(ctx); err != nil {
			slog.Warn("Offsets not committed, messages will be repeated", "error", err)
		}
		c.client.AllowRebalance()
	}
}

func (c *Consumer) processBatch(ctx context.Context, fetches kgo.Fetches) {
	var active sync.WaitGroup
	fetches.EachPartition(func(partition kgo.FetchTopicPartition) {
		active.Go(func() {
			for _, record := range partition.Records {
				c.process(ctx, record)
			}
		})
	})
	active.Wait()
}

func (c *Consumer) process(ctx context.Context, record *kgo.Record) {
	ctx, span := startReceive(ctx, record)
	defer span.End()
	transfer, err := decode(record.Value)
	if err != nil {
		c.discard(ctx, record, "InvalidMessageException", err)
		return
	}
	decision, err := c.assess(ctx, transfer)
	if ctx.Err() != nil {
		return
	}
	if err != nil {
		c.discard(ctx, record, "AssessmentException", err)
		return
	}
	event, err := answer(transfer.ID, decision)
	if err != nil {
		c.discard(ctx, record, "AssessmentException", err)
		return
	}
	c.send(ctx, event)
}

func (c *Consumer) assess(ctx context.Context, transfer risk.Transfer) (risk.Decision, error) {
	delay := firstRetryDelay
	for permanent := 0; ; {
		decision, err := c.assessOnce(ctx, transfer)
		if err == nil || ctx.Err() != nil {
			return decision, err
		}
		if !store.IsTemporary(err) {
			permanent++
		}
		if permanent == permanentAttempts {
			return decision, err
		}
		slog.Warn("Assessment will be repeated", "transfer", transfer.ID, "error", err)
		wait(ctx, delay)
		delay = min(delay*2, maxRetryDelay)
	}
}

func (c *Consumer) assessOnce(ctx context.Context, transfer risk.Transfer) (risk.Decision, error) {
	attempt, cancel := context.WithTimeout(ctx, attemptTimeout)
	defer cancel()
	return c.assessor.Assess(attempt, transfer)
}

func (c *Consumer) discard(ctx context.Context, record *kgo.Record, errorType string, cause error) {
	slog.Error("Message moved to the dead letter topic",
		"topic", record.Topic, "partition", record.Partition, "offset", record.Offset, "error", cause)
	markFailed(ctx, cause)
	c.send(ctx, deadLetter(record, errorType))
}

func (c *Consumer) send(ctx context.Context, record *kgo.Record) {
	ctx, span := startSend(ctx, record)
	defer span.End()
	for ctx.Err() == nil {
		err := c.client.ProduceSync(ctx, record).FirstErr()
		if err == nil {
			return
		}
		slog.Warn("Message will be sent again", "topic", record.Topic, "error", err)
		c.stopIfDeleted(record.Topic, err)
		wait(ctx, firstRetryDelay)
	}
}

func (c *Consumer) stopIfDeleted(topic string, err error) {
	if errors.Is(err, kerr.UnknownTopicID) || errors.Is(err, kerr.UnknownTopicOrPartition) {
		c.stop(fmt.Errorf("topic %s was deleted: %w", topic, err))
	}
}

func wait(ctx context.Context, delay time.Duration) {
	select {
	case <-ctx.Done():
	case <-time.After(delay):
	}
}
