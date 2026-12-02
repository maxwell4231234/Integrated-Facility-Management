package com.company.pm.common.api;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/**
 * 分页入参基类，各模块查询 DTO 继承它即可获得 page/size。
 */
public class PageQuery {

    private long page = 1;
    private long size = 20;

    public long getPage() {
        return page < 1 ? 1 : page;
    }

    public void setPage(long page) {
        this.page = page;
    }

    public long getSize() {
        return size < 1 ? 20 : Math.min(size, 500);
    }

    public void setSize(long size) {
        this.size = size;
    }

    public <T> Page<T> toPage() {
        return new Page<>(getPage(), getSize());
    }
}
