package com.logitrack.tracking.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableRequest;
import software.amazon.awssdk.services.dynamodb.model.DescribeTableResponse;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException;
import software.amazon.awssdk.services.dynamodb.waiters.DynamoDbWaiter;

@ExtendWith(MockitoExtension.class)
class DynamoTableInitializerTest {

    private static final String TABLE = "logitrack-tracking-events";

    @Mock
    private DynamoDbClient client;

    @Mock
    private DynamoDbWaiter waiter;

    private DynamoTableInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new DynamoTableInitializer(client, 3, Duration.ZERO);
    }

    @Test
    void doesNothingWhenTheTableAlreadyExists() {
        when(client.describeTable(any(DescribeTableRequest.class))).thenReturn(DescribeTableResponse.builder().build());

        initializer.ensureTable(TABLE);

        verify(client, never()).createTable(any(CreateTableRequest.class));
    }

    @Test
    void createsTheTableWithOrderIdAsHashKeyAndSortKeyAsRangeKey() {
        when(client.describeTable(any(DescribeTableRequest.class))).thenThrow(ResourceNotFoundException.builder().build());
        when(client.waiter()).thenReturn(waiter);

        initializer.ensureTable(TABLE);

        ArgumentCaptor<CreateTableRequest> captor = ArgumentCaptor.forClass(CreateTableRequest.class);
        verify(client).createTable(captor.capture());
        CreateTableRequest request = captor.getValue();
        assertThat(request.tableName()).isEqualTo(TABLE);
        assertThat(request.billingMode()).isEqualTo(BillingMode.PAY_PER_REQUEST);
        assertThat(request.keySchema()).extracting(KeySchemaElement::attributeName, KeySchemaElement::keyType)
                .containsExactly(tuple("orderId", KeyType.HASH), tuple("sortKey", KeyType.RANGE));
        verify(waiter).waitUntilTableExists(any(DescribeTableRequest.class));
    }

    @Test
    void toleratesAConcurrentCreation() {
        when(client.describeTable(any(DescribeTableRequest.class))).thenThrow(ResourceNotFoundException.builder().build());
        when(client.createTable(any(CreateTableRequest.class))).thenThrow(ResourceInUseException.builder().build());

        initializer.ensureTable(TABLE);

        verify(client).createTable(any(CreateTableRequest.class));
    }

    @Test
    void retriesWhileTheEndpointIsStillStarting() {
        when(client.describeTable(any(DescribeTableRequest.class)))
                .thenThrow(SdkClientException.create("connection refused"))
                .thenThrow(SdkClientException.create("connection refused"))
                .thenReturn(DescribeTableResponse.builder().build());

        initializer.ensureTable(TABLE);

        verify(client, times(3)).describeTable(any(DescribeTableRequest.class));
    }

    @Test
    void givesUpAfterTheLastAttempt() {
        when(client.describeTable(any(DescribeTableRequest.class)))
                .thenThrow(SdkClientException.create("connection refused"));

        assertThatThrownBy(() -> initializer.ensureTable(TABLE)).isInstanceOf(SdkClientException.class);

        verify(client, times(3)).describeTable(any(DescribeTableRequest.class));
    }
}
