// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.media.*;
import android.media.projection.MediaProjection;

final class PlaybackInput {
    static final int RATE = 48000;
    private final AudioRecord record;
    short[] hop;
    private int filled;

    PlaybackInput(MediaProjection projection, boolean neural) {
        resize(neural);
        AudioPlaybackCaptureConfiguration config =
            new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .excludeUid(android.os.Process.myUid()).build();
        AudioFormat format = new AudioFormat.Builder().setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
        int min = AudioRecord.getMinBufferSize(RATE, format.getChannelMask(), format.getEncoding());
        if (min <= 0) throw new IllegalStateException("Unsupported playback capture format: " + min);
        record = new AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
            .setAudioFormat(format).setBufferSizeInBytes(Math.max(min, 8 * 960 * 2)).build();
    }

    boolean betweenFrames() { return filled == 0; }
    void resize(boolean neural) { hop = new short[neural ? 960 : 768]; }

    void start() {
        record.startRecording();
        if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
            throw new IllegalStateException("Playback capture did not start");
    }

    // Nonblocking reads let the worker quit promptly even when playback stops.
    boolean read(byte[] window) {
        int n = record.read(hop, filled, hop.length - filled, AudioRecord.READ_NON_BLOCKING);
        if (n < 0) throw new IllegalStateException("AudioRecord.read failed: " + n);
        filled += n;
        if (filled < hop.length) return false;
        filled = 0;
        PcmWindow.append(window, hop);
        return true;
    }

    void close() { record.release(); }
}
