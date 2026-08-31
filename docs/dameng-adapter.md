# MySQL / 达梦双数据库适配

本项目采用“同一套业务代码、启动时选择一种数据库”的兼容模式。默认仍为 MySQL；设置达梦配置后，MyBatis 会自动选择 `databaseId="dm"` 的 SQL。该方案不是运行时同时读写两个数据库，也不包含跨库事务。

## 1. 初始化达梦

使用业务用户登录达梦，在该用户的默认模式（或 `DM_SCHEMA` 指定的模式）依次执行：

1. `sql/dm/ry_20260320_dm.sql`
2. `sql/dm/quartz_dm.sql`（仅启用 Quartz JDBC 持久化时需要）

主脚本会创建系统表、索引、注释和初始数据。`SYS_MENU.QUERY` 因为与达梦关键字冲突，脚本使用大写定界标识符 `"QUERY"`，对应 Mapper 已做专用处理。

## 2. 启动达梦模式

设置环境变量：

```text
DM_HOST=127.0.0.1
DM_PORT=5236
DM_SCHEMA=RUOYI
DM_USERNAME=RUOYI
DM_PASSWORD=实际密码
```

IDEA 的 Program arguments 填写：

```text
--spring.profiles.active=druid,dameng
```

或命令行启动：

```bash
java -jar ruoyi-admin/target/ruoyi-admin.jar --spring.profiles.active=druid,dameng
```

启动时会同时校验 `ruoyi.database.type` 与 JDBC 实际产品名。不匹配会直接终止启动，防止错误方言进入生产。

## 3. 切回 MySQL

不启用 `dameng` Profile 即为 MySQL 默认模式：

```text
--spring.profiles.active=druid
```

## 4. 驱动版本

默认使用 Maven Central 的 `com.dameng:DmJdbcDriver8:8.1.5.45`。达梦官方建议 JDBC 驱动版本尽量接近服务器版本；如果生产服务器版本不同，可在构建时覆盖：

```bash
mvn -Ddameng.jdbc.version=服务器匹配版本 clean package
```

如果生产驱动未发布到 Maven 仓库，应将服务器安装目录中的官方 JDBC 驱动发布到企业私服，再调整模块依赖，避免直接把驱动 JAR 提交到 Git。

## 5. 适配范围

- MyBatis 数据库方言选择与启动校验
- PageHelper 的 MySQL / DM 分页方言
- 日期筛选、部门树 `find_in_set`、保留字和单行限制
- 公告已读的 MySQL `insert ignore` / 达梦 `merge into`
- 代码生成器的达梦表、列、主键、自增列元数据查询
- MySQL / 达梦建表语句解析及达梦菜单 SQL 模板
- 达梦系统表和 Quartz 初始化脚本

上线前仍应在与生产同版本、同兼容模式和同大小写设置的达梦测试库执行一次全量初始化及接口回归。
