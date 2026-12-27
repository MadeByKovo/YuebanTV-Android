package com.limelight;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.LimelightCryptoProvider;
import com.limelight.nvstream.http.NvHTTP;
import java.io.IOException;
import java.lang.reflect.Field;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairingCancellation264Test {
    @Test public void repeatedCancelDoesNotAdmitOverlappingAttemptsOrLateResults() {
        PairingAttempt first = PairingAttempt.begin("desktop-a");
        AtomicInteger calls = new AtomicInteger();
        assertTrue(first.attach(calls::incrementAndGet));
        assertTrue(first.active());
        first.cancel();
        first.cancel();
        assertFalse(first.active());
        assertEquals(1, calls.get());
        assertNull(PairingAttempt.begin("desktop-a"));
        PairingAttempt other = PairingAttempt.begin("desktop-b");
        assertTrue(other.active());
        other.release();
        first.release();
        PairingAttempt retry = PairingAttempt.begin("desktop-a");
        first.release();
        assertTrue(retry.active());
        assertFalse(first.active());
        retry.release();
    }

    @Test public void exitDuringSetupCannotAttachOrPublish() {
        PairingAttempt early = PairingAttempt.begin("desktop-c");
        early.cancel();
        assertFalse(early.attach(() -> fail("already cancelled")));
        assertFalse(early.active());
        early.release();
    }

    @Test public void completedAttemptIsNotAbortedOnTeardown() {
        PairingAttempt complete = PairingAttempt.begin("desktop-d");
        assertTrue(complete.attach(() -> fail("success must not be cancelled")));
        complete.release();
        complete.cancel();
        assertFalse(complete.active());
    }

    private static NvHTTP instance() throws Exception {
        return new NvHTTP(new ComputerDetails.AddressTuple("127.0.0.1", 47989), 47984, "fixture", null,
                new LimelightCryptoProvider() {
                    public X509Certificate getClientCertificate() { return null; }
                    public PrivateKey getClientPrivateKey() { return null; }
                    public byte[] getPemEncodedClientCertificate() { return null; }
                    public String encodeBase64String(byte[] bytes) { return null; }
                });
    }

    private static OkHttpClient client(NvHTTP http, String field) throws Exception {
        Field f = NvHTTP.class.getDeclaredField(field);
        f.setAccessible(true);
        return (OkHttpClient) f.get(http);
    }

    @Test public void pinWaitAndFutureRequestsCancelledOnlyOnOwnedClients() throws Exception {
        NvHTTP http = instance(), other = instance();
        CountDownLatch entered = new CountDownLatch(1);
        Request req = new Request.Builder().url("http://127.0.0.1/fixture").build();
        // Application interceptors end every call locally, before any socket or DNS work.
        OkHttpClient waiting = client(http, "httpClientLongConnectNoReadTimeout").newBuilder()
                .addInterceptor(chain -> {
                    entered.countDown();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (!chain.call().isCanceled() && System.nanoTime() < deadline) {
                        try { Thread.sleep(5); } catch (InterruptedException e) { throw new IOException(e); }
                    }
                    throw new IOException("fixture");
                }).build();
        Call call = waiting.newCall(req);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> stopped = worker.submit(() -> {
                try (Response ignored = call.execute()) { return false; }
                catch (IOException e) { return call.isCanceled(); }
            });
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            http.cancelPendingRequests();
            assertTrue(stopped.get(3, TimeUnit.SECONDS));
            for (String field : new String[]{"httpClientLongConnectTimeout",
                    "httpClientShortConnectTimeout", "httpClientLongConnectNoReadTimeout"}) {
                for (NvHTTP owner : new NvHTTP[]{http, other}) {
                    Call next = client(owner, field).newBuilder().addInterceptor(chain -> {
                        throw new IOException("no network");
                    }).build().newCall(req);
                    try (Response ignored = next.execute()) { fail(); }
                    catch (IOException expected) { assertEquals(owner == http, next.isCanceled()); }
                }
            }
        } finally {
            call.cancel();
            worker.shutdownNow();
        }
    }
}
