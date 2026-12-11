package com.MuslimMedia.ans.youtube;

public final class ABRepeatLoop {
    private static final long MINIMUM_RANGE_MS = 500;
    private static final long UNSET = -1;

    private long startMs = UNSET;
    private long endMs = UNSET;

    public void markStart(long positionMs) {
        startMs = Math.max(0, positionMs);
        endMs = UNSET;
    }

    public boolean markEnd(long positionMs) {
        if (startMs == UNSET || positionMs < startMs + MINIMUM_RANGE_MS) {
            return false;
        }
        endMs = positionMs;
        return true;
    }

    public boolean shouldRestart(long positionMs) {
        return isEnabled() && positionMs >= endMs;
    }

    public boolean isEnabled() {
        return startMs != UNSET && endMs != UNSET;
    }

    public long getStartMs() {
        return startMs;
    }

    public long getEndMs() {
        return endMs;
    }

    public void clear() {
        startMs = UNSET;
        endMs = UNSET;
    }
}
