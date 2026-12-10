package com.banking.config;

import com.banking.TransactionProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TransactionProcessingConfig {

    @Bean(destroyMethod = "close")
    public TransactionProcessor transactionProcessor() {
        return new TransactionProcessor(5, 100);
    }
}