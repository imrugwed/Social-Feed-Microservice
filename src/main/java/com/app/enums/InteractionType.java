package com.app.enums;

public enum InteractionType {
    BOT_REPLY(1),
    HUMAN_LIKE(20),
    HUMAN_COMMENT(50);

    private final int score;

    InteractionType(int score) {
        this.score = score;
    }

    public int getScore() {
        return score;
    }
}