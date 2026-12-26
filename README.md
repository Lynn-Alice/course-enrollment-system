# 基于流量治理的高并发选课系统（course-enrollment-system）

**中文** | [English](README.en.md)

选课系统本应让每位学生获得平等的响应，只是服务器资源有限才有先后；本项目研究**资源有限时，如何让请求被有序、公平地处理**，参考 12306 春运的流量卸载思路，并通过压测数据对比各层流量治理机制的效果。

## 功能概览

- **登录与权限**：Spring Security 表单登录，BCrypt 密码，管理员 / 学生两种角色，Web 授权加方法授权，会话 30 分钟空闲超时。
- **管理端**（`/admin/**`）：课程的新增、编辑、删除、发布与取消发布；每门课下按年级和轮次管理选课批次（开放时间、名额）。
- **学生端**（`/student/**`）：只看到本年级、已发布课程的批次；在开放时间内选课；查看我的选课；排队模式下查看排队进度。
- **流量监控**：管理员页面 `/admin/traffic` 展示各类选课结果的累计数、最近 60 秒每秒请求数、队列长度，以及各批次的数据库与 Redis 库存；另有可选的文件日志。监控开关和文件日志默认关闭。
- **流量治理五层**：

| 层 | 内容 | 开关 |
|---|---|---|
| 1 接入 | 按年级分批开放（年级加时间窗口） | 始终开启 |
| 2 限流 | 单用户限频加全局令牌桶（Redis） | `traffic.rate-limit.enabled` |
| 3 读写分离 | 可选课程列表走 Redis 缓存，余量允许短暂滞后 | `traffic.cache.enabled` |
| 4 排队 | Redis 预减库存，选课请求入队，消费者按固定速度异步落库，页面轮询排队状态 | `traffic.queue.enabled`、`traffic.queue.async` |
| 5 兜底 | `UPDATE ... WHERE stock > 0` 加 `(user_id, course_id)` 唯一索引，保证不超卖、不重复选课 | 始终开启 |

  第 2～4 层的开关默认全部关闭（即"无保护版"），压测时逐层打开对比。Redis 出现故障时，这些加速和保护手段会放行或回退到数据库。

## 技术栈

Java 17、Maven、Spring Boot 4.1.3、Spring Security、Thymeleaf、MyBatis-Plus 3.5.16、MySQL、Redis、Lombok。

## 运行环境要求

- JDK 17（只支持 17：用其他版本启动会被启动检查拦下并提示怎么改。IDEA 里在 **文件 > 项目结构 > 项目** 把 SDK 选成 17；终端运行前先把 `JAVA_HOME` 指向 JDK 17）
- 本机 MySQL（默认连接 `localhost:3306`，库名 `ces`）
- 本机 Redis 6.2 或更高（默认连接 `localhost:6379`）

## 快速开始

1. 克隆项目后，复制 `src/main/resources/application-secret.yml.example` 为 `src/main/resources/application-secret.yml`，填写自己的数据库密码（该文件已被 Git 排除，不会被提交；文件缺失时应用无法启动）。
2. 创建名为 `ces` 的数据库（字符集建议 `utf8mb4`），依次执行 `src/main/resources/db/schema.sql` 和 `src/main/resources/db/data.sql`。注意：`schema.sql` 会删表重建，`data.sql` 不可重复执行。
3. 启动 Redis。
4. 在项目根目录运行：

   ```bash
   ./mvnw spring-boot:run
   ```

5. 浏览器访问 <http://localhost:8080>。`data.sql` 里提供了测试账号 `admin`（管理员）、`2024001`、`2024002`（2024 级）、`2025001`（2025 级）及初始口令说明。

## Windows 快速搭建

前提：已安装 IDEA、JDK 17、MySQL（建议 8.0 或更高）。Redis 由脚本准备。第一次运行需要联网。

### 1. 打开项目

用 IDEA 打开项目根目录（能看到 `pom.xml` 和 `mvnw.cmd`），在 **文件 > 项目结构 > 项目** 里把 SDK 选为 17。

### 2. 配置数据库密码

在 IDEA 终端（PowerShell）里运行，然后打开生成的文件，填上本机 MySQL 密码（展示或截图时不要打开这个文件）：

```powershell
Copy-Item src\main\resources\application-secret.yml.example src\main\resources\application-secret.yml
```

默认账号是 `root`，地址是 `localhost:3306`。

### 3. 建库并导入数据

在 IDEA 数据库面板里连接 MySQL，先执行：

```sql
CREATE DATABASE IF NOT EXISTS ces CHARACTER SET utf8mb4;
```

再依次对整个文件右键运行：`src/main/resources/db/schema.sql`、`src/main/resources/db/data.sql`。

注意：`schema.sql` 会删表重建，清掉已有数据；`data.sql` 不能重复执行，要重来就两个文件按顺序再执行一次。选课时间按执行时刻计算，展示当天执行最稳妥。

### 4. 启动 Redis（6380 端口）

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-redis.ps1
```

脚本下载社区版 Redis 8.10.3（非官方构建）并启动。**这个终端窗口保持打开**。排队层需要 Redis 6.2 或更高，连到旧版会一直停在“排队中”。

### 5. 启动应用

在 IDEA 运行配置 `CourseEnrollmentSystemApplication` 的 **程序实参** 里填下面一整行（开启全部流量治理层和监控页），然后运行：

```text
--spring.data.redis.port=6380 --traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true
```

只想看无保护版时，只保留第一个参数。

### 6. 访问

- 登录页：<http://localhost:8080>，测试账号 `admin`、`2024001`、`2024002`、`2025001`，密码 `123456`。
- 流量监控页（管理员登录后）：<http://localhost:8080/admin/traffic>

### 常见问题

| 现象 | 处理 |
|---|---|
| 提示“本项目需要 JDK 17” | 终端里执行 `$env:JAVA_HOME="JDK17的安装路径"` 后重试 |
| `mvn.cmd` 无法识别 | 文件名是 `mvnw.cmd`：`.\mvnw.cmd validate` |
| 一直“排队中”，控制台报 `RedisSystemException` | 应用连到了旧版 Redis，检查程序实参里的 6380 |
| 连不上 Redis | 确认第 4 步的窗口还开着 |

## macOS 开始指南

以下命令在项目根目录执行。需要先装好 IDEA 和 [Homebrew](https://brew.sh)。

### 1. 安装依赖

已经装过的跳过，避免重复安装 MySQL 导致端口冲突。

```bash
brew install --cask temurin@17
brew install mysql redis
brew services start mysql
brew services start redis
```

让当前终端使用 JDK 17，并确认版本（Redis 需要 6.2 或更高）：

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./mvnw -v
redis-cli ping
redis-cli info server | grep redis_version
```

### 2. 配置数据库密码

```bash
cp -n src/main/resources/application-secret.yml.example src/main/resources/application-secret.yml
```

打开 `application-secret.yml`，填上 MySQL `root` 的密码。用 Homebrew 新装的 MySQL 默认没有密码，可以运行 `mysql_secure_installation` 设置一个。

### 3. 建库并导入数据

**会删除并重建 `ces` 里的表，已有数据会丢失。** 每条命令都会提示输入密码：

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces CHARACTER SET utf8mb4"
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/schema.sql
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/data.sql
```

如果提示找不到 `mysql`（官网安装包常见），把命令里的 `mysql` 换成 `/usr/local/mysql/bin/mysql`。也可以用 IDEA 数据库面板依次运行这两个 `.sql` 文件。

### 4. 启动应用

开启全部流量治理层和监控页：

```bash
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true"
```

只想看无保护版时运行 `./mvnw spring-boot:run`。

在 IDEA 里启动时，不要粘贴上面的整条命令，只把下面一整行填进运行配置的 **程序实参**：

```text
--traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true
```

演示排队过程时，可以在这一行末尾加上 `--traffic.queue.consume-interval-ms=5000`（先留一个空格），让“排队中”状态停留得久一些。

访问地址和测试账号与上面 Windows 第 6 步相同。按 `Ctrl+C` 停止应用。

## 自动化测试

测试使用独立的测试库和 Redis 1 号库，不会触碰开发数据：

1. 创建测试库 `ces_test` 并导入表结构（只做一次，表结构有改动时重做）。`schema.sql` 第一行是 `USE ces;`，下面的命令在导入时换成 `ces_test`，不用改原文件。**会删除并重建 `ces_test` 里的表。**

   macOS：

   ```bash
   mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces_test CHARACTER SET utf8mb4"
   sed 's/^USE ces;/USE ces_test;/' src/main/resources/db/schema.sql | mysql -u root -p --default-character-set=utf8mb4
   ```

   Windows（PowerShell），先生成一份指向测试库的副本：

   ```powershell
   New-Item -ItemType Directory -Force target | Out-Null
   (Get-Content -Encoding UTF8 src\main\resources\db\schema.sql) -replace '^USE ces;', 'USE ces_test;' | Set-Content -Encoding UTF8 target\schema_test.sql
   ```

   然后在 IDEA 数据库面板里执行 `CREATE DATABASE IF NOT EXISTS ces_test CHARACTER SET utf8mb4;`，再对 `target\schema_test.sql` 整个文件右键运行。
2. 运行：

   macOS：

   ```bash
   ./mvnw test -Dtest='Enrollment*Tests,TrafficMonitor*,JavaVersionGuardTests,BatchUpdateConcurrencyTests'
   ```

   Windows（PowerShell）：

   ```powershell
   .\mvnw.cmd test "-Dtest=Enrollment*Tests,TrafficMonitor*,JavaVersionGuardTests,BatchUpdateConcurrencyTests"
   ```

以上覆盖选课、流量监控、Java 版本检查和编辑批次的并发处理。冒烟测试 `CourseEnrollmentSystemApplicationTests` 连接开发库 `ces`，不在其中。

测试前后会清空 `ces_test` 的数据表和 Redis 1 号库，并且在连接的不是测试库时直接中止。

## 压测方法与结论

### 方法

- **目标**：逐层打开流量治理机制，对比同一批请求下的正确性、结果分布、响应时间和公平性。
- **数据**：1000 个虚构学生抢 1 个批次的 100 个名额。
- **工具**：JMeter 5.6.3（`jmeter-maven-plugin` 3.8.0，`bench` profile），脚本为 `src/test/jmeter/enroll.jmx`。
- **过程**：准备阶段登录并取 CSRF 令牌（不计入成绩）；之后用同步定时器让 1000 个线程同时放行，每人打开一次课程页、提交一次选课。
- **轮次**：每个场景重启应用后预热 1 轮（不计入），再正式跑 3 轮，取中位数。每轮前重置数据，每轮后对账。
- **环境**：应用、MySQL、Redis、JMeter 在同一台 Mac 上；应用在 IDEA 中启动，带 `-XX:TieredStopAtLevel=1`。

| 场景 | profile | 限流 | 缓存 | 预减库存 | 异步排队 |
|---|---|---|---|---|---|
| 1 无保护基线 | `bench-1-baseline` | 关 | 关 | 关 | 关 |
| 2 限流 | `bench-2-ratelimit` | 开 | 关 | 关 | 关 |
| 3 限流加缓存 | `bench-3-cache` | 开 | 开 | 关 | 关 |
| 4 预减库存（同步落库） | `bench-4-prededuct` | 开 | 开 | 开 | 关 |
| 5 排队（异步落库） | `bench-5-queue` | 开 | 开 | 开 | 开 |

限流参数为单人每秒 2 次、全局每秒 200 个、桶容量 200。

### 结果

每个数字是三轮中位数，时间单位为毫秒。响应时间只统计成功拿到响应的请求。

| 场景 | 参与人数 | 连接级失败 | 成功 / 已受理 | 名额已满 | 全局限流 | 课程页平均 / P99 | 提交平均 / P99 |
|---|---|---|---|---|---|---|---|
| 1 | 997 | 3 | 100 | 897 | 0 | 205.6 / 452 | 224 / 329 |
| 2 | 1000 | 0 | 100 | 221 | 679 | 257.3 / 509 | 180 / 407 |
| 3 | 985 | 15 | 100 | 186 | 691 | 189.5 / 360 | 168.5 / 349 |
| 4 | 1000 | 0 | 100 | 182 | 718 | 177.3 / 300 | 153.8 / 299 |
| 5 | 984 | 16 | 100 | 156 | 728 | 125.9 / 187 | 118.5 / 187 |

公平性用“严格倒序对数”衡量：100 条选课记录两两比较，先落库的请求到达时间反而更晚，记一对（共 4950 对，越少越好）。这组数据来自单独的补跑。

| 场景 | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| 三轮中位数（范围） | 2（2～7） | 2（0～3） | 7（2～8） | 27（21～30） | 0（0～0） |

### 结论

- **正确性**：每个正式轮次都恰好选上 100 人，对账通过，没有超卖和重复选课。
- **快速拒绝**：场景 2～5 中约七成参与者的提交被全局限流挡下，到达业务层的请求明显减少。
- **响应时间**：场景 5 的中位数最低；场景 2 到 5 依次下降。场景 2 的课程页反而比基线慢，原因未分析。
- **公平性**：各场景倒序都很少；场景 4 偏高，原因未核实。场景 5 的取时间方式与 1～4 不同，不能直接比较。

**解读时的限制**：单机测试，每个场景只有 3 轮，没有做显著性检验。场景 5 的提交时间只包含受理，不包含落库。耗时里混有被限流的快速响应。部分轮次出现连接级失败，原因未查明，数据库对账始终通过。

## 复现压测（macOS）

先按上面的 macOS 开始指南装好依赖。压测使用独立的 `ces_bench` 库和 Redis 2 号库；**下面的命令会清空它们，请确认里面没有要保留的数据**。

### 1. 建压测库（只做一次）

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces_bench CHARACTER SET utf8mb4"
sed 's/^USE ces;/USE ces_bench;/' src/main/resources/db/schema.sql | mysql -u root -p --default-character-set=utf8mb4
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/bench-init.sql
```

### 2. 按场景启动应用

在 IDEA 运行配置的程序实参中填写对应场景的一整行（换场景时停掉应用，改完再启动）：

**场景 1 无保护基线**

```text
--spring.profiles.active=bench,bench-1-baseline --traffic.monitor.enabled=true
```

**场景 2 限流**

```text
--spring.profiles.active=bench,bench-2-ratelimit --traffic.monitor.enabled=true
```

**场景 3 限流加缓存**

```text
--spring.profiles.active=bench,bench-3-cache --traffic.monitor.enabled=true
```

**场景 4 预减库存（同步落库）**

```text
--spring.profiles.active=bench,bench-4-prededuct --traffic.monitor.enabled=true
```

**场景 5 排队（异步落库）**

```text
--spring.profiles.active=bench,bench-5-queue --traffic.monitor.enabled=true
```

### 3. 每一轮运行前重置

```bash
redis-cli -n 2 LLEN enroll:queue   # 应为 0，否则等待落库完成
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/bench-reset.sql
redis-cli -n 2 FLUSHDB
redis-cli -n 2 SET batch:stock:1 100   # 只有场景 4、5 需要
rm -rf target/jmeter/reports/enroll    # 需要保留上一轮报告时先备份
```

然后以 `bench_admin` 登录监控页 `/admin/traffic`，点“清零统计”。

### 4. 运行 JMeter

压测账号的虚构口令见 `bench-init.sql` 开头注释。

```bash
export BENCH_PW='Bench#2026'
./mvnw -Pbench jmeter:configure jmeter:jmeter -Dbench.password="$BENCH_PW" -Dthreads=1000 -Drampup=60 -Dsync.timeout=180000 -DselectConfiguration=default-cli
```

第一次建议先用 `-Dthreads=10 -Drampup=5 -Dsync.timeout=60000` 冒烟。结果 CSV 在 `target/jmeter/results/`，HTML 报告在 `target/jmeter/reports/`。`BUILD SUCCESS` 不代表没有失败请求，要看报告的错误数。

### 5. 对账和查公平性

```bash
mysql -u root -p -t < src/main/resources/db/bench-check.sql
mysql -u root -p -t ces_bench -e "SELECT COUNT(*) pairs, SUM(a.request_time > b.request_time) strict_inversions FROM enrollment a JOIN enrollment b ON a.id < b.id"
```

场景 5 要等队列清空后再执行。`stock_consistent` 和 `no_oversell` 应为 1，重复选课查询应无结果。

## 目录结构

```
src/main/java/edu/wzbc/enrollment
├── config        配置（MyBatis-Plus、Spring Security、缓存、流量治理开关、文件日志、Java 版本检查等）
├── controller    登录、管理端（含流量监控）、学生端控制器
├── entity        Course、SelectBatch、Enrollment、User
├── filter        RateLimitFilter（限流过滤器）
├── runner        StockWarmUpRunner（启动预热）、EnrollQueueConsumer（队列消费者）
├── mapper        MyBatis-Plus Mapper 接口
├── security      登录用户、UserDetailsService
├── service       业务接口，impl 下为实现
└── vo            页面与接口用的视图对象
src/main/resources
├── application.yml           主配置（含 traffic.* 流量治理开关）
├── application-bench*.yml    压测公共配置与五个场景
├── application-secret.yml.example  私密配置模板
├── db                        建表与测试数据（schema、data）、压测脚本（bench-init、bench-reset、bench-check）
├── META-INF                  spring.factories（注册启动时的 Java 版本检查）
├── static                    公共样式（css/app.css）
└── templates                 Thymeleaf 页面
src/test
├── java                      自动化测试
├── resources                 application-test.yml
└── jmeter                    压测脚本 enroll.jmx 与账号表 students.csv
scripts
└── start-redis.ps1           Windows 下下载并启动 Redis
```

## 配置说明

流量治理和监控开关集中在 `application.yml` 的 `traffic.*` 下：

```yaml
traffic:
  rate-limit:
    enabled: false
    per-user-per-second: 2      # 每个学生每秒最多几次选课请求
    global-per-second: 200      # 全局令牌桶每秒补充的令牌数
    global-capacity: 200        # 全局令牌桶容量（允许的瞬间突发量）
  cache:
    enabled: false
    ttl-seconds: 2              # 可选课程缓存的过期时间（秒）
  queue:
    enabled: false              # 排队层总开关（预减库存、队列、消费者）
    async: false                # enabled 为 true 时有效：false 同步落库，true 异步落库
    consume-interval-ms: 100    # 消费者两批之间的间隔（毫秒）
    consume-batch-size: 20      # 每批最多处理的请求数
    status-ttl-seconds: 600     # 排队状态在 Redis 中保留的时间（秒）
  monitor:
    enabled: false
    file-log-enabled: false
    # log-dir: logs
```

- `traffic.monitor.enabled`：监控总开关。关闭时只累计个人限流和全局限流次数。
- `traffic.monitor.file-log-enabled`：文件日志开关，独立于总开关；打开后每个选课结果往 `traffic.log` 写一行，压测时应关闭。
- `traffic.monitor.log-dir`：日志目录，默认 `logs`，相对于启动应用时的工作目录。

数据库密码等私密配置不放在 `application.yml` 中，统一放在被 Git 排除的 `application-secret.yml`。
