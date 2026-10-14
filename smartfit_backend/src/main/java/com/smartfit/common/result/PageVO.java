package com.smartfit.common.result;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 分页结果(与前端解耦MyBatis-Plus的Page结构)
 */
@Data
@AllArgsConstructor
public class PageVO<T> {

    private List<T> records;
    private long total;
    private long current;
    private long size;

    public static <T> PageVO<T> of(Page<T> page) {
        return new PageVO<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }
}
