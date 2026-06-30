package com.example.erzhiextractoriginalbackend.model.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;

@Data
public class WeixinLoginRequest {
    @NotBlank(message = "code is required")
    private String code;
}
