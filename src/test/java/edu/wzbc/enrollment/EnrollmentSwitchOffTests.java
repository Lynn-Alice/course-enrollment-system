package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 排队层关闭（traffic.queue.enabled=false）时：完全不碰 Redis 里的库存，只靠数据库兜底层（stock > 0 加唯一索引）。
 */
@DisplayName("预减库存（排队层开关关闭）")
@TestPropertySource(properties = "traffic.queue.enabled=false")
class EnrollmentSwitchOffTests extends AbstractEnrollmentTest {

    @Test
    @DisplayName("开关关闭：发布和选课都不会往 Redis 里写名额键")
    void redisNotTouched() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        assertThat(enrollmentService.enroll(u.getId(), GRADE, b.getId())).isNull();

        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(2);
        assertThat(redis.keys("batch:stock:*")).isEmpty();
        assertThat(redis.keys("enroll:set:*")).isEmpty();
    }

    @Test
    @DisplayName("开关关闭：200 个学生同时抢 50 个名额，只靠数据库兜底层也不超卖")
    void databaseGuardAloneStopsOverselling() throws Exception {
        int capacity = 50;
        int students = 200;
        SelectBatch b = publishedBatch(capacity);
        List<Long> userIds = newUsers(students).stream().map(User::getId).toList();

        long start = System.nanoTime();
        List<String> results = enrollConcurrently(userIds, b.getId());
        long millis = (System.nanoTime() - start) / 1_000_000;

        long success = results.stream().filter(Objects::isNull).count();
        System.out.printf("【预减库存·关】%d 人抢 %d 个名额：成功 %d，失败 %d，用时 %d 毫秒%n",
                students, capacity, success, students - success, millis);

        assertThat(success).isEqualTo(capacity);
        assertThat(results.stream().filter(Objects::nonNull).toList()).allMatch("名额已满"::equals);
        assertThat(dbEnrollments(b.getId())).isEqualTo(capacity);
        assertThat(dbStock(b.getId())).isZero();
    }
}
