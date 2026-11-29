package com.rokidstarter.hello;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.StorageService;

final class SpeechInput {
    private static final String ASSET = "vosk-model-small-en-us-0.15";
    private static final int SAMPLE_RATE = 16_000;
    private static final long IDLE_TIMEOUT_MILLIS = 30_000;
    private static final long NO_SIGNAL_MILLIS = 4_000;
    private static final String GRAMMAR = grammar();
    private final Context context;
    private final Runnable ready;
    private final BiConsumer<Integer, Boolean> meter;
    private final IntConsumer sourceHeard;
    private final Consumer<List<Integer>> results;
    private final Consumer<String> error;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Model model;
    private volatile Object active;

    SpeechInput(Context context, Runnable ready, BiConsumer<Integer, Boolean> meter,
            IntConsumer sourceHeard, Consumer<List<Integer>> results, Consumer<String> error) {
        this.context = context.getApplicationContext();
        this.ready = ready;
        this.meter = meter;
        this.sourceHeard = sourceHeard;
        this.results = results;
        this.error = error;
    }

    void start() {
        if (active != null) {
            return;
        }
        Object session = new Object();
        active = session;
        worker.execute(() -> listen(session));
    }

    private void listen(Object session) {
        try {
            if (model == null) {
                model = loadModel(context);
            }
            if (session != active) {
                return;
            }
            List<Integer> path = record(session);
            deliver(session, () -> results.accept(path));
        } catch (IOException | JSONException | RuntimeException | LinkageError failure) {
            android.util.Log.w("RokidCheckers", "Offline speech input failed", failure);
            deliver(session, () -> error.accept("Voice unavailable. Swipe to pick a move."));
        }
    }

    private List<Integer> record(Object session) throws IOException, JSONException {
        int minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuffer <= 0) {
            throw new IOException("16 kHz microphone input is unavailable");
        }
        short[] samples = new short[2048];
        try (Recognizer recognizer = new Recognizer(model, SAMPLE_RATE, GRAMMAR)) {
            recognizer.setMaxAlternatives(5);
            if (session != active) {
                return List.of();
            }
            AudioRecord recorder = openRecorder(Math.max(minBuffer, samples.length * Short.BYTES * 2));
            try {
                return listenForMove(session, recorder, recognizer, samples);
            } finally {
                try {
                    recorder.stop();
                } finally {
                    recorder.release();
                }
            }
        }
    }

    private List<Integer> listenForMove(Object session, AudioRecord recorder, Recognizer recognizer,
            short[] samples) throws IOException, JSONException {
        report(session, ready);
        MoveSpeech.Command command = new MoveSpeech.Command();
        long started = SystemClock.elapsedRealtime();
        long lastSpeech = started;
        long lastMeter = 0;
        boolean receivedSignal = false;
        String previousPartial = "";
        while (session == active && SystemClock.elapsedRealtime() - lastSpeech < IDLE_TIMEOUT_MILLIS) {
            int count = recorder.read(samples, 0, samples.length);
            if (count <= 0) {
                throw new IOException("Microphone read failed: " + count);
            }
            long now = SystemClock.elapsedRealtime();
            int level = inputLevel(samples, count);
            receivedSignal |= level > 0;
            if (now - lastMeter >= 120) {
                lastMeter = now;
                boolean noSignal = !receivedSignal && now - started >= NO_SIGNAL_MILLIS;
                report(session, () -> meter.accept(level, noSignal));
            }
            if (recognizer.acceptWaveForm(samples, count)) {
                int previousSource = command.source();
                List<Integer> path = command.accept(transcripts(recognizer.getResult()));
                if (!path.isEmpty()) {
                    return path;
                }
                if (command.source() != previousSource) {
                    int from = command.source();
                    report(session, () -> sourceHeard.accept(from));
                    lastSpeech = now;
                }
                previousPartial = "";
            } else {
                String partial = new JSONObject(recognizer.getPartialResult())
                        .optString("partial").replace("[unk]", "").trim();
                if (!partial.isEmpty() && !partial.equals(previousPartial)) {
                    lastSpeech = now;
                }
                previousPartial = partial;
            }
        }
        if (active != session) {
            return List.of();
        }
        return command.accept(transcripts(recognizer.getFinalResult()));
    }

    private int inputLevel(short[] samples, int count) {
        long squares = 0;
        for (int i = 0; i < count; i++) {
            squares += (int) samples[i] * samples[i];
        }
        double rms = Math.sqrt(squares / (double) count);
        return Math.min(100, (int) (rms / 18));
    }

    private AudioRecord openRecorder(int bufferSize) throws IOException {
        try {
            return startRecorder(MediaRecorder.AudioSource.MIC, bufferSize, true);
        } catch (IOException | IllegalArgumentException | IllegalStateException first) {
            try {
                return startRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferSize, false);
            } catch (IOException | IllegalArgumentException | IllegalStateException second) {
                second.addSuppressed(first);
                throw second;
            }
        }
    }

    @SuppressLint("MissingPermission") // The activity checks RECORD_AUDIO before starting a session.
    private AudioRecord startRecorder(int source, int bufferSize, boolean preferBuiltIn)
            throws IOException {
        AudioRecord recorder = new AudioRecord(source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, bufferSize);
        boolean started = false;
        try {
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IOException("Microphone could not be initialized");
            }
            if (preferBuiltIn) {
                AudioManager audio = context.getSystemService(AudioManager.class);
                for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                    if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                        recorder.setPreferredDevice(device);
                        break;
                    }
                }
            }
            recorder.startRecording();
            started = recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING;
            if (!started) {
                throw new IOException("Microphone could not start");
            }
            return recorder;
        } finally {
            if (!started) {
                recorder.release();
            }
        }
    }

    private void report(Object session, Runnable callback) {
        main.post(() -> {
            if (active == session) {
                callback.run();
            }
        });
    }

    private void deliver(Object session, Runnable callback) {
        main.post(() -> {
            if (active == session) {
                active = null;
                callback.run();
            }
        });
    }

    private static synchronized Model loadModel(Context context) throws IOException {
        return new Model(StorageService.sync(context, ASSET, "voice"));
    }

    private static List<String> transcripts(String json) throws JSONException {
        JSONObject result = new JSONObject(json);
        JSONArray alternatives = result.optJSONArray("alternatives");
        if (alternatives == null || alternatives.length() == 0) {
            return List.of(result.optString("text"));
        }
        List<String> texts = new ArrayList<>(alternatives.length());
        for (int i = 0; i < alternatives.length(); i++) {
            texts.add(alternatives.getJSONObject(i).optString("text"));
        }
        return texts;
    }

    private static String grammar() {
        String[] letters = {"a", "b", "c", "d", "e", "f", "g", "h"};
        String[] phonetic = {"alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel"};
        String[] numbers = {"one", "two", "three", "four", "five", "six", "seven", "eight"};
        JSONArray entries = new JSONArray();
        for (int i = 0; i < 8; i++) {
            for (int rank = 0; rank < numbers.length; rank++) {
                String number = numbers[rank];
                String square = letters[i] + " " + number;
                String spoken = phonetic[i] + " " + number;
                String reverse = number + " " + letters[i];
                String spokenReverse = number + " " + phonetic[i];
                entries.put("move from " + square + " to " + square + " then " + square);
                entries.put("move " + spoken + " to " + spoken + " then " + spoken);
                entries.put("move " + reverse + " to " + spoken + " then " + reverse);
                entries.put("move " + spokenReverse + " to " + square + " then " + spokenReverse);
                entries.put(square + " to " + reverse);
                entries.put(spoken + " to " + spokenReverse);
            }
        }
        entries.put("[unk]");
        return entries.toString();
    }

    boolean isListening() {
        return active != null;
    }

    void stop() {
        active = null;
    }

    void close() {
        stop();
        worker.execute(() -> {
            if (model != null) {
                model.close();
            }
        });
        worker.shutdown();
    }
}
