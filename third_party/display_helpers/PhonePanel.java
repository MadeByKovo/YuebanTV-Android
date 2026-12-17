// Runs under app_process via the USB-activated phone HDMI helper.
import android.os.IBinder;



public final class PhonePanel {
    public static void main(String[] args) throws ReflectiveOperationException {
        if (args.length != 2 || !(args[1].equals("on") || args[1].equals("off"))) {
            throw new IllegalArgumentException("Expected physical panel ID and on/off");
        }
        Class<?> display = Class.forName("com.genymobile.scrcpy.wrappers.DisplayControl");
        Class<?> surface = Class.forName("com.genymobile.scrcpy.wrappers.SurfaceControl");
        IBinder token = (IBinder) display.getMethod("getPhysicalDisplayToken", long.class)
                .invoke(null, Long.parseLong(args[0]));
        if (token == null || !Boolean.TRUE.equals(surface.getMethod("setDisplayPowerMode", IBinder.class, int.class)
                .invoke(null, token, args[1].equals("on") ? 2 : 0))) {
            throw new IllegalStateException("Could not set physical panel power");
        }
    }
}
