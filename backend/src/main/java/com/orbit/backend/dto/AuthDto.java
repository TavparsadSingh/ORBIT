package com.orbit.backend.dto;

public class AuthDto {

    public static class LoginRequest {
        private String username;
        private String password;

        public LoginRequest() {}
        public LoginRequest(String username, String password) {
            this.username = username;
            this.password = password;
        }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    public static class UserDto {
        private String id;
        private String username;
        private String role;

        public UserDto() {}
        public UserDto(String id, String username, String role) {
            this.id = id;
            this.username = username;
            this.role = role;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
    }

    public static class SessionDto {
        private boolean authenticated;
        private boolean mustChangeCredentials;

        public SessionDto() {}
        public SessionDto(boolean authenticated, boolean mustChangeCredentials) {
            this.authenticated = authenticated;
            this.mustChangeCredentials = mustChangeCredentials;
        }

        public boolean isAuthenticated() { return authenticated; }
        public void setAuthenticated(boolean authenticated) { this.authenticated = authenticated; }

        public boolean isMustChangeCredentials() { return mustChangeCredentials; }
        public void setMustChangeCredentials(boolean mustChangeCredentials) { this.mustChangeCredentials = mustChangeCredentials; }
    }

    public static class LoginResponse {
        private UserDto user;
        private SessionDto session;
        private String token;

        public LoginResponse() {}
        public LoginResponse(UserDto user, SessionDto session, String token) {
            this.user = user;
            this.session = session;
            this.token = token;
        }

        public UserDto getUser() { return user; }
        public void setUser(UserDto user) { this.user = user; }

        public SessionDto getSession() { return session; }
        public void setSession(SessionDto session) { this.session = session; }

        public String getToken() { return token; }
        public void setToken(String token) { this.token = token; }
    }

    public static class ChangeCredentialsRequest {
        private String currentPassword;
        private String newUsername;
        private String newPassword;

        public ChangeCredentialsRequest() {}
        public ChangeCredentialsRequest(String currentPassword, String newUsername, String newPassword) {
            this.currentPassword = currentPassword;
            this.newUsername = newUsername;
            this.newPassword = newPassword;
        }

        public String getCurrentPassword() { return currentPassword; }
        public void setCurrentPassword(String currentPassword) { this.currentPassword = currentPassword; }

        public String getNewUsername() { return newUsername; }
        public void setNewUsername(String newUsername) { this.newUsername = newUsername; }

        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
    }
}
