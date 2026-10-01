package com.example.shop.modules.auth.dto;

import java.util.List;

public class LoginResponse {

    private String token;
    private UserInfo user;
    private List<String> menus;

    public LoginResponse(String token, UserInfo user, List<String> menus) {
        this.token = token;
        this.user = user;
        this.menus = menus;
    }

    public static class UserInfo {
        private Long id;
        private String username;
        private String nickname;
        private String role;

        public UserInfo(Long id, String username, String nickname, String role) {
            this.id = id;
            this.username = username;
            this.nickname = nickname;
            this.role = role;
        }

        public Long getId() {
            return id;
        }

        public String getUsername() {
            return username;
        }

        public String getNickname() {
            return nickname;
        }

        public String getRole() {
            return role;
        }
    }

    public String getToken() {
        return token;
    }

    public UserInfo getUser() {
        return user;
    }

    public List<String> getMenus() {
        return menus;
    }
}
