package com.tfyai.mapper;

import com.tfyai.domain.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户（雏草姬档案）Mapper（MyBatis）。
 * <p>SQL 定义见 {@code resources/mapper/UserMapper.xml}。
 */
@Mapper
public interface UserMapper {

    /** 新增用户，成功后回填 {@code id}（主键自增）。 */
    int insert(User user);

    /** 按主键物理 id 查询。 */
    User selectById(Long id);

    /** 按语义识别码查询。 */
    User findByCode(@Param("code") String code);

    /** 按登录标识查询（识别码 或 昵称，昵称不区分大小写）。 */
    User findByIdentifier(@Param("identifier") String identifier);

    /** 注册后回填识别码（code 依赖自增 id，故插入后补写）。 */
    int updateCode(@Param("id") Long id, @Param("code") String code);

    /** 更新个人信息（不含昵称/密码/识别码）。 */
    int updateProfile(User user);

    /** 更新在线状态与最后活跃时间。 */
    int updateOnlineStatus(@Param("id") Long id, @Param("online") boolean online, @Param("activeAt") Long activeAt);

    /** 全部用户（按注册时间倒序）。 */
    List<User> selectList();
}
