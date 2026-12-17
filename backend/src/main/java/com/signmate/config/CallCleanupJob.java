package com.signmate.config;

import com.signmate.service.CallService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration
@EnableScheduling
@ConditionalOnProperty(
    name = "app.call-cleanup.enabled",
    havingValue = "true",
    matchIfMissing = true
)
public class CallCleanupJob {

    private final CallService calls;
    private final ObjectProvider<ProductionDatabaseStartup> databaseStartup;

    public CallCleanupJob(
            CallService calls,
            ObjectProvider<ProductionDatabaseStartup> databaseStartup) {
        this.calls = calls;
        this.databaseStartup = databaseStartup;
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 30000)
    public void cleanup() {
        ProductionDatabaseStartup startup = databaseStartup.getIfAvailable();
        if (startup != null && !startup.isMigrationComplete()) return;
        calls.cleanup();
    }
}
