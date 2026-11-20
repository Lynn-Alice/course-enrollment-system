package edu.wzbc.enrollment.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import edu.wzbc.enrollment.entity.SelectBatch;
import edu.wzbc.enrollment.service.SelectBatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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

    @GetMapping("/add")
    public String addPage(Model model) {
        model.addAttribute("batch", new SelectBatch());
        return "admin/batch-form";
    }

    @GetMapping("/edit")
    public String editPage(@RequestParam Long id, Model model) {
        SelectBatch batch = batchService.getById(id);
        if (batch == null) {
            return "redirect:/admin/batch/list";
        }
        model.addAttribute("batch", batch);
        return "admin/batch-form";
    }

    @PostMapping("/save")
    public String save(SelectBatch batch, Model model) {
        String error = check(batch);
        if (error != null) {
            model.addAttribute("error", error);
            model.addAttribute("batch", batch);
            return "admin/batch-form";
        }
        batchService.saveOrUpdate(batch);
        return "redirect:/admin/batch/list";
    }

    @PostMapping("/delete")
    public String delete(@RequestParam Long id, RedirectAttributes ra) {
        String reason = batchService.removeBatch(id);
        ra.addFlashAttribute("msg", reason == null ? "删除成功" : "删除失败：" + reason);
        return "redirect:/admin/batch/list";
    }

    /** 校验，通过返回 null，不通过返回错误提示 */
    private String check(SelectBatch b) {
        if (b.getName() == null || b.getName().isBlank()) {
            return "批次名称不能为空";
        }
        if (b.getName().length() > 50) {
            return "批次名称不能超过 50 个字";
        }
        if (b.getGrade() == null) {
            return "请填写开放年级";
        }
        int thisYear = java.time.LocalDate.now().getYear();
        if (b.getGrade() < 2000 || b.getGrade() > thisYear) {
            return "开放年级应在 2000 到 " + thisYear + " 之间";
        }
        if (b.getStartTime() == null || b.getEndTime() == null) {
            return "请选择开始和结束时间";
        }
        if (!b.getEndTime().isAfter(b.getStartTime())) {
            return "结束时间必须晚于开始时间";
        }
        return null;
    }
}