package io.github._16kush.idemcheck.kafka;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;

/**
 * What a consumer sees after it crashes between handling messages and committing their offsets:
 * everything since the last commit, again.
 */
public final class Redelivery {

    private Redelivery() {
    }

    /**
     * Moves each assigned partition back to its committed offset, or to the beginning if nothing
     * was ever committed. The next {@code poll()} returns the uncommitted messages a second time.
     */
    public static void rewindToCommitted(Consumer<?, ?> consumer) {
        Set<TopicPartition> assigned = consumer.assignment();
        Map<TopicPartition, OffsetAndMetadata> committed = consumer.committed(assigned);
        for (TopicPartition partition : assigned) {
            OffsetAndMetadata offset = committed.get(partition);
            if (offset == null) {
                consumer.seekToBeginning(List.of(partition));
            } else {
                consumer.seek(partition, offset.offset());
            }
        }
    }
}
