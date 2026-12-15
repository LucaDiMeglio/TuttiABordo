package com.example.tuttiabordo.model;

/**
 * Livello di affollamento di una corsa. Il punteggio numerico permette di calcolare medie
 * sui report storici.
 */
public enum CrowdingLevel {
    LOW(1),
    MEDIUM(2),
    HIGH(3);

    private final int score;

    CrowdingLevel(int score) {
        this.score = score;
    }

    public int getScore() {
        return score;
    }
}
