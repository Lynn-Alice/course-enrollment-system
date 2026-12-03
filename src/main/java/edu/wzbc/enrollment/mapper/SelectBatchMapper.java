package edu.wzbc.enrollment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import edu.wzbc.enrollment.entity.SelectBatch;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface SelectBatchMapper extends BaseMapper<SelectBatch> {

    /**
     * 原子扣一个名额：数据库自己判断 stock > 0 并完成减 1，是防止超卖的最后一道防线（兜底层）。
     * 返回受影响的行数：1 表示扣成功，0 表示名额已经没了。
     */
    @Update("UPDATE select_batch SET stock = stock - 1 WHERE id = #{id} AND stock > 0")
    int decreaseStock(@Param("id") Long id);
}
