package com.signmate.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.sql.DataSource;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Vercel requires container services to listen quickly. A fresh database can
 * need longer than its startup window to apply the full Flyway history, so
 * start migrations after the web server is ready and hold API traffic until
 * they finish.
 */
@Component
@Profile("prod")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ProductionDatabaseStartup extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ProductionDatabaseStartup.class);
    private final DataSource dataSource;
    private final String[] locations;
    private final AtomicBoolean migrationComplete = new AtomicBoolean(false);

    public ProductionDatabaseStartup(
            DataSource dataSource,
            @Value("${spring.flyway.locations:classpath:db/migration}") String locations) {
        this.dataSource = dataSource;
        this.locations = Arrays.stream(locations.split(","))
                .map(String::trim)
                .filter(location -> !location.isEmpty())
                .toArray(String[]::new);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void migrateAfterServerStartup() {
        CompletableFuture.runAsync(() -> {
            try {
                log.info("Starting production database migrations in the background");
                Flyway.configure()
                        .dataSource(dataSource)
                        .locations(locations)
                        .load()
                        .migrate();
                migrationComplete.set(true);
                log.info("Production database migrations completed");
            } catch (Exception exception) {
                log.error("Production database migrations failed; API traffic remains paused", exception);
            }
        });
    }

    public boolean isMigrationComplete() {
        return migrationComplete.get();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!migrationComplete.get()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"message\":\"Máy chủ đang khởi tạo dữ liệu. Vui lòng thử lại sau.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
