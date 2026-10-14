package com.smartfit;

import com.smartfit.common.result.PageVO;
import com.smartfit.entity.Resource;
import com.smartfit.service.ResourceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 资源组合分页查询测试
 */
@SpringBootTest
class ResourceServiceTest {

    @Autowired
    private ResourceService resourceService;

    @Test
    void pageReturnsAllWhenNoFilter() {
        PageVO<Resource> page = resourceService.page(1, 10, null, null, null);
        assertFalse(page.getRecords().isEmpty(), "应能查询到演示资源");
        assertTrue(page.getTotal() >= 3);
    }

    @Test
    void filterByType() {
        PageVO<Resource> venuePage = resourceService.page(1, 10, "venue", null, null);
        venuePage.getRecords().forEach(r ->
                assertTrue("venue".equals(r.getType()), "按类型过滤结果混入了其他类型:" + r.getType()));
    }

    @Test
    void filterByKeyword() {
        PageVO<Resource> page = resourceService.page(1, 10, null, null, "羽毛球");
        assertFalse(page.getRecords().isEmpty(), "关键词'羽毛球'应命中演示资源");
        page.getRecords().forEach(r ->
                assertTrue(r.getName().contains("羽毛球"), "关键词过滤结果不匹配:" + r.getName()));
    }
}
