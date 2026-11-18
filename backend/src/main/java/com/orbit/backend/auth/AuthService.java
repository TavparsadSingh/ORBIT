package com.orbit.backend.auth;

import com.orbit.backend.dto.ApiException;
import com.orbit.backend.dto.AuthDto;
import com.orbit.backend.model.UserEntity;
import com.orbit.backend.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public AuthDto.LoginResponse login(AuthDto.LoginRequest req, HttpServletResponse response) {
        if (req.getUsername() == null || req.getPassword() == null) {
            throw new ApiException("INVALID_CREDENTIALS", "Username and password required.", HttpStatus.BAD_REQUEST);
        }

        UserEntity user = userRepository.findByUsername(req.getUsername().trim())
                .orElseThrow(() -> new ApiException("INVALID_CREDENTIALS", "Invalid username or password.", HttpStatus.UNAUTHORIZED));

        if (!passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new ApiException("INVALID_CREDENTIALS", "Invalid username or password.", HttpStatus.UNAUTHORIZED);
        }

        if (!user.isActive()) {
            throw new ApiException("USER_INACTIVE", "Account is deactivated.", HttpStatus.FORBIDDEN);
        }

        String token = jwtService.generateToken(user.getId(), user.getUsername(), user.getRole(), user.isMustChangeCredentials());
        jwtService.addTokenCookie(response, token);

        AuthDto.UserDto userDto = new AuthDto.UserDto(user.getId().toString(), user.getUsername(), user.getRole());
        AuthDto.SessionDto sessionDto = new AuthDto.SessionDto(true, user.isMustChangeCredentials());

        return new AuthDto.LoginResponse(userDto, sessionDto, token);
    }

    public AuthDto.LoginResponse changeCredentials(UserEntity currentUser, AuthDto.ChangeCredentialsRequest req, HttpServletResponse response) {
        if (req.getNewUsername() == null || req.getNewUsername().trim().isEmpty() ||
            req.getNewPassword() == null || req.getNewPassword().trim().length() < 5) {
            throw new ApiException("INVALID_PARAMETERS", "New username required and password must be at least 5 characters.", HttpStatus.BAD_REQUEST);
        }

        // Verify current password if provided
        if (req.getCurrentPassword() != null && !passwordEncoder.matches(req.getCurrentPassword(), currentUser.getPasswordHash())) {
            throw new ApiException("INVALID_PASSWORD", "Current password does not match.", HttpStatus.BAD_REQUEST);
        }

        // Check unique username if changing
        String newUsername = req.getNewUsername().trim();
        if (!newUsername.equalsIgnoreCase(currentUser.getUsername()) && userRepository.existsByUsername(newUsername)) {
            throw new ApiException("USERNAME_TAKEN", "Username '" + newUsername + "' is already taken.", HttpStatus.CONFLICT);
        }

        currentUser.setUsername(newUsername);
        currentUser.setPasswordHash(passwordEncoder.encode(req.getNewPassword().trim()));
        currentUser.setMustChangeCredentials(false);
        currentUser.setUpdatedAt(LocalDateTime.now());
        userRepository.save(currentUser);

        String token = jwtService.generateToken(currentUser.getId(), currentUser.getUsername(), currentUser.getRole(), false);
        jwtService.addTokenCookie(response, token);

        AuthDto.UserDto userDto = new AuthDto.UserDto(currentUser.getId().toString(), currentUser.getUsername(), currentUser.getRole());
        AuthDto.SessionDto sessionDto = new AuthDto.SessionDto(true, false);

        return new AuthDto.LoginResponse(userDto, sessionDto, token);
    }

    public void logout(HttpServletResponse response) {
        jwtService.clearTokenCookie(response);
    }
}
