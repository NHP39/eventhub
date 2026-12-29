package com.eventbooking.service;

import com.eventbooking.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class AccountInput {
    private AccountInput() {}

    public static String email(String value) {
        String email = value.strip().toLowerCase(Locale.ROOT);
        if (email.length() > 100) throw new BadRequestException("Email tối đa 100 ký tự");
        return email;
    }

    public static String name(String value) {
        String name = value.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 100) {
            throw new BadRequestException("Họ tên phải từ 1 đến 100 ký tự");
        }
        return name;
    }

    public static String phone(String value) {
        if (value == null || value.isBlank()) return null;
        String phone = value.strip().replaceAll("[ .-]", "");
        if (phone.startsWith("+84")) phone = "0" + phone.substring(3);
        if (!phone.matches("0(?:[35789][0-9]{8}|2[0-9]{9})")) {
            throw new BadRequestException("Số điện thoại Việt Nam không hợp lệ");
        }
        return phone;
    }

    public static String newPassword(String value) {
        if (value.codePointCount(0, value.length()) < 8 || value.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("Mật khẩu phải có ít nhất 8 ký tự và tối đa 72 byte UTF-8");
        }
        return value;
    }
}
