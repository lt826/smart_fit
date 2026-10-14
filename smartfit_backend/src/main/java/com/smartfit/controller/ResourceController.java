package com.smartfit.controller;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.PageVO;
import com.smartfit.common.result.Result;
import com.smartfit.entity.Resource;
import com.smartfit.service.ResourceService;
import com.smartfit.service.SlotService;
import com.smartfit.vo.TimeSlotVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 资源与场次查询(游客可访问,路径已在SaTokenConfig公开)
 */
@RestController
@RequestMapping("/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceService resourceService;
    private final SlotService slotService;

    /** 组合条件分页:type(group/pt/venue)/status/keyword(名称模糊) */
    @GetMapping
    public Result<PageVO<Resource>> page(@RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "12") long size,
                                         @RequestParam(required = false) String type,
                                         @RequestParam(required = false) Integer status,
                                         @RequestParam(required = false) String keyword) {
        return Result.ok(resourceService.page(page, size, type, status, keyword));
    }

    @GetMapping("/{id}")
    public Result<Resource> detail(@PathVariable Long id) {
        Resource resource = resourceService.getById(id);
        if (resource == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在");
        }
        return Result.ok(resource);
    }

    /** 未来7天全部团课场次(跨资源,"本周团课一览"用) */
    @GetMapping("/group-week")
    public Result<java.util.List<java.util.Map<String, Object>>> groupWeek() {
        return Result.ok(slotService.weekGroupSlots());
    }

    /** 某资源的场次列表,默认未来7天 */
    @GetMapping("/{id}/slots")
    public Result<List<TimeSlotVO>> slots(@PathVariable Long id,
                                          @RequestParam(required = false) LocalDate startDate,
                                          @RequestParam(required = false) LocalDate endDate) {
        LocalDate start = startDate != null ? startDate : LocalDate.now();
        LocalDate end = endDate != null ? endDate : start.plusDays(6);
        return Result.ok(slotService.listByResource(id, start, end));
    }
}
