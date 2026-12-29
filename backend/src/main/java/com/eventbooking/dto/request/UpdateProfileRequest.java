package com.eventbooking.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateProfileRequest {

    private String fullName;

    private String phone;

    @Size(max = 255, message = "URL ảnh đại diện tối đa 255 ký tự")
    private String avatarUrl;
}
