package com.eventbooking.service.impl;

import com.eventbooking.dto.request.*;
import com.eventbooking.dto.response.AuthResponse;
import com.eventbooking.entity.User;
import com.eventbooking.entity.User.OtpPurpose;
import com.eventbooking.entity.enums.UserRole;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.DuplicateResourceException;
import com.eventbooking.mapper.UserMapper;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.security.JwtTokenProvider;
import com.eventbooking.service.AuthService;
import com.eventbooking.service.AccountInput;
import com.eventbooking.service.EmailService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.security.SecureRandom;

/**
 * Dịch vụ xử lý logic xác thực người dùng: Đăng ký, Đăng nhập (với JWT), kích hoạt tài khoản bằng OTP và quên mật khẩu.
 */
@Service
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final UserMapper userMapper;
    private final EmailService emailService;

    public AuthServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager, JwtTokenProvider tokenProvider,
                          UserMapper userMapper, EmailService emailService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.tokenProvider = tokenProvider;
        this.userMapper = userMapper;
        this.emailService = emailService;
    }

    private final SecureRandom random = new SecureRandom();

    @Override
    @Transactional
    public Map<String, String> register(RegisterRequest request) {
        String email = AccountInput.email(request.getEmail());
        String name = AccountInput.name(request.getFullName());
        String phone = AccountInput.phone(request.getPhone());
        String password = AccountInput.newPassword(request.getPassword());
        User user = userRepository.findByNormalizedEmailForUpdate(email)
                .orElseGet(() -> User.builder().email(email).role(UserRole.USER)
                        .isActive(true).emailVerified(false).build());
        requireUnverified(user);
        user.setFullName(name);
        user.setPhone(phone);
        user.setPassword(passwordEncoder.encode(password));
        try {
            issueOtp(user, OtpPurpose.REGISTER);
        } catch (DataIntegrityViolationException conflict) {
            throw new DuplicateResourceException("Email đã được sử dụng");
        }
        return Map.of("message", "Vui lòng kiểm tra email để nhận mã OTP xác thực", "email", email);
    }

    @Override
    @Transactional
    public AuthResponse verifyEmail(VerifyOtpRequest request) {
        User user = findForUpdate(request.getEmail());
        requireUnverified(user);
        consumeOtp(user, request.getOtpCode(), OtpPurpose.REGISTER);
        user.setEmailVerified(true);
        userRepository.save(user);

        String token = tokenProvider.generateTokenFromEmail(user.getEmail(), user.getId(), user.getRole().name());
        return response(token, user);
    }

    @Override
    @Transactional
    public Map<String, String> resendOtp(ForgotPasswordRequest request) {
        User user = findForUpdate(request.getEmail());
        requireUnverified(user);
        issueOtp(user, OtpPurpose.REGISTER);
        return Map.of("message", "Mã OTP đã được gửi lại đến email của bạn");
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        String email = AccountInput.email(request.getEmail());
        User user = userRepository.findByNormalizedEmail(email)
                .orElseThrow(() -> new BadCredentialsException("Email hoặc mật khẩu không chính xác"));
        requireActive(user);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, request.getPassword()));
        return response(tokenProvider.generateToken(authentication), user);
    }

    @Override
    @Transactional
    public Map<String, String> forgotPassword(ForgotPasswordRequest request) {
        User user = findForUpdate(request.getEmail());
        requireActive(user);
        issueOtp(user, OtpPurpose.RESET);
        return Map.of("message", "Mã OTP đặt lại mật khẩu đã được gửi đến email của bạn");
    }

    @Override
    @Transactional
    public Map<String, String> resetPassword(ResetPasswordRequest request) {
        User user = findForUpdate(request.getEmail());
        requireActive(user);
        String password = AccountInput.newPassword(request.getNewPassword());
        consumeOtp(user, request.getOtpCode(), OtpPurpose.RESET);
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);
        return Map.of("message", "Mật khẩu đã được đặt lại thành công. Vui lòng đăng nhập");
    }

    private User findForUpdate(String email) {
        return userRepository.findByNormalizedEmailForUpdate(AccountInput.email(email))
                .orElseThrow(() -> new BadRequestException("Email không tồn tại trong hệ thống"));
    }

    private void requireUnverified(User user) {
        if (!Boolean.TRUE.equals(user.getIsActive())) throw new BadRequestException("Tài khoản đang bị khóa");
        if (user.isEmailVerified()) throw new DuplicateResourceException("Email đã được sử dụng");
    }

    private void requireActive(User user) {
        if (!Boolean.TRUE.equals(user.getIsActive())) throw new BadRequestException("Tài khoản đang bị khóa");
        if (!user.isEmailVerified()) throw new BadRequestException("Vui lòng xác thực email trước");
    }

    private void issueOtp(User user, OtpPurpose purpose) {
        String otp = String.format(java.util.Locale.ROOT, "%06d", random.nextInt(1_000_000));
        user.setOtpCode(otp);
        user.setOtpPurpose(purpose);
        user.setOtpExpiry(LocalDateTime.now().plusMinutes(5));
        userRepository.save(user);
        emailService.sendOtpEmail(user.getEmail(), user.getFullName(), otp, purpose.name());
    }

    private void consumeOtp(User user, String code, OtpPurpose purpose) {
        if (user.getOtpPurpose() != purpose || user.getOtpCode() == null || !user.getOtpCode().equals(code)) {
            throw new BadRequestException("Mã OTP không chính xác hoặc không đúng mục đích");
        }
        if (user.getOtpExpiry() == null || !LocalDateTime.now().isBefore(user.getOtpExpiry())) {
            throw new BadRequestException("Mã OTP đã hết hạn. Vui lòng yêu cầu gửi lại");
        }
        user.setOtpCode(null);
        user.setOtpExpiry(null);
        user.setOtpPurpose(null);
    }

    private AuthResponse response(String token, User user) {
        return AuthResponse.builder().token(token).type("Bearer").user(userMapper.toResponse(user)).build();
    }
}
