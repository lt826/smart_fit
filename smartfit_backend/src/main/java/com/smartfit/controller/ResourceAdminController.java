package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.dto.resource.ResourceSaveRequest;
import com.smartfit.entity.Resource;
import com.smartfit.service.ResourceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端:课程资源维护(新建/编辑/删除)
 */
@RestController
@RequestMapping("/admin/resources")
@RequiredArgsConstructor
@SaCheckRole("admin")
public class ResourceAdminController {

    private final ResourceService resourceService;

    @Log(module = "资源管理", action = "创建资源")
    @PostMapping
    public Result<Resource> create(@Valid @RequestBody ResourceSaveRequest req) {
        return Result.ok(resourceService.create(req));
    }

    @Log(module = "资源管理", action = "编辑资源")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody ResourceSaveRequest req) {
        resourceService.update(id, req);
        return Result.ok();
    }

    /** 删除:已被场次引用的资源会收到业务错误,引导改用下架 */
    @Log(module = "资源管理", action = "删除资源")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        resourceService.delete(id);
        return Result.ok();
    }
}
