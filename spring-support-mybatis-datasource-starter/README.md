# spring-support-mybatis-datasource-starter

MyBatis 与数据源的独立适配扩展。引入本模块即可获得基础 ORM、多数据源 Mapper 路由与物化 SQL 路由；基础 `spring-support-mybatis-starter` 单独使用时不引入 datasource 实现。

## 使用

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-mybatis-datasource-starter</artifactId>
</dependency>
```

版本由父 POM 管理。无需再重复声明 `spring-support-mybatis-starter` 与 `spring-support-datasource-starter`，数据库驱动由部署侧选择。

## 装配和行为

- `MybatisDatasourceAutoConfiguration` 在数据源事务及物化路由配置之后、基础 ORM 配置之前注册 `MybatisRoutingCustomizer`。
- 基础 ORM 在只读检查之后调用扩展；扩展先加入 `MaterializedSqlInterceptor`，再加入 `MapperDataSourceInterceptor`，随后回到基础 ORM 追加追踪及慢 SQL 拦截器。
- 物化路由仍要求路由器与属性 Bean 均存在，且 `plugin.datasource.materialized.enabled` 开启。Mapper 数据源路由继续使用既有 `@DS`、上下文及多数据源设置。
- 两个拦截器从基础模块迁入本模块；除包名外代码保持不变。业务查询、刷新阈值、路由优先级和异常处理沿用既有实现。
- 已有 `MybatisRoutingCustomizer` Bean 时，默认适配器不注册，由应用自己的定制器负责路由。

本模块无 `optional` 或消费方排除依赖。卸下本扩展后，基础 ORM 保留只读、权限、分页、追踪和慢 SQL 能力；Mapper 数据源及物化路由应随扩展整体安装。
