package local.yueban.independent;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.graphics.drawable.Drawable;
import android.os.ParcelFileDescriptor;
import android.os.CancellationSignal;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Poster-only content space backed by the ordinary edition's existing local library and app IDs. */
final class PosterMediaSection implements AutoCloseable {
    // Release switch only. Never migrate or clear saved libraries and navigation while hidden.
    static final boolean ENABLED = false;
    static final String PAGE = "poster_media";
    static final int PICK_VIDEO = 91, PICK_FOLDER = 92;
    private static final String ALL = "all", RECENT = "recent", CONTINUE = "continue",
            FAVORITES = "favorites", APPS = "apps", SERIES = "series:";

    private final HomeActivity home;
    private final LocalVideoLibrary library;
    private final Bundle selectedCards;
    private String catalogWarning = "";
    private final ExecutorService catalogWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService artwork = Executors.newSingleThreadExecutor();
    private final Runnable redraw;
    private final Consumer<String> openPage, launchApp;
    private final Consumer<LocalVideoLibrary.Item> play;
    private final Consumer<String> rememberFocus;
    private final BiConsumer<View,String> controlStyle;
    private List<LocalVideoLibrary.Item> catalog = Collections.emptyList();
    private boolean loaded, importing;
    private String message = "";

    PosterMediaSection(HomeActivity home, Bundle selectedCards, Runnable redraw, Consumer<String> openPage,
                       Consumer<String> launchApp, Consumer<LocalVideoLibrary.Item> play,
                       Consumer<String> rememberFocus, BiConsumer<View,String> controlStyle) {
        this.home = home;
        this.selectedCards = selectedCards;
        this.redraw = redraw;
        this.openPage = openPage;
        this.launchApp = launchApp;
        this.play = play;
        this.rememberFocus = rememberFocus;
        this.controlStyle = controlStyle;
        library = new LocalVideoLibrary(home);
        refresh();
    }

    static boolean owns(String page) {
        return PAGE.equals(page) || page != null && page.startsWith(PAGE + ":");
    }

    void refresh() {
        catalogWorker.execute(() -> {
            LocalVideoLibrary.Catalog result = library.readCatalog();
            home.runOnUiThread(() -> finishRead(result, null));
        });
    }

    private void finishRead(LocalVideoLibrary.Catalog result, String notice) {
        if (home.isDestroyed()) return;
        loaded = true;
        if (result != null) {
            catalog = result.items;
            catalogWarning = result.warning;
        }
        if (notice != null) message = notice;
        redraw.run();
    }

    void render(LinearLayout body, List<List<View>> focusRows, String page, String savedFocus,
                List<AppCatalog.Entry> mediaApps) {
        AmbientStyle style = home.posterStyle();
        String filter = page.equals(PAGE) ? "" : page.substring(PAGE.length() + 1);
        LocalVideoLibrary.Item series = null;
        if (filter.startsWith(SERIES)) {
            for (LocalVideoLibrary.Item item : catalog) {
                if (filter.substring(SERIES.length()).equals(item.id)) series = item;
            }
        }
        List<LocalVideoLibrary.Item> recent = LocalVideoLibrary.recent(catalog);
        List<LocalVideoLibrary.Item> continuing = LocalVideoLibrary.continuing(recent);
        List<LocalVideoLibrary.Item> videos = catalog;
        String heading = "影音";
        switch (filter) {
            case ALL: heading = "本地影片"; break;
            case RECENT: heading = "最近播放"; videos = recent; break;
            case CONTINUE: heading = "继续观看"; videos = continuing; break;
            case FAVORITES: heading = "影音收藏"; videos = library.favorites(catalog); break;
            case APPS: heading = "影音应用"; videos = Collections.emptyList(); break;
            default:
                if (!filter.isEmpty()) {
                    heading = series == null ? "选集" : series.title;
                    videos = series == null ? Collections.emptyList() : series.episodes;
                }
        }

        LinearLayout header = new LinearLayout(home);
        header.setGravity(Gravity.CENTER_VERTICAL);
        boolean channel = style.channelVisible();
        header.addView(channel ? style.components.channelTitle(heading) : style.components.text(heading, AmbientTokens.SECTION,
                AmbientTokens.TITLE_WEIGHT, style.browseInk()), new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(header);
        boolean showSources = filter.isEmpty() || ALL.equals(filter) || APPS.equals(filter);
        if (showSources) {
            String label = catalog.isEmpty() && mediaApps.isEmpty() ? "添加配置" : "配置管理";
            TextView manage = button(header, label, "media:manage", this::sources, style);
            focusRows.add(Collections.singletonList(manage));
        }
        LinearLayout preview = new LinearLayout(home);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout info = new LinearLayout(home);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setOrientation(LinearLayout.VERTICAL);
        preview.addView(info, new LinearLayout.LayoutParams(0, -1, .9f));
        TextView title = style.components.text("", AmbientTokens.HERO_TITLE,
                AmbientTokens.TITLE_WEIGHT, style.browseInk());
        title.setMaxLines(2);
        info.addView(title);
        TextView detail = style.components.text("", AmbientTokens.CAPTION,
                AmbientTokens.NORMAL_WEIGHT, style.browseMuted());
        detail.setMaxLines(2);
        info.addView(detail);
        LinearLayout actions = new LinearLayout(home);
        if (channel) {
            title.setIncludeFontPadding(false);
            GameCenterUi.fitTitle(title,false);
            style.components.addHeroActions(info, actions, style.tokens.width < style.tokens.height);
        } else info.addView(actions);
        ImageView art = new ImageView(home);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout artworkPanel = new FrameLayout(home);
        artworkPanel.setBackground(style.surface(channel ? AmbientTokens.galleryCard(style.palette,false) : style.palette.scene, 0));
        artworkPanel.setClipToOutline(true);
        artworkPanel.addView(art, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams artSize = new LinearLayout.LayoutParams(0,
                Math.min(style.tokens.px(AmbientTokens.HERO_ART_HEIGHT), style.tokens.height * 5 / 12), 1.1f);
        artSize.setMarginStart(style.tokens.px(AmbientTokens.GAP) * 2);
        preview.addView(artworkPanel, artSize);

        AmbientMotion.Hero hero = style.motion.new Hero(title, detail, art);
        List<Card> entries = new ArrayList<>();
        for (LocalVideoLibrary.Item video : videos) {
            entries.add(new Card("video:" + video.id, video.title, video, null));
        }
        if (filter.equals(APPS) || filter.isEmpty() && videos.isEmpty()) {
            for (AppCatalog.Entry app : mediaApps) {
                entries.add(new Card("app:" + app.id(), app.title, null, app));
            }
        }

        // A single slot for the last episode shelf bounds saved state even in a large library.
        String selectionSlot = filter.startsWith(SERIES) ? SERIES : page;
        Card[] current = {null};
        TextView start = button(actions, "播放", "media:play", () -> activate(current[0]), style);
        TextView favorite = button(actions, "收藏", "media:favorite", () -> {
            Card selected = current[0];
            if (selected != null && selected.video != null) {
                library.toggleFavorite(selected.video);
                if (FAVORITES.equals(filter)) redraw.run();
                else favoriteLabel(actions.findViewWithTag("media:favorite"), selected.video);
            }
        }, style);

        List<AmbientComponents.Item> tiles = new ArrayList<>();
        for (Card card : entries) {
            String tag = "media:card:" + card.key;
            AmbientComponents.Item tile = style.components.item(card.app == null
                    ? AmbientComponents.Kind.CONTENT : AmbientComponents.Kind.APP,
                    tag, card.title, card.art(), null, v -> { rememberFocus.accept(tag); activate(card); });
            tile.setOnFocusChangeListener((v, focused) -> {
                if (!focused) return;
                selectedCards.putString(selectionSlot, card.key);
                rememberFocus.accept(tag);
                show(card, current, hero, start, favorite, style);
                style.motion.reveal(v);
            });
            tiles.add(tile);
        }
        if (tiles.isEmpty()) {
            title.setText(!loaded ? "正在读取片单" : filter.isEmpty() ? "添加你的影片" : "暂无" + heading);
            detail.setText(filter.isEmpty() || ALL.equals(filter) ? "选择本机或 U 盘中的视频或文件夹"
                    : APPS.equals(filter) ? "从已安装的应用中添加影音入口" : "");
            artworkPanel.setVisibility(View.INVISIBLE);
            start.setVisibility(View.GONE);
            favorite.setVisibility(View.GONE);
        } else {
            Card initial = entries.get(0);
            String selected = selectedCards.getString(selectionSlot);
            for (Card card : entries) {
                if (card.key.equals(selected) || (selected == null && ("media:card:" + card.key).equals(savedFocus))) {
                    initial = card;
                    break;
                }
            }
            if (loaded || selected == null) selectedCards.putString(selectionSlot, initial.key);
            show(initial, current, hero, start, favorite, style);
        }
        String notice = catalogWarning.isEmpty() ? message : catalogWarning;
        if (importing || !notice.isEmpty()) {
            TextView status = style.components.message(importing ? "正在读取所选影片…" : notice, false);
            status.setTextColor(style.browseMuted());
            info.addView(status);
        }
        List<View> controls = new ArrayList<>();
        if (!entries.isEmpty()) controls.add(start);
        if (!entries.isEmpty() && entries.get(0).video != null) controls.add(favorite);
        if (!showSources) controls.add(button(actions, "返回", "media:manage", home::onBackPressed, style));
        if (!controls.isEmpty()) focusRows.add(controls);
        if (!tiles.isEmpty()) {
            HorizontalScrollView shelf = style.components.shelf(tiles,
                    style.tokens.px(AmbientTokens.SHELF_CARD_WIDTH), false);
            shelf.setTag("media:shelf");
            body.addView(shelf, -1, -2);
            focusRows.add(new ArrayList<>(tiles));
        }
        if (filter.isEmpty() && (!catalog.isEmpty() || !mediaApps.isEmpty())) {
            LinearLayout shortcuts = new LinearLayout(home);
            shortcuts.setMinimumHeight(style.tokens.px(AmbientTokens.GALLERY_FOOT));
            shortcuts.setGravity(Gravity.CENTER_VERTICAL);
            body.addView(shortcuts);
            List<View> links = new ArrayList<>();
            if (!continuing.isEmpty()) links.add(link(shortcuts, "继续观看", CONTINUE, style));
            links.add(link(shortcuts, "最近播放", RECENT, style));
            links.add(link(shortcuts, "影音收藏", FAVORITES, style));
            links.add(link(shortcuts, "本地影片", ALL, style));
            links.add(link(shortcuts, "影音应用", APPS, style));
            focusRows.add(links);
        }
    }

    private TextView link(LinearLayout row, String label, String page, AmbientStyle style) {
        return button(row, label, "media:link:" + page, () -> openPage.accept(PAGE + ":" + page), style);
    }

    private TextView button(LinearLayout row, String label, String tag, Runnable action, AmbientStyle style) {
        TextView view = style.components.text(label, AmbientTokens.LABEL,
                AmbientTokens.NORMAL_WEIGHT, style.palette.textPrimary);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        int pad = style.tokens.px(AmbientTokens.PAD);
        view.setPadding(pad, 0, pad, 0);
        controlStyle.accept(view, tag);
        view.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, style.tokens.px(AmbientTokens.ROW));
        if (style.channelVisible()) {
            boolean play = tag.equals("media:play");
            style.components.browseButton(view, play || tag.equals("media:favorite"));
            AmbientImmersive.action(style,view,play);
            params.height = LinearLayout.LayoutParams.WRAP_CONTENT;
        }
        params.setMarginEnd(style.tokens.px(AmbientTokens.GAP) / 2);
        row.addView(view, params);
        return view;
    }

    private void show(Card card, Card[] selected, AmbientMotion.Hero hero, TextView start,
                      TextView favorite, AmbientStyle style) {
        if (selected[0] == card) return;
        selected[0] = card;
        LocalVideoLibrary.Item video = card.video;
        start.setText(video == null ? "打开应用" : video.kind.equals("series") ? "选集"
                : video.position > 0 && !video.completed ? "继续播放" : "播放");
        favorite.setVisibility(video == null ? View.GONE : View.VISIBLE);
        if (video != null) favoriteLabel(favorite, video);
        String detail = video == null ? "已安装应用" : video.kind.equals("series") ? video.episodes.size() + " 集"
                : video.position > 0 ? "已播放 " + time(video.position) : video.completed ? "已播完" : "本地影片";
        Drawable art = card.art();
        if (art == null) {
            art = home.getDrawable(android.R.drawable.ic_media_play).mutate();
            art.setTint(style.browseMuted());
        }
        hero.bind(card.key, card.title, detail, art,
                video == null || Build.VERSION.SDK_INT < 27 ? null : (id, result) -> loadArt(video, style, result));
    }

    @androidx.annotation.RequiresApi(27)
    private AmbientMotion.Request loadArt(LocalVideoLibrary.Item item, AmbientStyle style, AmbientMotion.Result result) {
        LocalVideoLibrary.Item video = item.episodes.isEmpty() ? item : item.episodes.get(0);
        CancellationSignal cancellation = new CancellationSignal();
        java.util.concurrent.Future<?> task = artwork.submit(() -> {
            try {
                Uri uri = library.authorizedUri(video.id);
                int height = style.tokens.px(AmbientTokens.SHELF_CARD_WIDTH);
                int width = height * 2;
                Bitmap bitmap = providerThumbnail(uri, new Size(width, height), cancellation);
                if (bitmap == null && !cancellation.isCanceled()) {
                    MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                    try (ParcelFileDescriptor file = home.getContentResolver().openFileDescriptor(uri, "r")) {
                        if (file != null) {
                            retriever.setDataSource(file.getFileDescriptor());
                            bitmap = retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    width, height);
                        }
                    } finally {
                        retriever.release();
                    }
                }
                if (bitmap != null && !cancellation.isCanceled()) {
                    result.accept(new BitmapDrawable(home.getResources(), bitmap));
                }
            } catch (Exception unavailable) {
                // The card and its title already provide a local fallback.
            }
        });
        return () -> { cancellation.cancel(); task.cancel(true); };
    }

    private Bitmap providerThumbnail(Uri uri, Size size, CancellationSignal cancellation) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            return home.getContentResolver().loadThumbnail(uri, size, cancellation);
        } catch (java.io.IOException | RuntimeException unavailable) {
            return null;
        }
    }

    private static String time(long millis) {
        long seconds = millis / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void favoriteLabel(TextView view, LocalVideoLibrary.Item item) {
        view.setText(library.favorite(item) ? "已收藏" : "收藏");
    }

    private void activate(Card card) {
        if (card == null) return;
        if (card.app != null) launchApp.accept(card.app.id());
        else if (card.video.kind.equals("series")) openPage.accept(PAGE + ":" + SERIES + card.video.id);
        else play.accept(card.video);
    }

    private void sources() {
        SettingsUi.posterDialog(home, false, home.posterStyle()).setTitle("影音配置")
                .setItems(new String[]{"选择视频", "选择影片文件夹", "已识别影音应用", "WebDAV 来源"}, (dialog, position) -> {
                    if (position == 3) { davSources(); return; }
                    if (position == 2) { home.configureMediaApps(); return; }
                    if (importing) return;
                    try {
                        home.startActivityForResult(position == 0 ? LocalMediaStore.videoPicker()
                                : LocalMediaStore.picker(), position == 0 ? PICK_VIDEO : PICK_FOLDER);
                    } catch (android.content.ActivityNotFoundException unavailable) {
                        message = "系统文件选择器不可用";
                        redraw.run();
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void davSources() {
        if (importing) return;
        WebDavStore store = new WebDavStore(home);
        List<org.json.JSONObject> sources = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        labels.add("添加 WebDAV 来源");
        try {
            org.json.JSONArray saved = store.sources();
            for (int i = 0; i < saved.length(); i++) {
                org.json.JSONObject source = saved.getJSONObject(i);
                sources.add(source);
                labels.add("重新扫描 · " + source.optString("name"));
            }
        } catch (Exception unreadable) {
            android.widget.Toast.makeText(home, "暂时无法读取已保存来源", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        RemoteInput.dialog(home).setTitle("WebDAV 来源").setItems(labels.toArray(new String[0]), (dialog, index) -> {
            if (index == 0) { addDav(store); return; }
            org.json.JSONObject source = sources.get(index - 1);
            scanDav(store, () -> store.config(source.getString("id")));
        }).setNegativeButton("返回", null).show();
    }

    private void addDav(WebDavStore store) {
        LinearLayout fields = new LinearLayout(home);
        fields.setOrientation(LinearLayout.VERTICAL);
        android.widget.EditText name = davField(fields, "来源名称", android.text.InputType.TYPE_CLASS_TEXT);
        android.widget.EditText address = davField(fields, "HTTPS 文件夹地址",
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        android.widget.EditText user = davField(fields, "账号（可选）", android.text.InputType.TYPE_CLASS_TEXT);
        android.widget.EditText password = davField(fields, "密码（可选）",
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.app.AlertDialog dialog = RemoteInput.dialog(home).setTitle("添加 WebDAV 来源").setView(fields)
                .setPositiveButton("扫描并保存", null).setNegativeButton("取消", null).create();
        dialog.setOnShowListener(unused -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String label = name.getText().toString().trim();
                    if (label.isEmpty()) { name.setError("填写来源名称"); return; }
                    String url;
                    try { url = WebDavStore.root(address.getText().toString()).toASCIIString(); }
                    catch (Exception invalid) { address.setError("填写有效的 HTTPS 文件夹地址"); return; }
                    String account = user.getText().toString();
                    String secret = password.getText().toString();
                    dialog.dismiss();
                    scanDav(store, () -> new org.json.JSONObject().put("id", java.util.UUID.randomUUID().toString())
                            .put("name", label).put("url", url).put("user", account).put("password", secret));
                }));
        dialog.show();
        RemoteInput.install(dialog.getWindow());
    }

    private android.widget.EditText davField(LinearLayout target, String hint, int type) {
        android.widget.EditText field = new android.widget.EditText(home);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(type);
        target.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private interface DavConfig { org.json.JSONObject read() throws Exception; }

    private void scanDav(WebDavStore store, DavConfig config) {
        if (importing) return;
        importing = true;
        message = "";
        redraw.run();
        catalogWorker.execute(() -> {
            String outcome;
            try { outcome = "WebDAV 扫描完成 · " + store.scan(config.read()) + " 个视频"; }
            catch (Exception failure) { outcome = WebDavStore.failure(failure); }
            String notice = outcome;
            home.runOnUiThread(() -> {
                if (home.isDestroyed()) return;
                importing = false;
                message = notice;
                refresh();
            });
        });
    }

    void importResult(int request, Intent data) {
        if (importing) return;
        importing = true;
        message = "";
        redraw.run();
        catalogWorker.execute(() -> {
            try {
                LocalMediaStore local = new LocalMediaStore(home);
                if (request == PICK_VIDEO) local.addVideo(data);
                else {
                    LocalMediaStore.remember(home, data);
                    local.scan(data.getData());
                }
                LocalVideoLibrary.Catalog result = library.readCatalog();
                home.runOnUiThread(() -> { importing = false; finishRead(result, ""); });
            } catch (Exception failure) {
                home.runOnUiThread(() -> { importing = false; finishRead(null, MediaFailure.local(failure)); });
            }
        });
    }

    @Override public void close() {
        artwork.shutdownNow();
        catalogWorker.shutdownNow();
    }

    private static final class Card {
        final String key, title;
        final LocalVideoLibrary.Item video;
        final AppCatalog.Entry app;

        Card(String key, String title, LocalVideoLibrary.Item video, AppCatalog.Entry app) {
            this.key = key;
            this.title = title;
            this.video = video;
            this.app = app;
        }

        android.graphics.drawable.Drawable art() {
            if (app == null) return null;
            return app.banner != null ? app.banner : app.cardIcon;
        }
    }

}
