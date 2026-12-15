package com.mazetrivia.dto;

import java.util.List;

/**
 * Gói tin TRIVIA gửi xuống Client.
 * TUYỆT ĐỐI KHÔNG CHỨA correctOption theo PROJECT_CONTEXT.md và CONTRACT.md.
 */
public class TriviaPromptDto {
    private String t = "TRIVIA";
    private String guardId;
    private String q;
    private List<String> opts;

    public TriviaPromptDto() {
    }

    public TriviaPromptDto(String guardId, String q, List<String> opts) {
        this.guardId = guardId;
        this.q = q;
        this.opts = opts;
    }

    public String getT() {
        return t;
    }

    public String getGuardId() {
        return guardId;
    }

    public void setGuardId(String guardId) {
        this.guardId = guardId;
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public List<String> getOpts() {
        return opts;
    }

    public void setOpts(List<String> opts) {
        this.opts = opts;
    }
}
