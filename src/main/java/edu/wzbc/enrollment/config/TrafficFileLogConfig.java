package edu.wzbc.enrollment.config;

import ch.qos.logback.classic.AsyncAppender;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy;
import ch.qos.logback.core.util.FileSize;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * 流量文件日志的 Logback 配置（类）。只有 traffic.monitor.file-log-enabled=true 时才会创建，
 * 给名为 "traffic" 的 logger 挂上一个异步的滚动文件 appender，每个选课结果一行，写到 {log-dir}/traffic.log。
 * <p>
 * 为什么用 Java 代码配置，而不是 logback-spring.xml：自定义 logback-spring.xml 会替换 Spring Boot 的默认日志配置，
 * 而且本项目用的 Logback 没有"延迟创建文件"的选项，XML 方式在开关关闭时也会在每次启动生成空的日志文件。
 * 用 Java 代码，开关关闭时完全不会创建任何文件。
 * <p>
 * 异步 appender 的 neverBlock=true：队列满了宁可丢日志，也不让选课请求等磁盘（日志只是旁观者）。
 */
@Configuration
@ConditionalOnProperty(prefix = "traffic.monitor", name = "file-log-enabled", havingValue = "true")
public class TrafficFileLogConfig {

    /** 文件日志专用 logger 的名字 */
    public static final String LOGGER_NAME = "traffic";

    private static final Logger log = LoggerFactory.getLogger(TrafficFileLogConfig.class);

    /** 日志目录，相对于启动应用时的工作目录（IDEA 里就是项目根目录）。可用 traffic.monitor.log-dir 修改 */
    @Value("${traffic.monitor.log-dir:logs}")
    private String logDir;

    private ch.qos.logback.classic.Logger trafficLogger;
    private AsyncAppender asyncAppender;
    private RollingFileAppender<ILoggingEvent> fileAppender;

    @PostConstruct
    void start() {
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) {
            log.warn("当前日志实现不是 Logback，流量文件日志没有启用");
            return;
        }

        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern("%d{yyyy-MM-dd HH:mm:ss.SSS} %msg%n");   // 时间精确到毫秒
        encoder.start();

        fileAppender = new RollingFileAppender<>();
        fileAppender.setContext(context);
        fileAppender.setName("TRAFFIC_FILE");
        fileAppender.setFile(logDir + "/traffic.log");
        fileAppender.setEncoder(encoder);

        // 按天滚动，单个文件最大 50MB，最多保留 7 天、总共 500MB
        SizeAndTimeBasedRollingPolicy<ILoggingEvent> policy = new SizeAndTimeBasedRollingPolicy<>();
        policy.setContext(context);
        policy.setParent(fileAppender);
        policy.setFileNamePattern(logDir + "/traffic.%d{yyyy-MM-dd}.%i.log");
        policy.setMaxFileSize(FileSize.valueOf("50MB"));
        policy.setMaxHistory(7);
        policy.setTotalSizeCap(FileSize.valueOf("500MB"));
        policy.start();
        fileAppender.setRollingPolicy(policy);
        fileAppender.start();

        asyncAppender = new AsyncAppender();
        asyncAppender.setContext(context);
        asyncAppender.setName("TRAFFIC_ASYNC");
        asyncAppender.setQueueSize(8192);
        asyncAppender.setDiscardingThreshold(0);   // 默认队列快满时会丢 INFO 日志，这里改成只在真的满了才丢
        asyncAppender.setNeverBlock(true);
        asyncAppender.addAppender(fileAppender);
        asyncAppender.start();

        trafficLogger = context.getLogger(LOGGER_NAME);
        trafficLogger.setLevel(Level.INFO);
        trafficLogger.setAdditive(false);   // 不要同时打印到控制台，免得刷屏、拖慢压测
        trafficLogger.addAppender(asyncAppender);
        log.info("流量文件日志已启用：{}/traffic.log", logDir);
    }

    @PreDestroy
    void stop() {
        if (trafficLogger != null && asyncAppender != null) {
            trafficLogger.detachAppender(asyncAppender);
            asyncAppender.stop();   // 会把队列里剩下的日志写完
        }
        if (fileAppender != null) {
            fileAppender.stop();
        }
    }
}
