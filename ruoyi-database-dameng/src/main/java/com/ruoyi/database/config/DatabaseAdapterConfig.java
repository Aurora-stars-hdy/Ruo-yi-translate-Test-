package com.ruoyi.database.config;

import org.apache.ibatis.mapping.DatabaseIdProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.ruoyi.database.support.RuoYiDatabaseIdProvider;

/**
 * MySQL/达梦双数据库适配配置。
 *
 * @author ruoyi
 */
@Configuration
public class DatabaseAdapterConfig
{
    @Bean
    public DatabaseIdProvider databaseIdProvider(
            @Value("${ruoyi.database.type:mysql}") String configuredDatabaseType)
    {
        return new RuoYiDatabaseIdProvider(configuredDatabaseType);
    }
}
