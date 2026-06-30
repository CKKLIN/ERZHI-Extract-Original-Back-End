package com.example.erzhiextractoriginalbackend.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MovieSearchResponse {
    private String query;
    private int total;
    private List<SearchResult> results;
    private Map<String, Integer> counts;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class SearchResult {
        private String title;
        private String url;
        private String platform;
        private String thumbnail;
        private String duration;
        private String quality;
        private String source;
        private String author;
        private String description;
        private String viewCount;
    }
}
