ALTER TABLE dead_letters
    ADD COLUMN original_timestamp TIMESTAMPTZ,
    DROP CONSTRAINT dead_letters_original_topic_original_partition_original_off_key,
    ADD CONSTRAINT dead_letters_origin_key UNIQUE NULLS NOT DISTINCT
        (original_topic, original_partition, original_offset, original_timestamp);
