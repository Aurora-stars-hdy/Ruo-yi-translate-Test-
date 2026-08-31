package com.ruoyi.database.support;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 针对真实达梦实例的 JDBC 回归测试。
 *
 * <p>只有设置 DM_JDBC_URL 后才运行，避免普通单元测试依赖外部数据库。</p>
 */
class DamengJdbcRegressionTest
{
    private static final String TABLE = "JDBC_REGRESSION_PROBE";
    private static String url;
    private static String username;
    private static String password;

    @BeforeAll
    static void prepare() throws Exception
    {
        url = System.getenv("DM_JDBC_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "未设置 DM_JDBC_URL，跳过真实达梦回归");
        username = env("DM_JDBC_USERNAME", "RUOYI");
        password = env("DM_JDBC_PASSWORD", "RuoYiApp2026!");
        Class.forName("dm.jdbc.driver.DmDriver");

        try (Connection connection = connect(); Statement statement = connection.createStatement())
        {
            dropProbeTable(statement);
            statement.execute("create table " + TABLE + " ("
                    + "id bigint identity(1, 1) primary key, "
                    + "code varchar(64) not null, "
                    + "amount decimal(18, 2), "
                    + "enabled bit, "
                    + "payload clob, "
                    + "binary_payload blob, "
                    + "created_at timestamp)");
        }
    }

    @AfterAll
    static void cleanup() throws Exception
    {
        if (url == null || url.isBlank())
        {
            return;
        }
        try (Connection connection = connect(); Statement statement = connection.createStatement())
        {
            dropProbeTable(statement);
        }
    }

    @Test
    void connectsAndExposesDatabaseMetadata() throws Exception
    {
        try (Connection connection = connect())
        {
            DatabaseMetaData metadata = connection.getMetaData();
            assertTrue(metadata.getDatabaseProductName().toUpperCase().contains("DM"));
            assertTrue(metadata.getDriverName().toUpperCase().contains("DM"));

            try (ResultSet tables = metadata.getTables(null, username.toUpperCase(), TABLE, new String[] { "TABLE" }))
            {
                assertTrue(tables.next(), "JDBC getTables 应能发现测试表");
            }
            int columnCount = 0;
            try (ResultSet columns = metadata.getColumns(null, username.toUpperCase(), TABLE, "%"))
            {
                while (columns.next())
                {
                    columnCount++;
                }
            }
            assertEquals(7, columnCount);
        }
    }

    @Test
    void handlesPreparedStatementsGeneratedKeysAndLobs() throws Exception
    {
        byte[] binary = "达梦-JDBC".getBytes(StandardCharsets.UTF_8);
        long id;
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(
                "insert into " + TABLE
                        + " (code, amount, enabled, payload, binary_payload, created_at) values (?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS))
        {
            statement.setString(1, "prepared-中文");
            statement.setBigDecimal(2, new BigDecimal("1234567890.25"));
            statement.setBoolean(3, true);
            String clob = "CLOB-中文-" + "x".repeat(4096);
            statement.setCharacterStream(4, new StringReader(clob), clob.length());
            statement.setBytes(5, binary);
            statement.setTimestamp(6, Timestamp.from(Instant.now()));
            assertEquals(1, statement.executeUpdate());
            try (ResultSet keys = statement.getGeneratedKeys())
            {
                assertTrue(keys.next(), "插入后应返回自增主键");
                id = keys.getLong(1);
            }
        }

        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(
                "select code, amount, enabled, payload, binary_payload, created_at from " + TABLE + " where id = ?"))
        {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery())
            {
                assertTrue(result.next());
                assertEquals("prepared-中文", result.getString("code"));
                assertEquals(0, new BigDecimal("1234567890.25").compareTo(result.getBigDecimal("amount")));
                assertTrue(result.getBoolean("enabled"));
                assertTrue(result.getString("payload").startsWith("CLOB-中文-"));
                assertArrayEquals(binary, result.getBytes("binary_payload"));
                assertNotNull(result.getTimestamp("created_at"));
            }
        }
    }

    @Test
    void supportsTransactionsRollbackSavepointsAndBatching() throws Exception
    {
        try (Connection connection = connect())
        {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "insert into " + TABLE + " (code) values (?)"))
            {
                statement.setString(1, "must-rollback");
                statement.executeUpdate();
            }
            connection.rollback();
            assertEquals(0, countByCode(connection, "must-rollback"));

            try (PreparedStatement statement = connection.prepareStatement(
                    "insert into " + TABLE + " (code) values (?)"))
            {
                statement.setString(1, "before-savepoint");
                statement.executeUpdate();
                Savepoint savepoint = connection.setSavepoint("JDBC_REGRESSION_SP");
                statement.setString(1, "after-savepoint");
                statement.executeUpdate();
                connection.rollback(savepoint);
                connection.commit();
            }
            assertEquals(1, countByCode(connection, "before-savepoint"));
            assertEquals(0, countByCode(connection, "after-savepoint"));

            try (PreparedStatement statement = connection.prepareStatement(
                    "insert into " + TABLE + " (code, amount) values (?, ?)"))
            {
                for (int i = 0; i < 5; i++)
                {
                    statement.setString(1, "batch-" + i);
                    statement.setBigDecimal(2, BigDecimal.valueOf(i));
                    statement.addBatch();
                }
                assertEquals(5, statement.executeBatch().length);
                connection.commit();
            }
            assertEquals(5, countLike(connection, "batch-%"));
        }
    }

    @Test
    void supportsUpdateDeleteAndParameterizedPagination() throws Exception
    {
        try (Connection connection = connect())
        {
            try (PreparedStatement update = connection.prepareStatement(
                    "update " + TABLE + " set amount = ? where code like ?"))
            {
                update.setBigDecimal(1, new BigDecimal("99.99"));
                update.setString(2, "batch-%");
                assertTrue(update.executeUpdate() >= 0);
            }

            try (PreparedStatement page = connection.prepareStatement(
                    "select id, code from " + TABLE + " order by id limit ? offset ?"))
            {
                page.setInt(1, 2);
                page.setInt(2, 0);
                page.setFetchSize(2);
                try (ResultSet result = page.executeQuery())
                {
                    int rows = 0;
                    while (result.next())
                    {
                        rows++;
                    }
                    assertTrue(rows <= 2);
                }
            }

            try (PreparedStatement delete = connection.prepareStatement(
                    "delete from " + TABLE + " where code like ?"))
            {
                delete.setString(1, "batch-%");
                assertTrue(delete.executeUpdate() >= 0);
            }
            assertEquals(0, countLike(connection, "batch-%"));
        }
    }

    private static Connection connect() throws Exception
    {
        Connection connection = DriverManager.getConnection(url, username, password);
        assertFalse(connection.isClosed());
        return connection;
    }

    private static int countByCode(Connection connection, String code) throws Exception
    {
        try (PreparedStatement statement = connection.prepareStatement(
                "select count(*) from " + TABLE + " where code = ?"))
        {
            statement.setString(1, code);
            try (ResultSet result = statement.executeQuery())
            {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private static int countLike(Connection connection, String pattern) throws Exception
    {
        try (PreparedStatement statement = connection.prepareStatement(
                "select count(*) from " + TABLE + " where code like ?"))
        {
            statement.setString(1, pattern);
            try (ResultSet result = statement.executeQuery())
            {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private static void dropProbeTable(Statement statement) throws Exception
    {
        try
        {
            statement.execute("drop table " + TABLE);
        }
        catch (Exception ignored)
        {
            // 测试表不存在时可忽略。
        }
    }

    private static String env(String name, String defaultValue)
    {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
