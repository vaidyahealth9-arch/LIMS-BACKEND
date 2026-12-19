package com.halo.lims.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FlywayConfig {

    @Value("${app.flyway.repair-on-startup:false}")
    private boolean repairOnStartup;

    /**
     * Custom Flyway migration strategy. Repair is opt-in only so checksum
     * mismatches or failed migrations fail fast in production.
     */
    @Bean
    public FlywayMigrationStrategy flywayMigrationStrategy() {
        return flyway -> {
            if (repairOnStartup) {
                flyway.repair();
            }
            flyway.migrate();
        };
    }
}
