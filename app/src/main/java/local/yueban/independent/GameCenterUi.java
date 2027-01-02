package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Presentation shared by the two game libraries. The callers keep their own selection and launch state. */
final class GameCenterUi {
    final Activity host;
    final AmbientControlGlass.Skin skin;
    private final int coverTouch;
    private final boolean minimal;

    GameCenterUi(Activity host) {
        this.host = host;
        boolean child=host instanceof GameRecordsActivity || host instanceof GameMetadataEditorActivity;
        boolean local=host instanceof HomeActivity ? Flip5Cards.active((HomeActivity)host)
                : child && Flip5Cards.localCards(host);
        minimal = host instanceof HomeActivity && ((HomeActivity)host).localMinimalShown();
        coverTouch = minimal ? MinimalGames.target((HomeActivity)host) : local ? Flip5Cards.screenPx(host,100) : 0;
        AmbientControlGlass.Skin inherited = AmbientControlGlass.from(host);
        if(local){
            MaterialHome home=host.getWindow().getDecorView().findViewWithTag("material:container");
            MaterialStyle palette=home!=null?home.style:MaterialStyle.inherited(host);
            if(palette!=null && (inherited==null || inherited.desktop!=palette))
                inherited=new AmbientControlGlass.Skin(palette);
        }
        int selected = AmbientStyle.selection(host);
        AmbientTokens.Palette palette = selected > 0 ? AmbientTokens.Palette.values()[selected - 1] : null;
        skin = inherited != null ? inherited : new AmbientControlGlass.Skin(host, palette,
                AmbientControlGlass.wallpaper(host.getIntent()));
    }

    Intent child(Intent intent) {
        return AmbientControlGlass.child(host, intent);
    }

    int dp(float value) {
        // The main window may use a TV density override even when the game
        // dialog itself is attached to the local cover.
        return Math.round(value*(coverTouch>0 ? coverTouch*.016f : host.getResources().getDisplayMetrics().density));
    }

    private void type(TextView view,int size) {
        if(coverTouch==0){view.setTextSize(size);return;}
        float scale=Math.max(1f,host.getResources().getConfiguration().fontScale);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                Math.max(coverTouch*.25f,size*coverTouch*.018f)*scale);
        view.setIncludeFontPadding(false);
    }

    LinearLayout column() {
        LinearLayout result = new LinearLayout(host);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    TextView label(String text, int size, boolean muted) {
        TextView result = new TextView(host);
        result.setText(text);
        type(result,size);
        result.setTextColor(muted ? skin.muted : skin.ink);
        return result;
    }

    TextView heading(String text, int size) {
        TextView label = label(text, size, false);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        return label;
    }

    void control(View view) {
        skin.control(view, AmbientControlGlass.buttonRadius(host));
    }

    TextView action(String text, Runnable run) {
        TextView row = label(text, 15, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(Math.max(dp(44),coverTouch));
        if(coverTouch>0)row.setMinWidth(coverTouch);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setFocusable(true);
        control(row);
        row.setOnClickListener(v -> run.run());
        return row;
    }

    EditText input(String hint, boolean multiline) {
        EditText input = new EditText(host);
        type(input,16);
        input.setMinHeight(Math.max(dp(44),coverTouch));
        input.setSingleLine(!multiline);
        if(coverTouch>0){
            // setSingleLine resets TextView's pixel minimum to one line.
            // Keep a separate view minimum for subsequent setInputType/setMinLines calls.
            input.setMinHeight(coverTouch);
            input.setMinimumHeight(coverTouch);
            if(!multiline)input.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        }
        if (multiline) {
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setGravity(Gravity.TOP);
        }
        input.setHint(hint);
        input.setHintTextColor(skin.muted);
        control(input);
        input.setPadding(dp(12), dp(9), dp(12), dp(9));
        return input;
    }

    void addRow(LinearLayout parent, View child) {
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, -2);
        position.topMargin = coverTouch>0 && parent.getChildCount()==0 ? 0 : dp(6);
        parent.addView(child, position);
    }

    TextView empty(String text) {
        TextView label = label(text, 15, true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(14), dp(22), dp(14), dp(22));
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return label;
    }

    static String facts(String platform, String detail) {
        if (platform == null || platform.equalsIgnoreCase("null")) platform = "";
        String clean = detail == null ? "" : detail.trim();
        if (clean.equalsIgnoreCase("null") || clean.isEmpty()) return platform;
        return platform.isEmpty() ? clean : platform + " · " + clean;
    }

    static boolean matches(String query, String... names) {
        String term = GameMetadata.normalize(query);
        if (term.isEmpty()) return false;
        for (String name : names) if (name != null && GameMetadata.normalize(name).contains(term)) return true;
        return false;
    }

    static void fitTitle(TextView title, boolean oneLine) {
        title.setMaxLines(oneLine ? 1 : 2);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (oneLine) title.setSingleLine(true);
    }

    LinearLayout page(String title) {
        LinearLayout page = column();
        page.setBackground(skin.panel(0, AmbientControlGlass.Layer.CONTROL));
        page.setPadding(dp(18), dp(12), dp(18), dp(12));
        if(coverTouch>0){
            page.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Rect bounds=host.getWindowManager().getCurrentWindowMetrics().getBounds();
                android.graphics.Rect safe=CoverPanelLayout.insets(host,insets,bounds.width(),bounds.height());
                v.setPadding(dp(9)+safe.left,dp(5)+safe.top,dp(9)+safe.right,dp(5)+safe.bottom);
                return insets;
            });
        }
        LinearLayout header = new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(heading(title, 22), new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(action("返回", host::finish), new LinearLayout.LayoutParams(-2, -2));
        page.addView(header, new LinearLayout.LayoutParams(-1, -2));
        return page;
    }

    final class Panel extends Dialog {
        private final boolean wide;
        final LinearLayout body = column();
        final TextView back;
        private final LinearLayout shell = column();
        private View firstControl;
        PosterSearchKeys keyboard;

        Panel(String title, boolean wide) {
            super(host);
            this.wide = wide;
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            shell.setPadding(dp(16), dp(12), dp(16), dp(14));
            shell.setFocusableInTouchMode(true);
            LinearLayout head = new LinearLayout(host);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView heading = heading(title, 21);
            heading.setMaxLines(2);
            head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
            back = action("返回", this::dismiss);
            if(coverTouch>0){
                shell.setTag("game:panel");
                shell.setPadding(dp(9),dp(5),dp(9),dp(6));
                heading.setTag("game:panel:title");
                heading.setEllipsize(TextUtils.TruncateAt.END);
                heading.setPadding(0,0,dp(8),0);
                back.setTag("game:panel:back");
                back.setGravity(Gravity.CENTER);
                back.setMinWidth(coverTouch+dp(14));
            }
            if(minimal){
                back.setText("‹ 返回");
                heading.setPadding(dp(8),0,0,0);
                head.addView(back,0,new LinearLayout.LayoutParams(-2,-2));
            }else head.addView(back, new LinearLayout.LayoutParams(-2, -2));
            shell.addView(head, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1, wide ? 0 : -2, 1);
            position.topMargin = dp(coverTouch>0?6:8);
            shell.addView(body, position);
            setContentView(shell);
            setCanceledOnTouchOutside(true);
        }

        LinearLayout scrollBody() {
            ScrollView scroll = new ScrollView(host);
            scroll.setFocusable(false);
            scroll.setClipToPadding(false);
            if(coverTouch>0){
                scroll.setTag("game:panel:scroll");
                scroll.setScrollbarFadingEnabled(false);
            }
            LinearLayout list = column();
            scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
            body.addView(scroll, new LinearLayout.LayoutParams(-1, wide ? 0 : -2, 1));
            return list;
        }

        @Override public void show() {
            Window window = getWindow();
            RemoteInput.install(window);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            GlassMenu.styleControlWindow(host, window, skin);
            if(coverTouch>0 && keyboard==null){
                CoverPanelLayout.bind(host,window,wide);
                super.show();
                return;
            }
            super.show();
            ResponsiveLayout layout = ResponsiveLayout.from(host);
            int width = Math.min(layout.availableWidthPx - dp(20), dp(wide ? 850 : 490));
            int height = Math.max(1, layout.availableHeightPx - dp(18));
            if (keyboard != null) keyboard.size(window, layout);
            else if (wide) window.setLayout(Math.max(1, width), height);
            else {
                shell.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, width), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height + 1, View.MeasureSpec.AT_MOST));
                window.setLayout(Math.max(1, width), Math.min(height, shell.getMeasuredHeight()));
            }
        }

        void open(View first) {
            firstControl = first == null ? back : first;
            show();
            if (!body.isInTouchMode()) firstControl.requestFocus();
            else shell.requestFocus();
        }

        @Override public boolean dispatchKeyEvent(KeyEvent event) {
            int key = event.getKeyCode();
            View focused = getCurrentFocus();
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (keyboard != null && keyboard.move(focused, key)) return true;
                if (focused == null || focused == shell) {
                    View target = key == KeyEvent.KEYCODE_DPAD_UP || firstControl == null ? back : firstControl;
                    if (target.requestFocusFromTouch()) return true;
                } else if (focused instanceof TextView && !(focused instanceof EditText)
                        && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)) {
                    int direction = key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN;
                    View target = FocusFinder.getInstance().findNextFocus(shell, focused, direction);
                    if (target != null && target != shell && target.requestFocusFromTouch()) return true;
                }
            }
            if (key == KeyEvent.KEYCODE_BUTTON_B) {
                if (event.getAction() == KeyEvent.ACTION_UP) dismiss();
                return true;
            }
            if (key == KeyEvent.KEYCODE_BUTTON_A) {
                if (!(focused instanceof EditText) && focused != null) {
                    if (event.getAction() == KeyEvent.ACTION_UP)
                        focused.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
                    else focused.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
                    return true;
                }
            }
            return super.dispatchKeyEvent(event);
        }
    }

    void message(String title, String content) {
        Panel panel = new Panel(title, false);
        panel.scrollBody().addView(label(content, 15, false));
        panel.open(panel.back);
    }

    void notice(String message) {
        if (host.isFinishing() || host.isDestroyed()) return;
        FrameLayout root = host.findViewById(android.R.id.content);
        if (root == null) return;
        View previous = root.findViewWithTag("game-center:notice");
        if (previous != null) root.removeView(previous);
        TextView label = label(message, 15, false);
        label.setTag("game-center:notice");
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(18), dp(10), dp(18), dp(10));
        label.setBackground(skin.panel(dp(16), AmbientControlGlass.Layer.CONTROL));
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        position.setMargins(dp(16), 0, dp(16), dp(20));
        if(coverTouch>0){
            android.graphics.Rect bounds=host.getWindowManager().getCurrentWindowMetrics().getBounds();
            android.graphics.Rect safe=CoverPanelLayout.insets(host,root.getRootWindowInsets(),bounds.width(),bounds.height());
            position.setMargins(dp(10)+safe.left,safe.top,dp(10)+safe.right,dp(10)+safe.bottom);
        }
        root.addView(label, position);
        label.postDelayed(() -> root.removeView(label), 3600);
    }

    static final class Entry {
        final String title, detail;
        final Consumer<ImageView> art;
        final Runnable open;
        final Runnable favorite;

        Entry(String title, String detail, Consumer<ImageView> art, Runnable open, Runnable favorite) {
            this.title = title;
            this.detail = detail;
            this.art = art;
            this.open = open;
            this.favorite = favorite;
        }
    }

    LinearLayout card(Entry entry, View recycled) {
        LinearLayout card = (LinearLayout) recycled;
        if (card == null) {
            card = column();
            card.setPadding(dp(6), dp(6), dp(6), dp(7));
            card.setBackground(skin.states(dp(12)));
            FrameLayout artwork = new FrameLayout(host);
            artwork.setBackground(skin.inset(dp(8)));
            artwork.setClipToOutline(true);
            TextView placeholder = label("游戏", 13, true);
            placeholder.setGravity(Gravity.CENTER);
            artwork.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
            ImageView image = new ImageView(host);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            artwork.addView(image, new FrameLayout.LayoutParams(-1, -1));
            card.addView(artwork, new LinearLayout.LayoutParams(-1, dp(90)));
            TextView name = heading("", 15);
            if (android.os.Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(false);
            name.setPadding(dp(5), dp(3), dp(5), 0);
            fitTitle(name, true);
            card.addView(name);
            TextView details = label("", 12, true);
            details.setSingleLine();
            details.setEllipsize(TextUtils.TruncateAt.END);
            details.setPadding(dp(5), 0, dp(5), 0);
            card.addView(details);
        }
        ImageView image = (ImageView) ((FrameLayout) card.getChildAt(0)).getChildAt(1);
        image.setTag(null);
        image.setImageDrawable(null);
        if (entry.art != null) entry.art.accept(image);
        ((TextView) card.getChildAt(1)).setText(entry.title);
        ((TextView) card.getChildAt(2)).setText(entry.detail);
        card.setContentDescription(facts(entry.title, entry.detail));
        return card;
    }

    void styleGrid(GridView grid) {
        grid.setNumColumns(coverTouch>0?2:Math.min(5, Math.max(2, ResponsiveLayout.from(host).appColumns())));
        grid.setHorizontalSpacing(dp(8));
        grid.setVerticalSpacing(dp(8));
        grid.setDefaultFocusHighlightEnabled(false);
        grid.setDrawSelectorOnTop(true);
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(android.graphics.Color.TRANSPARENT);
        outline.setStroke(dp(2), skin.ring);
        outline.setCornerRadius(dp(12));
        grid.setSelector(outline);
    }

    class Collection {
        final Panel panel;
        final GridView grid;
        final TextView status;
        List<Entry> shown = List.of();
        Runnable favoriteChanged = () -> {};
        private boolean textOnly;
        void textResults(){
            textOnly=true;
            grid.setNumColumns(1);
        }

        View textRow(Entry entry,View recycled){
            TextView row=recycled instanceof TextView?(TextView)recycled:label("",16,false);
            row.setBackground(skin.states(dp(12)));
            row.setPadding(dp(16),dp(12),dp(16),dp(12));
            row.setMaxLines(2);row.setEllipsize(TextUtils.TruncateAt.END);
            if(coverTouch>0){
                row.setMinHeight(coverTouch);
                row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            }
            if(panel.keyboard!=null)panel.keyboard.resultStyle(row);
            row.setText(facts(entry.title,entry.detail));
            return row;
        }

        Collection(String title) {
            panel = new Panel(title, true);
            status = empty("");
            status.setTag("game:collection:status");
            panel.body.addView(status);
            grid = new GridView(host);
            grid.setTag("game:collection:grid");
            styleGrid(grid);
            panel.body.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
            grid.setOnItemClickListener((parent, view, index, id) -> {
                if (index < 0 || index >= shown.size()) return;
                Entry entry = shown.get(index);
                panel.dismiss();
                entry.open.run();
            });
            grid.setOnItemLongClickListener((parent, view, index, id) -> favorite(index));
            grid.setOnKeyListener((view, code, event) -> {
                if (code != KeyEvent.KEYCODE_BUTTON_X && !RemoteInput.favoriteKey(event)) return false;
                return event.getAction() != KeyEvent.ACTION_DOWN || favorite(grid.getSelectedItemPosition());
            });
        }

        boolean favorite(int position) {
            if (position < 0 || position >= shown.size() || shown.get(position).favorite == null) return false;
            shown.get(position).favorite.run();
            favoriteChanged.run();
            if (!shown.isEmpty()) grid.setSelection(Math.min(position, shown.size() - 1));
            else panel.back.requestFocusFromTouch();
            return true;
        }

        void display(List<Entry> entries, String emptyText) {
            shown = entries;
            if (panel.keyboard != null) panel.keyboard.count(entries.size());
            status.setText(emptyText);
            status.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            grid.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
            grid.setAdapter(new BaseAdapter() {
                public int getCount() { return entries.size(); }
                public Entry getItem(int i) { return entries.get(i); }
                public long getItemId(int i) { return i; }
                public View getView(int i, View recycled, ViewGroup parent) { return textOnly ? textRow(getItem(i),recycled) : card(getItem(i), recycled); }
            });
        }
    }

    final class Search extends Collection {
        final EditText query;
        final TextView submit;
        private final java.util.function.Function<String,List<Entry>> matcher;
        PosterSearchTask task;

        void smooth(java.util.concurrent.ExecutorService worker) {
            task = new PosterSearchTask(this,worker,matcher);
            favoriteChanged = task::refreshFavorite;
        }

        Search(String initial, String hint, Consumer<String> update,
               java.util.function.Function<String, List<Entry>> find) {
            super("搜索游戏");
            matcher = find;
            LinearLayout controls = new LinearLayout(host);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            query = input(hint, false);
            query.setTag("game:collection:query");
            query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            controls.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
            submit = action("搜索", this::focusResult);
            if(coverTouch>0){
                query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
                submit.setTag("game:collection:submit");
                submit.setGravity(Gravity.CENTER);
                submit.setMinWidth(coverTouch+dp(14));
                controls.setPadding(0,0,0,dp(6));
            }
            LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(-2, -2);
            button.setMarginStart(dp(8));
            controls.addView(submit, button);
            panel.body.addView(controls, 0);
            Consumer<String> filter = value -> {
                update.accept(value);
                display(value.trim().isEmpty() ? List.of() : find.apply(value),
                        value.trim().isEmpty() ? "输入游戏名称开始搜索" : "没有找到匹配的游戏");
            };
            favoriteChanged = () -> filter.accept(query.getText().toString());
            query.setText(initial);
            filter.accept(initial);
            query.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    String value = s.toString();
                    if (task == null) filter.accept(value);
                    else {
                        update.accept(value);
                        task.changed(value);
                    }
                }
                public void afterTextChanged(Editable s) {}
            });
            query.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                focusResult();
                return true;
            });
            query.setOnKeyListener((view, key, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (key == KeyEvent.KEYCODE_DPAD_DOWN && !shown.isEmpty()) { focusResult(); return true; }
                if (key != KeyEvent.KEYCODE_DPAD_CENTER && key != KeyEvent.KEYCODE_BUTTON_A) return false;
                InputMethodManager ime = host.getSystemService(InputMethodManager.class);
                return ime != null && ime.showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
            });
        }

        void focusResult() {
            if(panel.keyboard!=null){panel.keyboard.results();return;}
            InputMethodManager ime = host.getSystemService(InputMethodManager.class);
            if (ime != null) ime.hideSoftInputFromWindow(query.getWindowToken(), 0);
            if (!shown.isEmpty()) grid.requestFocusFromTouch();
            else panel.back.requestFocusFromTouch();
        }

        void open() {
            if(panel.keyboard==null)panel.open(query);else panel.keyboard.open();
        }
    }
}
