package eu.siacs.conversations.ui.chatrix;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.NotificationManagerCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import eu.siacs.conversations.R;

/**
 * Chatrix.One: on Android 14+ an incoming call only takes over the locked screen with the
 * "Full screen notifications" special access, and installs outside the Play Store come with it
 * off, again after every update (user's phone, 2026-12-14). The app cannot turn it on itself, so
 * on start it asks once per install or update: Allow opens Android's page with the one switch,
 * Cancel waits for the next update.
 *
 * <p>The activity owns one instance and calls {@link #showIfNeeded} with its other start-up
 * prompts; it is called again on every return to the chat list, so it never stacks a second
 * dialog. Upstream texts only (pref_fullscreen_notification, its summary, allow, cancel).
 */
public final class FullScreenCallNote {

    static final String PREF_SHOWN_FOR = "chatrix_fullscreen_note_shown_for";

    /** Nothing saved yet; never a real lastUpdateTime, and not the 0 of an unknown one. */
    static final long NEVER = -1L;

    @Nullable private AlertDialog dialog;

    /**
     * Whether to ask: Android 14+, the access is off, notifications as such are allowed (else
     * Android's own notification prompt comes first, and the note on a later start), and not
     * yet asked for this install or update ({@code updatedAt} = the package's lastUpdateTime).
     */
    static boolean shouldShow(
            final int sdk,
            final boolean canUseFullScreen,
            final boolean notificationsEnabled,
            final long updatedAt,
            final long shownFor) {
        return sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && !canUseFullScreen
                && notificationsEnabled
                && updatedAt != shownFor;
    }

    /** Shows the dialog when {@link #shouldShow}; true if it is on screen now. */
    public boolean showIfNeeded(
            @NonNull final Activity activity, @NonNull final SharedPreferences preferences) {
        if (dialog != null && dialog.isShowing()) {
            return true;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                || activity.isFinishing()) {
            return false;
        }
        final long updatedAt = updatedAt(activity);
        if (!shouldShow(
                Build.VERSION.SDK_INT,
                canUseFullScreen(activity),
                NotificationManagerCompat.from(activity).areNotificationsEnabled(),
                updatedAt,
                preferences.getLong(PREF_SHOWN_FOR, NEVER))) {
            return false;
        }
        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity);
        builder.setTitle(R.string.pref_fullscreen_notification);
        builder.setMessage(R.string.pref_fullscreen_notification_summary);
        builder.setPositiveButton(R.string.allow, (d, which) -> openSettings(activity));
        builder.setNegativeButton(R.string.cancel, null);
        // any way out (Allow, Cancel, Back) counts as asked, until the next update
        builder.setOnDismissListener(
                d -> {
                    preferences.edit().putLong(PREF_SHOWN_FOR, updatedAt).apply();
                    dialog = null;
                });
        dialog = builder.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        return true;
    }

    @RequiresApi(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private static boolean canUseFullScreen(final Activity activity) {
        final NotificationManager manager = activity.getSystemService(NotificationManager.class);
        return manager == null || manager.canUseFullScreenIntent(); // no manager: never nag
    }

    /** The install or last update time; 0 if unknown (then it asks once, not on every start). */
    private static long updatedAt(final Activity activity) {
        try {
            return activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0)
                    .lastUpdateTime;
        } catch (final PackageManager.NameNotFoundException e) {
            return 0L;
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private static void openSettings(final Activity activity) {
        final Intent intent = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT);
        intent.setData(Uri.parse("package:" + activity.getPackageName()));
        try {
            activity.startActivity(intent);
        } catch (final ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.unsupported_operation, Toast.LENGTH_SHORT).show();
        }
    }
}
