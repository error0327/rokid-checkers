package com.rokidstarter.hello;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int MICROPHONE_REQUEST = 1;
    private static final Checkers.Level[] LEVELS = Checkers.Level.values();
    private static final int MAX_POSITION_STEPS = 4;
    private static final String POSITION_PREF = "display_position";
    private static final String SCREEN_TIME_PREF = "game_screen_time";
    private static final int[] SCREEN_TIMES = {10, 20, 30, 40, 50, 60, 0};
    private static final String MIC_DELAY_PREF = "mic_delay_seconds";
    private static final int MAX_MIC_DELAY_SECONDS = 10;
    private enum SettingsPage { MENU, POSITION, SCREEN_TIME, MIC_DELAY }
    private final ExecutorService computer = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final SwipeGate swipeGate = new SwipeGate();
    private final Handler screenHandler = new Handler(Looper.getMainLooper());
    private final Runnable releaseScreen = () ->
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    private final Runnable micCountdownTick = this::updateMicCountdown;
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            updateBattery(intent);
        }
    };
    private int levelIndex = 1;
    private int menuChoice = 1;
    private int positionSteps;
    private int screenTimeIndex;
    private int micDelaySeconds;
    private int settingsChoice;
    private SharedPreferences settings;
    private SettingsPage settingsPage;
    private FrameLayout displayPreview;
    private TextView settingValue;
    private Button[] settingsButtons;
    private Checkers.Position position;
    private Checkers.Position pendingComputerTurn;
    private Checkers.Move recent;
    private List<Checkers.Move> moves = List.of();
    private int moveIndex = -1;
    private EasyUndo easyUndo = new EasyUndo(EasyUndo.LIMIT);
    private boolean undoSelected;
    private int touchedSource = -1;
    private TextView status;
    private TextView detail;
    private Button[] menuButtons;
    private Button speak;
    private Button manual;
    private Button undoButton;
    private ProgressBar micLevel;
    private LinearLayout resultCard;
    private TextView resultMessage;
    private Button[] resultButtons;
    private int resultChoice;
    private int batteryPercent = -1;
    private TextView batteryLabel;
    private BatteryIcon batteryIcon;
    private TextView micCountdownLabel;
    private long micReopenAt;
    private int voiceSource = -1;
    private boolean voiceMode;
    private boolean foreground;
    private boolean animating;
    private BoardView board;
    private SpeechInput speech;
    private float downX;
    private float downY;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        settings = getSharedPreferences("checkers_settings", MODE_PRIVATE);
        positionSteps = Math.max(-MAX_POSITION_STEPS,
                Math.min(MAX_POSITION_STEPS, settings.getInt(POSITION_PREF, 0)));
        micDelaySeconds = Math.max(0, Math.min(MAX_MIC_DELAY_SECONDS, settings.getInt(MIC_DELAY_PREF, 5)));
        int savedScreenTime = settings.getInt(SCREEN_TIME_PREF, 30);
        screenTimeIndex = 2;
        for (int i = 0; i < SCREEN_TIMES.length; i++) {
            if (SCREEN_TIMES[i] == savedScreenTime) {
                screenTimeIndex = i;
                break;
            }
        }
        speech = new SpeechInput(this, this::showListening, this::showMicLevel,
                this::showVoiceSource, this::onSpeech, this::showVoiceError);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        if (saved != null) {
            levelIndex = saved.getInt("level", 1);
            position = readPosition(saved);
            Bundle history = saved.getBundle("easyUndo");
            if (isEasy() && history != null) {
                easyUndo = new EasyUndo(history.getInt("remaining", EasyUndo.LIMIT));
                for (int i = 0; i < EasyUndo.LIMIT; i++) {
                    Bundle entry = history.getBundle(Integer.toString(i));
                    if (entry != null) {
                        Checkers.Position snapshot = readPosition(entry);
                        if (snapshot != null) {
                            easyUndo.remember(snapshot);
                        }
                    }
                }
            }
        }
        if (position == null) {
            String page = saved == null ? "" : saved.getString("settings_page", "");
            switch (page) {
                case "MENU" -> showSettings();
                case "POSITION" -> showDisplaySettings();
                case "SCREEN_TIME" -> showScreenTime();
                case "MIC_DELAY" -> showMicDelay();
                default -> showMenu();
            }
        } else {
            showGame();
            refresh(defaultStatus());
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("level", levelIndex);
        if (settingsPage != null) {
            out.putString("settings_page", settingsPage.name());
        }
        if (position != null) {
            writePosition(out, position);
            if (isEasy()) {
                Bundle history = new Bundle();
                history.putInt("remaining", easyUndo.remaining());
                int i = 0;
                for (Checkers.Position snapshot : easyUndo.snapshots()) {
                    Bundle entry = new Bundle();
                    writePosition(entry, snapshot);
                    history.putBundle(Integer.toString(i++), entry);
                }
                out.putBundle("easyUndo", history);
            }
        }
    }

    private static Checkers.Position readPosition(Bundle bundle) {
        byte[] pieces = bundle.getByteArray("board");
        return pieces == null ? null : new Checkers.Position(pieces, bundle.getBoolean("human"),
                bundle.getInt("forced", -1), bundle.getInt("quiet"));
    }

    private static void writePosition(Bundle bundle, Checkers.Position saved) {
        bundle.putByteArray("board", saved.board);
        bundle.putBoolean("human", saved.humanTurn);
        bundle.putInt("forced", saved.forcedSquare);
        bundle.putInt("quiet", saved.quietTurns);
    }

    @Override protected void onStart() {
        super.onStart();
        Intent latest = registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (latest != null) {
            updateBattery(latest);
        }
    }

    @Override protected void onStop() {
        unregisterReceiver(batteryReceiver);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        keepGameScreenOn();
    }

    @Override protected void onPause() {
        super.onPause();
        foreground = false;
        boolean needsRefresh = voiceMode || animating;
        stopVisualTransition();
        stopVoiceMode();
        releaseGameScreen();
        if (needsRefresh && position != null) {
            refresh(defaultStatus());
        }
    }

    @Override protected void onDestroy() {
        speech.close();
        computer.shutdownNow();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        }
    }

    @SuppressWarnings("deprecation") // Android 12 uses the legacy back callback.
    @Override public void onBackPressed() {
        back();
    }

    private void back() {
        if (settingsPage == SettingsPage.MENU) {
            showMenu();
        } else if (settingsPage != null) {
            finishSetting();
        } else if (position == null) {
            finish();
        } else if (animating && voiceMode) {
            toggleMic();
        } else if (voiceMode || moveIndex >= 0 || touchedSource >= 0 || undoSelected) {
            stopVoiceMode();
            keepGameScreenOn();
            moveIndex = -1;
            undoSelected = false;
            touchedSource = -1;
            refresh(defaultStatus());
        } else {
            showMenu();
        }
    }

    private void showMenu() {
        stopVisualTransition();
        stopVoiceMode();
        releaseGameScreen();
        position = null;
        pendingComputerTurn = null;
        settingsPage = null;
        displayPreview = null;
        menuChoice = levelIndex;
        LinearLayout panel = createPanel(false);
        panel.setGravity(Gravity.CENTER);
        panel.addView(label("CHECKERS", 32, true));
        panel.addView(label("Choose difficulty", 19, false));
        LinearLayout choices = new LinearLayout(this);
        LinearLayout.LayoutParams choicesSize = new LinearLayout.LayoutParams(-1, dp(54));
        choicesSize.topMargin = dp(24);
        choicesSize.bottomMargin = dp(12);
        panel.addView(choices, choicesSize);
        menuButtons = new Button[LEVELS.length + 1];
        for (int i = 0; i < LEVELS.length; i++) {
            int choice = i;
            menuButtons[i] = button(LEVELS[i].label, () -> {
                levelIndex = choice;
                startGame();
            });
            choices.addView(menuButtons[i], buttonSize());
        }
        menuButtons[LEVELS.length] = button(getString(R.string.settings), this::showSettings);
        LinearLayout.LayoutParams settingsSize = new LinearLayout.LayoutParams(dp(156), dp(44));
        settingsSize.bottomMargin = dp(12);
        panel.addView(menuButtons[LEVELS.length], settingsSize);
        detail = label("", 17, false);
        panel.addView(detail);
        panel.addView(label(getString(R.string.choose_menu_hint), 14, false));
        showMenuSelection();
    }

    private void showMenuSelection() {
        showSelection(menuButtons, menuChoice);
        detail.setText(menuChoice < LEVELS.length ? LEVELS[menuChoice].detail
                : getString(R.string.settings_summary));
    }

    private void showSettings() {
        settingsPage = SettingsPage.MENU;
        displayPreview = null;
        settingsChoice = 0;
        LinearLayout panel = createPanel(false);
        panel.setGravity(Gravity.CENTER);
        panel.addView(label(getString(R.string.settings), 28, true));
        settingsButtons = new Button[]{
                button(getString(R.string.display_position), this::showDisplaySettings),
                button(getString(R.string.screen_time_label, screenTimeText()), this::showScreenTime),
                button(getString(R.string.mic_delay_label, micDelayText()), this::showMicDelay),
                button(getString(R.string.done), this::showMenu)
        };
        for (Button control : settingsButtons) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, dp(44));
            size.topMargin = dp(8);
            panel.addView(control, size);
        }
        panel.addView(label(getString(R.string.choose_menu_hint), 15, false));
        showSelection(settingsButtons, settingsChoice);
    }

    private void finishSetting() {
        showSettings();
        settingsChoice = settingsButtons.length - 1;
        showSelection(settingsButtons, settingsChoice);
    }

    private void showDisplaySettings() {
        settingsPage = SettingsPage.POSITION;
        LinearLayout panel = createPanel(false);
        settingValue = addBoardHeader(panel, getString(R.string.display_position));
        addControlRow(panel, 36,
                button(getString(R.string.move_up), () -> adjustDisplay(positionSteps - 1)),
                button(getString(R.string.move_down), () -> adjustDisplay(positionSteps + 1)),
                button(getString(R.string.done), this::finishSetting));
        BoardView preview = new BoardView(this, square -> {});
        preview.show(Checkers.initial(), null, -1, -1);
        FrameLayout previewContent = boardWithCountdown(preview);
        displayPreview = previewContent;
        FrameLayout previewArea = new FrameLayout(this);
        panel.addView(previewArea, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout.LayoutParams previewSize = new FrameLayout.LayoutParams(-1, -1);
        previewArea.addView(previewContent, previewSize);
        panel.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int travel = displayTravel(b - t);
            if (previewSize.topMargin != travel) {
                previewSize.topMargin = travel;
                previewSize.bottomMargin = travel;
                previewContent.setLayoutParams(previewSize);
            }
            previewContent.setTranslationY(displayOffset(travel));
        });
        panel.addView(label(getString(R.string.display_adjust_hint), 15, false),
                new LinearLayout.LayoutParams(-1, dp(28)));
        updatePositionLabel();
    }

    private void adjustDisplay(int requestedSteps) {
        positionSteps = Math.max(-MAX_POSITION_STEPS, Math.min(MAX_POSITION_STEPS, requestedSteps));
        settings.edit().putInt(POSITION_PREF, positionSteps).apply();
        displayPreview.setTranslationY(displayOffset(displayPreview.getTop()));
        updatePositionLabel();
    }

    private void updatePositionLabel() {
        if (positionSteps == 0) {
            settingValue.setText(R.string.position_centered);
        } else {
            int format = positionSteps < 0 ? R.string.position_up : R.string.position_down;
            settingValue.setText(getString(format, Math.abs(positionSteps), MAX_POSITION_STEPS));
        }
    }

    private void showScreenTime() {
        showTimedSetting(SettingsPage.SCREEN_TIME, R.string.screen_time, screenTimeText(),
                this::changeScreenTime);
    }

    private void showMicDelay() {
        showTimedSetting(SettingsPage.MIC_DELAY, R.string.mic_delay, micDelayText(),
                this::changeMicDelay);
    }

    private void showTimedSetting(SettingsPage page, int title, String value,
            java.util.function.IntConsumer change) {
        settingsPage = page;
        LinearLayout panel = createPanel(false);
        panel.setGravity(Gravity.CENTER);
        panel.addView(label(getString(title), 24, true));
        settingValue = label(value, 22, true);
        panel.addView(settingValue, new LinearLayout.LayoutParams(-1, dp(50)));
        addControlRow(panel, 46,
                button(getString(R.string.previous_option), () -> change.accept(-1)),
                button(getString(R.string.next_option), () -> change.accept(1)),
                button(getString(R.string.done), this::finishSetting));
        panel.addView(label(getString(R.string.screen_time_hint), 15, false));
    }

    private String screenTimeText() {
        int seconds = SCREEN_TIMES[screenTimeIndex];
        return seconds == 0 ? getString(R.string.always_on)
                : getString(R.string.screen_seconds, seconds);
    }

    private void changeScreenTime(int direction) {
        screenTimeIndex = Math.floorMod(screenTimeIndex + direction, SCREEN_TIMES.length);
        settings.edit().putInt(SCREEN_TIME_PREF, SCREEN_TIMES[screenTimeIndex]).apply();
        settingValue.setText(screenTimeText());
    }

    private String micDelayText() {
        return micDelaySeconds == 0 ? getString(R.string.mic_delay_immediate)
                : getString(R.string.screen_seconds, micDelaySeconds);
    }

    private void changeMicDelay(int direction) {
        micDelaySeconds = Math.max(0, Math.min(MAX_MIC_DELAY_SECONDS, micDelaySeconds + direction));
        settings.edit().putInt(MIC_DELAY_PREF, micDelaySeconds).apply();
        settingValue.setText(micDelayText());
    }

    private void keepGameScreenOn() {
        if (position == null) {
            return;
        }
        screenHandler.removeCallbacks(releaseScreen);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        int seconds = SCREEN_TIMES[screenTimeIndex];
        if (seconds > 0 && !voiceMode && !animating) {
            screenHandler.postDelayed(releaseScreen, seconds * 1000L);
        }
    }

    private void releaseGameScreen() {
        screenHandler.removeCallbacks(releaseScreen);
        releaseScreen.run();
    }

    private void startGame() {
        position = Checkers.initial();
        easyUndo = new EasyUndo(EasyUndo.LIMIT);
        undoSelected = false;
        recent = null;
        moveIndex = -1;
        touchedSource = -1;
        showGame();
        refresh(defaultStatus());
        keepGameScreenOn();
    }

    private void showGame() {
        LinearLayout panel = createPanel(true);
        status = addBoardHeader(panel, LEVELS[levelIndex].label);
        speak = button(getString(R.string.mic), this::toggleMic);
        manual = button(getString(R.string.manual_move), () -> cycle(1));
        Button menu = button("Menu", this::showMenu);
        undoButton = isEasy() ? button("", this::undoLastTurn) : null;
        if (undoButton == null) {
            addControlRow(panel, 36, speak, manual, menu);
        } else {
            addControlRow(panel, 36, speak, manual, undoButton, menu);
        }
        board = new BoardView(this, this::selectSquare);
        panel.addView(boardWithCountdown(board), new LinearLayout.LayoutParams(-1, 0, 1));
        addResultCard((FrameLayout) panel.getParent());
        LinearLayout feedback = new LinearLayout(this);
        feedback.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(feedback, new LinearLayout.LayoutParams(-1, dp(28)));
        detail = label("", 15, false);
        feedback.addView(detail, new LinearLayout.LayoutParams(0, -1, 1));
        micLevel = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        micLevel.setProgressTintList(ColorStateList.valueOf(BoardView.BRIGHT));
        micLevel.setProgressBackgroundTintList(ColorStateList.valueOf(BoardView.DARK));
        micLevel.setContentDescription(getString(R.string.microphone_level));
        micLevel.setVisibility(View.GONE);
        feedback.addView(micLevel, new LinearLayout.LayoutParams(dp(52), dp(8)));
    }

    private void refresh(String message) {
        moves = position.legalMoves();
        boolean finished = moves.isEmpty() || position.quietTurns >= 80;
        boolean playerCanMove = !finished && position.humanTurn;
        if (finished) {
            stopVoiceMode();
            if (foreground) {
                keepGameScreenOn();
            }
            showResultCard();
        }
        Checkers.Move proposed = moveIndex >= 0 ? moves.get(moveIndex) : null;
        status.setText(finished ? "" : message);
        if (undoSelected) {
            detail.setText(R.string.undo_hint);
        } else if (proposed != null) {
            detail.setText(getString(R.string.proposed_move, moveLabel(proposed),
                    moveIndex + 1, moves.size()));
        } else if (finished) {
            detail.setText("");
        } else if (position.forcedSquare >= 0 && position.humanTurn) {
            detail.setText(getString(R.string.continue_jump_hint,
                    Checkers.label(position.forcedSquare)));
        } else if (position.humanTurn) {
            detail.setText(R.string.your_turn_hint);
        } else {
            detail.setText(R.string.piece_legend);
        }
        int source = proposed == null ? touchedSource : proposed.from();
        int target = proposed == null ? -1 : proposed.to();
        board.show(position, recent, source, target);
        boolean listening = speech.isListening();
        speak.setEnabled(playerCanMove || voiceMode);
        speak.setText(voiceMode ? R.string.cancel_mic : R.string.mic);
        manual.setEnabled(playerCanMove && !listening);
        if (!listening) {
            micLevel.setVisibility(View.GONE);
        }
        boolean choosingMove = proposed != null || touchedSource >= 0;
        decorate(speak, playerCanMove && !choosingMove && !undoSelected);
        decorate(manual, playerCanMove && choosingMove && !listening);
        manual.setText(proposed == null ? R.string.manual_move : R.string.confirm_move);
        if (undoButton != null) {
            undoButton.setText(getString(R.string.undo_remaining, easyUndo.remaining()));
            undoButton.setEnabled(playerCanMove && easyUndo.available());
            undoButton.setSelected(undoSelected);
            decorate(undoButton, undoSelected);
        }
        manual.setOnClickListener(v -> {
            if (moveIndex >= 0) {
                commit(moves.get(moveIndex));
            } else {
                cycle(1);
            }
        });
        if (!finished && !position.humanTurn) {
            playComputer();
        }
    }

    private String defaultStatus() {
        List<Checkers.Move> legal = position.legalMoves();
        if (legal.isEmpty() || position.quietTurns >= 80) {
            return "";
        }
        if (!position.humanTurn) {
            return "Computer is thinking…";
        }
        if (position.forcedSquare >= 0) {
            return "Continue your jump";
        }
        return legal.get(0).captured() >= 0 ? "Your turn · Capture required" : "Your turn";
    }

    private boolean playerCanMove() {
        return !animating && position != null && position.humanTurn && !moves.isEmpty()
                && position.quietTurns < 80;
    }

    private boolean isEasy() {
        return LEVELS[levelIndex] == Checkers.Level.EASY;
    }

    private void undoLastTurn() {
        if (!isEasy() || !playerCanMove() || !easyUndo.available()) {
            return;
        }
        stopVoiceMode();
        position = easyUndo.takeBack();
        recent = null;
        moveIndex = -1;
        touchedSource = -1;
        undoSelected = false;
        keepGameScreenOn();
        refresh(getString(R.string.turn_undone));
    }

    private void playComputer() {
        Checkers.Position start = position;
        if (pendingComputerTurn == start) {
            return;
        }
        pendingComputerTurn = start;
        Checkers.Level level = LEVELS[levelIndex];
        computer.execute(() -> {
            Checkers.Position next = start;
            List<Checkers.Move> steps = new ArrayList<>();
            StringBuilder path = new StringBuilder();
            do {
                Checkers.Move move = Checkers.choose(next, level, random);
                if (path.length() == 0) {
                    path.append(Checkers.label(move.from()));
                }
                path.append(" → ").append(Checkers.label(move.to()));
                steps.add(move);
                next = next.apply(move);
            } while (!next.humanTurn);
            Checkers.Position result = next;
            runOnUiThread(() -> {
                if (!isDestroyed() && position == start) {
                    pendingComputerTurn = null;
                    String message = playerCanMoveAfter(result) ? "Your turn · CPU " + path : null;
                    animateTurn(result, steps, message);
                }
            });
        });
    }

    private boolean playerCanMoveAfter(Checkers.Position next) {
        return next.quietTurns < 80 && !next.legalMoves().isEmpty();
    }

    private void cycle(int direction) {
        if (settingsPage == SettingsPage.POSITION) {
            adjustDisplay(positionSteps + direction);
        } else if (settingsPage == SettingsPage.SCREEN_TIME) {
            changeScreenTime(direction);
        } else if (settingsPage == SettingsPage.MIC_DELAY) {
            changeMicDelay(direction);
        } else if (settingsPage == SettingsPage.MENU) {
            settingsChoice = Math.floorMod(settingsChoice + direction, settingsButtons.length);
            showSelection(settingsButtons, settingsChoice);
        } else if (position == null) {
            menuChoice = Math.floorMod(menuChoice + direction, menuButtons.length);
            showMenuSelection();
        } else if (resultCard.getVisibility() == View.VISIBLE) {
            resultChoice = Math.floorMod(resultChoice + direction, resultButtons.length);
            showSelection(resultButtons, resultChoice);
        } else if (playerCanMove() && !speech.isListening()) {
            stopVoiceMode();
            touchedSource = -1;
            boolean undoAvailable = isEasy() && easyUndo.available();
            int undoIndex = moves.size() + 1;
            int selected = undoSelected ? undoIndex : moveIndex + 1;
            int index = Math.floorMod(selected + direction, undoIndex + (undoAvailable ? 1 : 0));
            undoSelected = undoAvailable && index == undoIndex;
            moveIndex = undoSelected ? -1 : index - 1;
            int statusId = undoSelected ? R.string.undo_last_turn
                    : moveIndex < 0 ? R.string.mic_selected : R.string.choose_move;
            refresh(getString(statusId));
        }
    }

    private void confirm() {
        if (settingsPage == SettingsPage.MENU) {
            settingsButtons[settingsChoice].performClick();
        } else if (settingsPage != null) {
            finishSetting();
        } else if (position == null) {
            menuButtons[menuChoice].performClick();
        } else if (animating) {
            if (voiceMode) {
                toggleMic();
            }
        } else if (resultCard.getVisibility() == View.VISIBLE) {
            resultButtons[resultChoice].performClick();
        } else if (undoSelected) {
            undoLastTurn();
        } else if (moveIndex >= 0) {
            commit(moves.get(moveIndex));
        } else {
            toggleMic();
        }
    }

    private void selectSquare(int square) {
        if (!playerCanMove() || speech.isListening()) {
            return;
        }
        stopVoiceMode();
        moveIndex = -1;
        undoSelected = false;
        int source = touchedSource >= 0 ? touchedSource : position.forcedSquare;
        for (Checkers.Move move : moves) {
            if (move.from() == source && move.to() == square) {
                commit(move);
                return;
            }
        }
        for (Checkers.Move move : moves) {
            if (move.from() == square) {
                touchedSource = square;
                refresh("From " + Checkers.label(square) + " · Pick destination");
                return;
            }
        }
        refresh("Choose a legal square");
    }

    private void commit(Checkers.Move move) {
        animateTurn(position.apply(move), List.of(move), null);
    }

    private void animateTurn(Checkers.Position result, List<Checkers.Move> steps, String message) {
        Checkers.Position start = position;
        if (isEasy()) {
            easyUndo.remember(start);
        }
        // Commit the whole validated path even if Android backgrounds the app mid-slide.
        position = result;
        recent = steps.get(steps.size() - 1);
        moveIndex = -1;
        touchedSource = -1;
        undoSelected = false;
        if (!foreground) {
            finishTurnAnimation(message);
            return;
        }
        animating = true;
        keepGameScreenOn();
        status.setText(start.humanTurn ? R.string.moving_your_piece : R.string.computer_moving);
        detail.setText(R.string.piece_legend);
        speak.setEnabled(voiceMode);
        manual.setEnabled(false);
        if (undoButton != null) {
            undoButton.setEnabled(false);
        }
        micLevel.setVisibility(View.GONE);
        board.animateTurn(start, steps, () -> finishTurnAnimation(message));
    }

    private void finishTurnAnimation(String message) {
        animating = false;
        if (foreground) {
            keepGameScreenOn();
        }
        refresh(message == null ? defaultStatus() : message);
        scheduleMicReopen();
    }

    private void stopVisualTransition() {
        if (animating) {
            animating = false;
            board.stopTurnAnimation();
        }
    }

    private void toggleMic() {
        if (voiceMode) {
            stopVoiceMode();
            keepGameScreenOn();
            if (animating) {
                speak.setText(R.string.mic);
                speak.setEnabled(false);
            } else {
                refresh(defaultStatus());
            }
        } else {
            startSpeech();
        }
    }

    private void startSpeech() {
        if (!playerCanMove() || speech.isListening()) {
            return;
        }
        moveIndex = -1;
        touchedSource = -1;
        undoSelected = false;
        keepGameScreenOn();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MICROPHONE_REQUEST);
            return;
        }
        voiceMode = true;
        speech.start();
        voiceSource = -1;
        keepGameScreenOn();
        refresh("Opening microphone…");
    }

    private void showListening() {
        keepGameScreenOn();
        refresh(getString(R.string.recording));
        micLevel.setProgress(0);
        micLevel.setVisibility(View.VISIBLE);
        detail.setText(R.string.speak_hint);
    }

    private void showMicLevel(int level, boolean noSignal) {
        micLevel.setProgress(level);
        if (voiceSource < 0) {
            String hint = getString(noSignal ? R.string.no_mic_signal : R.string.speak_hint);
            if (!hint.contentEquals(detail.getText())) {
                detail.setText(hint);
            }
        }
    }

    private void showVoiceSource(int square) {
        voiceSource = square;
        detail.setText(getString(R.string.destination_hint, Checkers.label(square)));
        board.show(position, recent, square, -1);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == MICROPHONE_REQUEST && playerCanMove()) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                startSpeech();
            } else {
                showVoiceError(getString(R.string.mic_permission_needed));
            }
        }
    }

    private void onSpeech(List<Integer> path) {
        if (!playerCanMove()) {
            return;
        }
        keepGameScreenOn();
        if (path.isEmpty()) {
            showVoiceError(getString(R.string.voice_timed_out));
            return;
        }
        Checkers.Position next = position;
        List<Checkers.Move> steps = new ArrayList<>();
        for (int i = 1; i < path.size(); i++) {
            int from = path.get(i - 1);
            int to = path.get(i);
            Checkers.Move move = next.humanTurn ? next.legalMoves().stream()
                    .filter(candidate -> candidate.from() == from && candidate.to() == to)
                    .findFirst().orElse(null) : null;
            if (move == null) {
                refresh(getString(R.string.illegal_voice_move));
                scheduleMicReopen();
                return;
            }
            steps.add(move);
            next = next.apply(move);
        }
        animateTurn(next, steps, null);
    }

    private void showVoiceError(String message) {
        stopVoiceMode();
        if (position != null) {
            keepGameScreenOn();
            refresh(message);
        }
    }

    private void scheduleMicReopen() {
        if (voiceMode && playerCanMove() && micReopenAt == 0) {
            micReopenAt = SystemClock.uptimeMillis() + micDelaySeconds * 1000L;
            if (micDelaySeconds > 0) {
                detail.setText(R.string.mic_countdown_hint);
            }
            updateMicCountdown();
        }
    }

    private void updateMicCountdown() {
        long remaining = micReopenAt - SystemClock.uptimeMillis();
        if (remaining <= 0) {
            clearMicCountdown();
            reopenVoiceInput();
            return;
        }
        int seconds = (int) ((remaining + 999) / 1000);
        micCountdownLabel.setText(getString(R.string.mic_countdown, seconds));
        micCountdownLabel.setVisibility(View.VISIBLE);
        screenHandler.postAtTime(micCountdownTick, micReopenAt - (seconds - 1) * 1000L);
    }

    private void clearMicCountdown() {
        micReopenAt = 0;
        screenHandler.removeCallbacks(micCountdownTick);
        if (micCountdownLabel != null) {
            micCountdownLabel.setVisibility(View.INVISIBLE);
        }
    }

    private void reopenVoiceInput() {
        if (voiceMode && playerCanMove() && hasWindowFocus()) {
            startSpeech();
        } else if (voiceMode) {
            stopVoiceMode();
            if (position != null) {
                refresh(defaultStatus());
            }
        }
    }

    private void stopVoiceMode() {
        voiceMode = false;
        clearMicCountdown();
        speech.stop();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean left = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_UP;
        boolean right = key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean select = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        if (left || right || select) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                keepGameScreenOn();
                if (select) {
                    confirm();
                } else {
                    int direction = left ? -1 : 1;
                    if (swipeGate.accept(direction, event.getEventTime())) {
                        cycle(direction);
                    }
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            keepGameScreenOn();
            downX = event.getX();
            downY = event.getY();
            super.dispatchTouchEvent(event);
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            if (Math.abs(dx) > 4 * ViewConfiguration.get(this).getScaledTouchSlop()
                    && Math.abs(dx) > Math.abs(dy)) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                int direction = dx < 0 ? 1 : -1;
                if (swipeGate.accept(direction, event.getEventTime())) {
                    cycle(direction);
                }
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private LinearLayout createPanel(boolean movable) {
        batteryLabel = null;
        batteryIcon = null;
        micCountdownLabel = null;
        FrameLayout frame = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                int viewport = Math.min(width, MeasureSpec.getSize(heightSpec));
                int travel = movable ? displayTravel(viewport) : 0;
                getChildAt(0).getLayoutParams().height = viewport - 2 * travel;
                getChildAt(0).getLayoutParams().width = Math.min(width, dp(520));
                getChildAt(0).setTranslationY(displayOffset(travel));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        frame.setBackgroundColor(Color.BLACK);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(5), dp(12), dp(5));
        frame.addView(panel, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(frame);
        return panel;
    }

    private TextView addBoardHeader(LinearLayout panel, String title) {
        LinearLayout header = new LinearLayout(this);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(26));
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));
        header.addView(label(title, 16, true), new LinearLayout.LayoutParams(-2, -2));

        TextView message = label("", 18, true);
        message.setSingleLine();
        message.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        message.setMarqueeRepeatLimit(-1);
        message.setSelected(true);
        LinearLayout.LayoutParams messageSize = new LinearLayout.LayoutParams(0, -2, 1);
        messageSize.setMargins(dp(6), 0, dp(6), 0);
        header.addView(message, messageSize);

        batteryIcon = new BatteryIcon(this);
        header.addView(batteryIcon, new LinearLayout.LayoutParams(dp(24), dp(14)));
        batteryLabel = label("", 14, true);
        LinearLayout.LayoutParams percentageSize = new LinearLayout.LayoutParams(-2, -2);
        percentageSize.setMarginStart(dp(5));
        header.addView(batteryLabel, percentageSize);
        renderBattery();
        return message;
    }

    private FrameLayout boardWithCountdown(BoardView boardView) {
        FrameLayout area = new FrameLayout(this);
        area.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        boardView.setPadding(0, 0, dp(52), 0);
        area.addView(boardView, new FrameLayout.LayoutParams(-1, -1));
        micCountdownLabel = label("", 13, true);
        micCountdownLabel.setVisibility(View.INVISIBLE);
        micCountdownLabel.setTranslationY(dp(42));
        area.addView(micCountdownLabel, new FrameLayout.LayoutParams(dp(48), -2,
                Gravity.END | Gravity.CENTER_VERTICAL));
        return area;
    }

    private void addResultCard(FrameLayout frame) {
        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setGravity(Gravity.CENTER_HORIZONTAL);
        resultCard.setMinimumWidth(dp(200));
        resultCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.BLACK);
        background.setCornerRadius(dp(9));
        background.setStroke(dp(2), BoardView.BRIGHT);
        resultCard.setBackground(background);

        frame.addView(resultCard, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        resultCard.addView(label(getString(R.string.game_over), 18, true));
        resultMessage = label("", 23, true);
        resultCard.addView(resultMessage, new LinearLayout.LayoutParams(-1, -2));
        resultButtons = new Button[]{
                button(getString(R.string.restart), this::startGame),
                button(getString(R.string.exit_match), this::finishAndRemoveTask)
        };
        for (Button action : resultButtons) {
            action.setMinimumHeight(dp(44));
            action.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = dp(6);
            resultCard.addView(action, size);
        }
        resultCard.addView(label(getString(R.string.choose_menu_hint), 13, false));
        resultCard.setVisibility(View.GONE);
    }

    private void showResultCard() {
        int result = R.string.game_draw;
        if (moves.isEmpty()) {
            result = position.humanTurn ? R.string.computer_wins : R.string.player_wins;
        }
        resultMessage.setText(result);
        if (resultCard.getVisibility() != View.VISIBLE) {
            resultChoice = 0;
            showSelection(resultButtons, resultChoice);
            board.setAlpha(0.28f);
            resultCard.setVisibility(View.VISIBLE);
        }
    }

    private void updateBattery(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        batteryPercent = level >= 0 && scale > 0 && level <= scale
                ? Math.round(100f * level / scale) : -1;
        renderBattery();
    }

    private void renderBattery() {
        if (batteryLabel == null) {
            return;
        }
        batteryIcon.setPercentage(batteryPercent);
        if (batteryPercent < 0) {
            batteryLabel.setText(R.string.battery_unavailable_short);
            batteryLabel.setContentDescription(getString(R.string.battery_unavailable));
        } else {
            String percentage = getString(R.string.battery_percent, batteryPercent);
            batteryLabel.setText(percentage);
            batteryLabel.setContentDescription(getString(R.string.battery_level_label, percentage));
        }
    }

    private int displayTravel(int viewport) {
        return Math.min(dp(32), viewport / 12);
    }

    private float displayOffset(int travel) {
        return travel * positionSteps / (float) MAX_POSITION_STEPS;
    }

    private TextView label(String text, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(bold ? BoardView.BRIGHT : BoardView.SOFT);
        view.setGravity(Gravity.CENTER);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return view;
    }

    private Button button(String name, Runnable action) {
        Button button = new Button(this);
        button.setText(name);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(3), 0, dp(3), 0);
        button.setOnClickListener(v -> action.run());
        decorate(button, false);
        return button;
    }

    private void decorate(Button button, boolean selected) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(selected ? BoardView.BRIGHT : BoardView.DARK);
        background.setCornerRadius(dp(5));
        background.setStroke(dp(1), BoardView.SOFT);
        button.setBackground(background);
        button.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{BoardView.SOFT, selected ? Color.BLACK : BoardView.BRIGHT}));
    }

    private void showSelection(Button[] buttons, int selected) {
        for (int i = 0; i < buttons.length; i++) {
            decorate(buttons[i], i == selected);
            buttons[i].setSelected(i == selected);
        }
    }

    private void addControlRow(LinearLayout panel, int heightDp, Button... buttons) {
        LinearLayout row = new LinearLayout(this);
        panel.addView(row, new LinearLayout.LayoutParams(-1, dp(heightDp)));
        for (Button button : buttons) {
            row.addView(button, buttonSize());
        }
    }

    private LinearLayout.LayoutParams buttonSize() {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -1, 1);
        size.setMargins(dp(3), dp(2), dp(3), dp(2));
        return size;
    }

    private String moveLabel(Checkers.Move move) {
        return Checkers.label(move.from()) + " → " + Checkers.label(move.to());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
