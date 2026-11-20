package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SelectBatchServiceImpl extends ServiceImpl<SelectBatchMapper, SelectBatch>
        implements SelectBatchService {

    @Autowired
    private CourseMapper courseMapper;

    @Override
    public String removeBatch(Long id) {
        if (this.getById(id) == null) {
            return "该批次不存在，可能已被删除";
        }
        Long courseCount = courseMapper.selectCount(
                new LambdaQueryWrapper<Course>().eq(Course::getBatchId, id));
        if (courseCount > 0) {
            return "该批次下还有 " + courseCount + " 门课程，请先处理这些课程再删除";
        }
        this.removeById(id);
        return null;
    }
}