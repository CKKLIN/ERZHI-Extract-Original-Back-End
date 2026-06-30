package com.example.erzhiextractoriginalbackend.model.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Data
public class MovieSearchRequest {
    @NotBlank(message = "query is required")
    @Size(min = 1, max = 100, message = "query must be 1-100 characters")
    private String query;
}
