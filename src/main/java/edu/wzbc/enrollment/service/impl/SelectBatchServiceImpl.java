package edu.wzbc.enrollment.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.mapper.SelectBatchMapper;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.stereotype.Service;

@Service
public class SelectBatchServiceImpl extends ServiceImpl<SelectBatchMapper, SelectBatch>
        implements SelectBatchService {
}