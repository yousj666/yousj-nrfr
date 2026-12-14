package cc.yousj.nrfr;

import android.content.Context;
import android.os.IBinder;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import rikka.shizuku.ShizukuBinderWrapper;

/** 读取 SIM 卡槽与当前国家码 / 运营商读数（普通权限可读字段 + Shizuku 兜底枚举订阅）。 */
public final class SimReader {

    public static final class SimInfo {
        public int slotIndex = -1;
        public int subId = -1;
        public String displayName = "";
        public String carrierName = "";
        public String simCountryIso = "";
        public String simOperator = "";
        public String simOperatorName = "";
        public String networkCountryIso = "";
        public String networkOperatorName = "";

        public String slotLabel() {
            String name = !carrierName.isEmpty() ? carrierName
                    : (!simOperatorName.isEmpty() ? simOperatorName : displayName);
            return "SIM " + (slotIndex + 1) + (name.isEmpty() ? "" : "（" + name + "）");
        }

        public String readout() {
            return "国家码: " + fmt(simCountryIso.toUpperCase(java.util.Locale.ROOT))
                    + "\nSIM 运营商: " + fmt(simOperatorName)
                    + " (" + fmt(simOperator) + ")"
                    + "\n网络国家码: " + fmt(networkCountryIso.toUpperCase(java.util.Locale.ROOT))
                    + " · 网络运营商: " + fmt(networkOperatorName);
        }

        private static String fmt(String v) {
            return v == null || v.isEmpty() ? "—" : v;
        }
    }

    public static List<SimInfo> readAll(Context context) {
        List<SimInfo> out = new ArrayList<>();
        List<SubscriptionInfo> subs = activeSubscriptions(context);
        TelephonyManager baseTm =
                (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
        if (subs != null && !subs.isEmpty()) {
            for (SubscriptionInfo si : subs) {
                SimInfo info = new SimInfo();
                info.slotIndex = si.getSimSlotIndex();
                info.subId = si.getSubscriptionId();
                CharSequence dn = si.getDisplayName();
                CharSequence cn = si.getCarrierName();
                info.displayName = dn == null ? "" : dn.toString();
                info.carrierName = cn == null ? "" : cn.toString();
                fillTelephony(baseTm, info);
                out.add(info);
            }
        } else {
            // 无订阅枚举权限时按卡槽兜底（subId 用隐藏 API 尝试解析）
            int count = baseTm == null ? 1 : Math.max(1, baseTm.getPhoneCount());
            for (int slot = 0; slot < count; slot++) {
                SimInfo info = new SimInfo();
                info.slotIndex = slot;
                info.subId = subscriptionIdForSlot(slot);
                fillTelephony(baseTm, info);
                if (info.subId > 0 || !info.simCountryIso.isEmpty()
                        || !info.simOperator.isEmpty()) {
                    out.add(info);
                }
            }
        }
        out.sort((a, b) -> Integer.compare(a.slotIndex, b.slotIndex));
        return out;
    }

    private static void fillTelephony(TelephonyManager baseTm, SimInfo info) {
        if (baseTm == null) return;
        try {
            TelephonyManager tm = info.subId > 0
                    ? baseTm.createForSubscriptionId(info.subId) : baseTm;
            info.simCountryIso = nz(tm.getSimCountryIso());
            info.simOperator = nz(tm.getSimOperator());
            info.simOperatorName = nz(tm.getSimOperatorName());
            info.networkCountryIso = nz(tm.getNetworkCountryIso());
            info.networkOperatorName = nz(tm.getNetworkOperatorName());
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("MissingPermission")
    private static List<SubscriptionInfo> activeSubscriptions(Context context) {
        try {
            SubscriptionManager sm = (SubscriptionManager)
                    context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm != null) {
                List<SubscriptionInfo> list = sm.getActiveSubscriptionInfoList();
                if (list != null && !list.isEmpty()) return list;
            }
        } catch (Throwable ignored) {
        }
        // Shizuku 兜底：经 Shizuku Binder 调 ISub
        try {
            IBinder raw = systemServiceBinder("isub");
            if (raw == null) return null;
            Class<?> stub = Class.forName("com.android.internal.telephony.ISub$Stub");
            Object isub = stub.getMethod("asInterface", IBinder.class)
                    .invoke(null, new ShizukuBinderWrapper(raw));
            String pkg = context.getPackageName();
            for (Class<?>[] sig : new Class<?>[][]{
                    {String.class, String.class, boolean.class},
                    {String.class, String.class}}) {
                try {
                    Method m = isub.getClass().getMethod("getActiveSubscriptionInfoList", sig);
                    Object r = sig.length == 3
                            ? m.invoke(isub, pkg, null, true)
                            : m.invoke(isub, pkg, null);
                    if (r instanceof List && !((List<?>) r).isEmpty()) {
                        @SuppressWarnings("unchecked")
                        List<SubscriptionInfo> list = (List<SubscriptionInfo>) r;
                        return list;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static int subscriptionIdForSlot(int slot) {
        try {
            Method m = SubscriptionManager.class.getMethod("getSubscriptionId", int.class);
            Object r = m.invoke(null, slot);
            if (r instanceof Integer) return (Integer) r;
        } catch (Throwable ignored) {
        }
        return -1;
    }

    public static IBinder systemServiceBinder(String name) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method get = sm.getMethod("getService", String.class);
            Object r = get.invoke(null, name);
            if (r instanceof IBinder) return (IBinder) r;
        } catch (Throwable ignored) {
        }
        // Telephony 服务在新版系统走 TelephonyFrameworkInitializer 注册表
        try {
            Class<?> tfi = Class.forName(
                    "android.telephony.TelephonyFrameworkInitializer");
            Object tsm = tfi.getMethod("getTelephonyServiceManager").invoke(null);
            String getter;
            switch (name) {
                case "carrier_config": getter = "getCarrierConfigServiceRegisterer"; break;
                case "phone": getter = "getTelephonyServiceRegisterer"; break;
                case "isub": getter = "getSubscriptionServiceRegisterer"; break;
                default: return null;
            }
            Object reg = tsm.getClass().getMethod(getter).invoke(tsm);
            Object binder = reg.getClass().getMethod("get").invoke(reg);
            if (binder instanceof IBinder) return (IBinder) binder;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private SimReader() {}
}
