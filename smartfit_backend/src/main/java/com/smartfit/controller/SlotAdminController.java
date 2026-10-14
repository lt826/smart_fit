package com.smartfit.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfit.common.result.Result;
import com.smartfit.common.log.Log;
import com.smartfit.entity.Resource;
import com.smartfit.entity.SlotTemplate;
import com.smartfit.mapper.ResourceMapper;
import com.smartfit.mapper.SlotTemplateMapper;
import com.smartfit.service.SlotGenerateService;
import com.smartfit.vo.SlotTemplateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理端:时段模板查看与场次生成
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class SlotAdminController {

    private final SlotGenerateService slotGenerateService;
    private final SlotTemplateMapper slotTemplateMapper;
    private final ResourceMapper resourceMapper;

    /** 手动触发生成未来7天场次(幂等,可重复点击) */
    @SaCheckRole("admin")
    @Log(module = "时段模板", action = "生成场次")
    @PostMapping("/slots/generate")
    public Result<Integer> generate() {
        return Result.ok(slotGenerateService.generateNextWeek());
    }

    /** 时段模板列表(带资源名称) */
    @SaCheckRole("admin")
    @GetMapping("/slot-templates")
    public Result<List<SlotTemplateVO>> templates() {
        List<SlotTemplate> templates = slotTemplateMapper.selectList(
                new LambdaQueryWrapper<SlotTemplate>().orderByAsc(SlotTemplate::getId));
        Map<Long, Resource> resourceMap = resourceMapper.selectList(null).stream()
                .collect(Collectors.toMap(Resource::getId, Function.identity()));
        List<SlotTemplateVO> voList = templates.stream().map(t -> {
            SlotTemplateVO vo = new SlotTemplateVO();
            vo.setId(t.getId());
            vo.setResourceId(t.getResourceId());
            Resource resource = resourceMap.get(t.getResourceId());
            if (resource != null) {
                vo.setResourceName(resource.getName());
                vo.setResourceType(resource.getType());
            }
            vo.setCoachId(t.getCoachId());
            vo.setWeekday(t.getWeekday());
            vo.setStartTime(t.getStartTime());
            vo.setEndTime(t.getEndTime());
            vo.setCapacity(t.getCapacity());
            vo.setBasePrice(t.getBasePrice());
            return vo;
        }).toList();
        return Result.ok(voList);
    }
}
