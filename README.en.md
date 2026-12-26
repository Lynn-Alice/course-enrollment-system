# Design and Implementation of a High-Concurrency Course Enrollment System Based on Traffic Governance (course-enrollment-system)

[中文](README.md) | **English**

The application's pages and messages are in Chinese.

An enrollment system should give every student an equal response; requests are served in some order only because server resources are limited. This project studies **how to process requests in an orderly and fair way when resources are limited**, borrowing the idea of traffic offloading from 12306 (China's railway ticketing system) during the Spring Festival travel rush, and compares the effect of each traffic governance layer with load test data.

## Features

- **Login and permissions**: Spring Security form login, BCrypt passwords, two roles (administrator and student), web authorization plus method authorization, and a 30-minute idle session timeout.
- **Admin side** (`/admin/**`): create, edit, delete, publish and unpublish courses; manage enrollment batches (opening time and capacity) by grade and round under each course.
- **Student side** (`/student/**`): students see only the batches of published courses for their own grade; they can enroll during the opening window, view their enrolled courses, and follow their queue progress in queue mode.
- **Traffic monitoring**: the administrator page `/admin/traffic` shows cumulative counts of each enrollment result, requests per second over the last 60 seconds, the queue length, and each batch's stock in the database and in Redis. An optional file log is also available. Both monitoring and the file log are off by default.
- **Five layers of traffic governance**:

| Layer | What it does | Switch |
|---|---|---|
| 1 Access | Opens enrollment in batches by grade (grade plus time window) | Always on |
| 2 Rate limiting | Per-user rate limit plus a global token bucket (Redis) | `traffic.rate-limit.enabled` |
| 3 Read/write separation | The available course list is served from a Redis cache; remaining seats may lag briefly | `traffic.cache.enabled` |
| 4 Queuing | Pre-deducts stock in Redis, puts enrollment requests in a queue, and a consumer writes them to the database at a fixed pace while the page polls the queue status | `traffic.queue.enabled`, `traffic.queue.async` |
| 5 Safety net | `UPDATE ... WHERE stock > 0` plus a unique index on `(user_id, course_id)`, so there is no overselling and no duplicate enrollment | Always on |

  The switches for layers 2 to 4 are all off by default (the "unprotected version"); load tests turn them on layer by layer for comparison. If Redis fails, these acceleration and protection mechanisms let requests through or fall back to the database.

## Tech Stack

Java 17, Maven, Spring Boot 4.1.3, Spring Security, Thymeleaf, MyBatis-Plus 3.5.16, MySQL, Redis, Lombok.

## Requirements

- JDK 17 (only 17 is supported: starting with another version is stopped by a startup check that explains how to fix it. In IDEA, set the SDK to 17 under **File > Project Structure > Project**; in a terminal, point `JAVA_HOME` to JDK 17 before running)
- A local MySQL (default connection `localhost:3306`, database `ces`)
- A local Redis 6.2 or later (default connection `localhost:6379`)

## Quick Start

1. After cloning, copy `src/main/resources/application-secret.yml.example` to `src/main/resources/application-secret.yml` and enter your database password (the file is excluded from Git and will not be committed; the application cannot start without it).
2. Create a database named `ces` (`utf8mb4` is recommended), then run `src/main/resources/db/schema.sql` and `src/main/resources/db/data.sql` in that order. Note: `schema.sql` drops and recreates the tables, and `data.sql` cannot be run twice.
3. Start Redis.
4. Run in the project root:

   ```bash
   ./mvnw spring-boot:run
   ```

5. Open <http://localhost:8080> in a browser. `data.sql` provides the test accounts `admin` (administrator), `2024001`, `2024002` (grade 2024) and `2025001` (grade 2025), with a note on the initial password.

## Windows Setup

Prerequisites: IDEA, JDK 17 and MySQL (8.0 or later recommended) are installed. The script takes care of Redis. The first run needs an internet connection.

### 1. Open the project

Open the project root in IDEA (the folder containing `pom.xml` and `mvnw.cmd`), and set the SDK to 17 under **File > Project Structure > Project**.

### 2. Configure the database password

Run the following in the IDEA terminal (PowerShell), then open the generated file and enter your local MySQL password (do not open this file while presenting or taking screenshots):

```powershell
Copy-Item src\main\resources\application-secret.yml.example src\main\resources\application-secret.yml
```

The default account is `root` and the address is `localhost:3306`.

### 3. Create the database and import data

Connect to MySQL in the IDEA Database tool window and run:

```sql
CREATE DATABASE IF NOT EXISTS ces CHARACTER SET utf8mb4;
```

Then right-click and run each whole file in order: `src/main/resources/db/schema.sql`, then `src/main/resources/db/data.sql`.

Note: `schema.sql` drops and recreates the tables, erasing existing data; `data.sql` cannot be run twice, so to start over, run both files again in order. Enrollment times are calculated from the moment of execution, so running them on the day of the demo is safest.

### 4. Start Redis (port 6380)

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start-redis.ps1
```

The script downloads a community build of Redis 8.10.3 (unofficial) and starts it. **Keep this terminal window open.** The queuing layer needs Redis 6.2 or later; with an older version, requests stay in the queue forever.

### 5. Start the application

In the IDEA run configuration `CourseEnrollmentSystemApplication`, paste the whole line below into **Program arguments** (it turns on all traffic governance layers and the monitoring page), then run:

```text
--spring.data.redis.port=6380 --traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true
```

For the unprotected version, keep only the first argument.

### 6. Visit

- Login page: <http://localhost:8080>. Test accounts: `admin`, `2024001`, `2024002`, `2025001`; password `123456`.
- Traffic monitoring page (after logging in as administrator): <http://localhost:8080/admin/traffic>

### Troubleshooting

| Symptom | Solution |
|---|---|
| The message “本项目需要 JDK 17” (this project requires JDK 17) | Run `$env:JAVA_HOME="path to JDK 17"` in the terminal and retry |
| `mvn.cmd` is not recognized | The file name is `mvnw.cmd`: `.\mvnw.cmd validate` |
| Stuck at “排队中” (queuing) and the console reports `RedisSystemException` | The application is connected to an old Redis; check the 6380 in the program arguments |
| Cannot connect to Redis | Make sure the window from step 4 is still open |

## macOS Setup

Run the following commands in the project root. IDEA and [Homebrew](https://brew.sh) need to be installed first.

### 1. Install dependencies

Skip anything already installed, to avoid port conflicts from installing MySQL twice.

```bash
brew install --cask temurin@17
brew install mysql redis
brew services start mysql
brew services start redis
```

Make the current terminal use JDK 17 and check the versions (Redis must be 6.2 or later):

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./mvnw -v
redis-cli ping
redis-cli info server | grep redis_version
```

### 2. Configure the database password

```bash
cp -n src/main/resources/application-secret.yml.example src/main/resources/application-secret.yml
```

Open `application-secret.yml` and enter the MySQL `root` password. A MySQL freshly installed with Homebrew has no password by default; run `mysql_secure_installation` to set one.

### 3. Create the database and import data

**This drops and recreates the tables in `ces`; existing data will be lost.** Each command prompts for the password:

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces CHARACTER SET utf8mb4"
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/schema.sql
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/data.sql
```

If `mysql` is not found (common with the installer from the official website), replace `mysql` in the commands with `/usr/local/mysql/bin/mysql`. You can also run the two `.sql` files in order from the IDEA Database tool window.

### 4. Start the application

Turn on all traffic governance layers and the monitoring page:

```bash
./mvnw spring-boot:run "-Dspring-boot.run.arguments=--traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true"
```

For the unprotected version, run `./mvnw spring-boot:run`.

When starting from IDEA, do not paste the whole command above. Put only the following line into **Program arguments** in the run configuration:

```text
--traffic.monitor.enabled=true --traffic.rate-limit.enabled=true --traffic.cache.enabled=true --traffic.queue.enabled=true --traffic.queue.async=true
```

To demonstrate queuing, append `--traffic.queue.consume-interval-ms=5000` to this line (after a space) so that the queued state stays visible longer.

The address and test accounts are the same as in step 6 of the Windows setup. Press `Ctrl+C` to stop the application.

## Automated Tests

The tests use a separate test database and Redis database 1, and do not touch development data:

1. Create the test database `ces_test` and import the table structure (only once; redo it when the structure changes). The first line of `schema.sql` is `USE ces;`, and the commands below replace it with `ces_test` during import, so the original file stays unchanged. **The tables in `ces_test` are dropped and recreated.**

   macOS:

   ```bash
   mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces_test CHARACTER SET utf8mb4"
   sed 's/^USE ces;/USE ces_test;/' src/main/resources/db/schema.sql | mysql -u root -p --default-character-set=utf8mb4
   ```

   Windows (PowerShell): first generate a copy that points to the test database:

   ```powershell
   New-Item -ItemType Directory -Force target | Out-Null
   (Get-Content -Encoding UTF8 src\main\resources\db\schema.sql) -replace '^USE ces;', 'USE ces_test;' | Set-Content -Encoding UTF8 target\schema_test.sql
   ```

   Then run `CREATE DATABASE IF NOT EXISTS ces_test CHARACTER SET utf8mb4;` in the IDEA Database tool window, and right-click to run the whole `target\schema_test.sql` file.
2. Run:

   macOS:

   ```bash
   ./mvnw test -Dtest='Enrollment*Tests,TrafficMonitor*,JavaVersionGuardTests,BatchUpdateConcurrencyTests'
   ```

   Windows (PowerShell):

   ```powershell
   .\mvnw.cmd test "-Dtest=Enrollment*Tests,TrafficMonitor*,JavaVersionGuardTests,BatchUpdateConcurrencyTests"
   ```

These cover enrollment, traffic monitoring, the Java version check and concurrent batch editing. The smoke test `CourseEnrollmentSystemApplicationTests` connects to the development database `ces` and is not included.

The data tables in `ces_test` and Redis database 1 are cleared before and after the tests, and the tests abort if they are not connected to the test database.

## Load Testing: Method and Conclusions

### Method

- **Goal**: turn on the traffic governance mechanisms layer by layer, and compare correctness, result distribution, response time and fairness under the same set of requests.
- **Data**: 1000 fictitious students competing for 100 seats in 1 batch.
- **Tool**: JMeter 5.6.3 (`jmeter-maven-plugin` 3.8.0, `bench` profile), with the test plan `src/test/jmeter/enroll.jmx`.
- **Procedure**: in the preparation stage, users log in and obtain CSRF tokens (not counted); then a synchronizing timer releases 1000 threads at once, and each opens the course page once and submits one enrollment.
- **Rounds**: for each scenario, the application is restarted, 1 warm-up round is run (not counted), then 3 formal rounds, and the median is taken. Data is reset before every round and reconciled after it.
- **Environment**: the application, MySQL, Redis and JMeter all run on the same Mac; the application is started in IDEA with `-XX:TieredStopAtLevel=1`.

| Scenario | profile | Rate limiting | Cache | Stock pre-deduction | Async queue |
|---|---|---|---|---|---|
| 1 Unprotected baseline | `bench-1-baseline` | Off | Off | Off | Off |
| 2 Rate limiting | `bench-2-ratelimit` | On | Off | Off | Off |
| 3 Rate limiting plus cache | `bench-3-cache` | On | On | Off | Off |
| 4 Pre-deduction (synchronous write) | `bench-4-prededuct` | On | On | On | Off |
| 5 Queue (asynchronous write) | `bench-5-queue` | On | On | On | On |

The rate limits are 2 requests per second per user, 200 per second globally, with a bucket capacity of 200.

### Results

Each number is the median of three rounds, and times are in milliseconds. Response times include only requests that received a response.

| Scenario | Participants | Connection failures | Enrolled / accepted | Full | Globally limited | Course page avg / P99 | Submission avg / P99 |
|---|---|---|---|---|---|---|---|
| 1 | 997 | 3 | 100 | 897 | 0 | 205.6 / 452 | 224 / 329 |
| 2 | 1000 | 0 | 100 | 221 | 679 | 257.3 / 509 | 180 / 407 |
| 3 | 985 | 15 | 100 | 186 | 691 | 189.5 / 360 | 168.5 / 349 |
| 4 | 1000 | 0 | 100 | 182 | 718 | 177.3 / 300 | 153.8 / 299 |
| 5 | 984 | 16 | 100 | 156 | 728 | 125.9 / 187 | 118.5 / 187 |

Fairness is measured by the number of strictly inverted pairs: the 100 enrollment records are compared pairwise, and a pair is counted when the record written to the database first belongs to the request that arrived later (4950 pairs in total; fewer is better). This data comes from a separate supplementary run.

| Scenario | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| Median of three rounds (range) | 2 (2–7) | 2 (0–3) | 7 (2–8) | 27 (21–30) | 0 (0–0) |

### Conclusions

- **Correctness**: exactly 100 students were enrolled in every formal round, and reconciliation passed, with no overselling and no duplicate enrollment.
- **Fast rejection**: in scenarios 2 to 5, the submissions of about 70% of participants were blocked by the global rate limit, so noticeably fewer requests reached the business layer.
- **Response time**: scenario 5 had the lowest median; it decreased step by step from scenario 2 to 5. The course page in scenario 2 was actually slower than the baseline; the cause was not analyzed.
- **Fairness**: inversions were rare in every scenario; scenario 4 was higher, and the cause has not been verified. Scenario 5 records the time differently from scenarios 1 to 4, so they cannot be compared directly.

**Limitations to keep in mind**: the tests ran on a single machine, with only 3 rounds per scenario and no significance testing. The submission time in scenario 5 covers only acceptance, not the database write. The timings mix in the fast responses to rate-limited requests. Some rounds had connection failures whose cause was not identified; database reconciliation always passed.

## Reproducing the Load Tests (macOS)

First install the dependencies as described in the macOS setup above. Load tests use a separate `ces_bench` database and Redis database 2; **the commands below clear them, so make sure they hold no data you want to keep**.

### 1. Create the load test database (only once)

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ces_bench CHARACTER SET utf8mb4"
sed 's/^USE ces;/USE ces_bench;/' src/main/resources/db/schema.sql | mysql -u root -p --default-character-set=utf8mb4
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/bench-init.sql
```

### 2. Start the application for each scenario

Enter the whole line for the scenario into the program arguments of the IDEA run configuration (to switch scenarios, stop the application, change the line, then start again):

**Scenario 1: unprotected baseline**

```text
--spring.profiles.active=bench,bench-1-baseline --traffic.monitor.enabled=true
```

**Scenario 2: rate limiting**

```text
--spring.profiles.active=bench,bench-2-ratelimit --traffic.monitor.enabled=true
```

**Scenario 3: rate limiting plus cache**

```text
--spring.profiles.active=bench,bench-3-cache --traffic.monitor.enabled=true
```

**Scenario 4: pre-deduction (synchronous write)**

```text
--spring.profiles.active=bench,bench-4-prededuct --traffic.monitor.enabled=true
```

**Scenario 5: queue (asynchronous write)**

```text
--spring.profiles.active=bench,bench-5-queue --traffic.monitor.enabled=true
```

### 3. Reset before every round

```bash
redis-cli -n 2 LLEN enroll:queue   # should be 0; otherwise wait for the writes to finish
mysql -u root -p --default-character-set=utf8mb4 < src/main/resources/db/bench-reset.sql
redis-cli -n 2 FLUSHDB
redis-cli -n 2 SET batch:stock:1 100   # needed only for scenarios 4 and 5
rm -rf target/jmeter/reports/enroll    # back up the previous report first if you need it
```

Then log in to the monitoring page `/admin/traffic` as `bench_admin` and click “清零统计” (reset statistics).

### 4. Run JMeter

The fictitious password of the load test accounts is given in the comments at the top of `bench-init.sql`.

```bash
export BENCH_PW='Bench#2026'
./mvnw -Pbench jmeter:configure jmeter:jmeter -Dbench.password="$BENCH_PW" -Dthreads=1000 -Drampup=60 -Dsync.timeout=180000 -DselectConfiguration=default-cli
```

For the first run, a smoke test with `-Dthreads=10 -Drampup=5 -Dsync.timeout=60000` is recommended. The result CSV is in `target/jmeter/results/` and the HTML report in `target/jmeter/reports/`. `BUILD SUCCESS` does not mean there were no failed requests; check the error count in the report.

### 5. Reconcile and check fairness

```bash
mysql -u root -p -t < src/main/resources/db/bench-check.sql
mysql -u root -p -t ces_bench -e "SELECT COUNT(*) pairs, SUM(a.request_time > b.request_time) strict_inversions FROM enrollment a JOIN enrollment b ON a.id < b.id"
```

For scenario 5, wait until the queue is empty before running these. `stock_consistent` and `no_oversell` should be 1, and the duplicate enrollment query should return no rows.

## Project Structure

```
src/main/java/edu/wzbc/enrollment
├── config        Configuration (MyBatis-Plus, Spring Security, cache, traffic governance switches, file log, Java version check, etc.)
├── controller    Login, admin (including traffic monitoring) and student controllers
├── entity        Course, SelectBatch, Enrollment, User
├── filter        RateLimitFilter (rate limiting filter)
├── runner        StockWarmUpRunner (warm-up at startup), EnrollQueueConsumer (queue consumer)
├── mapper        MyBatis-Plus Mapper interfaces
├── security      Logged-in user, UserDetailsService
├── service       Service interfaces, with implementations under impl
└── vo            View objects for pages and APIs
src/main/resources
├── application.yml           Main configuration (including the traffic.* switches)
├── application-bench*.yml    Shared load test configuration and the five scenarios
├── application-secret.yml.example  Private configuration template
├── db                        Table creation and test data (schema, data), load test scripts (bench-init, bench-reset, bench-check)
├── META-INF                  spring.factories (registers the Java version check at startup)
├── static                    Shared styles (css/app.css)
└── templates                 Thymeleaf pages
src/test
├── java                      Automated tests
├── resources                 application-test.yml
└── jmeter                    Load test plan enroll.jmx and account list students.csv
scripts
└── start-redis.ps1           Downloads and starts Redis on Windows
```

## Configuration

The traffic governance and monitoring switches are gathered under `traffic.*` in `application.yml`:

```yaml
traffic:
  rate-limit:
    enabled: false
    per-user-per-second: 2      # maximum enrollment requests per student per second
    global-per-second: 200      # tokens added to the global bucket per second
    global-capacity: 200        # capacity of the global bucket (allowed instantaneous burst)
  cache:
    enabled: false
    ttl-seconds: 2              # expiry of the available course cache (seconds)
  queue:
    enabled: false              # master switch of the queuing layer (pre-deduction, queue, consumer)
    async: false                # effective when enabled is true: false writes synchronously, true asynchronously
    consume-interval-ms: 100    # interval between consumer batches (milliseconds)
    consume-batch-size: 20      # maximum requests processed per batch
    status-ttl-seconds: 600     # how long queue status is kept in Redis (seconds)
  monitor:
    enabled: false
    file-log-enabled: false
    # log-dir: logs
```

- `traffic.monitor.enabled`: master switch for monitoring. When off, only the per-user and global rate limit counts are accumulated.
- `traffic.monitor.file-log-enabled`: file log switch, independent of the master switch; when on, each enrollment result writes a line to `traffic.log`. Turn it off during load tests.
- `traffic.monitor.log-dir`: log directory, `logs` by default, relative to the working directory the application is started from.

Private settings such as the database password are not kept in `application.yml`; they all go in `application-secret.yml`, which is excluded from Git.
