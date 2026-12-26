package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("编辑批次与选课并发")
class BatchUpdateConcurrencyTests extends AbstractEnrollmentTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("编辑时有一笔选课尚未提交：剩余名额不能被覆盖回去")
    void editKeepsConcurrentDeduction() throws Exception {
        SelectBatch b = publishedBatch(10);
        User u = newUsers(1).get(0);
        SelectBatch edit = batchMapper.selectById(b.getId());
        edit.setCapacity(20);

        assertThat(updateWhileEnrolling(u.getId(), b.getId(), edit)).isNull();

        assertThat(dbEnrollments(b.getId())).isEqualTo(1);
        assertThat(dbStock(b.getId())).isEqualTo(19);
        assertThat(redisStock(b.getId())).isEqualTo("19");
    }

    @Test
    @DisplayName("缩小总名额时又有人选上：新名额小于已选人数，修改被拒绝")
    void shrinkBelowEnrolledIsRejected() throws Exception {
        SelectBatch b = publishedBatch(2);
        List<User> users = newUsers(2);
        assertThat(enrollmentService.enroll(users.get(0).getId(), GRADE, b.getId())).isNull();
        SelectBatch edit = batchMapper.selectById(b.getId());
        edit.setCapacity(1);

        assertThat(updateWhileEnrolling(users.get(1).getId(), b.getId(), edit)).contains("总名额不能小于 2");

        assertThat(batchMapper.selectById(b.getId()).getCapacity()).isEqualTo(2);
        assertThat(dbStock(b.getId())).isZero();
        assertThat(redisStock(b.getId())).isEqualTo("0");
    }

    /**
     * 固定并发顺序：选课事务先扣名额但不提交，此时发起编辑。编辑统计不到这笔选课，
     * 写批次行时被行锁挡住，等选课提交后才继续执行。
     */
    private String updateWhileEnrolling(Long userId, Long batchId, SelectBatch edit) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<String> update = new TransactionTemplate(transactionManager).execute(status -> {
                assertThat(enrollmentService.enroll(userId, GRADE, batchId)).isNull();
                Future<String> f = pool.submit(() -> batchService.updateBatch(edit));
                assertThatThrownBy(() -> f.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                return f;
            });
            return update.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }
}
