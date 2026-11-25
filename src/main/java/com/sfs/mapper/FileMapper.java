package com.sfs.mapper;

import com.sfs.entity.FileRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * File metadata persistence. Every statement lives in
 * {@code src/main/resources/mapper/FileMapper.xml} and uses {@code #{}} bind
 * parameters only (skill red line 1). The owner join supplies the username that
 * {@code FileMetadata.owner} exposes; no storage path ever leaves the mapper.
 */
@Mapper
public interface FileMapper {

    /** Inserts the row and fills the generated id back into {@code file.id}. */
    int insert(FileRecord file);

    FileRecord findById(@Param("id") long id);

    List<FileRecord> findPageByOwner(@Param("ownerId") long ownerId,
                                     @Param("q") String q,
                                     @Param("limit") int limit,
                                     @Param("offset") long offset);

    long countByOwner(@Param("ownerId") long ownerId, @Param("q") String q);

    int deleteByIdAndOwner(@Param("id") long id, @Param("ownerId") long ownerId);
}
