package com.tfyai.service;

import com.tfyai.domain.User;
import com.tfyai.domain.dto.UserLoginRequest;
import com.tfyai.domain.dto.UserRegisterRequest;
import com.tfyai.domain.dto.UserUpdateProfileRequest;
import com.tfyai.mapper.UserMapper;
import com.tfyai.util.UserIdCodec;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 注册用户（雏草姬档案）业务：注册、登录、按识别码查询、列表。
 * <p>识别码用 {@link UserIdCodec}（自增 + Luhn 校验位），密码用 BCrypt 哈希存储。
 */
@Service
public class UserService {

    private final UserMapper userMapper;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final LoginRateLimiter rateLimiter;

    public UserService(UserMapper userMapper, LoginRateLimiter rateLimiter) {
        this.userMapper = userMapper;
        this.rateLimiter = rateLimiter;
    }

    /**
     * 注册新用户。
     * <ul>
     *   <li>校验昵称、密码必填；（不强制要求全部十项，但前端提供至少十项输入框）</li>
     *   <li>BCrypt 加密密码后入库；</li>
     *   <li>{@code code} 由数据库自增 id 经 {@link UserIdCodec} 计算生成并回填。</li>
     * </ul>
     *
     * @return 注册成功后的 User（含已生成的 code）
     * @throws IllegalArgumentException 昵称/密码缺失
     */
    @Transactional
    public User register(UserRegisterRequest req) {
        String nickname = trim(req.getNickname());
        String password = req.getPassword();
        if (nickname.isEmpty()) {
            throw new IllegalArgumentException("昵称不能为空");
        }
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("密码长度至少 6 位");
        }

        User u = new User();
        u.setPasswordHash(encoder.encode(password));
        u.setNickname(nickname);
        u.setRealName(trim(req.getRealName()));
        u.setGender(trim(req.getGender()));
        u.setBirthday(trim(req.getBirthday()));
        u.setPhone(trim(req.getPhone()));
        u.setEmail(trim(req.getEmail()));
        u.setCity(trim(req.getCity()));
        u.setOccupation(trim(req.getOccupation()));
        u.setConstellation(trim(req.getConstellation()));
        u.setBloodType(trim(req.getBloodType()));
        u.setMotto(trim(req.getMotto()));
        u.setSelfIntro(trim(req.getSelfIntro()));
        u.setHobbies(trim(req.getHobbies()));
        u.setCreatedAt(System.currentTimeMillis());
        u.setIsOnline(false);      // 新注册默认离线
        u.setLastActiveAt(null);

        userMapper.insert(u); // 回填 u.id
        String code = UserIdCodec.formatCode(u.getId());
        u.setCode(code);
        // code 依赖自增 id，插入后单独补写
        userMapper.updateCode(u.getId(), code);
        return u;
    }

    /**
     * 登录：按登录标识（昵称 或 识别码）查询，校验 BCrypt 密码。
     *
     * @return 登录成功返回 User（不含密码哈希），失败抛 {@link IllegalArgumentException}
     */
    public User login(UserLoginRequest req) {
        String identifier = trim(req.getIdentifier());
        String password = req.getPassword();
        if (identifier.isEmpty()) {
            throw new IllegalArgumentException("请输入昵称或识别码");
        }
        // V7：登录限流/锁定，防暴力破解
        if (rateLimiter.isLocked(identifier)) {
            throw new IllegalArgumentException("尝试次数过多，账号已临时锁定，请稍后再试");
        }
        User u = userMapper.findByIdentifier(identifier);
        if (u == null || password == null || !encoder.matches(password, u.getPasswordHash())) {
            long lockedFor = rateLimiter.onFailure(identifier);
            if (lockedFor > 0) {
                throw new IllegalArgumentException("尝试次数过多，账号已临时锁定，请约 " + (lockedFor / 1000) + " 秒后再试");
            }
            throw new IllegalArgumentException("昵称/识别码或密码不正确");
        }
        rateLimiter.onSuccess(identifier);
        markOnline(u);
        return u;
    }

    /** 标记在线并刷新最后活跃时间（登录 / 心跳时调用）。 */
    public User markOnline(User u) {
        if (u == null) {
            return null;
        }
        userMapper.updateOnlineStatus(u.getId(), true, System.currentTimeMillis());
        u.setIsOnline(true);
        u.setLastActiveAt(System.currentTimeMillis());
        return u;
    }

    /** 按识别码标记在线。用户不存在返回 false。 */
    public boolean markOnlineByCode(String code) {
        Optional<User> opt = findByCode(code);
        if (opt.isEmpty()) {
            return false;
        }
        markOnline(opt.get());
        return true;
    }

    /** 按识别码标记离线（退出登录时调用）。用户不存在返回 false。 */
    public boolean markOfflineByCode(String code) {
        Optional<User> opt = findByCode(code);
        if (opt.isEmpty()) {
            return false;
        }
        User u = opt.get();
        userMapper.updateOnlineStatus(u.getId(), false, System.currentTimeMillis());
        u.setIsOnline(false);
        u.setLastActiveAt(System.currentTimeMillis());
        return true;
    }

    /** 判断某识别码用户当前是否在线。 */
    public boolean isOnline(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return findByCode(code).map(u -> Boolean.TRUE.equals(u.getIsOnline())).orElse(false);
    }

    /** 按物理主键 id 查询用户信息；不含密码哈希。 */
    public Optional<User> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectById(id));
    }

    /** 按识别码（含校验位）查询用户信息；不含密码哈希。 */
    public Optional<User> findByCode(String code) {
        String c = trim(code);
        if (!UserIdCodec.isValid(c)) {
            return Optional.empty();
        }
        long regNo = UserIdCodec.registrationNoFromCode(c);
        long id = UserIdCodec.idFromRegistrationNo(regNo);
        return Optional.ofNullable(userMapper.selectById(id));
    }

    /** 按登记序号（从 0 起，即第几号雏草姬）查询用户信息；不含密码哈希。 */
    public Optional<User> findByRegistrationNo(long regNo) {
        if (regNo < 0) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectById(UserIdCodec.idFromRegistrationNo(regNo)));
    }

    /**
     * 按雏草姬的展示编号定位用户：口语里的「N 号」中的 N 对应用户的 {@code code} 字段
     * （如 code="18" 称 18 号、code="26" 称 26 号、code="00" 称 00/0 号）。
     * 容忍前导零：口语说「0 号」也能命中 code="00"。
     */
    public Optional<User> findByCodeString(String spokenNumber) {
        if (spokenNumber == null || spokenNumber.isBlank()) {
            return Optional.empty();
        }
        String s = trim(spokenNumber);
        List<User> all = userMapper.selectList();
        // 先把口语数字去前导零得基准（全零保留一个 0），再依次匹配 code 本身或其去掉前导零后的形式
        String norm = s.replaceFirst("^0+(?=\\d)", "");
        for (User u : all) {
            String code = u.getCode();
            if (code == null) {
                continue;
            }
            String codeNorm = code.replaceFirst("^0+(?=\\d)", "");
            if (code.equals(s) || code.equals(norm) || codeNorm.equals(norm)) {
                return Optional.of(u);
            }
        }
        return Optional.empty();
    }

    /**
     * 更新个人信息（登录后补全资料）。
     * <p>仅更新资料字段，昵称/密码/识别码不受影响；按识别码定位用户。
     *
     * @param code 识别码（含校验位）
     * @param req  新的资料字段
     * @return 更新成功返回 true，用户不存在返回 false
     */
    public boolean updateProfile(String code, UserUpdateProfileRequest req) {
        Optional<User> opt = findByCode(code);
        if (opt.isEmpty()) {
            return false;
        }
        User u = opt.get();
        u.setRealName(trim(req.getRealName()));
        u.setGender(trim(req.getGender()));
        u.setBirthday(trim(req.getBirthday()));
        u.setPhone(trim(req.getPhone()));
        u.setEmail(trim(req.getEmail()));
        u.setCity(trim(req.getCity()));
        u.setOccupation(trim(req.getOccupation()));
        u.setConstellation(trim(req.getConstellation()));
        u.setBloodType(trim(req.getBloodType()));
        u.setMotto(trim(req.getMotto()));
        u.setSelfIntro(trim(req.getSelfIntro()));
        u.setHobbies(trim(req.getHobbies()));
        return userMapper.updateProfile(u) > 0;
    }

    /** 全部用户列表（不含密码哈希）。 */
    public List<User> list() {
        return userMapper.selectList();
    }

    private String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
