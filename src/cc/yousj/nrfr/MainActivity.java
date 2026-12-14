package cc.yousj.nrfr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import rikka.shizuku.Shizuku;

/**
 * v1.2 夜城双页签界面（双卡同步 + 地区伪装总开关）（信息架构参考 GlobalKit，视觉为 Yousj 夜城）：
 * 首页 = 状态卡 + 地区伪装 + IP 联动 + 高级设置 + 当前伪装值；
 * 通用 = 外观 / 配置管理 / 语言 / 定位 / 版本数据 / 危险操作。
 * 无 root/Xposed 做不到的注入类功能一律不做、不放假开关。
 * 打开自动检测 Shizuku，未授权自动弹申请，允许后进入可用状态。
 */
public class MainActivity extends Activity {

    private static final int REQ_SHIZUKU = 1001;

    // 夜城 / 浅色两套色
    private boolean night = true;
    private int cBg, cCard, cInk, cSub, cLine, cAccent, cOnAccent, cGood, cBad;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout homePage;
    private LinearLayout generalPage;
    private TextView tabHome;
    private TextView tabGeneral;
    private TextView statusTitle;
    private TextView statusSub;
    private TextView simValue;
    private TextView regionValue;
    private TextView carrierValue;
    private TextView cityValue;
    private TextView ipValue;
    private LinearLayout readoutBox;
    private LinearLayout bannerBox;
    private Button applyBtn;
    private Button resetBtn;
    private Button openShizukuBtn;
    private Switch masterSwitch;
    private Switch dualSwitch;
    private LinearLayout regionCard;
    private LinearLayout ipCard;
    private LinearLayout advCard;
    private boolean masterOn = true;
    private boolean dualSync = true;
    private boolean suppressMaster = false;

    private List<SimReader.SimInfo> sims = new ArrayList<>();
    private int selectedSim = -1;
    private Catalog.Region selectedRegion;
    private Catalog.Carrier selectedCarrier;
    private Catalog.City selectedCity;
    private boolean shizukuGranted = false;
    private boolean permissionRequested = false;
    private boolean busy = false;
    private int shieldTaps = 0;
    private long shieldTapAt = 0;

    private SharedPreferences sp() {
        return getSharedPreferences("settings", MODE_PRIVATE);
    }

    private final Shizuku.OnRequestPermissionResultListener permListener =
            (requestCode, grantResult) -> {
                if (requestCode != REQ_SHIZUKU) return;
                permissionRequested = false;
                shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED;
                handler.post(() -> {
                    refreshState();
                    if (shizukuGranted) toast("Shizuku 已授权，可以开始设置了");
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
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PrivClient.ensureHiddenApiBypass();
        night = sp().getBoolean("night", true);
        masterOn = sp().getBoolean("masterOn", true);
        dualSync = sp().getBoolean("dualSync", true);
        applyPalette();
        restoreSelection();
        buildUi();
        try {
            Shizuku.addRequestPermissionResultListener(permListener);
            Shizuku.addBinderReceivedListenerSticky(binderListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
        } catch (Throwable ignored) {
        }
        List<String> perms = new ArrayList<>();
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            perms.add(android.Manifest.permission.READ_PHONE_STATE);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            perms.add(android.Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 2001);
        }
        refreshState();
        if (getIntent() != null && getIntent().getBooleanExtra("reapply", false)) {
            handler.postDelayed(this::maybeReapply, 800);
        }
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

    private void applyPalette() {
        if (night) {
            cBg = Color.parseColor("#131209");
            cCard = Color.parseColor("#1C1A12");
            cInk = Color.parseColor("#F5EFE0");
            cSub = Color.parseColor("#A79E88");
            cLine = Color.parseColor("#332E1D");
            cAccent = Color.parseColor("#F0B429");
            cOnAccent = Color.parseColor("#131209");
            cGood = Color.parseColor("#7BC47F");
            cBad = Color.parseColor("#E57373");
        } else {
            cBg = Color.parseColor("#FAF7EF");
            cCard = Color.WHITE;
            cInk = Color.parseColor("#1D1D1F");
            cSub = Color.parseColor("#6E6E73");
            cLine = Color.parseColor("#E3DCC8");
            cAccent = Color.parseColor("#B97E0A");
            cOnAccent = Color.WHITE;
            cGood = Color.parseColor("#1E7D32");
            cBad = Color.parseColor("#B3261E");
        }
    }

    private void restoreSelection() {
        String region = sp().getString("selRegion", "");
        String carrier = sp().getString("selCarrier", "");
        String city = sp().getString("selCity", "");
        if (!region.isEmpty()) selectedRegion = Catalog.regionOf(region);
        if (!carrier.isEmpty()) selectedCarrier = Catalog.carrierOf(carrier);
        if (selectedRegion != null) {
            if (selectedCarrier == null
                    || !selectedCarrier.regionCode.equals(selectedRegion.code)) {
                List<Catalog.Carrier> list = Catalog.carriersOf(selectedRegion.code);
                selectedCarrier = list.isEmpty() ? null : list.get(0);
            }
            for (Catalog.City c : Catalog.citiesOf(selectedRegion.code)) {
                if (c.name.equals(city)) selectedCity = c;
            }
            if (selectedCity == null) {
                List<Catalog.City> cities = Catalog.citiesOf(selectedRegion.code);
                selectedCity = cities.isEmpty() ? null : cities.get(0);
            }
        }
    }

    private void saveSelection() {
        sp().edit()
                .putString("selRegion", selectedRegion == null ? "" : selectedRegion.code)
                .putString("selCarrier", selectedCarrier == null ? "" : selectedCarrier.mccMnc)
                .putString("selCity", selectedCity == null ? "" : selectedCity.name)
                .apply();
    }

    // ---------- 状态与 Shizuku 自动流程 ----------

    private void refreshState() {
        if (statusTitle == null) return;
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

        if (!masterOn) {
            statusTitle.setText("地区伪装已关闭");
            statusTitle.setTextColor(cSub);
            statusSub.setText(running && shizukuGranted
                    ? "总开关关闭 · 显示真实 SIM 信息，打开开关才启用伪装"
                    : "总开关关闭 · 显示真实 SIM 信息（Shizuku "
                    + (running ? "待授权" : "未运行") + "）");
            openShizukuBtn.setVisibility(running ? View.GONE : View.VISIBLE);
            if (running && !shizukuGranted && !permissionRequested
                    && sp().getBoolean("lastApplied", false)) {
                permissionRequested = true;
                try { Shizuku.requestPermission(REQ_SHIZUKU); }
                catch (Throwable t) { permissionRequested = false; }
            }
            if (running && shizukuGranted && !busy
                    && sp().getBoolean("lastApplied", false)) {
                // 关闭时没清掉的覆写，Shizuku 就绪后自动清
                handler.post(() -> { if (!masterOn && !busy) doReset(); });
            }
        } else if (!running) {
            statusTitle.setText("未激活");
            statusTitle.setTextColor(cBad);
            statusSub.setText("Shizuku 未运行 · 先启动 Shizuku，检测到后自动弹授权");
            openShizukuBtn.setVisibility(View.VISIBLE);
        } else if (!shizukuGranted) {
            statusTitle.setText("等待授权");
            statusTitle.setTextColor(cAccent);
            statusSub.setText("已检测到 Shizuku，正在申请授权…");
            openShizukuBtn.setVisibility(View.GONE);
            if (!permissionRequested) {
                permissionRequested = true;
                try {
                    Shizuku.requestPermission(REQ_SHIZUKU);
                } catch (Throwable t) {
                    permissionRequested = false;
                    statusSub.setText("Shizuku 授权申请失败: " + t.getMessage());
                }
            }
        } else {
            statusTitle.setText("已激活 ✓");
            statusTitle.setTextColor(cGood);
            statusSub.setText("Shizuku 已授权 · 免重启，保存立即生效");
            openShizukuBtn.setVisibility(View.GONE);
        }
        reloadSims();
        updateButtons();
        updateBanner();
    }

    private void reloadSims() {
        sims = SimReader.readAll(this);
        if (selectedSim < 0 || selectedSim >= sims.size()) {
            selectedSim = sims.isEmpty() ? -1 : 0;
        }
        if (dualSync && sims.size() > 1) {
            StringBuilder sb = new StringBuilder("双卡同步");
            for (SimReader.SimInfo si : sims) sb.append(" · SIM").append(si.slotIndex + 1);
            simValue.setText(sb.toString());
        } else if (selectedSim >= 0) {
            simValue.setText(sims.get(selectedSim).slotLabel());
        } else {
            simValue.setText("未检测到 SIM 卡");
        }
        regionValue.setText(selectedRegion == null ? "选择国家" : selectedRegion.display());
        carrierValue.setText(selectedCarrier == null ? "选择运营商"
                : selectedCarrier.label + " (" + selectedCarrier.mccMnc + ")");
        cityValue.setText(selectedCity == null ? "选择城市" : selectedCity.name);
        buildReadout();
    }

    private void buildReadout() {
        if (readoutBox == null) return;
        readoutBox.removeAllViews();
        if (sims.isEmpty()) {
            addReadoutRow("SIM 国家码", "—");
        }
        for (SimReader.SimInfo s : sims) {
            String tag = sims.size() > 1 ? "SIM" + (s.slotIndex + 1) + " " : "";
            addReadoutRow(tag + "SIM 国家码", up(s.simCountryIso));
            addReadoutRow(tag + "网络国家码", up(s.networkCountryIso)
                    + "（基站广播，改不了）");
            addReadoutRow(tag + "SIM 运营商",
                    nz(s.simOperator) + " (" + nz(s.simOperatorName) + ")");
            addReadoutRow(tag + "网络运营商", nz(s.networkOperatorName));
        }
        addReadoutRow("IMSI / ICCID / IMEI", "不可读（无 root 读不到，不编）");
        addReadoutRow("语言 / 地区", Locale.getDefault().toString());
        addReadoutRow("时区", TimeZone.getDefault().getID()
                + (selectedCity == null ? "" : " · 预设 " + selectedCity.tz));
        String gps = selectedCity == null ? "—"
                : selectedCity.name + " " + selectedCity.lat + ", " + selectedCity.lon;
        String custom = sp().getString("customLatLon", "");
        if (!custom.isEmpty()) gps = "自定义 " + custom;
        addReadoutRow("GPS 预设", gps);
    }

    private void addReadoutRow(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(7), 0, dp(7));
        TextView key = text(k, 14, cSub, false);
        TextView val = text(v, 14, cAccent, true);
        val.setGravity(Gravity.END);
        row.addView(key, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(val, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));
        readoutBox.addView(row);
    }

    private void updateBanner() {
        if (bannerBox == null) return;
        bannerBox.removeAllViews();
        bannerBox.setVisibility(View.GONE);
        if (!masterOn) return;
        if (!sp().getBoolean("lastApplied", false) || sims.isEmpty()) return;
        String lastRegion = sp().getString("lastRegion", "");
        if (lastRegion.isEmpty()) return;
        String curIso = "";
        boolean allMatch = true;
        for (SimReader.SimInfo si : targetSims()) {
            String iso = up(si.simCountryIso);
            if (!curIso.isEmpty()) curIso += "/";
            curIso += iso;
            if (!lastRegion.equals(iso)) allMatch = false;
        }
        if (allMatch) return;
        bannerBox.setVisibility(View.VISIBLE);
        TextView tip = text("⚠ 上次伪装 " + lastRegion + " 已失效（多半是重启了），当前读数 "
                + curIso, 14, cInk, false);
        bannerBox.addView(tip);
        Button reapply = pillButton("一键重新应用", true);
        reapply.setOnClickListener(v -> maybeReapply());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.topMargin = dp(10);
        bannerBox.addView(reapply, lp);
    }

    private void maybeReapply() {
        if (!masterOn) {
            toast("地区伪装总开关关着，先打开开关");
            return;
        }
        Catalog.Region r = Catalog.regionOf(sp().getString("lastRegion", ""));
        Catalog.Carrier c = Catalog.carrierOf(sp().getString("lastCarrier", ""));
        if (r == null || c == null) {
            toast("没有可重新应用的记录");
            return;
        }
        selectedRegion = r;
        selectedCarrier = c;
        List<Catalog.City> cities = Catalog.citiesOf(r.code);
        selectedCity = cities.isEmpty() ? null : cities.get(0);
        saveSelection();
        reloadSims();
        if (!shizukuGranted) {
            toast("先启动 Shizuku 并允许授权，再点保存生效");
            return;
        }
        doApply();
    }

    private void updateButtons() {
        if (applyBtn == null) return;
        boolean canApply = masterOn && shizukuGranted && !busy && !sims.isEmpty()
                && selectedRegion != null && selectedCarrier != null;
        applyBtn.setEnabled(canApply);
        applyBtn.setAlpha(canApply ? 1f : 0.45f);
        boolean canReset = masterOn && shizukuGranted && !busy && !sims.isEmpty();
        resetBtn.setEnabled(canReset);
        resetBtn.setAlpha(canReset ? 1f : 0.45f);
        setGrey(regionCard, !masterOn);
        setGrey(ipCard, !masterOn);
        setGrey(advCard, !masterOn);
    }

    private void setGrey(View v, boolean grey) {
        if (v == null) return;
        v.setAlpha(grey ? 0.45f : 1f);
        setEnabledRecursive(v, !grey);
    }

    private void setEnabledRecursive(View v, boolean enabled) {
        // 总开关与双卡同步开关本身不在置灰容器内，容器内全部禁用/启用
        v.setEnabled(enabled);
        if (v instanceof LinearLayout) {
            LinearLayout ll = (LinearLayout) v;
            for (int i = 0; i < ll.getChildCount(); i++) {
                setEnabledRecursive(ll.getChildAt(i), enabled);
            }
        }
    }

    private List<SimReader.SimInfo> targetSims() {
        List<SimReader.SimInfo> out = new ArrayList<>();
        if (dualSync) {
            out.addAll(sims);
        } else if (selectedSim >= 0 && selectedSim < sims.size()) {
            out.add(sims.get(selectedSim));
        }
        return out;
    }

    private void onMasterToggled(boolean on) {
        masterOn = on;
        sp().edit().putBoolean("masterOn", on).apply();
        if (!on) {
            // 关闭：清空全部覆写恢复真实值（双卡都清）
            if (shizukuGranted && !sims.isEmpty()) {
                doReset();
            } else {
                toast("已关闭伪装；Shizuku 就绪后会自动清掉旧覆写");
                refreshState();
            }
        } else {
            toast("地区伪装已开启");
            refreshState();
            if (shizukuGranted && !sims.isEmpty()
                    && selectedRegion != null && selectedCarrier != null) {
                doApply();
            }
        }
        updateButtons();
        updateBanner();
    }

    // ---------- 应用 / 还原 / 自检 ----------

    private void doApply() {
        if (!masterOn) {
            toast("地区伪装总开关关着，先打开开关");
            return;
        }
        if (sims.isEmpty() || selectedRegion == null || selectedCarrier == null) return;
        List<Bundle> jobs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (SimReader.SimInfo sim : targetSims()) {
            backupOrigin(sim);
            Bundle args = new Bundle();
            args.putInt("action", PrivRunner.ACTION_SET);
            args.putInt("subId", sim.subId);
            args.putInt("slotIndex", sim.slotIndex);
            args.putString("iso", selectedRegion.code);
            args.putString("carrier", selectedCarrier.spn);
            args.putString("shortName", selectedCarrier.shortName);
            args.putString("mccMnc", selectedCarrier.mccMnc);
            jobs.add(args);
            labels.add("SIM" + (sim.slotIndex + 1));
        }
        runPriv(jobs, labels, true);
    }

    private void doReset() {
        if (sims.isEmpty()) return;
        // 还原/关闭总开关时双卡都清，不管双卡同步开没开
        SharedPreferences origin = getSharedPreferences("origin", MODE_PRIVATE);
        List<Bundle> jobs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (SimReader.SimInfo sim : sims) {
            Bundle args = new Bundle();
            args.putInt("action", PrivRunner.ACTION_RESET);
            args.putInt("subId", sim.subId);
            args.putInt("slotIndex", sim.slotIndex);
            args.putString("origOp", origin.getString("op_" + sim.slotIndex, ""));
            args.putString("origName", origin.getString("name_" + sim.slotIndex, ""));
            jobs.add(args);
            labels.add("SIM" + (sim.slotIndex + 1));
        }
        runPriv(jobs, labels, false);
    }

    private void backupOrigin(SimReader.SimInfo sim) {
        SharedPreferences origin = getSharedPreferences("origin", MODE_PRIVATE);
        String key = "op_" + sim.slotIndex;
        if (!origin.contains(key) && sim.simOperator.startsWith("460")) {
            origin.edit()
                    .putString(key, sim.simOperator)
                    .putString("name_" + sim.slotIndex,
                            sim.simOperatorName.isEmpty() ? sim.carrierName : sim.simOperatorName)
                    .putString("iso_" + sim.slotIndex, sim.simCountryIso)
                    .apply();
        }
    }

    private void runPriv(List<Bundle> jobs, List<String> labels, boolean isApply) {
        busy = true;
        updateButtons();
        statusSub.setText(isApply ? "正在保存生效…" : "正在还原…");
        final String wantIso = selectedRegion == null ? "" : selectedRegion.code;
        final String wantOp = selectedCarrier == null ? "" : selectedCarrier.mccMnc;
        new Thread(() -> {
            boolean allOk = true;
            StringBuilder detailAll = new StringBuilder();
            StringBuilder checkAll = new StringBuilder();
            for (int i = 0; i < jobs.size(); i++) {
                Bundle res = PrivClient.run(this, jobs.get(i));
                boolean ok = res.getBoolean("ok", false);
                allOk = allOk && ok;
                String detail = res.getString("detail", "");
                if (detail.isEmpty()) detail = res.getString("msg", "");
                if (jobs.size() > 1) detailAll.append("【").append(labels.get(i)).append("】\n");
                detailAll.append(detail);
                if (i < jobs.size() - 1) detailAll.append("\n\n");
                String afterIso = up(res.getString("afterIso", ""));
                String afterOp = res.getString("afterOp", "");
                if (checkAll.length() > 0) checkAll.append("\n");
                checkAll.append(labels.get(i)).append("：国家码 ").append(afterIso);
                if (isApply) {
                    checkAll.append(wantIso.equals(afterIso) ? " ✓" : " ✗ 期望 " + wantIso);
                }
                checkAll.append(" · MCC/MNC ").append(nz(afterOp));
                if (isApply) {
                    checkAll.append(wantOp.equals(afterOp) ? " ✓" : " ✗ 期望 " + wantOp);
                }
            }
            final boolean fOk = allOk;
            final String fDetail = detailAll.toString();
            final String fCheck = checkAll.toString();
            handler.post(() -> {
                busy = false;
                if (isApply && fOk) {
                    sp().edit()
                            .putBoolean("lastApplied", true)
                            .putString("lastRegion", wantIso)
                            .putString("lastCarrier", wantOp)
                            .apply();
                }
                if (!isApply && fOk) {
                    sp().edit().putBoolean("lastApplied", false).apply();
                }
                refreshState();
                StringBuilder body = new StringBuilder(fDetail);
                if (sp().getBoolean("selfCheck", true)) {
                    body.append("\n\n自检（").append(jobs.size()).append(" 张卡）：\n")
                            .append(fCheck);
                }
                if (isApply) {
                    body.append("\n\n提示：改完开关一次飞行模式，或重启 TikTok 再看；")
                            .append("重启手机后覆写失效，开机通知会提醒一键重新应用。");
                } else if (!masterOn) {
                    body.append("\n\n地区伪装已关闭，当前显示真实 SIM 信息。");
                }
                new AlertDialog.Builder(this)
                        .setTitle(fOk ? (isApply ? "保存生效" : "已还原")
                                : "未完全生效（分层结果）")
                        .setMessage(body.toString())
                        .setPositiveButton("好", null)
                        .show();
            });
        }, "YousjNrfr-Apply").start();
    }

    // ---------- IP 国家联动 ----------

    private void ipLink() {
        ipValue.setText("查询中…");
        new Thread(() -> {
            String code = "";
            String err = "";
            try {
                HttpURLConnection conn = (HttpURLConnection)
                        new URL("https://ipapi.co/country_code/").openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("User-Agent", "YousjNrfr/1.2");
                BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream()));
                String line = br.readLine();
                br.close();
                if (line != null) code = line.trim().toUpperCase(Locale.ROOT);
            } catch (Throwable t) {
                err = t.getClass().getSimpleName();
            }
            final String fCode = code;
            final String fErr = err;
            handler.post(() -> {
                Catalog.Region r = Catalog.regionOf(fCode);
                if (r != null) {
                    selectRegion(r);
                    ipValue.setText("出口 IP: " + r.display() + "，已自动匹配");
                    toast("已按出口 IP 匹配 " + r.display());
                } else if (!fCode.isEmpty()) {
                    ipValue.setText("出口 IP 国家 " + fCode + "，预设里没有，请手动选");
                } else {
                    ipValue.setText("查询失败（" + fErr + "），检查代理后重试");
                }
            });
        }, "YousjNrfr-Ip").start();
    }

    private void selectRegion(Catalog.Region r) {
        selectedRegion = r;
        List<Catalog.Carrier> list = Catalog.carriersOf(r.code);
        selectedCarrier = list.isEmpty() ? null : list.get(0);
        List<Catalog.City> cities = Catalog.citiesOf(r.code);
        selectedCity = cities.isEmpty() ? null : cities.get(0);
        saveSelection();
        reloadSims();
        updateButtons();
    }

    // ---------- 配置方案 / 导入导出 ----------

    private JSONArray profiles() {
        try {
            return new JSONArray(sp().getString("profiles", "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private JSONObject currentConfig(String name) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", name);
        o.put("region", selectedRegion == null ? "" : selectedRegion.code);
        o.put("carrier", selectedCarrier == null ? "" : selectedCarrier.mccMnc);
        o.put("city", selectedCity == null ? "" : selectedCity.name);
        o.put("customLatLon", sp().getString("customLatLon", ""));
        o.put("dualSync", dualSync);
        return o;
    }

    private void applyConfig(JSONObject o) {
        Catalog.Region r = Catalog.regionOf(o.optString("region"));
        Catalog.Carrier c = Catalog.carrierOf(o.optString("carrier"));
        if (r == null) {
            toast("配置里的国家不在预设中");
            return;
        }
        selectedRegion = r;
        selectedCarrier = (c != null && c.regionCode.equals(r.code)) ? c
                : Catalog.carriersOf(r.code).get(0);
        selectedCity = null;
        for (Catalog.City city : Catalog.citiesOf(r.code)) {
            if (city.name.equals(o.optString("city"))) selectedCity = city;
        }
        if (selectedCity == null && !Catalog.citiesOf(r.code).isEmpty()) {
            selectedCity = Catalog.citiesOf(r.code).get(0);
        }
        sp().edit().putString("customLatLon", o.optString("customLatLon")).apply();
        if (o.has("dualSync")) {
            dualSync = o.optBoolean("dualSync", true);
            sp().edit().putBoolean("dualSync", dualSync).apply();
            if (dualSwitch != null) dualSwitch.setChecked(dualSync);
        }
        saveSelection();
        reloadSims();
        updateButtons();
        toast("已切换配置，点保存生效应用");
    }

    private void showProfiles() {
        JSONArray arr = profiles();
        List<String> items = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) items.add(o.optString("name", "方案" + (i + 1))
                    + " · " + o.optString("region"));
        }
        items.add("＋ 保存当前为新方案");
        new AlertDialog.Builder(this)
                .setTitle("配置方案")
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    if (which == items.size() - 1) {
                        EditText input = new EditText(this);
                        input.setHint("方案名，如 日本东京");
                        new AlertDialog.Builder(this)
                                .setTitle("保存方案")
                                .setView(input)
                                .setPositiveButton("保存", (d2, w2) -> {
                                    String name = input.getText().toString().trim();
                                    if (name.isEmpty()) name = "方案" + (arr.length() + 1);
                                    try {
                                        arr.put(currentConfig(name));
                                        sp().edit().putString("profiles", arr.toString()).apply();
                                        toast("已保存方案「" + name + "」");
                                    } catch (Throwable t) {
                                        toast("保存失败");
                                    }
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    } else {
                        JSONObject o = arr.optJSONObject(which);
                        if (o != null) {
                            new AlertDialog.Builder(this)
                                    .setTitle(o.optString("name"))
                                    .setMessage("切换到这个方案，或删除它？")
                                    .setPositiveButton("切换", (d2, w2) -> applyConfig(o))
                                    .setNegativeButton("删除", (d2, w2) -> {
                                        arr.remove(which);
                                        sp().edit().putString("profiles", arr.toString()).apply();
                                        toast("已删除");
                                    })
                                    .setNeutralButton("取消", null)
                                    .show();
                        }
                    }
                })
                .show();
    }

    private void exportConfig() {
        try {
            String json = currentConfig("YousjNrfr").toString(2);
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("YousjNrfr", json));
            toast("配置 JSON 已复制到剪贴板");
        } catch (Throwable t) {
            toast("导出失败");
        }
    }

    private void importConfig() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            CharSequence cs = cm.getPrimaryClip() == null ? null
                    : cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (cs == null) {
                toast("剪贴板是空的");
                return;
            }
            applyConfig(new JSONObject(cs.toString()));
        } catch (Throwable t) {
            toast("剪贴板里不是有效的配置 JSON");
        }
    }

    // ---------- 选择器 ----------

    private void pickSim() {
        if (dualSync && sims.size() > 1) {
            toast("双卡同步开着，一次设置两张卡同设置；关掉同步才能单选");
            return;
        }
        if (sims.isEmpty()) {
            toast("未检测到 SIM 卡");
            return;
        }
        String[] items = new String[sims.size()];
        for (int i = 0; i < sims.size(); i++) {
            SimReader.SimInfo s = sims.get(i);
            items[i] = s.slotLabel() + "\n国家码: " + up(s.simCountryIso);
        }
        new AlertDialog.Builder(this)
                .setTitle("选择SIM卡")
                .setItems(items, (d, which) -> {
                    selectedSim = which;
                    reloadSims();
                    updateButtons();
                    updateBanner();
                })
                .show();
    }

    private void pickRegion() {
        String[] items = new String[Catalog.REGIONS.length];
        for (int i = 0; i < Catalog.REGIONS.length; i++) {
            items[i] = Catalog.REGIONS[i].display();
        }
        new AlertDialog.Builder(this)
                .setTitle("选择国家 / 地区")
                .setItems(items, (d, which) -> selectRegion(Catalog.REGIONS[which]))
                .show();
    }

    private void pickCarrier() {
        if (selectedRegion == null) {
            toast("请先选择国家");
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
                    saveSelection();
                    reloadSims();
                    updateButtons();
                })
                .show();
    }

    private void pickCity() {
        if (selectedRegion == null) {
            toast("请先选择国家");
            return;
        }
        List<Catalog.City> list = Catalog.citiesOf(selectedRegion.code);
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            items[i] = list.get(i).name + "（" + list.get(i).lat + ", " + list.get(i).lon + "）";
        }
        new AlertDialog.Builder(this)
                .setTitle("选择城市（GPS 预设）")
                .setItems(items, (d, which) -> {
                    selectedCity = list.get(which);
                    sp().edit().putString("customLatLon", "").apply();
                    saveSelection();
                    reloadSims();
                })
                .show();
    }

    private void customLatLon() {
        EditText input = new EditText(this);
        input.setHint("纬度,经度，如 35.6762,139.6503");
        input.setText(sp().getString("customLatLon", ""));
        new AlertDialog.Builder(this)
                .setTitle("自定义经纬度")
                .setMessage("留空则使用所选城市坐标。坐标只是预设记录，"
                        + "真注入需在开发者选项里把本应用设为模拟位置应用。")
                .setView(input)
                .setPositiveButton("保存", (d, w) -> {
                    sp().edit().putString("customLatLon",
                            input.getText().toString().trim()).apply();
                    reloadSims();
                    toast("已保存坐标预设");
                })
                .setNegativeButton("取消", null)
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

    private void hideIcon() {
        new AlertDialog.Builder(this)
                .setTitle("隐藏桌面图标？")
                .setMessage("隐藏后桌面找不到本应用，只能去系统设置 → 应用 → Nrfr 打开。"
                        + "确定隐藏吗？")
                .setPositiveButton("隐藏", (d, w) -> {
                    ComponentName alias = new ComponentName(this,
                            "cc.yousj.nrfr.LauncherAlias");
                    getPackageManager().setComponentEnabledSetting(alias,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP);
                    toast("已隐藏，去系统设置 → 应用 → Nrfr 可打开");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void resetAll() {
        new AlertDialog.Builder(this)
                .setTitle("重置全部设置？")
                .setMessage("清除方案、预设、提醒等本地设置，并还原 SIM 覆写。")
                .setPositiveButton("重置", (d, w) -> {
                    sp().edit().clear().apply();
                    night = true;
                    masterOn = true;
                    dualSync = true;
                    applyPalette();
                    buildUi();
                    refreshState();
                    if (shizukuGranted && selectedSim >= 0) doReset();
                    toast("已重置");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showInfo() {
        new AlertDialog.Builder(this)
                .setTitle("Nrfr · Yousj 版 v1.2.0")
                .setMessage("通过 Shizuku 修改 SIM 国家码与运营商，解决 TikTok 等应用"
                        + "的「无网络连接」地区检测，不用拔卡、不用重启。\n\n"
                        + "没 root 做不到的注入类功能（去广告、无水印下载、评论翻译、"
                        + "倍速、循环等）本应用不做，也不放假开关。\n\n"
                        + "重启手机后覆写失效，开机通知点开可一键重新应用；"
                        + "基站广播的网络国家码改不了，飞行模式 + Wi-Fi 可清零。\n\n"
                        + "双卡同步默认开：一次设置两张卡同设置；地区伪装总开关关掉"
                        + "即清空覆写恢复真实信息。\n\n"
                        + "小彩蛋：连点首页盾牌 5 次，有皮蛋陪你玩。\n\n"
                        + "致谢：Ackites/Nrfr、ken-0819/NRFR-Pro（Apache-2.0），"
                        + "Shizuku-API（MIT），HiddenApiBypass（Apache-2.0）。")
                .setPositiveButton("好", null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static String up(String s) {
        return s == null || s.isEmpty() ? "—" : s.toUpperCase(Locale.ROOT);
    }

    private static String nz(String s) {
        return s == null || s.isEmpty() ? "—" : s;
    }

    // ---------- UI 构建（夜城双页签） ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int spSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(spSize);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cCard);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), cLine);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView section(String s) {
        TextView tv = text(s, 13, cSub, true);
        tv.setPadding(dp(4), dp(20), 0, 0);
        return tv;
    }

    /** 一行设置项：标题+副标题在左，值在右，整行可点。返回右侧值 TextView。 */
    private TextView row(LinearLayout parent, String title, String sub,
                         String value, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(title, 16, cInk, false));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 13, cSub, false);
            s.setPadding(0, dp(2), 0, 0);
            left.addView(s);
        }
        r.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = text(value, 15, cAccent, true);
        val.setGravity(Gravity.END);
        r.addView(val);
        if (click != null) r.setOnClickListener(click);
        parent.addView(r);
        return val;
    }

    private void switchRow(LinearLayout parent, String title, String sub,
                           String prefKey, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(title, 16, cInk, false));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 13, cSub, false);
            s.setPadding(0, dp(2), 0, 0);
            left.addView(s);
        }
        r.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(sp().getBoolean(prefKey, def));
        sw.setOnCheckedChangeListener((v, checked) ->
                sp().edit().putBoolean(prefKey, checked).apply());
        r.addView(sw);
        parent.addView(r);
    }

    private Button pillButton(String label, boolean filled) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        if (filled) {
            bg.setColor(cAccent);
            b.setTextColor(cOnAccent);
            b.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(dp(1), cLine);
            b.setTextColor(cInk);
        }
        b.setBackground(bg);
        return b;
    }

    private void buildUi() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(cBg);

        ScrollView scroll = new ScrollView(this);
        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.VERTICAL);
        pages.setPadding(dp(18), dp(22), dp(18), dp(20));
        scroll.addView(pages);
        shell.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        homePage = new LinearLayout(this);
        homePage.setOrientation(LinearLayout.VERTICAL);
        generalPage = new LinearLayout(this);
        generalPage.setOrientation(LinearLayout.VERTICAL);
        generalPage.setVisibility(View.GONE);
        pages.addView(homePage);
        pages.addView(generalPage);

        buildHome();
        buildGeneral();

        // 底部双页签
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(cCard);
        tabBar.setPadding(dp(24), dp(8), dp(24), dp(12));
        tabHome = text("⌂ 首页", 16, cAccent, true);
        tabHome.setGravity(Gravity.CENTER);
        tabGeneral = text("⚙ 通用", 16, cSub, false);
        tabGeneral.setGravity(Gravity.CENTER);
        tabHome.setOnClickListener(v -> showPage(true));
        tabGeneral.setOnClickListener(v -> showPage(false));
        tabBar.addView(tabHome, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tabBar.addView(tabGeneral, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        shell.addView(tabBar);

        setContentView(shell);
    }

    private void showPage(boolean home) {
        homePage.setVisibility(home ? View.VISIBLE : View.GONE);
        generalPage.setVisibility(home ? View.GONE : View.VISIBLE);
        tabHome.setTextColor(home ? cAccent : cSub);
        tabGeneral.setTextColor(home ? cSub : cAccent);
    }

    private void buildHome() {
        // 标题行：盾牌（彩蛋连点）+ Nrfr + 皮蛋头像 + 信息
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView shield = text("🛡", 26, cAccent, false);
        shield.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (now - shieldTapAt > 1500) shieldTaps = 0;
            shieldTapAt = now;
            shieldTaps++;
            if (shieldTaps >= 5) {
                shieldTaps = 0;
                startActivity(new Intent(this, GameActivity.class));
            }
        });
        titleRow.addView(shield);
        TextView title = text(" Nrfr", 28, cInk, true);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageView pidan = new ImageView(this);
        pidan.setImageResource(R.drawable.pidan);
        pidan.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(cCard);
        ring.setCornerRadius(dp(22));
        ring.setStroke(dp(2), cAccent);
        pidan.setBackground(ring);
        pidan.setClipToOutline(true);
        pidan.setOnClickListener(v -> toast("皮蛋：连点盾牌 5 次有惊喜"));
        titleRow.addView(pidan, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView info = text(" ⓘ", 24, cInk, false);
        info.setPadding(dp(6), dp(4), dp(2), dp(4));
        info.setOnClickListener(v -> showInfo());
        titleRow.addView(info);
        homePage.addView(titleRow);

        // 状态卡
        LinearLayout statusCard = card();
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout statusLeft = new LinearLayout(this);
        statusLeft.setOrientation(LinearLayout.VERTICAL);
        statusTitle = text("检测中…", 20, cInk, true);
        statusSub = text("", 13, cSub, false);
        statusSub.setPadding(0, dp(3), 0, 0);
        statusLeft.addView(statusTitle);
        statusLeft.addView(statusSub);
        statusRow.addView(statusLeft, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        statusRow.addView(text("v1.2.0 · API " + Build.VERSION.SDK_INT, 13, cAccent, true));
        statusCard.addView(statusRow);
        openShizukuBtn = pillButton("打开 Shizuku", false);
        openShizukuBtn.setVisibility(View.GONE);
        openShizukuBtn.setOnClickListener(v -> openShizuku());
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        openLp.topMargin = dp(12);
        statusCard.addView(openShizukuBtn, openLp);
        LinearLayout masterRow = new LinearLayout(this);
        masterRow.setOrientation(LinearLayout.HORIZONTAL);
        masterRow.setGravity(Gravity.CENTER_VERTICAL);
        masterRow.setPadding(0, dp(12), 0, dp(2));
        LinearLayout masterLeft = new LinearLayout(this);
        masterLeft.setOrientation(LinearLayout.VERTICAL);
        masterLeft.addView(text("地区伪装", 17, cInk, true));
        TextView masterSub = text("总开关：关掉清空覆写、恢复真实 SIM 信息", 13, cSub, false);
        masterSub.setPadding(0, dp(2), 0, 0);
        masterLeft.addView(masterSub);
        masterRow.addView(masterLeft, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        masterSwitch = new Switch(this);
        masterSwitch.setChecked(masterOn);
        masterSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (!suppressMaster) onMasterToggled(checked);
        });
        masterRow.addView(masterSwitch);
        statusCard.addView(masterRow);
        homePage.addView(statusCard);

        // 失效提醒横幅
        bannerBox = card();
        bannerBox.setVisibility(View.GONE);
        homePage.addView(bannerBox);

        // 地区伪装
        homePage.addView(section("地区伪装"));
        regionCard = card();
        simValue = row(regionCard, "SIM 卡", "双卡同步时两张一起改", "—", v -> pickSim());
        regionValue = row(regionCard, "国家 / 地区", "TikTok 区域与内容流", "选择国家",
                v -> pickRegion());
        carrierValue = row(regionCard, "运营商", "MCC/MNC 与显示名", "选择运营商",
                v -> pickCarrier());
        cityValue = row(regionCard, "城市", "GPS 坐标预设", "选择城市", v -> pickCity());
        homePage.addView(regionCard);

        LinearLayout dualCard = card();
        LinearLayout dualRow = new LinearLayout(this);
        dualRow.setOrientation(LinearLayout.HORIZONTAL);
        dualRow.setGravity(Gravity.CENTER_VERTICAL);
        dualRow.setPadding(0, dp(9), 0, dp(9));
        LinearLayout dualLeft = new LinearLayout(this);
        dualLeft.setOrientation(LinearLayout.VERTICAL);
        dualLeft.addView(text("双卡同步", 16, cInk, false));
        TextView dualSub = text("一次设置，两张卡同设置同时生效", 13, cSub, false);
        dualSub.setPadding(0, dp(2), 0, 0);
        dualLeft.addView(dualSub);
        dualRow.addView(dualLeft, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        dualSwitch = new Switch(this);
        dualSwitch.setChecked(dualSync);
        dualSwitch.setOnCheckedChangeListener((v, checked) -> {
            dualSync = checked;
            sp().edit().putBoolean("dualSync", checked).apply();
            reloadSims();
            updateBanner();
            toast(checked ? "双卡同步已开，一次设置两张卡" : "双卡同步已关，只改选中的卡");
        });
        dualRow.addView(dualSwitch);
        dualCard.addView(dualRow);
        homePage.addView(dualCard);

        ipCard = card();
        ipValue = row(ipCard, "IP 国家联动", "按出口 IP 自动匹配国家，点一下查询",
                "查询 ›", v -> ipLink());
        homePage.addView(ipCard);

        // 高级设置（只放真能做的）
        homePage.addView(section("高级设置"));
        advCard = card();
        switchRow(advCard, "重启失效提醒", "开机通知，一键重新应用", "bootRemind", true);
        switchRow(advCard, "应用后自检", "对比期望值与实际读数，分层显示", "selfCheck", true);
        row(advCard, "飞行模式小贴士", "改完开关一次，基站国家码清零", "说明 ›", v ->
                new AlertDialog.Builder(this)
                        .setTitle("飞行模式小贴士")
                        .setMessage("SIM 国家码改的是系统报告给应用的值；"
                                + "网络国家码来自基站广播，改不了。\n\n"
                                + "开飞行模式 + Wi-Fi 后基站项清零，"
                                + "配合本应用的 SIM 伪装，TikTok 读到的地区最干净。")
                        .setPositiveButton("好", null)
                        .show());
        homePage.addView(advCard);

        // 当前伪装值
        homePage.addView(section("当前伪装值"));
        LinearLayout readoutCard = card();
        readoutBox = new LinearLayout(this);
        readoutBox.setOrientation(LinearLayout.VERTICAL);
        readoutCard.addView(readoutBox);
        homePage.addView(readoutCard);

        // 保存 / 还原
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        btnRowLp.topMargin = dp(24);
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
        homePage.addView(btnRow, btnRowLp);

        TextView foot = text("Yousj · 免重启生效 · 重启后点通知一键重新应用", 12, cSub, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(16), 0, 0);
        homePage.addView(foot);
    }

    private void buildGeneral() {
        TextView title = text("通用", 24, cInk, true);
        generalPage.addView(title);

        generalPage.addView(section("外观"));
        LinearLayout lookCard = card();
        row(lookCard, "显示模式", night ? "夜城 · 暖墨黑 + 琥珀" : "浅色 · 暖纸",
                night ? "夜城 ›" : "浅色 ›", v -> {
                    night = !night;
                    sp().edit().putBoolean("night", night).apply();
                    applyPalette();
                    buildUi();
                    showPage(false);
                    refreshState();
                });
        generalPage.addView(lookCard);

        generalPage.addView(section("配置管理"));
        LinearLayout cfgCard = card();
        row(cfgCard, "配置方案", "保存多套配置，一键切换", "›", v -> showProfiles());
        row(cfgCard, "导出配置", "生成 JSON 并复制到剪贴板", "›", v -> exportConfig());
        row(cfgCard, "导入配置", "从剪贴板粘贴 JSON 恢复", "›", v -> importConfig());
        generalPage.addView(cfgCard);

        generalPage.addView(section("语言"));
        LinearLayout langCard = card();
        row(langCard, "界面语言", "当前为简体中文", "简体中文", null);
        generalPage.addView(langCard);

        generalPage.addView(section("定位"));
        LinearLayout locCard = card();
        row(locCard, "自定义经纬度", "留空则使用所选城市坐标", "›", v -> customLatLon());
        row(locCard, "定位注入说明", "需开发者选项指定模拟位置应用", "说明 ›", v ->
                new AlertDialog.Builder(this)
                        .setTitle("定位注入说明")
                        .setMessage("无 root 时，系统只允许开发者选项里指定的"
                                + "「模拟位置信息应用」注入 GPS。\n\n"
                                + "本应用先把城市/坐标预设存好；真注入要去"
                                + "设置 → 开发者选项 → 选择模拟位置信息应用，"
                                + "选一个模拟定位工具填入这里的坐标。\n\n"
                                + "不做假开关：没指定模拟应用时，坐标只是预设记录。")
                        .setPositiveButton("去开发者选项", (d, w) -> {
                            try {
                                startActivity(new Intent(
                                        Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
                            } catch (Throwable t) {
                                toast("打不开开发者选项，先在系统设置里开启");
                            }
                        })
                        .setNegativeButton("知道了", null)
                        .show());
        generalPage.addView(locCard);

        generalPage.addView(section("版本与数据"));
        LinearLayout verCard = card();
        row(verCard, "版本", "Yousj Nrfr", "v1.2.0", null);
        row(verCard, "使用说明", "原理、限制与致谢", "›", v -> showInfo());
        row(verCard, "皮蛋小游戏", "也可以连点首页盾牌 5 次", "玩 ›",
                v -> startActivity(new Intent(this, GameActivity.class)));
        generalPage.addView(verCard);

        generalPage.addView(section("危险操作"));
        LinearLayout dangerCard = card();
        row(dangerCard, "隐藏桌面图标", "系统设置 → 应用 → Nrfr → 打开", "隐藏 ›",
                v -> hideIcon());
        TextView resetRow = row(dangerCard, "重置全部设置", "恢复国家、GPS、方案等默认值",
                "重置 ›", v -> resetAll());
        resetRow.setTextColor(cBad);
        generalPage.addView(dangerCard);
    }
}
