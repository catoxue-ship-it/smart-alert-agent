package com.alertagent.model;

import jakarta.validation.constraints.NotBlank;

public record AlertRequest(
        @NotBlank(message = "告警原文不能为空")
        String rawAlert
) {
}
