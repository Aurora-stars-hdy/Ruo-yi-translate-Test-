package com.ruoyi.database.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

class RuoYiDatabaseIdProviderTest
{
    @Test
    void selectsMysqlDialect()
            throws SQLException
    {
        RuoYiDatabaseIdProvider provider = new RuoYiDatabaseIdProvider("mysql");
        assertEquals("mysql", provider.getDatabaseId(dataSource("MySQL")));
    }

    @Test
    void selectsDamengDialect()
            throws SQLException
    {
        RuoYiDatabaseIdProvider provider = new RuoYiDatabaseIdProvider("dm");
        assertEquals("dm", provider.getDatabaseId(dataSource("DM DBMS")));
    }

    @Test
    void rejectsConfiguredAndActualDatabaseMismatch()
    {
        RuoYiDatabaseIdProvider provider = new RuoYiDatabaseIdProvider("dm");
        assertThrows(SQLException.class, () -> provider.getDatabaseId(dataSource("MySQL")));
    }

    @Test
    void rejectsUnsupportedConfiguration()
    {
        assertThrows(IllegalArgumentException.class, () -> new RuoYiDatabaseIdProvider("oracle"));
    }

    private static DataSource dataSource(String productName)
    {
        DatabaseMetaData metadata = proxy(DatabaseMetaData.class, "getDatabaseProductName", productName);
        Connection connection = proxy(Connection.class, "getMetaData", metadata);
        return proxy(DataSource.class, "getConnection", connection);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, String methodName, Object returnValue)
    {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (proxy, method, args) -> {
            if (method.getName().equals(methodName))
            {
                return returnValue;
            }
            if (method.getName().equals("close"))
            {
                return null;
            }
            Class<?> returnType = method.getReturnType();
            if (!returnType.isPrimitive())
            {
                return null;
            }
            if (returnType == boolean.class)
            {
                return false;
            }
            if (returnType == char.class)
            {
                return '\0';
            }
            return 0;
        });
    }
}
