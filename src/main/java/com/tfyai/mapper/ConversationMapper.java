package com.tfyai.mapper;

import com.tfyai.domain.Conversation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 对话会话 Mapper（MyBatis）。
 * <p>SQL 定义见 {@code resources/mapper/ConversationMapper.xml}。
 */
@Mapper
public interface ConversationMapper {

    /** 新增会话（含所属用户），成功后回填自增 {@code id}。 */
    int insert(Conversation conversation);

    /** 按主键查询。 */
    Conversation selectById(Long id);

    /** 所有会话，按最近更新倒序。 */
    List<Conversation> selectList();

    /** 指定用户（user_id）名下的会话，按最近更新倒序；{@code userId} 为 null 表示游客会话。 */
    List<Conversation> selectListByUser(@Param("userId") Long userId);

    /** 更新标题与更新时间。 */
    int updateTitle(@Param("id") Long id, @Param("title") String title, @Param("updatedAt") Long updatedAt);

    /** 仅刷新更新时间（新增消息后用于把会话置顶）。 */
    int touch(@Param("id") Long id, @Param("updatedAt") Long updatedAt);

    /** 删除会话。 */
    int delete(Long id);
}
