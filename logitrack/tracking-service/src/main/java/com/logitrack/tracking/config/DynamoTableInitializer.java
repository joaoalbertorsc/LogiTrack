package com.logitrack.tracking.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

/**
 * Creates the tracking table when it does not exist yet, retrying while the DynamoDB endpoint (for example
 * LocalStack) is still starting. It runs while the application context is built, before Kafka listeners start,
 * so the first consumed event never hits a missing table.
 */
public class DynamoTableInitializer {

    static final String PARTITION_KEY = "orderId";
    static final String SORT_KEY = "sortKey";

    private static final Logger log = LoggerFactory.getLogger(DynamoTableInitializer.class);

    private final DynamoDbClient client;
    private final int maxAttempts;
    private final Duration retryDelay;

    public DynamoTableInitializer(DynamoDbClient client, int maxAttempts, Duration retryDelay) {
        this.client = client;
        this.maxAttempts = maxAttempts;
        this.retryDelay = retryDelay;
    }

    public void ensureTable(String tableName) {
        for (int attempt = 1; ; attempt++) {
            try {
                createIfMissing(tableName);
                return;
            } catch (SdkException ex) {
                if (attempt >= maxAttempts) {
                    throw ex;
                }
                log.warn("DynamoDB is not ready (attempt {}/{}): {}", attempt, maxAttempts, ex.getMessage());
                pause();
            }
        }
    }

    private void createIfMissing(String tableName) {
        try {
            client.describeTable(DescribeTableRequest.builder().tableName(tableName).build());
            log.info("DynamoDB table {} already exists", tableName);
        } catch (ResourceNotFoundException notFound) {
            createTable(tableName);
        }
    }

    private void createTable(String tableName) {
        try {
            client.createTable(CreateTableRequest.builder()
                    .tableName(tableName)
                    .attributeDefinitions(
                            AttributeDefinition.builder()
                                    .attributeName(PARTITION_KEY).attributeType(ScalarAttributeType.S).build(),
                            AttributeDefinition.builder()
                                    .attributeName(SORT_KEY).attributeType(ScalarAttributeType.S).build())
                    .keySchema(
                            KeySchemaElement.builder().attributeName(PARTITION_KEY).keyType(KeyType.HASH).build(),
                            KeySchemaElement.builder().attributeName(SORT_KEY).keyType(KeyType.RANGE).build())
                    .billingMode(BillingMode.PAY_PER_REQUEST)
                    .build());
            try (DynamoDbWaiter waiter = client.waiter()) {
                waiter.waitUntilTableExists(DescribeTableRequest.builder().tableName(tableName).build());
            }
            log.info("DynamoDB table {} created", tableName);
        } catch (ResourceInUseException alreadyCreated) {
            log.info("DynamoDB table {} was created concurrently", tableName);
        }
    }

    private void pause() {
        try {
            Thread.sleep(retryDelay.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for DynamoDB", ex);
        }
    }
}
