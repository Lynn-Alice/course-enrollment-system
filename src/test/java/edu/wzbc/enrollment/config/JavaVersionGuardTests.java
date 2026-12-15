package edu.wzbc.enrollment.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Java 版本检查：只有 Java 17 能通过，其他版本报错并说明怎么改。
 * 这个类不启动 Spring，只测检查方法本身；"启动时真的会被调用"由在别的 JDK 下运行测试来验证（见 PDCH.md 6.13）。
 */
@DisplayName("Java 版本检查（只允许 Java 17）")
class JavaVersionGuardTests {

    @Test
    @DisplayName("Java 17 通过")
    void java17Passes() {
        assertThatCode(() -> JavaVersionGuard.check(17, "/jdk17")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Java 21、25、11 都报错，提示里有版本号、路径和修改方法")
    void otherVersionsFail() {
        for (int version : new int[]{11, 21, 25}) {
            assertThatThrownBy(() -> JavaVersionGuard.check(version, "/some/jdk"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Java 17")
                    .hasMessageContaining("Java " + version)
                    .hasMessageContaining("/some/jdk")
                    .hasMessageContaining("Project Structure");
        }
    }

    @Test
    @DisplayName("当前测试运行的 JDK 能通过检查（用的是项目要求的 JDK）")
    void currentJdkPasses() {
        assertThat(Runtime.version().feature()).isEqualTo(JavaVersionGuard.REQUIRED_VERSION);
    }
}
