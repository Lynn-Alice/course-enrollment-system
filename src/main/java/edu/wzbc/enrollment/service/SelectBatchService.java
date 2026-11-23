package edu.wzbc.enrollment.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.wzbc.enrollment.entity.SelectBatch;

import java.util.List;

public interface SelectBatchService extends IService<SelectBatch> {

    /** 允许的轮次，校验和页面下拉框共用这一份 */
    List<String> allowedRounds();

    /** 页面下拉框里可选的年级：今年往前共五个年级 */
    List<Integer> selectableGrades();

    /** 校验批次本身的字段：通过返回 null，不通过返回原因 */
    String validate(SelectBatch batch);

    /** 新增批次：成功返回 null，失败返回原因 */
    String addBatch(SelectBatch batch);

    /** 修改批次：成功返回 null，失败返回原因 */
    String updateBatch(SelectBatch batch);

    /** 删除批次：已有人选了不能删。成功返回 null，失败返回原因 */
    String deleteBatch(Long id);
}