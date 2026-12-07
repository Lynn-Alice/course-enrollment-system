package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redis 不可用时：排队层是打开的，但 Redis 连不上（把端口指到一个没人监听的地方来模拟），
 * 选课应该"放行"，直接走数据库，由兜底层把关，既不能让所有人选不了课，也不能超卖。
 */
@DisplayName("预减库存（Redis 不可用）")
@TestPropertySource(properties = "spring.data.redis.port=6390")
class EnrollmentRedisDownTests extends AbstractEnrollmentTest {

    /** Redis 本来就连不上，没法清空，什么也不做 */
    @Override
    protected void flushRedis() {
    }

    @Test
    @DisplayName("Redis 连不上：选课改走数据库，名额照常扣，满了照常拒绝")
    void enrollFallsBackToDatabase() {
        SelectBatch b = publishedBatch(2);   // 发布时预热失败，只会打 WARN，发布本身成功
        List<User> users = newUsers(3);

        assertThat(enrollmentService.enroll(users.get(0).getId(), GRADE, b.getId())).isNull();
        assertThat(enrollmentService.enroll(users.get(1).getId(), GRADE, b.getId())).isNull();
        assertThat(enrollmentService.enroll(users.get(2).getId(), GRADE, b.getId())).isEqualTo("名额已满");

        assertThat(dbEnrollments(b.getId())).isEqualTo(2);
        assertThat(dbStock(b.getId())).isZero();
    }
}
