package io.github.afjk.irodori;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String MODEL = "Irodori-TTS-1.3B-MF-v5-Q8_0.gguf";
    private static final long MODEL_BYTES = 1647491296L;
    private static final String MODEL_SHA256 = "4f490910588f6ca63165a397c822f7435d438830bbcbb68b36682c96b163d507";
    private static final String[] PRESETS = {"標準", "声 A", "声 B", "声 C"};
    private static final String[] VOICES = {"none", "a", "b", "c"};
    private static final String[] VOICE_FILES = {"preset-1.voice.gguf", "preset-19.voice.gguf", "preset-73.voice.gguf"};
    private static final int INK = 0xff163332;
    private static final int TEAL = 0xff00645d;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile Process worker;
    private volatile boolean closed;
    private BufferedReader responses;
    private BufferedWriter requests;
    private int sampleRate;
    private int requestId;
    private LinearLayout content;
    private EditText input;
    private Spinner voice;
    private Button speak, stop, importModel;
    private TextView status, timing;
    private MediaPlayer player;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(INK);
        getWindow().setNavigationBarColor(INK);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        if (Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        scroll.setBackgroundColor(0xfff3f7f4);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(25), dp(24), dp(24));
        content.setFocusableInTouchMode(true);
        scroll.addView(content);
        setContentView(scroll);

        TextView title = label("いろどり読み上げ", 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        add(title, 0);
        add(label("読み上げる文章", 15), 22);
        input = new EditText(this);
        input.setTextColor(INK);
        input.setHint("読み上げたい文章を入力");
        input.setText("こんにちは。今日はどんな一日でしたか？");
        input.setTextSize(18);
        input.setGravity(Gravity.TOP);
        input.setMinLines(3);
        input.setMaxLines(7);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setBackground(surface(Color.WHITE));
        add(input, 6);

        add(label("声質", 15), 16);
        voice = new Spinner(this);
        voice.setContentDescription("声質");
        ArrayAdapter<String> voices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, PRESETS);
        voice.setAdapter(voices);
        voice.setMinimumHeight(dp(48));
        add(voice, 2);

        speak = button("読み上げる", TEAL, Color.WHITE);
        speak.setOnClickListener(view -> synthesize());
        add(speak, 12);
        stop = button("再生を停止", 0xffdcece6, INK);
        stop.setEnabled(false);
        stop.setOnClickListener(view -> finishPlayback("停止しました"));
        add(stop, 4);

        status = label("", 15);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(status, 16);
        timing = label("生成時間  —\n音声の長さ  —", 17);
        timing.setPadding(dp(14), dp(12), dp(14), dp(12));
        timing.setBackground(surface(0xffe4f0eb));
        add(timing, 8);

        importModel = button("モデルファイルを選択", 0xffdcece6, INK);
        importModel.setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            startActivityForResult(picker, 1);
        });
        add(importModel, 8);
        content.requestFocus();
        if (model().length() == MODEL_BYTES) {
            importModel.setVisibility(View.GONE);
            warmUp();
        } else {
            speak.setEnabled(false);
            status.setText("約1.65 GBの Irodori Q8_0 モデルを選択してください");
        }
    }

    private File model() { return new File(getFilesDir(), MODEL); }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1 || result != RESULT_OK || data == null || data.getData() == null) return;
        importModel.setEnabled(false);
        status.setText("モデルをコピー中…");
        executor.execute(() -> {
            File temporary = new File(getFilesDir(), MODEL + ".part");
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long size = 0;
                try (InputStream source = getContentResolver().openInputStream(data.getData());
                     OutputStream destination = new BufferedOutputStream(new FileOutputStream(temporary))) {
                    if (source == null) throw new IOException("ファイルを開けません");
                    byte[] buffer = new byte[1024 * 1024];
                    for (int count; (count = source.read(buffer)) != -1;) {
                        if (closed) throw new InterruptedIOException();
                        size += count;
                        if (size > MODEL_BYTES) throw new IOException("モデルのサイズが一致しません");
                        digest.update(buffer, 0, count);
                        destination.write(buffer, 0, count);
                    }
                }
                StringBuilder hash = new StringBuilder();
                for (byte b : digest.digest()) {
                    hash.append(Character.forDigit((b & 0xff) >> 4, 16));
                    hash.append(Character.forDigit(b & 0xf, 16));
                }
                if (size != MODEL_BYTES || !MODEL_SHA256.contentEquals(hash)) {
                    throw new IOException("指定の Irodori Q8_0 モデルを選択してください");
                }
                if (!temporary.renameTo(model())) throw new IOException("モデルを保存できません");
                runOnUiThread(() -> {
                    if (closed) return;
                    importModel.setVisibility(View.GONE);
                    warmUp();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (closed) return;
                    importModel.setEnabled(true);
                    status.setText("モデルの取り込みに失敗しました。 " + error.getMessage());
                });
            } finally {
                temporary.delete();
            }
        });
    }

    private void warmUp() {
        speak.setEnabled(false);
        status.setText("モデルを読み込み中…");
        executor.execute(() -> {
            try {
                connect();
                runOnUiThread(() -> {
                    if (closed) return;
                    speak.setEnabled(true);
                    status.setText("読み上げできます");
                });
            } catch (Exception error) {
                reportError(error);
            }
        });
    }

    private void connect() throws Exception {
        if (worker != null && worker.isAlive()) return;
        String[] command = {new File(getApplicationInfo().nativeLibraryDir, "libirodori.so").getPath(),
                "worker", model().getPath(), "--threads", "4", "--precision", "int8",
                "--add-voice", "", "--add-voice", "", "--add-voice", ""};
        for (int i = 0; i < VOICE_FILES.length; i++) {
            File file = new File(getFilesDir(), VOICE_FILES[i]);
            try (InputStream source = getAssets().open(VOICE_FILES[i]);
                 OutputStream destination = new FileOutputStream(file)) {
                byte[] buffer = new byte[8192];
                for (int count; (count = source.read(buffer)) != -1;) destination.write(buffer, 0, count);
            }
            command[8 + 2 * i] = VOICES[i + 1] + "=" + file.getPath();
        }
        Process process = new ProcessBuilder(command)
                .redirectError(new File(getCacheDir(), "worker.log")).start();
        worker = process;
        if (closed) {
            process.destroy();
            throw new InterruptedIOException();
        }
        responses = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        requests = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        JSONObject ready = response();
        if (!"ready".equals(ready.optString("type"))) throw workerError(ready);
        sampleRate = ready.getJSONObject("model").getInt("sample_rate");
    }

    private void synthesize() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            input.setError("文章を入力してください");
            return;
        }
        String selected = VOICES[voice.getSelectedItemPosition()];
        releasePlayer();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        speak.setEnabled(false);
        status.setText("音声を生成中…");
        timing.setText("生成時間  —\n音声の長さ  —");
        executor.execute(() -> {
            try {
                connect();
                String id = Integer.toString(++requestId);
                JSONObject request = new JSONObject().put("type", "synthesize").put("id", id)
                        .put("text", text).put("voice", selected).put("seed", 1);
                long start = SystemClock.elapsedRealtime();
                requests.write(request.toString());
                requests.newLine();
                requests.flush();

                File wav = new File(getCacheDir(), "speech.wav");
                int samples;
                double seconds;
                try (RandomAccessFile output = new RandomAccessFile(wav, "rw")) {
                    output.setLength(0);
                    output.seek(44);
                    while (true) {
                        JSONObject message = response();
                        if (!id.equals(message.optString("id"))) throw workerError(message);
                        String type = message.getString("type");
                        if ("chunk".equals(type)) {
                            output.write(Base64.decode(message.getString("pcm"), Base64.DEFAULT));
                        } else if ("end".equals(type)) {
                            seconds = (SystemClock.elapsedRealtime() - start) / 1000.0;
                            samples = message.getInt("samples");
                            if (samples <= 0 || output.length() != 44L + samples * 2L) {
                                throw new IOException("音声データが不完全です");
                            }
                            writeHeader(output, samples * 2, sampleRate);
                            break;
                        } else {
                            throw workerError(message);
                        }
                    }
                }
                double duration = (double) samples / sampleRate;
                runOnUiThread(() -> play(wav, seconds, duration));
            } catch (Exception error) {
                reportError(error);
            }
        });
    }

    private JSONObject response() throws Exception {
        String line = responses.readLine();
        if (line == null) throw new EOFException("音声合成エンジンが終了しました");
        return new JSONObject(line);
    }

    private IOException workerError(JSONObject message) {
        JSONObject error = message.optJSONObject("error");
        return new IOException(error == null ? "音声合成エンジンの応答を確認できません" : error.optString("message"));
    }

    private void reportError(Exception error) {
        Process process = worker;
        worker = null;
        if (process != null) process.destroy();
        android.util.Log.e("Irodori", "Synthesis failed", error);
        runOnUiThread(() -> {
            if (closed) return;
            speak.setEnabled(true);
            status.setText("処理に失敗しました。 " + error.getMessage());
        });
    }

    private void play(File wav, double seconds, double duration) {
        if (closed) return;
        timing.setText(String.format(Locale.JAPAN, "生成時間  %.2f 秒\n音声の長さ  %.2f 秒", seconds, duration));
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            try (FileInputStream input = new FileInputStream(wav)) {
                player.setDataSource(input.getFD());
            }
            player.setOnPreparedListener(media -> {
                status.setText("再生中");
                stop.setEnabled(true);
                speak.setEnabled(true);
                media.start();
            });
            player.setOnCompletionListener(media -> finishPlayback("再生が完了しました"));
            player.setOnErrorListener((media, what, extra) -> {
                finishPlayback("音声を再生できませんでした");
                return true;
            });
            player.prepareAsync();
        } catch (IOException error) {
            finishPlayback("音声を再生できませんでした");
        }
    }

    private void finishPlayback(String message) {
        releasePlayer();
        speak.setEnabled(true);
        status.setText(message);
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
        stop.setEnabled(false);
    }

    private static void writeHeader(RandomAccessFile output, int bytes, int rate) throws IOException {
        output.seek(0);
        output.writeBytes("RIFF");
        output.writeInt(Integer.reverseBytes(bytes + 36));
        output.writeBytes("WAVEfmt ");
        output.writeInt(Integer.reverseBytes(16));
        output.writeShort(Short.reverseBytes((short) 1));
        output.writeShort(Short.reverseBytes((short) 1));
        output.writeInt(Integer.reverseBytes(rate));
        output.writeInt(Integer.reverseBytes(rate * 2));
        output.writeShort(Short.reverseBytes((short) 2));
        output.writeShort(Short.reverseBytes((short) 16));
        output.writeBytes("data");
        output.writeInt(Integer.reverseBytes(bytes));
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        return view;
    }

    private Button button(String text, int background, int foreground) {
        Button view = new Button(this);
        view.setText(text);
        view.setTextColor(foreground);
        view.setBackgroundTintList(new ColorStateList(
                new int[][] {new int[] {-android.R.attr.state_enabled}, new int[0]},
                new int[] {0xffaabdb8, background}));
        view.setAllCaps(false);
        return view;
    }

    private GradientDrawable surface(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(12));
        return background;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void add(View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        content.addView(view, params);
    }

    @Override protected void onDestroy() {
        closed = true;
        releasePlayer();
        Process process = worker;
        if (process != null) process.destroy();
        executor.shutdownNow();
        super.onDestroy();
    }
}
