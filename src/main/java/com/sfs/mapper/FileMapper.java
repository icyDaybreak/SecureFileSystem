package com.sfs.mapper;

import com.sfs.entity.FileRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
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

    /**
     * Files visible to a user: their own plus files with an effective grant
     * (not revoked, not expired). Ordered by {@code created_at DESC, id DESC}.
     */
    List<FileRecord> findPageVisibleTo(@Param("userId") long userId,
                                       @Param("now") LocalDateTime now,
                                       @Param("q") String q,
                                       @Param("limit") int limit,
                                       @Param("offset") long offset);

    long countVisibleTo(@Param("userId") long userId,
                        @Param("now") LocalDateTime now,
                        @Param("q") String q);

    int deleteByIdAndOwner(@Param("id") long id, @Param("ownerId") long ownerId);
}
