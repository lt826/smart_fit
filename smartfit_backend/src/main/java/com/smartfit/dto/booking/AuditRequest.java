package com.smartfit.dto.booking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 审核请求
 */
@Data
public class AuditRequest {

    @NotBlank(message = "审核动作不能为空")
    @Pattern(regexp = "CONFIRM|REJECT", message = "审核动作不合法")
    private String action;

    @Size(max = 200, message = "审核意见最长200字符")
    private String comment;
}
