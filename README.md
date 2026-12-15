# 基于流量治理的高并发选课系统（course-enrollment-system）

Java 后端开发技术课程的期末项目。选课系统本应让每位学生获得平等的响应，只是服务器资源有限才有先后；本项目研究**资源有限时，如何让请求被有序、公平地处理**，参考 12306 春运的流量卸载思路，并通过压测数据对比各层流量治理机制的效果。

## 功能概览

- **登录与权限**：Spring Security 表单登录，BCrypt 密码，管理员 / 学生两种角色，Web 授权加方法授权，会话 30 分钟空闲超时。
- **管理端**（`/admin/**`）：课程的新增、编辑、删除、发布与取消发布；每门课下按年级和轮次管理选课批次（开放时间、名额）。
- **学生端**（`/student/**`）：只看到本年级、已发布课程的批次；在开放时间内选课；查看我的选课；排队模式下查看排队进度。
- **流量治理五层**：

| 层 | 内容 | 开关 |
|---|---|---|
| 1 接入 | 按年级分批开放（年级加时间窗口） | 始终开启 |
| 2 限流 | 单用户限频加全局令牌桶（Redis） | `traffic.rate-limit.enabled` |
| 3 读写分离 | 可选课程列表走 Redis 缓存，余量允许短暂滞后 | `traffic.cache.enabled` |
| 4 排队 | Redis 预减库存，选课请求入队，消费者按固定速度异步落库，页面轮询排队状态 | `traffic.queue.enabled`、`traffic.queue.async` |
| 5 兜底 | `UPDATE ... WHERE stock > 0` 加 `(user_id, course_id)` 唯一索引，保证不超卖、不重复选课 | 始终开启 |

  前四层的开关默认全部关闭（即"无保护版"），压测时逐层打开对比。Redis 出现故障时，这些加速和保护手段会放行或回退到数据库。

## 技术栈

Java 17、Maven、Spring Boot 4.1.3、Spring Security、Thymeleaf、MyBatis-Plus 3.5.16、MySQL、Redis、Lombok。

## 运行环境要求

- JDK 17（只支持 17：用其他版本启动会被启动检查拦下并提示怎么改。IDEA 里在 File > Project Structure > Project 把 SDK 选成 17；终端运行前先把 `JAVA_HOME` 指向 JDK 17）
- 本机 MySQL（默认连接 `localhost:3306`，库名 `ces`）
- 本机 Redis（默认连接 `localhost:6379`）

## 快速开始

1. 克隆项目后，复制 `src/main/resources/application-secret.yml.example` 为 `src/main/resources/application-secret.yml`，填写自己的数据库密码（该文件已被 Git 排除，不会被提交；文件缺失时应用无法启动）。
2. 创建名为 `ces` 的数据库（字符集建议 `utf8mb4`），依次执行 `src/main/resources/db/schema.sql` 和 `src/main/resources/db/data.sql`。注意：`schema.sql` 会删表重建，`data.sql` 不可重复执行。
3. 启动 Redis。
4. 在项目根目录运行：

   ```bash
   ./mvnw spring-boot:run
   ```

5. 浏览器访问 <http://localhost:8080>。`data.sql` 里提供了测试账号 `admin`（管理员）、`2024001`、`2024002`（2024 级）、`2025001`（2025 级）及初始口令说明。

## 自动化测试

测试使用独立的测试库和 Redis 1 号库，不会触碰开发数据：

1. 创建测试库 `ces_test`：把 `schema.sql` 第一行 `USE ces;` 改成 `USE ces_test;` 后执行。
2. 运行：

   ```bash
   ./mvnw test -Dtest='EnrollmentPreDeductTests,EnrollmentSwitchOffTests,EnrollmentRedisDownTests,EnrollmentQueueFlowTests,EnrollmentQueueConcurrencyTests,EnrollmentQueueStatusTests'
   ```

测试前后会清空 `ces_test` 的数据表和 Redis 1 号库，并且在连接的不是测试库时直接中止。

## 目录结构

```
src/main/java/edu/wzbc/enrollment
├── config        配置（MyBatis-Plus、Spring Security、缓存、流量治理开关等）
├── controller    登录、管理端、学生端控制器
├── entity        Course、SelectBatch、Enrollment、User
├── filter        RateLimitFilter（限流过滤器）
├── runner        StockWarmUpRunner（启动预热）、EnrollQueueConsumer（队列消费者）
├── mapper        MyBatis-Plus Mapper 接口
├── security      登录用户、UserDetailsService
├── service       业务接口，impl 下为实现
└── vo            页面与接口用的视图对象
src/main/resources
├── application.yml           主配置（含 traffic.* 流量治理开关）
├── db                        schema.sql、data.sql
└── templates                 Thymeleaf 页面
```

## 配置说明

流量治理开关集中在 `application.yml` 的 `traffic.*` 下：

```yaml
traffic:
  rate-limit:
    enabled: false
  cache:
    enabled: false
  queue:
    enabled: false
    async: false
```

数据库密码等私密配置不放在 `application.yml` 中，统一放在被 Git 排除的 `application-secret.yml`。
