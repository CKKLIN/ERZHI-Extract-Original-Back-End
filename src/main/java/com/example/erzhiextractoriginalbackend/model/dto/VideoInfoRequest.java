package com.example.erzhiextractoriginalbackend.model.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;

@Data
public class VideoInfoRequest {
    @NotBlank(message = "url is required")
    private String url;
    private String openid;
}
