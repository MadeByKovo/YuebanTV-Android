package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmbientControlGlassTest {
    @Test public void drawerRemainsReadableAcrossThemesAndStrengths() {
        Context context = RuntimeEnvironment.getApplication();
        java.util.Set<Integer> tones = new java.util.HashSet<>();
        for (AmbientTokens.Palette palette : AmbientTokens.Palette.values()) {
            for (int color : new int[]{Color.WHITE, Color.BLACK}) {
                Bitmap image = Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
                image.eraseColor(color);
                AmbientControlGlass.Skin drawer = AmbientControlGlass.Skin.drawer(context, palette,
                        new AmbientControlGlass.Wallpaper(image));
                assertEquals(palette!=AmbientTokens.Palette.MIDNIGHT,drawer.light);
                assertEquals(palette.textPrimary,drawer.ink);
                assertEquals(palette.focusRing,drawer.ring);
                Drawable sheet = drawer.panel(0, AmbientControlGlass.Layer.CONTROL);
                java.util.Set<Integer> samples = new java.util.HashSet<>();
                for (int strength : new int[]{0,25,50,100}) {
                    AmbientControlGlass.setStrength(context,strength);
                    int pixel = render(sheet,Color.TRANSPARENT);
                    samples.add(pixel);
                    if (strength==100 && color==Color.BLACK) tones.add(pixel);
                    assertTrue(contrast(drawer.ink,pixel)>=4.5);
                    assertTrue(contrast(drawer.muted,pixel)>=4.5);
                    assertTrue(contrast(drawer.ring,pixel)>=3);
                }
                if (color==Color.WHITE) assertTrue(samples.size()>=3);
            }
        }
        assertEquals(4,tones.size());
    }

    @Test public void adaptiveAndFixedDrawersKeepTextAndFocusContrast() {
        Context context=RuntimeEnvironment.getApplication();
        for(int color:new int[]{Color.BLACK,Color.WHITE,0xff264175,0xffd7edb9,0xffd49577}){
            Bitmap image=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
            image.eraseColor(color);
            AmbientControlGlass.Wallpaper sample=new AmbientControlGlass.Wallpaper(image);
            for(int i=0;i<=4;i++){
                AmbientTokens.Palette p=i==0?null:AmbientTokens.Palette.values()[i-1];
                AmbientControlGlass.Skin skin=AmbientControlGlass.Skin.drawer(context,p,sample);
                if(i==0){
                    AmbientControlGlass.Adaptive auto=AmbientControlGlass.Adaptive.forWallpaper(sample);
                    assertEquals(auto.light,skin.light);assertEquals(auto.active,skin.ring);
                    assertEquals(auto.ink,skin.ink);
                }
                Drawable panel=skin.drawerPanel(0,true);
                for(int strength:new int[]{0,25,50,75,100}){
                    AmbientControlGlass.setStrength(context,strength);
                    Bitmap frame=Bitmap.createBitmap(80,45,Bitmap.Config.ARGB_8888);
                    panel.setBounds(0,0,80,45);panel.draw(new Canvas(frame));
                    for(int y:new int[]{1,22,43}){
                        int pixel=frame.getPixel(30,y);
                        String label=i+" "+strength+" "+Integer.toHexString(pixel);
                        assertTrue(label,contrast(skin.ink,pixel)>=4.5);
                        assertTrue(label,contrast(skin.muted,pixel)>=4.5);
                        assertTrue(label,contrast(skin.ring,pixel)>=3);
                    }
                    frame.recycle();
                }
            }
            image.recycle();
        }
    }

    @Test public void explicitThemesKeepTheirToneAndContrastAcrossWallpapers() {
        Context context = RuntimeEnvironment.getApplication();
        for (int strength : new int[]{0, 25, 50, 100}) {
            AmbientControlGlass.setStrength(context, strength);
            for (AmbientTokens.Palette theme : AmbientTokens.Palette.values()) {
                for (int color : new int[]{Color.WHITE, Color.BLACK}) {
                    Bitmap image = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
                    image.eraseColor(color);
                    AmbientControlGlass.Skin skin = new AmbientControlGlass.Skin(context, theme,
                            new AmbientControlGlass.Wallpaper(image));
                    assertEquals(theme != AmbientTokens.Palette.MIDNIGHT, skin.light);
                    assertEquals(theme.textPrimary, skin.ink);
                    assertEquals(theme.textSecondary, skin.muted);
                    assertEquals(theme.focusRing, skin.ring);
                    for (AmbientControlGlass.Layer layer : AmbientControlGlass.Layer.values()) {
                        int panel = render(skin.panel(0, layer), Color.TRANSPARENT);
                        assertTrue(contrast(skin.ink, panel) >= 4.5);
                        assertTrue(theme.name() + " " + layer + " " + strength + " "
                                + contrast(skin.muted, panel), contrast(skin.muted, panel) >= 4.5);
                        Drawable button = skin.states(8);
                        int normal = render(button, panel);
                        button.setState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused});
                        int focused = render(button, panel);
                        assertNotEquals(normal, focused);
                        assertTrue(contrast(skin.ink, focused) >= 4.5);
                        double focusedContrast = contrast(skin.muted, focused);
                        assertTrue(theme.name() + " " + layer + " " + focusedContrast, focusedContrast >= 4.5);
                    }
                }
            }
        }
    }

    @Test public void strengthChangesExistingPanelsAndDialogsWithoutExposingContent() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals(50, AmbientControlGlass.strength(context));
        for (AmbientTokens.Palette palette : AmbientTokens.Palette.values()) {
            boolean light = palette != AmbientTokens.Palette.MIDNIGHT;
            Bitmap image = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
            image.eraseColor(light ? 0xff9dacae : 0xff152536);
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setColor(light ? 0xffe5c5a2 : 0xff684c32);
            new Canvas(image).drawRect(0, 0, 8, 9, paint);
            AmbientControlGlass.Wallpaper wallpaper = new AmbientControlGlass.Wallpaper(image);
            AmbientControlGlass.Skin main = new AmbientControlGlass.Skin(context, palette, wallpaper);
            AmbientControlGlass.Skin child = new AmbientControlGlass.Skin(context, palette, wallpaper);
            AmbientControlGlass.Skin previous = new AmbientControlGlass.Skin(palette, wallpaper);
            for (AmbientControlGlass.Layer layer : AmbientControlGlass.Layer.values()) {
                Drawable panel = main.panel(0, layer);
                Drawable popup = child.panel(0, layer);
                int baseline = render(previous.panel(0, layer), Color.BLUE);
                assertEquals(baseline, render(panel, Color.RED));
                assertEquals(baseline, render(popup, Color.GREEN));
                int baselineDetail = wallpaperDetail(panel);
                assertTrue(baselineDetail > 0);

                AmbientControlGlass.setStrength(context, 100);
                int solid = render(panel, Color.RED);
                assertEquals(solid, render(popup, Color.BLUE));
                assertEquals(0, wallpaperDetail(panel));

                AmbientControlGlass.setStrength(context, 0);
                int moreWallpaper = render(panel, Color.GREEN);
                int reducedFrostDetail = wallpaperDetail(panel);
                assertTrue(palette.name() + " " + layer + " " + reducedFrostDetail + "/" + baselineDetail,
                        reducedFrostDetail * 2 >= baselineDetail * 3);
                assertEquals(moreWallpaper, render(panel, Color.RED));
                assertEquals(moreWallpaper, render(popup, Color.TRANSPARENT));
                assertEquals(255, Color.alpha(moreWallpaper));
                assertEquals(palette.textPrimary, main.ink);

                AmbientControlGlass.Skin reopened = new AmbientControlGlass.Skin(context, palette, wallpaper);
                assertEquals(moreWallpaper, render(reopened.panel(0, layer), Color.RED));
                AmbientControlGlass.setStrength(context, 50);
                assertEquals(baseline, render(panel, Color.BLUE));
            }
        }
    }

    @Test public void posterDialogClearsInheritedWindowBlur() {
        try (ActivityController<HomeActivity> home = Robolectric.buildActivity(HomeActivity.class).setup()) {
            HomeActivity activity = home.get();
            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity).create();
            android.view.Window window = dialog.getWindow();
            int blurFlag = android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            window.addFlags(blurFlag);
            android.view.WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.setBlurBehindRadius(12);
            window.setAttributes(attributes);
            GlassMenu.styleControlWindow(activity, window,
                    new AmbientControlGlass.Skin(AmbientTokens.Palette.MIST, null));
            assertEquals(0, window.getAttributes().flags & blurFlag);
            assertEquals(0, window.getAttributes().getBlurBehindRadius());
        }
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void sliderSavesRemoteInputAndCanReturnToTheDefault() {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(), true);
        try (ActivityController<HomeActivity> home = Robolectric.buildActivity(HomeActivity.class).setup().visible()) {
            HomeActivity activity = home.get();
            ReflectionHelpers.callInstanceMethod(activity, "go", ClassParameter.from(String.class, "settings_all"));
            View root = activity.getWindow().getDecorView();
            java.util.ArrayList<View> controls = new java.util.ArrayList<>();
            assertTrue(root.findViewWithTag("settings:category:1").performClick());
            assertTrue(root.findViewWithTag("setting:frost-strength").performClick());
            AlertDialog popup = (AlertDialog) ShadowDialog.getLatestDialog();
            popup.getWindow().getDecorView().findViewsWithText(controls, "磨砂强度",
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            SeekBar slider = (SeekBar) controls.get(0);
            assertEquals(50, slider.getProgress());
            assertTrue(slider.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
            assertEquals(55, AmbientControlGlass.strength(activity));
            popup.dismiss();
            assertTrue(root.findViewWithTag("setting:frost-strength").performClick());
            popup = (AlertDialog) ShadowDialog.getLatestDialog();
            controls.clear();
            popup.getWindow().getDecorView().findViewsWithText(controls, "磨砂强度",
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertEquals(55, ((SeekBar) controls.get(0)).getProgress());
            assertTrue(popup.getButton(AlertDialog.BUTTON_NEUTRAL).performClick());
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(50, AmbientControlGlass.strength(activity));
        }
    }

    private static int wallpaperDetail(Drawable panel) {
        Bitmap output = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        panel.setBounds(0, 0, 60, 60);
        panel.draw(new Canvas(output));
        int left = output.getPixel(15, 30), right = output.getPixel(45, 30);
        return Math.abs(Color.red(left) - Color.red(right))
                + Math.abs(Color.green(left) - Color.green(right))
                + Math.abs(Color.blue(left) - Color.blue(right));
    }

    @Test public void wallpaperIsVisibleButUnderlyingWidgetsCannotShowThrough() {
        Bitmap wallpaper = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
        wallpaper.eraseColor(0xff22221e);
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < wallpaper.getHeight(); y++) wallpaper.setPixel(x, y, 0xff705a47);
        }
        AmbientControlGlass.Skin skin = new AmbientControlGlass.Skin(AmbientTokens.Palette.MIDNIGHT,
                new AmbientControlGlass.Wallpaper(wallpaper));
        Drawable panel = skin.panel(8, AmbientControlGlass.Layer.CONTROL);
        assertEquals(render(panel, Color.RED), render(panel, Color.GREEN));
        Bitmap picture = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
        panel.setBounds(0, 0, 160, 90);
        panel.draw(new Canvas(picture));
        int left = picture.getPixel(32, 45), right = picture.getPixel(128, 45);
        assertEquals(255, Color.alpha(left));
        assertNotEquals(left, right);
    }

    @Test public void recoloringKeepsExistingFocusAndPadding() {
        TextView button = new TextView(RuntimeEnvironment.getApplication());
        button.setFocusable(true);
        button.setPadding(9, 8, 7, 6);
        button.setText("设置");
        button.setId(View.generateViewId());
        AmbientControlGlass.Bindings views = new AmbientControlGlass.Bindings(
                skin(null, Color.BLACK));
        views.bind(button, (view, material) -> material.control(view, 8));
        button.requestFocus();
        boolean focused = button.hasFocus();
        int darkInk = button.getCurrentTextColor();
        views.update(skin(null, Color.WHITE));
        assertNotEquals(darkInk, button.getCurrentTextColor());
        assertEquals(focused, button.hasFocus());
        assertEquals(9, button.getPaddingLeft());
        assertEquals("设置", button.getText().toString());
    }

    @Test public void classicSettingsDoNotReceivePosterMaterial() {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(), false);
        try (ActivityController<HomeActivity> host = Robolectric.buildActivity(HomeActivity.class).setup()) {
            assertNotNull(AmbientControlGlass.from(host.get()).desktop);
            View settings = host.get().findViewById(android.R.id.content).findViewWithTag("material:nav-settings");
            assertNotNull(settings);
            assertTrue(settings.performClick());
            assertNotNull(AmbientControlGlass.from(host.get()).desktop);
        }
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void settingsChildrenShareWallpaperAndPaletteAcrossActivityRecreation() {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(), true);
        try (ActivityController<HomeActivity> home = Robolectric.buildActivity(HomeActivity.class).setup()) {
            int previous = AmbientStyle.selection(home.get());
            try {
                for (int palette = 0; palette < AmbientStyle.names().length; palette++) {
                    AmbientStyle.select(home.get(), palette);
                    home.recreate();
                    HomeActivity launcher = home.get();
                    AmbientControlGlass.Skin parent = AmbientControlGlass.from(launcher);
                    assertNotNull(parent);
                    android.content.Intent intent = AmbientControlGlass.child(launcher,
                            new android.content.Intent(launcher, UpdateActivity.class));
                    try (ActivityController<UpdateActivity> update =
                                 Robolectric.buildActivity(UpdateActivity.class, intent).create()) {
                        AmbientControlGlass.Skin child = AmbientControlGlass.from(update.get());
                        assertNotNull(child);
                        assertEquals(parent.ink, child.ink);
                        assertEquals(render(parent.panel(0, AmbientControlGlass.Layer.SETTINGS), Color.RED),
                                render(child.panel(0, AmbientControlGlass.Layer.SETTINGS), Color.GREEN));
                        android.app.AlertDialog dialog = SettingsUi.dialog(update.get())
                                .setTitle("版本与更新").setMessage("更新说明").create();
                        TextView message = dialog.findViewById(android.R.id.message);
                        assertEquals(child.ink, message.getCurrentTextColor());
                        dialog.dismiss();
                    }
                }
            } finally {
                AmbientStyle.select(home.get(), previous);
                AppleTvStyle.select(RuntimeEnvironment.getApplication(), false);
            }
        }
    }

    @Test public void themesStayDistinguishableWhenWallpaperCannotBeSampled() {
        java.util.Set<Integer> fills = new java.util.HashSet<>();
        for (AmbientTokens.Palette palette : AmbientTokens.Palette.values()) {
            AmbientControlGlass.Skin material = new AmbientControlGlass.Skin(palette, null);
            int fill = render(material.panel(0, AmbientControlGlass.Layer.CONTROL), Color.RED);
            assertTrue(palette.name(), fills.add(fill));
            assertEquals(fill, render(material.panel(0, AmbientControlGlass.Layer.CONTROL), Color.GREEN));
            assertTrue(contrast(material.ink, fill) >= 4.5);
            assertTrue(contrast(material.muted, fill) >= 4.5);
        }
    }

    private static AmbientControlGlass.Skin skin(AmbientTokens.Palette theme, int color) {
        Bitmap image = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        image.eraseColor(color);
        return new AmbientControlGlass.Skin(theme, new AmbientControlGlass.Wallpaper(image));
    }

    private static int render(Drawable material, int behind) {
        Bitmap image = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        image.eraseColor(behind);
        material.setBounds(0, 0, 60, 60);
        material.draw(new Canvas(image));
        return image.getPixel(30, 30);
    }

    private static double contrast(int a, int b) {
        double first = Color.luminance(a), second = Color.luminance(b);
        return (Math.max(first, second) + .05) / (Math.min(first, second) + .05);
    }
}
