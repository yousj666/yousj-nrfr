package cc.yousj.nrfr;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PersistableBundle;
import android.os.Process;
import android.telephony.CarrierConfigManager;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

/**
 * 在 Instrumentation 上下文中运行：先经 IActivityManager 委派 Shell 权限身份
 * （startDelegateShellPermissionIdentity），再以该身份调用电话系统隐藏 API：
 *   层 1 ITelephony.setCarrierTestOverride —— 覆写 SIM MCC/MNC 与 SPN/PNN
 *   层 2 CarrierConfigManager.overrideConfig —— 覆写国家码 ISO、运营商名、防漫游等
 *   层 3 ITelephony.setOperatorBrandOverride —— 覆写网络显示品牌
 * 还原 = 清空 CarrierConfig 覆写 + 恢复原始 MCC/MNC/SPN（无原始记录时全部传 null 清除）。
 */
public final class PrivRunner {
    public static final int ACTION_SET = 0;
    public static final int ACTION_RESET = 1;

    private static final String[] CN_PLMNS = {
            "46000", "46001", "46002", "46003", "46004", "46005", "46006",
            "46007", "46008", "46009", "46011", "46015", "46020"
    };

    private PrivRunner() {}

    public static Bundle run(Context context, Bundle args) {
        long startMs = System.currentTimeMillis();
        Bundle out = new Bundle();
        try {
            HiddenApiBypass.addHiddenApiExemptions("L", "I");
        } catch (Throwable ignored) {
        }

        int action = args.getInt("action", ACTION_SET);
        int subId = args.getInt("subId", -1);
        int slotIndex = args.getInt("slotIndex", 0);
        String iso = str(args, "iso").toLowerCase(Locale.ROOT);
        String carrier = str(args, "carrier");
        String shortName = str(args, "shortName");
        if (shortName.isEmpty()) shortName = carrier;
        String mccMnc = str(args, "mccMnc");
        String origOp = str(args, "origOp");
        String origName = str(args, "origName");

        Object am = null;
        boolean delegated = false;
        List<String> notes = new ArrayList<>();
        boolean coreOk = false;
        String coreErr = null;
        try {
            am = PrivClient.activityManager();
            Method startDelegate = am.getClass().getMethod(
                    "startDelegateShellPermissionIdentity", int.class, String[].class);
            startDelegate.invoke(am, Process.myUid(), null);
            delegated = true;

            if (subId <= 0) {
                // 委派身份下再解析一次 subId
                subId = SimReader.subscriptionIdForSlot(slotIndex);
            }
            if (subId <= 0) {
                out.putBoolean("ok", false);
                out.putString("msg", "找不到这张 SIM 的订阅 ID，请确认卡已插好并被系统识别");
                return out;
            }

            boolean allowPersistent = Build.VERSION.SDK_INT < 35;
            if (action == ACTION_SET) {
                // 层 1：MCC/MNC + SPN/PNN
                if (mccMnc.length() >= 5 && mccMnc.length() <= 6) {
                    String nameArg = carrier.isEmpty() ? null : carrier;
                    String err = carrierTestOverride(subId, mccMnc, nameArg, nameArg);
                    if (err == null) {
                        notes.add("✓ MCC/MNC 已改为 " + mccMnc);
                        sleep(320); // 等 CarrierResolver 匹配，避免冲掉随后写入的 CarrierConfig
                    } else {
                        notes.add("! MCC/MNC 覆写受限: " + err);
                    }
                }
                // 层 2：CarrierConfig（核心层）
                PersistableBundle pb = buildCarrierConfig(iso, carrier, shortName, mccMnc);
                String err = carrierConfigOverride(context, subId, pb, allowPersistent);
                if (err == null) {
                    coreOk = true;
                    notes.add("✓ 国家码已改为 " + iso.toUpperCase(Locale.ROOT)
                            + (allowPersistent ? "（持久化）" : "（运行时，重启后需重新应用）"));
                } else {
                    coreErr = err;
                    notes.add("✗ 国家码覆写失败: " + err);
                }
                // 层 3：网络品牌名
                if (!carrier.isEmpty()) {
                    String err3 = operatorBrandOverride(subId, carrier);
                    notes.add(err3 == null
                            ? "✓ 网络显示名已改为 " + carrier
                            : "· 网络显示名未改（系统不支持）: " + err3);
                }
            } else {
                // 还原：先清 CarrierConfig，再恢复 MCC/MNC/SPN 与品牌
                String err = carrierConfigOverride(context, subId, null, allowPersistent);
                if (err == null) {
                    coreOk = true;
                    notes.add("✓ 国家码覆写已清空");
                } else {
                    coreErr = err;
                    notes.add("✗ 清空覆写失败: " + err);
                }
                String restoreOp = origOp.length() >= 5 ? origOp : null;
                String restoreName = origName.isEmpty() ? null : origName;
                String err1 = carrierTestOverride(subId, restoreOp, restoreName, restoreName);
                notes.add(err1 == null
                        ? "✓ MCC/MNC 已恢复" + (restoreOp == null ? "（清除覆写）" : "为 " + restoreOp)
                        : "! MCC/MNC 恢复受限: " + err1);
                String err3 = operatorBrandOverride(subId, restoreName == null ? "" : restoreName);
                if (err3 == null) notes.add("✓ 网络显示名已恢复");
            }
        } catch (Throwable t) {
            Throwable cause = t instanceof InvocationTargetException
                    && ((InvocationTargetException) t).getCause() != null
                    ? ((InvocationTargetException) t).getCause() : t;
            coreErr = simplify(cause);
            notes.add("✗ 执行异常: " + coreErr);
        } finally {
            if (delegated && am != null) {
                try {
                    am.getClass().getMethod("stopDelegateShellPermissionIdentity").invoke(am);
                } catch (Throwable ignored) {
                }
            }
        }

        // 回读验证
        sleep(400);
        SimReader.SimInfo after = null;
        for (SimReader.SimInfo s : SimReader.readAll(context)) {
            if (s.slotIndex == slotIndex) { after = s; break; }
        }
        StringBuilder detail = new StringBuilder();
        for (String n : notes) detail.append(n).append('\n');
        if (after != null) {
            detail.append("\n当前读数:\n").append(after.readout());
            out.putString("afterIso", after.simCountryIso);
            out.putString("afterOp", after.simOperator);
        }
        out.putBoolean("ok", coreOk);
        out.putString("msg", coreOk
                ? (action == ACTION_SET ? "保存生效" : "已还原")
                : (coreErr != null ? coreErr : "未知错误"));
        out.putString("detail", detail.toString().trim());
        out.putLong("elapsedMs", System.currentTimeMillis() - startMs);
        return out;
    }

    static PersistableBundle buildCarrierConfig(
            String iso, String carrier, String shortName, String mccMnc) {
        PersistableBundle pb = new PersistableBundle();
        if (iso != null && iso.length() == 2) {
            pb.putString("sim_country_iso_override_string", iso.toLowerCase(Locale.ROOT));
        }
        Set<String> plmnSet = new LinkedHashSet<>();
        for (String cn : CN_PLMNS) plmnSet.add(cn);
        if (mccMnc != null && mccMnc.length() >= 5) plmnSet.add(mccMnc);
        String[] allPlmns = plmnSet.toArray(new String[0]);

        if (carrier != null && !carrier.isEmpty()) {
            String sName = (shortName == null || shortName.isEmpty()) ? carrier : shortName;
            pb.putBoolean("carrier_name_override_bool", true);
            pb.putString("carrier_name_string", carrier);
            pb.putBoolean("enable_carrier_display_name_resolver_bool", true);
            // 3 = PLMN|SPN，避免传 0 导致状态栏运营商名消失
            pb.putInt("spn_display_condition_override_int", 3);
            pb.putStringArray("pnn_override_string_array",
                    new String[]{carrier.replace(',', '，') + "," + sName.replace(',', '，')});
            pb.putStringArray("opl_override_opl_string_array", new String[0]);
            pb.putBoolean("cdma_home_registered_plmn_name_override_bool", true);
            pb.putString("cdma_home_registered_plmn_name_string", carrier);
        }
        pb.putBoolean("force_home_network_bool", true);
        pb.putBoolean("show_roaming_indicator_bool", false);
        pb.putStringArray("spdi_override_string_array", allPlmns);
        pb.putStringArray("ehplmn_override_string_array", allPlmns);
        pb.putStringArray("non_roaming_operator_string_array", allPlmns);
        Set<String> nonRoaming = new LinkedHashSet<>();
        nonRoaming.add("460");
        if (mccMnc != null && mccMnc.length() >= 3) nonRoaming.add(mccMnc.substring(0, 3));
        nonRoaming.addAll(plmnSet);
        pb.putStringArray("gsm_nonroaming_networks_string_array",
                nonRoaming.toArray(new String[0]));
        return pb;
    }

    private static String carrierConfigOverride(
            Context context, int subId, PersistableBundle pb, boolean allowPersistent) {
        String err = carrierConfigViaManager(context, subId, pb, allowPersistent);
        if (err == null) return null;
        String err2 = carrierConfigViaBinder(subId, pb, allowPersistent);
        return err2 == null ? null : err + " | binder: " + err2;
    }

    private static String carrierConfigViaManager(
            Context context, int subId, PersistableBundle pb, boolean allowPersistent) {
        try {
            CarrierConfigManager ccm = (CarrierConfigManager)
                    context.getSystemService(Context.CARRIER_CONFIG_SERVICE);
            if (ccm == null) return "CarrierConfigManager 不可用";
            try {
                Method m = CarrierConfigManager.class.getDeclaredMethod(
                        "overrideConfig", int.class, PersistableBundle.class, boolean.class);
                m.setAccessible(true);
                if (allowPersistent) {
                    try {
                        m.invoke(ccm, subId, pb, true);
                        return null;
                    } catch (InvocationTargetException ignored) {
                        // 持久化被系统策略拒绝，降级运行时覆写
                    }
                }
                m.invoke(ccm, subId, pb, false);
                return null;
            } catch (NoSuchMethodException e) {
                Method m2 = CarrierConfigManager.class.getDeclaredMethod(
                        "overrideConfig", int.class, PersistableBundle.class);
                m2.setAccessible(true);
                m2.invoke(ccm, subId, pb);
                return null;
            }
        } catch (Throwable t) {
            return simplify(unwrap(t));
        }
    }

    private static String carrierConfigViaBinder(
            int subId, PersistableBundle pb, boolean allowPersistent) {
        try {
            IBinder raw = SimReader.systemServiceBinder("carrier_config");
            if (raw == null) return "carrier_config 服务不可用";
            Class<?> stub = Class.forName(
                    "com.android.internal.telephony.ICarrierConfigLoader$Stub");
            Object loader = stub.getMethod("asInterface", IBinder.class).invoke(null, raw);
            if (loader == null) return "ICarrierConfigLoader 接口为空";
            try {
                Method m = loader.getClass().getMethod(
                        "overrideConfig", int.class, PersistableBundle.class, boolean.class);
                if (allowPersistent) {
                    try {
                        m.invoke(loader, subId, pb, true);
                        return null;
                    } catch (InvocationTargetException ignored) {
                    }
                }
                m.invoke(loader, subId, pb, false);
                return null;
            } catch (NoSuchMethodException e) {
                Method m2 = loader.getClass().getMethod(
                        "overrideConfig", int.class, PersistableBundle.class);
                m2.invoke(loader, subId, pb);
                return null;
            }
        } catch (Throwable t) {
            return simplify(unwrap(t));
        }
    }

    private static String carrierTestOverride(
            int subId, String mccMnc, String pnn, String spn) {
        try {
            Object phone = telephonyService();
            if (phone == null) return "phone 服务未找到";
            Method m = phone.getClass().getMethod("setCarrierTestOverride",
                    int.class, String.class, String.class, String.class, String.class,
                    String.class, String.class, String.class, String.class, String.class);
            // 只覆写 mccmnc / pnn / spn，不动 imsi / iccid / gid / privilege / apn
            m.invoke(phone, subId, mccMnc, null, null, null, null, pnn, spn, null, null);
            return null;
        } catch (Throwable t) {
            return simplify(unwrap(t));
        }
    }

    private static String operatorBrandOverride(int subId, String brand) {
        try {
            Object phone = telephonyService();
            if (phone == null) return "phone 服务未找到";
            Method m = phone.getClass().getMethod(
                    "setOperatorBrandOverride", int.class, String.class);
            Object ret = m.invoke(phone, subId, brand);
            if (ret instanceof Boolean && !((Boolean) ret)) return "返回 false";
            return null;
        } catch (Throwable t) {
            return simplify(unwrap(t));
        }
    }

    private static Object telephonyService() throws Exception {
        IBinder raw = SimReader.systemServiceBinder("phone");
        if (raw == null) return null;
        Class<?> stub = Class.forName("com.android.internal.telephony.ITelephony$Stub");
        return stub.getMethod("asInterface", IBinder.class).invoke(null, raw);
    }

    private static Throwable unwrap(Throwable t) {
        if (t instanceof InvocationTargetException
                && ((InvocationTargetException) t).getCause() != null) {
            return ((InvocationTargetException) t).getCause();
        }
        return t;
    }

    private static String simplify(Throwable t) {
        String m = t.getMessage();
        return (m != null && !m.isEmpty())
                ? t.getClass().getSimpleName() + ": " + m
                : t.getClass().getSimpleName();
    }

    private static String str(Bundle b, String key) {
        String s = b.getString(key);
        return s == null ? "" : s.trim();
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
