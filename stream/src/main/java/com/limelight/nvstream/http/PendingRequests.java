package com.limelight.nvstream.http;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import okhttp3.Call;
import okhttp3.EventListener;

/** Scoped to one NvHTTP and shared by its derived clients, including calls reading a body. */
final class PendingRequests extends EventListener {
    private final Set<Call> running = new HashSet<>();
    private boolean cancelled;

    @Override public synchronized void callStart(Call call) {
        // OkHttp calls this before opening a socket. A late request must never go on the wire.
        if (cancelled) call.cancel();
        else running.add(call);
    }

    @Override public synchronized void callEnd(Call call) {
        running.remove(call);
    }

    @Override public void callFailed(Call call, IOException error) {
        callEnd(call);
    }

    synchronized void cancel() {
        if (cancelled) return;
        cancelled = true;
        if (running.isEmpty()) return;
        Call[] pending = running.toArray(new Call[0]);
        running.clear();
        // Socket close may block. The caller can be the UI thread.
        new Thread(() -> {
            for (Call call : pending) call.cancel();
        }, "CancelNvHTTP").start();
    }
}
