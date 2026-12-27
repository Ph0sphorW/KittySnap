package org.icarus.kittysnap.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.icarus.kittysnap.config.ConfigurationManager;

import java.sql.Connection;
import java.sql.SQLException;

import static org.icarus.kittysnap.message.Placeholders.of;

public class ConnectionPoolManager {

    private final ConfigurationManager cfg;
    private HikariDataSource dataSource;

    ConnectionPoolManager(ConfigurationManager cfg) {
        this.cfg = cfg;
    }

    private HikariConfig poolConfig() {
        var settings = cfg.getConfig().getDatabase();
        var pool = settings.getPool();
        HikariConfig hk = new HikariConfig();
        hk.setJdbcUrl(settings.getJdbcUrl());
        hk.setDriverClassName(settings.getDriverClass());
        hk.setUsername(settings.getUsername());
        hk.setPassword(settings.getPassword());
        hk.setMaximumPoolSize(pool.getMaxSize());
        hk.setMinimumIdle(pool.getMinIdle());
        hk.setConnectionTimeout(pool.getConnectionTimeout());
        hk.setIdleTimeout(pool.getIdleTimeout());
        hk.setMaxLifetime(pool.getMaxLifetime());
        hk.setPoolName(pool.getPoolName());

        if (pool.isCachePrepStmts()) {
            hk.addDataSourceProperty("cachePrepStmts", "true");
            hk.addDataSourceProperty("prepStmtCacheSize", String.valueOf(pool.getPrepStmtCacheSize()));
            hk.addDataSourceProperty("prepStmtCacheSqlLimit", String.valueOf(pool.getPrepStmtCacheSqlLimit()));
        }

        return hk;
    }

    boolean init() {
        try {
            dataSource = new HikariDataSource(poolConfig());
        } catch (Exception e) {
            cfg.log().severe("database.connect-error", of("message", e.getMessage()));
            return false;
        }

        // 测试连接
        try (Connection conn = getConnection()) {
            if (conn == null) {
                cfg.log().severe("database.connect-error", of("message", "Database connection error"));
                return false;
            }
        } catch (SQLException e) {
            cfg.log().severe("database.connect-error", of("message", e.getMessage()));
            return false;
        }

        return true;
    }

    Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) return null;
        return dataSource.getConnection();
    }


    boolean isReady() {
        return dataSource != null && !dataSource.isClosed();
    }

    /**
     * 获取连接池统计信息
     */
    PoolStats getPoolStats() {
        if (dataSource == null || dataSource.isClosed()) return new PoolStats(0, 0, 0);
        var mx = dataSource.getHikariPoolMXBean();
        return new PoolStats(mx.getActiveConnections(), mx.getIdleConnections(),
                mx.getThreadsAwaitingConnection());
    }

    record PoolStats(int active, int idle, int waiting) {
    }

    void shutdown() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
