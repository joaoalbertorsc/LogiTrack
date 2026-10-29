package com.logitrack.tracking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * DynamoDB connection settings. The defaults point to LocalStack; clear {@code endpoint} (and the keys) to use
 * real AWS with the default credentials provider chain.
 */
@ConfigurationProperties(prefix = "logitrack.dynamodb")
public record DynamoDbProperties(String endpoint, String region, String accessKey, String secretKey,
                                 String tableName) {
}
