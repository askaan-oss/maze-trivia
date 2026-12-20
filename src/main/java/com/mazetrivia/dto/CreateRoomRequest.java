package com.mazetrivia.dto;

public class CreateRoomRequest {
    private int durationSec = 420;
    private int minGuards = 9;
    private int totalGuards = 24;
    private int mapSize = 51;
    private int maxLives = 5;

    public CreateRoomRequest() {
    }

    public CreateRoomRequest(int durationSec, int minGuards, int totalGuards, int mapSize) {
        this.durationSec = durationSec;
        this.minGuards = minGuards;
        this.totalGuards = totalGuards;
        this.mapSize = mapSize;
    }

    public int getDurationSec() {
        return durationSec;
    }

    public void setDurationSec(int durationSec) {
        this.durationSec = durationSec;
    }

    public int getMinGuards() {
        return minGuards;
    }

    public void setMinGuards(int minGuards) {
        this.minGuards = minGuards;
    }

    public int getTotalGuards() {
        return totalGuards;
    }

    public void setTotalGuards(int totalGuards) {
        this.totalGuards = totalGuards;
    }

    public int getMapSize() {
        return mapSize;
    }

    public void setMapSize(int mapSize) {
        this.mapSize = mapSize;
    }

    public int getMaxLives() {
        return maxLives;
    }

    public void setMaxLives(int maxLives) {
        this.maxLives = maxLives;
    }
}
