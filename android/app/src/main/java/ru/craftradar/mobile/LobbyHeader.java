package ru.craftradar.mobile;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** The character and the selected build share one stage at the entrance to the game. */
final class LobbyHeader extends LinearLayout {
    final LinearLayout actions;
    private final Avatar avatar;
    private final Paint scenery = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ground = new Path();
    private final boolean wide;
    private final boolean customBackground;
    private Shader sky;
    private final LinearLayout brandBlock;

    LobbyHeader(Activity owner, Drawable radar, Bitmap neutral, String identity, long siteId, Runnable openProfile) {
        super(owner);
        Configuration cfg = getResources().getConfiguration();
        customBackground = LauncherAppearance.hasBackground(owner);
        wide = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
                && cfg.screenWidthDp - 100 >= 440 * Math.max(1f, cfg.fontScale);
        setOrientation(VERTICAL);
        setPadding(dp(wide ? 16 : 12), dp(8), dp(wide ? 16 : 12), dp(12));
        GradientDrawable clip = new GradientDrawable();
        clip.setCornerRadius(dp(18));
        clip.setColor(customBackground ? android.graphics.Color.TRANSPARENT : 0xff121920);
        setBackground(clip);
        setClipToOutline(true);
        setWillNotDraw(false);

        LinearLayout bar = new LinearLayout(owner);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setOrientation(wide || cfg.fontScale <= 1.3f ? HORIZONTAL : VERTICAL);
        TextView brand = new TextView(owner);
        brand.setText("CraftRadar");
        brand.setTextSize(20);
        brand.setTextColor(0xffeef7ff);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        brand.setGravity(Gravity.CENTER_VERTICAL);
        radar.setBounds(0, 0, dp(29), dp(29));
        brand.setCompoundDrawablesRelative(radar, null, null, null);
        brand.setCompoundDrawablePadding(dp(8));
        brandBlock = new LinearLayout(owner);
        brandBlock.setOrientation(VERTICAL);
        brandBlock.addView(brand);
        if (bar.getOrientation() == HORIZONTAL) bar.addView(brandBlock, new LayoutParams(0, -2, 1));
        else bar.addView(brandBlock);
        Button account = null;
        if (!identity.isEmpty()) {
            account = quietButton(identity);
            account.setOnClickListener(v -> openProfile.run());
            account.setMaxLines(2);
            if (bar.getOrientation() == HORIZONTAL) account.setMaxWidth(dp(Math.max(160, cfg.screenWidthDp / 2 - 66)));
            bar.addView(account, new LayoutParams(-2, -2));
        }
        addView(bar);

        LinearLayout body = new LinearLayout(owner);
        body.setOrientation(wide ? HORIZONTAL : VERTICAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        addView(body, new LayoutParams(-1, -2, 1));
        LinearLayout character = new LinearLayout(owner);
        character.setGravity(Gravity.CENTER);
        character.setOrientation(VERTICAL);
        body.addView(character, wide ? new LayoutParams(0, -2, 1.15f) : new LayoutParams(-1, -2));
        avatar = new Avatar(owner, neutral);
        int artHeight = Math.min(wide ? 290 : 204, Math.max(135, cfg.screenHeightDp - (wide ? 154 : 290)));
        FrameLayout stage = new FrameLayout(owner);
        character.addView(stage, new LayoutParams(-1, dp(artHeight)));
        stage.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        View companion = HomeCompanion.create(owner);
        int companionHeight = dp(Math.max(48, Math.min(72, artHeight / 3)));
        FrameLayout.LayoutParams companionSize = new FrameLayout.LayoutParams(companionHeight * 4 / 3,
                companionHeight, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        companionSize.bottomMargin = dp(artHeight / 14);
        stage.addView(companion, companionSize);
        stage.addOnLayoutChangeListener((v, left, top, right, bottom, oldL, oldT, oldR, oldB) -> {
            float room = Math.max(0, (right - left - companionSize.width) * .5f);
            companion.setTranslationX(-Math.min((bottom - top) * .36f, room));
        });
        Button play = quietButton("Поиграть с персонажем");
        play.setOnClickListener(v -> CharacterPlayground.open(owner, avatar.skin, avatar.slim));
        character.addView(play, new LayoutParams(-2, -2));

        actions = new LinearLayout(owner);
        actions.setOrientation(VERTICAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(13), dp(6), dp(13), dp(13));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xf0182029);
        surface.setStroke(dp(1), 0xff374451);
        surface.setCornerRadius(dp(14));
        actions.setBackground(surface);
        LayoutParams actionSize = wide ? new LayoutParams(0, -2, 1f) : new LayoutParams(-1, -2);
        if (wide) actionSize.leftMargin = dp(9);
        else actionSize.topMargin = dp(8);
        body.addView(actions, actionSize);

        Button identityChip = account;
        LobbySkin.bind(this, siteId, texture -> {
            avatar.skin = texture.skin == null ? neutral : texture.skin;
            avatar.slim = texture.slim;
            avatar.invalidate();
            if (identityChip != null && texture.head != null) {
                android.graphics.drawable.BitmapDrawable head = texture.headDrawable(getResources());
                head.setBounds(0, 0, dp(22), dp(22));
                identityChip.setCompoundDrawablesRelative(head, null, null, null);
                identityChip.setCompoundDrawablePadding(dp(6));
            } else if (identityChip != null) identityChip.setCompoundDrawablesRelative(null, null, null, null);
        });
    }

    void welcomeBack(String name) {
        TextView greeting = new TextView(getContext());
        greeting.setText(name.isEmpty() ? "С возвращением!" : "С возвращением, " + name);
        greeting.setTextColor(0xffc4d5e6);
        greeting.setTextSize(13);
        greeting.setSingleLine(true);
        greeting.setEllipsize(android.text.TextUtils.TruncateAt.END);
        brandBlock.addView(greeting);
    }

    private Button quietButton(String text) {
        Button button = new Button(getContext());
        button.setAllCaps(false);
        button.setText(text);
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setMinimumWidth(0);
        button.setMinWidth(0);
        button.setPadding(dp(8), dp(2), dp(8), dp(2));
        ButtonArt.apply(button, false);
        return button;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        sky = new RadialGradient(w * (wide ? .28f : .5f), h * .40f, Math.max(w, h) * .8f + 1,
                new int[]{0xff202b36, 0xff19222c, 0xff10161d}, new float[]{0, .53f, 1}, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (customBackground) return;
        float w = getWidth(), h = getHeight();
        scenery.setStyle(Paint.Style.FILL);
        scenery.setShader(sky);
        canvas.drawRect(0, 0, w, h, scenery);
        scenery.setShader(null);
        float shelf = h * (wide ? .80f : .48f);
        ridge(canvas, w, h, shelf, dp(22), 0xff212c36);
        ridge(canvas, w, h, shelf + dp(17), dp(14), 0xff18222b);
        scenery.setColor(0x224c8dff);
        scenery.setStyle(Paint.Style.STROKE);
        scenery.setStrokeWidth(dp(1));
        float cx = w * (wide ? .27f : .5f);
        for (int i = 1; i <= 3; i++) {
            float rx = dp(38) * i;
            canvas.drawOval(cx-rx, shelf-rx*.15f, cx+rx, shelf+rx*.15f, scenery);
        }
        scenery.setStyle(Paint.Style.FILL);
    }

    private void ridge(Canvas c, float width, float height, float horizon, float step, int color) {
        ground.reset();
        ground.moveTo(0, height);
        int[] levels = {1,1,2,2,3,2,1,0,0,1,2,3,3,2,1,1};
        float last = horizon;
        for (int i = 0; i * step <= width; i++) {
            float x = i * step, y = horizon - levels[i % levels.length] * step / 3;
            ground.lineTo(x, last);
            ground.lineTo(x, y);
            last = y;
        }
        ground.lineTo(width, last);
        ground.lineTo(width, height);
        ground.close();
        scenery.setColor(color);
        c.drawPath(ground, scenery);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    static final class Avatar extends View {
        interface Equipment {
            void drawChest(Canvas canvas);
            void drawHead(Canvas canvas);
            void drawHeld(Canvas canvas);
        }

        Bitmap skin;
        boolean slim;
        private final SkinRig rig = new SkinRig();
        private SkinRig.Action action = SkinRig.Action.IDLE;
        private SkinRig.Action fittingMotion = SkinRig.Action.IDLE;
        private long releaseStarted = -1;
        private static final long POSE_RELEASE_MS = 120;
        private Equipment equipment;
        private long started;
        private boolean queuedHit;
        private SkinRig.Action queuedGesture;
        private int greeting;
        private static final SkinRig.Action[] GREETINGS = {
            SkinRig.Action.WAVE, SkinRig.Action.LOOK, SkinRig.Action.JUMP, SkinRig.Action.WALK
        };

        Avatar(Context context, Bitmap skin) {
            super(context);
            this.skin = skin;
            setContentDescription("Оживить персонажа");
            setFocusable(true);
            setOnClickListener(v -> {
                SkinRig.Action next = GREETINGS[greeting];
                greeting = (greeting + 1) % GREETINGS.length;
                requestGesture(next);
                switch (next) {
                    case WAVE: announceForAccessibility("Привет!"); break;
                    case JUMP: announceForAccessibility("Прыжок!"); break;
                    case LOOK: announceForAccessibility("Смотрит по сторонам"); break;
                    case WALK: announceForAccessibility("Прогулка"); break;
                    default: break;
                }
            });
        }

        void setEquipment(Equipment value) { equipment = value; invalidate(); }

        void setTwoHandedMining(boolean enabled) {
            if (rig.twoHanded == enabled) return;
            rig.twoHanded = enabled;
            invalidate();
        }

        float facingAngle() { return rig.facingOffset; }

        boolean hasActivePose() {
            return action != SkinRig.Action.IDLE || fittingMotion != SkinRig.Action.IDLE || releaseStarted >= 0;
        }

        void turn(float degrees) { rig.facingOffset = degrees; invalidate(); }

        void play(boolean jumping) {
            react(jumping);
            announceForAccessibility(jumping ? "Прыжок!" : "Привет!");
        }

        void react(boolean jumping) { requestGesture(jumping ? SkinRig.Action.JUMP : SkinRig.Action.WAVE); }
        void walk() { requestGesture(SkinRig.Action.WALK); }

        void setFittingMotion(SkinRig.Action motion) {
            if (motion == fittingMotion) return;
            if (releaseStarted < 0 && (action == SkinRig.Action.WALK || action == SkinRig.Action.WAVE)) {
                releaseStarted = SystemClock.uptimeMillis();
            }
            fittingMotion = motion;
            invalidate();
        }
        private SkinRig.Strike queuedStrike = SkinRig.Strike.LEAD;
        private long hitDuration = 435, queuedDuration = 435;

        boolean mine(SkinRig.Strike style, long milliseconds, boolean manual) {
            if (!LauncherAppearance.motionEnabled(getContext())) return false;
            long now = SystemClock.uptimeMillis();
            advance(now);
            if (action != SkinRig.Action.IDLE) {
                if (!manual || queuedHit) return false;
                queuedHit = true;
                queuedStrike = style;
                queuedDuration = milliseconds;
                return true;
            }
            rig.strike = style;
            hitDuration = milliseconds;
            start(SkinRig.Action.HIT, now);
            return true;
        }

        private void requestGesture(SkinRig.Action next) {
            if (!LauncherAppearance.motionEnabled(getContext())) return;
            long now = SystemClock.uptimeMillis();
            advance(now);
            if (action == SkinRig.Action.IDLE) start(next, now);
            else if (action != next) queuedGesture = next;
        }

        private void start(SkinRig.Action next, long now) {
            action = next;
            started = now;
            invalidate();
        }

        private long duration() {
            switch (action) {
                case WALK: return 1750;
                case WAVE: return 1070;
                case JUMP: return 860;
                case HIT: return hitDuration;
                case LOOK: return 1200;
                default: return 1;
            }
        }

        private void advance(long now) {
            if (action == SkinRig.Action.IDLE || now-started < duration()) return;
            if (queuedHit) {
                queuedHit = false;
                rig.strike = queuedStrike;
                hitDuration = queuedDuration;
                start(SkinRig.Action.HIT, now);
            } else if (queuedGesture != null) {
                SkinRig.Action next = queuedGesture;
                queuedGesture = null;
                start(next, now);
            } else {
                action = SkinRig.Action.IDLE;
            }
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            boolean motion = LauncherAppearance.motionEnabled(getContext());
            rig.fittingStrength = 1;
            if (motion) {
                if (releaseStarted >= 0) {
                    float fraction = Math.min(1f, (float) (now - releaseStarted) / POSE_RELEASE_MS);
                    rig.fittingStrength = 1f - fraction * fraction * (3f - 2f * fraction);
                    if (fraction >= 1f) {
                        releaseStarted = -1;
                        action = SkinRig.Action.IDLE;
                        rig.fittingStrength = 1f;
                    }
                } else advance(now);
                if (action == SkinRig.Action.IDLE && fittingMotion != SkinRig.Action.IDLE)
                    start(fittingMotion, now);
            }
            else {
                releaseStarted = -1;
                action = SkinRig.Action.IDLE;
                queuedHit = false;
                queuedGesture = null;
            }
            long sampleTime = releaseStarted >= 0 ? releaseStarted : now;
            float t = action == SkinRig.Action.IDLE ? 0 : Math.min(1f, (float) (sampleTime - started) / duration());
            rig.draw(canvas,getWidth(),getHeight(),skin,slim,action,t,motion ? (now % 600000L)*.001 : 0,equipment);
            if (isShown() && hasWindowFocus()) {
                if (motion && action != SkinRig.Action.IDLE) postInvalidateOnAnimation();
                else if (motion) postInvalidateDelayed(80);
            }
        }
    }
}
