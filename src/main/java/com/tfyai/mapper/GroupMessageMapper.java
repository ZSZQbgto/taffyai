package com.tfyai.mapper;

import com.tfyai.domain.GroupMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 群聊消息 Mapper（MyBatis）。
 * <p>SQL 定义见 {@code resources/mapper/GroupMessageMapper.xml}。
 */
@Mapper
public interface GroupMessageMapper {

    /** 新增一条群消息（USER / TAFFY / SUPER_XIAOFEI）。 */
    int insert(GroupMessage message);

    /** 按时间倒序取最近 {@code limit} 条群消息（最新在前）。 */
    List<GroupMessage> selectRecent(@Param("limit") int limit);

    /** 取晚于 {@code afterId} 的新消息（按时间升序，供前端轮询增量拉取）。 */
    List<GroupMessage> selectAfter(@Param("afterId") Long afterId, @Param("limit") int limit);

    /** 一条全新消息 id 之后的条数（供「挑选回复」判断是否被刷屏）。 */
    long countAfter(@Param("afterId") Long afterId);

    /** 取某雏草姬发出的最近一条 USER 群消息时间戳；没有则返回 null。 */
    Long latestUserMessageAt(@Param("senderUserId") Long senderUserId);
}
