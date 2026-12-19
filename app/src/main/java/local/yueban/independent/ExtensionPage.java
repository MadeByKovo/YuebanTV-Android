package local.yueban.independent;

import android.widget.FrameLayout;

/** Visibility includes ancestors, window visibility and the owning HomeActivity.
 * No app-level listener or timer is registered. The view holds its own lease. */
final class ExtensionPage<T> extends FrameLayout {
    private final HomeActivity owner;
    private final PageExtensions.Definition<T> definition;
    private PageExtensions.Lease<T> lease;
    private boolean visible, attempted;

    ExtensionPage(HomeActivity owner, PageExtensions.Definition<T> definition) {
        super(owner);
        this.owner = owner;
        this.definition = definition;
    }

    T resource() { return lease == null ? null : lease.value(); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        owner.trackExtensionPage(this, true);
        update();
    }

    @Override public void onVisibilityAggregated(boolean showing) {
        super.onVisibilityAggregated(showing);
        visible = showing;
        if (owner != null) update();
    }

    @Override protected void onDetachedFromWindow() {
        visible = false;
        owner.trackExtensionPage(this, false);
        release();
        super.onDetachedFromWindow();
    }

    void update() {
        if (!visible || !isAttachedToWindow() || !owner.extensionForeground()
                || owner.isFinishing() || owner.isDestroyed()) {
            release();
            return;
        }
        if (attempted) return;
        attempted = true;
        PageExtensions.Lease<T> acquired = FeatureRuntime.get(owner).extensions().acquire(definition);
        // Opening an integration may itself hide or detach this view.
        if (attempted) lease = acquired;
        else if (acquired != null) acquired.close();
    }

    private void release() {
        attempted = false;
        PageExtensions.Lease<T> old = lease;
        lease = null;
        if (old != null) old.close();
    }
}
