package com.company.pm.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.company.pm.doc.entity.DocFolder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DocFolderMapper extends BaseMapper<DocFolder> {

    /**
     * 移动文件夹：整棵子树（含自身）的 path 前缀替换 + depth 同步偏移。
     * 口径：newPrefix = 新父 path + "/" + 自身 id（移到根时 newPrefix = 自身 id）；
     *       cut = 旧 path 长度 + 1，SUBSTRING(path, cut) 取旧 path 之后的部分再接新前缀。
     * 例：5/9/12 移到根下 2 → 5→2/5、5/9→2/5/9、5/9/12→2/5/9/12。
     * path 只含数字与 "/"，LIKE 无需转义。
     */
    @Update("UPDATE doc_folder SET path = CONCAT(#{newPrefix}, SUBSTRING(path, #{cut})), "
            + "depth = depth + #{delta} "
            + "WHERE path = #{oldPath} OR path LIKE CONCAT(#{oldPath}, '/%')")
    int moveSubtree(@Param("oldPath") String oldPath,
                    @Param("newPrefix") String newPrefix,
                    @Param("cut") int cut,
                    @Param("delta") int delta);
}
