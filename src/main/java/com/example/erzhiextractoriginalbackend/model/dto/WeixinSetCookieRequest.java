package com.example.erzhiextractoriginalbackend.model.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;

@Data
public class WeixinSetCookieRequest {
    @NotBlank(message = "cookie is required")
    private String cookie;
}
