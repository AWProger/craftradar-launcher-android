package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.math.BigInteger;
import java.util.EnumSet;

/** A local spark workshop with the same character the player sees in the lobby. */
public final class CharacterPlayground extends Dialog {
    private static WeakReference<CharacterPlayground> current = new WeakReference<>(null);
    private static WeakReference<AlertDialog> guestTransfer = new WeakReference<>(null);
    private static final int PAPER = 0xffeff5fb, MUTED = 0xffb3c2d0, GOLD = 0xffffce62, BLUE = 0xff80b7ff;
    private final Activity owner;
    private final boolean startInWardrobe;
    private final ClickerGame game;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final LobbyHeader.Avatar avatar;
    private TextView balance, rate, reward, prompt, awaySummary;
    private Button expedition;
    private ForgeLight scenery;
    private FittingScene fittingScene;
    private ScoutPet pet;
    private WornGear worn;
    private TextView equipped;
    private Upgrade tool, mining;
    private long lastTap;
    private int strikeInSeries;
    private TextView miningMotion;
    private BigInteger burst = BigInteger.ZERO;
    private int burstId;
    private boolean fading;
    private boolean running;
    private boolean childDialogOpen;
    private long lastSpokenReward;
    private BigInteger shownBalance, shownPower, shownRate;
    private EnumSet<WorkshopCosmetics.Item> shopOutfit;
    private LinearLayout workshopTools, wardrobePanel;
    private LinearLayout workshopWallet, workshopActions;
    private LauncherNavigation wardrobeHeader;
    private Button workshopButton, wardrobeButton;
    private Button applyOutfitButton;
    private TextView fittingGearDetails;
    private WorkshopGear.Item inspectedGear;
    private EnumSet<WorkshopCosmetics.Item> ownedLooks;
    private SkinRig.Action fittingMotion;
    private ScrollView workshopScroll;
    private int workshopScrollBeforeFitting;
    private WorkshopGear.Item fittingHand, fittingArmor;
    private EnumSet<WorkshopCosmetics.Item> fittingLooks;
    private final EnumSet<ClickerEconomy.ExpeditionReward> fittingRewards =
            EnumSet.noneOf(ClickerEconomy.ExpeditionReward.class);
    private long fittingOwner;
    private enum Detail {
        PLAIN("Обычный"), AMBER("Янтарная отделка"), CALM("Спокойно"), WAVE("Помахать"), JUMP("Подпрыгнуть");
        final String title;
        Detail(String title) { this.title = title; }
    }
    private boolean amberFinish, fittingFinish;
    private Detail greeting, fittingGreeting;

    static void open(Activity owner, Bitmap skin, boolean slim) {
        open(owner, skin, slim, false);
    }

    public static void openWorkshop(Activity owner) {
        open(owner, defaultSkin(owner), false, false);
    }

    public static void openWardrobe(Activity owner) {
        open(owner, defaultSkin(owner), false, true);
    }

    private static Bitmap defaultSkin(Activity owner) {
        int resource = owner.getResources().getIdentifier("lobby_skin", "drawable", owner.getPackageName());
        return resource == 0 ? null : BitmapFactory.decodeResource(owner.getResources(), resource);
    }

    private static void open(Activity owner, Bitmap skin, boolean slim, boolean directWardrobe) {
        CharacterPlayground existing = current.get();
        if (existing != null && existing.isShowing()) {
            if (existing.owner == owner) {
                if (directWardrobe) existing.openWardrobe();
                else if (existing.fittingLooks != null) existing.closeWardrobe();
            }
            return;
        }
        if (owner.isFinishing() || owner.isDestroyed()) return;
        AlertDialog offer = guestTransfer.get();
        if (offer != null && offer.getOwnerActivity() == owner && offer.isShowing()) return;
        long accountId = ClickerGame.guestTransferOffer(owner);
        if (accountId > 0) {
            AlertDialog choice = CrDialogs.builder(owner).setTitle("Гостевая мастерская")
                    .setMessage("Скопировать искры, экипировку и экспедиции в мастерскую текущего аккаунта CraftRadar? "
                            + "Гостевое прохождение останется доступно. Копирование на аккаунт можно выполнить один раз на этом устройстве.")
                    .setPositiveButton("Перенести", (dialog, button) -> {
                        boolean moved = ClickerGame.acceptGuestTransfer(owner, accountId);
                        dialog.dismiss();
                        if (moved) open(owner, skin, slim, directWardrobe);
                        else CrNotice.show(owner, "Прогресс пока не перенесён. Открой мастерскую снова.",
                                android.widget.Toast.LENGTH_LONG);
                    }).setNegativeButton("Оставить отдельно", (dialog, button) -> {
                        boolean sameOwner = ClickerGame.keepGuestSeparate(owner, accountId);
                        dialog.dismiss();
                        if (sameOwner) open(owner, skin, slim, directWardrobe);
                    }).create();
            choice.setOwnerActivity(owner);
            guestTransfer = new WeakReference<>(choice);
            choice.show();
            return;
        }
        CharacterPlayground dialog = new CharacterPlayground(owner, skin, slim, directWardrobe);
        current = new WeakReference<>(dialog);
        dialog.show();
        LobbyTransition.reveal(dialog.getWindow(), false);
        if (!directWardrobe) dialog.playGreeting(dialog.greeting);
    }

    static void pause(Activity owner) {
        CharacterPlayground dialog = current.get();
        if (dialog != null && dialog.owner == owner) {
            dialog.stopClock();
            dialog.game.pause();
        }
    }

    private CharacterPlayground(Activity owner, Bitmap skin, boolean slim, boolean directWardrobe) {
        super(owner, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        this.owner = owner;
        this.startInWardrobe = directWardrobe;
        game = ClickerGame.open(owner);
        shopOutfit = WorkshopCosmetics.equipped(owner);
        avatar = new LobbyHeader.Avatar(owner, skin);
        avatar.slim = slim;
        long siteOwner = LauncherChatPanel.currentOwner(owner);
        android.content.SharedPreferences details = owner.getSharedPreferences("workshop_outfits_" + siteOwner, 0);
        amberFinish = details.getBoolean("amberFinish", false) && game.expeditionCompleted(ClickerEconomy.Expedition.AMBER);
        greeting = Detail.valueOf(details.getString("greeting", Detail.CALM.name()));
        bindFittingSkin(owner, siteOwner, avatar);
    }

    private static void bindFittingSkin(Activity owner, long siteOwner, LobbyHeader.Avatar figure) {
        LobbySkin.bind(figure, siteOwner, texture -> {
            if (siteOwner != LauncherChatPanel.currentOwner(owner)) return;
            figure.skin = texture.skin != null ? texture.skin : defaultSkin(owner);
            figure.slim = texture.skin != null && texture.slim;
            figure.invalidate();
        });
    }

    static LinearLayout fittingRoom(Activity owner, EnumSet<WorkshopCosmetics.Item> current,
                                    EnumSet<WorkshopCosmetics.Item> preview, String previewLabel) {
        return fittingRoom(owner, current, preview, previewLabel, false);
    }

    private static LinearLayout fittingRoom(Activity owner, EnumSet<WorkshopCosmetics.Item> current,
                                    EnumSet<WorkshopCosmetics.Item> preview, String previewLabel, boolean tryCoal) {
        float density = owner.getResources().getDisplayMetrics().density;
        long siteOwner = LauncherChatPanel.currentOwner(owner);
        ClickerEconomy progress = ClickerGame.readForPreview(owner);
        Bitmap skin = defaultSkin(owner);
        FittingScene room = new FittingScene(owner);
        room.setClipToOutline(true);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff141e30);
        background.setCornerRadius(12 * density);
        room.setBackground(background);

        ForgeLight scene = new ForgeLight(owner);
        scene.setAmber(progress.rewardEquipped(ClickerEconomy.ExpeditionReward.BACKDROP));
        scene.setGeode(progress.rewardEquipped(ClickerEconomy.ExpeditionReward.GEODE_BACKDROP));
        room.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        LobbyHeader.Avatar mannequin = new LobbyHeader.Avatar(owner, skin);
        WornGear gear = new WornGear(mannequin, false);
        gear.amber = progress.expeditionCompleted(ClickerEconomy.Expedition.AMBER)
                && owner.getSharedPreferences("workshop_outfits_" + siteOwner, 0).getBoolean("amberFinish", false);
        mannequin.setContentDescription("Повернуть персонажа свайпом. Нажмите для жеста");
        enableFittingRotation(mannequin);
        room.addView(mannequin, new FrameLayout.LayoutParams(-1, -1));
        bindFittingSkin(owner, siteOwner, mannequin);
        ScoutPet pet = new ScoutPet(owner);
        pet.setOnClickListener(v -> pet.react());
        pet.placeBesideAvatar(room, 0);

        LinearLayout fitting = new LinearLayout(owner);
        fitting.setOrientation(LinearLayout.VERTICAL);
        RadioGroup choices = new RadioGroup(owner);
        choices.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton before = lookChoice(owner, choices, "Мой образ");
        RadioButton after = lookChoice(owner, choices, previewLabel);
        choices.setOnCheckedChangeListener((group, id) -> {
            room.beginLookChange(mannequin);
            EnumSet<WorkshopCosmetics.Item> selected = id == before.getId() ? current : preview;
            gear.show(progress.hand, progress.armor, progress.rewardEquipped(ClickerEconomy.ExpeditionReward.VISOR),
                    selected.contains(WorkshopCosmetics.Item.SCOUT_HOOD));
            boolean showCoal = tryCoal && id == after.getId();
            boolean firefly = !showCoal && selected.contains(WorkshopCosmetics.Item.SCOUT_PET);
            pet.setFirefly(firefly);
            pet.setVisibility(showCoal || firefly || progress.rewardEquipped(ClickerEconomy.ExpeditionReward.PET)
                    ? View.VISIBLE : View.GONE);
            scene.setNight(selected.contains(WorkshopCosmetics.Item.SCOUT_BACKDROP));
        });
        choices.check(after.getId());
        if (tryCoal || !current.equals(preview)) fitting.addView(choices);
        int height = Math.max(100, Math.min(196, owner.getResources().getConfiguration().screenHeightDp - 175));
        fitting.addView(room, new LinearLayout.LayoutParams(-1, Math.round(height * density)));
        addFittingMotions(owner, fitting, mannequin);
        return fitting;
    }

    static void enableFittingRotation(LobbyHeader.Avatar mannequin) {
        float density = mannequin.getResources().getDisplayMetrics().density;
        mannequin.setOnTouchListener(new View.OnTouchListener() {
            private float startX, startY, angle, startAngle;
            private boolean turning;
            private final int slop = android.view.ViewConfiguration.get(mannequin.getContext()).getScaledTouchSlop();

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        startAngle = angle;
                        turning = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float delta = event.getX() - startX;
                        if (!turning && Math.abs(delta) > slop && Math.abs(delta) > Math.abs(event.getY() - startY)) {
                            turning = true;
                            view.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (turning) {
                            angle = Math.max(-35f, Math.min(60f, startAngle + delta / (3f * density)));
                            mannequin.turn(angle);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        view.getParent().requestDisallowInterceptTouchEvent(false);
                        if (!turning) mannequin.performClick();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        view.getParent().requestDisallowInterceptTouchEvent(false);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    static void addFittingMotions(Activity owner, LinearLayout panel, LobbyHeader.Avatar mannequin) {
        addFittingMotions(owner, panel, mannequin, null);
    }

    private static void addFittingMotions(Activity owner, LinearLayout panel, LobbyHeader.Avatar mannequin,
                                         java.util.function.Consumer<SkinRig.Action> onSelection) {
        if (!LauncherAppearance.motionEnabled(owner)) return;
        RadioGroup motions = new RadioGroup(owner);
        Configuration config = owner.getResources().getConfiguration();
        boolean narrow = config.screenWidthDp < 420 * config.fontScale;
        motions.setOrientation(narrow ? RadioGroup.VERTICAL : RadioGroup.HORIZONTAL);
        RadioButton still = lookChoice(owner, motions, "Стоит");
        RadioButton walk = lookChoice(owner, motions, "Идёт");
        RadioButton wave = lookChoice(owner, motions, "Машет");
        android.content.SharedPreferences prefs = owner.getSharedPreferences(
                "workshop_outfits_" + LauncherChatPanel.currentOwner(owner), Context.MODE_PRIVATE);
        SkinRig.Action selected = switch (prefs.getString("previewMotion", "")) {
            case "WALK" -> SkinRig.Action.WALK;
            case "WAVE" -> SkinRig.Action.WAVE;
            default -> SkinRig.Action.IDLE;
        };
        motions.check(selected == SkinRig.Action.WALK ? walk.getId()
                : selected == SkinRig.Action.WAVE ? wave.getId() : still.getId());
        mannequin.setFittingMotion(selected);
        motions.setOnCheckedChangeListener((group, id) -> {
            SkinRig.Action motion = id == walk.getId() ? SkinRig.Action.WALK
                    : id == wave.getId() ? SkinRig.Action.WAVE : SkinRig.Action.IDLE;
            mannequin.setFittingMotion(motion);
            if (onSelection != null) onSelection.accept(motion);
        });
        panel.addView(motions);
    }

    private static RadioButton lookChoice(Activity owner, RadioGroup group, String title) {
        RadioButton button = new RadioButton(owner);
        button.setId(View.generateViewId());
        button.setText(title);
        button.setTextColor(PAPER);
        button.setButtonTintList(new ColorStateList(new int[][]{
                new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{LauncherAppearance.accent(owner), MUTED}));
        button.setMinHeight(Math.round(48 * owner.getResources().getDisplayMetrics().density));
        group.addView(button, group.getOrientation() == RadioGroup.HORIZONTAL
                ? new RadioGroup.LayoutParams(0, -2, 1) : new RadioGroup.LayoutParams(-1, -2));
        return button;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (getWindow() != null) getWindow().setWindowAnimations(0);
        LinearLayout root = column();
        root.setBackgroundColor(0xb0101419);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        wardrobeHeader = LauncherNavigation.forWorkshop(owner, this::dismiss, this::openWardrobe);
        if (wardrobeHeader != null) root.addView(wardrobeHeader);
        Configuration cfg = owner.getResources().getConfiguration();
        LinearLayout modes = new LinearLayout(owner);
        modes.setPadding(dp(9), 0, dp(9), 0);
        root.addView(modes);
        workshopButton = control("Мастерская", v -> {
            if (fittingLooks != null) closeWardrobe();
        });
        wardrobeButton = control("Гардероб", v -> openWardrobe());
        modes.addView(workshopButton, new LinearLayout.LayoutParams(0, -2, 1));
        modes.addView(wardrobeButton, new LinearLayout.LayoutParams(0, -2, 1));
        workshopActions = new LinearLayout(owner);
        workshopActions.addView(control("Инвентарь", v -> showInventory()), new LinearLayout.LayoutParams(0, -2, 1));
        workshopActions.addView(control("Закрыть", v -> returnToLauncher()), new LinearLayout.LayoutParams(0, -2, 1));
        boolean actionsInHeader = cfg.screenWidthDp >= 525 * Math.max(1f, cfg.fontScale);
        if (actionsInHeader) modes.addView(workshopActions, new LinearLayout.LayoutParams(0, -2, 2));

        ScrollView scroll = new ScrollView(owner);
        workshopScroll = scroll;
        scroll.setFillViewport(true);
        boolean wide = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
                && cfg.screenWidthDp >= 525 * Math.max(1f, cfg.fontScale);
        LinearLayout body = new LinearLayout(owner);
        body.setPadding(dp(9), dp(3), dp(9), dp(8));
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wide) {
            root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            scroll.addView(body);
            root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        }

        FrameLayout stage = new FrameLayout(owner);
        stage.setMinimumHeight(dp(wide ? 205 : 247));
        stage.setBackground(shape(0xff202d3b, 17));
        stage.setClipToOutline(true);
        fittingScene = new FittingScene(owner);
        stage.addView(fittingScene, new FrameLayout.LayoutParams(-1, -1));
        scenery = new ForgeLight(owner);
        fittingScene.addView(scenery, new FrameLayout.LayoutParams(-1, -1));
        body.addView(stage, wide ? new LinearLayout.LayoutParams(0, -1, 1)
                                : new LinearLayout.LayoutParams(-1, dp(260)));
        FrameLayout.LayoutParams avatarBounds = new FrameLayout.LayoutParams(-1, -1);
        avatarBounds.topMargin = dp(60);
        avatarBounds.bottomMargin = dp(25);
        fittingScene.addView(avatar, avatarBounds);
        pet = new ScoutPet(owner);
        pet.setOnClickListener(v -> {
            if (pet.firefly) { pet.react(); return; }
            LinearLayout poses = column();
            ScrollView scrollPoses = new ScrollView(owner);
            scrollPoses.addView(poses);
            AlertDialog sheet = CrDialogs.builder(owner).setTitle("Уголёк · движения")
                    .setView(scrollPoses).setNegativeButton("Закрыть", null).create();
            poses.addView(text("Копай и отдыхай с Угольком, чтобы открыть движения.", 15, PAPER, false));
            String[] labels = {"Прыгнуть", "Поклон · " + game.petHits() + " / 100 ударов",
                    "Потянуться · " + game.petRestMillis() / 60_000 + " / 15 мин отдыха"};
            for (int i = 0; i < labels.length; i++) {
                final int pose = i;
                Button play = control(labels[i], click -> {
                    sheet.dismiss();
                    pet.pose(pose);
                });
                play.setEnabled(i == 0 || (i == 1 ? game.petHits() >= ClickerEconomy.PET_HITS
                        : game.petRestMillis() >= ClickerEconomy.PET_REST));
                poses.addView(play, spaced());
            }
            sheet.show();
        });
        pet.placeBesideAvatar(fittingScene, dp(27));
        worn = new WornGear(avatar, true);
        avatar.setFocusable(true);
        buttonRole(avatar);
        avatar.setContentDescription("Нажать на персонажа");
        avatar.setOnClickListener(v -> {
            if (fittingLooks != null) avatar.walk(); else tap();
        });
        LinearLayout wallet = column();
        wallet.setPadding(dp(14), dp(6), dp(10), 0);
        workshopWallet = wallet;
        wallet.addView(text("Искры", 14, GOLD, true));
        balance = text("0", 28, PAPER, true);
        balance.setMaxLines(2);
        balance.setAutoSizeTextTypeUniformWithConfiguration(13, 28, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        balance.setGravity(Gravity.TOP | Gravity.START);
        balance.setOnClickListener(v -> showExactBalance());
        wallet.addView(balance, new LinearLayout.LayoutParams(-1, dp(49)));
        stage.addView(wallet, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.START));
        reward = text("", 21, GOLD, true);
        reward.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams rewardPos = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        rewardPos.topMargin = dp(47);
        stage.addView(reward, rewardPos);
        prompt = text("Касайся персонажа", 14, MUTED, false);
        prompt.setGravity(Gravity.CENTER);
        prompt.setPadding(dp(6), dp(3), dp(6), dp(5));
        stage.addView(prompt, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        LinearLayout tools = column();
        workshopTools = tools;
        if (!actionsInHeader) tools.addView(workshopActions);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(wide ? dp(12) : 0, wide ? 0 : dp(8), 0, 0);
        LinearLayout panelHost = body;
        if (wide) {
            body.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1.05f));
            panelHost = column();
            scroll.addView(panelHost);
        }
        panelHost.addView(tools, new LinearLayout.LayoutParams(-1, -2));
        wardrobePanel = column();
        wardrobePanel.setPadding(tools.getPaddingLeft(), tools.getPaddingTop(), 0, 0);
        wardrobePanel.setVisibility(View.GONE);
        panelHost.addView(wardrobePanel, new LinearLayout.LayoutParams(-1, -2));
        rate = text("", 15, MUTED, false);
        tools.addView(rate);
        miningMotion = text("", 13, MUTED, false);
        miningMotion.setVisibility(View.GONE);
        tools.addView(miningMotion);
        awaySummary = text("", 14, GOLD, false);
        awaySummary.setVisibility(View.GONE);
        awaySummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        tools.addView(awaySummary, spaced());
        tool = new Upgrade(true);
        mining = new Upgrade(false);
        tools.addView(tool.view, spaced());
        tools.addView(mining.view, spaced());
        expedition = control("Экспедиция радара", v -> showExpedition());
        tools.addView(expedition, spaced());
        if (owner instanceof MainActivity launcher) {
            tools.addView(control("Разведка радара · кристаллы", v -> {
                dismiss();
                launcher.openRadarRewards();
            }), spaced());
        }
        LinearLayout gestures = new LinearLayout(owner);
        boolean stack = cfg.fontScale > 1.25f || (wide ? cfg.screenWidthDp / 2 - 35 : cfg.screenWidthDp - 18) < 225;
        gestures.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        addGesture(gestures, "Привет", "Помахать", () -> avatar.play(false), stack);
        addGesture(gestures, "Прыжок", "Прыгнуть", () -> avatar.play(true), stack);
        addGesture(gestures, "Шаг", "Пройтись", avatar::walk, stack);
        tools.addView(gestures, spaced());
        equipped = text("", 14, MUTED, false);
        tools.addView(equipped, spaced());
        setContentView(new LauncherBackdrop(owner, null).behind(root));
        if (startInWardrobe) openWardrobe();
        else {
            showMode(false);
            update();
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && !running && balance != null) {
            shopOutfit = WorkshopCosmetics.equipped(owner);
            running = true;
            postponeIdleStrike();
            pulse.run();
        } else if (!focused) {
            stopClock();
            if (!childDialogOpen) game.pause();
        }
    }

    private final Runnable pulse = new Runnable() {
        @Override public void run() {
            if (!running) return;
            game.tick();
            update();
            // Leave a quiet interval for accessibility to finish reading between idle payouts.
            clock.postDelayed(this, 1500);
        }
    };

    private void stopClock() {
        running = false;
        clock.removeCallbacks(pulse);
        clock.removeCallbacks(idleStrike);
    }

    @Override protected void onStop() {
        stopClock();
        game.pause();
        clock.removeCallbacksAndMessages(null);
        if (reward != null) reward.animate().cancel();
        if (current.get() == this) current.clear();
        super.onStop();
    }

    private void tap() {
        BigInteger amount = game.tap();
        animateStrike(true);
        pet.react();
        postponeIdleStrike();
        showReward(amount);
        update();
        AccessibilityManager access = owner.getSystemService(AccessibilityManager.class);
        long now = SystemClock.uptimeMillis();
        if (access != null && access.isTouchExplorationEnabled() && now - lastSpokenReward >= 700) {
            avatar.announceForAccessibility("Баланс искр: " + formatSparks(game.balance()));
            lastSpokenReward = now;
        }
    }

    private void showReward(BigInteger amount) {
        lastTap = SystemClock.uptimeMillis();
        if (burst.signum() == 0 || fading) {
            burstId++;
            if (fading) reward.animate().cancel();
            fading = false;
            burst = BigInteger.ZERO;
            reward.setAlpha(1f);
            reward.setTranslationY(0);
            clock.postDelayed(finishBurst, 650);
        }
        burst = burst.add(amount);
        setText(reward, "+" + formatSparks(burst));
    }

    private final Runnable finishBurst = new Runnable() {
        @Override public void run() {
            long remaining = 650 - (SystemClock.uptimeMillis() - lastTap);
            if (remaining > 0) {
                clock.postDelayed(this, remaining);
                return;
            }
            final int id = burstId;
            Runnable clear = () -> {
                if (burstId != id) return;
                reward.setText("");
                burst = BigInteger.ZERO;
                fading = false;
            };
            if (LauncherAppearance.motionEnabled(owner)) {
                fading = true;
                reward.animate().translationY(-dp(15)).alpha(0).setDuration(250).withEndAction(clear).start();
            } else {
                clear.run();
            }
        }
    };

    private void postponeIdleStrike() {
        clock.removeCallbacks(idleStrike);
        if (running && fittingLooks == null && game.perSecond().signum() > 0 && LauncherAppearance.motionEnabled(owner))
            clock.postDelayed(idleStrike, strikeInterval());
    }

    private final Runnable idleStrike = () -> {
        if (!running || !LauncherAppearance.motionEnabled(getContext())) return;
        animateStrike(false);
        postponeIdleStrike();
    };

    private int trainingLevel() {
        return game.miningLevel().min(BigInteger.valueOf(40)).intValue();
    }

    private long strikeInterval() {
        int pace = Math.min(20, Math.max(0, game.perSecond().bitLength() - 1));
        return Math.max(475, 1400 - trainingLevel() * 45L - pace * 23L);
    }

    private void animateStrike(boolean manual) {
        int level = trainingLevel();
        SkinRig.Strike style = SkinRig.Strike.LEAD;
        if (level >= 24) {
            int beat = Math.floorMod(strikeInSeries, 3);
            style = beat == 0 ? SkinRig.Strike.LEAD : beat == 1 ? SkinRig.Strike.OTHER : SkinRig.Strike.BOTH;
        } else if (level >= 10) {
            style = SkinRig.Strike.BOTH;
        } else if (level >= 4 && (strikeInSeries & 1) == 1) {
            style = SkinRig.Strike.OTHER;
        }
        if (avatar.mine(style, Math.min(520, strikeInterval() - 45), manual)) strikeInSeries++;
    }

    private final Runnable clearDiscovery = () -> {
        prompt.setText(fittingLooks == null ? "Касайся персонажа" : "Проведи вбок, чтобы повернуть");
        prompt.setTextColor(MUTED);
        prompt.setBackgroundColor(0x00000000);
    };

    private void celebrateDiscovery(WorkshopGear.Item item) {
        clock.removeCallbacks(clearDiscovery);
        prompt.setText("В коллекции · " + item.name);
        prompt.setTextColor(GOLD);
        prompt.setBackgroundColor(0xec1c2834);
        prompt.announceForAccessibility("В коллекции новый предмет: " + item.name);
        clock.postDelayed(clearDiscovery, 6000);
    }

    private void addGesture(LinearLayout row, String caption, String description, Runnable action, boolean stack) {
        Button btn = control(caption, v -> {
            postponeIdleStrike();
            action.run();
        });
        btn.setContentDescription(description);
        btn.setSingleLine(true);
        LinearLayout.LayoutParams params = stack ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -2, 1);
        if (row.getChildCount() > 0) {
            if (stack) params.topMargin = dp(4);
            else params.leftMargin = dp(4);
        }
        row.addView(btn, params);
    }

    private void showExpedition() {
        ScrollView scroll = new ScrollView(owner);
        LinearLayout content = column();
        content.setPadding(dp(16), dp(10), dp(16), dp(14));
        scroll.addView(content);
        LinearLayout routes = new LinearLayout(owner);
        content.addView(routes, spaced());
        Button amberRoute = control(ClickerEconomy.Expedition.AMBER.title, v -> {});
        Button geodeRoute = control(ClickerEconomy.Expedition.GEODE.title, v -> {});
        routes.addView(amberRoute, new LinearLayout.LayoutParams(0, -2, 1));
        routes.addView(geodeRoute, new LinearLayout.LayoutParams(0, -2, 1));
        RadarMap map = new RadarMap(owner);
        content.addView(map, new LinearLayout.LayoutParams(-1, dp(98)));
        TextView progress = text("", 15, PAPER, false);
        progress.setLineSpacing(dp(4), 1);
        content.addView(progress, spaced());
        TextView collection = text("Награды экспедиции", 16, GOLD, true);
        content.addView(collection, spaced());
        Button claim = control("Забрать награды", v -> {});
        content.addView(claim, spaced());
        LinearLayout list = column();
        content.addView(list);
        Button deep = control("", v -> {
            BigInteger prize = game.claimDeepRun();
            if (prize.signum() > 0) {
                showReward(prize);
                v.setEnabled(false);
                v.announceForAccessibility("Получено искр: " + formatSparks(prize));
            }
        });
        content.addView(deep, spaced());
        for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values()) {
            Button toggle = control("", v -> {});
            toggle.setTag(item);
            toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            list.addView(toggle, spaced());
        }
        AlertDialog dialog = CrDialogs.builder(owner).setTitle("Экспедиции радара")
                .setView(scroll).setPositiveButton("К добыче", null).create();
        class Briefing implements Runnable {
            ClickerEconomy.Expedition route = game.expeditionCompleted(ClickerEconomy.Expedition.AMBER)
                    ? ClickerEconomy.Expedition.GEODE : ClickerEconomy.Expedition.AMBER;

            void render() {
                boolean geode = route == ClickerEconomy.Expedition.GEODE;
                boolean deepOpen = geode && game.expeditionCompleted(route);
                deep.setVisibility(deepOpen ? View.VISIBLE : View.GONE);
                if (deepOpen) {
                    BigInteger goal = game.deepGoal(), current = game.deepProgress();
                    boolean done = current.equals(goal);
                    setText(deep, "Глубинная выработка · ярус " + game.deepLevel() + "\n"
                            + formatSparks(current) + " / " + formatSparks(goal) + " добыто · "
                            + (done ? "Забрать " : "Награда: ") + formatSparks(goal.divide(BigInteger.valueOf(5))) + " искр");
                    deep.setEnabled(done);
                }
                boolean complete = game.expeditionCompleted(route);
                boolean ready = game.expeditionReady(route);
                boolean amberComplete = game.expeditionCompleted(ClickerEconomy.Expedition.AMBER);
                geodeRoute.setVisibility(amberComplete ? View.VISIBLE : View.GONE);
                if (amberRoute.isSelected() == geode) {
                    amberRoute.setSelected(!geode);
                    geodeRoute.setSelected(geode);
                }
                map.setGeode(geode);
                if (geode) {
                    int training = game.geodeTraining(), mined = game.geodeMined(), offline = game.geodeOffline();
                    map.setSignals(amberComplete, training == ClickerEconomy.GEODE_TRAINING,
                            mined == ClickerEconomy.GEODE_MINED, offline == ClickerEconomy.GEODE_OFFLINE);
                    setText(progress, complete ? "Разлом исследован. Кристальная пещера доступна в наградах."
                            : "Добыча после Янтарной штольни\n"
                            + "Навык добычи  " + training + " / " + ClickerEconomy.GEODE_TRAINING + "\n"
                            + "Добыть самостоятельно  " + mined + " / " + ClickerEconomy.GEODE_MINED + "\n"
                            + "Из них за время отсутствия  " + offline + " / " + ClickerEconomy.GEODE_OFFLINE);
                } else {
                    boolean pick = game.earned(ClickerEconomy.Achievement.PICKAXE);
                    int taps = game.expeditionTaps(), mined = game.expeditionMined(), offline = game.expeditionOffline();
                    map.setSignals(pick, taps == ClickerEconomy.EXPEDITION_TAPS,
                            mined == ClickerEconomy.EXPEDITION_MINED, offline == ClickerEconomy.EXPEDITION_OFFLINE);
                    setText(progress, complete ? "Штольня исследована. Награды доступны в этом журнале."
                            : (pick ? "✓ " : "○ ") + "Купить деревянную кирку\n"
                            + "Коснуться персонажа  " + taps + " / " + ClickerEconomy.EXPEDITION_TAPS + "\n"
                            + "Добыть самостоятельно  " + mined + " / " + ClickerEconomy.EXPEDITION_MINED + "\n"
                            + "Добыть за время отсутствия  " + offline + " / " + ClickerEconomy.EXPEDITION_OFFLINE);
                }
                setText(claim, complete ? "Посмотреть награды" : "Забрать награды");
                claim.setEnabled(complete || ready);
                for (int i = 0; i < list.getChildCount(); i++) {
                    Button toggle = (Button)list.getChildAt(i);
                    ClickerEconomy.ExpeditionReward item = (ClickerEconomy.ExpeditionReward)toggle.getTag();
                    toggle.setVisibility(item.expedition == route ? View.VISIBLE : View.GONE);
                    boolean equipped = game.rewardEquipped(item);
                    boolean previewPet = !complete && item == ClickerEconomy.ExpeditionReward.PET;
                    setText(toggle, item.title + " · " + item.category
                            + (complete ? equipped ? "\nНадето · в гардероб" : "\nПримерить"
                            : previewPet ? "\nПосмотреть с персонажем" : ""));
                    toggle.setEnabled(complete || previewPet);
                    toggle.setSelected(equipped);
                }
            }

            @Override public void run() {
                if (!dialog.isShowing()) return;
                if (scroll.hasWindowFocus()) {
                    game.tick();
                    render();
                }
                clock.postDelayed(this, 1500);
            }
        }
        Briefing briefing = new Briefing();
        amberRoute.setOnClickListener(v -> {
            briefing.route = ClickerEconomy.Expedition.AMBER;
            briefing.render();
        });
        geodeRoute.setOnClickListener(v -> {
            briefing.route = ClickerEconomy.Expedition.GEODE;
            briefing.render();
        });
        claim.setOnClickListener(v -> {
            if (!game.expeditionCompleted(briefing.route)) {
                if (!game.claimExpedition(briefing.route)) return;
                briefing.render();
                collection.announceForAccessibility("Экспедиция «" + briefing.route.title + "» завершена. Награды получены.");
            }
            ExpeditionPrizeSheet.show(owner, briefing.route, item -> {
                dialog.dismiss();
                showFittingRoom(item);
            });
        });
        for (int i = 0; i < list.getChildCount(); i++) {
            Button toggle = (Button)list.getChildAt(i);
            ClickerEconomy.ExpeditionReward item = (ClickerEconomy.ExpeditionReward)toggle.getTag();
            toggle.setOnClickListener(v -> {
                if (item == ClickerEconomy.ExpeditionReward.PET && !game.expeditionCompleted(item.expedition)) {
                    EnumSet<WorkshopCosmetics.Item> equipped = WorkshopCosmetics.equipped(owner);
                    ScrollView preview = new ScrollView(owner);
                    preview.addView(fittingRoom(owner, equipped, equipped, "С Угольком", true));
                    CrDialogs.builder(owner).setTitle("Уголёк · примерка").setView(preview)
                            .setNegativeButton("Назад", null).show();
                    return;
                }
                dialog.dismiss();
                showFittingRoom(item);
            });
        }
        dialog.setOnDismissListener(ignored -> {
            childDialogOpen = false;
            clock.removeCallbacks(briefing);
            game.save();
            update();
        });
        childDialogOpen = true;
        dialog.show();
        briefing.render();
        briefing.run();
    }

    private void showInventory() {
        WorkshopGear.Item next = game.nextItem();
        showInventory(next == null ? game.heldItem() : next);
    }

    private boolean gearVisible(WorkshopGear.Item gear, WorkshopGear.Item next) {
        return game.isOwned(gear) || gear == next || (next != null
                && game.market().indexOf(gear) == game.market().indexOf(next) + 1);
    }

    private String gearStage(WorkshopGear.Item gear) {
        return "Ступень " + (game.market().indexOf(gear) + 1) + " из " + game.market().size();
    }

    private String gearFigures(WorkshopGear.Item gear) {
        BigInteger tap = game.tapPowerWith(gear);
        BigInteger passive = game.perSecondWith(gear);
        return formatSparks(tap) + " за тап" + yieldChange(tap, game.tapPower())
                + "  ·  " + formatSparks(passive) + " в секунду" + yieldChange(passive, game.perSecond());
    }

    private static String yieldChange(BigInteger projected, BigInteger current) {
        BigInteger diff = projected.subtract(current);
        return diff.signum() == 0 ? "" : " (" + (diff.signum() > 0 ? "+" : "−") + formatSparks(diff.abs()) + ")";
    }

    private String gearDescription(WorkshopGear.Item gear) {
        String stage = gearStage(gear);
        if (game.isOwned(gear)) return stage + " · В коллекции\n" + gearFigures(gear);
        WorkshopGear.Item next = game.nextItem();
        if (gear != next && next != null)
            return stage + " · Закрыто\nСначала купи «" + next.name + "». Цена предмета — "
                    + formatSparks(game.itemPrice(gear)) + " искр.";
        BigInteger missing = game.itemPrice(gear).subtract(game.balance());
        return stage + (missing.signum() > 0 ? " · Не хватает " + formatSparks(missing) + " искр"
                : " · Доступно для покупки") + "\nПосле покупки и экипировки · " + gearFigures(gear);
    }

    private void showInventory(WorkshopGear.Item initialGear) {
        LinearLayout wardrobe = column();
        wardrobe.setPadding(dp(16), dp(6), dp(16), dp(4));
        LinearLayout outer = column();
        LinearLayout tabs = new LinearLayout(owner);
        boolean across = owner.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                && owner.getResources().getConfiguration().screenWidthDp >= 525
                && owner.getResources().getConfiguration().fontScale <= 1.25f;
        if (across) {
            outer.setOrientation(LinearLayout.HORIZONTAL);
            tabs.setOrientation(LinearLayout.VERTICAL);
            tabs.setPadding(dp(6), 0, 0, 0);
        }
        outer.addView(tabs, across ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(-1, -2));
        FrameLayout preview = new FrameLayout(owner);
        preview.setBackground(shape(0xff202d3b, 12));
        LobbyHeader.Avatar mannequin = new LobbyHeader.Avatar(owner, avatar.skin);
        mannequin.slim = avatar.slim;
        preview.addView(mannequin);
        WornGear sample = new WornGear(mannequin, false);
        mannequin.setContentDescription("Помахать с предметом");
        mannequin.setOnClickListener(v -> mannequin.play(false));
        int height = owner.getResources().getConfiguration().screenHeightDp;
        wardrobe.addView(preview, new LinearLayout.LayoutParams(-1, dp(Math.max(56, Math.min(137, height - 315)))));
        TextView caption = text("", 17, PAPER, true);
        TextView details = text("", 14, MUTED, false);
        wardrobe.addView(caption, spaced());
        wardrobe.addView(details, spaced());
        HorizontalScrollView shelf = new HorizontalScrollView(owner);
        LinearLayout choices = new LinearLayout(owner);
        shelf.addView(choices);
        wardrobe.addView(shelf, spaced());
        Button use = control("", v -> {});
        wardrobe.addView(use, spaced());
        class Selection implements Runnable {
            WorkshopGear.Item item = initialGear;
            boolean browsing;

            void render() {
                boolean owned = game.isOwned(item);
                boolean armor = "armor".equals(item.kind);
                boolean equipped = item == (armor ? game.armorItem() : game.heldItem());
                WorkshopGear.Item nextGear = game.nextItem();
                boolean next = item == nextGear;
                for (int i = 0; i < choices.getChildCount(); i++) {
                    Button choice = (Button) choices.getChildAt(i);
                    WorkshopGear.Item gear = (WorkshopGear.Item) choice.getTag();
                    boolean visible = gearVisible(gear, nextGear);
                    choice.setVisibility(visible ? View.VISIBLE : View.GONE);
                    if (visible) {
                        boolean locked = !game.isOwned(gear) && gear != nextGear;
                        setText(choice, locked ? gear.name + " · закрыто" : gear.name);
                        choice.setSelected(gear == item);
                    }
                }
                sample.show(armor ? game.heldItem() : item, armor ? item : game.armorItem(),
                        game.rewardEquipped(ClickerEconomy.ExpeditionReward.VISOR),
                        shopOutfit.contains(WorkshopCosmetics.Item.SCOUT_HOOD));
                String equippedLabel = armor ? "Надето" : "В руке";
                setText(caption, item.name + (equipped ? " · " + equippedLabel : " · Предпросмотр"));
                setText(details, gearDescription(item) + (owned ? "" : "\nБаланс · " + formatSparks(game.balance()) + " искр"));
                setText(use, owned ? equipped ? equippedLabel : armor ? "Надеть" : "Взять в руку"
                        : next ? "Купить за " + formatSparks(game.itemPrice(item)) + " искр" : "Пока закрыто");
                boolean enabled = owned ? !equipped : next && game.canBuy(item);
                if (use.isEnabled() != enabled) use.setEnabled(enabled);
            }

            @Override public void run() {
                if (!browsing) return;
                if (wardrobe.hasWindowFocus()) {
                    game.tick();
                    render();
                }
                clock.postDelayed(this, 1500);
            }

            void accept() {
                game.tick();
                boolean owned = game.isOwned(item);
                if (owned ? game.equip(item) : game.buyItem(item)) {
                    mannequin.react(false);
                    if (!owned) celebrateDiscovery(item);
                    use.announceForAccessibility(owned ? "Надето: " + item.name : "Куплено: " + item.name);
                    update();
                }
                render();
            }
        }
        Selection selection = new Selection();
        for (WorkshopGear.Item item : game.market()) {
            Button pick = control(item.name, v -> {
                selection.item = item;
                selection.render();
                mannequin.react(false);
            });
            pick.setTag(item);
            pick.setSelected(item == selection.item);
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-2, -2);
            spacing.rightMargin = dp(5);
            choices.addView(pick, spacing);
        }
        use.setOnClickListener(v -> selection.accept());
        selection.render();
        ScrollView scroll = new ScrollView(owner);
        outer.addView(scroll, across ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2));
        LinearLayout journal = column();
        journal.setPadding(dp(12), dp(6), dp(12), dp(4));
        String[] sections = {"Вещи", "Улучшения", "Достижения"};
        class Notebook {
            int current;
            void show(int section) {
                current = section;
                scroll.removeAllViews();
                for (int i = 0; i < tabs.getChildCount(); i++) {
                    Button tab = (Button)tabs.getChildAt(i);
                    tab.setSelected(i == section);
                }
                if (section == 0) {
                    selection.render();
                    scroll.addView(wardrobe);
                } else {
                    journal.removeAllViews();
                    if (section == 1) perks(); else badges();
                    scroll.addView(journal);
                }
                scroll.scrollTo(0, 0);
            }
            void perks() {
                for (ClickerEconomy.Perk perk : ClickerEconomy.Perk.values()) {
                    if (!game.unlocked(perk)) {
                        journal.addView(text("Следующее улучшение откроется с предметом «"
                                + WorkshopGear.byId(perk.itemId).name + "»", 14, MUTED, false), spaced());
                        break;
                    }
                    boolean learned = game.has(perk);
                    String price = learned ? "Изучено" : formatSparks(perk.price) + " искр";
                    Button row = control(perk.title + "  ·  " + price + "\n" + perk.effect(), v -> {
                        if (game.learn(perk)) {
                            v.announceForAccessibility("Изучено: " + perk.title);
                            update();
                        } else {
                            BigInteger missing = perk.price.subtract(game.balance());
                            if (missing.signum() > 0) {
                                ((Button)v).setText(perk.title + "  ·  Не хватает " + formatSparks(missing) + " искр\n" + perk.effect());
                            }
                        }
                        if (game.has(perk)) show(1);
                    });
                    row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    row.setEnabled(!learned);
                    journal.addView(row, spaced());
                }
            }
            void badges() {
                if (game.firstPickMillis() >= 0 || game.firstExpeditionMillis() >= 0) {
                    journal.addView(text("Время в Мастерской", 16, GOLD, true), spaced());
                    milestone("До первой кирки", game.firstPickMillis());
                    milestone("До первой награды за экспедицию", game.firstExpeditionMillis());
                }
                for (ClickerEconomy.Achievement a : ClickerEconomy.Achievement.values()) {
                    boolean earned = game.earned(a);
                    journal.addView(text((earned ? "✓  " : "") + a.title, 16, earned ? GOLD : PAPER, true), spaced());
                    journal.addView(text(a.task, 14, MUTED, false));
                }
            }
            void milestone(String title, long millis) {
                if (millis >= 0) journal.addView(text(title + " · "
                        + android.text.format.DateUtils.formatElapsedTime(millis / 1000), 14, MUTED, false));
            }
        }
        Notebook book = new Notebook();
        for (int i = 0; i < sections.length; i++) {
            final int section = i;
            tabs.addView(control(sections[i], v -> book.show(section)), across
                    ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1));
        }
        book.show(0);
        // The game activity has no action bar theme; use a dark dialog with
        // native focus, list scrolling and Back for phones and TalkBack.
        AlertDialog dialog = CrDialogs.builder(owner)
                .setTitle("Инвентарь").setView(outer)
                .setPositiveButton(fittingLooks == null ? "К добыче" : "К примерке", null).create();
        dialog.setOnDismissListener(ignored -> {
            childDialogOpen = false;
            selection.browsing = false;
            clock.removeCallbacks(selection);
            game.save();
            if (fittingLooks != null) refreshWardrobeChoices();
        });
        childDialogOpen = true;
        dialog.show();
        if (fittingLooks == null) wardrobe.addView(control("Открыть гардероб", v -> {
            dialog.dismiss();
            openWardrobe();
        }), spaced());
        selection.browsing = true;
        selection.run();
    }

    private void openWardrobe() {
        showFittingRoom(null);
    }

    private void showMode(boolean fitting) {
        setTitle(fitting ? "Гардероб" : "Мастерская искр");
        workshopButton.setSelected(!fitting);
        wardrobeButton.setSelected(fitting);
        if (wardrobeHeader != null) wardrobeHeader.selectWardrobe(fitting);
        workshopActions.setVisibility(fitting ? View.GONE : View.VISIBLE);
        workshopWallet.setVisibility(fitting ? View.GONE : View.VISIBLE);
        reward.setVisibility(fitting ? View.GONE : View.VISIBLE);
        FrameLayout.LayoutParams size = (FrameLayout.LayoutParams) avatar.getLayoutParams();
        size.topMargin = dp(fitting ? 8 : 60);
        avatar.setLayoutParams(size);
    }

    private void showFittingRoom(ClickerEconomy.ExpeditionReward preview) {
        if (fittingLooks != null) return;
        workshopScrollBeforeFitting = workshopScroll.getScrollY();
        fittingOwner = LauncherChatPanel.currentOwner(owner);
        fittingLooks = WorkshopCosmetics.equipped(owner);
        ownedLooks = WorkshopCosmetics.owned(owner);
        fittingRewards.clear();
        for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values())
            if (game.rewardEquipped(item)) fittingRewards.add(item);
        if (preview != null && game.expeditionCompleted(preview.expedition)) previewReward(preview);
        fittingHand = game.heldItem();
        fittingArmor = game.armorItem();
        inspectedGear = fittingHand;
        fittingFinish = amberFinish;
        fittingGreeting = greeting;
        showMode(true);
        clock.removeCallbacks(idleStrike);
        workshopTools.setVisibility(View.GONE);
        wardrobePanel.removeAllViews();
        wardrobePanel.setVisibility(View.VISIBLE);
        LinearLayout fittingTitle = new LinearLayout(owner);
        fittingTitle.setGravity(Gravity.CENTER_VERTICAL);
        int artSize = owner.getResources().getConfiguration().screenHeightDp < 360 ? 32 : 40;
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(artSize), dp(artSize));
        iconSize.setMarginEnd(dp(8));
        fittingTitle.addView(SectionArt.thumbnail(owner, "wardrobe", artSize), iconSize);
        TextView title = text("Примерка", 21, PAPER, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        fittingTitle.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        wardrobePanel.addView(fittingTitle);
        addWardrobeActions(control("Библиотека скинов", v -> SkinLibrary.open(owner, this::dismiss)),
                control("Сохранённые образы", v -> outfitSlots()));
        LinearLayout companions = wardrobeRow("Питомцы");
        ClickerEconomy.ExpeditionReward coal = ClickerEconomy.ExpeditionReward.PET;
        WorkshopCosmetics.Item firefly = WorkshopCosmetics.Item.SCOUT_PET;
        companions.addView(wardrobeChoice(coal.title, coal, () -> {
            if (!fittingRewards.remove(coal)) previewReward(coal);
        }));
        companions.addView(wardrobeChoice(firefly.title, firefly, () -> {
            WorkshopCosmetics.changeEquipment(fittingLooks, firefly);
            if (fittingLooks.contains(firefly)) fittingRewards.remove(coal);
        }));
        fittingMotion = null;
        addFittingMotions(owner, wardrobePanel, avatar, motion -> fittingMotion = motion);
        if (game.expeditionCompleted(ClickerEconomy.Expedition.AMBER)) {
            LinearLayout finishes = wardrobeRow("Отделка инструмента");
            finishes.addView(wardrobeChoice(Detail.PLAIN.title, Detail.PLAIN, () -> fittingFinish = false));
            finishes.addView(wardrobeChoice(Detail.AMBER.title, Detail.AMBER, () -> fittingFinish = true));
        } else wardrobePanel.addView(text("Янтарная отделка откроется за экспедицию «Янтарная штольня».", 14, MUTED, false));
        LinearLayout greetings = wardrobeRow("Эмоция при входе в Мастерскую");
        for (Detail detail : new Detail[]{Detail.CALM, Detail.WAVE, Detail.JUMP})
            greetings.addView(wardrobeChoice(detail.title, detail, () -> {
                fittingGreeting = detail;
                playGreeting(detail);
            }));
        for (boolean armor : new boolean[]{false, true}) {
            LinearLayout row = null;
            for (WorkshopGear.Item item : game.market()) {
                if (armor != "armor".equals(item.kind)) continue;
                if (row == null) row = wardrobeRow(armor ? "Броня" : "В руке");
                row.addView(wardrobeChoice(item.name, item, () -> {
                    inspectedGear = item;
                    if (armor) fittingArmor = item; else fittingHand = item;
                }));
            }
        }
        fittingGearDetails = text("", 14, MUTED, false);
        wardrobePanel.addView(fittingGearDetails, spaced());
        LinearLayout rewards = null;
        for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values()) {
            if (item == coal || !game.expeditionCompleted(item.expedition)) continue;
            if (rewards == null) rewards = wardrobeRow("Коллекция экспедиций · "
                    + java.util.Arrays.stream(ClickerEconomy.ExpeditionReward.values())
                        .filter(reward -> game.expeditionCompleted(reward.expedition)).count()
                    + " / " + ClickerEconomy.ExpeditionReward.values().length);
            rewards.addView(wardrobeChoice(item.title, item, () -> {
                if (fittingRewards.remove(item)) return;
                previewReward(item);
            }));
        }
        LinearLayout row = wardrobeRow("Косметика");
        wardrobePanel.addView(text("Питомец и капюшон видны на главной и в Мастерской. Фон меняется в Мастерской.",
                14, MUTED, false));
        for (WorkshopCosmetics.Item item : WorkshopCosmetics.Item.values()) {
            if (item == firefly) continue;
            row.addView(wardrobeChoice(item.title, item, () -> {
                WorkshopCosmetics.changeEquipment(fittingLooks, item);
                if (!fittingLooks.contains(item)) return;
                switch (item) {
                    case SCOUT_HOOD: fittingRewards.remove(ClickerEconomy.ExpeditionReward.VISOR); break;
                    case SCOUT_BACKDROP:
                        fittingRewards.remove(ClickerEconomy.ExpeditionReward.BACKDROP);
                        fittingRewards.remove(ClickerEconomy.ExpeditionReward.GEODE_BACKDROP);
                        break;
                }
            }));
        }
        if (fittingOwner > 0) wardrobePanel.addView(control("Восстановить вещи аккаунта", v ->
                LauncherShopPanel.restoreWardrobe(owner, () -> {
                    if (!isShowing() || fittingLooks == null) return;
                    if (fittingOwner != LauncherChatPanel.currentOwner(owner)) {
                        closeWardrobe();
                        return;
                    }
                    ownedLooks = WorkshopCosmetics.owned(owner);
                    refreshWardrobeChoices();
                    drawOutfit();
                })), spaced());
        applyOutfitButton = control("Применить", v -> {
            if (ownsFittingOutfit() && WorkshopCosmetics.applyOutfit(owner, fittingOwner, fittingLooks)) {
                amberFinish = fittingFinish;
                greeting = fittingGreeting;
                android.content.SharedPreferences.Editor settings =
                        owner.getSharedPreferences("workshop_outfits_" + fittingOwner, 0).edit();
                settings.putBoolean("amberFinish", amberFinish).putString("greeting", greeting.name());
                if (fittingMotion != null) settings.putString("previewMotion", fittingMotion.name());
                settings.apply();
                for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values())
                    if (game.rewardEquipped(item) != fittingRewards.contains(item))
                        game.equipReward(item, fittingRewards.contains(item));
                if (fittingHand != game.heldItem()) game.equip(fittingHand);
                if (fittingArmor != game.armorItem()) {
                    if (fittingArmor == null) game.removeArmor();
                    else game.equip(fittingArmor);
                }
            } else {
                CrNotice.show(owner, "Коллекция изменилась. Открой гардероб снова.", android.widget.Toast.LENGTH_SHORT);
            }
            closeWardrobe();
        });
        ButtonArt.apply(applyOutfitButton, true);
        addWardrobeActions(applyOutfitButton, control("Отмена", v -> closeWardrobe()));
        refreshWardrobeChoices();
        enableFittingRotation(avatar);
        avatar.setContentDescription("Повернуть персонажа свайпом. Нажмите, чтобы пройтись");
        clock.removeCallbacks(clearDiscovery);
        clearDiscovery.run();
        if (preview != null) setText(prompt, "Примерка · " + preview.title);
        wardrobePanel.announceForAccessibility(preview == null ? "Гардероб. Примерка" : "Примерка · " + preview.title);
        workshopScroll.post(() -> {
            if (fittingLooks != null) workshopScroll.scrollTo(0, 0);
        });
        if (workshopScroll.isLaidOut()) revealWorkshopPanel(wardrobePanel, workshopTools, true);
        drawOutfit();
    }

    private void previewReward(ClickerEconomy.ExpeditionReward item) {
        switch (item) {
            case BACKDROP:
                fittingRewards.remove(ClickerEconomy.ExpeditionReward.GEODE_BACKDROP);
                fittingLooks.remove(WorkshopCosmetics.Item.SCOUT_BACKDROP);
                break;
            case GEODE_BACKDROP:
                fittingRewards.remove(ClickerEconomy.ExpeditionReward.BACKDROP);
                fittingLooks.remove(WorkshopCosmetics.Item.SCOUT_BACKDROP);
                break;
            case VISOR: fittingLooks.remove(WorkshopCosmetics.Item.SCOUT_HOOD); break;
            case PET: fittingLooks.remove(WorkshopCosmetics.Item.SCOUT_PET); break;
        }
        fittingRewards.add(item);
    }

    private void revealWorkshopPanel(View panel, View previous, boolean enteringWardrobe) {
        previous.animate().cancel();
        panel.animate().cancel();
        panel.setTranslationX(0f);
        if (!LauncherAppearance.motionEnabled(owner)) return;
        int direction = panel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1 : 1;
        panel.setTranslationX(direction * dp(enteringWardrobe ? 16 : -12));
        panel.animate().translationX(0f).setDuration(enteringWardrobe ? 190L : 150L)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    private LinearLayout wardrobeRow(String title) {
        TextView heading = text(title, 14, MUTED, true);
        wardrobePanel.addView(heading, spaced());
        HorizontalScrollView shelf = new HorizontalScrollView(owner);
        shelf.setTag(heading);
        LinearLayout row = new LinearLayout(owner);
        shelf.addView(row);
        wardrobePanel.addView(shelf);
        return row;
    }

    private void outfitSlots() {
        android.content.SharedPreferences store = owner.getSharedPreferences("workshop_outfits_" + fittingOwner, 0);
        LinearLayout slots = column();
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(slots);
        AlertDialog dialog = CrDialogs.builder(owner).setTitle("Сохранённые образы").setView(scroll)
                .setNegativeButton("Закрыть", null).create();
        for (int i = 1; i <= 3; i++) {
            String key = "slot" + i;
            String title = "Образ " + i;
            java.util.Set<String> snapshot = store.getStringSet(key, null);
            Button slot = control(title + (snapshot == null ? " · сохранить образ" : " · примерить"), v -> {
                if (fittingOwner != LauncherChatPanel.currentOwner(owner)) { dialog.dismiss(); closeWardrobe(); return; }
                if (snapshot == null) saveOutfit(store, key);
                else {
                    fittingScene.beginLookChange(avatar);
                    fittingLooks.clear();
                    for (WorkshopCosmetics.Item item : WorkshopCosmetics.owned(owner))
                        if (snapshot.contains(item.name())) fittingLooks.add(item);
                    fittingRewards.clear();
                    for (ClickerEconomy.ExpeditionReward item : ClickerEconomy.ExpeditionReward.values())
                        if (game.expeditionCompleted(item.expedition) && snapshot.contains(item.name())) fittingRewards.add(item);
                    fittingArmor = null;
                    fittingFinish = snapshot.contains("finish_amber") && game.expeditionCompleted(ClickerEconomy.Expedition.AMBER);
                    fittingGreeting = snapshot.contains("greet_JUMP") ? Detail.JUMP
                            : snapshot.contains("greet_WAVE") ? Detail.WAVE : Detail.CALM;
                    fittingHand = game.heldItem();
                    for (WorkshopGear.Item item : game.inventory()) {
                        if (!snapshot.contains("gear" + item.at)) continue;
                        if ("armor".equals(item.kind)) fittingArmor = item; else fittingHand = item;
                    }
                    inspectedGear = fittingHand;
                    refreshWardrobeChoices();
                    drawOutfit();
                }
                setText(prompt, snapshot == null ? title + " сохранён" : "Примерка · " + title);
                dialog.dismiss();
            });
            slot.setEnabled(snapshot != null || ownsFittingOutfit());
            slots.addView(slot, spaced());
            if (snapshot != null) {
                Button overwrite = control("Записать текущий в «" + title + "»", v -> {
                    if (fittingOwner == LauncherChatPanel.currentOwner(owner)) saveOutfit(store, key);
                    dialog.dismiss();
                });
                overwrite.setEnabled(ownsFittingOutfit());
                slots.addView(overwrite, spaced());
            }
        }
        dialog.show();
    }

    private void saveOutfit(android.content.SharedPreferences store, String key) {
        java.util.Set<String> snapshot = new java.util.HashSet<>();
        snapshot.add("gear" + fittingHand.at);
        if (fittingFinish) snapshot.add("finish_amber");
        snapshot.add("greet_" + fittingGreeting.name());
        if (fittingArmor != null) snapshot.add("gear" + fittingArmor.at);
        for (WorkshopCosmetics.Item item : fittingLooks)
            if (ownedLooks.contains(item)) snapshot.add(item.name());
        for (ClickerEconomy.ExpeditionReward item : fittingRewards) snapshot.add(item.name());
        store.edit().putStringSet(key, snapshot).apply();
    }

    private Button wardrobeChoice(String title, Object item, Runnable select) {
        Button button = control(title, v -> {
            if (item != Detail.CALM && item != Detail.WAVE && item != Detail.JUMP)
                fittingScene.beginLookChange(avatar);
            select.run();
            refreshWardrobeChoices();
            drawOutfit();
            String feedback = (v.isSelected() ? "Примерка · " : "Снято в примерке · ") + title;
            setText(prompt, feedback);
            v.announceForAccessibility(feedback);
        });
        button.setTag(item);
        markWardrobeChoice(button);
        return button;
    }

    private void markWardrobeChoice(Button button) {
        Object item = button.getTag();
        boolean selected = item == fittingHand || item == fittingArmor || fittingLooks.contains(item) || fittingRewards.contains(item);
        if (item instanceof Detail) selected = item == (fittingFinish ? Detail.AMBER : Detail.PLAIN) || item == fittingGreeting;
        String title = item instanceof WorkshopGear.Item ? ((WorkshopGear.Item)item).name
                : item instanceof Detail ? ((Detail)item).title
                : item instanceof ClickerEconomy.ExpeditionReward ? ((ClickerEconomy.ExpeditionReward)item).title
                : ((WorkshopCosmetics.Item)item).title;
        if (item == WorkshopCosmetics.Item.SCOUT_PET)
            title = ownedLooks.contains(item) ? "Светляк" : "Светляк\nТолько примерка";
        else if (item instanceof WorkshopCosmetics.Item && !ownedLooks.contains(item)) title += " · только примерка";
        if (item == ClickerEconomy.ExpeditionReward.PET && !game.expeditionCompleted(ClickerEconomy.Expedition.AMBER))
            title += "\nЗа Янтарную штольню";
        if (item instanceof WorkshopGear.Item gear && !game.isOwned(gear))
            title += gear == game.nextItem() ? " · примерить" : " · закрыто";
        setText(button, selected ? "✓ " + title : title);
        button.setSelected(selected);
    }

    private boolean ownsFittingOutfit() {
        return fittingRewards.stream().allMatch(item -> game.expeditionCompleted(item.expedition))
                && ownedLooks.containsAll(fittingLooks) && game.isOwned(fittingHand)
                && (fittingArmor == null || game.isOwned(fittingArmor));
    }

    private void refreshWardrobeChoices() {
        boolean mayApply = ownsFittingOutfit();
        applyOutfitButton.setEnabled(mayApply);
        setText(applyOutfitButton, mayApply ? "Применить" : "Только примерка");
        String forecast = gearDescription(inspectedGear);
        if (fittingHand != game.heldItem() && fittingArmor != game.armorItem())
            forecast += "\nРасчёт для замены одного предмета на текущем персонаже.";
        if (inspectedGear == game.nextItem()) forecast += "\nПокупка доступна в инвентаре Мастерской.";
        setText(fittingGearDetails, inspectedGear.name + " · Предпросмотр\n" + forecast);
        for (int i = 0; i < wardrobePanel.getChildCount(); i++) {
            View shelf = wardrobePanel.getChildAt(i);
            if (!(shelf instanceof HorizontalScrollView)) continue;
            LinearLayout row = (LinearLayout)((HorizontalScrollView)shelf).getChildAt(0);
            boolean visibleChoices = false;
            for (int j = 0; j < row.getChildCount(); j++) {
                Button choice = (Button) row.getChildAt(j);
                boolean visible = !(choice.getTag() instanceof WorkshopGear.Item gear)
                        || gearVisible(gear, game.nextItem());
                choice.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (visible) {
                    visibleChoices = true;
                    markWardrobeChoice(choice);
                }
            }
            if (shelf.getTag() instanceof TextView heading) {
                int visibility = visibleChoices ? View.VISIBLE : View.GONE;
                shelf.setVisibility(visibility);
                heading.setVisibility(visibility);
            }
        }
    }

    private void closeWardrobe() {
        fittingLooks = null;
        avatar.setOnTouchListener(null);
        avatar.turn(0f);
        avatar.setFittingMotion(SkinRig.Action.IDLE);
        showMode(false);
        shopOutfit = WorkshopCosmetics.equipped(owner);
        wardrobePanel.setVisibility(View.GONE);
        workshopTools.setVisibility(View.VISIBLE);
        revealWorkshopPanel(workshopTools, wardrobePanel, false);
        avatar.setContentDescription("Нажать на персонажа");
        clock.removeCallbacks(clearDiscovery);
        clearDiscovery.run();
        workshopButton.requestFocus();
        workshopScroll.post(() -> {
            if (fittingLooks == null) workshopScroll.scrollTo(0, workshopScrollBeforeFitting);
        });
        update();
        postponeIdleStrike();
    }

    private void returnToLauncher() {
        dismiss();
        if (!owner.isFinishing() && !owner.isDestroyed()) LobbyTransition.reveal(owner.getWindow(), true);
    }

    @Override public void onBackPressed() {
        if (fittingLooks != null) closeWardrobe(); else returnToLauncher();
    }

    private static void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private static String outfit(WorkshopGear.Item hand, WorkshopGear.Item armor) {
        return "В руке: " + hand.name + (armor == null ? "" : "  ·  Броня: " + armor.name);
    }

    private void drawOutfit() {
        boolean finish = fittingLooks == null ? amberFinish : fittingFinish;
        if (worn.amber != finish) { worn.amber = finish; avatar.invalidate(); }
        WorkshopGear.Item hand = fittingLooks == null ? game.heldItem() : fittingHand;
        WorkshopGear.Item armor = fittingLooks == null ? game.armorItem() : fittingArmor;
        EnumSet<WorkshopCosmetics.Item> looks = fittingLooks == null ? shopOutfit : fittingLooks;
        boolean visor = shownReward(ClickerEconomy.ExpeditionReward.VISOR);
        boolean hood = looks.contains(WorkshopCosmetics.Item.SCOUT_HOOD);
        String hat = hood ? " · " + WorkshopCosmetics.Item.SCOUT_HOOD.title : visor ? " · Визор разведчика" : "";
        if (worn.show(hand, armor, visor, hood)) equipped.setText(outfit(hand, armor) + hat);
        boolean firefly = looks.contains(WorkshopCosmetics.Item.SCOUT_PET);
        pet.setFirefly(firefly);
        pet.setVisibility(firefly || shownReward(ClickerEconomy.ExpeditionReward.PET) ? View.VISIBLE : View.GONE);
        scenery.setAmber(shownReward(ClickerEconomy.ExpeditionReward.BACKDROP));
        scenery.setGeode(shownReward(ClickerEconomy.ExpeditionReward.GEODE_BACKDROP));
        scenery.setNight(looks.contains(WorkshopCosmetics.Item.SCOUT_BACKDROP));
    }

    private void playGreeting(Detail detail) {
        if (detail == Detail.WAVE || detail == Detail.JUMP) avatar.react(detail == Detail.JUMP);
    }

    private boolean shownReward(ClickerEconomy.ExpeditionReward item) {
        return fittingLooks == null ? game.rewardEquipped(item) : fittingRewards.contains(item);
    }

    private void update() {
        if (fittingLooks != null) return;
        ClickerEconomy.Away away = game.takeAway();
        if (away != null && away.sparks().signum() > 0) {
            long seconds = away.milliseconds() / 1000;
            String duration = seconds >= 3600 ? seconds / 3600 + " ч " + seconds / 60 % 60 + " мин"
                    : seconds >= 60 ? seconds / 60 + " мин " + seconds % 60 + " с" : seconds + " с";
            setText(awaySummary, "За время отсутствия: +" + formatSparks(away.sparks()) + " искр · " + duration);
            awaySummary.setVisibility(View.VISIBLE);
        }
        BigInteger money = game.balance(), power = game.tapPower(), pace = game.perSecond();
        if (!money.equals(shownBalance)) {
            shownBalance = money;
            balance.setText(formatSparks(money));
            balance.setContentDescription("Баланс искр: " + formatSparks(money));
        }
        if (!power.equals(shownPower) || !pace.equals(shownRate)) {
            shownPower = power;
            shownRate = pace;
            rate.setText(formatSparks(power) + " за касание   ·   " + formatSparks(pace) + " в секунду");
            rate.setContentDescription("Искр за касание: " + formatSparks(power) + ". Искр в секунду: " + formatSparks(pace));
        }
        int level = trainingLevel();
        avatar.setTwoHandedMining(level >= 4);
        miningMotion.setVisibility(pace.signum() > 0 ? View.VISIBLE : View.GONE);
        setText(miningMotion, level >= 24 ? "Автодобыча · серия шахтёра"
                : level >= 10 ? "Автодобыча · удар двумя руками"
                : level >= 4 ? "Автодобыча · смена рук"
                : "Автодобыча · следующий приём на 4-м уровне");
        tool.refresh(money);
        mining.refresh(money);
        ClickerEconomy.Expedition route = game.expeditionCompleted(ClickerEconomy.Expedition.AMBER)
                ? ClickerEconomy.Expedition.GEODE : ClickerEconomy.Expedition.AMBER;
        setText(expedition, game.expeditionCompleted(route) ? "Экспедиции радара · Награды"
                : game.expeditionReady(route) ? route.title + " · Забрать награды"
                : route == ClickerEconomy.Expedition.AMBER ? "Экспедиция радара" : route.title + " · Экспедиция");
        drawOutfit();
        java.util.List<ClickerEconomy.Achievement> earned = game.newAchievements();
        if (!earned.isEmpty()) {
            String note = "Достижение · " + earned.get(0).title
                    + (earned.size() > 1 ? "  (+" + (earned.size() - 1) + ")" : "");
            clock.removeCallbacks(clearDiscovery);
            prompt.setText(note);
            prompt.setTextColor(GOLD);
            prompt.announceForAccessibility(note);
            clock.postDelayed(clearDiscovery, 4400);
        }
    }

    private final class Upgrade {
        final LinearLayout view;
        final TextView price, heading;
        final PixelTool icon;
        final LauncherAppearance.Palette palette;
        final boolean tap;
        WorkshopGear.Item offered;
        long lastPurchase;

        Upgrade(boolean tap) {
            this.tap = tap;
            palette = LauncherAppearance.palette(owner);
            view = new LinearLayout(owner);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setMinimumHeight(dp(52));
            view.setPadding(dp(8), dp(4), dp(8), dp(4));
            view.setFocusable(true);
            buttonRole(view);
            icon = new PixelTool(owner);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));
            LinearLayout words = column();
            words.setPadding(dp(7), 0, 0, 0);
            words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            heading = text("", 16, palette.text(), true);
            words.addView(heading);
            price = text("", 14, palette.muted(), false);
            words.addView(price);
            view.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            ButtonArt.applyBackground(view, false);
            view.setOnClickListener(v -> {
                long now = SystemClock.uptimeMillis();
                if (now - lastPurchase < android.view.ViewConfiguration.getDoubleTapTimeout()) return;
                WorkshopGear.Item next = offered;
                boolean bought = tap ? next == null ? game.upgradeTap() : game.buyItem(next) : game.trainMining();
                if (bought) {
                    lastPurchase = now;
                    postponeIdleStrike();
                    avatar.react(!tap);
                    if (tap && next != null) celebrateDiscovery(next);
                    else view.announceForAccessibility(tap ? "Инструмент улучшен" : "Навык добычи улучшен");
                }
                update();
            });
        }

        void refresh(BigInteger money) {
            WorkshopGear.Item next = game.nextItem();
            boolean purchase = tap && next != null;
            offered = purchase ? next : null;
            boolean trained = game.isOwned(game.market().get(1));
            BigInteger level = tap ? game.tapLevel() : game.miningLevel();
            BigInteger cost = purchase ? game.nextItemCost() : tap ? game.tapCost() : game.miningCost();
            boolean enabled = (tap || trained) && money.compareTo(cost) >= 0;
            String title = purchase ? "Купить · " + next.name : tap ? "Улучшить инструмент" : "Обучить добыче";
            String effect = purchase ? gearFigures(next) : tap ? "+" + formatSparks(game.nextGain(false)) + " за касание"
                    : "+" + formatSparks(game.nextGain(true)) + " в секунду";
            if (tap && !purchase) effect += " и +" + formatSparks(game.gearPassiveGain()) + " в секунду";
            String info = (purchase ? "" : "Ур. " + formatSparks(level) + "  ·  ") + formatSparks(cost) + " искр";
            if (!tap && !trained) effect = "Доступно с деревянной киркой";
            setText(heading, purchase ? next.name + " · " + gearStage(next) : title);
            setText(price, purchase ? "Купить за " + formatSparks(cost) + " искр\n" + effect
                    : info + "\n" + effect);
            icon.show(tap ? purchase ? next : game.heldItem() : null);
            if (view.isEnabled() != enabled) view.setEnabled(enabled);
            int color = enabled ? palette.text() : palette.muted();
            if (price.getCurrentTextColor() != color) price.setTextColor(color);
            String desc = title + ". " + info + ". " + effect + (money.compareTo(cost) < 0 ? ". Пока недостаточно искр" : "");
            if (!desc.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()))
                view.setContentDescription(desc);
        }
    }

    static String formatSparks(BigInteger value) {
        String digits = value.abs().toString();
        int first = (digits.length() - 1) % 3 + 1;
        StringBuilder text = new StringBuilder(digits.length() + digits.length() / 3 + 1);
        if (value.signum() < 0) text.append('-');
        text.append(digits, 0, first);
        for (int i = first; i < digits.length(); i += 3) text.append(' ').append(digits, i, i + 3);
        return text.toString();
    }

    private void showExactBalance() {
        game.tick();
        update();
        String digits = game.balance().toString();
        AlertDialog dialog = CrDialogs.builder(owner).setTitle("Баланс искр").setMessage(formatSparks(game.balance()))
                .setNegativeButton("Закрыть", null)
                .setPositiveButton("Скопировать", (whichDialog, button) -> {
                    android.content.ClipboardManager clipboard = owner.getSystemService(android.content.ClipboardManager.class);
                    if (clipboard != null)
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Баланс искр", digits));
                }).create();
        childDialogOpen = true;
        dialog.setOnDismissListener(ignored -> childDialogOpen = false);
        dialog.show();
    }

    private TextView text(String text, int sp, int color, boolean bold) {
        TextView label = new TextView(owner);
        label.setText(text);
        label.setTextSize(sp);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    private Button control(String text, View.OnClickListener action) {
        Button btn = new Button(owner);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(15);
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setMinHeight(dp(48));
        btn.setPadding(dp(9), dp(2), dp(9), dp(2));
        ButtonArt.apply(btn, false);
        btn.setOnClickListener(action);
        return btn;
    }

    private void addWardrobeActions(Button first, Button second) {
        wardrobePanel.addView(first, spaced());
        wardrobePanel.addView(second, spaced());
        SectionArt.pairActions(wardrobePanel, first, second, 258);
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        return p;
    }

    private static void buttonRole(View view) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(owner);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) { return Math.round(value * owner.getResources().getDisplayMetrics().density); }

    /** Workshop sprites use the same model-space coordinates as the skin. */
    private static final class WornGear implements SkinRig.MiningEquipment {
        private static final SkinRig.ToolTip SHORT_TIP = new SkinRig.ToolTip(4.60f, -4.60f);
        private static final SkinRig.ToolTip SWORD_TIP = new SkinRig.ToolTip(5.52f, -7.36f);
        private static final SkinRig.ToolTip TRIDENT_TIP = new SkinRig.ToolTip(5.52f, -6.44f);
        private final LobbyHeader.Avatar figure;
        private final boolean atOre;
        private final Paint brush = new Paint();
        private WorkshopGear.Item hand, armor;
        private boolean visor, hood, amber;

        WornGear(LobbyHeader.Avatar figure, boolean atOre) {
            this.figure = figure;
            this.atOre = atOre;
            figure.setEquipment(this);
        }

        @Override public boolean isWorkshop() { return atOre; }
        @Override public boolean holdsPick() { return hand != null && "pickaxe".equals(hand.kind); }
        @Override public int pickMaterial() { return holdsPick() ? toolColor() : 0xffc39763; }
        private int toolColor() { return amber ? 0xffffb643 : hand.color; }

        @Override public SkinRig.ToolTip offHandTip() {
            if (hand == null) return null;
            switch (hand.kind) {
                case "stick":
                case "axe": return SHORT_TIP;
                case "sword": return SWORD_TIP;
                case "trident": return TRIDENT_TIP;
                default: return null;
            }
        }

        boolean show(WorkshopGear.Item hand, WorkshopGear.Item armor, boolean visor, boolean hood) {
            if (this.hand == hand && this.armor == armor && this.visor == visor && this.hood == hood) return false;
            this.hand = hand;
            this.armor = armor;
            this.visor = visor;
            this.hood = hood;
            figure.invalidate();
            return true;
        }

        @Override public void drawChest(Canvas c) {
            if (armor != null) pixels(c, brush, ARMOR_BODY, -4f, -6f, .89f, armor.color);
        }

        @Override public void drawHead(Canvas c) {
            if (hood) ScoutHood.drawFront(c, brush, -4.6f, -4.6f, 1.15f);
            else if (visor) pixels(c, brush, VISOR, -4.25f, -.75f, .94f, 0xffffb95b);
        }

        @Override public void drawHeld(Canvas c) {
            if (hand == null) return;
            String[] sprite = sprite(hand);
            // Origin is the grip of the animated hand. Each tool pivots at a solid handle pixel.
            float x = 3.5f, y = 6.5f;
            switch (hand.kind) {
                case "stick": x = 2.5f; y = 5.5f; break;
                case "sword": x = 3.5f; y = 8.5f; break;
                case "bow": x = 6.5f; y = 4.5f; break;
                case "trident": x = 2.5f; y = 7.5f; break;
            }
            pixels(c, brush, sprite, -x * .92f, -y * .92f, .92f, toolColor());
        }

        static String[] sprite(WorkshopGear.Item item) {
            if (item == null) return PICK;
            switch (item.kind) {
                case "stick": return STICK;
                case "axe": return AXE;
                case "sword": return SWORD;
                case "bow": return BOW;
                case "trident": return TRIDENT;
                case "armor": return ARMOR_BODY;
                default: return PICK;
            }
        }

        // All sprites are drawn here for the workshop, without Minecraft item textures.
        // x = outline, m = tier material, + = glint, / = wooden grip.
        private static final String[] STICK = {
                "......x+",".....xm.","....xm..","...xm...","..xm....",".x/.....","x/......"};
        private static final String[] PICK = {
                ".x+++mx..","...mm+mx.",".....xm+x","...../xm+", "....//.xm","...//...x","..//.....",".//......","x/......."};
        private static final String[] AXE = {
                ".....x+x.","....xm++x","....xmm+x",".....xmm.","....//x..","...//....","..//.....",".//......","x/......."};
        private static final String[] SWORD = {
                "........x+",".......x+m","......x+m.",".....x+m..","....x+m...","..x.xm....","..xm+x....","...mxmx...","..//..x...",".//.......","x/........"};
        private static final String[] BOW = {
                ".....xx.","....xm+x","...x+.mx","..x+..mx",".x+...mx","x+...mm.","x...mm..","x..mm...","xxm....."};
        private static final String[] TRIDENT = {
                ".....+.++",".....m+m+",".....mm+m",".....xmm.",".....+m..","....m+...","...m+....","..m+.....",".//......","x/......."};
        private static final String[] ARMOR_BODY = {"xm.....mx","mmx...xmm","mmmmm+mmm","m+mmmmmmm","m+mmmmm+x","xmmmmmmmx","xmmmxmmmx"};
        private static final String[] VISOR = {"..xmmmx..", "xmm+++mmx", "x..xxx..x"};

        static void pixels(Canvas c, Paint brush, String[] sprite, float left, float top, float unit, int material) {
            for (int row = 0; row < sprite.length; row++) {
                String line = sprite[row];
                for (int col = 0; col < line.length(); col++) {
                    switch (line.charAt(col)) {
                        case 'x': brush.setColor(0xff24303c); break;
                        case 'm': brush.setColor(material); break;
                        case '+': brush.setColor(android.graphics.Color.rgb(
                                (android.graphics.Color.red(material)+255)/2, (android.graphics.Color.green(material)+255)/2,
                                (android.graphics.Color.blue(material)+255)/2)); break;
                        case '/': brush.setColor(0xffaa7248); break;
                        default: continue;
                    }
                    c.drawRect(left+col*unit, top+row*unit, left+(col+1)*unit, top+(row+1)*unit, brush);
                }
            }
        }
    }

    /** Keeps the mannequin and its controls live while the former outfit fades away. */
    private static final class FittingScene extends FrameLayout {
        private final Paint blend = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Rect bounds = new android.graphics.Rect();
        private Bitmap previous, spare;
        private long started;
        private LobbyHeader.Avatar subject;
        private float capturedAngle;

        FittingScene(Context context) { super(context); }

        void beginLookChange(LobbyHeader.Avatar avatar) {
            int width = getWidth(), height = getHeight();
            if (!isShown() || width == 0 || height == 0 || avatar.hasActivePose()
                    || !LauncherAppearance.motionEnabled(getContext())) {
                started = 0;
                return;
            }
            // A second buffer is sufficient even when another tap interrupts a blend.
            float scale = Math.min(1f, 960f / Math.max(width, height));
            int w = Math.max(1, Math.round(width * scale)), h = Math.max(1, Math.round(height * scale));
            if (spare == null || spare.getWidth() != w || spare.getHeight() != h)
                spare = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            spare.eraseColor(android.graphics.Color.TRANSPARENT);
            Canvas snapshot = new Canvas(spare);
            snapshot.scale((float) w / width, (float) h / height);
            dispatchDraw(snapshot);
            Bitmap older = previous;
            previous = spare;
            spare = older;
            subject = avatar;
            capturedAngle = avatar.facingAngle();
            started = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (started == 0) return;
            float remaining = 1f - (SystemClock.uptimeMillis() - started) / 160f;
            if (remaining <= 0f || subject.hasActivePose() || subject.facingAngle() != capturedAngle
                    || !LauncherAppearance.motionEnabled(getContext())) {
                started = 0;
                return;
            }
            bounds.set(0, 0, getWidth(), getHeight());
            blend.setAlpha(Math.round(255f * remaining * remaining));
            canvas.drawBitmap(previous, null, bounds, blend);
            postInvalidateOnAnimation();
        }

        @Override protected void onDetachedFromWindow() {
            started = 0;
            previous = spare = null;
            super.onDetachedFromWindow();
        }
    }

    private static final class ForgeLight extends View {
        final WorkshopForgeBackdrop smithy;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path crystal = new android.graphics.Path();
        Shader glow, amberGlow, nightGlow, geodeGlow;
        boolean amber, night, geode;
        ForgeLight(Context ctx) {
            super(ctx);
            smithy = new WorkshopForgeBackdrop(ctx.getResources());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override public void onWindowFocusChanged(boolean hasFocus) {
            super.onWindowFocusChanged(hasFocus);
            if (hasFocus) invalidate();
        }
        void setAmber(boolean active) {
            if (amber == active) return;
            amber = active;
            invalidate();
        }
        void setNight(boolean active) {
            if (night == active) return;
            night = active;
            invalidate();
        }
        void setGeode(boolean active) {
            if (geode == active) return;
            geode = active;
            invalidate();
        }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w <= 0 || h <= 0) return;
            smithy.resize(w, h);
            glow = new RadialGradient(w*.50f, h*.64f, Math.max(w,h)*.69f,
                    new int[]{0xff514639,0xff293744,0xff1a2530}, new float[]{0,.44f,1}, Shader.TileMode.CLAMP);
            amberGlow = new RadialGradient(w*.52f, h*.58f, Math.max(w,h)*.64f,
                    new int[]{0xff78532c, 0xff403128, 0xff181923}, new float[]{0,.44f,1}, Shader.TileMode.CLAMP);
            nightGlow = new RadialGradient(w*.57f, h*.43f, Math.max(w,h)*.64f,
                    new int[]{0xff3f397c, 0xff242550, 0xff15192f}, new float[]{0,.48f,1}, Shader.TileMode.CLAMP);
            geodeGlow = new RadialGradient(w*.56f, h*.66f, Math.max(w,h)*.69f,
                    new int[]{0xff245969, 0xff173d4b, 0xff101d31}, new float[]{0,.48f,1}, Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), unit = Math.max(2, Math.min(w, h) / 90);
            if (!night && !geode && !amber) {
                boolean animate = smithy.hearthVisible() && isShown() && hasWindowFocus()
                        && LauncherAppearance.backgroundMotionEnabled(getContext());
                if (smithy.draw(c, animate)) {
                    if (animate) postInvalidateDelayed(100);
                    return;
                }
            }
            paint.setShader(night ? nightGlow : geode ? geodeGlow : amber ? amberGlow : glow);
            c.drawRect(0,0,w,h,paint);
            paint.setShader(null);
            if (night) drawObservatory(c, w, h, unit);
            else if (geode) {
                drawCrystal(c, w*.13f, h*.83f, -h*.10f, h*.22f);
                drawCrystal(c, w*.18f, h*.89f, h*.03f, h*.19f);
                drawCrystal(c, w*.85f, h*.86f, h*.05f, h*.30f);
                drawCrystal(c, w*.89f, h*.89f, h*.11f, h*.19f);
            }
            for (int i = 0; i < 16; i++) {
                float x = (i * 41 % 93 + 3) * w / 100;
                float y = (i * 27 % 62 + 14) * h / 100;
                paint.setColor(night ? i % 4 == 0 ? 0xffbcafff : 0xff504779
                        : geode ? i % 4 == 0 ? 0xff91e9e4 : 0xff2a6572
                        : amber ? i % 4 == 0 ? 0xffeba94f : 0xff66442f
                        : i % 4 == 0 ? 0xff96815a : 0xff46545b);
                c.drawRect(x, y, x + unit, y + unit, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(unit);
            paint.setColor(night ? 0xff6653a0 : geode ? 0xff428592 : 0xff695b43);
            c.drawOval(w*.22f,h*.77f,w*.78f,h*.90f,paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawCrystal(Canvas c, float x, float y, float lean, float height) {
            float width = height * .26f;
            float tipX = x + lean, tipY = y - height;
            crystal.reset();
            crystal.moveTo(x - width, y);
            crystal.lineTo(tipX - width*.7f, tipY + height*.3f);
            crystal.lineTo(tipX, tipY);
            crystal.lineTo(tipX + width*.7f, tipY + height*.25f);
            crystal.lineTo(x + width, y);
            crystal.close();
            paint.setColor(0xff357c8c);
            c.drawPath(crystal, paint);
            crystal.reset();
            crystal.moveTo(x - width, y);
            crystal.lineTo(tipX - width*.7f, tipY + height*.3f);
            crystal.lineTo(tipX, tipY);
            crystal.lineTo(x, y);
            crystal.close();
            paint.setColor(0xff81d6d1);
            c.drawPath(crystal, paint);
        }

        private void drawObservatory(Canvas c, float w, float h, float unit) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(unit * .7f);
            paint.setColor(0xff595196);
            float radius = Math.min(w, h) * .30f;
            for (float ring : new float[]{1f, .74f, .47f}) {
                c.drawCircle(w * .77f, h * .33f, radius * ring, paint);
            }
            c.drawLine(w * .77f, h * .33f, w * .77f + radius * .73f,
                    h * .33f - radius * .64f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffa698f2);
            c.drawCircle(w * .77f, h * .33f, unit * 1.2f, paint);
        }
    }

    private static final class RadarMap extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int signals;
        private boolean geode;

        RadarMap(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setSignals(boolean pick, boolean taps, boolean mined, boolean offline) {
            int value = (pick ? 1 : 0) | (taps ? 2 : 0) | (mined ? 4 : 0) | (offline ? 8 : 0);
            if (signals == value) return;
            signals = value;
            invalidate();
        }

        void setGeode(boolean active) {
            if (geode == active) return;
            geode = active;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float radius = Math.min(getWidth(), getHeight()) * .43f;
            if (radius <= 0) return;
            c.save();
            c.translate(getWidth() / 2f, getHeight() / 2f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff1b2837);
            c.drawCircle(0, 0, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xff48607e);
            paint.setStrokeWidth(Math.max(1f, radius / 43));
            for (int ring = 1; ring <= 3; ring++) c.drawCircle(0, 0, ring * radius / 3, paint);
            c.drawLine(-radius, 0, radius, 0, paint);
            c.drawLine(0, -radius, 0, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                paint.setColor((signals & (1 << i)) != 0 ? geode ? 0xff91e9e4 : GOLD : 0xff687c92);
                c.drawCircle(radius * .47f, -radius * .48f, radius / 13, paint);
                c.rotate(90);
            }
            c.restore();
        }
    }

    static class ScoutPet extends View {
        private final long appeared = SystemClock.uptimeMillis();
        private long reactedAt;
        private int pose;
        private boolean firefly;

        ScoutPet(Context context) {
            super(context);
            setContentDescription("Питомец Уголёк");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void placeBesideAvatar(FrameLayout stage, int bottomMargin) {
            float density = getResources().getDisplayMetrics().density;
            FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(Math.round(81 * density),
                    Math.round(60 * density), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            size.bottomMargin = bottomMargin;
            stage.addView(this, size);
            stage.addOnLayoutChangeListener((v, left, top, right, bottom, oldL, oldT, oldR, oldB) -> {
                float distance = Math.min((right - left) * .31f, (bottom - top) * .42f);
                setTranslationX(-Math.min(distance, Math.max(0, (right - left - getWidth()) / 2f)));
            });
        }

        void setFirefly(boolean next) {
            if (firefly == next) return;
            firefly = next;
            reactedAt = 0;
            setContentDescription(firefly ? WorkshopCosmetics.Item.SCOUT_PET.title : "Питомец Уголёк");
            invalidate();
        }

        void react() {
            if (!isShown() || !LauncherAppearance.motionEnabled(getContext())) return;
            long now = SystemClock.uptimeMillis();
            if (now - reactedAt >= 420) {
                pose(0);
            }
        }

        void pose(int value) {
            pose = value;
            reactedAt = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            boolean motion = LauncherAppearance.motionEnabled(getContext());
            long elapsed = now - reactedAt;
            float reaction = motion && reactedAt != 0 && elapsed < 550
                    ? (float)Math.sin(Math.PI * elapsed / 550) : 0;
            WorkshopPetModel.get(getContext(), firefly).draw(c, getWidth(), getHeight(),
                    motion ? (now - appeared) / 1000f : 0f, pose, reaction);
            if (motion && isShown() && hasWindowFocus()) postInvalidateDelayed(reaction > 0 ? 32 : 66);
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate();
        }
    }

    private static final class PixelTool extends View {
        private final Paint brush = new Paint();
        private WorkshopGear.Item item;

        PixelTool(Context ctx) { super(ctx); }

        void show(WorkshopGear.Item newItem) {
            if (item != newItem) {
                item = newItem;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas c) {
            String[] sprite = WornGear.sprite(item);
            float unit = Math.min(getWidth() / (float) sprite[0].length(), getHeight() / (float) sprite.length);
            float x = (getWidth() - sprite[0].length() * unit) / 2f, y = (getHeight() - sprite.length * unit) / 2f;
            WornGear.pixels(c, brush, sprite, x, y, unit, item == null ? BLUE : item.color);
        }
    }
}
