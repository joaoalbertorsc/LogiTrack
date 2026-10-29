package com.logitrack.tracking.repository;

import java.util.List;

import com.logitrack.tracking.entity.TrackingEvent;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional;

/**
 * Persistence of order history in DynamoDB.
 */
@Repository
public class TrackingEventRepository {

    private final DynamoDbTable<TrackingEvent> table;

    public TrackingEventRepository(DynamoDbTable<TrackingEvent> table) {
        this.table = table;
    }

    /**
     * Inserts the event. Writing the same event twice is harmless because the key is deterministic.
     */
    public void save(TrackingEvent event) {
        table.putItem(event);
    }

    /**
     * @return the whole history of the order in chronological order
     */
    public List<TrackingEvent> findByOrderId(String orderId) {
        return table.query(QueryConditional.keyEqualTo(Key.builder().partitionValue(orderId).build()))
                .items()
                .stream()
                .toList();
    }
}
