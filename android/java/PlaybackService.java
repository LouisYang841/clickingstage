// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.*;
import android.os.*;

// The private service and activity run in one process. A local binder associates
// one consent result with one request, even if the user cancels during startup.
public final class PlaybackService extends Service {
    private static final String CHANNEL = "playback";
    private MediaProjection projection;
    private Request current;
    private final MediaProjection.Callback revoked = new MediaProjection.Callback() {
        @Override public void onStop() { finish(); }
    };

    static final class Request extends Binder {
        private Music owner;
        private Intent consent;
        private PlaybackService service;

        Request(Music owner, Intent consent) {
            this.owner = owner;
            this.consent = consent;
        }

        void start(Lab host) {
            Bundle extras = new Bundle();
            extras.putBinder("request", this);
            host.startForegroundService(new Intent(host, PlaybackService.class).putExtras(extras));
        }

        void cancel() {
            owner = null;
            consent = null;
            if (service != null) service.finish();
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || "stop".equals(intent.getAction())) {
            finish();
            return START_NOT_STICKY;
        }
        Request request = (Request) intent.getExtras().getBinder("request");
        if (request == null || request.owner == null) {
            if (current == null) stopSelf(startId);
            return START_NOT_STICKY;
        }
        current = request;
        request.service = this;
        try {
            NotificationManager notifications = getSystemService(NotificationManager.class);
            String title = request.owner.label(R.string.music);
            notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, title, NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, PlaybackService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
            Notification notice = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title)
                .setContentText(request.owner.label(R.string.playback_active))
                .setOngoing(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,
                    request.owner.label(R.string.playback_stop), stop).build()).build();
            startForeground(24, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            projection = getSystemService(MediaProjectionManager.class)
                .getMediaProjection(Activity.RESULT_OK, request.consent);
            request.consent = null;
            if (projection == null) throw new IllegalStateException("MediaProjection unavailable");
            projection.registerCallback(revoked, new Handler(getMainLooper()));
            request.owner.ready(request, projection);
        } catch (RuntimeException ex) {
            if (request.owner != null) request.owner.failed(ex);
            finish();
        }
        return START_NOT_STICKY;
    }

    private void finish() {
        release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void release() {
        Request old = current;
        current = null;
        if (projection != null) {
            projection.unregisterCallback(revoked);
            projection.stop();
            projection = null;
        }
        if (old != null) {
            old.service = null;
            if (old.owner != null) old.owner.ended(old);
        }
    }

    @Override public void onDestroy() {
        release();
        super.onDestroy();
    }
}
