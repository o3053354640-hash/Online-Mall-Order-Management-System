package com.example.shop.modules.auth;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.example.shop.common.BizException;
import com.example.shop.common.enums.RoleEnum;
import com.example.shop.modules.auth.dto.RegisterRequest;
import com.example.shop.modules.auth.dto.LoginRequest;
import com.example.shop.modules.auth.dto.LoginResponse;
import com.example.shop.modules.auth.entity.User;
import com.example.shop.modules.auth.mapper.UserMapper;
import com.example.shop.security.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

@Service
public class AuthService {

    /** 连续失败锁定阈值（技术方案 8 节） */
    private static final int MAX_FAILED = 5;
    private static final long LOCK_MINUTES = 10;

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final com.example.shop.modules.log.OperationLogService operationLogService;

    public AuthService(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtUtil jwtUtil,
                       com.example.shop.modules.log.OperationLogService operationLogService) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.operationLogService = operationLogService;
    }

    // 不加事务：密码错误时抛业务异常，Spring 默认回滚会把失败计数、锁定与登录日志一并撤销，
    // 导致连续失败锁定永不生效（验收缺陷 2）。各写操作独立提交，成功路径 reset + log 不追求原子。
    public LoginResponse login(LoginRequest req, HttpServletRequest request) {
        User user = userMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<User>()
                        .eq(User::getUsername, req.getUsername()));
        if (user == null) {
            throw new BizException(400, "用户名或密码错误");
        }
        if ("DISABLED".equals(user.getStatus())) {
            throw new BizException(403, "账号已被禁用");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new BizException(423, "账号已锁定，请 " + user.getLockedUntil() + " 后重试");
        }
        if (!passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            int failed = (user.getFailedCount() == null ? 0 : user.getFailedCount()) + 1;
            LambdaUpdateWrapper<User> uw = new LambdaUpdateWrapper<User>()
                    .eq(User::getId, user.getId()).set(User::getFailedCount, failed);
            if (failed >= MAX_FAILED) {
                uw.set(User::getLockedUntil, LocalDateTime.now().plusMinutes(LOCK_MINUTES))
                        .set(User::getFailedCount, 0);
            }
            userMapper.update(null, uw);
            operationLogService.log(null, req.getUsername(), "LOGIN_FAIL", "user",
                    user.getId().toString(), "登录失败，连续失败 " + failed + " 次", clientIp(request));
            throw new BizException(400, failed >= MAX_FAILED ? "连续失败 5 次，账号锁定 10 分钟" : "用户名或密码错误");
        }

        // 登录成功：清空失败计数
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, user.getId())
                .set(User::getFailedCount, 0)
                .set(User::getLockedUntil, null));

        RoleEnum role = RoleEnum.valueOf(user.getRole());
        String token = jwtUtil.generate(user.getId(), user.getUsername(), user.getNickname(), role);
        operationLogService.log(user.getId(), user.getUsername(), "LOGIN", "user",
                user.getId().toString(), "登录成功", clientIp(request));
        return new LoginResponse(token,
                new LoginResponse.UserInfo(user.getId(), user.getUsername(), user.getNickname(), user.getRole()),
                MenuFactory.menusOf(role));
    }

    /**
     * 用户自助注册：仅开放 USER 角色，注册成功直接签发 token（注册即登录）。
     * 不加事务：与 login 同一考量，业务异常回滚会撤销注册日志，各写操作独立提交即可。
     */
    public LoginResponse register(RegisterRequest req, HttpServletRequest request) {
        User user = new User();
        user.setUsername(req.getUsername());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setNickname(StringUtils.hasText(req.getNickname()) ? req.getNickname().trim() : req.getUsername());
        user.setRole(RoleEnum.USER.name());
        user.setStatus("ENABLED");
        user.setFailedCount(0);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // username 唯一索引兜底：并发注册同名账号时统一表现为"已被占用"
            throw new BizException(409, "用户名已被占用");
        }
        operationLogService.log(user.getId(), user.getUsername(), "REGISTER", "user",
                user.getId().toString(), "用户自助注册", clientIp(request));

        String token = jwtUtil.generate(user.getId(), user.getUsername(), user.getNickname(), RoleEnum.USER);
        return new LoginResponse(token,
                new LoginResponse.UserInfo(user.getId(), user.getUsername(), user.getNickname(), user.getRole()),
                MenuFactory.menusOf(RoleEnum.USER));
    }

    private String clientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        return ip != null && !ip.isBlank() ? ip.split(",")[0].trim() : request.getRemoteAddr();
    }
}
