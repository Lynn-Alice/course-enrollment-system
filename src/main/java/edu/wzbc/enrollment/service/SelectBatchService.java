package edu.wzbc.enrollment.service;

import com.baomidou.mybatisplus.extension.service.IService;
import edu.wzbc.enrollment.entity.SelectBatch;

public interface SelectBatchService extends IService<SelectBatch> {

    /**
     * 删除批次：成功返回 null，不能删除时返回原因
     */
    String removeBatch(Long id);
}