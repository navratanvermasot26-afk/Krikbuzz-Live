package com.krikbuzz.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.File;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;

@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    @Value("${DATABASE_URL:jdbc:sqlite:./data/krikbuzz.db}")
    private String rawDatabaseUrl;

    @Value("${DATABASE_USERNAME:}")
    private String dbUsername;

    @Value("${DATABASE_PASSWORD:}")
    private String dbPassword;

    private boolean isPostgres = false;

    @Bean
    public DataSource dataSource() {
        HikariConfig config = new HikariConfig();
        String url = rawDatabaseUrl == null || rawDatabaseUrl.isBlank()
                ? "jdbc:sqlite:./data/krikbuzz.db"
                : rawDatabaseUrl.trim();

        if (url.startsWith("postgres://") || url.startsWith("postgresql://")) {
            isPostgres = true;
            configureFromPostgresUri(config, url);
        } else if (url.startsWith("jdbc:postgresql://")) {
            isPostgres = true;
            config.setJdbcUrl(url);
            config.setDriverClassName("org.postgresql.Driver");
            if (!dbUsername.isBlank()) config.setUsername(dbUsername);
            if (!dbPassword.isBlank()) config.setPassword(dbPassword);
            config.setMaximumPoolSize(10);
        } else {
            isPostgres = false;
            String jdbcUrl = url.startsWith("jdbc:sqlite:") ? url : "jdbc:sqlite:" + url.replaceFirst("^sqlite://", "");
            ensureSqliteDirectory(jdbcUrl);
            config.setJdbcUrl(jdbcUrl);
            config.setDriverClassName("org.sqlite.JDBC");
            // Single writer connection prevents SQLITE_BUSY under concurrent simulator + API traffic
            config.setMaximumPoolSize(1);
            config.setConnectionInitSql("PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL; PRAGMA busy_timeout=5000;");
            log.info("Configured SQLite database at {}", jdbcUrl);
        }

        HikariDataSource ds = new HikariDataSource(config);
        if (!isPostgres) {
            try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL;");
                stmt.execute("PRAGMA busy_timeout=5000;");
            } catch (Exception e) {
                log.warn("Could not apply SQLite PRAGMAs on startup: {}", e.getMessage());
            }
        }
        return ds;
    }

    @Bean
    public HibernatePropertiesCustomizer hibernatePropertiesCustomizer() {
        return props -> {
            if (isPostgres || isPostgresUrl(rawDatabaseUrl)) {
                props.put("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect");
            } else {
                props.put("hibernate.dialect", "org.hibernate.community.dialect.SQLiteDialect");
            }
        };
    }

    private boolean isPostgresUrl(String url) {
        return url != null && (url.startsWith("postgres://")
                || url.startsWith("postgresql://")
                || url.startsWith("jdbc:postgresql://"));
    }

    private void configureFromPostgresUri(HikariConfig config, String uriStr) {
        try {
            URI uri = URI.create(uriStr);
            String userInfo = uri.getUserInfo();
            if (userInfo != null && !userInfo.isBlank()) {
                String[] parts = userInfo.split(":", 2);
                config.setUsername(URLDecoder.decode(parts[0], StandardCharsets.UTF_8));
                if (parts.length > 1) {
                    config.setPassword(URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
                }
            } else {
                if (!dbUsername.isBlank()) config.setUsername(dbUsername);
                if (!dbPassword.isBlank()) config.setPassword(dbPassword);
            }
            int port = uri.getPort() > 0 ? uri.getPort() : 5432;
            String query = uri.getQuery() != null ? "?" + uri.getQuery() : "";
            String jdbc = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath() + query;
            config.setJdbcUrl(jdbc);
            config.setDriverClassName("org.postgresql.Driver");
            config.setMaximumPoolSize(10);
            log.info("Configured PostgreSQL database at {}:{}{}", uri.getHost(), port, uri.getPath());
        } catch (Exception e) {
            throw new IllegalStateException("Invalid PostgreSQL DATABASE_URL", e);
        }
    }

    private void ensureSqliteDirectory(String jdbcUrl) {
        String path = jdbcUrl.substring("jdbc:sqlite:".length());
        if (path.startsWith(":memory:") || path.startsWith("file::memory:")) {
            return;
        }
        int qIdx = path.indexOf('?');
        if (qIdx > 0) {
            path = path.substring(0, qIdx);
        }
        File dbFile = new File(path);
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }
}
