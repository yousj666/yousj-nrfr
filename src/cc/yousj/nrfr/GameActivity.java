package cc.yousj.nrfr;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;

/** 皮蛋彩蛋小游戏：30 秒点鱼干喂皮蛋，纯本地。连点首页盾牌 5 次触发。 */
public class GameActivity extends Activity {
    private static final int BG = Color.parseColor("#131209");
    private static final int CARD = Color.parseColor("#1C1A12");
    private static final int AMBER = Color.parseColor("#F0B429");
    private static final int INK = Color.parseColor("#F5EFE0");
    private static final int SUB = Color.parseColor("#A79E88");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private FrameLayout field;
    private TextView scoreView;
    private TextView timeView;
    private Button startBtn;
    private int score;
    private int secondsLeft;
    private boolean playing;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!playing) return;
            secondsLeft--;
            timeView.setText("⏱ " + secondsLeft + " 秒");
            if (secondsLeft <= 0) {
                endGame();
            } else {
                handler.postDelayed(this, 1000);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));

        TextView title = new TextView(this);
        title.setText("🐱 喂皮蛋");
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(AMBER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("30 秒内点中到处冒出来的鱼干，喂饱这只布偶");
        sub.setTextSize(14);
        sub.setTextColor(SUB);
        sub.setPadding(0, dp(6), 0, dp(14));
        root.addView(sub);

        ImageView pidan = new ImageView(this);
        pidan.setImageResource(R.drawable.pidan);
        pidan.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(CARD);
        frame.setCornerRadius(dp(16));
        frame.setStroke(dp(2), AMBER);
        pidan.setBackground(frame);
        pidan.setClipToOutline(true);
        root.addView(pidan, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(200)));

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(14), 0, dp(10));
        scoreView = statText("🐟 0");
        timeView = statText("⏱ 30 秒");
        timeView.setGravity(Gravity.END);
        stats.addView(scoreView, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        stats.addView(timeView, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(stats);

        field = new FrameLayout(this);
        GradientDrawable fieldBg = new GradientDrawable();
        fieldBg.setColor(CARD);
        fieldBg.setCornerRadius(dp(16));
        fieldBg.setStroke(dp(1), Color.parseColor("#332E1D"));
        field.setBackground(fieldBg);
        root.addView(field, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        startBtn = new Button(this);
        startBtn.setText("开始喂");
        startBtn.setTextSize(17);
        startBtn.setAllCaps(false);
        startBtn.setTextColor(Color.parseColor("#131209"));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(AMBER);
        btnBg.setCornerRadius(dp(28));
        startBtn.setBackground(btnBg);
        startBtn.setOnClickListener(v -> startGame());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        btnLp.topMargin = dp(16);
        root.addView(startBtn, btnLp);

        setContentView(root);
    }

    private TextView statText(String s) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(18);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(INK);
        return tv;
    }

    private void startGame() {
        score = 0;
        secondsLeft = 30;
        playing = true;
        scoreView.setText("🐟 0");
        timeView.setText("⏱ 30 秒");
        startBtn.setEnabled(false);
        startBtn.setText("喂着呢…");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
        spawnFish();
    }

    private void spawnFish() {
        if (!playing) return;
        field.removeAllViews();
        TextView fish = new TextView(this);
        fish.setText("🐟");
        fish.setTextSize(40);
        fish.setGravity(Gravity.CENTER);
        int size = dp(72);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        int maxX = Math.max(1, field.getWidth() - size);
        int maxY = Math.max(1, field.getHeight() - size);
        lp.leftMargin = random.nextInt(maxX);
        lp.topMargin = random.nextInt(maxY);
        fish.setLayoutParams(lp);
        fish.setOnClickListener(v -> {
            if (!playing) return;
            score++;
            scoreView.setText("🐟 " + score);
            spawnFish();
        });
        field.addView(fish);
    }

    private void endGame() {
        playing = false;
        field.removeAllViews();
        TextView done = new TextView(this);
        done.setText(score >= 25 ? "皮蛋吃撑了，翻着肚皮睡了 😴"
                : score >= 15 ? "皮蛋很满意，蹭了蹭你 🐱"
                : "皮蛋还饿着，再来一局？");
        done.setTextSize(18);
        done.setTextColor(INK);
        done.setGravity(Gravity.CENTER);
        field.addView(done, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        startBtn.setEnabled(true);
        startBtn.setText("再来一局（本局 " + score + " 条）");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        playing = false;
        handler.removeCallbacks(tick);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
