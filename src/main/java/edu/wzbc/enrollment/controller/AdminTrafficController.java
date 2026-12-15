package edu.wzbc.enrollment.controller;

import edu.wzbc.enrollment.service.TrafficMonitorService;
import edu.wzbc.enrollment.vo.TrafficStatsVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 管理端流量监控页：页面本身不带数据，加载后每秒轮询 /admin/traffic/stats 拿 JSON。
 * 和其他管理端页面一样，Web 授权（SecurityConfig）和方法授权（这里的 @PreAuthorize）两层防护。
 */
@Controller
@RequestMapping("/admin/traffic")
@PreAuthorize("hasRole('ADMIN')")
public class AdminTrafficController {

    @Autowired
    private TrafficMonitorService monitorService;

    @GetMapping
    public String page() {
        return "admin/traffic";
    }

    /** 统计快照，返回 JSON */
    @GetMapping("/stats")
    @ResponseBody
    public TrafficStatsVO stats() {
        return monitorService.snapshot();
    }

    /** 清零统计（POST，页面上带确认框和 CSRF 令牌）。处理完重定向回监控页 */
    @PostMapping("/reset")
    public String reset(RedirectAttributes ra) {
        if (monitorService.reset()) {
            ra.addFlashAttribute("msg", "统计已清零（库存、队列和排队状态没有动）");
        } else {
            ra.addFlashAttribute("error", "清零失败，Redis 可能不可用，请查看应用日志");
        }
        return "redirect:/admin/traffic";
    }
}
