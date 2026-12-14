package cc.yousj.nrfr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import rikka.shizuku.Shizuku;

/**
 * 简洁单页界面（参考 NRFR 同款布局）：
 * 打开自动检测 Shizuku —— 运行中未授权自动弹授权申请，点允许后自动进入设置页可用状态；
 * 未运行则提示并持续检测，Shizuku 一打开就自动弹申请。
 */
public class MainActivity extends Activity {

    private static final int REQ_SHIZUKU = 1001;
    private static final int COLOR_INK = Color.parseColor("#1D1D1F");
    private static final int COLOR_SUB = Color.parseColor("#6E6E73");
    private static final int COLOR_ACCENT = Color.parseColor("#46538C");
    private static final int COLOR_BORDER = Color.parseColor("#8E8E93");
    private static final int COLOR_BG = Color.parseColor("#FAFAFC");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView statusView;
    private TextView readoutView;
    private TextView simField;
    private TextView regionField;
    private TextView carrierField;
    private Button resetBtn;
    private Button applyBtn;
    private Button openShizukuBtn;

    private List<SimReader.SimInfo> sims = new ArrayList<>();
    private int selectedSim = -1;          // sims 下标
    private Catalog.Region selectedRegion;
    private Catalog.Carrier selectedCarrier;
    private boolean shizukuGranted = false;
    private boolean permissionRequested = false;
    private boolean busy = false;

    private final Shizuku.OnRequestPermissionResultListener permListener =
            (requestCode, grantResult) -> {
                if (requestCode != REQ_SHIZUKU) return;
                permissionRequested = false;
                shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED;
                handler.post(() -> {
                    refreshState();
                    if (shizukuGranted) {
                        toast("Shizuku 已授权，可以开始设置了");
                    }
                });
            };

    private final Shizuku.OnBinderReceivedListener binderListener = () -> handler.post(() -> {
        permissionRequested = false;
        refreshState();
    });

    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> handler.post(() -> {
        shizukuGranted = false;
        permissionRequested = false;
        refreshState();
    });

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            refreshState();
            handler.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PrivClient.ensureHiddenApiBypass();
        buildUi();
        try {
            Shizuku.addRequestPermissionResultListener(permListener);
            Shizuku.addBinderReceivedListenerSticky(binderListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
        } catch (Throwable ignored) {
        }
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.READ_PHONE_STATE}, 2001);
        }
        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(pollRunnable);
        handler.post(pollRunnable);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(pollRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            Shizuku.removeRequestPermissionResultListener(permListener);
            Shizuku.removeBinderReceivedListener(binderListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        refreshState();
    }

    // ---------- 状态与 Shizuku 自动流程 ----------

    private void refreshState() {
        boolean running = false;
        try {
            running = Shizuku.pingBinder();
        } catch (Throwable ignored) {
        }
        if (running) {
            try {
                shizukuGranted =
                        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
            } catch (Throwable ignored) {
                shizukuGranted = false;
            }
        } else {
            shizukuGranted = false;
        }

        if (!running) {
            statusView.setText("Shizuku 未运行\n请先打开 Shizuku 并启动服务，检测到后会自动弹出授权申请");
            statusView.setTextColor(Color.parseColor("#B3261E"));
            openShizukuBtn.setVisibility(View.VISIBLE);
        } else if (!shizukuGranted) {
            statusView.setText("已检测到 Shizuku，正在申请授权…");
            statusView.setTextColor(COLOR_ACCENT);
            openShizukuBtn.setVisibility(View.GONE);
            if (!permissionRequested) {
                permissionRequested = true;
                try {
                    Shizuku.requestPermission(REQ_SHIZUKU);
                } catch (Throwable t) {
                    permissionRequested = false;
                    statusView.setText("Shizuku 授权申请失败: " + t.getMessage());
                }
            }
        } else {
            statusView.setText("Shizuku 已授权 ✓  选择 SIM 卡、国家码和运营商后点「保存生效」");
            statusView.setTextColor(Color.parseColor("#1E7D32"));
            openShizukuBtn.setVisibility(View.GONE);
        }
        reloadSims();
        updateButtons();
    }

    private void reloadSims() {
        List<SimReader.SimInfo> fresh = SimReader.readAll(this);
        sims = fresh;
        if (selectedSim < 0 || selectedSim >= sims.size()) {
            selectedSim = sims.isEmpty() ? -1 : 0;
        }
        if (selectedSim >= 0) {
            SimReader.SimInfo s = sims.get(selectedSim);
            simField.setText(s.slotLabel());
            readoutView.setText("当前读数（" + s.slotLabel() + "）\n" + s.readout());
        } else {
            simField.setText("未检测到 SIM 卡");
            readoutView.setText("当前读数: 未检测到 SIM 卡");
        }
    }

    private void updateButtons() {
        boolean canApply = shizukuGranted && !busy && selectedSim >= 0
                && selectedRegion != null && selectedCarrier != null;
        applyBtn.setEnabled(canApply);
        applyBtn.setAlpha(canApply ? 1f : 0.45f);
        boolean canReset = shizukuGranted && !busy && selectedSim >= 0;
        resetBtn.setEnabled(canReset);
        resetBtn.setAlpha(canReset ? 1f : 0.45f);
    }

    // ---------- 应用 / 还原 ----------

    private void doApply() {
        if (selectedSim < 0 || selectedRegion == null || selectedCarrier == null) return;
        SimReader.SimInfo sim = sims.get(selectedSim);
        backupOrigin(sim);
        Bundle args = new Bundle();
        args.putInt("action", PrivRunner.ACTION_SET);
        args.putInt("subId", sim.subId);
        args.putInt("slotIndex", sim.slotIndex);
        args.putString("iso", selectedRegion.code);
        args.putString("carrier", selectedCarrier.spn);
        args.putString("shortName", selectedCarrier.shortName);
        args.putString("mccMnc", selectedCarrier.mccMnc);
        runPriv(args, "正在保存生效…");
    }

    private void doReset() {
        if (selectedSim < 0) return;
        SimReader.SimInfo sim = sims.get(selectedSim);
        SharedPreferences sp = getSharedPreferences("origin", MODE_PRIVATE);
        Bundle args = new Bundle();
        args.putInt("action", PrivRunner.ACTION_RESET);
        args.putInt("subId", sim.subId);
        args.putInt("slotIndex", sim.slotIndex);
        args.putString("origOp", sp.getString("op_" + sim.slotIndex, ""));
        args.putString("origName", sp.getString("name_" + sim.slotIndex, ""));
        runPriv(args, "正在还原…");
    }

    private void backupOrigin(SimReader.SimInfo sim) {
        SharedPreferences sp = getSharedPreferences("origin", MODE_PRIVATE);
        String key = "op_" + sim.slotIndex;
        // 只在首次（读数还是原始国内卡）时备份，避免把伪装值当原始值存下来
        if (!sp.contains(key) && sim.simOperator.startsWith("460")) {
            sp.edit()
                    .putString(key, sim.simOperator)
                    .putString("name_" + sim.slotIndex,
                            sim.simOperatorName.isEmpty() ? sim.carrierName : sim.simOperatorName)
                    .putString("iso_" + sim.slotIndex, sim.simCountryIso)
                    .apply();
        }
    }

    private void runPriv(Bundle args, String busyText) {
        busy = true;
        updateButtons();
        statusView.setText(busyText);
        statusView.setTextColor(COLOR_ACCENT);
        new Thread(() -> {
            Bundle res = PrivClient.run(this, args);
            handler.post(() -> {
                busy = false;
                boolean ok = res.getBoolean("ok", false);
                String msg = res.getString("msg", "");
                String detail = res.getString("detail", "");
                refreshState();
                new AlertDialog.Builder(this)
                        .setTitle(ok ? msg : "未完全生效")
                        .setMessage(detail.isEmpty() ? msg : detail
                                + "\n\n提示：改完建议开关一次飞行模式，或重启 TikTok 再看；"
                                + "重启手机后覆写会失效，需要重新打开本应用保存一次。")
                        .setPositiveButton("好", null)
                        .show();
            });
        }, "YousjNrfr-Apply").start();
    }

    // ---------- 选择器 ----------

    private void pickSim() {
        if (sims.isEmpty()) {
            toast("未检测到 SIM 卡");
            return;
        }
        String[] items = new String[sims.size()];
        for (int i = 0; i < sims.size(); i++) {
            SimReader.SimInfo s = sims.get(i);
            items[i] = s.slotLabel() + "\n国家码: "
                    + (s.simCountryIso.isEmpty() ? "—"
                            : s.simCountryIso.toUpperCase(java.util.Locale.ROOT));
        }
        new AlertDialog.Builder(this)
                .setTitle("选择SIM卡")
                .setItems(items, (d, which) -> {
                    selectedSim = which;
                    reloadSims();
                    updateButtons();
                })
                .show();
    }

    private void pickRegion() {
        String[] items = new String[Catalog.REGIONS.length];
        for (int i = 0; i < Catalog.REGIONS.length; i++) {
            items[i] = Catalog.REGIONS[i].display();
        }
        new AlertDialog.Builder(this)
                .setTitle("选择国家码")
                .setItems(items, (d, which) -> {
                    selectedRegion = Catalog.REGIONS[which];
                    regionField.setText(selectedRegion.display());
                    // 国家变了，运营商默认选该国第一个
                    List<Catalog.Carrier> list = Catalog.carriersOf(selectedRegion.code);
                    selectedCarrier = list.isEmpty() ? null : list.get(0);
                    carrierField.setText(selectedCarrier == null
                            ? "选择运营商" : selectedCarrier.label);
                    updateButtons();
                })
                .show();
    }

    private void pickCarrier() {
        if (selectedRegion == null) {
            toast("请先选择国家码");
            return;
        }
        List<Catalog.Carrier> list = Catalog.carriersOf(selectedRegion.code);
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            items[i] = list.get(i).label + " (" + list.get(i).mccMnc + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("选择运营商 · " + selectedRegion.zhName)
                .setItems(items, (d, which) -> {
                    selectedCarrier = list.get(which);
                    carrierField.setText(selectedCarrier.label);
                    updateButtons();
                })
                .show();
    }

    private void openShizuku() {
        for (String pkg : new String[]{"moe.shizuku.privileged.api", "moe.shizuku.manager"}) {
            Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent != null) {
                startActivity(intent);
                return;
            }
        }
        toast("没找到 Shizuku，请先安装 Shizuku 并启动服务");
    }

    private void showInfo() {
        new AlertDialog.Builder(this)
                .setTitle("Nrfr · Yousj 版")
                .setMessage("通过 Shizuku 修改 SIM 国家码与运营商信息，解决 TikTok 等应用"
                        + "的「无网络连接」地区检测，不用拔卡。\n\n"
                        + "用法：先启动 Shizuku，本应用会自动弹授权申请，点允许后选 SIM 卡、"
                        + "国家码、运营商，点「保存生效」。\n\n"
                        + "注意：重启手机后覆写失效，重新打开本应用保存一次即可；"
                        + "基站广播的网络国家码由信号塔决定，配合飞行模式 + Wi-Fi 可完全清零。\n\n"
                        + "开源致谢：思路源自 Ackites/Nrfr 与 ken-0819/NRFR-Pro（Apache-2.0），"
                        + "Shizuku-API（MIT），HiddenApiBypass（Apache-2.0）。")
                .setPositiveButton("好", null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------- UI 构建（同款简洁白底布局） ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(24));
        scroll.addView(root);

        // 标题行：盾牌 + Nrfr + 信息按钮
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView shield = new TextView(this);
        shield.setText("🛡");
        shield.setTextSize(26);
        titleRow.addView(shield);
        TextView title = new TextView(this);
        title.setText(" Nrfr");
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(COLOR_INK);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView info = new TextView(this);
        info.setText("ⓘ");
        info.setTextSize(24);
        info.setTextColor(COLOR_INK);
        info.setPadding(dp(8), dp(4), dp(4), dp(4));
        info.setOnClickListener(v -> showInfo());
        titleRow.addView(info);
        root.addView(titleRow);

        statusView = new TextView(this);
        statusView.setTextSize(14);
        statusView.setPadding(0, dp(14), 0, dp(4));
        root.addView(statusView);

        openShizukuBtn = pillButton("打开 Shizuku", false);
        openShizukuBtn.setVisibility(View.GONE);
        openShizukuBtn.setOnClickListener(v -> openShizuku());
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        openLp.topMargin = dp(10);
        root.addView(openShizukuBtn, openLp);

        simField = dropdownField("选择SIM卡");
        simField.setOnClickListener(v -> pickSim());
        root.addView(simField, fieldLp(dp(18)));

        regionField = dropdownField("选择国家码");
        regionField.setOnClickListener(v -> pickRegion());
        root.addView(regionField, fieldLp(dp(16)));

        carrierField = dropdownField("选择运营商");
        carrierField.setOnClickListener(v -> pickCarrier());
        root.addView(carrierField, fieldLp(dp(16)));

        readoutView = new TextView(this);
        readoutView.setTextSize(14);
        readoutView.setTextColor(COLOR_SUB);
        readoutView.setLineSpacing(0, 1.25f);
        readoutView.setPadding(dp(4), dp(20), dp(4), 0);
        root.addView(readoutView);

        // 底部按钮：还原设置 / 保存生效
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        btnRowLp.topMargin = dp(36);
        resetBtn = pillButton("还原设置", false);
        resetBtn.setOnClickListener(v -> doReset());
        applyBtn = pillButton("保存生效", true);
        applyBtn.setOnClickListener(v -> doApply());
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        leftLp.rightMargin = dp(8);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        rightLp.leftMargin = dp(8);
        btnRow.addView(resetBtn, leftLp);
        btnRow.addView(applyBtn, rightLp);
        root.addView(btnRow, btnRowLp);

        TextView foot = new TextView(this);
        foot.setText("Yousj · 重启手机后需重新保存一次");
        foot.setTextSize(12);
        foot.setTextColor(COLOR_SUB);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(18), 0, 0);
        root.addView(foot);

        setContentView(scroll);
    }

    private LinearLayout.LayoutParams fieldLp(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64));
        lp.topMargin = topMargin;
        return lp;
    }

    private TextView dropdownField(String hint) {
        TextView tv = new TextView(this);
        tv.setText(hint);
        tv.setTextSize(17);
        tv.setTextColor(COLOR_INK);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(dp(16), 0, dp(16), 0);
        tv.setCompoundDrawablesWithIntrinsicBounds(0, 0,
                android.R.drawable.arrow_down_float, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(6));
        bg.setStroke(dp(1), COLOR_BORDER);
        tv.setBackground(bg);
        return tv;
    }

    private Button pillButton(String text, boolean filled) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        if (filled) {
            bg.setColor(Color.parseColor("#E4E4EA"));
            b.setTextColor(COLOR_INK);
        } else {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(dp(1), COLOR_BORDER);
            b.setTextColor(COLOR_INK);
        }
        b.setBackground(bg);
        return b;
    }
}
