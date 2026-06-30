package com.example.erzhiextractoriginalbackend.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VideoInfoResponse {
    private String title;
    private String url;
    private String description;
    private String poster;
    private Integer duration;
    private Integer width;
    private Integer height;
    private DownloadLinks downloadLinks;
    private String platform;
    private String postType;
    private Author author;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Author {
        private String name;
        private String avatar;
    }
}
