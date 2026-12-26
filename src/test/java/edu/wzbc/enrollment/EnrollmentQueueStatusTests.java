package edu.wzbc.enrollment;

import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.entity.User;
import edu.wzbc.enrollment.runner.EnrollQueueConsumer;
import edu.wzbc.enrollment.security.LoginUser;
import edu.wzbc.enrollment.service.EnrollQueueService;
import edu.wzbc.enrollment.vo.AvailableBatchVO;
import edu.wzbc.enrollment.vo.EnrollResult;
import edu.wzbc.enrollment.vo.EnrollStatusVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 排队状态页相关的测试：状态查询（Service）、课程页上的排队中和余量（Service）、页面和 JSON 接口（MockMvc）。
 * 和 EnrollmentQueueFlowTests 一样，消费者的定时间隔设成 10 分钟，由测试手动调用 consumer.consume() 推进。
 * 页面上的 JS 轮询没法在这里测，要在浏览器里看一眼。
 */
@DisplayName("排队状态页（状态查询、课程页显示、页面接口）")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "traffic.queue.async=true",
        "traffic.queue.consume-interval-ms=600000",
        "traffic.queue.consume-batch-size=5"
})
class EnrollmentQueueStatusTests extends AbstractEnrollmentTest {

    @Autowired
    private EnrollQueueService queueService;

    @Autowired
    private EnrollQueueConsumer consumer;

    @Autowired
    private MockMvc mockMvc;

    // ==================== 状态查询 ====================

    @Test
    @DisplayName("状态随排队进度变化：没排过队 → 排队中（带队列长度）→ 成功")
    void statusFollowsQueueLifecycle() {
        SelectBatch b = publishedBatch(3);
        List<User> users = newUsers(2);
        User u1 = users.get(0);
        User u2 = users.get(1);

        assertThat(enrollmentService.queryStatus(u1.getId(), b.getId()).getState()).isEqualTo(EnrollStatusVO.NONE);

        submitService.submit(u1.getId(), GRADE, b.getId());
        submitService.submit(u2.getId(), GRADE, b.getId());
        EnrollStatusVO queued = enrollmentService.queryStatus(u1.getId(), b.getId());
        assertThat(queued.getState()).isEqualTo(EnrollStatusVO.QUEUED);
        assertThat(queued.getQueueLength()).isEqualTo(2);

        consumer.consume();

        EnrollStatusVO done = enrollmentService.queryStatus(u1.getId(), b.getId());
        assertThat(done.getState()).isEqualTo(EnrollStatusVO.SUCCESS);
        assertThat(done.getMessage()).isNull();
        assertThat(enrollmentService.queryStatus(u2.getId(), b.getId()).getState()).isEqualTo(EnrollStatusVO.SUCCESS);
    }

    @Test
    @DisplayName("落库失败：状态是失败，并带着原因")
    void failedStatusCarriesReason() {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);
        submitService.submit(u.getId(), GRADE, b.getId());
        assertThat(courseService.unpublishCourse(b.getCourseId())).isNull();   // 排队期间课程被取消发布

        consumer.consume();

        EnrollStatusVO s = enrollmentService.queryStatus(u.getId(), b.getId());
        assertThat(s.getState()).isEqualTo(EnrollStatusVO.FAILED);
        assertThat(s.getMessage()).contains("取消发布");
    }

    @Test
    @DisplayName("排队记录过期后以数据库为准：选上了仍然显示成功；真的没有记录才是 NONE")
    void expiredRecordFallsBackToDatabase() {
        SelectBatch b = publishedBatch(3);
        List<User> users = newUsers(2);
        User enrolled = users.get(0);
        User stranger = users.get(1);
        submitService.submit(enrolled.getId(), GRADE, b.getId());
        consumer.consume();
        redis.delete("enroll:status:" + enrolled.getId() + ":" + b.getId());   // 模拟排队记录过期或被清掉

        assertThat(enrollmentService.queryStatus(enrolled.getId(), b.getId()).getState())
                .isEqualTo(EnrollStatusVO.SUCCESS);
        assertThat(enrollmentService.queryStatus(stranger.getId(), b.getId()).getState())
                .isEqualTo(EnrollStatusVO.NONE);
        assertThat(enrollmentService.queryStatus(enrolled.getId(), 999999L).getState())
                .isEqualTo(EnrollStatusVO.NONE);
        assertThat(enrollmentService.queryStatus(enrolled.getId(), null).getState())
                .isEqualTo(EnrollStatusVO.NONE);
    }

    // ==================== 课程页（listAvailable） ====================

    @Test
    @DisplayName("课程页：排队中的批次显示「排队中」；余量以 Redis 为准，比数据库里的少")
    void queuedRowAndStockFromRedis() {
        SelectBatch b = publishedBatch(3);
        List<User> users = newUsers(2);
        User u1 = users.get(0);
        User u2 = users.get(1);
        submitService.submit(u1.getId(), GRADE, b.getId());

        // 排队的学生自己看到：排队中，不能再选
        AvailableBatchVO mine = row(u1, b);
        assertThat(mine.getStatusText()).isEqualTo("排队中");
        assertThat(mine.isQueued()).isTrue();
        assertThat(mine.isCanEnroll()).isFalse();
        assertThat(mine.getStock()).isEqualTo(2);   // 数据库里还是 3（消费者还没落库），页面显示 Redis 里的 2

        // 另一个学生看到：进行中，可以选，余量同样是 2
        AvailableBatchVO other = row(u2, b);
        assertThat(other.getStatusText()).isEqualTo("进行中");
        assertThat(other.isCanEnroll()).isTrue();
        assertThat(other.isQueued()).isFalse();
        assertThat(other.getStock()).isEqualTo(2);
        assertThat(dbStock(b.getId())).isEqualTo(3);

        consumer.consume();

        // 落库之后：排队的那位变成"已选"
        AvailableBatchVO after = row(u1, b);
        assertThat(after.getStatusText()).isEqualTo("已选");
        assertThat(after.isQueued()).isFalse();
        assertThat(after.getStock()).isEqualTo(2);
    }

    @Test
    @DisplayName("课程页：Redis 里已经满了，页面就显示已满，不用等数据库落库")
    void soldOutShownBeforeDatabaseCatchesUp() {
        SelectBatch b = publishedBatch(1);
        List<User> users = newUsers(2);
        submitService.submit(users.get(0).getId(), GRADE, b.getId());

        AvailableBatchVO other = row(users.get(1), b);

        assertThat(dbStock(b.getId())).isEqualTo(1);   // 数据库里还有 1 个，因为消费者还没落库
        assertThat(other.getStatusText()).isEqualTo("已满");
        assertThat(other.getStock()).isZero();
        assertThat(other.isCanEnroll()).isFalse();
    }

    @Test
    @DisplayName("课程页：同一门课的另一个批次，在这门课排队期间显示「本课程排队中」")
    void sameCourseOtherBatchShowsQueued() {
        Course c = newCourse(0);
        SelectBatch b1 = newBatch(c.getId(), 3);
        SelectBatch b2 = new SelectBatch();            // 同一门课、同一个年级的另一个轮次
        b2.setCourseId(c.getId());
        b2.setGrade(GRADE);
        b2.setRoundName("补选");
        b2.setStartTime(LocalDateTime.now().minusHours(1));
        b2.setEndTime(LocalDateTime.now().plusHours(2));
        b2.setCapacity(3);
        b2.setStock(3);
        batchMapper.insert(b2);
        assertThat(courseService.publishCourse(c.getId())).isNull();
        User u = newUsers(1).get(0);
        assertThat(submitService.submit(u.getId(), GRADE, b1.getId()).getStatus())
                .isEqualTo(EnrollResult.Status.QUEUED);

        AvailableBatchVO first = row(u, b1);
        AvailableBatchVO second = row(u, b2);

        assertThat(first.getStatusText()).isEqualTo("排队中");
        assertThat(second.getStatusText()).isEqualTo("本课程排队中");
        assertThat(second.isCanEnroll()).isFalse();
        assertThat(second.isQueued()).isFalse();
    }

    // ==================== 页面和 JSON 接口（MockMvc） ====================

    @Test
    @DisplayName("点选课：排队模式下受理成功，重定向到排队状态页")
    void postEnrollRedirectsToStatusPage() throws Exception {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        mockMvc.perform(post("/student/enroll")
                        .param("batchId", String.valueOf(b.getId()))
                        .with(user(new LoginUser(u)))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/student/queue?batchId=" + b.getId()));
        assertThat(queueService.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("状态接口返回 JSON：排队中 → 成功；只看登录的这个学生自己的，别人看不到")
    void statusEndpointReturnsJson() throws Exception {
        SelectBatch b = publishedBatch(3);
        List<User> users = newUsers(2);
        User u1 = users.get(0);
        User u2 = users.get(1);
        submitService.submit(u1.getId(), GRADE, b.getId());

        mockMvc.perform(get("/student/enroll/status")
                        .param("batchId", String.valueOf(b.getId()))
                        .with(user(new LoginUser(u1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("QUEUED"))
                .andExpect(jsonPath("$.queueLength").value(1));

        // 另一个学生来问同一个批次：他自己没排过队，所以是 NONE，看不到别人的状态
        mockMvc.perform(get("/student/enroll/status")
                        .param("batchId", String.valueOf(b.getId()))
                        .with(user(new LoginUser(u2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("NONE"));

        consumer.consume();

        mockMvc.perform(get("/student/enroll/status")
                        .param("batchId", String.valueOf(b.getId()))
                        .with(user(new LoginUser(u1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SUCCESS"));
    }

    @Test
    @DisplayName("排队状态页能打开，并显示批次名称")
    void statusPageRenders() throws Exception {
        SelectBatch b = publishedBatch(3);
        User u = newUsers(1).get(0);

        mockMvc.perform(get("/student/queue")
                        .param("batchId", String.valueOf(b.getId()))
                        .with(user(new LoginUser(u))))
                .andExpect(status().isOk())
                .andExpect(view().name("student/queue"))
                .andExpect(content().string(containsString("测试课程")))
                // Thymeleaf 把地址嵌进 JS 时会把 / 转义成 \/，所以这里只检查不含斜杠的那一段
                .andExpect(content().string(containsString("status?batchId=" + b.getId())));
    }

    @Test
    @DisplayName("批次不存在：排队状态页重定向回课程页")
    void unknownBatchRedirectsBack() throws Exception {
        User u = newUsers(1).get(0);

        mockMvc.perform(get("/student/queue")
                        .param("batchId", "999999")
                        .with(user(new LoginUser(u))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/student/courses"));
    }

    @Test
    @DisplayName("没登录不能查状态：会被重定向到登录页")
    void anonymousCannotPollStatus() throws Exception {
        SelectBatch b = publishedBatch(3);

        mockMvc.perform(get("/student/enroll/status").param("batchId", String.valueOf(b.getId())))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("草稿课程或其他年级的批次：排队状态页不显示名称，重定向回课程页")
    void invisibleBatchRedirectsBack() throws Exception {
        SelectBatch draft = newBatch(newCourse(0).getId(), 3);
        SelectBatch otherGrade = publishedBatch(3);
        otherGrade.setGrade(GRADE + 1);
        batchMapper.updateById(otherGrade);
        User u = newUsers(1).get(0);

        for (SelectBatch b : List.of(draft, otherGrade)) {
            mockMvc.perform(get("/student/queue")
                            .param("batchId", String.valueOf(b.getId()))
                            .with(user(new LoginUser(u))))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/student/courses"));
        }
    }

    /** 这个学生在课程页上看到的、某个批次那一行 */
    private AvailableBatchVO row(User user, SelectBatch batch) {
        return enrollmentService.listAvailable(user.getId(), GRADE).stream()
                .filter(v -> v.getBatchId().equals(batch.getId()))
                .findFirst()
                .orElseThrow();
    }
}
