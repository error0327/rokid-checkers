package com.rokidstarter.hello;

final class SwipeGate {
    private static final long QUIET_MILLIS = 250;
    private long lastEvent;
    private int lastDirection;

    boolean accept(int direction, long time) {
        boolean repeated = direction == lastDirection && time - lastEvent < QUIET_MILLIS;
        lastDirection = direction;
        lastEvent = time;
        return !repeated;
    }
}
