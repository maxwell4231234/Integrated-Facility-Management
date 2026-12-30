package com.company.pm.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.doc.entity.DocCategory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocCategoryMapper extends BaseMapper<DocCategory> {

    /** 编码占用数（刻意不过滤 deleted：uk_doc_category_code 对已删行同样生效，编码不复用） */
    @Select("SELECT COUNT(1) FROM doc_category WHERE code = #{code}")
    long countByCode(@Param("code") String code);
}
