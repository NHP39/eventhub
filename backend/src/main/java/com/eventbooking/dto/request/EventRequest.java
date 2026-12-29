package com.eventbooking.dto.request;

import com.eventbooking.entity.enums.EventCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class EventRequest {

    @NotNull(message = "Venue ID không được để trống")
    private Long venueId;

    @NotBlank(message = "Tên sự kiện không được để trống")
    @jakarta.validation.constraints.Size(max = 300, message = "Tên sự kiện tối đa 300 ký tự")
    private String title;

    private String description;
    @jakarta.validation.constraints.Size(max = 500, message = "Mô tả ngắn tối đa 500 ký tự")
    private String shortDescription;

    @NotNull(message = "Danh mục sự kiện không được để trống")
    private EventCategory category;

    @jakarta.validation.constraints.Size(max = 255)
    private String bannerUrl;
    @jakarta.validation.constraints.Size(max = 255)
    private String thumbnailUrl;
    @jakarta.validation.constraints.Size(max = 255)
    private String imageUrl;
    @jakarta.validation.constraints.Size(max = 255)
    private String mapUrl;

    @jakarta.validation.constraints.Size(max = 200)
    private String organizerName;
    private String organizerDescription;
    @jakarta.validation.constraints.Size(max = 255)
    private String organizerLogoUrl;
    private String eventAddress;

    @NotNull(message = "Thời gian bắt đầu không được để trống")
    private LocalDateTime startTime;

    @NotNull(message = "Thời gian kết thúc không được để trống")
    private LocalDateTime endTime;

    private LocalDateTime saleStartTime;
    private LocalDateTime saleEndTime;

    private Boolean isFeatured;
}
