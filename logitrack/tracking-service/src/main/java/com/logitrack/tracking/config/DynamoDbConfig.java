package com.logitrack.tracking.config;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import com.logitrack.tracking.entity.TrackingEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

@Configuration
@EnableConfigurationProperties(DynamoDbProperties.class)
public class DynamoDbConfig {

    private static final int TABLE_INIT_ATTEMPTS = 15;
    private static final Duration TABLE_INIT_RETRY_DELAY = Duration.ofSeconds(2);

    @Bean
    DynamoDbClient dynamoDbClient(DynamoDbProperties properties) {
        DynamoDbClientBuilder builder = DynamoDbClient.builder().region(Region.of(properties.region()));
        if (hasText(properties.endpoint())) {
            builder.endpointOverride(URI.create(properties.endpoint()));
        }
        if (hasText(properties.accessKey()) && hasText(properties.secretKey())) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(properties.accessKey(), properties.secretKey())));
        }
        return builder.build();
    }

    @Bean
    DynamoDbEnhancedClient dynamoDbEnhancedClient(DynamoDbClient client) {
        return DynamoDbEnhancedClient.builder().dynamoDbClient(client).build();
    }

    @Bean
    DynamoDbTable<TrackingEvent> trackingEventTable(DynamoDbEnhancedClient enhancedClient, DynamoDbClient client,
                                                    DynamoDbProperties properties) {
        new DynamoTableInitializer(client, TABLE_INIT_ATTEMPTS, TABLE_INIT_RETRY_DELAY)
                .ensureTable(properties.tableName());
        return enhancedClient.table(properties.tableName(), TableSchema.fromBean(TrackingEvent.class));
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
