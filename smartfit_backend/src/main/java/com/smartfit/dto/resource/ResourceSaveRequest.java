package com.smartfit.dto.resource;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资源创建/编辑请求(管理端)
 */
@Data
public class ResourceSaveRequest {

    @NotBlank(message = "资源名称不能为空")
    @Size(max = 100, message = "名称最长100字符")
    private String name;

    /** group团课/pt私教/venue场地 */
    @NotBlank(message = "类型不能为空")
    @Pattern(regexp = "group|pt|venue", message = "类型不合法")
    private String type;

    @Size(max = 200, message = "位置最长200字符")
    private String location;

    @Size(max = 1000, message = "介绍最长1000字符")
    private String description;

    /** 1开放 2维护中 0下架 */
    @NotNull(message = "状态不能为空")
    @Min(0)
    @Max(2)
    private Integer status;

    /** 准入等级: 0全部 1仅VIP */
    @NotNull(message = "准入等级不能为空")
    @Min(0)
    @Max(1)
    private Integer minLevel;

    @Size(max = 255, message = "封面地址过长")
    private String imageUrl;
}
