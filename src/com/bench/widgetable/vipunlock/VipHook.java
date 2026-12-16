package com.bench.widgetable.vipunlock;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import java.util.ArrayList;
import java.util.List;

public final class VipHook implements IXposedHookLoadPackage {

    private static final String TARGET_PACKAGE = "com.widgetable.theme.android";
    private static final String TAG = "WidgetableVipUnlock";
    private static final long VIP_EXPIRY_EPOCH_SECONDS = 4102444800L; // 2100-01-01
    private static final String SKIP_ADVERT_BENEFIT_KEY = "pet_advert_skip";

    private static volatile Class<?> g6pClass;
    private static volatile Class<?> rbpClass;
    private static volatile Class<?> tbpClass;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }

        ClassLoader cl = lpparam.classLoader;
        log("loading hooks for " + lpparam.processName);

        try {
            rbpClass = XposedHelpers.findClass("rbp", cl);
            g6pClass = XposedHelpers.findClass("g6p", cl);
            tbpClass = XposedHelpers.findClassIfExists("tbp", cl);
        } catch (Throwable t) {
            log("required Widgetable classes missing: " + t);
            return;
        }

        hookRbp(cl);
        hookG6p(cl);
        hookB8(cl);
        hookX7n(cl);
        hookRewriteAdvertSkip(cl);
    }

    private static void hookRbp(ClassLoader cl) {
        try {
            XposedBridge.hookAllConstructors(rbpClass, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    forceRbpArgs(param.args);
                }
            });
            log("hooked rbp constructors");
        } catch (Throwable t) {
            log("rbp constructor hook failed: " + t);
        }

        try {
            XposedHelpers.findAndHookMethod("rbp", cl, "b", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    param.setResult(Boolean.TRUE);
                }
            });
            log("hooked rbp.b()");
        } catch (Throwable t) {
            log("rbp.b hook failed: " + t);
        }
    }

    private static void forceRbpArgs(Object[] args) {
        if (args == null || args.length < 2) {
            return;
        }
        // Public ctor: (boolean isVip, long expiresTime, ...)
        if (args[0] instanceof Boolean && args[1] instanceof Long) {
            args[0] = Boolean.TRUE;
            args[1] = VIP_EXPIRY_EPOCH_SECONDS;
            return;
        }
        // Synthetic protobuf ctor: (int mask, boolean isVip, long expiresTime, ...)
        if (args.length >= 3 && args[0] instanceof Integer
                && args[1] instanceof Boolean && args[2] instanceof Long) {
            args[1] = Boolean.TRUE;
            args[2] = VIP_EXPIRY_EPOCH_SECONDS;
        }
    }

    private static void hookG6p(ClassLoader cl) {
        try {
            XposedBridge.hookAllConstructors(g6pClass, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object[] args = param.args;
                    // (long expireAt, boolean active, String typeKey, int mask, String productId)
                    if (args != null && args.length == 5
                            && args[0] instanceof Long && args[1] instanceof Boolean) {
                        args[0] = VIP_EXPIRY_EPOCH_SECONDS;
                        args[1] = Boolean.TRUE;
                    }
                }
            });
            log("hooked g6p constructors");
        } catch (Throwable t) {
            log("g6p constructor hook failed: " + t);
        }

        try {
            XposedHelpers.findAndHookMethod("g6p", cl, "a", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    param.setResult(Boolean.TRUE);
                }
            });
            log("hooked g6p.a()");
        } catch (Throwable t) {
            log("g6p.a hook failed: " + t);
        }
    }

    private static void hookB8(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod("b8", cl, "r", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    param.setResult(Boolean.TRUE);
                }
            });
            log("hooked b8.r()");
        } catch (Throwable t) {
            log("b8.r hook failed: " + t);
        }

        try {
            XposedHelpers.findAndHookMethod("b8", cl, "k", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object result = param.getResult();
                        if (result == null) {
                            param.setResult(newSyntheticSkipAdBenefit());
                        } else if (!XposedHelpers.getBooleanField(result, "b")) {
                            param.setResult(newSyntheticSkipAdBenefit());
                        }
                    } catch (Throwable t) {
                        log("b8.k post failed: " + t);
                    }
                }
            });
            log("hooked b8.k()");
        } catch (Throwable t) {
            log("b8.k hook failed: " + t);
        }

        try {
            XposedHelpers.findAndHookMethod("b8", cl, "x", "d6p", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Object assets = param.args[0];
                        if (assets == null) {
                            return;
                        }
                        ensureSyntheticVipInfo(assets);
                        ensureSkipAdBenefit(assets);
                    } catch (Throwable t) {
                        log("b8.x before failed: " + t);
                    }
                }
            });
            log("hooked b8.x(d6p)");
        } catch (Throwable t) {
            log("b8.x hook failed: " + t);
        }
    }

    private static void hookX7n(ClassLoader cl) {
        // x7n.i(yok placement, boolean alreadyAllowed, va8 onProceed, xa8 onResult)
        // alreadyAllowed == true is the premium path: onResult fires immediately, no ad.
        try {
            Class<?> yok = XposedHelpers.findClass("yok", cl);
            Class<?> va8 = XposedHelpers.findClass("va8", cl);
            Class<?> xa8 = XposedHelpers.findClass("xa8", cl);
            XposedHelpers.findAndHookMethod("x7n", cl, "i", yok, boolean.class, va8, xa8,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                if (param.args.length == 4 && Boolean.FALSE.equals(param.args[1])) {
                                    param.args[1] = Boolean.TRUE;
                                    log("x7n.i skip-ad forced for " + param.args[0]);
                                }
                            } catch (Throwable t) {
                                log("x7n.i before failed: " + t);
                            }
                        }
                    });
            log("hooked x7n.i");
        } catch (Throwable t) {
            log("x7n.i hook failed: " + t);
        }
    }

    private static void hookRewriteAdvertSkip(ClassLoader cl) {
        // Pet food/prop claims send advert_skip=true when the local skip-ad benefit is active.
        // The server rejects that flag for accounts without a paid benefit (SERVER_NOT_BENEFIT 40814).
        // Rewriting it to false keeps the normal ad-watch path, which the server accepts without proof.
        try {
            Class<?> f7h = XposedHelpers.findClass("f7h", cl);
            XposedBridge.hookAllMethods(f7h, "f", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    rewriteAdvertSkip(param, "f7h.f", 2, 1);
                }
            });
            XposedBridge.hookAllMethods(f7h, "g", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    rewriteAdvertSkip(param, "f7h.g", 2, 1);
                }
            });
            log("hooked f7h.f/g advert_skip rewrite");
        } catch (Throwable t) {
            log("f7h advert_skip hook failed: " + t);
        }

        try {
            Class<?> tih = XposedHelpers.findClass("tih", cl);
            XposedBridge.hookAllMethods(tih, "h", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    rewriteAdvertSkip(param, "tih.h", 2, 1);
                }
            });
            log("hooked tih.h advert_skip rewrite");
        } catch (Throwable t) {
            log("tih.h advert_skip hook failed: " + t);
        }
    }

    private static void rewriteAdvertSkip(XC_MethodHook.MethodHookParam param, String tag, int skipIdx, int attrIdx) {
        Object[] args = param.args;
        if (args == null || args.length <= skipIdx) {
            return;
        }
        if (Boolean.TRUE.equals(args[skipIdx])) {
            Object attr = args.length > attrIdx ? args[attrIdx] : null;
            args[skipIdx] = Boolean.FALSE;
            log(tag + " advert_skip=true -> false attr=" + attr);
        }
    }

    private static void ensureSyntheticVipInfo(Object assets) throws Exception {
        Object vip = XposedHelpers.getObjectField(assets, "d");
        if (vip != null) {
            return;
        }
        Object renewalState = null;
        if (tbpClass != null) {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object value = Enum.valueOf((Class<? extends Enum>) tbpClass, "LIFETIME");
            renewalState = value;
        }
        Object syntheticVip = XposedHelpers.newInstance(rbpClass,
                Boolean.TRUE,
                VIP_EXPIRY_EPOCH_SECONDS,
                "vip",
                "vip",
                "active",
                renewalState);
        XposedHelpers.setObjectField(assets, "d", syntheticVip);
        log("injected synthetic rbp into d6p.d");
    }

    private static void ensureSkipAdBenefit(Object assets) {
        Object rawList = XposedHelpers.getObjectField(assets, "e");
        List<?> benefits = rawList instanceof List ? (List<?>) rawList : null;

        if (benefits != null) {
            for (Object item : benefits) {
                if (item == null) {
                    continue;
                }
                try {
                    Object key = XposedHelpers.getObjectField(item, "a");
                    if (SKIP_ADVERT_BENEFIT_KEY.equals(key)) {
                        return;
                    }
                } catch (Throwable ignored) {
                    // Ignore malformed entries and continue checking.
                }
            }
        }

        ArrayList<Object> merged = new ArrayList<>();
        if (benefits != null) {
            merged.addAll(benefits);
        }
        merged.add(newSyntheticSkipAdBenefit());
        XposedHelpers.setObjectField(assets, "e", merged);
        log("injected synthetic g6p benefit into d6p.e");
    }

    private static Object newSyntheticSkipAdBenefit() {
        return XposedHelpers.newInstance(g6pClass,
                VIP_EXPIRY_EPOCH_SECONDS,
                Boolean.TRUE,
                SKIP_ADVERT_BENEFIT_KEY,
                15,
                "vip");
    }

    private static void log(String message) {
        XposedBridge.log(TAG + ": " + message);
    }
}
