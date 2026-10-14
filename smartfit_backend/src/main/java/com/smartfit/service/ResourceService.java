package com.smartfit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.PageVO;
import com.smartfit.dto.resource.ResourceSaveRequest;
import com.smartfit.entity.Resource;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.TimeSlotMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 服务资源:查询(游客) + 管理(管理员)
 */
@Service
@RequiredArgsConstructor
public class ResourceService {

    private final ResourceMapper resourceMapper;
    private final TimeSlotMapper timeSlotMapper;

    /** 组合条件分页:type/status/keyword(名称模糊) */
    public PageVO<Resource> page(long page, long size, String type, Integer status, String keyword) {
        LambdaQueryWrapper<Resource> wrapper = new LambdaQueryWrapper<Resource>()
                .eq(StringUtils.hasText(type), Resource::getType, type)
                .eq(status != null, Resource::getStatus, status)
                .like(StringUtils.hasText(keyword), Resource::getName, keyword)
                .orderByAsc(Resource::getId);
        return PageVO.of(resourceMapper.selectPage(new Page<>(page, size), wrapper));
    }

    public Resource getById(Long id) {
        return resourceMapper.selectById(id);
    }

    /** 新建课程资源(管理端) */
    public Resource create(ResourceSaveRequest req) {
        Resource resource = new Resource();
        applyRequest(resource, req);
        resourceMapper.insert(resource);
        return resource;
    }

    /** 编辑资源 */
    public void update(Long id, ResourceSaveRequest req) {
        Resource resource = resourceMapper.selectById(id);
        if (resource == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在");
        }
        applyRequest(resource, req);
        resourceMapper.updateById(resource);
    }

    /**
     * 删除资源:已被场次引用的不允许物理删除(外键约束+审计要求),引导改用下架
     */
    public void delete(Long id) {
        Resource resource = resourceMapper.selectById(id);
        if (resource == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在");
        }
        Long slotCount = timeSlotMapper.selectCount(
                new LambdaQueryWrapper<com.smartfit.entity.TimeSlot>()
                        .eq(com.smartfit.entity.TimeSlot::getResourceId, id));
        if (slotCount != null && slotCount > 0) {
            throw new BusinessException(ErrorCode.RESOURCE_HAS_SLOTS);
        }
        resourceMapper.deleteById(id);
    }

    private void applyRequest(Resource resource, ResourceSaveRequest req) {
        resource.setName(req.getName());
        resource.setType(req.getType());
        resource.setLocation(req.getLocation());
        resource.setDescription(req.getDescription());
        resource.setStatus(req.getStatus());
        resource.setMinLevel(req.getMinLevel());
        resource.setImageUrl(req.getImageUrl());
    }
}
