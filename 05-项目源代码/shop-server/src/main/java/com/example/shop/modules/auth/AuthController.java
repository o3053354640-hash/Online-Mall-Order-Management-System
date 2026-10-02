package com.example.shop.modules.auth;

import com.example.shop.common.Result;
import com.example.shop.modules.auth.dto.RegisterRequest;
import com.example.shop.modules.auth.dto.LoginRequest;
import com.example.shop.modules.auth.dto.LoginResponse;
import com.example.shop.security.LoginUser;
import com.example.shop.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request) {
        return Result.ok(authService.login(req, request));
    }

    @PostMapping("/register")
    public Result<LoginResponse> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest request) {
        return Result.ok(authService.register(req, request));
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        LoginUser u = SecurityUtils.current();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("user", new LoginResponse.UserInfo(u.id(), u.username(), u.nickname(), u.role().name()));
        data.put("menus", MenuFactory.menusOf(u.role()));
        return Result.ok(data);
    }
}
