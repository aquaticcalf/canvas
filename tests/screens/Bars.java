package dev.bloodnative.tour;

import android.view.WindowInsets;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowViewRootImpl;

/** Says how tall the phone's own bars are, which Robolectric leaves at nothing. */
@Implements(className = "android.view.ViewRootImpl", isInAndroidSdk = false)
public class Bars extends ShadowViewRootImpl {
    static WindowInsets now = new WindowInsets.Builder().build();
    @Implementation protected WindowInsets getWindowInsets(boolean force) { return now; }
}
