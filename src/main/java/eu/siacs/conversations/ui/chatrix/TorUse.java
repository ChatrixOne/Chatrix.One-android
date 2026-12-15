package eu.siacs.conversations.ui.chatrix;

import android.content.Context;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import eu.siacs.conversations.AppSettings;
import eu.siacs.conversations.BuildConfig;
import eu.siacs.conversations.Config;
import eu.siacs.conversations.entities.Account;
import eu.siacs.conversations.persistance.DatabaseBackend;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Chatrix.One: whether the user's traffic goes through Tor, for our own network requests (link
 * previews, update check), which must then not go out directly and reveal the user's IP.
 *
 * <p>Upstream connects an account through Tor when "Connect via Tor" is on <em>or</em> the
 * account is on an .onion server (XmppConnection: {@code useTor = setting || account.isOnion()}).
 * Checking only the setting missed the second case (audit 2026-12-15, S3c-1). An account counts
 * unless the user switched it off; a temporarily disabled one still counts (fail closed: whoever
 * has an .onion account wants their IP hidden).
 */
public final class TorUse {

    private TorUse() {}

    /** Reads the accounts from the database: call on a background thread. */
    @WorkerThread
    public static boolean inUse(final Context context) {
        if (new AppSettings(context).isUseTor()) {
            return true;
        }
        try {
            final List<String> servers = new ArrayList<>();
            for (final var account : DatabaseBackend.getInstance(context).getAccountWithOptions()) {
                if (!account.isOptionSet(Account.OPTION_DISABLED)) {
                    servers.add(account.jid().getDomain().toString());
                }
            }
            return inUse(false, servers);
        } catch (final RuntimeException e) {
            if (BuildConfig.DEBUG) {
                throw e; // most likely our own bug: crash loudly while developing
            }
            Log.w(Config.LOGTAG, "could not read accounts, treating Tor as in use", e);
            return true; // fail closed: no direct request when unsure
        }
    }

    static boolean inUse(final boolean torSetting, final Collection<String> accountServers) {
        if (torSetting) {
            return true;
        }
        for (final String server : accountServers) {
            if (isOnion(server)) {
                return true;
            }
        }
        return false;
    }

    /** Like upstream's Account.isOnion, but also for upper case and a trailing dot. */
    static boolean isOnion(@Nullable final String server) {
        if (server == null) {
            return false;
        }
        String s = server.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s.endsWith(".onion");
    }
}
