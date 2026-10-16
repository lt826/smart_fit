package com.smartfit.service.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 切分器纯逻辑测试:重点覆盖"尾块长度<=重叠窗口"的死循环场景(曾致OOM拖死连接池)
 */
class KbSplitTest {

    private final KbService kbService = new KbService(null, null, null);

    @Test
    void normalTextSplitsForward() {
        String text = "第一段内容。".repeat(120); // 600字
        List<String> chunks = kbService.split(text);
        assertTrue(chunks.size() >= 2 && chunks.size() <= 10);
        assertTrue(chunks.stream().noneMatch(String::isBlank));
    }

    @Test
    void shortTextSingleChunk() {
        List<String> chunks = kbService.split("很短的内容。");
        assertTrue(chunks.size() == 1);
    }

    @Test
    void tailSmallerThanOverlapNoInfiniteLoop() {
        // 构造:重复段落×8,使尾块恰好落在重叠窗口内(旧实现start原地踏步死循环OOM)
        String para = "新手进入健身房后，应先从复合动作学起，包括深蹲、硬拉、卧推、划船和推举。"
                + "这些动作能够同时调动多个肌群，训练效率高，也便于建立基础力量。"
                + "每周训练三到四次，每次四十五到六十分钟为宜。"
                + "训练前进行五到十分钟动态热身，激活目标肌群并提高心率；"
                + "训练后进行静态拉伸，每个部位保持三十秒，帮助恢复并降低延迟性肌肉酸痛。";
        String text = "力量训练基础知识。" + para.repeat(8);
        List<String> chunks = kbService.split(text);
        // 正常应在一秒内返回且块数有限(死循环时会无限增长直到OOM)
        assertTrue(chunks.size() < 30, "chunks应有限,实际=" + chunks.size());
        int covered = chunks.stream().mapToInt(String::length).sum();
        assertTrue(covered >= text.length(), "拼接覆盖应不小于原文");
    }

    @Test
    void tinyTailAfterBigBodyTerminates() {
        // 长正文+极短尾巴(尾块<重叠窗口60字的另一形态)
        String text = "内容。".repeat(100) + "短尾";
        List<String> chunks = kbService.split(text);
        assertTrue(chunks.size() < 15);
    }
}
