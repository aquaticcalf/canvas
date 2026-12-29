package dev.bloodnative.tour;

import android.os.Environment;
import java.io.File;
import org.robolectric.annotation.*;

/** The phone's shared storage: a plain folder that the app may or may not be allowed to use. */
@Implements(Environment.class)
public class Disk {
    static boolean allowed;
    static File shared;
    @Implementation protected static boolean isExternalStorageManager() { return allowed; }
    @Implementation protected static File getExternalStorageDirectory() { return shared; }
}
