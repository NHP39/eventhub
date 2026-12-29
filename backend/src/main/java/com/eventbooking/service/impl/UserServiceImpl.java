package com.eventbooking.service.impl;

import com.eventbooking.dto.request.OrganizerRequest;
import com.eventbooking.dto.request.UpdateProfileRequest;
import com.eventbooking.dto.response.OrganizerRegistrationResponse;
import com.eventbooking.dto.response.PageResponse;
import com.eventbooking.dto.response.UserResponse;
import com.eventbooking.entity.OrganizerRegistration;
import com.eventbooking.entity.User;
import com.eventbooking.entity.enums.OrganizerRequestStatus;
import com.eventbooking.entity.enums.UserRole;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.UserMapper;
import com.eventbooking.repository.OrganizerRegistrationRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.service.UserService;
import com.eventbooking.service.AccountInput;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * Dịch vụ xử lý Người dùng: Hồ sơ cá nhân, Luồng đăng ký nâng cấp Nhà tổ chức (Manager) và kiểm duyệt của Admin.
 */
@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final OrganizerRegistrationRepository organizerRegistrationRepository;
    private final UserMapper userMapper;
    private final EventRepository eventRepository;

    public UserServiceImpl(UserRepository userRepository,
                          OrganizerRegistrationRepository organizerRegistrationRepository,
                          UserMapper userMapper, EventRepository eventRepository) {
        this.userRepository = userRepository;
        this.organizerRegistrationRepository = organizerRegistrationRepository;
        this.userMapper = userMapper;
        this.eventRepository = eventRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(Long userId) {
        User user = findUserById(userId);
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = lockUser(userId);
        if (request.getFullName() != null) user.setFullName(AccountInput.name(request.getFullName()));
        if (request.getPhone() != null) user.setPhone(AccountInput.phone(request.getPhone()));
        if (request.getAvatarUrl() != null) user.setAvatarUrl(request.getAvatarUrl());
        user = userRepository.save(user);
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> getAllUsers(int page, int size) {
        Page<User> usersPage = userRepository.findAll(
                PageRequest.of(page, size, Sort.by("createdAt").descending()));
        return PageResponse.<UserResponse>builder()
                .content(usersPage.getContent().stream().map(userMapper::toResponse).toList())
                .page(usersPage.getNumber())
                .size(usersPage.getSize())
                .totalElements(usersPage.getTotalElements())
                .totalPages(usersPage.getTotalPages())
                .last(usersPage.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        return userMapper.toResponse(findUserById(id));
    }

    @Override
    @Transactional
    public UserResponse changeUserRole(Long id, UserRole role) {
        int activeAdmins = userRepository.lockActiveUsersByRole(UserRole.ADMIN).size();
        User user = lockUser(id);
        if (user.getRole() == role) return userMapper.toResponse(user);
        if (role != UserRole.USER && (!user.isEmailVerified() || !user.getIsActive())) {
            throw new BadRequestException("Chỉ có thể cấp quyền quản lý cho tài khoản đang hoạt động và đã xác thực");
        }
        if (role != UserRole.ADMIN) protectLastAdmin(user, activeAdmins);
        if (user.getRole() == UserRole.MANAGER && role != UserRole.MANAGER) transferEvents(user);
        user.setRole(role);
        user = userRepository.save(user);
        return userMapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponse toggleUserStatus(Long id, boolean active) {
        return userMapper.toResponse(updateUserStatus(id, active));
    }

    @Override
    @Transactional
    public void deleteUser(Long id) {
        updateUserStatus(id, false);
    }

    private User updateUserStatus(Long id, boolean active) {
        int activeAdmins = userRepository.lockActiveUsersByRole(UserRole.ADMIN).size();
        User user = lockUser(id);
        if (active == user.getIsActive()) return user;
        if (!active) {
            protectLastAdmin(user, activeAdmins);
            user.setOtpCode(null);
            user.setOtpExpiry(null);
            user.setOtpPurpose(null);
            if (user.getRole() == UserRole.MANAGER) transferEvents(user);
        }
        user.setIsActive(active);
        return userRepository.save(user);
    }

    private void protectLastAdmin(User user, int activeAdmins) {
        if (user.getRole() == UserRole.ADMIN && user.getIsActive() && activeAdmins <= 1) {
            throw new BadRequestException("Hệ thống phải còn ít nhất một quản trị viên hoạt động");
        }
    }

    private void transferEvents(User manager) {
        for (var event : eventRepository.lockManagedEvents(manager.getId())) {
            if (event.getOriginalManagerId() == null) event.setOriginalManagerId(manager.getId());
            event.setManager(null);
        }
    }

    // ── Organizer Registration ──────────────────────────────

    @Override
    @Transactional
    public Map<String, String> registerOrganizer(Long userId, OrganizerRequest request) {
        User user = lockUser(userId);

        if (user.getRole() == UserRole.MANAGER || user.getRole() == UserRole.ADMIN) {
            throw new BadRequestException("Bạn đã có quyền tổ chức sự kiện");
        }

        // Validate profile is complete before registration
        if (user.getFullName() == null || user.getFullName().isBlank()) {
            throw new BadRequestException("Vui lòng cập nhật Họ và tên trong Hồ sơ cá nhân trước khi đăng ký Ban tổ chức.");
        }
        if (AccountInput.phone(user.getPhone()) == null) {
            throw new BadRequestException("Vui lòng cập nhật Số điện thoại trong Hồ sơ cá nhân trước khi đăng ký Ban tổ chức.");
        }

        // Check if there's already a pending request
        if (organizerRegistrationRepository.existsByUserIdAndStatus(userId, OrganizerRequestStatus.PENDING)) {
            throw new BadRequestException("Bạn đã có yêu cầu đang chờ duyệt. Vui lòng chờ Admin xử lý.");
        }

        OrganizerRegistration registration = OrganizerRegistration.builder()
                .user(user)
                .organizationName(request.getOrganizationName().strip())
                .description(request.getDescription())
                .phone(AccountInput.phone(request.getPhone()))
                .status(OrganizerRequestStatus.PENDING)
                .build();

        organizerRegistrationRepository.save(registration);

        return Map.of("message", "Yêu cầu đăng ký Ban tổ chức đã được gửi. Vui lòng chờ Admin duyệt.");
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerRegistrationResponse getOrganizerStatus(Long userId) {
        OrganizerRegistration reg = organizerRegistrationRepository
                .findByUserIdAndStatus(userId, OrganizerRequestStatus.PENDING)
                .orElse(null);
        if (reg == null) {
            return null;
        }
        return toOrganizerResponse(reg);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrganizerRegistrationResponse> getOrganizerRequests(int page, int size, String status) {
        Page<OrganizerRegistration> regsPage;
        PageRequest pageRequest = PageRequest.of(page, size);

        if (status != null && !status.isEmpty()) {
            OrganizerRequestStatus reqStatus = OrganizerRequestStatus.valueOf(status.toUpperCase());
            regsPage = organizerRegistrationRepository.findByStatusOrderByCreatedAtDesc(reqStatus, pageRequest);
        } else {
            regsPage = organizerRegistrationRepository.findAllByOrderByCreatedAtDesc(pageRequest);
        }

        return PageResponse.<OrganizerRegistrationResponse>builder()
                .content(regsPage.getContent().stream().map(this::toOrganizerResponse).collect(Collectors.toList()))
                .page(regsPage.getNumber())
                .size(regsPage.getSize())
                .totalElements(regsPage.getTotalElements())
                .totalPages(regsPage.getTotalPages())
                .last(regsPage.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> getPendingOrganizerCount() {
        long count = organizerRegistrationRepository.countByStatus(OrganizerRequestStatus.PENDING);
        return Map.of("count", count);
    }

    @Override
    @Transactional
    public Map<String, String> approveOrganizer(Long requestId) {
        OrganizerRegistration reg = organizerRegistrationRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("OrganizerRegistration", "id", requestId));

        if (reg.getStatus() != OrganizerRequestStatus.PENDING) {
            throw new BadRequestException("Yêu cầu này đã được xử lý trước đó");
        }

        User user = lockUser(reg.getUser().getId());
        if (!user.getIsActive() || !user.isEmailVerified() || user.getRole() != UserRole.USER) {
            throw new BadRequestException("Tài khoản hiện không đủ điều kiện duyệt làm Ban tổ chức");
        }
        reg.setStatus(OrganizerRequestStatus.APPROVED);
        organizerRegistrationRepository.save(reg);
        user.setRole(UserRole.MANAGER);
        userRepository.save(user);

        return Map.of("message", "Đã duyệt yêu cầu. Người dùng " + user.getFullName() + " đã được nâng cấp thành Ban tổ chức.");
    }

    @Override
    @Transactional
    public Map<String, String> rejectOrganizer(Long requestId, String note) {
        OrganizerRegistration reg = organizerRegistrationRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("OrganizerRegistration", "id", requestId));

        if (reg.getStatus() != OrganizerRequestStatus.PENDING) {
            throw new BadRequestException("Yêu cầu này đã được xử lý trước đó");
        }

        reg.setStatus(OrganizerRequestStatus.REJECTED);
        reg.setAdminNote(note);
        organizerRegistrationRepository.save(reg);

        return Map.of("message", "Đã từ chối yêu cầu đăng ký Ban tổ chức.");
    }

    private User findUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", id));
    }

    private User lockUser(Long id) {
        return userRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", id));
    }

    private OrganizerRegistrationResponse toOrganizerResponse(OrganizerRegistration reg) {
        return OrganizerRegistrationResponse.builder()
                .id(reg.getId())
                .userId(reg.getUser().getId())
                .userFullName(reg.getUser().getFullName())
                .userEmail(reg.getUser().getEmail())
                .organizationName(reg.getOrganizationName())
                .description(reg.getDescription())
                .phone(reg.getPhone())
                .status(reg.getStatus().name())
                .adminNote(reg.getAdminNote())
                .createdAt(reg.getCreatedAt())
                .build();
    }
}
