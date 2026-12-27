package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.widget.TextView;
import java.util.WeakHashMap;

/** Poster system controls composite a softened wallpaper sample, never the underlying window. */
final class AmbientControlGlass {
    enum Layer {
        BACKDROP(.31f, .94f), SETTINGS(.23f, .88f), CONTROL(.47f, .98f);
        final float transmission, wallpaperVisibility;
        Layer(float transmission, float wallpaperVisibility) {
            this.transmission = transmission;
            this.wallpaperVisibility = wallpaperVisibility;
        }
    }

    static final int DEFAULT_STRENGTH = 50;
    static final int MAX_STRENGTH = 100;

    static int strength(Context context) {
        return strength(AmbientStyle.appearancePreferences(context));
    }

    private static int strength(SharedPreferences preferences) {
        return boundedStrength(preferences.getInt(AmbientStyle.FROST_STRENGTH, DEFAULT_STRENGTH));
    }

    static void setStrength(Context context, int value) {
        SharedPreferences preferences = AmbientStyle.appearancePreferences(context);
        int bounded = boundedStrength(value);
        if (bounded == strength(preferences)) return;
        preferences.edit().putInt(AmbientStyle.FROST_STRENGTH, bounded).apply();
    }

    private static int boundedStrength(int value) {
        return Math.max(0, Math.min(MAX_STRENGTH, value));
    }

    private static final String ENABLED = "poster-control-glass";
    private static final String WALLPAPER = "poster-wallpaper-sample";

    private static final String LIGHT = "poster-wallpaper-light";

    /** Pass the same small wallpaper sample through a settings route, including recreation. */
    static Intent child(Activity owner, Intent intent) {
        MaterialStyle material=MaterialPopups.current(owner);
        if(material!=null){
            intent.removeExtra(ENABLED);
            intent.removeExtra(WALLPAPER);
            intent.removeExtra(LIGHT);
            return material.attach(intent);
        }
        if (from(owner) == null) return intent;
        Wallpaper wallpaper = owner instanceof HomeActivity ? ((HomeActivity) owner).controlWallpaper()
                : ((PosterSettingsActivity) owner).controlWallpaper();
        intent.putExtra(ENABLED, true);
        return attachWallpaper(intent, wallpaper);
    }

    static Intent attachWallpaper(Intent intent, Wallpaper wallpaper) {
        if (wallpaper != null) {
            intent.putExtra(WALLPAPER, wallpaper.image);
            intent.putExtra(LIGHT, wallpaper.adaptive.light);
        }
        return intent;
    }

    static boolean enabled(Intent intent) { return intent.getBooleanExtra(ENABLED, false); }

    static Wallpaper wallpaper(Intent intent) {
        Bitmap image = intent.getParcelableExtra(WALLPAPER);
        return image == null ? null : new Wallpaper(image, false, AmbientTokens.AUTO_LIGHT,
                intent.hasExtra(LIGHT) ? intent.getBooleanExtra(LIGHT, false) : null);
    }

    static Skin from(Context context) {
        while (context instanceof android.content.ContextWrapper && !(context instanceof android.app.Activity)) {
            Context base = ((android.content.ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        if (context instanceof HomeActivity) return ((HomeActivity) context).settingsControls();
        if (context instanceof PosterSettingsActivity) return ((PosterSettingsActivity) context).controlGlass();
        return null;
    }

    @android.annotation.TargetApi(28)
    static Bitmap gifSample(java.io.File file) {
        try {
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file),
                    (decoder, info, source) -> {
                        decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetSize(Math.min(info.getSize().getWidth(), Wallpaper.DETAIL_WIDTH),
                                Math.min(info.getSize().getHeight(), Wallpaper.DETAIL_HEIGHT));
                    });
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) {
            return null;
        }
    }

    static final class Wallpaper {
        private static final int WIDTH = 16, HEIGHT = 9;
        private static final int DETAIL_WIDTH = 640, DETAIL_HEIGHT = 360;
        // Keep the Intent payload and all palette sampling at 16 x 9.
        private final Bitmap detail;
        Bitmap preview(){return detail;}
        final Bitmap image;
        final Integer color;
        final float brightness;
        final Adaptive adaptive;
        final AmbientTokens.Palette channelPalette;
        private Bitmap channelGlass, mistGlass;

        // Cached per source. Protect the weakest text and ring even if a different
        // video frame or an image loading placeholder sits behind this material.
        Bitmap channelGlass() {
            if (channelGlass == null) channelGlass = buildChannelGlass(channelPalette);
            return channelGlass;
        }

        Bitmap mistGlass() {
            if (mistGlass == null) mistGlass = buildChannelGlass(AmbientTokens.Palette.MIST);
            return mistGlass;
        }

        private Bitmap buildChannelGlass(AmbientTokens.Palette p) {
            int[] pixels = new int[WIDTH * HEIGHT];
            image.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
            float words = Color.luminance(AmbientTokens.gallerySecondary(p)) + .05f;
            float ring = Color.luminance(p.focusRing) + .05f;
            float limit = p.dark
                    ? Math.min(words / AmbientTokens.AUTO_TEXT_MARGIN, ring / AmbientTokens.AUTO_EDGE_MARGIN)
                    : Math.max(words * AmbientTokens.AUTO_TEXT_MARGIN, ring * AmbientTokens.AUTO_EDGE_MARGIN);
            if (p.dark) {
                float toneLimit = Math.min(words / AmbientTokens.AUTO_DARK_TEXT_MARGIN,
                        ring / AmbientTokens.AUTO_DARK_EDGE_MARGIN);
                for (int i = 0; i < pixels.length; i++) {
                    pixels[i] = darkTone(pixels[i], toneLimit, limit);
                }
                return Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            }
            int target = p.surfaceRaised;
            int[] support = new int[pixels.length];
            int peak = 0;
            for (int i = 0; i < pixels.length; i++) {
                int original = mix(p == AmbientTokens.Palette.MIST ? p.canvas : AmbientTokens.Automatic.LIGHT.backing,
                        boundedChroma(pixels[i]), AmbientTokens.AUTO_LIGHT_DETAIL);
                pixels[i] = original;
                if (readableOnBlack(original, limit)) continue;
                // Change only the samples that need support. Preserve the wallpaper's
                // hue instead of covering the entire image with a neutral sheet.
                int low = 0, high = 256;
                while (high - low > 1) {
                    int mid = (low + high) / 2;
                    if (readableOnBlack(mix(original, target, mid / 256f), limit)) high = mid;
                    else low = mid;
                }
                support[i] = high;
                peak = Math.max(peak, high);
            }
            // A common component retains the tonal sweep of soft gradients.
            // Cap its contribution so one outlier never flattens the entire frame.
            for (int i = 0; i < pixels.length; i++) {
                int amount = support[i] + Math.min(42, (peak - support[i]) * 3 / 4);
                pixels[i] = mix(pixels[i], target, amount / 256f);
            }
            return Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        }

        // Bound the strength of saturated artwork without changing the hue
        // of gray samples. Preserve the original image under the glass.
        private static int darkTone(int pixel, float toneLimit, float limit) {
            int original = mix(AmbientTokens.Automatic.DARK.backing,
                    boundedChroma(pixel), AmbientTokens.AUTO_DARK_DETAIL);
            final int base = AmbientTokens.AUTO_GLASS_ALPHA;
            int tone = original;
            if (Color.luminance(mix(pixel, tone, base / 255f)) + .05f > toneLimit) {
                int low = 0, high = 256;
                while (high - low > 1) {
                    int mid = (low + high) / 2;
                    int test = mix(Color.BLACK, original, mid / 256f);
                    if (Color.luminance(mix(pixel, test, base / 255f)) + .05f <= toneLimit) low = mid;
                    else high = mid;
                }
                tone = mix(Color.BLACK, original, low / 256f);
            }

            // Replace only the unsafe share of the live backdrop with the matching
            // wallpaper sample. Over the original image the composite stays the same.
            for (int alpha = base; alpha < 255; alpha++) {
                int glass = mix(pixel, tone, base / (float) alpha);
                int worst = mix(Color.WHITE, glass, alpha / 255f);
                if (Color.luminance(worst) + .05f <= limit) return (alpha << 24) | (glass & 0xffffff);
            }
            return mix(pixel, tone, base / 255f);
        }

        private static boolean readableOnBlack(int color, float limit) {
            int worst = mix(Color.BLACK, color, AmbientTokens.AUTO_GLASS_ALPHA / 255f);
            // A lower bound on luminance that remains safe between filtered samples.
            int y = (2126 * Color.red(worst) + 7152 * Color.green(worst) + 722 * Color.blue(worst)) / 10000;
            return Color.luminance(Color.rgb(y, y, y)) + .05f >= limit;
        }

        Wallpaper(Bitmap source) { this(source, false); }

        Wallpaper(Bitmap source, boolean keepDetail) {
            this(source, keepDetail, AmbientTokens.AUTO_LIGHT, null);
        }

        static Wallpaper coast(Bitmap source) {
            return new Wallpaper(source, true, AmbientTokens.AUTO_COAST_LIGHT, null);
        }

        static Wallpaper videoFrame(Bitmap source, Wallpaper previous) {
            float threshold = previous == null ? AmbientTokens.AUTO_LIGHT
                    : previous.adaptive.light ? AmbientTokens.AUTO_ENTER_DARK : AmbientTokens.AUTO_ENTER_LIGHT;
            return new Wallpaper(source, true, threshold, null);
        }

        private Wallpaper(Bitmap source, boolean keepDetail, float threshold, Boolean resolvedLight) {
            image = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            image.eraseColor(0xff777775);
            Canvas canvas = new Canvas(image);
            canvas.drawBitmap(source, null, new Rect(0, 0, WIDTH, HEIGHT), new Paint(Paint.FILTER_BITMAP_FLAG));
            color = AmbientEnvironment.sample(image);
            float sum = 0;
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
                sum += Color.luminance(image.getPixel(x, y));
            }
            brightness = sum / (WIDTH * HEIGHT);
            // Settings children retain the parent's decision even for the
            // bundled scene and video frames inside the hysteresis interval.
            adaptive = new Adaptive(color, resolvedLight != null ? resolvedLight : brightness >= threshold);
            channelPalette = AmbientTokens.Palette.adaptive(adaptive);
            detail = keepDetail ? copyDetail(source) : null;
        }

        boolean hasDetail() { return detail != null; }

        private static Bitmap copyDetail(Bitmap source) {
            if (source.getWidth() <= WIDTH || source.getHeight() <= HEIGHT) return null;
            try {
                int w = Math.min(DETAIL_WIDTH, source.getWidth());
                int h = Math.min(DETAIL_HEIGHT, source.getHeight());
                Bitmap copy = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                copy.eraseColor(0xff777775);
                float scale=Math.max(w/(float)source.getWidth(),h/(float)source.getHeight());
                Matrix crop=new Matrix();
                crop.setScale(scale,scale);
                crop.postTranslate((w-source.getWidth()*scale)/2f,(h-source.getHeight()*scale)/2f);
                new Canvas(copy).drawBitmap(source,crop,new Paint(Paint.FILTER_BITMAP_FLAG));
                return copy;
            } catch (OutOfMemoryError unavailable) {
                return null;
            }
        }
    }

    // Limit channel spread continuously. A near-neutral pixel contributes
    // almost no tint, without choosing an arbitrary hue at low saturation.
    private static int boundedChroma(int color) {
        int r=Color.red(color), g=Color.green(color), b=Color.blue(color);
        int high=Math.max(r,Math.max(g,b)), low=Math.min(r,Math.min(g,b));
        if (high-low <= AmbientTokens.AUTO_CHROMA_LIMIT) return color;
        int center=(high+low)/2;
        return mix(Color.rgb(center,center,center),color,AmbientTokens.AUTO_CHROMA_LIMIT/(high-low));
    }

    static final class Adaptive {
        private static final Adaptive PENDING = new Adaptive(null, false);
        final boolean light;
        final int canvas, rail, card, active, selected, ink, muted, value, onActive;
        final int channelSurface, channelRaised;

        static Adaptive forWallpaper(Wallpaper sample) {
            return sample == null ? PENDING : sample.adaptive;
        }

        private Adaptive(Integer sample, boolean light) {
            this.light=light;
            AmbientTokens.Automatic base=light ? AmbientTokens.Automatic.LIGHT : AmbientTokens.Automatic.DARK;
            int color=sample == null ? Color.GRAY : boundedChroma(sample);
            canvas=tint(base.canvas,color,AmbientTokens.AUTO_PANEL_TINT);
            rail=tint(base.rail,color,AmbientTokens.AUTO_PANEL_TINT);
            card=tint(base.card,color,AmbientTokens.AUTO_PANEL_TINT);
            selected=tint(base.selected,color,AmbientTokens.AUTO_PANEL_TINT);
            channelSurface=tint(base.surface,color,AmbientTokens.AUTO_PANEL_TINT);
            channelRaised=tint(base.raised,color,AmbientTokens.AUTO_RAISED_TINT);
            active=base.active; ink=base.ink; muted=base.muted; value=base.value; onActive=base.onActive;
        }

        private static int tint(int base, int sample, float weight) {
            int r=Color.red(sample), g=Color.green(sample), b=Color.blue(sample);
            int center=(Math.max(r,Math.max(g,b))+Math.min(r,Math.min(g,b)))/2;
            return Color.rgb(Math.max(0,Math.min(255,Color.red(base)+Math.round((r-center)*weight))),
                    Math.max(0,Math.min(255,Color.green(base)+Math.round((g-center)*weight))),
                    Math.max(0,Math.min(255,Color.blue(base)+Math.round((b-center)*weight))));
        }
    }

    static final class Skin {
        final boolean light;
        final MaterialStyle desktop;
        final int ink, muted, edge, ring;
        private final int base, focus, selected, button;
        private final boolean drawer;
        private final int drawerTone;
        private final Bitmap softened, wallpaperImage, drawerImage;
        private static final int MIN_SAMPLE_RANGE = 144;
        private static final int LIGHT_HIGHLIGHT_LIMIT = 244;
        private Bitmap visibleWallpaper;
        private boolean sampledVisibleWallpaper;

        int strength = DEFAULT_STRENGTH;
        private final boolean tvSheet, insetFrame;
        private final int tint;
        private final WeakHashMap<Drawable, Boolean> surfaces = new WeakHashMap<>();
        private final SharedPreferences.OnSharedPreferenceChangeListener strengthListener = (preferences, key) -> {
            if (key != null && !AmbientStyle.FROST_STRENGTH.equals(key)) return;
            strength = strength(preferences);
            for (Drawable surface : surfaces.keySet()) surface.invalidateSelf();
        };

        // Existing settings widgets use this adapter. Solid Material surfaces do not sample
        // poster wallpaper, register glass observers, or use the poster strength setting.
        Skin(MaterialStyle palette){
            desktop=palette;
            light=palette.light;
            ink=palette.text; muted=palette.secondary; ring=palette.stroke; edge=palette.divider;
            base=palette.page; button=palette.card; focus=palette.focus; selected=palette.nav;
            drawer=tvSheet=insetFrame=false;
            drawerTone=tint=palette.page;
            softened=wallpaperImage=drawerImage=null;
        }
        Skin(AmbientTokens.Palette theme, Wallpaper wallpaper) {
            this(null, theme, wallpaper);
        }

        Skin(Context context, AmbientTokens.Palette theme, Wallpaper wallpaper) {
            this(context, theme, wallpaper, false);
        }

        static Skin drawer(Context context, AmbientTokens.Palette palette, Wallpaper wallpaper) {
            return new Skin(context, palette, wallpaper, true);
        }

        private Skin(Context context, AmbientTokens.Palette theme, Wallpaper wallpaper, boolean drawer) {
            desktop=null;
            this.drawer=drawer;
            Adaptive auto=theme==null?Adaptive.forWallpaper(wallpaper):null;
            tvSheet=drawer && context instanceof HomeActivity && ((HomeActivity)context).immersiveApps();
            insetFrame=tvSheet && DrawerGlass.inset(context);
            int custom=tvSheet ? DrawerGlass.custom(context) : 0;
            light = custom!=0 ? !DrawerGlass.dark(custom) : theme == null ? auto.light : !theme.dark;
            tint=custom!=0 ? custom : DrawerGlass.preset(theme,auto!=null?auto.canvas:0);
            int neutral = light ? 0xffefefed : 0xff292927;
            int themeColor = theme == null ? auto.canvas : light ? theme.surface : theme.shade;
            int wallpaperColor = wallpaper == null || wallpaper.color == null ? neutral : wallpaper.color;
            drawerTone = theme==null ? auto.canvas : theme.canvas;
            int material = drawer ? drawerTone : auto != null ? auto.canvas : mix(neutral, themeColor, .74f);
            base = drawer || auto != null ? material : restrained(mix(material, wallpaperColor, .13f), light);
            ink = custom!=0 ? (light?0xff112c45:0xfff5f8ff) : theme!=null ? theme.textPrimary : auto.ink;
            muted = tvSheet ? ink : theme!=null ? theme.textSecondary : auto.muted;
            ring = tvSheet ? (light?0xff26394a:0xffeef6ff) : theme!=null ? theme.focusRing : auto.active;
            edge = drawer ? AmbientTokens.translucent(ink,14) : light ? 0x36ffffff : 0x46e9e9e5;
            button = light ? 0x40ffffff : 0x19ffffff;
            selected = light ? 0x91ffffff : 0x24ffffff;
            focus = light ? 0xeaffffff : theme != null && theme.dark ? 0x14ffffff : 0x24ffffff;
            wallpaperImage = wallpaper == null ? null : wallpaper.image;
            drawerImage = drawer && wallpaper != null && wallpaper.detail != null
                    ? wallpaper.detail : wallpaperImage;
            softened = wallpaperImage == null ? null : soften(wallpaperImage, light, material, drawer, drawer ? readableWallpaperLimit() : 0);
            if (context != null && (softened != null || tvSheet)) {
                SharedPreferences preferences = AmbientStyle.appearancePreferences(context);
                strength = strength(preferences);
                preferences.registerOnSharedPreferenceChangeListener(strengthListener);
            }
        }

        private int transmission(Layer layer) {
            return Math.round(255 * (drawer ? AmbientTokens.DRAWER_TRANSMISSION : layer.transmission)
                    * (MAX_STRENGTH - Math.max(strength, DEFAULT_STRENGTH)) / DEFAULT_STRENGTH);
        }

        private int visibleTransmission(Layer layer) {
            return Math.round(255 * layer.wallpaperVisibility
                    * Math.max(0, DEFAULT_STRENGTH - strength) / DEFAULT_STRENGTH);
        }

        private Bitmap visibleWallpaper() {
            if (sampledVisibleWallpaper) return visibleWallpaper;
            sampledVisibleWallpaper = true;
            int limit = readableWallpaperLimit();
            int minimum = light ? limit : 0;
            int span = light ? LIGHT_HIGHLIGHT_LIMIT - limit : limit;
            int width = wallpaperImage.getWidth(), height = wallpaperImage.getHeight();
            try {
                visibleWallpaper = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError unavailable) {
                return null;
            }
            int darkest = 255, brightest = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int sample = wallpaperImage.getPixel(x, y);
                    darkest = Math.min(darkest, Math.min(Color.red(sample), Math.min(Color.green(sample), Color.blue(sample))));
                    brightest = Math.max(brightest, Math.max(Color.red(sample), Math.max(Color.green(sample), Color.blue(sample))));
                }
            }
            int sampleRange = Math.max(MIN_SAMPLE_RANGE, brightest - darkest);
            int sampleStart = clamp((darkest + brightest - sampleRange) / 2, 0, 255 - sampleRange);
            float scale = span / (float) sampleRange;
            // Stretch low-contrast wallpapers within the readable tone range.
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int sample = wallpaperImage.getPixel(x, y);
                    int red = minimum + Math.round((Color.red(sample) - sampleStart) * scale);
                    int green = minimum + Math.round((Color.green(sample) - sampleStart) * scale);
                    int blue = minimum + Math.round((Color.blue(sample) - sampleStart) * scale);
                    visibleWallpaper.setPixel(x, y, Color.rgb(red, green, blue));
                }
            }
            return visibleWallpaper;
        }

        private int readableWallpaperLimit() {
            int lower = 0, upper = 255;
            int overlay = Math.max(Color.alpha(focus), Math.max(Color.alpha(selected), Color.alpha(button)));
            double foreground = Color.luminance(muted) + .05;
            while (lower < upper) {
                int middle = (lower + upper + 1) / 2;
                int tone = light ? 255 - middle : middle;
                int color = Color.rgb(tone, tone, tone);
                if (!light) color = mix(color, Color.WHITE, overlay / 255f);
                double background = Color.luminance(color) + .05;
                if ((light ? background / foreground : foreground / background) >= 4.56) lower = middle;
                else upper = middle - 1;
            }
            return light ? 255 - lower : lower;
        }

        private static Bitmap soften(Bitmap image, boolean light, int material, boolean drawer, int limit) {
            Bitmap softened;
            try {
                softened = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
            } catch (OutOfMemoryError unavailable) {
                return null;
            }
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int color = image.getPixel(x,y);
                int bounded = drawer
                        ? mix(material, restrained(color, light ? limit : 0, light ? 255 : limit), AmbientTokens.APP_WALL)
                        : restrained(mix(material, color, light ? .33f : .35f), light ? 178 : 0, light ? 255 : 94);
                softened.setPixel(x,y,bounded);
            }
            return softened;
        }

        private static int restrained(int color, boolean light) {
            return restrained(color, light ? 220 : 0, light ? 255 : 55);
        }

        private static int restrained(int color, int minimum, int maximum) {
            return Color.rgb(clamp(Color.red(color), minimum, maximum),
                    clamp(Color.green(color), minimum, maximum), clamp(Color.blue(color), minimum, maximum));
        }

        private static int clamp(int value, int minimum, int maximum) {
            return Math.max(minimum, Math.min(value, maximum));
        }

        Drawable drawerPanel(int radius, boolean full) {
            if (full && tvSheet) {
                DrawerGlass glass = new DrawerGlass(this,drawerImage,tint,insetFrame);
                surfaces.put(glass,Boolean.TRUE);
                return glass;
            }
            Drawable surface=panel(radius,Layer.CONTROL);
            if(!full)return surface;
            // Keep wallpaper texture in the middle and carry the active hue to the edges.
            int top=mix(drawerTone,Color.WHITE,light?.48f:.05f);
            GradientDrawable veil=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{AmbientTokens.translucent(top,64),AmbientTokens.translucent(drawerTone,18),
                        AmbientTokens.translucent(drawerTone,68)});
            return new android.graphics.drawable.LayerDrawable(new Drawable[]{surface,veil});
        }

        Drawable panel(int radius, Layer layer) {
            if(desktop!=null)return chip(radius,layer==Layer.CONTROL?desktop.panel:desktop.page,Color.TRANSPARENT);
            Surface surface = new Surface(this, radius, layer);
            if (softened != null) surfaces.put(surface, Boolean.TRUE);
            return surface;
        }

        Drawable inset(int radius) {
            if(desktop!=null)return chip(radius,desktop.card,Color.TRANSPARENT);
            return chip(radius, light ? 0x29ffffff : 0x16000000, edge);
        }

        StateListDrawable states(int radius) {
            if(desktop!=null)return MaterialPopups.states(desktop,desktop.card,radius,Math.max(2,radius/7));
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{-android.R.attr.state_enabled}, chip(radius, button, Color.TRANSPARENT));
            states.addState(new int[]{android.R.attr.state_pressed}, chip(radius, focus, ink));
            states.addState(new int[]{android.R.attr.state_focused}, chip(radius, focus, ring, 2));
            states.addState(new int[]{android.R.attr.state_selected}, chip(radius, selected, edge));
            states.addState(new int[0], chip(radius, button, edge));
            return states;
        }

        ColorStateList textColors() {
            return new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                    new int[]{muted, ink});
        }

        void toggle(CompoundButton view) {
            ColorStateList colors = new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ring, muted});
            if (view instanceof Switch) {
                Switch toggle = (Switch) view;
                toggle.setThumbTintList(colors);
                toggle.setTrackTintList(ColorStateList.valueOf(AmbientTokens.translucent(muted, 42)));
            } else view.setButtonTintList(colors);
        }

        void control(View view, int radius) {
            if(desktop!=null){
                view.setBackground(MaterialPopups.states(view.getContext(),desktop,desktop.card));
                view.setStateListAnimator(null);
                view.setElevation(0);
            }else view.setBackground(states(radius));
            view.setDefaultFocusHighlightEnabled(false);
            if (!(view instanceof TextView)) return;
            TextView label = (TextView) view;
            label.setBackgroundTintList(null);
            label.setTextColor(textColors());
            label.setCompoundDrawableTintList(label.getTextColors());
            recolorSubtitle(label, muted);
            if (label instanceof CompoundButton) toggle((CompoundButton) label);
        }
    }

    /** A page holds only weak view keys, so switching categories releases the removed rows. */
    static final class Bindings {
        private final WeakHashMap<View, Binding> views = new WeakHashMap<>();
        private Skin current;
        Bindings(Skin initial) { current = initial; }

        void bind(View view, Binding binding) {
            views.put(view, binding);
            binding.apply(view, current);
        }

        void update(Skin skin) {
            current = skin;
            views.forEach((view, binding) -> binding.apply(view, skin));
        }
    }

    interface Binding { void apply(View view, Skin skin); }

    static final class Subtitle extends ForegroundColorSpan {
        Subtitle(int color) { super(color); }
    }

    static void recolorSubtitle(TextView view, int color) {
        if (!(view.getText() instanceof Spanned)) return;
        SpannableString updated = new SpannableString(view.getText());
        boolean changed = false;
        for (Subtitle old : updated.getSpans(0, updated.length(), Subtitle.class)) {
            if (old.getForegroundColor() == color) continue;
            updated.setSpan(new Subtitle(color), updated.getSpanStart(old), updated.getSpanEnd(old),
                    updated.getSpanFlags(old));
            updated.removeSpan(old);
            changed = true;
        }
        if (changed) view.setText(updated);
    }

    private static GradientDrawable chip(int radius, int color, int edge) {
        return chip(radius, color, edge, 1);
    }

    private static GradientDrawable chip(int radius, int color, int edge, int line) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(radius);
        drawable.setColor(color);
        if (edge != Color.TRANSPARENT) drawable.setStroke(line, edge);
        return drawable;
    }

    private static int mix(int first, int second, float amount) {
        return Color.rgb(Math.round(AmbientMotion.mix(Color.red(first), Color.red(second), amount)),
                Math.round(AmbientMotion.mix(Color.green(first), Color.green(second), amount)),
                Math.round(AmbientMotion.mix(Color.blue(first), Color.blue(second), amount)));
    }

    private static final class Surface extends Drawable {
        private final Skin skin;
        private final int radius;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final BitmapShader wallpaper;
        private final Matrix sampleMatrix = new Matrix();
        private BitmapShader visibleWallpaper;
        private Bitmap drawerTexture;
        private int renderedStrength = -1;
        private final Paint frost = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Layer layer;
        private int alpha = 255;

        Surface(Skin skin, int radius, Layer layer) {
            this.skin = skin;
            this.radius = radius;
            this.layer = layer;
            wallpaper = skin.softened == null ? null
                    : new BitmapShader(skin.softened, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            if (wallpaper == null) return;
            float scale = Math.max(bounds.width() / (float) skin.softened.getWidth(),
                    bounds.height() / (float) skin.softened.getHeight());
            sampleMatrix.setScale(scale, scale);
            sampleMatrix.postTranslate(bounds.exactCenterX() - scale * skin.softened.getWidth() / 2,
                    bounds.exactCenterY() - scale * skin.softened.getHeight() / 2);
            wallpaper.setLocalMatrix(sampleMatrix);
            if (visibleWallpaper != null) visibleWallpaper.setLocalMatrix(sampleMatrix);
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty() || alpha == 0) return;
            int saved = alpha == 255 ? -1 : canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom, alpha);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(skin.base);
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
            if (wallpaper != null) {
                if (skin.drawer && radius == 0) {
                    drawFrost(canvas, bounds);
                } else {
                    paint.setAlpha(skin.transmission(layer));
                    paint.setShader(wallpaper);
                    canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
                    paint.setShader(null);
                    int detail = skin.visibleTransmission(layer);
                    if (detail > 0) drawVisibleWallpaper(canvas, bounds, detail);
                }
            }
            if (radius > 0) {
                paint.setColor(skin.edge);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                canvas.drawRoundRect(bounds.left + .5f, bounds.top + .5f, bounds.right - .5f, bounds.bottom - .5f,
                        radius, radius, paint);
            }
            if (saved != -1) canvas.restoreToCount(saved);
        }

        // Only the full-screen drawer sees the finer wallpaper. The launcher stays hidden.
        private void drawFrost(Canvas canvas, Rect bounds) {
            int strength = skin.strength;
            if (renderedStrength != strength) {
                renderedStrength = strength;
                drawerTexture = null;
                if (strength == MAX_STRENGTH) return;
                Bitmap src = skin.drawerImage;
                float t = strength / (float) MAX_STRENGTH;
                float scale = (float) Math.pow(2, -6f * t);
                int w = Math.max(1, Math.round(src.getWidth() * scale));
                int h = Math.max(1, Math.round(src.getHeight() * scale));
                try {
                    // Halve in steps so high-frequency artwork does not alias at high frost.
                    while (src.getWidth() > 2 * w && src.getHeight() > 2 * h) {
                        src = Bitmap.createScaledBitmap(src, src.getWidth()/2, src.getHeight()/2, true);
                    }
                    drawerTexture = Bitmap.createScaledBitmap(src, w, h, true);
                } catch (OutOfMemoryError unavailable) {
                    drawerTexture = skin.wallpaperImage;
                }
                // Map the full source range into a readable band instead of clipping
                // every shadow to the same pale colour. The theme remains below it.
                int limit = skin.readableWallpaperLimit();
                int low = skin.light ? limit : 0;
                float gain = (skin.light ? 255 - limit : limit) / 255f;
                frost.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{
                        gain,0,0,0,low, 0,gain,0,0,low, 0,0,gain,0,low, 0,0,0,1,0
                }));
                frost.setAlpha(Math.round(255 * (.94f - .30f * t - .64f * t * t)));
            }
            if (drawerTexture != null) canvas.drawBitmap(drawerTexture, null, bounds, frost);
        }

        private void drawVisibleWallpaper(Canvas canvas, Rect bounds, int detail) {
            if (visibleWallpaper == null) {
                Bitmap sample = skin.visibleWallpaper();
                if (sample == null) return;
                visibleWallpaper = new BitmapShader(sample, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                visibleWallpaper.setLocalMatrix(sampleMatrix);
            }
            paint.setShader(visibleWallpaper);
            paint.setAlpha(detail);
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
            paint.setShader(null);
        }

        @Override public void getOutline(Outline outline) { outline.setRoundRect(getBounds(), radius); }
        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public int getAlpha() { return alpha; }
        @Override public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static int buttonRadius(Context context) {
        AmbientStyle style = AmbientStyle.from(context);
        return style == null ? SettingsUi.dp(context, 14) : style.tokens.px(AmbientTokens.CARD_RADIUS);
    }

    static int dialogRadius(Context context) { return SettingsUi.dp(context, GlassMenu.PANEL_RADIUS); }

    static void bindLabel(Context context, TextView label, boolean muted) {
        if (context instanceof HomeActivity) {
            ((HomeActivity) context).bindControl(label,
                    (view, skin) -> ((TextView) view).setTextColor(muted ? skin.muted : skin.ink));
        }
    }

    private AmbientControlGlass() {}
}
