package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import edu.wzbc.enrollment.config.CacheConfig;
import edu.wzbc.enrollment.entity.Course;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.CourseMapper;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.BatchCacheService;
import edu.wzbc.enrollment.vo.BatchSnapshot;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 注意：@Cacheable 是靠代理实现的，所以这个方法必须放在单独的类里，让别的类来调用。
 * 如果写在 EnrollmentServiceImpl 里、被同一个类的方法调用，代理会被绕过，缓存就不生效。
 */
@Service
public class BatchCacheServiceImpl implements BatchCacheService {

    @Autowired
    private SelectBatchMapper batchMapper;

    @Autowired
    private CourseMapper courseMapper;

    // 缓存命中时，这个方法体根本不会执行；没命中才查库，结果自动放进 Redis。
    // 年级就是缓存的 key。结果是空列表也会被缓存，这样没有批次的年级也不会反复查库。
    @Override
    @Cacheable(cacheNames = CacheConfig.BATCHES, key = "#grade")
    public List<BatchSnapshot> listByGrade(Integer grade) {
        List<BatchSnapshot> result = new ArrayList<>();   // 用 ArrayList，保证能被序列化进 Redis

        // 已发布的课程
        Map<Long, Course> courses = courseMapper
                .selectList(new LambdaQueryWrapper<Course>().eq(Course::getStatus, 1))
                .stream().collect(Collectors.toMap(Course::getId, Function.identity()));
        if (courses.isEmpty()) {
            return result;
        }

        // 这些课程里，对这个年级开放的批次
        List<SelectBatch> batches = batchMapper.selectList(new LambdaQueryWrapper<SelectBatch>()
                .eq(SelectBatch::getGrade, grade)
                .in(SelectBatch::getCourseId, courses.keySet())
                .orderByAsc(SelectBatch::getCourseId)
                .orderByAsc(SelectBatch::getStartTime));

        for (SelectBatch b : batches) {
            Course c = courses.get(b.getCourseId());

            BatchSnapshot s = new BatchSnapshot();
            s.setBatchId(b.getId());
            s.setCourseId(c.getId());
            s.setCourseName(c.getName());
            s.setTeacher(c.getTeacher());
            s.setCredit(c.getCredit());
            s.setRoundName(b.getRoundName());
            s.setStartTime(b.getStartTime());
            s.setEndTime(b.getEndTime());
            s.setCapacity(b.getCapacity());
            s.setStock(b.getStock());
            result.add(s);
        }
        return result;
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.BATCHES, allEntries = true)
    public void evictAll() {
        // 方法体不用写：注解会在方法执行后清空 batches 这个缓存下的所有键
    }
}
