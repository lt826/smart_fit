package com.smartfit;

import com.smartfit.common.exception.BusinessException;
import com.smartfit.dto.resource.ResourceSaveRequest;
import com.smartfit.entity.Resource;
import com.smartfit.service.ResourceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 资源管理测试:创建→编辑→删除全流程 + 有场次引用时拒绝删除
 */
@SpringBootTest
class ResourceAdminServiceTest {

    @Autowired
    private ResourceService resourceService;

    private ResourceSaveRequest req(String name) {
        ResourceSaveRequest r = new ResourceSaveRequest();
        r.setName(name);
        r.setType("group");
        r.setLocation("测试位置");
        r.setDescription("测试介绍");
        r.setStatus(1);
        r.setMinLevel(0);
        return r;
    }

    @Test
    void createUpdateDeleteFlow() {
        // 创建
        Resource created = resourceService.create(req("测试搏击操"));
        assertNotNull(created.getId());
        assertEquals("测试搏击操", created.getName());

        // 编辑
        ResourceSaveRequest edit = req("测试搏击操V2");
        edit.setStatus(2); // 维护中
        resourceService.update(created.getId(), edit);
        Resource after = resourceService.getById(created.getId());
        assertEquals("测试搏击操V2", after.getName());
        assertEquals(2, after.getStatus());

        // 无场次引用 → 可物理删除
        resourceService.delete(created.getId());
        assertNull(resourceService.getById(created.getId()));
    }

    @Test
    void deleteWithSlotsRejected() {
        // 资源1(动感单车团课)在演示数据中已被场次引用 → 拒绝物理删除
        assertThrows(BusinessException.class, () -> resourceService.delete(1L));
    }
}
