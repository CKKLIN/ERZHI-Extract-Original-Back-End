package com.example.erzhiextractoriginalbackend.model.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;

@Data
public class WeixinUpdateProfileRequest {
    @NotBlank(message = "openid is required")
    private String openid;
    private String nickname;
    private String avatarUrl;
}
