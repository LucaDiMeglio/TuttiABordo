package com.example.tuttiabordo.domain;

/**
 * Stato di avanzamento di una fermata lungo una corsa in esecuzione.
 */
public enum StopProgressStatus {
    /** Fermata già superata dal mezzo. */
    PASSED,
    /** Prossima fermata in avvicinamento. */
    NEXT,
    /** Fermata successiva non ancora raggiunta. */
    UPCOMING
}
