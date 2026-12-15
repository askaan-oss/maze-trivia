package com.mazetrivia.dto;

/**
 * Mục xếp hạng trên Bục nhận giải (CHỈ DÀNH CHO NGƯỜI ĐÃ THOÁT - ESCAPED).
 */
public class PodiumEntryDto {
    private int rank;
    private String mssv;
    private String name;
    private long timeMs;
    private int lives;

    public PodiumEntryDto() {
    }

    public PodiumEntryDto(int rank, String mssv, String name, long timeMs, int lives) {
        this.rank = rank;
        this.mssv = mssv;
        this.name = name;
        this.timeMs = timeMs;
        this.lives = lives;
    }

    public int getRank() {
        return rank;
    }

    public void setRank(int rank) {
        this.rank = rank;
    }

    public String getMssv() {
        return mssv;
    }

    public void setMssv(String mssv) {
        this.mssv = mssv;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getTimeMs() {
        return timeMs;
    }

    public void setTimeMs(long timeMs) {
        this.timeMs = timeMs;
    }

    public int getLives() {
        return lives;
    }

    public void setLives(int lives) {
        this.lives = lives;
    }
}
