package io.github.majianzheng.jarboot.dao;

import io.github.majianzheng.jarboot.entity.PluginMeta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 插件元数据
 * @author majianzheng
 */
@Repository
public interface PluginMetaDao extends JpaRepository<PluginMeta, Long> {
    /**
     * 按类型和文件名查询插件元数据
     * @param type 类型，server或agent
     * @param fileName jar文件名
     * @return 插件元数据，不存在时返回null
     */
    PluginMeta findByTypeAndFileName(String type, String fileName);

    /**
     * 查询某一类型的全部插件
     * @param type 类型
     * @return 插件列表
     */
    List<PluginMeta> findByType(String type);

    /**
     * 删除某一类型下指定文件名之外的记录，用于清理磁盘上已删除的插件
     * @param type 类型
     * @param fileNames 仍然存在的文件名
     */
    @Query("delete from PluginMeta where type = :type and fileName not in :fileNames")
    @Modifying
    @Transactional(rollbackFor = Throwable.class)
    void deleteStale(@Param("type") String type, @Param("fileNames") List<String> fileNames);

    /**
     * 删除一条插件记录
     * @param type 类型
     * @param fileName 文件名
     */
    @Transactional(rollbackFor = Throwable.class)
    void deleteByTypeAndFileName(String type, String fileName);
}