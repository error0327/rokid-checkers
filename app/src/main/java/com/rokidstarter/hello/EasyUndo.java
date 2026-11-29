package com.rokidstarter.hello;

import java.util.ArrayDeque;
import java.util.List;

final class EasyUndo {
    static final int LIMIT = 3;
    private final ArrayDeque<Checkers.Position> history = new ArrayDeque<>();
    private int remaining;

    EasyUndo(int remaining) {
        this.remaining = Math.max(0, Math.min(LIMIT, remaining));
    }

    void remember(Checkers.Position start) {
        if (remaining == 0 || !start.humanTurn || start.forcedSquare >= 0) {
            return;
        }
        if (history.size() == remaining) {
            history.removeFirst();
        }
        history.addLast(start);
    }

    Checkers.Position takeBack() {
        if (!available()) {
            return null;
        }
        remaining--;
        return history.removeLast();
    }

    boolean available() {
        return remaining > 0 && !history.isEmpty();
    }

    int remaining() {
        return remaining;
    }

    List<Checkers.Position> snapshots() {
        return List.copyOf(history);
    }
}
