package edu.wzbc.enrollment.config;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Java 版本检查（类）：本项目只支持 Java 17，应用启动（含 Spring 测试启动）时先检查，版本不对就直接报错、不往下启动。
 * 这样不管在哪台电脑、用 IDEA 还是终端运行，都不会悄悄用到别的 JDK。
 * 它通过 META-INF/spring.factories 注册，不需要在别处引用。
 * 如果以后要升级 JDK，同时修改 pom.xml 的 java.version 和这里的 REQUIRED_VERSION。
 */
public class JavaVersionGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    /** 要求的 Java 主版本号，要和 pom.xml 的 java.version 保持一致 */
    static final int REQUIRED_VERSION = 17;

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        check(Runtime.version().feature(), System.getProperty("java.home"));
    }

    /** 版本不是 REQUIRED_VERSION 就抛异常；单独拿出来是为了能直接测试 */
    static void check(int actualVersion, String javaHome) {
        if (actualVersion != REQUIRED_VERSION) {
            throw new IllegalStateException("本项目只支持 Java " + REQUIRED_VERSION + "，但当前运行在 Java "
                    + actualVersion + " 上（" + javaHome + "）。"
                    + "IDEA：File > Project Structure > Project > SDK 选 " + REQUIRED_VERSION
                    + "；终端：先把 JAVA_HOME 指向 JDK " + REQUIRED_VERSION + " 再运行。");
        }
    }
}
