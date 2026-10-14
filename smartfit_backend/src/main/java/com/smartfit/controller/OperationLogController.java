package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfit.common.result.PageVO;
import com.smartfit.common.result.Result;
import com.smartfit.entity.OperationLog;
import com.smartfit.mapper.OperationLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 管理端:操作日志查询(组合条件+分页)
 */
@RestController
@RequestMapping("/admin/logs")
@RequiredArgsConstructor
@SaCheckRole("admin")
public class OperationLogController {

    private final OperationLogMapper operationLogMapper;

    @GetMapping
    public Result<PageVO<OperationLog>> page(@RequestParam(defaultValue = "1") long page,
                                             @RequestParam(defaultValue = "15") long size,
                                             @RequestParam(required = false) String module,
                                             @RequestParam(required = false) Long userId,
                                             @RequestParam(required = false) LocalDate startDate,
                                             @RequestParam(required = false) LocalDate endDate) {
        Page<OperationLog> result = operationLogMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<OperationLog>()
                        .eq(StringUtils.hasText(module), OperationLog::getModule, module)
                        .eq(userId != null, OperationLog::getUserId, userId)
                        .ge(startDate != null, OperationLog::getCreatedAt, startDate == null ? null : startDate.atStartOfDay())
                        .lt(endDate != null, OperationLog::getCreatedAt, endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                        .orderByDesc(OperationLog::getId));
        return Result.ok(PageVO.of(result));
    }
}
