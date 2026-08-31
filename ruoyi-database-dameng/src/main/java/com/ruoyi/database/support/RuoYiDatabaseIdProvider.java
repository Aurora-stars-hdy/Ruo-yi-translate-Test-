package com.ruoyi.database.support;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;
import javax.sql.DataSource;

import org.apache.ibatis.mapping.DatabaseIdProvider;

/**
 * 根据配置及 JDBC 元数据选择 MyBatis 方言语句。
 */
public class RuoYiDatabaseIdProvider implements DatabaseIdProvider
{
    public static final String MYSQL = "mysql";

    public static final String DAMENG = "dm";

    private final String configuredDatabaseType;

    public RuoYiDatabaseIdProvider(String configuredDatabaseType)
    {
        this.configuredDatabaseType = normalizeConfiguredType(configuredDatabaseType);
    }

    @Override
    public String getDatabaseId(DataSource dataSource) throws SQLException
    {
        try (Connection connection = dataSource.getConnection())
        {
            DatabaseMetaData metadata = connection.getMetaData();
            String productName = metadata.getDatabaseProductName();
            String detectedType = detectDatabaseType(productName);
            if (!configuredDatabaseType.equals(detectedType))
            {
                throw new SQLException("数据库类型配置不匹配：ruoyi.database.type=" + configuredDatabaseType
                        + "，JDBC 实际数据库=" + productName + "（识别为 " + detectedType + "）");
            }
            return detectedType;
        }
    }

    static String normalizeConfiguredType(String databaseType)
    {
        String normalized = databaseType == null ? "" : databaseType.trim().toLowerCase(Locale.ROOT);
        if (!MYSQL.equals(normalized) && !DAMENG.equals(normalized))
        {
            throw new IllegalArgumentException("ruoyi.database.type 仅支持 mysql 或 dm，当前值：" + databaseType);
        }
        return normalized;
    }

    static String detectDatabaseType(String productName) throws SQLException
    {
        String normalized = productName == null ? "" : productName.toLowerCase(Locale.ROOT);
        if (normalized.contains("mysql"))
        {
            return MYSQL;
        }
        if (normalized.contains("dm dbms") || normalized.contains("dameng") || normalized.equals("dm"))
        {
            return DAMENG;
        }
        throw new SQLException("不支持的数据库产品：" + productName + "，当前仅支持 MySQL 和达梦");
    }
}
