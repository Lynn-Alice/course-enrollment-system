package edu.wzbc.enrollment.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/admin/batch")
public class AdminBatchController {

    @Autowired
    private SelectBatchService batchService;

    @GetMapping("/list")
    public String list(@RequestParam(defaultValue = "1") int pageNum, Model model) {
        Page<SelectBatch> page = batchService.page(
                new Page<>(pageNum, 5),
                new LambdaQueryWrapper<SelectBatch>().orderByAsc(SelectBatch::getId));
        model.addAttribute("page", page);
        return "admin/batch-list";
    }
}