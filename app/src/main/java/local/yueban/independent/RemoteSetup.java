package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.View;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import local.yueban.independent.PhoneSetupConfig.InputError;

/** One paired remote request. The HTTP worker waits for focus on the intended HDMI route,
 * since Android can silently drop a background launch or put it on another display. */
final class RemoteSetup {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String REQUEST = "ordinary.setup.request";
    private static final String OUTPUT = "ordinary.setup.hdmi";
    private static final String SCREEN = "ordinary.setup.screen";
    private static final String CHANGED = "HDMI 输出已变化，请确认连接后重试";
    private static RemoteSetup pending; // main thread only

    private final String id = UUID.randomUUID().toString();
    private final CompletableFuture<Void> result = new CompletableFuture<>();
    private final BooleanSupplier current;
    private PhonePairActivity opening, previous;
    private boolean coverCancelled;

    private RemoteSetup(BooleanSupplier current) { this.current = current; }

    static void open(Context app, String mode, BooleanSupplier current) throws InputError {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new InputError("请从手机遥控打开");
        RemoteSetup request = new RemoteSetup(current);
        MAIN.post(() -> request.launch(app, mode, Display.INVALID_DISPLAY, Display.INVALID_DISPLAY));
        try {
            request.result.get(4, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof SecurityException) throw (SecurityException) failed.getCause();
            throw (InputError) failed.getCause();
        } catch (InterruptedException | TimeoutException busy) {
            if (busy instanceof InterruptedException) Thread.currentThread().interrupt();
            request.result.cancel(false);
            throw new InputError("未能确认 HDMI 页面，请先在主机上打开悦伴再试");
        } finally {
            MAIN.post(() -> {
                if (pending == request) pending = null;
                if (request.opening != null && request.result.isCancelled()) request.opening.finish();
            });
        }
    }

    // An in-process cover tap uses the same focus acknowledgement as the
    // paired remote. No HTTP request, credential, or wait on the UI thread.
    static Runnable openCover(Context app, String mode, int sink, int display,
                              BooleanSupplier current, Consumer<String> reply) {
        RemoteSetup request = new RemoteSetup(current);
        Runnable timeout = () -> request.result.completeExceptionally(
                new InputError("未能确认电视页面，请重试"));
        Runnable cancel = () -> {
            request.coverCancelled = true;
            MAIN.removeCallbacks(timeout);
            if (pending == request) pending = null;
            if (request.result.cancel(false) && request.opening != null) request.opening.finish();
        };
        request.result.whenComplete((ignored, failure) -> MAIN.post(() -> {
            MAIN.removeCallbacks(timeout);
            if (pending == request) pending = null;
            if (failure != null && request.opening != null && !request.opening.isFinishing())
                request.opening.finish();
            if (request.coverCancelled) return;
            String error = failure instanceof InputError ? failure.getMessage()
                    : failure != null || !current.getAsBoolean() ? CHANGED : null;
            reply.accept(error);
        }));
        MAIN.postDelayed(timeout, 4000);
        if (!"setup-wizard".equals(mode) && !"system-check".equals(mode))
            request.result.completeExceptionally(new InputError("未知设置入口"));
        else request.launch(app, mode, sink, display);
        return cancel;
    }

    private boolean validSession(Context app) throws InputError {
        if (!current.getAsBoolean()) {
            result.completeExceptionally(new SecurityException());
            return false;
        }
        PhoneSetupConfig.requireUnlocked(app);
        return true;
    }

    static Display output(Context app) throws InputError {
        DisplayRoute route=DisplayRoute.read(app);
        if(route.ambiguous())throw new InputError("检测到多个有线外屏或显示信息不完整，请只保留目标 HDMI 连接");
        Display wired=route.mirror();
        if (wired == null) throw new InputError("未检测到 HDMI，请先连接电视或显示器");
        return wired;
    }

    static int screen(Context app, Display wired) throws InputError {
        return screen(app,wired,Display.INVALID_DISPLAY);
    }
    private static int screen(Context app, Display wired,int acceptedLocal) throws InputError {
        int id = wired.getDisplayId();
        DisplayRoute route=DisplayRoute.read(app);
        if (!wired.isValid() || route.id()!=id || route.mirror()==null) throw new InputError(CHANGED);
        if (CoverHost.tvHome(id) != null)
            throw new InputError("当前为仅展示模式，请先切换到 HDMI 镜像或独立桌面");
        // One UI keeps the physical HDMI sink connected while its logical display is OFF.
        if (CoverSession.active()) {
            if(CoverSession.controlsOutput(id))return SamsungCoverInput.SOURCE;
            throw new InputError(CHANGED);
        }
        if (wired.getState() == Display.STATE_OFF) return mirrorSource(route);
        if (wired.getState() != Display.STATE_ON) throw new InputError("HDMI 尚未就绪，请稍后重试");
        if (PhoneRemoteInput.televisionActivity(id, false) != null) return id;
        if (!app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS))
            return mirrorSource(route);
        // A mirrored display may stay ON. Require a verified local launcher
        // outside the legacy adapter. Denial alone never redirects to a phone.
        Activity local=PhoneRemoteInput.hdmiOwner();
        boolean visibleHome=local instanceof HomeActivity && local.hasWindowFocus() && route.local(ScreenRoute.target(local))
                && local==PhoneRemoteInput.televisionActivity(ScreenRoute.target(local),false);
        boolean rechecking=acceptedLocal>=0 && route.local(acceptedLocal);
        if (Build.VERSION.SDK_INT >= 30 && (visibleHome || rechecking)
                && HdmiDiagnostics.wired(wired) && PhoneRemoteInput.televisionActivity(id, true) == null) {
            ActivityManager manager = app.getSystemService(ActivityManager.class);
            if (manager != null && !manager.isActivityStartAllowedOnDisplay(app, id,
                    new Intent(app, PhonePairActivity.class)) && !manager.isActivityStartAllowedOnDisplay(app, id,
                    new Intent(app, HomeActivity.class))) return rechecking?acceptedLocal:mirrorSource(route);
        }
        return id;
    }

    private static int mirrorSource(DisplayRoute route)throws InputError{
        Activity owner=PhoneRemoteInput.hdmiOwner();
        if(owner!=null && !(owner instanceof CoverRemoteActivity)){
            int local=ScreenRoute.target(owner);
            if(route.local(local) && owner==PhoneRemoteInput.televisionActivity(local,false))return local;
        }
        if(route.local(Display.DEFAULT_DISPLAY))return Display.DEFAULT_DISPLAY;
        throw new InputError("未确认 HDMI 镜像来源，请先在当前屏幕打开悦伴");
    }

    private void launch(Context app, String mode, int coverSink, int coverDisplay) {
        if (result.isDone()) return;
        try {
            if (!validSession(app)) return;
            if (pending != null && !pending.result.isDone()) throw new InputError("正在打开 HDMI 页面，请稍候");
            Display wired = output(app);
            int target = screen(app, wired);
            boolean cover = coverSink != Display.INVALID_DISPLAY;
            if (cover && (coverSink < 0 || wired.getDisplayId() != coverSink || target != coverDisplay
                    || !(target == coverSink ? CoverHost.independent(DisplayRoute.read(app), coverSink)
                    : target == SamsungCoverInput.SOURCE && CoverSession.controlsOutput(coverSink))))
                throw new InputError(CHANGED);
            Activity owner = PhoneRemoteInput.televisionActivity(target, false);
            if (owner instanceof PhonePairActivity && ((PhonePairActivity) owner).setup != null) {
                boolean same = mode.equals(owner.getIntent().getStringExtra(OrdinarySetup.MODE))
                        || ("setup-wizard".equals(mode) && owner.getIntent().getBooleanExtra("welcome",false));
                if (same && owner.hasWindowFocus()) {
                    result.complete(null);
                    return;
                }
                if (owner.getIntent().hasExtra(OUTPUT)) previous = (PhonePairActivity) owner;
            }
            Intent intent = new Intent(app, PhonePairActivity.class).putExtra(OrdinarySetup.MODE, mode)
                    .putExtra(REQUEST, id).putExtra(OUTPUT, wired.getDisplayId()).putExtra(SCREEN, target);
            Context launcher = owner != null ? owner : PhoneRemoteAccessibility.connected;
            if (launcher == null && cover) launcher = PhoneRemoteInput.televisionActivity(target, true);
            if (launcher == null && target != Display.DEFAULT_DISPLAY) launcher = PhoneRemoteInput.hdmiOwner();
            if (launcher == null) throw new InputError("请先打开悦伴，或在主机上开启悦伴手机遥控辅助功能");
            if (target != Display.DEFAULT_DISPLAY && Build.VERSION.SDK_INT >= 29 &&
                    !app.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(launcher, target, intent))
                throw new InputError("无法在独立 HDMI 屏幕打开设置，请在主机上确认显示模式");
            if ("setup-wizard".equals(mode)) SetupReturn.resumeRequested(intent, target);
            Bundle options = ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle();
            pending = this;
            if (owner instanceof HomeActivity) {
                ((HomeActivity) owner).openSetup(intent, options);
            } else {
                if (owner != null) AmbientControlGlass.child(owner, intent);
                else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
                if (target == Display.DEFAULT_DISPLAY) intent.putExtra(PhonePairActivity.MIRRORED, true);
                launcher.startActivity(intent, options);
            }
        } catch (InputError invalid) {
            result.completeExceptionally(invalid);
        } catch (RuntimeException denied) {
            // An Android launch denial is not an invalid pairing.
            result.completeExceptionally(new InputError("无法在 HDMI 上打开，请先在主机上打开悦伴再试"));
        }
    }

    /** Android may replay the launch Intent after recreation. Record only a completed
     * launch, not an in-flight request, controller credential or permission grant. */
    static void save(PhonePairActivity host, Bundle saved) {
        Intent intent = host.getIntent();
        if (host.acceptedSetupRequest == null || intent.hasExtra(REQUEST)) return;
        saved.putString(REQUEST, host.acceptedSetupRequest);
        saved.putString(OrdinarySetup.MODE, intent.getStringExtra(OrdinarySetup.MODE));
        saved.putInt(OUTPUT, intent.getIntExtra(OUTPUT, Display.INVALID_DISPLAY));
        saved.putInt(SCREEN, intent.getIntExtra(SCREEN, Display.INVALID_DISPLAY));
    }

    static void restore(PhonePairActivity host, Bundle saved) {
        if (saved == null || !saved.containsKey(REQUEST)) return;
        Intent intent = host.getIntent();
        String accepted = saved.getString(REQUEST);
        String mode = saved.getString(OrdinarySetup.MODE);
        if (accepted == null || mode == null || !mode.equals(intent.getStringExtra(OrdinarySetup.MODE))
                || (intent.hasExtra(REQUEST) && !accepted.equals(intent.getStringExtra(REQUEST)))
                || (pending != null && accepted.equals(pending.id) && !pending.result.isDone())
                || saved.getInt(OUTPUT) != intent.getIntExtra(OUTPUT, Display.INVALID_DISPLAY)
                || saved.getInt(SCREEN) != intent.getIntExtra(SCREEN, Display.INVALID_DISPLAY)) return;
        host.acceptedSetupRequest = accepted;
        intent.removeExtra(REQUEST);
    }

    /** Local settings, first run and QR invitations do not carry these extras. */
    static boolean accept(PhonePairActivity host, boolean focused) {
        Intent intent = host.getIntent();
        if (!intent.hasExtra(OUTPUT)) return !intent.hasExtra(REQUEST);
        String ticket = intent.getStringExtra(REQUEST);
        RemoteSetup request = pending != null && pending.id.equals(ticket) ? pending : null;
        try {
            if (ticket != null) {
                if (request == null || request.result.isDone()) return false;
                request.opening = host;
                if (!request.validSession(host)) return false;
            } else if (host.acceptedSetupRequest != null) PhoneSetupConfig.requireUnlocked(host);
            Display wired = output(host);
            int target = intent.getIntExtra(SCREEN, Display.INVALID_DISPLAY);
            if (wired.getDisplayId() != intent.getIntExtra(OUTPUT, Display.INVALID_DISPLAY)
                    || ScreenRoute.target(host) != target
                    || screen(host, wired, request!=null || host.acceptedSetupRequest!=null ? target : Display.INVALID_DISPLAY) != target)
                throw new InputError(CHANGED);
            if (focused) {
                View decor = host.getWindow().getDecorView();
                if (decor.getDisplay() == null || decor.getDisplay().getDisplayId() != target || !decor.isShown())
                    throw new InputError(CHANGED);
            }
            if (focused && request != null) {
                if (!request.result.complete(null)) return false;
                host.acceptedSetupRequest = ticket;
                intent.removeExtra(REQUEST);
                if (request.previous != null) request.previous.finish();
            }
            return true;
        } catch (InputError failure) {
            if (request != null) request.result.completeExceptionally(failure);
            return false;
        } catch (RuntimeException unavailable) {
            if (request != null) request.result.completeExceptionally(new InputError(CHANGED));
            return false;
        }
    }
}
