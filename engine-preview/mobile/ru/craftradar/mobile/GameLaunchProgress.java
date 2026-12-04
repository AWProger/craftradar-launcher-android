package ru.craftradar.mobile;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import com.tungsten.fcl.R;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.task.TaskExecutor;
import com.tungsten.fclcore.task.TaskListener;
import java.util.LinkedHashMap;
import java.util.Map;
import com.tungsten.fclcore.task.FetchTask;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** UI for a single LauncherHelper. Only the launch job controls completion. */
public final class GameLaunchProgress {
    private final Context context;
    private final Runnable cancelJob;
    private final AlertDialog dialog;
    private final TextView target, status, taskCount, details;
    private final FrameLayout hints;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Integer, String> stages = new LinkedHashMap<>();
    private final int[] tips = {R.string.cr_launch_controls, R.string.cr_launch_files, R.string.cr_launch_mods};
    private final Transfers transfers = new Transfers();
    private static final class Transfers extends TaskListener {
        private final Set<FetchTask<?>> active = Collections.newSetFromMap(new IdentityHashMap<>());
        private volatile int finished;
        @Override public synchronized void onRunning(Task<?> task) {
            if (task instanceof FetchTask<?> fetch) active.add(fetch);
        }
        @Override public synchronized void onFinished(Task<?> task) {
            active.remove(task);
            finished++;
        }
        synchronized String remaining(Context context) {
            return EnginePackProgress.transferRemainder(context, active);
        }
    }
    private final LifecycleEventObserver lifecycle = (owner, event) -> {
        if (event == Lifecycle.Event.ON_DESTROY) {
            cancelOnce();
            dismiss();
        }
    };
    private boolean trackingTasks;
    private boolean preparationRecorded;
    private final android.content.SharedPreferences history;
    private boolean closed, cancelling, expanded;
    private int tip;
    private int phase;
    private String loginStep = "";

    public GameLaunchProgress(Context context, String version, Runnable cancelJob) {
        this.context = context;
        history = context.getSharedPreferences("launch-preparation-history", Context.MODE_PRIVATE);
        this.cancelJob = cancelJob;
        LauncherAppearance.Palette colors = LauncherAppearance.palette(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(10), dp(18), dp(6));
        body.setBackgroundColor(colors.panel());
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(new Radar(context), dp(54), dp(54));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(12), 0, 0, 0);
        TextView name = label(19, colors.text());
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setText(version);
        labels.addView(name);
        target = label(14, colors.muted());
        target.setSingleLine(true);
        target.setEllipsize(android.text.TextUtils.TruncateAt.END);
        target.setVisibility(View.GONE);
        labels.addView(target);
        status = label(16, colors.text());
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        labels.addView(status);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(row);
        taskCount = label(14, colors.muted());
        taskCount.setVisibility(View.INVISIBLE);
        body.addView(taskCount);
        hints = new FrameLayout(context);
        for (int tipText : tips) {
            TextView hint = label(15, colors.muted());
            hint.setPadding(0, dp(12), 0, dp(6));
            hint.setText(tipText);
            hint.setVisibility(hints.getChildCount() == 0 ? View.VISIBLE : View.INVISIBLE);
            hints.addView(hint, new FrameLayout.LayoutParams(-1, -2));
        }
        body.addView(hints);
        details = label(14, colors.text());
        details.setPadding(0, dp(8), 0, dp(8));
        details.setVisibility(View.GONE);
        body.addView(details);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(body);
        dialog = CrDialogs.builder(context).setTitle(R.string.cr_launch_title)
                .setView(scroll).setCancelable(false)
                .setNeutralButton(R.string.cr_launch_details, null)
                .setNegativeButton(R.string.button_cancel, (d, which) -> cancelOnce()).create();
        dialog.setOnDismissListener(d -> release());
    }

    public void show(String server) {
        if (server != null && !server.trim().isEmpty()) {
            target.setText(context.getString(R.string.cr_launch_server, server));
            target.setVisibility(View.VISIBLE);
        }
        dialog.show();
        Button detailAction = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button cancelAction = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        main.post(() -> {
            if (closed) return;
            for (Button action : new Button[]{detailAction, cancelAction}) {
                action.setBackgroundTintList(null);
                action.setPadding(dp(14), dp(4), dp(14), dp(4));
            }
        });
        if (context instanceof LifecycleOwner owner) owner.getLifecycle().addObserver(lifecycle);
        detailAction.setOnClickListener(v -> {
            expanded = !expanded;
            details.setVisibility(expanded ? View.VISIBLE : View.GONE);
            hints.setVisibility(expanded ? View.GONE : View.VISIBLE);
            detailAction.setText(expanded ? R.string.cr_launch_hide : R.string.cr_launch_details);
            updateDetails();
        });
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != android.view.KeyEvent.KEYCODE_BACK || !expanded) return false;
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) detailAction.performClick();
            return true;
        });
        main.post(pollDetails);
        AccessibilityManager accessibility = context.getSystemService(AccessibilityManager.class);
        if (LauncherAppearance.motionEnabled(context) && (accessibility == null || !accessibility.isTouchExplorationEnabled()))
            main.postDelayed(rotateTip, 7500);
    }

    private enum StageEvent {
        BEGIN("› "), SUCCESS("✓ "), FAILURE("× ");
        final String marker;
        StageEvent(String marker) { this.marker = marker; }
    }
    public void beginStage(String stage) { updateStage(stage, StageEvent.BEGIN); }
    public void succeedStage(String stage) { updateStage(stage, StageEvent.SUCCESS); }
    public void failStage(String stage) { updateStage(stage, StageEvent.FAILURE); }

    private void updateStage(String key, StageEvent event) {
        int text = switch (key) {
            case "launch.state.version" -> R.string.launch_state_version;
            case "launch.state.mods" -> R.string.launch_state_mods;
            case "launch.state.fabric_mods" -> R.string.cr_launch_fabric_mods;
            case "launch.state.java" -> R.string.cr_launch_java_setup;
            case "launch.state.dependencies" -> R.string.cr_launch_dependencies;
            case "launch.state.logging_in" -> R.string.launch_state_logging_in;
            case "launch.state.waiting_launching" -> R.string.cr_launch_starting;
            case "launch.state.game_screen" -> R.string.cr_launch_game_screen;
            default -> 0;
        };
        if (text == 0) return;
        Runnable applyStage = () -> {
            if (closed) return;
            stages.put(text, event.marker);
            if (phase != text && (phase == 0 || event != StageEvent.SUCCESS)) {
                phase = text;
                loginStep = "";
                status.setText(text);
            }
            updateDetails();
        };
        if (Looper.myLooper() == Looper.getMainLooper()) applyStage.run();
        else main.post(applyStage);
    }

    public void openSupport() { openSupport("", false); }

    private void openSupport(String draft, boolean includeStages) {
        if (!canReportFailure()) return;
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(6), dp(16), dp(8));
        String header = context.getString(R.string.cr_launch_issue);
        if (phase != 0) header += "\n" + context.getString(R.string.cr_launch_stage, context.getString(phase));
        final String summary = header;
        TextView stage = label(16, LauncherAppearance.palette(context).text());
        stage.setText(summary);
        form.addView(stage);
        android.widget.EditText description = new android.widget.EditText(context);
        description.setHint(R.string.cr_launch_describe);
        description.setText(draft);
        description.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3000)});
        form.addView(description);
        android.widget.CheckBox log = new android.widget.CheckBox(context);
        log.setText(R.string.cr_launch_include);
        log.setChecked(includeStages);
        log.setVisibility(stages.isEmpty() ? View.GONE : View.VISIBLE);
        form.addView(log);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(form);
        CrDialogs.builder(context).setTitle(R.string.cr_launch_help).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.cr_launch_preview, (d, w) -> {
                    String note = description.getText().toString().trim();
                    StringBuilder report = new StringBuilder(summary);
                    if (!note.isEmpty()) report.append("\n\n").append(note);
                    if (log.isChecked()) {
                        report.append('\n');
                        for (Map.Entry<Integer, String> step : stages.entrySet())
                            report.append('\n').append(step.getValue()).append(context.getString(step.getKey()));
                    }
                    String message = report.toString();
                    CrDialogs.builder(context).setTitle(R.string.cr_launch_preview).setMessage(message)
                            .setNegativeButton(R.string.cr_launch_edit, (dlg, which) -> openSupport(note, log.isChecked()))
                            .setPositiveButton(R.string.cr_launch_ticket, (dlg, which) -> LobbyHelp.copyAndOpenTickets(context, message)).show();
                }).show();
    }

    /** The caller passes the localised loginStageText enum label, never raw account data. */
    public void loginStep(String safeLabel) {
        if (closed || phase != R.string.launch_state_logging_in) return;
        loginStep = safeLabel;
        updateDetails();
    }

    public void track(TaskExecutor executor) {
        if (closed) return;
        // LauncherHelper attaches before start(). The running executor owns its listeners.
        executor.addTaskListener(transfers);
        trackingTasks = true;
    }

    public void recordPreparation(boolean gameScreenOpened) {
        if (preparationRecorded) return;
        preparationRecorded = true;
        String key = gameScreenOpened ? "opened" : "failed";
        history.edit().putLong(key, history.getLong(key, 0) + 1).apply();
    }

    private void updateDetails() {
        if (closed) return;
        int finished = transfers.finished;
        String remaining = transfers.remaining(context);
        String subtitle = remaining;
        if (subtitle.isEmpty() && finished > 0) subtitle = context.getString(R.string.cr_launch_tasks, finished);
        if (!subtitle.contentEquals(taskCount.getText())) taskCount.setText(subtitle);
        taskCount.setVisibility(expanded ? View.GONE : subtitle.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        if (!expanded) return;
        StringBuilder lines = new StringBuilder();
        if (target.getLayout() != null && target.getLineCount() > 0 && target.getLayout().getEllipsisCount(0) > 0)
            lines.append(target.getText()).append('\n');
        for (Map.Entry<Integer, String> entry : stages.entrySet())
            lines.append(entry.getValue()).append(context.getString(entry.getKey())).append('\n');
        if (!loginStep.isEmpty()) lines.append(loginStep).append('\n');
        if (!remaining.isEmpty()) lines.append(remaining).append('\n');
        if (trackingTasks) lines.append(context.getString(R.string.cr_launch_tasks, finished));
        long opened = history.getLong("opened", 0), failed = history.getLong("failed", 0);
        if (opened != 0 || failed != 0)
            lines.append('\n').append(context.getString(R.string.cr_launch_history, opened, failed));
        String value = lines.toString().trim();
        if (!value.contentEquals(details.getText())) details.setText(value);
    }

    private final Runnable rotateTip = new Runnable() {
        @Override public void run() {
            if (closed) return;
            if (!expanded && hints.isShown() && hints.hasWindowFocus()) {
                hints.getChildAt(tip).setVisibility(View.INVISIBLE);
                tip = (tip + 1) % tips.length;
                hints.getChildAt(tip).setVisibility(View.VISIBLE);
            }
            main.postDelayed(this, 7500);
        }
    };
    private final Runnable pollDetails = new Runnable() {
        @Override public void run() {
            if (closed) return;
            updateDetails();
            main.postDelayed(this, 1000);
        }
    };

    private void cancelOnce() {
        if (!closed && !cancelling) {
            cancelling = true;
            cancelJob.run();
        }
    }

    public boolean canReportFailure() {
        return !cancelling && (!(context instanceof Activity activity)
                || (!activity.isFinishing() && !activity.isDestroyed()));
    }

    public void dismiss() {
        release();
        if (dialog.isShowing()) dialog.dismiss();
    }

    private void release() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (context instanceof LifecycleOwner owner) owner.getLifecycle().removeObserver(lifecycle);
    }

    private TextView label(float sp, int color) {
        TextView text = new TextView(context);
        text.setTextSize(sp);
        text.setTextColor(color);
        return text;
    }
    private int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    private static final class Radar extends View {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ValueAnimator sweep = ValueAnimator.ofFloat(0f, 360f);
        private final int accent, grid;
        private float angle;
        Radar(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            accent = LauncherAppearance.accent(context);
            grid = LauncherAppearance.palette(context).border();
            sweep.setDuration(3000);
            sweep.setRepeatCount(ValueAnimator.INFINITE);
            sweep.setInterpolator(new LinearInterpolator());
            sweep.addUpdateListener(frame -> { angle = (float) frame.getAnimatedValue(); invalidate(); });
        }
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (LauncherAppearance.motionEnabled(getContext())) sweep.start();
        }
        @Override protected void onDetachedFromWindow() { sweep.cancel(); super.onDetachedFromWindow(); }
        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() * .5f, y = getHeight() * .5f, r = Math.min(x, y) * .9f;
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(r * .06f);
            pen.setColor(grid);
            canvas.drawCircle(x, y, r, pen);
            canvas.drawCircle(x, y, r * .56f, pen);
            canvas.drawLine(x-r, y, x+r, y, pen);
            canvas.drawLine(x, y-r, x, y+r, pen);
            pen.setColor(accent);
            int state = canvas.save();
            canvas.rotate(angle - 45, x, y);
            canvas.drawLine(x, y, x+r, y, pen);
            canvas.restoreToCount(state);
            pen.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x+r*.32f, y-r*.28f, r*.1f, pen);
        }
    }
}
