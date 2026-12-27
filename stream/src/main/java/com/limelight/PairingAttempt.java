package com.limelight;

import java.util.concurrent.ConcurrentHashMap;

/** One owner per computer until the previous worker has actually stopped. */
final class PairingAttempt {
    private static final ConcurrentHashMap<String, PairingAttempt> owners = new ConcurrentHashMap<>();
    private final String host;
    private boolean cancelled;
    private Runnable abort;

    private PairingAttempt(String host) {
        this.host = host;
    }

    static PairingAttempt begin(String host) {
        if (host == null || host.isEmpty()) return null;
        PairingAttempt attempt = new PairingAttempt(host);
        return owners.putIfAbsent(host, attempt) == null ? attempt : null;
    }

    synchronized boolean attach(Runnable abort) {
        if (!active()) return false;
        this.abort = abort;
        return true;
    }

    synchronized boolean active() {
        return !cancelled && owners.get(host) == this;
    }

    synchronized void cancel() {
        if (!active()) return;
        cancelled = true;
        if (abort != null) abort.run();
        abort = null;
    }

    synchronized void release() {
        abort = null;
        owners.remove(host, this);
    }
}
