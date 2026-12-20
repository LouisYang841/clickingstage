// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.content.*;
import android.media.audiofx.AudioEffect;
import android.os.Build;

// Players may announce a session when they create an AudioTrack. Keep it only
// while sync is on, including the trip to the player to start playback.
final class MusicSessions extends BroadcastReceiver {
    private final Lab host;
    private final Runnable changed;
    private boolean registered;
    int candidate;

    MusicSessions(Lab host, Runnable changed) {
        this.host = host;
        this.changed = changed;
    }

    void listen(boolean enabled) {
        if (enabled == registered) return;
        if (enabled) {
            IntentFilter filter = new IntentFilter(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
            filter.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
            if (Build.VERSION.SDK_INT >= 33)
                host.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
            else
                host.registerReceiver(this, filter);
        } else {
            host.unregisterReceiver(this);
            candidate = 0;
        }
        registered = enabled;
    }

    @Override public void onReceive(Context context, Intent intent) {
        int id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0);
        if (!registered || id <= 0) return;
        if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction())) {
            if (intent.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                    != AudioEffect.CONTENT_TYPE_MUSIC || candidate == id) return;
            candidate = id;
        } else if (AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(intent.getAction())
                && id == candidate) {
            candidate = 0;
        } else return;
        changed.run();
    }
}
