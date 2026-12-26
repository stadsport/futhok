package dev.flowtype.ime;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The phone's text-to-speech app, for {@link TranslatorSpeaker}: the one chosen in Android's settings if
 * it is open to other apps, which Samsung's isn't, and otherwise usually Google's. Other sound gets quieter while it reads. Calls to it can take long, so they are made off the main thread.
 */
public final class PhoneSpeech implements TranslatorSpeaker.Engine {
    private static final AudioAttributes SPEECH = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private final Context mContext;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final AudioManager mAudio;
    private Connection mConnection;

    public PhoneSpeech(final Context context) {
        mContext = context;
        mAudio = context.getSystemService(AudioManager.class);
    }

    @Override
    public void open(final Consumer<List<TranslatorSpeaker.Voice>> onVoices) {
        close();
        mConnection = new Connection(onVoices);
    }

    @Override
    public void speak(final String voice, final List<String> pieces, final Consumer<TranslatorSpeaker.End> onEnd) {
        if (mConnection != null) mConnection.speak(voice, pieces, onEnd);
    }

    @Override
    public void stop() {
        if (mConnection != null) mConnection.stop();
    }

    @Override
    public void close() {
        if (mConnection != null) mConnection.close();
        mConnection = null;
    }

    /** Opens the page where that app downloads its voices, which isn't in Futhok's hands. */
    public boolean openDownloads() {
        final String app = mConnection == null ? null : mConnection.mSpeech.getDefaultEngine();
        if (app == null) return false;
        try {
            mContext.startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                    .setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private final class Connection {
        private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
        private final TextToSpeech mSpeech;
        private AudioFocusRequest mFocus;
        /** Names the last piece of the text that is being read. */
        private int mNumber;
        private Consumer<TranslatorSpeaker.End> mOnEnd;

        Connection(final Consumer<List<TranslatorSpeaker.Voice>> onVoices) {
            // It may answer before the constructor returns, so the answer waits its turn.
            mSpeech = new TextToSpeech(mContext, status -> mMain.post(() -> {
                if (mConnection != this) return;
                mWorker.execute(() -> {
                    final List<TranslatorSpeaker.Voice> voices =
                            status == TextToSpeech.SUCCESS ? voices() : List.of();
                    mMain.post(() -> {
                        if (mConnection == this) onVoices.accept(voices);
                    });
                });
            }));
            mSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(final String id) {}
                @Override public void onDone(final String id) { ended(id, TranslatorSpeaker.End.DONE); }
                @Override @Deprecated public void onError(final String id) { onError(id, TextToSpeech.ERROR); }
                @Override public void onError(final String id, final int code) { ended(id, end(code)); }
            });
        }

        /**
         * These mean that the voice was still to be downloaded or isn't offline at all. Google's app says
         * ERROR_SYNTHESIS when it may not go online for it.
         */
        private TranslatorSpeaker.End end(final int error) {
            return switch (error) {
                case TextToSpeech.ERROR_NOT_INSTALLED_YET, TextToSpeech.ERROR_SYNTHESIS,
                        TextToSpeech.ERROR_NETWORK, TextToSpeech.ERROR_NETWORK_TIMEOUT -> TranslatorSpeaker.End.NO_VOICE;
                default -> TranslatorSpeaker.End.FAILED;
            };
        }

        private boolean isInstalled(final android.speech.tts.Voice voice) {
            final Set<String> features = voice.getFeatures();
            return features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
        }

        private List<TranslatorSpeaker.Voice> voices() {
            final List<TranslatorSpeaker.Voice> out = new ArrayList<>();
            try {
                final android.speech.tts.Voice chosen = mSpeech.getDefaultVoice();
                final Set<android.speech.tts.Voice> all = mSpeech.getVoices();
                if (all == null) return out;
                for (final android.speech.tts.Voice voice : all) {
                    out.add(new TranslatorSpeaker.Voice(voice.getName(), voice.getLocale(),
                            voice.isNetworkConnectionRequired(), isInstalled(voice),
                            voice.getQuality(),
                            chosen != null && voice.getName().equals(chosen.getName())));
                }
            } catch (RuntimeException e) {
                // Some of these apps fail on this; then there are no voices to use.
            }
            return out;
        }

        void speak(final String name, final List<String> pieces, final Consumer<TranslatorSpeaker.End> onEnd) {
            final int number = ++mNumber;
            mOnEnd = onEnd;
            takeFocus();
            mWorker.execute(() -> {
                final TranslatorSpeaker.End failed = start(name, pieces, number);
                if (failed != null) ended(id(number, true), failed);
            });
        }

        /** Null if it reads. */
        @SuppressWarnings("deprecation") // nothing newer says "only on this phone"
        private TranslatorSpeaker.End start(final String name, final List<String> pieces, final int number) {
            try {
                android.speech.tts.Voice voice = null;
                for (final android.speech.tts.Voice v : mSpeech.getVoices()) {
                    if (v.getName().equals(name)) voice = v;
                }
                // Without this voice it would read with another, which may need a connection.
                if (voice == null || voice.isNetworkConnectionRequired() || !isInstalled(voice)
                        || mSpeech.setVoice(voice) != TextToSpeech.SUCCESS) {
                    return TranslatorSpeaker.End.NO_VOICE;
                }
                mSpeech.setAudioAttributes(SPEECH);
                // Google's app sends the text to its servers for a voice that isn't downloaded, even one
                // that needs no connection. With this it fails instead.
                final Bundle offline = new Bundle();
                offline.putString(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS, "true");
                for (int i = 0; i < pieces.size(); i++) {
                    final int queue = i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
                    if (mSpeech.speak(pieces.get(i), queue, offline,
                            id(number, i == pieces.size() - 1)) != TextToSpeech.SUCCESS) {
                        return TranslatorSpeaker.End.FAILED;
                    }
                }
                return null;
            } catch (RuntimeException e) {
                return TranslatorSpeaker.End.FAILED;
            }
        }

        private String id(final int number, final boolean last) {
            return number + (last ? " last" : " more");
        }

        /** A piece was read or failed, said on any thread. */
        private void ended(final String id, final TranslatorSpeaker.End end) {
            final boolean well = end == TranslatorSpeaker.End.DONE;
            mMain.post(() -> {
                final boolean last = id(mNumber, true).equals(id);
                if (mOnEnd == null || !(last || (!well && id(mNumber, false).equals(id)))) return;
                final Consumer<TranslatorSpeaker.End> onEnd = mOnEnd;
                if (!well) stop();
                mOnEnd = null;
                giveFocus();
                onEnd.accept(end);
            });
        }

        void stop() {
            mNumber++;
            mOnEnd = null;
            giveFocus();
            mWorker.execute(() -> {
                try {
                    mSpeech.stop();
                } catch (RuntimeException e) {
                    // The app is gone, and so is its voice.
                }
            });
        }

        void close() {
            stop();
            mWorker.execute(() -> {
                try {
                    mSpeech.shutdown();
                } catch (RuntimeException e) {
                    // It wasn't connected.
                }
            });
            mWorker.shutdown();
        }

        private void takeFocus() {
            giveFocus();
            mFocus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(SPEECH)
                    .setOnAudioFocusChangeListener(change -> {
                        // As when a call comes in.
                        if (change != AudioManager.AUDIOFOCUS_LOSS
                                && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
                        final Consumer<TranslatorSpeaker.End> onEnd = mOnEnd;
                        stop();
                        if (onEnd != null) onEnd.accept(TranslatorSpeaker.End.DONE);
                    }, mMain).build();
            mAudio.requestAudioFocus(mFocus);
        }

        private void giveFocus() {
            if (mFocus != null) mAudio.abandonAudioFocusRequest(mFocus);
            mFocus = null;
        }
    }
}
