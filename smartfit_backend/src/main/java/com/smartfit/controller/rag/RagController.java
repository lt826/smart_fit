package com.smartfit.controller.rag;

import cn.dev33.satoken.stp.StpUtil;
import com.smartfit.common.exception.BusinessException;
import com.smartfit.common.exception.ErrorCode;
import com.smartfit.common.result.Result;
import com.smartfit.entity.KbDocument;
import com.smartfit.entity.Member;
import com.smartfit.mapper.MemberMapper;
import com.smartfit.service.BenefitService;
import com.smartfit.service.rag.KbService;
import com.smartfit.service.rag.RagService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * RAG接口:智能问答(登录用户) + AI健身计划(VIP) + 检索测试(管理员) + 知识库管理(管理员)
 */
@Validated
@RestController
@RequestMapping("/rag")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;
    private final KbService kbService;
    private final MemberMapper memberMapper;
    private final BenefitService benefitService;

    /* ==================== 问答 ==================== */

    /** 智能问答(登录用户可问) */
    @PostMapping("/ask")
    public Result<Map<String, Object>> ask(@Valid @RequestBody AskBody body) {
        Long userId = StpUtil.getLoginIdDefaultNull() != null
                ? StpUtil.getLoginIdAsLong() : null;
        boolean admin = StpUtil.getRoleList().contains("admin");
        return Result.ok(ragService.ask(body.getQuestion(), userId, admin));
    }

    /** AI健身计划(VIP专享,权益配置化) */
    @PostMapping("/plan")
    public Result<Map<String, Object>> plan(@Valid @RequestBody PlanBody body) {
        Long userId = StpUtil.getLoginIdAsLong();
        Member member = memberMapper.selectById(userId);
        if (member == null || benefitService.effectiveLevel(member) < 1) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "AI健身计划为VIP专享功能");
        }
        return Result.ok(ragService.generatePlan(userId, body.getGoal(), body.getWeeklyDays()));
    }

    /** 检索测试(管理员,题目考核点) */
    @cn.dev33.satoken.annotation.SaCheckRole("admin")
    @PostMapping("/search-test")
    public Result<Map<String, Object>> searchTest(@Valid @RequestBody AskBody body) {
        return Result.ok(ragService.searchTest(body.getQuestion()));
    }

    /* ==================== 知识库管理(管理员) ==================== */

    @cn.dev33.satoken.annotation.SaCheckRole("admin")
    @GetMapping("/documents")
    public Result<List<KbDocument>> listDocuments() {
        return Result.ok(kbService.listDocuments());
    }

    /** 上传文档(纯文本,走完整管线:清洗→切分→向量化→入库) */
    @cn.dev33.satoken.annotation.SaCheckRole("admin")
    @PostMapping("/documents")
    public Result<KbDocument> uploadDocument(@Valid @RequestBody UploadBody body) {
        return Result.ok(kbService.processDocument(
                body.getTitle(), body.getContent(), body.getSource(),
                body.getSourceType(), StpUtil.getLoginIdAsLong()));
    }

    @cn.dev33.satoken.annotation.SaCheckRole("admin")
    @GetMapping("/documents/{id}/chunks")
    public Result<List<com.smartfit.entity.KbChunk>> listChunks(@PathVariable Long id) {
        return Result.ok(kbService.listChunks(id));
    }

    @cn.dev33.satoken.annotation.SaCheckRole("admin")
    @DeleteMapping("/documents/{id}")
    public Result<Void> deleteDocument(@PathVariable Long id) {
        kbService.deleteDocument(id);
        return Result.ok();
    }

    /* ==================== 请求体 ==================== */

    @Data
    public static class AskBody {
        @NotBlank(message = "问题不能为空")
        @Size(max = 500, message = "问题最长500字")
        private String question;
    }

    @Data
    public static class PlanBody {
        @NotBlank(message = "训练目标不能为空")
        private String goal;

        private Integer weeklyDays = 3;
    }

    @Data
    public static class UploadBody {
        @NotBlank(message = "标题不能为空")
        private String title;

        @NotBlank(message = "内容不能为空")
        private String content;

        private String source;
        private String sourceType;
    }
}
