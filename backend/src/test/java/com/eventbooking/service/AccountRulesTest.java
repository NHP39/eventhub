package com.eventbooking.service;

import com.eventbooking.dto.request.RegisterRequest;
import com.eventbooking.dto.request.ResetPasswordRequest;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.User;
import com.eventbooking.entity.enums.UserRole;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.mapper.UserMapper;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.OrganizerRegistrationRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.security.JwtTokenProvider;
import com.eventbooking.service.impl.AuthServiceImpl;
import com.eventbooking.service.impl.UserServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountRulesTest {
    private final UserRepository users = mock(UserRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final UserServiceImpl accounts = new UserServiceImpl(users, mock(OrganizerRegistrationRepository.class),
            new UserMapper(), events);
    private final AuthServiceImpl auth = new AuthServiceImpl(users, mock(PasswordEncoder.class),
            mock(AuthenticationManager.class), mock(JwtTokenProvider.class), new UserMapper(), mock(EmailService.class));

    @Test
    void validatesVietnameseNamesPhonesAndPasswordEncodingLimit() {
        assertEquals("Nguyễn An", AccountInput.name(" Nguyễn An  "));
        assertEquals("0912345678", AccountInput.phone("+84 912 345 678"));
        assertEquals("02412345678", AccountInput.phone("024-1234-5678"));
        assertThrows(BadRequestException.class, () -> AccountInput.phone("0000000000"));
        assertThrows(BadRequestException.class, () -> AccountInput.newPassword("1234567"));
        assertDoesNotThrow(() -> AccountInput.newPassword("ệ".repeat(24)));
        assertThrows(BadRequestException.class, () -> AccountInput.newPassword("ệ".repeat(25)));
    }

    @Test
    void lockedAccountCannotRegisterAgain() {
        var locked = User.builder().isActive(false).emailVerified(true).build();
        when(users.findByNormalizedEmailForUpdate("demo@example.com")).thenReturn(Optional.of(locked));
        var request = new RegisterRequest();
        request.setEmail(" Demo@example.com ");
        request.setFullName("Demo");
        request.setPassword("Password123");
        assertThrows(BadRequestException.class, () -> auth.register(request));
        verify(users, never()).save(any());
    }

    @Test
    void registrationCodeCannotResetPassword() {
        var user = User.builder().otpCode("004321").otpPurpose(User.OtpPurpose.REGISTER)
                .otpExpiry(LocalDateTime.now().plusMinutes(4)).build();
        when(users.findByNormalizedEmailForUpdate("demo@example.com")).thenReturn(Optional.of(user));
        var request = new ResetPasswordRequest();
        request.setEmail("demo@example.com");
        request.setOtpCode("004321");
        request.setNewPassword("NewPassword123");
        assertThrows(BadRequestException.class, () -> auth.resetPassword(request));
        assertEquals("004321", user.getOtpCode());
    }

    @Test
    void cannotRemoveLastActiveAdminByStatusOrRole() {
        var admin = User.builder().id(1L).role(UserRole.ADMIN).build();
        when(users.lockActiveUsersByRole(UserRole.ADMIN)).thenReturn(List.of(admin));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(admin));
        assertThrows(BadRequestException.class, () -> accounts.deleteUser(1L));
        assertThrows(BadRequestException.class, () -> accounts.changeUserRole(1L, UserRole.USER));
    }

    @Test
    void lockingManagerHandsEventsToAdminAndPreservesOriginalManager() {
        var manager = User.builder().id(2L).role(UserRole.MANAGER).build();
        var event = Event.builder().id(100L).manager(manager).build();
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(manager));
        when(users.save(manager)).thenReturn(manager);
        when(events.lockManagedEvents(2L)).thenReturn(List.of(event));
        accounts.toggleUserStatus(2L, false);
        accounts.toggleUserStatus(2L, false);
        assertFalse(manager.getIsActive());
        assertNull(event.getManager());
        assertEquals(2L, event.getOriginalManagerId());
        verify(events, times(1)).lockManagedEvents(2L);
    }
}
