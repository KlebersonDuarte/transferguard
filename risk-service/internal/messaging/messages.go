package messaging

import (
	"encoding/binary"
	"errors"
	"fmt"

	"github.com/google/uuid"
	"github.com/twmb/franz-go/pkg/kgo"
	"google.golang.org/protobuf/proto"
	"google.golang.org/protobuf/types/known/timestamppb"

	contracts "github.com/KlebersonDuarte/transferguard/risk-service/internal/contracts/transferguard/v1"
	"github.com/KlebersonDuarte/transferguard/risk-service/internal/risk"
)

const (
	CommandsTopic    = "risk.commands"
	EventsTopic      = "risk.events"
	deadLetterSuffix = ".dlt"

	maxAccountNumberLength  = 20
	maxDeadLetterFieldBytes = 200_000
)

func decode(payload []byte) (risk.Transfer, error) {
	var command contracts.RiskCommand
	if err := proto.Unmarshal(payload, &command); err != nil {
		return risk.Transfer{}, fmt.Errorf("read message: %w", err)
	}
	id, err := uuid.Parse(command.GetMetadata().GetTransferId())
	if err != nil {
		return risk.Transfer{}, fmt.Errorf("read transfer ID: %w", err)
	}
	request := command.GetAssessTransfer()
	if request == nil {
		return risk.Transfer{}, errors.New("command without content")
	}
	account := request.GetSourceAccountNumber()
	if account == "" || len(account) > maxAccountNumberLength {
		return risk.Transfer{}, errors.New("invalid source account")
	}
	if request.GetAmountCents() <= 0 {
		return risk.Transfer{}, errors.New("amount is not positive")
	}
	if err := request.GetRequestedAt().CheckValid(); err != nil {
		return risk.Transfer{}, fmt.Errorf("read request time: %w", err)
	}
	return risk.Transfer{
		ID:            id,
		SourceAccount: account,
		AmountCents:   request.GetAmountCents(),
		RequestedAt:   request.GetRequestedAt().AsTime(),
	}, nil
}

func answer(transferID uuid.UUID, decision risk.Decision) (*kgo.Record, error) {
	event := &contracts.RiskEvent{
		Metadata: &contracts.Metadata{
			MessageId:  uuid.NewString(),
			TransferId: transferID.String(),
			OccurredAt: timestamppb.Now(),
		},
	}
	if decision.Approved() {
		event.Event = &contracts.RiskEvent_RiskApproved{RiskApproved: &contracts.RiskApproved{}}
	} else {
		event.Event = &contracts.RiskEvent_RiskDeclined{
			RiskDeclined: &contracts.RiskDeclined{ReasonCodes: decision.Reasons},
		}
	}
	payload, err := proto.Marshal(event)
	if err != nil {
		return nil, fmt.Errorf("write event: %w", err)
	}
	return &kgo.Record{Topic: EventsTopic, Key: []byte(transferID.String()), Value: payload}, nil
}

// The header names and encodings match Spring Kafka, because transfer-service stores the dead letters of every service.
func deadLetter(record *kgo.Record, errorType string) *kgo.Record {
	return &kgo.Record{
		Topic: record.Topic + deadLetterSuffix,
		Key:   unlessTooLarge(record.Key),
		Value: unlessTooLarge(record.Value),
		Headers: []kgo.RecordHeader{
			{Key: "kafka_dlt-original-topic", Value: []byte(record.Topic)},
			{Key: "kafka_dlt-original-partition", Value: binary.BigEndian.AppendUint32(nil, uint32(record.Partition))},
			{Key: "kafka_dlt-original-offset", Value: binary.BigEndian.AppendUint64(nil, uint64(record.Offset))},
			{Key: "kafka_dlt-original-timestamp", Value: binary.BigEndian.AppendUint64(nil, uint64(record.Timestamp.UnixMilli()))},
			{Key: "kafka_dlt-exception-fqcn", Value: []byte(errorType)},
		},
	}
}

func unlessTooLarge(field []byte) []byte {
	if len(field) > maxDeadLetterFieldBytes {
		return nil
	}
	return field
}
