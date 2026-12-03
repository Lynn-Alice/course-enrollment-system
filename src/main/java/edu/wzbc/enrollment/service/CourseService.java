package edu.wzbc.enrollment.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.wzbc.enrollment.entity.Course;

public interface CourseService extends IService<Course> {

    /** 校验课程字段是否合法：通过返回 null，不通过返回原因 */
    String validate(Course course);

    /** 新增课程，默认为草稿：成功返回 null，失败返回原因 */
    String addDraft(Course course);

    /** 修改课程基本信息（名称、教师、学分），不改状态：成功返回 null，失败返回原因 */
    String updateInfo(Course course);

    /** 删除课程：下面还有批次不能删。成功返回 null，失败返回原因 */
    String deleteCourse(Long id);

    /** 发布课程（草稿变已发布）：至少有一个批次，且批次都还没结束。成功返回 null，失败返回原因 */
    String publishCourse(Long id);

    /** 取消发布（已发布变草稿）：已经有学生选了就不能取消。成功返回 null，失败返回原因 */
    String unpublishCourse(Long id);
}